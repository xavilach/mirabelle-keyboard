# /// script
# requires-python = ">=3.11"
# ///
"""Prints line/branch coverage from the JaCoCo report of the JVM tests and fails when the word
engine (com/mirabelle/keyboard/engine) drops below the thresholds below.

The engine is pure Kotlin and fully unit-tested; the Android service is checked on the phone
(usage log), so it has no threshold.

    gradle createDebugUnitTestCoverageReport
    python3 scripts/check_coverage.py [path/to/report.xml]
"""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

REPORT = Path("app/build/reports/coverage/test/debug/report.xml")
ENGINE = "com/mirabelle/keyboard/engine"
MIN_LINE = 90.0    # percent
MIN_BRANCH = 70.0  # percent


def pct(node, kind: str) -> tuple[float, int, int]:
    for c in node.findall("counter"):
        if c.get("type") == kind:
            missed, covered = int(c.get("missed")), int(c.get("covered"))
            total = missed + covered
            return (100.0 * covered / total if total else 100.0), covered, total
    return 100.0, 0, 0


def main() -> int:
    path = Path(sys.argv[1]) if len(sys.argv) > 1 else REPORT
    root = ET.parse(path).getroot()
    line, _, _ = pct(root, "LINE")
    branch, _, _ = pct(root, "BRANCH")
    print(f"whole app: {line:.1f}% lines, {branch:.1f}% branches")
    engine = None
    for package in root.findall("package"):
        name = package.get("name")
        pl, cov, tot = pct(package, "LINE")
        pb, _, _ = pct(package, "BRANCH")
        print(f"  {name}: {pl:.1f}% lines ({cov}/{tot}), {pb:.1f}% branches")
        if name == ENGINE:
            engine = (pl, pb)
    if engine is None:
        print(f"no coverage for {ENGINE}")
        return 1
    ok = engine[0] >= MIN_LINE and engine[1] >= MIN_BRANCH
    print(f"engine: {engine[0]:.1f}% lines (min {MIN_LINE}), {engine[1]:.1f}% branches (min {MIN_BRANCH}): "
          + ("ok" if ok else "TOO LOW"))
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
