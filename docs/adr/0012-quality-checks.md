# 12. Quality checks enforced in CI

Date: 2026-12-09 · Status: accepted

## Decision
Every push runs, and fails on:
- `ruff` on `scripts/`,
- `ktlint` (rules in `.editorconfig`; `gradle ktlintFormat` fixes most),
- JVM unit tests on the full generated dictionaries,
- JaCoCo coverage of `engine/`: at least 90% of lines and 70% of branches (`scripts/check_coverage.py`),
- Android lint errors (`gradle lintDebug`; warnings are reported, not fatal).

Reports are uploaded as the `mirabelle-reports` artifact.

## Consequences
Logic that needs tests goes into `engine/`. The service is checked on the phone.
