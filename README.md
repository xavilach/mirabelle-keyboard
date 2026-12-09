# Mirabelle

An offline English/French keyboard for Android (QWERTY for English, AZERTY for French), built
for one phone, a Pixel 7 Pro. It used to be called T9Bilingual, and the package id is still
`com.t9bilingual.ime` so new builds install over old ones.

- [docs/SPEC.md](docs/SPEC.md): what it does
- [docs/FEATURES.md](docs/FEATURES.md): where the code is
- [docs/adr/](docs/adr/): why
- [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md): build, test, lint
- [CLAUDE.md](CLAUDE.md): rules for AI assistants

CI builds the dictionaries and next-word data, runs the checks and tests, and uploads the APK.
