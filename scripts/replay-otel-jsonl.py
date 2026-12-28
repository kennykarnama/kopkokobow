#!/usr/bin/env python3
"""
Replay Koperasi DHS OpenTelemetry OTLP/JSON log files (from a .zip support bundle
or a local telemetry directory) into a local OTLP/HTTP collector such as Grafana otel-lgtm.

Uses Python 3 standard library only (no pip dependencies required).

Usage:
  python3 scripts/replay-otel-jsonl.py ~/.kopkokobow/telemetry
  python3 scripts/replay-otel-jsonl.py ~/Desktop/kopds-telemetri-laptop-bendahara-20261228.zip
  python3 scripts/replay-otel-jsonl.py path/to/bundle.zip --endpoint http://localhost:4318
"""
from __future__ import annotations

import argparse
import json
import sys
import urllib.error
import urllib.request
import zipfile
from pathlib import Path

SIGNAL_CONFIG = {
    "otel-traces.jsonl": ("resourceSpans", "/v1/traces"),
    "otel-logs.jsonl": ("resourceLogs", "/v1/logs"),
    "otel-metrics.jsonl": ("resourceMetrics", "/v1/metrics"),
}


def post_otlp_json(url: str, payload: dict) -> int:
    data = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(
        url,
        data=data,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=15) as resp:
        return resp.status


def replay_lines(lines: list[str], wrapper_key: str, url: str, label: str) -> tuple[int, int]:
    sent = 0
    failed = 0
    batch: list[dict] = []

    def flush():
        nonlocal sent, failed, batch
        if not batch:
            return
        try:
            post_otlp_json(url, {wrapper_key: batch})
            sent += len(batch)
        except (urllib.error.URLError, TimeoutError, OSError) as exc:
            failed += len(batch)
            print(f"  [ERROR] {label} -> {url}: {exc}", file=sys.stderr)
        batch = []

    for raw in lines:
        raw = raw.strip()
        if not raw:
            continue
        try:
            obj = json.loads(raw)
        except json.JSONDecodeError:
            failed += 1
            continue

        if wrapper_key in obj and isinstance(obj[wrapper_key], list):
            batch.extend(obj[wrapper_key])
        else:
            batch.append(obj)

        if len(batch) >= 50:
            flush()

    flush()
    return sent, failed


def load_sources(target: Path) -> dict[str, list[str]]:
    sources: dict[str, list[str]] = {}
    if target.is_file() and target.suffix.lower() == ".zip":
        with zipfile.ZipFile(target, "r") as zf:
            for member in zf.namelist():
                base = Path(member).name
                if base in SIGNAL_CONFIG:
                    sources[base] = zf.read(member).decode("utf-8", errors="replace").splitlines()
            if "system-info.txt" in zf.namelist():
                print("=== system-info.txt ===")
                print(zf.read("system-info.txt").decode("utf-8", errors="replace"))
    elif target.is_dir():
        for base in SIGNAL_CONFIG:
            p = target / base
            if not p.exists():
                p = target / "telemetry" / base
            if p.is_file():
                sources[base] = p.read_text(encoding="utf-8", errors="replace").splitlines()
    else:
        raise FileNotFoundError(f"Path tidak ditemukan atau bukan folder/.zip: {target}")
    return sources


def main() -> int:
    parser = argparse.ArgumentParser(description="Replay Koperasi DHS OTLP/JSON telemetry into Grafana/Tempo/Loki.")
    parser.add_argument("source", help="Path ke folder telemetry atau file .zip paket diagnostik")
    parser.add_argument("--endpoint", default="http://localhost:4318", help="Base OTLP/HTTP endpoint (default: http://localhost:4318)")
    args = parser.parse_args()

    endpoint = args.endpoint.rstrip("/")
    target = Path(args.source).expanduser()
    sources = load_sources(target)

    if not sources:
        print("Tidak ada file otel-traces.jsonl / otel-logs.jsonl / otel-metrics.jsonl ditemukan.", file=sys.stderr)
        return 1

    total_sent = 0
    total_failed = 0
    for base, (wrapper_key, path) in SIGNAL_CONFIG.items():
        if base not in sources:
            continue
        url = endpoint + path
        sent, failed = replay_lines(sources[base], wrapper_key, url, base)
        total_sent += sent
        total_failed += failed
        print(f"Replayed {base}: {sent} record terkirim, {failed} gagal -> {url}")

    print(f"\nSelesai! Total terkirim: {total_sent}, gagal: {total_failed}.")
    print("Buka Grafana Explore untuk melihat trace/log/metrik: http://localhost:3000/explore")
    return 0 if total_failed == 0 else 2


if __name__ == "__main__":
    raise SystemExit(main())
