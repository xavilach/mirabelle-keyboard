"""Check that every JVM test names the requirements it checks.

Each `@Test` function starts with a `// Spec: K-1, W-3` line naming IDs from docs/SPEC.md.
Fails if a test has no such line or names an ID the spec does not have. Prints which tests
check each requirement and which requirements no test checks yet.
"""

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SPEC = ROOT / "docs" / "SPEC.md"
TESTS = [ROOT / "app" / "src" / "test", ROOT / "updater" / "src" / "test"]

ID = r"[A-Z]-\d+"
TEST_FUN = re.compile(r"@Test\s+fun (\w+)\([^)]*\)[^{]*\{\s*(// Spec: ([^\n]*))?")


def spec_ids() -> list[str]:
    return re.findall(rf"(?m)^\| ({ID}) \|", SPEC.read_text(encoding="utf-8"))


def main() -> int:
    ids = spec_ids()
    known = set(ids)
    tested: dict[str, list[str]] = {i: [] for i in ids}
    errors = []
    for path in sorted(p for tests in TESTS for p in tests.rglob("*.kt")):
        for match in TEST_FUN.finditer(path.read_text(encoding="utf-8")):
            name, tag = match.group(1), match.group(3)
            where = f"{path.stem}.{name}"
            if not tag:
                errors.append(f"{where}: no '// Spec:' line")
                continue
            for req in re.findall(ID, tag):
                if req in known:
                    tested[req].append(where)
                else:
                    errors.append(f"{where}: {req} is not in docs/SPEC.md")
    for req in ids:
        print(f"{req:5} {', '.join(tested[req]) or '-'}")
    untested = [req for req in ids if not tested[req]]
    print(f"\nNo test yet ({len(untested)}): {' '.join(untested)}")
    for error in errors:
        print(f"ERROR {error}")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())
