"""Offline API-key loading tests; no network calls."""
import importlib.util
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("opencode_credentials", Path(__file__).with_name("opencode_quota_to_beacon.py"))
quota = importlib.util.module_from_spec(spec)
spec.loader.exec_module(quota)


class ApiKeyLoadingTest(unittest.TestCase):
    def setUp(self):
        self.directory = tempfile.TemporaryDirectory()
        self.addCleanup(self.directory.cleanup)
        self.root = Path(self.directory.name)

    def load(self, value):
        with patch.dict(os.environ, {"OPENCODE_API_KEY": value}, clear=True):
            return quota.load_api_key()

    def test_raw_key_is_returned(self):
        self.assertEqual("oc_sk_fixture", self.load("oc_sk_fixture"))
        self.assertEqual("plain-key", self.load("  plain-key  "))

    def test_plain_text_file_with_bom(self):
        path = self.root / "key.txt"
        path.write_text("oc_sk_from_file\n", encoding="utf-8-sig")
        self.assertEqual("oc_sk_from_file", self.load(str(path)))

    def test_inline_and_file_json_formats(self):
        for payload in (
            {"apiKey": "oc_sk_top"},
            {"key": "oc_sk_top"},
            {"opencode-go": {"type": "api", "key": "oc_sk_top"}},
            {"opencode": {"key": "oc_sk_top"}},
        ):
            with self.subTest(payload=payload):
                self.assertEqual("oc_sk_top", self.load(json.dumps(payload)))
                path = self.root / "auth.json"
                path.write_text(json.dumps(payload), encoding="utf-8")
                self.assertEqual("oc_sk_top", self.load(str(path)))

    def test_missing_empty_and_invalid_sources_fail_without_leaking(self):
        cases = ["", str(self.root / "missing.json"), "{}", json.dumps({"apiKey": 1}), "bad-json-path.json"]
        path = self.root / "empty.txt"
        path.write_text("  \n", encoding="utf-8")
        cases.append(str(path))
        for value in cases:
            with self.subTest(value=value), patch.object(quota, "log") as output, self.assertRaises(SystemExit) as raised:
                self.load(value)
            self.assertEqual(1, raised.exception.code)
            if value and len(value) < 4:
                self.assertNotIn(value, str(output.call_args_list))

    def test_errors_do_not_print_inline_secret(self):
        secret = "oc_sk_never-print-secret"
        with patch.object(quota, "log") as output, self.assertRaises(SystemExit):
            self.load(json.dumps({"apiKey": 123, "other": secret}))
        self.assertNotIn(secret, str(output.call_args_list))


if __name__ == "__main__":
    unittest.main()
