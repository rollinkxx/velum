#!/usr/bin/env python3
"""Meringkas log audit stabilitas (baris JSON bertag VelumAudit) menjadi markdown.

Dipakai workflow `vpn-stability-audit.yml`: menulis tabel ke stdout dan, bila
GITHUB_STEP_SUMMARY tersedia, ke ringkasan job. Kegagalan parsing satu baris
tidak boleh menggagalkan job; baris itu dilaporkan sebagai `RAW`.
"""
import glob
import json
import os
import sys

LOG_GLOB = "build/stability-audit/logcat-*.txt"
RESULT_GLOB = "build/stability-audit/results/TEST-*.xml"

METRIC_KEYS = (
    "connectMs",
    "recoveryMs",
    "deteksiMs",
    "autoReconnectMs",
    "sukses",
    "total",
    "metode",
    "endpoint",
    "tunnel",
    "wasUp",
)


def parse_events(paths):
    events, raw = [], []
    for path in paths:
        with open(path, encoding="utf-8", errors="replace") as handle:
            for line in handle:
                start = line.find('{"scenario"')
                if start < 0:
                    continue
                try:
                    events.append(json.loads(line[start:]))
                except json.JSONDecodeError:
                    raw.append(line.strip())
    return events, raw


def fmt(value):
    if value is None:
        return "-"
    if isinstance(value, bool):
        return "true" if value else "false"
    return str(value)


def main():
    events, raw = parse_events(sorted(glob.glob(LOG_GLOB)))
    lines = ["## Ringkasan audit stabilitas", ""]

    if not events:
        lines.append("Tidak ada baris `VelumAudit` yang tertangkap. Lihat artefak logcat.")
    else:
        lines.append("| Skenario | Fase | Kejadian | Tunnel | Umur handshake (ms) | Metrik |")
        lines.append("|---|---|---|---|---|---|")
        for event in events:
            metrics = ", ".join(
                f"{key}={fmt(event[key])}" for key in METRIC_KEYS if key in event
            )
            lines.append(
                "| {s} | {p} | {e} | {t} | {h} | {m} |".format(
                    s=fmt(event.get("scenario")),
                    p=fmt(event.get("phase")),
                    e=fmt(event.get("event")),
                    t=fmt(event.get("tunnel")),
                    h=fmt(event.get("handshakeAgeMs")),
                    m=metrics or "-",
                )
            )

    if raw:
        lines += ["", "### Baris tidak dapat di-parse", "```", *raw[:20], "```"]

    results = []
    for path in sorted(glob.glob(RESULT_GLOB)):
        try:
            import xml.etree.ElementTree as ET

            for case in ET.parse(path).getroot().iter("testcase"):
                status = "PASS"
                if case.find("failure") is not None:
                    status = "FAIL"
                elif case.find("error") is not None:
                    status = "ERROR"
                elif case.find("skipped") is not None:
                    status = "SKIP"
                results.append(f"{status} {case.get('classname')}#{case.get('name')}")
        except Exception as error:  # noqa: BLE001 - laporan tidak boleh gagal karena XML rusak
            results.append(f"RAW {path}: {error}")

    if results:
        lines += ["", "### Hasil instrumentasi", "```", *results, "```"]

    report = "\n".join(lines) + "\n"
    sys.stdout.write(report)

    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as handle:
            handle.write(report)


if __name__ == "__main__":
    main()
