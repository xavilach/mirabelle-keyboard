"""Check that every JVM test names the requirements it checks.

Each `@Test` function starts with a `// Spec: K-1, W-3` line naming IDs from docs/SPEC.md.
Fails if a test has no such line, names an ID the spec does not have, if an ID is listed twice,
if an `@Test` is not followed by a function the script can read, or if a requirement checked by
U (unit test) or C (corpus) has no test naming it. Prints which tests check each requirement,
also to the CI run's summary page.
"""

import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SPEC = ROOT / "docs" / "SPEC.md"
TESTS = [ROOT / "app" / "src" / "test"]

ID = r"[A-Z]-\d+"
ROW = re.compile(rf"(?m)^\| ({ID}) \| .* \| ([^|]*) \|$")

# Kotlin comments, strings and characters. Names in backticks are matched first, to be kept:
# they may hold quotes or slashes.
OPAQUE = re.compile(
    r"(?P<name>`[^`\n]+`)"
    r'|"""[\s\S]*?"""+'
    r'|"(?:\\.|[^"\\\n])*"'
    r"|'(?:\\.|[^'\\\n])+'"
    r"|//[^\n]*"
    r"|/\*[\s\S]*?\*/"
)
TEST = re.compile(r"@(?:org\.junit\.)?Test\b")
TEST_LINE = re.compile(r"(?m)^[ \t]*@(?:org\.junit\.)?Test\b")
ANNOTATION = re.compile(r"\s*@[\w.:]+")
MODIFIER = re.compile(r"\s*(?:public|internal|private|protected|open|final|override|suspend|inline)\b")
FUN = re.compile(r"\s*fun\s+(?:<[^>]*>\s*)?(`[^`\n]+`|\w+)\s*")
BODY = re.compile(r"[^{=@]*([{=])")
# The first thing in a block body, or in an expression body or its lambda (`= runTest {`).
BLOCK_SPEC = re.compile(r"\s*// Spec:([^\n]*)")
EXPRESSION_SPEC = re.compile(r"(?:[^\n{/]*\{)?\s*// Spec:([^\n]*)")


def spec_rows() -> list[tuple[str, set[str]]]:
    """Each requirement's ID and its check letters (U, C, P, L, R)."""
    rows = []
    for req, check in ROW.findall(SPEC.read_text(encoding="utf-8")):
        rows.append((req, set(re.findall(r"\b[UCPLR]\b", check))))
    return rows


def blank(source: str) -> str:
    """`source` with comments, strings and characters as spaces: same length, same lines."""
    return OPAQUE.sub(lambda m: m[0] if m["name"] else re.sub(r"[^\n]", " ", m[0]), source)


def after_parens(code: str, pos: int) -> int:
    """Where the parentheses opening at `pos` (after spaces) end; `pos` if there are none."""
    start = re.compile(r"\s*\(").match(code, pos)
    if not start:
        return pos
    depth = 1
    for i in range(start.end(), len(code)):
        depth += {"(": 1, ")": -1}.get(code[i], 0)
        if depth == 0:
            return i + 1
    return pos


def read_test(source: str, code: str, pos: int) -> tuple[str, str] | None:
    """The name and `// Spec:` text ("" if none) of the function whose `@Test` ends at `pos`.

    `code` is `source` blanked, cut before the next `@Test`: a test never borrows another's
    name or line. None if no function follows.
    """
    pos = after_parens(code, pos)
    while part := ANNOTATION.match(code, pos) or MODIFIER.match(code, pos):
        pos = after_parens(code, part.end())
    fun = FUN.match(code, pos)
    if not fun:
        return None
    body = BODY.match(code, after_parens(code, fun.end()))
    if not body:
        return None
    first = BLOCK_SPEC if body[1] == "{" else EXPRESSION_SPEC
    spec = first.match(source, body.end(), len(code))
    return fun[1].strip("`"), spec[1].strip() if spec else ""


def main() -> int:
    rows = spec_rows()
    ids = [req for req, _ in rows]
    checks = dict(rows)
    known = set(ids)
    tested: dict[str, list[str]] = {i: [] for i in ids}
    errors = [f"{req} is listed twice in docs/SPEC.md" for req in sorted(known) if ids.count(req) > 1]
    errors += [f"{req} has no check (U, C, P, L or R)" for req, check in rows if not check]
    for path in sorted(p for tests in TESTS for p in tests.rglob("*.kt")):
        source = path.read_text(encoding="utf-8")
        code = blank(source)
        marks = list(TEST.finditer(code))
        ends = [mark.start() for mark in marks[1:]] + [len(code)]
        # Counted on the plain source too: a string the blanking misreads must not hide a test.
        lines = len(TEST_LINE.findall(source))
        if lines > len(marks):
            errors.append(f"{path.name}: {lines} lines start with @Test but {len(marks)} are read as tests")
        for mark, end in zip(marks, ends):
            test = read_test(source, code[:end], mark.end())
            if test is None:
                line = source.count("\n", 0, mark.start()) + 1
                errors.append(f"{path.name}:{line}: no function read after @Test")
                continue
            name, tag = test
            where = f"{path.stem}.{name}"
            if not tag:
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
