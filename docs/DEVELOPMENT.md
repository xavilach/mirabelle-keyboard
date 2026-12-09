# Development

## Layout
- `app/src/main/java/com/t9bilingual/ime/engine/`: the word engine, pure Kotlin (no Android). Everything
  testable lives here: `DeterministicPredictor`, `NextWordModel`, `Sequences`, `ContextAccents`,
  `KeyLayouts`/`KeyGeometry`, `TuningConfig`.
- `app/src/main/java/com/t9bilingual/ime/`: the Android side (service, settings, emoji panel, logger).
- `app/src/test/.../engine/`: JVM tests. `AutocorrectCorpusTest` and `ContextModelTest` need the
  full dictionaries; with the seed files in the repo they are skipped.
- `scripts/`: dictionary and next-word builders (`uv run`), coverage check.
- `docs/`: [SPEC](SPEC.md), [FEATURES](FEATURES.md), [USAGE_LOG](USAGE_LOG.md), [ADRs](adr/).

## Commands
```bash
uv run scripts/generate_dictionaries.py            # full EN/FR dictionaries into res/raw
uv run scripts/generate_bigrams.py --holdout build/heldout   # next-word chains (downloads Tatoeba)
T9_CONTEXT_SENTENCES=build/heldout gradle testDebugUnitTest createDebugUnitTestCoverageReport
python3 scripts/check_coverage.py                  # engine coverage thresholds
gradle ktlintCheck      # or ktlintFormat to fix
gradle lintDebug
uvx ruff check scripts
gradle assembleDebug
```
Do not commit the generated `res/raw` files: the repo keeps small seed files
(`git checkout app/src/main/res/raw` after generating).

## CI
`.github/workflows/build-apk.yml` runs all of the above on every push and pull request and uploads
`mirabelle-<version>` (the APK, `mirabelle-<version>.apk`) and `mirabelle-reports` (tests, coverage, lint).

## Changing behaviour
1. Check the owner's rules in `CLAUDE.md` and the ADRs; add or supersede an ADR if a decision changes.
2. Put logic in `engine/` with a test. A missed typo from the usage log goes into `AutocorrectCorpusTest`.
3. Update `docs/SPEC.md`, `docs/FEATURES.md` (and `docs/USAGE_LOG.md` for new events).
4. Bump `versionCode`/`versionName` in `app/build.gradle.kts`.
