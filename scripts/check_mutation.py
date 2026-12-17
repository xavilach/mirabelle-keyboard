# /// script
# requires-python = ">=3.11"
# ///
"""Prints the Pitest mutation score of the word engine, per file, and fails below MIN_SCORE.

A mutant is a small change to the compiled engine (a flipped comparison, a removed call, a
changed constant); it is killed when a JVM test fails on it. Score = killed / all mutants,
mutants that no test reaches included.

    gradle mutationTest
    python3 scripts/check_mutation.py [path/to/mutations.xml]

With GITHUB_STEP_SUMMARY set (CI), the table is also written to the job summary.
"""
import os
import sys
import xml.etree.ElementTree as ET
from collections import Counter, defaultdict
from pathlib import Path

REPORT = Path("app/build/reports/pitest/mutations.xml")
MIN_SCORE = 80.0  # percent
KILLED = {"KILLED", "TIMED_OUT", "MEMORY_ERROR"}


def main() -> int:
    path = Path(sys.argv[1]) if len(sys.argv) > 1 else REPORT
    by_file: dict[str, Counter] = defaultdict(Counter)
    for m in ET.parse(path).getroot().findall("mutation"):
        status = m.get("status", "")
        by_file[m.findtext("sourceFile", "?")]["killed" if status in KILLED else status.lower()] += 1
    if not by_file:
        print(f"no mutants in {path}")
        return 1
    rows = []
    for name, c in sorted(by_file.items()):
        total = sum(c.values())
        other = total - c["killed"] - c["survived"] - c["no_coverage"]
        rows.append((name, c["killed"], total, c["survived"], c["no_coverage"], other))
    killed = sum(r[1] for r in rows)
    total = sum(r[2] for r in rows)
    score = 100.0 * killed / total
    ok = score >= MIN_SCORE

    lines = ["| File | Killed | Score | Survived | No test | Other |", "|---|---:|---:|---:|---:|---:|"]
    for name, k, t, s, n, o in rows:
        lines.append(f"| {name} | {k}/{t} | {100.0 * k / t:.0f}% | {s} | {n} | {o} |")
    verdict = f"engine mutation score: {score:.1f}% ({killed}/{total}, min {MIN_SCORE}): " + ("ok" if ok else "TOO LOW")
    print("\n".join(lines))
    print(verdict)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as f:
            f.write("## Mutation testing (Pitest)\n\n" + "\n".join(lines) + f"\n\n{verdict}\n")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
