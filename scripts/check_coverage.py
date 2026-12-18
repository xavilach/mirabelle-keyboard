# /// script
# requires-python = ">=3.11"
# ///
"""Prints line/branch coverage from the JaCoCo report of the JVM tests and fails when the word
engine (com/mirabelle/keyboard/engine) drops below the thresholds below.

The engine is pure Kotlin and fully unit-tested; the Android service is checked on the phone
(usage log), so it has no threshold.

    gradle createDebugUnitTestCoverageReport
    python3 scripts/check_coverage.py [path/to/report.xml]

With GITHUB_STEP_SUMMARY set (CI), the figures are also written to the job summary.
"""
import os
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

REPORT = Path("app/build/reports/coverage/test/debug/report.xml")
ENGINE = "com/mirabelle/keyboard/engine"
MIN_LINE = 95.0    # percent
MIN_BRANCH = 85.0  # percent


def pct(node, kind: str) -> tuple[float, int, int] | None:
    for c in node.findall("counter"):
        if c.get("type") == kind:
            missed, covered = int(c.get("missed")), int(c.get("covered"))
            total = missed + covered
            if total == 0:
                return None
            return (100.0 * covered / total), covered, total
    return None


def main() -> int:
    path = Path(sys.argv[1]) if len(sys.argv) > 1 else REPORT
    root = ET.parse(path).getroot()
    line_info = pct(root, "LINE")
    branch_info = pct(root, "BRANCH")
    if line_info is None or branch_info is None:
        print("missing LINE or BRANCH counter in JaCoCo report")
        return 1
    line, _, _ = line_info
    branch, _, _ = branch_info
    print(f"whole app: {line:.1f}% lines, {branch:.1f}% branches")
    table = ["| Package | Lines | Branches |", "|---|---:|---:|", f"| whole app | {line:.1f}% | {branch:.1f}% |"]
    engine = None
    for package in root.findall("package"):
        name = package.get("name")
        pl_info = pct(package, "LINE")
        pb_info = pct(package, "BRANCH")
        if pl_info is None:
            continue
        pl, cov, tot = pl_info
        pb = pb_info[0] if pb_info is not None else 0.0
        print(f"  {name}: {pl:.1f}% lines ({cov}/{tot}), {pb:.1f}% branches")
        table.append(f"| {name} | {pl:.1f}% ({cov}/{tot}) | {pb:.1f}% |")
        if name == ENGINE:
            if pb_info is None:
                print(f"missing BRANCH counter for {ENGINE}")
                return 1
            engine = (pl, pb)
    if engine is None:
        print(f"no coverage for {ENGINE}")
        return 1
    ok = engine[0] >= MIN_LINE and engine[1] >= MIN_BRANCH
    verdict = (f"engine: {engine[0]:.1f}% lines (min {MIN_LINE}), {engine[1]:.1f}% branches (min {MIN_BRANCH}): "
               + ("ok" if ok else "TOO LOW"))
    print(verdict)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write("## Coverage (JaCoCo)\n\n" + "\n".join(table) + f"\n\n{verdict}\n")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
