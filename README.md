# Mirabelle

An offline English/French keyboard for Android (QWERTY, AZERTY or BÉPO, configurable per language
and for both), with deterministic autocorrect that only changes a word when the fix is shown first.

- [docs/SPEC.md](docs/SPEC.md): what it does (spec → test → code)
- [docs/FEATURES.md](docs/FEATURES.md): where the code is
- [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md): build, test, lint
- [docs/USAGE_LOG.md](docs/USAGE_LOG.md): the typing-test-only on-device log
- [CLAUDE.md](CLAUDE.md): rules for AI assistants

`updater/` is a separate app, Mirabelle updater, that checks GitHub for new releases of the
keyboard (and of itself) and opens their release APKs in the system browser, so the keyboard never
needs the internet.

CI builds the dictionaries and next-word data, runs the checks and tests, and uploads the keyboard and updater APKs.
