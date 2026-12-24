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
uv run --locked scripts/generate_dictionaries.py   # full EN/FR dictionaries into res/raw
uv run scripts/generate_bigrams.py --holdout build/heldout   # next-word chains (downloads Tatoeba)
MIRABELLE_FULL_DATA=1 MIRABELLE_CONTEXT_SENTENCES=build/heldout gradle testDebugUnitTest createDebugUnitTestCoverageReport
python3 scripts/check_coverage.py                  # engine coverage thresholds
gradle mutationTest                                # Pitest on the engine (seed dictionaries)
python3 scripts/check_mutation.py                  # engine mutation score threshold
python3 scripts/check_spec_trace.py                # every test names its spec IDs; every U/C rule has a test
python3 scripts/preview_personal_words.py <log>    # words the personal dictionary would learn from a usage log (never commit the log)
gradle ktlintCheck      # or ktlintFormat to fix
gradle lintDebug
uvx ruff@0.8.4 check scripts
gradle assembleDebug assembleRelease
```
Do not commit the generated `res/raw` files: the repo keeps small seed dictionaries and no
next-word chains. After generating, go back to them with:
```bash
git checkout -- app/src/main/res/raw/en_words.txt app/src/main/res/raw/fr_words.txt && rm -f app/src/main/res/raw/en_next.txt app/src/main/res/raw/fr_next.txt
```
`scripts/generate_dictionaries.py.lock` pins the dictionary script's dependencies with their
hashes; after changing them in the script, run `uv lock --script scripts/generate_dictionaries.py`.

## CI
`.github/workflows/build-apk.yml` runs on pushes to `main` or `master`, on pull requests and when
started by hand. It runs the commands above except `ktlintFormat` and `preview_personal_words.py`.
Runs on `main` wait for each other, so releases come out in order; a new push to a pull request
cancels its running build.

The `build` job has no signing secrets and uploads `mirabelle-reports` (tests, coverage, lint) and
`mirabelle-generated-raw` (generated dictionaries and next-word chains). It also checks:
- on a pull request, that `versionName` has no `v<version>` tag and that `versionCode` is greater
  than on the base branch;
- with `aapt2 dump permissions`, that the built release APK, all libraries' manifests merged in,
  does not ask for `android.permission.INTERNET`.

The `mutation` job runs Pitest on the engine and uploads `mirabelle-mutation`; both jobs write
their coverage and mutation tables to the run's summary page.

Debug builds always use Android's debug key, and release builds remain unsigned unless the
personal signing environment variables are set. The keyboard's release build is shrunk by R8 (not
obfuscated, so crash lines stay readable).

On `main`, once both `build` and `mutation` succeed, two jobs release the version:
- `sign` downloads `mirabelle-generated-raw`, signs the keyboard's release APK with the personal
  signing key and uploads `mirabelle-<version>` (`mirabelle-<version>.apk`). It can only read the
  repository.
- `publish` tags `v<version>` and publishes a GitHub release with that APK, unless that version is
  already released. It fails if the tag exists on another commit. It is the only job that can write
  to the repository, and it runs no Gradle and has no signing secrets.

No debug APK is published on releases. Bump `versionName` and `versionCode` in
`app/build.gradle.kts` for each build. Actions are pinned by commit, and uv by version and checksum.
Robolectric's Android jars are cached between runs (Maven Central rate-limits their download).

## Tests
- Trust: a pull request is merged once CI is green, so CI checks every requirement marked U or C
  in the spec (`check_spec_trace.py` fails on one with no test) and never skips the corpus tests.
- A behaviour seen wrong on the phone becomes a corpus case made up to be like it, never the
  words from the log: a typo in `AutocorrectCorpusTest`, a word or sentence typed with both
  languages in `AutoLanguageCorpusTest`.
- Coverage (JaCoCo, `enableUnitTestCoverage`): engine ≥ 95% lines, ≥ 85% branches.
- Mutation testing (Pitest, `gradle mutationTest`): flips comparisons, swaps arithmetic, drops
  calls in the compiled engine and runs the engine tests against each change; at least 80% must
  make a test fail. It runs on the seed dictionaries and leaves out the tests that need the full
  ones (`AutocorrectCorpusTest`, `AutoLanguageCorpusTest`, `ContextModelTest`), so rules are pinned
  by small tests on dictionaries made for them (`PredictorRulesTest`, `SwipeTest`). Survivors
  are listed per line in `app/build/reports/pitest/index.html`.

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
