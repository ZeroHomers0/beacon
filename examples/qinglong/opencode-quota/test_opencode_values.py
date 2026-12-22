"""Offline tests for the OpenCode Go widget values and reset-time parsing."""
import importlib.util
from datetime import datetime, timezone
from pathlib import Path
import unittest
from unittest.mock import patch

spec = importlib.util.spec_from_file_location("opencode_values", Path(__file__).with_name("opencode_quota_to_beacon.py"))
quota = importlib.util.module_from_spec(spec)
spec.loader.exec_module(quota)

NOW = 1800000000


def iso(epoch):
    return datetime.fromtimestamp(epoch, timezone.utc).isoformat().replace("+00:00", "Z")


class WidgetValuesTest(unittest.TestCase):
    def build(self, usage):
        with patch.object(quota.time, "time", return_value=NOW):
            return quota.build_state({"usage": usage})

    def test_three_windows_have_compact_labels_and_valid_ranges(self):
        _, _, blocks, _ = self.build({
            "rolling": {"status": "ok", "percent": 60, "resetsAt": iso(NOW + 7200)},
            "weekly": {"status": "ok", "percent": 20, "resetsAt": iso(NOW + 259200)},
            "monthly": {"status": "ok", "percent": 5, "resetsAt": iso(NOW + 20 * 86400)},
        })
        progress = [b for b in blocks if b["kind"] == "progress"]
        self.assertEqual([b["id"] for b in progress],
                         ["rolling", "weekly", "monthly", "rolling-reset-time", "weekly-reset-time", "monthly-reset-time"])
        self.assertEqual([b["label"] for b in progress],
                         ["5h 额度", "周额度", "月额度", "5h 重置", "周重置", "月重置"])
        self.assertEqual([(b["value"], b["unit"]) for b in progress],
                         [(40, "%"), (80, "%"), (95, "%"), (2, "h"), (3, "d"), (20, "d")])
        for b in progress:
            self.assertTrue(0 <= b["value"] <= b["max"])
        self.assertEqual(len({b["id"] for b in blocks}), len(blocks))
        self.assertLessEqual(len(blocks), 16)
        detail = next(b for b in blocks if b["kind"] == "list")
        self.assertEqual([i["id"] for i in detail["items"]], ["rolling-reset", "weekly-reset", "monthly-reset"])
        self.assertEqual(len([b for b in blocks if b["kind"] == "countdown"]), 3)

    def test_reset_point_and_countdown_target(self):
        _, _, blocks, _ = self.build({"rolling": {"percent": 10, "resetsAt": iso(NOW + 61)}})
        self.assertEqual(blocks[1]["value"], 2)
        self.assertEqual(blocks[1]["unit"], "min")
        countdown = next(b for b in blocks if b["kind"] == "countdown")
        self.assertEqual(countdown["target_at_ms"], (NOW + 61) * 1000)
        self.assertEqual(countdown["label"], "5h 重置倒计时")

    def test_iso_offsets_and_fractional_seconds_are_accepted(self):
        self.assertEqual(quota._parse_reset_at("2027-01-15T00:00:00Z"), quota._parse_reset_at("2027-01-15T00:00:00.000Z"))
        self.assertEqual(quota._parse_reset_at("2027-01-15T08:00:00+08:00"), quota._parse_reset_at("2027-01-15T00:00:00Z"))
        self.assertEqual(1800000000, quota._parse_reset_at("2027-01-15T08:00:00Z"))
        self.assertEqual(0, quota._parse_reset_at("not-a-date"))
        self.assertEqual(0, quota._parse_reset_at(""))

    def test_missing_reset_does_not_invent_time(self):
        _, _, blocks, _ = self.build({"rolling": {"percent": 10}, "weekly": {"percent": 10, "resetsAt": None}})
        self.assertEqual([b["id"] for b in blocks], ["rolling", "weekly"])

    def test_expired_reset_does_not_restore_quota(self):
        _, _, blocks, _ = self.build({"rolling": {"percent": 90, "resetsAt": iso(NOW - 1)}})
        self.assertEqual(blocks[0]["value"], 10)
        self.assertEqual(blocks[1]["value"], 0)
        countdown = next(b for b in blocks if b["kind"] == "countdown")
        self.assertEqual(countdown["target_at_ms"], (NOW - 1) * 1000)

    def test_rate_limited_status_marks_window_exhausted_and_alerts(self):
        _, _, blocks, body = self.build({
            "rolling": {"status": "rate-limited", "percent": 40, "resetsAt": iso(NOW + 300)},
            "weekly": {"status": "ok", "percent": 10, "resetsAt": iso(NOW + 300)},
        })
        self.assertEqual(blocks[0]["value"], 0)
        self.assertEqual(blocks[0]["tone"], "critical")
        alert = next(b for b in blocks if b["kind"] == "alert")
        self.assertEqual(alert["tone"], "critical")
        self.assertIn("5h", alert["text"])
        self.assertIn("额度已用尽", body)

    def test_remaining_percent_drives_warning_and_critical(self):
        _, _, blocks, _ = self.build({
            "rolling": {"percent": 75},   # 剩 25% → warning
            "weekly": {"percent": 95},    # 剩 5% → critical
            "monthly": {"percent": 10},   # 剩 90% → normal
        })
        self.assertEqual([b["tone"] for b in blocks[:3]], ["warning", "critical", "normal"])
        self.assertEqual(blocks[0]["bands"], [
            {"until": 10, "tone": "critical"},
            {"until": 30, "tone": "warning"},
            {"until": 100, "tone": "normal"},
        ])

    def test_units_boundaries_and_rounding_stay_in_range(self):
        for seconds, unit in ((1, "min"), (3599, "min"), (3600, "h"), (86399, "h"), (86400, "d")):
            with self.subTest(seconds=seconds):
                _, _, blocks, _ = self.build({"rolling": {"percent": 0, "resetsAt": iso(NOW + seconds)}})
                self.assertEqual(blocks[1]["unit"], unit)
                self.assertLessEqual(blocks[1]["value"], blocks[1]["max"])

    def test_invalid_numbers_do_not_reach_payload(self):
        for value in (True, float("nan"), float("inf"), "20"):
            _, _, blocks, body = self.build({"rolling": {"percent": value}})
            self.assertEqual(blocks, [])
            self.assertIn("暂无额度数据", body)
        _, _, blocks, _ = self.build({"rolling": {"percent": 10, "resetsAt": float("nan")}})
        self.assertEqual(len(blocks), 1)

    def test_missing_usage_object_is_tolerated_by_builder(self):
        title, subtitle, blocks, body = self.build({})
        self.assertEqual("OpenCode 额度", title)
        self.assertEqual("OpenCode Go", subtitle)
        self.assertEqual([], blocks)
        self.assertTrue(body.endswith("。"))


if __name__ == "__main__":
    unittest.main()
