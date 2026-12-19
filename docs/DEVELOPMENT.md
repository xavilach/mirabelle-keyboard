# Development

## Layout
- `app/src/main/java/com/mirabelle/keyboard/engine/`: the word engine, pure Kotlin (no Android). Everything
  testable lives here: `DeterministicPredictor`, `NextWordModel`, `Sequences`, `ContextAccents`,
  `KeyLayouts`/`KeyGeometry`, `TuningConfig`.
- `app/src/main/java/com/mirabelle/keyboard/`: the Android side (service, settings, typing test, logger).
- `app/src/test/.../engine/`: JVM tests. The corpus tests (`AutocorrectCorpusTest`,
  `AutoLanguageCorpusTest`, `ContextModelTest`) need the full dictionaries (`FullData`); with the
  seed files in the repo they are skipped, and with `MIRABELLE_FULL_DATA=1` (CI) they fail
  instead.
- `scripts/`: dictionary and next-word builders (`uv run`), coverage/mutation/spec-trace checks and personal-words preview.
- `docs/`: [SPEC](SPEC.md), [FEATURES](FEATURES.md), [USAGE_LOG](USAGE_LOG.md).

## Commands
```bash
uv run scripts/generate_dictionaries.py            # full EN/FR dictionaries into res/raw
uv run scripts/generate_bigrams.py --holdout build/heldout   # next-word chains (downloads Tatoeba)
MIRABELLE_FULL_DATA=1 MIRABELLE_CONTEXT_SENTENCES=build/heldout gradle testDebugUnitTest createDebugUnitTestCoverageReport
python3 scripts/check_coverage.py                  # engine coverage thresholds
gradle mutationTest                                # Pitest on the engine (seed dictionaries)
python3 scripts/check_mutation.py                  # engine mutation score threshold
python3 scripts/check_spec_trace.py                # every test names its spec IDs; every U/C rule has a test
python3 scripts/preview_personal_words.py <log>    # words the personal dictionary would learn from a usage log (never commit the log)
gradle ktlintCheck      # or ktlintFormat to fix
gradle lintDebug
uvx ruff check scripts
gradle assembleDebug assembleRelease
```
Do not commit the generated `res/raw` files: the repo keeps small seed files
(`git checkout app/src/main/res/raw` after generating).

## CI
`.github/workflows/build-apk.yml` runs all of the above on every push and pull request without
signing secrets, uploading `mirabelle-reports` (tests, coverage, lint) and
`mirabelle-generated-raw` (generated dictionaries and next-word chains). A second job runs Pitest
on the engine and uploads `mirabelle-mutation`; both write their coverage and mutation tables to
the run's summary page. Debug builds always use Android's debug key, and release builds remain
unsigned unless the personal signing environment variables are set. The keyboard's release build
is shrunk by R8 (not obfuscated, so crash lines stay readable); the updater's release build is
left unshrunk to avoid Play Protect false positives.

## Tests
- Trust: a pull request is merged once CI is green, so CI checks every requirement marked U or C
  in the spec (`check_spec_trace.py` fails on one with no test) and never skips the corpus tests.
- A behaviour seen wrong on the phone becomes a corpus case made up to be like it, never the
  words from the log: a typo in `AutocorrectCorpusTest`, a word or sentence typed with both
  languages in `AutoLanguageCorpusTest`.
- Coverage (JaCoCo, `enableUnitTestCoverage`): engine ≥ 95% lines, ≥ 85% branches.
- Mutation testing (Pitest, `gradle mutationTest`): flips comparisons, swaps arithmetic, drops
  calls in the compiled engine and runs the engine tests against each change; at least 80% must
  make a test fail. It runs on the seed dictionaries and leaves out `AutocorrectCorpusTest`, so
  rules are pinned by small tests on dictionaries made for them (`PredictorRulesTest`, `SwipeTest`).
  Survivors are listed per line in `app/build/reports/pitest/index.html`.
On `main`, once both `build` and `mutation` succeed, the `release` job downloads
`mirabelle-generated-raw`, signs the keyboard and updater release APKs with the personal signing
key, uploads `mirabelle-<version>` (`mirabelle-<version>.apk` and
`mirabelle-updater-<version>.apk`), tags `v<version>` (the keyboard's version) and publishes a
GitHub release with those two release APKs, unless that version is already released. No debug APK
is published on releases. Bump `versionName` in `app/build.gradle.kts` for each build, and in
`updater/build.gradle.kts` when the updater changes: the updater offers whichever of the two is
newer than the phone's.
Robolectric's Android jars are cached between runs (Maven Central rate-limits their download).

## Changing behaviour
Spec → test → code.
1. Check the rules in `CLAUDE.md`.
2. Spec: add or edit the requirement in `docs/SPEC.md`.
3. Test: write a test whose first line is `// Spec: <ID>`. Put logic in `engine/` so it can be
   tested on the JVM. A missed typo gets a made-up typo of the same kind in `AutocorrectCorpusTest`.
4. Code: make the test pass.
5. Update `docs/FEATURES.md` (and `docs/USAGE_LOG.md` for new events).
6. Bump `versionCode`/`versionName` in `app/build.gradle.kts`.
7. Merge to `main` once CI is green: one pull request per build or small change, and the next
   change starts from `main`. No long-lived branches.
