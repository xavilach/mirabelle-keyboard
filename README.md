# Mirabelle

An offline English/French keyboard for Android (QWERTY, AZERTY or BÉPO, configurable per language
and for both), with deterministic autocorrect that only changes a word when the fix is shown first.

- [docs/SPEC.md](docs/SPEC.md): what it does (spec → test → code)
- [docs/FEATURES.md](docs/FEATURES.md): where the code is
- [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md): build, test, lint
- [docs/USAGE_LOG.md](docs/USAGE_LOG.md): the typing-test-only on-device log
- [CLAUDE.md](CLAUDE.md): rules for AI assistants

Settings → Setup has a "Check for updates" button that opens this repository's latest GitHub
release in the system browser, so the keyboard never needs the internet.

CI builds the dictionaries and next-word data, runs the checks and tests, and uploads the keyboard APK.

## Data and credits

The dictionaries and next-word data are built from:

- [wordfreq](https://github.com/rspeer/wordfreq) by Robyn Speer: word frequencies. The code is
  under Apache-2.0; its data may be redistributed under
  [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) and draws on, among others,
  Wikipedia, OpenSubtitles, SUBTLEX (Marc Brysbaert et al.), the Leeds Internet Corpus, ParaCrawl
  and [Google Books Ngrams](http://books.google.com/ngrams).
- [Tatoeba](https://tatoeba.org): the English and French sentences whose word pairs are counted,
  under [CC BY 2.0 FR](https://creativecommons.org/licenses/by/2.0/fr/).
