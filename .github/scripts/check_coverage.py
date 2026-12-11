#!/usr/bin/env python3
"""Fail when a JaCoCo XML report is below the configured floors."""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path


def counter(root: ET.Element, kind: str) -> tuple[int, int]:
    for item in root.findall("counter"):
        if item.get("type") == kind:
            return int(item.get("missed", 0)), int(item.get("covered", 0))
    return 0, 0


def main() -> int:
    if len(sys.argv) != 4:
        print("usage: check_coverage.py <report.xml> <instruction-floor> <branch-floor>", file=sys.stderr)
        return 2

    report = Path(sys.argv[1])
    instruction_floor = int(sys.argv[2])
    branch_floor = int(sys.argv[3])
    if not report.is_file():
        print(f"coverage report not found: {report}", file=sys.stderr)
        return 2

    root = ET.parse(report).getroot()
    missed_i, covered_i = counter(root, "INSTRUCTION")
    missed_b, covered_b = counter(root, "BRANCH")
    instruction = 100.0 * covered_i / (covered_i + missed_i) if covered_i + missed_i else 0.0
    branch = 100.0 * covered_b / (covered_b + missed_b) if covered_b + missed_b else 0.0

    print(f"instruction coverage: {instruction:.1f}% (floor {instruction_floor}%)")
    print(f"branch coverage:      {branch:.1f}% (floor {branch_floor}%)")

    failed = False
    if instruction < instruction_floor:
        print(f"::error::instruction coverage {instruction:.1f}% is below {instruction_floor}%")
        failed = True
    if branch < branch_floor:
        print(f"::error::branch coverage {branch:.1f}% is below {branch_floor}%")
        failed = True
    return 1 if failed else 0


if __name__ == "__main__":
    raise SystemExit(main())
