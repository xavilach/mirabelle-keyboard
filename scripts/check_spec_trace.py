"""Check that every JVM test names the requirements it checks.

Each `@Test` function starts with a `// Spec: K-1, W-3` line naming IDs from docs/SPEC.md.
Fails if a test has no such line, names an ID the spec does not have, if an ID is listed twice,
or if a requirement checked by U (unit test) or C (corpus) has no test naming it. Prints which
tests check each requirement, also to the CI run's summary page.
"""

import os

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SPEC = ROOT / "docs" / "SPEC.md"
TESTS = [ROOT / "app" / "src" / "test", ROOT / "updater" / "src" / "test"]

ID = r"[A-Z]-\d+"
TEST_FUN = re.compile(r"@Test\s+fun (\w+)\([^)]*\)[^{]*\{\s*(// Spec: ([^\n]*))?")


ROW = re.compile(rf"(?m)^\| ({ID}) \| .* \| ([^|]*) \|$")


def spec_rows() -> list[tuple[str, set[str]]]:
    """Each requirement's ID and its check letters (U, C, P, L, R)."""
    rows = []
    for req, check in ROW.findall(SPEC.read_text(encoding="utf-8")):
        rows.append((req, set(re.findall(r"\b[UCPLR]\b", check))))
    return rows


def main() -> int:
    rows = spec_rows()
    ids = [req for req, _ in rows]
    checks = dict(rows)
    known = set(ids)
    tested: dict[str, list[str]] = {i: [] for i in ids}
    errors = [f"{req} is listed twice in docs/SPEC.md" for req in sorted(known) if ids.count(req) > 1]
    errors += [f"{req} has no check (U, C, P, L or R)" for req, check in rows if not check]
    for path in sorted(p for tests in TESTS for p in tests.rglob("*.kt")):
        for match in TEST_FUN.finditer(path.read_text(encoding="utf-8")):
            name, tag = match.group(1), match.group(3)
            where = f"{path.stem}.{name}"
            if not tag or not tag.strip():
                errors.append(f"{where}: no '// Spec:' line")
                continue
            found = re.findall(ID, tag)
            if not found:
                errors.append(f"{where}: '// Spec:' line has no requirement IDs: {tag!r}")
                continue
            for req in found:
                if req in known:
                    tested[req].append(where)
                else:
                    errors.append(f"{where}: {req} is not in docs/SPEC.md")
    for req in ids:
        print(f"{req:5} {''.join(sorted(checks[req])):4} {', '.join(tested[req]) or '-'}")
        if checks[req] & {"U", "C"} and not tested[req]:
            errors.append(f"{req} is checked by a unit test or corpus (U, C) but no test names it")
    untested = [req for req in ids if not tested[req]]
    print(f"\nNot checked by a JVM test ({len(untested)}, phone, lint or review): {' '.join(untested)}")
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a", encoding="utf-8") as out:
            out.write("### Spec trace\n\n| ID | Check | Tests |\n|---|---|---|\n")
            for req in ids:
                names = ", ".join(sorted({t.split(".")[0] for t in tested[req]})) or "-"
                out.write(f"| {req} | {' '.join(sorted(checks[req]))} | {len(tested[req])} ({names}) |\n")
    for error in errors:
        print(f"ERROR {error}")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
