#!/usr/bin/env python3
# -*- coding: utf-8 -*-
# cron: */10 * * * *
# */10 * * * * opencode_quota_to_beacon.py
# new Env('Beacon OpenCode 额度');
"""OpenCode Go 额度 -> Beacon 数据主题（青龙面板定时任务）

按节奏读取 OpenCode Go 的滚动（5 小时）、每周、每月三个额度窗口，变化时作为
**完整快照**上报到 Beacon 数据主题，由手机桌面小组件展示：白天（默认 08:00-24:00）
每 10 分钟一次，夜间（默认 00:00-08:00）每 30 分钟一次。

青龙一个任务只能挂一条 cron，所以定时规则按较短间隔（`*/10`）触发，夜间由脚本
按分钟对齐跳过未到点的运行；跳过的运行保持退出码 0、不写任何状态。

用法（青龙面板）：
    1. 先在 App「服务器管理 → 数据主题」创建主题，例如 widget/opencode-quota
    2. 把本文件放到青龙的脚本目录，例如 /ql/data/scripts/opencode-quota/opencode_quota_to_beacon.py
    3. 「环境变量」里添加 BEACON_BASE_URL、BEACON_PUSH_KEY，以及下面的 OPENCODE_API_KEY
    4. 定时任务命令填 `task opencode-quota/opencode_quota_to_beacon.py`，定时规则填 `*/10 * * * *`

本脚本只依赖 Python 标准库（urllib），青龙镜像无需安装任何依赖。

环境变量：
    BEACON_BASE_URL      必填，Beacon 服务地址，例如 https://push.gzautobot.top
    BEACON_PUSH_KEY      必填，设备推送密钥或应用令牌
    OPENCODE_API_KEY     必填，OpenCode Go API Key（oc_sk_ 开头），或包含 Key 的文本/JSON 文件路径
    OPENCODE_USAGE_URL   可选，额度接口，默认 https://opencode.ai/inference/go/v1/usage
    TOPIC_KEY            可选，数据主题标识，默认 widget/opencode-quota
    FRESH_FOR_SECONDS    可选，多旧算过期（秒），默认 3600（两倍保鲜上限）
    MAX_REPORT_SECONDS   可选，无变化时的最长上报间隔，默认 1800
    DAY_INTERVAL_MINUTES   可选，白天查询间隔（分钟），默认 10，须整除 60
    NIGHT_INTERVAL_MINUTES 可选，夜间查询间隔（分钟），默认 30，须整除 60
    NIGHT_START_HOUR     可选，夜间开始小时（含），默认 0
    NIGHT_END_HOUR       可选，夜间结束小时（不含），默认 8
    FORCE_RUN            可选，1/true 忽略上面的节奏判断，立即查一次（手工验证用）
    WARN_PERCENT         可选，已用比例到达该值标黄，默认 70
    CRITICAL_PERCENT     可选，已用比例到达该值标红，默认 90
    BEACON_TTL           可选，数据有效期（秒），默认 604800；0 表示服务端默认
    BEACON_GROUP         可选，消息分组，默认 opencode
    BEACON_PRIORITY      可选，优先级 0-10，默认 0（数据上报，不打扰）
    STATE_FILE           可选，版本水位文件路径，默认脚本同目录 .opencode_quota_state.json
    LOCK_FILE            可选，运行锁路径，默认脚本同目录 .opencode_quota.lock
    DRY_RUN              可选，1/true 只打印将要发送的 JSON，不实际上报

退出码：0 成功/无需更新，1 配置错误，2 额度拉取失败，3 上报失败
"""

from __future__ import annotations

import hashlib
import json
import math
import os
import sys
import time
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
from pathlib import Path
from typing import NoReturn
from urllib import error, parse, request

SCRIPT_DIR = Path(__file__).resolve().parent
USER_AGENT = "beacon-qinglong-opencode-quota/1.0"
DEFAULT_USAGE_URL = "https://opencode.ai/inference/go/v1/usage"
# 锁文件超过这个时间就认为持有者已经死了，可以接管。
STALE_LOCK_SECONDS = 600
TITLE = "OpenCode 额度"
SUBTITLE = "OpenCode Go"
# (接口字段, 额度块名, 重置块名, 摘要简称, 窗口长度秒)
WINDOWS = (
    ("rolling", "5h 额度", "5h 重置", "5h", 5 * 3600),
    ("weekly", "周额度", "周重置", "周", 7 * 86400),
    ("monthly", "月额度", "月重置", "月", 30 * 86400),
)
RESET_DETAIL_IDS = frozenset(f"{key}-reset" for key, *_ in WINDOWS)
_retry_not_before = 0


def _env(name: str, default: str = "") -> str:
    return (os.environ.get(name) or default).strip()


def _flag(name: str, default: bool = False) -> bool:
    raw = _env(name).lower()
    if not raw:
        return default
    return raw in {"1", "true", "yes", "y", "on"}


def _int_env(name: str, default: int, low: int | None = None, high: int | None = None) -> int:
    raw = _env(name)
    if not raw:
        value = default
    else:
        try:
            value = int(raw)
        except ValueError:
            log(f"{name}={raw!r} 不是整数，改用默认值 {default}")
            value = default
    if low is not None and value < low:
        value = low
    if high is not None and value > high:
        value = high
    return value


def log(message: str) -> None:
    stamp = datetime.now().strftime("%H:%M:%S")
    print(f"[opencode-quota {stamp}] {message}", flush=True)


def fail(code: int, message: str) -> NoReturn:
    log(f"失败：{message}")
    raise SystemExit(code)


# ---------------------------------------------------------------- 查询节奏

def _divisor_env(name: str, default: int) -> int:
    """间隔必须能整除 60，否则无法按整点/整十分对齐。"""
    value = _int_env(name, default, 1, 60)
    if 60 % value:
        log(f"{name}={value} 不能整除 60，无法对齐到整分钟，改用默认值 {default}")
        return default
    return value


def _night_hours() -> tuple[int, int]:
    return _int_env("NIGHT_START_HOUR", 0, 0, 23), _int_env("NIGHT_END_HOUR", 8, 0, 23)


def _in_night(hour: int, start: int, end: int) -> bool:
    """夜间区间左闭右开；start > end 表示跨零点（例如 23 点到 7 点）。"""
    if start == end:
        return False
    if start < end:
        return start <= hour < end
    return hour >= start or hour < end


def _interval_minutes(moment: datetime | None = None) -> int:
    now = moment or datetime.now()
    start, end = _night_hours()
    if _in_night(now.hour, start, end):
        return _divisor_env("NIGHT_INTERVAL_MINUTES", 30)
    return _divisor_env("DAY_INTERVAL_MINUTES", 10)


def should_query(moment: datetime | None = None) -> bool:
    """青龙一个任务只能挂一条 cron，所以按分钟是否对齐当前时段间隔决定本次是否查询。

    cron 需按最短间隔（默认白天 10 分钟）触发；夜间间隔 30 分钟时，只有整点和
    半点对齐的运行会继续查询。跳过的运行不写任何状态、退出码为 0。
    对齐容忍 1 分钟延迟：面板被占满时调度可能晚一分钟，不该让夜间那一次采集
    整轮丢掉（丢掉会把 30 分钟间隔拉成 60 分钟）。只容忍迟到、不容忍提前，
    避免同一次采集因为时钟抖动跑两遍。
    """
    if _flag("FORCE_RUN"):
        return True
    now = moment or datetime.now()
    return now.minute % _interval_minutes(now) <= 1


def http_json(
    url: str,
    *,
    method: str = "GET",
    headers: dict | None = None,
    payload: dict | None = None,
    timeout: float = 20.0,
    retries: int = 2,
) -> tuple[int, dict, dict]:
    """返回 (状态码, JSON 响应体, 响应头)；网络错误与 5xx 自动重试，4xx 不重试。

    User-Agent 必须显式设置：Beacon 的 Cloudflare 会以 1010 拦截 Python 默认 UA。
    """
    body = None
    if payload is not None:
        body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
    last_error = ""
    for attempt in range(retries + 1):
        if attempt:
            delay = min(2**attempt, 8)
            log(f"第 {attempt + 1} 次重试，{delay}s 后继续：{last_error}")
            time.sleep(delay)
        req = request.Request(url, data=body, method=method)
        req.add_header("User-Agent", USER_AGENT)
        req.add_header("Accept", "application/json")
        if body is not None:
            req.add_header("Content-Type", "application/json; charset=utf-8")
        for key, value in (headers or {}).items():
            req.add_header(key, value)
        try:
            with request.urlopen(req, timeout=timeout) as resp:
                return resp.status, _decode(resp.read()), dict(resp.headers.items())
        except error.HTTPError as exc:
            data = _decode(exc.read())
            # 不占用青龙任务睡眠；由持久化冷却时间控制下次运行。
            if exc.code == 429:
                global _retry_not_before
                _retry_not_before = max(_retry_not_before, int(time.time()) + _retry_after(exc.headers.get("Retry-After"), default=300))
            if 500 <= exc.code < 600 and attempt < retries:
                last_error = f"HTTP {exc.code} {data or ''}".strip()
                continue
            return exc.code, data, dict(exc.headers.items())
        except (error.URLError, TimeoutError, OSError) as exc:
            last_error = f"{type(exc).__name__}: {exc}"
            if attempt < retries:
                continue
            raise RuntimeError(last_error) from exc
    raise RuntimeError(last_error or "unknown error")


def _decode(raw: bytes) -> dict:
    if not raw:
        return {}
    text = raw.decode("utf-8", errors="replace").strip()
    try:
        value = json.loads(text)
    except ValueError:
        return {"_raw": text[:2000]}
    return value if isinstance(value, dict) else {"_raw": value}


def _retry_after(value: str | None, default: int = 10) -> int:
    if not value:
        return default
    try:
        return max(1, int(value))
    except ValueError:
        try:
            return max(1, math.ceil(parsedate_to_datetime(value).timestamp() - time.time()))
        except (ValueError, TypeError, OverflowError):
            return default


# ---------------------------------------------------------------- 运行文件

def _state_path() -> Path:
    custom = _env("STATE_FILE")
    return Path(custom).expanduser() if custom else SCRIPT_DIR / ".opencode_quota_state.json"


def _lock_path() -> Path:
    custom = _env("LOCK_FILE")
    return Path(custom).expanduser() if custom else SCRIPT_DIR / ".opencode_quota.lock"


class RunLock:
    """避免同一容器里两次运行重叠：并发上报会互相顶掉版本号。"""

    def __init__(self, path: Path) -> None:
        self.path = path
        self.held = False

    def __enter__(self) -> "RunLock":
        for _ in range(3):
            try:
                descriptor = os.open(self.path, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
            except FileExistsError:
                # 上一次进程被强杀会留下锁文件；超过 STALE_LOCK_SECONDS 视为失效并接管。
                try:
                    age = time.time() - self.path.stat().st_mtime
                except OSError:
                    age = 0.0
                if age < STALE_LOCK_SECONDS:
                    log(f"另一个实例正在运行（锁文件 {self.path}，{int(age)}s 前创建），本次跳过")
                    raise SystemExit(0)
                log(f"锁文件已存在 {int(age)}s，判定为残留并接管")
                try:
                    self.path.unlink()
                except OSError:
                    pass
                continue
            os.write(descriptor, str(os.getpid()).encode())
            os.close(descriptor)
            self.held = True
            return self
        log(f"无法获取锁 {self.path}，本次跳过")
        raise SystemExit(0)

    def __exit__(self, *_exc) -> None:
        if self.held:
            try:
                self.path.unlink()
            except OSError:
                pass


def _read_json(path: Path) -> dict | None:
    # utf-8-sig：用户在 Windows 记事本里另存过的文件可能带 BOM。
    try:
        value = json.loads(path.read_text(encoding="utf-8-sig"))
    except (OSError, ValueError):
        return None
    return value if isinstance(value, dict) else None


def _write_json(path: Path, value: dict) -> None:
    temporary = path.with_name(path.name + ".tmp")
    with open(temporary, "w", encoding="utf-8") as handle:
        json.dump(value, handle, ensure_ascii=False, indent=2)
        handle.flush()
        os.fsync(handle.fileno())
    try:
        os.chmod(temporary, 0o600)
    except OSError:
        pass
    os.replace(temporary, path)


# ---------------------------------------------------------------- 凭据

def _key_from_json(value: object) -> str:
    """从常见 JSON 结构里取 API Key：顶层字段，或 opencode-go/opencode 条目下的 key。"""
    if not isinstance(value, dict):
        return ""
    for field in ("apiKey", "api_key", "key"):
        candidate = value.get(field)
        if isinstance(candidate, str) and candidate.strip():
            return candidate.strip()
    for provider in ("opencode-go", "opencode", "opencode_go"):
        entry = value.get(provider)
        if isinstance(entry, dict):
            for field in ("key", "apiKey", "api_key"):
                candidate = entry.get(field)
                if isinstance(candidate, str) and candidate.strip():
                    return candidate.strip()
    return ""


def _parse_key_json(raw: str, source: str) -> str:
    try:
        value = json.loads(raw)
    except ValueError:
        fail(1, f"{source} 看起来是 JSON，但解析失败")
    key = _key_from_json(value)
    if not key:
        fail(1, f"{source} 的 JSON 里没有找到 API Key（支持顶层 apiKey/key，或 opencode-go/opencode 条目下的 key）")
    return key


def load_api_key() -> str:
    """OPENCODE_API_KEY 支持直接填 Key、文本文件路径或 JSON 文件/内容。"""
    raw = _env("OPENCODE_API_KEY").lstrip("\ufeff")
    if not raw:
        fail(1, "缺少环境变量 OPENCODE_API_KEY（OpenCode Go API Key，或包含 Key 的文件/JSON 路径）")
    if raw.startswith("{"):
        return _parse_key_json(raw, "OPENCODE_API_KEY")
    if raw.startswith("oc_sk_"):
        return raw
    path = Path(raw).expanduser()
    try:
        is_file = path.is_file()
    except (OSError, ValueError):
        is_file = False
    if is_file:
        try:
            content = path.read_text(encoding="utf-8-sig").strip()
        except (OSError, UnicodeError) as exc:
            fail(1, f"读不到 OpenCode API Key 文件：{path}（{type(exc).__name__}）")
        if not content:
            fail(1, f"OpenCode API Key 文件为空：{path}")
        if content.startswith("{"):
            return _parse_key_json(content, f"OpenCode API Key 文件 {path}")
        return content
    if any(sep in raw for sep in ("/", "\\")) or raw.lower().endswith((".json", ".txt")):
        fail(1, f"读不到 OpenCode API Key 文件：{path}（检查路径与文件权限）")
    return raw


# ---------------------------------------------------------------- 额度接口

def fetch_usage(api_key: str) -> tuple[int, dict, dict]:
    headers = {"Authorization": f"Bearer {api_key}", "Accept": "application/json"}
    return http_json(_env("OPENCODE_USAGE_URL", DEFAULT_USAGE_URL), headers=headers, timeout=25.0, retries=2)


def _primitive_windows(usage: dict) -> list[str]:
    """只检查窗口字段是否存在且 percent 是有效数字，供 read_usage 判断是否可解析。"""
    keys = []
    for keyword, *_ in WINDOWS:
        raw = usage.get(keyword)
        if isinstance(raw, dict) and _finite_number(raw.get("percent")):
            keys.append(keyword)
    return keys


def read_usage(api_key: str) -> dict:
    status, data, _ = fetch_usage(api_key)
    if status == 401:
        fail(2, "额度接口返回 HTTP 401：OpenCode Go API Key 无效或已失效，请重新获取并更新 OPENCODE_API_KEY")
    if status == 403:
        fail(2, "额度接口返回 HTTP 403：API Key 没有 OpenCode Go 订阅权限，或订阅已到期")
    if status != 200:
        detail = json.dumps(data, ensure_ascii=False)[:300]
        fail(2, f"额度接口返回 HTTP {status} {detail}")
    usage = data.get("usage")
    if not isinstance(usage, dict):
        fail(2, f"额度接口没有返回 usage：{json.dumps(data, ensure_ascii=False)[:300]}")
    if not _primitive_windows(usage):
        fail(2, "额度接口没有返回 5 小时/周/月窗口数据")
    return data


# ---------------------------------------------------------------- 组装数据

def _finite_number(value: object) -> bool:
    return isinstance(value, (int, float)) and not isinstance(value, bool) and math.isfinite(value)


def _parse_reset_at(raw: object) -> int:
    """解析 resetsAt（ISO 8601，通常以 Z 结尾）为 Unix 秒；无效返回 0。"""
    if not isinstance(raw, str):
        return 0
    text = raw.strip()
    if not text:
        return 0
    if text.endswith(("Z", "z")):
        text = text[:-1] + "+00:00"
    try:
        moment = datetime.fromisoformat(text)
    except ValueError:
        return 0
    if moment.tzinfo is None:
        moment = moment.replace(tzinfo=timezone.utc)
    try:
        epoch = int(moment.timestamp())
    except (OverflowError, OSError, ValueError):
        return 0
    return epoch if epoch > 0 else 0


def _window(raw: object, fallback_seconds: int, now: int) -> dict | None:
    if not isinstance(raw, dict):
        return None
    percent = raw.get("percent")
    if not _finite_number(percent):
        return None
    limited = raw.get("status") == "rate-limited" or float(percent) >= 100.0
    used = 100.0 if limited else max(0.0, min(100.0, float(percent)))
    reset_at = _parse_reset_at(raw.get("resetsAt"))
    reset_after = max(0, reset_at - now) if reset_at > 0 else 0
    return {
        "used": used,
        "limited": limited,
        "window_seconds": max(1, fallback_seconds),
        "reset_at": reset_at,
        "reset_after": reset_after,
    }


def _percent(value: float) -> str:
    return f"{value:.0f}%" if abs(value - round(value)) < 0.05 else f"{value:.1f}%"


def _duration(seconds: int) -> str:
    seconds = max(0, int(seconds))
    if seconds < 60:
        return f"{seconds} 秒"
    minutes = seconds // 60
    if minutes < 60:
        return f"{minutes} 分钟"
    hours, minutes = divmod(minutes, 60)
    if hours < 24:
        return f"{hours} 小时 {minutes} 分" if minutes else f"{hours} 小时"
    days, hours = divmod(hours, 24)
    return f"{days} 天 {hours} 小时" if hours else f"{days} 天"


def _clock(epoch: int) -> str:
    return datetime.fromtimestamp(epoch).strftime("%m-%d %H:%M") if epoch > 0 else "未知"


def _reset_progress(block_id: str, label: str, window: dict) -> dict:
    """时间也是普通数值进度；单位随剩余时间缩短，避免环内显示过长。"""
    seconds = window["reset_after"]
    divisor, unit = (60, "min") if seconds < 3600 else ((3600, "h") if seconds < 86400 else (86400, "d"))
    value = math.ceil(seconds / divisor) if unit == "min" else round(seconds / divisor, 1)
    return {
        "kind": "progress", "id": block_id, "label": label,
        "value": value, "max": max(value, window["window_seconds"] / divisor),
        "unit": unit, "tone": "normal",
    }


def _tone(remaining: float, warn: int, critical: int) -> str:
    if remaining <= 100 - critical:
        return "critical"
    if remaining <= 100 - warn:
        return "warning"
    return "normal"


def _progress_block(block_id: str, label: str, remaining: float, warn: int, critical: int) -> dict:
    """额度按“剩余”展示：剩余越少风险越高，所以 bands 随数值升高而从 critical 回到 normal。"""
    # bands 的 until 必须严格递增、大于 min 且末段等于 max；边界为 0 或与 max 重合时省略该段。
    edges = {100 - critical, 100 - warn}
    bands = [
        {"until": until, "tone": _tone(until, warn, critical)}
        for until in sorted(edge for edge in edges if 0 < edge < 100)
    ]
    bands.append({"until": 100, "tone": "normal"})
    return {
        "kind": "progress",
        "id": block_id,
        "label": label,
        "value": round(remaining, 1),
        "max": 100,
        "unit": "%",
        "tone": _tone(remaining, warn, critical),
        "bands": bands,
    }


def build_state(data: dict) -> tuple[str, str, list, str]:
    """返回 (标题, 副标题, 数据块, 摘要正文)。"""
    usage = data.get("usage") if isinstance(data.get("usage"), dict) else {}
    now = int(time.time())
    warn = _int_env("WARN_PERCENT", 70, 1, 99)
    critical = _int_env("CRITICAL_PERCENT", 90, warn, 100)

    windows: list[tuple[str, str, str, str, dict]] = []
    for key, quota_label, reset_label, short, fallback in WINDOWS:
        window = _window(usage.get(key), fallback, now)
        if window:
            windows.append((key, quota_label, reset_label, short, window))

    blocks: list[dict] = []
    summary: list[str] = []
    for key, quota_label, _reset_label, short, window in windows:
        left = 100.0 - window["used"]
        blocks.append(_progress_block(key, quota_label, left, warn, critical))
        summary.append(f"{short}剩余 {_percent(left)}")
    for key, _quota_label, reset_label, _short, window in windows:
        if window["reset_at"] > 0:
            blocks.append(_reset_progress(f"{key}-reset-time", reset_label, window))

    detail_items: list[dict] = []
    resets: list[str] = []
    for key, _quota_label, reset_label, short, window in windows:
        if window["reset_at"] <= 0:
            continue
        detail_items.append({
            "id": f"{key}-reset",
            "label": reset_label,
            "text": f"{_duration(window['reset_after'])}后 · {_clock(window['reset_at'])}",
        })
        blocks.append({"kind": "countdown", "id": f"{key}-countdown", "label": f"{reset_label}倒计时", "target_at_ms": window["reset_at"] * 1000})
        resets.append(f"{short} {_duration(window['reset_after'])}后重置")
    if detail_items:
        blocks.append({"kind": "list", "id": "detail", "label": "明细", "items": detail_items[:12]})

    limited = [short for _key, _quota_label, _reset_label, short, window in windows if window["limited"]]
    if limited:
        blocks.append({"kind": "alert", "id": "limit", "text": f"{'、'.join(limited)}额度已用尽，等待窗口重置", "tone": "critical"})
        summary.append("额度已用尽")

    body = "，".join(summary) if summary else "暂无额度数据"
    if resets:
        body += "。" + "，".join(resets)
    return TITLE, SUBTITLE, blocks[:16], body + "。"


# ---------------------------------------------------------------- 版本与上报

def topic_revision(base: str, key: str, topic: str) -> tuple[int, bool]:
    """返回 (服务端当前版本, 主题是否已存在)。"""
    url = f"{base}/api/v1/states/meta?topic_key={parse.quote(topic, safe='')}"
    status, data, _ = http_json(url, headers={"Authorization": f"Bearer {key}"}, timeout=20.0, retries=2)
    if status == 404:
        return 0, False
    if status != 200:
        fail(3, f"查询主题版本失败：HTTP {status} {json.dumps(data, ensure_ascii=False)[:300]}")
    revision = data.get("revision")
    return (int(revision) if isinstance(revision, (int, float)) else 0), True


def main() -> int:
    base = _env("BEACON_BASE_URL")
    key = _env("BEACON_PUSH_KEY")
    dry_run = _flag("DRY_RUN")
    if not base:
        fail(1, "缺少环境变量 BEACON_BASE_URL（例如 https://push.gzautobot.top）")
    if not base.startswith(("https://", "http://")):
        fail(1, "BEACON_BASE_URL 必须以 https:// 或 http:// 开头")
    if not key and not dry_run:
        fail(1, "缺少环境变量 BEACON_PUSH_KEY（App 里复制的推送密钥或应用令牌）")
    base = base.rstrip("/")
    topic = _env("TOPIC_KEY", "widget/opencode-quota")
    if not dry_run and not should_query():
        now = datetime.now()
        start, end = _night_hours()
        period = f"夜间 {start:02d}:00-{end:02d}:00" if _in_night(now.hour, start, end) else "白天"
        log(f"{period}每 {_interval_minutes(now)} 分钟查询一次，{now:%H:%M} 不在对齐点，本次跳过（FORCE_RUN=1 可强跑）")
        return 0
    with RunLock(_lock_path()):
        return _run(base, key, topic, dry_run)


def _scope(base: str, key: str, topic: str, api_key: str) -> str:
    key_digest = hashlib.sha256(api_key.encode()).hexdigest()
    usage_url = _env("OPENCODE_USAGE_URL", DEFAULT_USAGE_URL)
    return hashlib.sha256(json.dumps([base, key, topic, key_digest, usage_url]).encode()).hexdigest()


def _run(base: str, key: str, topic: str, dry_run: bool) -> int:
    global _retry_not_before
    _retry_not_before = 0
    api_key = load_api_key()
    state_path = _state_path()
    scope = _scope(base, key, topic, api_key)
    journal = _read_json(state_path) or {}
    if journal.get("scope") != scope:
        journal = {"scope": scope}
    now = int(time.time())
    if not dry_run and journal.get("retry_at", 0) > now:
        log(f"失败退避中，{journal['retry_at'] - now}s 后才允许再次查询，本次跳过")
        return 0
    try:
        return _collect_and_push(base, key, topic, dry_run, api_key, state_path, journal)
    except (SystemExit, RuntimeError, OSError) as exc:
        if isinstance(exc, SystemExit) and not exc.code:
            raise
        if not dry_run:
            failures = min(int(journal.get("failures", 0)) + 1, 10)
            journal.update(failures=failures, retry_at=max(int(time.time()) + min(300 * 2 ** (failures - 1), 3600), _retry_not_before))
            _save_journal(state_path, journal)
        raise


def _display_fingerprint(payload: dict) -> str:
    """比较数值、重置点与配置，忽略每次采集生成的时间文案。"""
    display = {k: v for k, v in payload.items() if k not in ("revision", "observed_at_ms", "body")}
    display = json.loads(json.dumps(display))
    for block in display["blocks"]:
        if block.get("id") == "detail":
            for item in block.get("items", []):
                if item.get("id") in RESET_DETAIL_IDS:
                    item.pop("text", None)  # 绝对重置点由 countdown 块参与比较。
    return hashlib.sha256(json.dumps(display, sort_keys=True, ensure_ascii=False, separators=(",", ":")).encode()).hexdigest()


def _report_interval(payload: dict) -> int:
    bounds = [_int_env("MAX_REPORT_SECONDS", 1800, 1, 1800), (payload.get("ttl") or 604800) // 2]
    if payload.get("fresh_for_seconds"):
        bounds.append(payload["fresh_for_seconds"] // 2)
    return max(1, min(bounds))


def _collect_and_push(base: str, key: str, topic: str, dry_run: bool, api_key: str, state_path: Path, journal: dict) -> int:
    data = read_usage(api_key)
    title, subtitle, blocks, body = build_state(data)
    log(body)

    observed_at_ms = int(time.time() * 1000)
    fresh = _int_env("FRESH_FOR_SECONDS", 3600, 0, 604800)
    payload = {
        "mode": "state",
        "schema_version": 1,
        "topic_key": topic,
        "title": title,
        "subtitle": subtitle,
        "body": body,
        "blocks": blocks,
        "observed_at_ms": observed_at_ms,
        "ttl": _int_env("BEACON_TTL", 604800, 0, 604800),
        "group": _env("BEACON_GROUP", "opencode"),
        "priority": _int_env("BEACON_PRIORITY", 0, 0, 10),
    }
    if fresh:
        # 新鲜度不能超过有效 TTL（ttl=0 时服务端按默认七天算），否则服务端会拒绝。
        payload["fresh_for_seconds"] = min(fresh, payload["ttl"] or 604800)

    if dry_run:
        log("DRY_RUN 模式，不实际上报。请求内容如下：")
        print(json.dumps(dict(payload, revision="<查询后分配>"), ensure_ascii=False, indent=2), flush=True)
        return 0

    fingerprint = _display_fingerprint(payload)
    age = observed_at_ms // 1000 - journal.get("reported_at", 0)
    if not journal.get("pending") and journal.get("fingerprint") == fingerprint and 0 <= age < _report_interval(payload):
        if journal.get("failures") or journal.get("retry_at"):
            journal.update(failures=0, retry_at=0)
            _save_journal(state_path, journal)
        log("展示数值未变化，跳过上报；最长 30 分钟保鲜")
        return 0

    # 上一次异常退出留下的请求先补发，避免版本号被跳过。
    if isinstance(journal.get("pending"), dict):
        log("补发上次未确认的请求")
        pending_status, _, _ = http_json(f"{base}/api/v1/push", method="POST", headers={"Authorization": f"Bearer {key}"}, payload=journal["pending"], timeout=25.0, retries=2)
        if pending_status == 400:
            log("旧请求内容已被拒绝，改用本次采集及配置重新上报")
        elif pending_status not in (200, 409):
            fail(3, f"补发请求失败：HTTP {pending_status}，进入退避")

    server_revision, exists = topic_revision(base, key, topic)
    if not exists:
        fail(1, f"数据主题 {topic} 还没创建：请在 App「服务器管理 → 数据主题」新建，并把标识填成 {topic}（或用 TOPIC_KEY 改成已创建的主题）")
    revision = max(int(journal.get("revision") or 0), server_revision) + 1
    payload["revision"] = revision

    journal.update(revision=revision, pending=payload)
    _save_journal(state_path, journal)

    status, result, _ = http_json(f"{base}/api/v1/push", method="POST", headers={"Authorization": f"Bearer {key}"}, payload=payload, timeout=25.0, retries=2)

    if status == 409:
        # 版本冲突：通常是对服务端版本判断落后（同一主题有另一个写入方），重查一次再提交。
        log("服务端版本冲突，重新查询后重试一次")
        server_revision, exists = topic_revision(base, key, topic)
        if not exists:
            fail(1, f"数据主题 {topic} 在上报过程中被删除了，请重新创建")
        revision = max(revision, server_revision) + 1
        payload["revision"] = revision
        journal.update(revision=revision, pending=payload)
        _save_journal(state_path, journal)
        status, result, _ = http_json(f"{base}/api/v1/push", method="POST", headers={"Authorization": f"Bearer {key}"}, payload=payload, timeout=25.0, retries=2)

    if status == 200:
        log(f"上报成功：revision {result.get('revision', revision)}，{len(blocks)} 个数据块")
        journal.pop("pending", None)
        journal.update(revision=revision, fingerprint=fingerprint, reported_at=observed_at_ms // 1000, failures=0, retry_at=0)
        _save_journal(state_path, journal)
        return 0

    detail = json.dumps(result, ensure_ascii=False)[:400] if result else ""
    hints = {
        400: "上报内容不合法（主题标识、块数量或字段超限）",
        401: "推送密钥无效或已被撤销，请在 App 里重新复制",
        404: "数据主题不存在，请先在 App「服务器管理 → 数据主题」创建",
        429: "上报频率超限，稍后重试",
        507: "服务端存储已满",
    }
    hint = hints.get(status, "")
    fail(3, f"上报失败：HTTP {status} {detail}{('；' + hint) if hint else ''}")
    return 3


def _save_journal(path: Path, journal: dict) -> None:
    try:
        _write_json(path, journal)
    except OSError as exc:
        log(f"写入版本日志失败（不影响上报）：{exc}")


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except KeyboardInterrupt:
        raise SystemExit(130)
