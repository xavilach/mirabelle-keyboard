# CLAUDE.md

Rules for AI assistants working on **Mirabelle** (`com.mirabelle.keyboard`), an offline
English/French Android keyboard with deterministic autocorrect. Target device: Pixel 7 Pro.
`docs/SPEC.md` lists the requirements, `docs/FEATURES.md` where the code is,
`docs/DEVELOPMENT.md` the commands.

## Repository
- Write about what the code is and does, never how it got there: no changelogs, dates, "used
  to", "now", version-by-version notes or stories from testing, in docs, comments or this file.
  The one record of versions is the release notes, `app/src/main/res/raw/release_notes.txt`:
  each version adds a `# <version>` section on top, a few short `- ` lines in the user's words,
  saying in general what changed: no example words or specific cases.
  Settings lists them (`WhatsNew`); CI publishes the newest as the GitHub release's notes, which
  the updater shows.
- Never commit private data: no usage logs (`*.jsonl`, `mirabelle-usage-*`), no sentences
  someone typed, no signing keys or passwords. A usage log only shows which corner cases to
  handle: no word seen in a log, not even one, goes into code, data lists, tests, comments,
  docs, release notes, commit messages or PR text. Test each case with a made-up example of
  the same kind (a typo case is a made-up word on its own).
- Signing: CI decodes `SIGNING_KEYSTORE_B64` and reads `SIGNING_KEYSTORE_PASSWORD`; the key
  alias is read from the keystore. Never put a key, password or alias in the repo.

## Keyboard
- One keyboard: `EN` = English, `FR` = French, `∅` = both; Space shows `EN`/`FR` (only `◂ ▸` for
  both); Enter shows the language in use small in its corner. Holding Enter opens a row `EN` `FR` `∅`, always in that order, the one in use
  highlighted (`engine/LanguageRow.kt`): slide and lift to switch; kept for the next fields. Each of EN, FR and `∅` has its own layout in
  Settings: QWERTY, AZERTY or BÉPO (defaults QWERTY for EN and `∅`, AZERTY for FR; `KeyLayouts.letters`).
  `∅` (both) sends each word to the English or
  French dictionary, chosen per word (`engine/AutoLanguage.kt`). Tap or swipe (a setting) on the same keys
  (`SwipeFrameLayout`). No other modes, no drawn pads.
- Every key does one visible thing; no hidden zones. A two-word split is a chip only.
- The keyboard has one fixed height (`@dimen/kb_body_height` plus the strip; lower on
  short screens and in landscape; times Settings' keyboard height, plus a row with the number
  row, `KeyboardSize`); nothing while typing changes its size. It must look right on 320–480dp-wide phones, any
  density, both orientations (`ScreenSizesTest`, screenshots in the reports' `screens/`).
- The strip: one row under the keys, 12dp above the system ⌄: suggestions while typing (or
  accents, selection chips, autofill); empty after a space. No buttons of its own, no digits, and no row is ever inserted between the strip
  and the keys.
- Gestures live only on keys that never start a swiped word (Space, Backspace, the symbols key,
  Enter), and each is shown on the key or by a row over the keys. Letters have tap, swipe and hold only;
  Shift (on the letters), comma and period only type.
- No digits on letter keys; Settings' number row (off by default) puts `1`–`0` above the letters. In French, accented letters show small in the key's top-right corner
  and long press opens a row of keys one key-height above (`engine/AccentRow.kt`): the letter
  under the finger, then its accents; slide sideways and lift. No greying. French accents only (à â é è ê ë î ï ô œ ù û ç, `ACCENTS_FR`);
  English offers none.
- Bottom row: symbols key `,` Space `.` Enter, weights 1.5 / 1 / 5 / 1 / 1.5, just above the
  strip. ⇧ and ⌫ are 1.5 wide so key edges line up. The symbols key always shows the mirabelle
  (small ⚙ in its corner), never a page name. A tap switches letters ↔ the alternate pages
  (opening on `123`); there Shift cycles `123` → `#+=` → emoji and shows the next page's name
  (`KeyLayouts.toggleAlternate`, `nextAlternate`). The emoji page is a key page of common text
  faces and the most used emoji (`KeyLayouts.EMOJI`).
  Number, PIN, phone and date/time fields show only a dedicated keypad (`KeypadKind`, `KeyLayouts.keypad`);
  email and URL fields put `@` or `/` in place of `,` on the bottom row on the letter page (`KeyLayouts.bottomLeftKey`);
  text fields open on the page last used in a text field.
- The mirabelle key held opens Settings; there is no menu on the keyboard. While a typing test
  session is running in its field the mirabelle key is gold-tinted (`kb_log_key`); nothing else marks it.
- Space shows `◂ EN ▸` / `◂ FR ▸` (`◂ ▸` for both), or `␣ ›word` when it will
  correct. Space types on release; sliding left/right moves the cursor one character per step
  (`SpaceSlide`) and types nothing; a press that moved no step is a tap and types its space. A Space within 150 ms of a Space that typed a space is a bounce and is
  ignored.
- Letter and bottom-row keys have no margins (the gap is an inset background): no dead zones.
- Letters, comma and period act on press. Backspace deletes a whole emoji; held, it repeats,
  then deletes whole words; slid left, it highlights whole words back (one more per step, fewer
  when sliding back) and deletes them on release.
- Look: dark only (keyboard and app), neutral greys, one mirabelle-gold accent (`kb_accent`,
  #E9B730), sans-serif, rounded keys without outlines, darker modifier keys, Enter filled with
  the accent. Likely next letters get a key in a shade of the gold accent (darkened towards black, never mixed with grey: `KeyTint`). On the alternate pages only the character keys change colour, to a lighter grey (`kb_alt_key_bg`); Shift, Backspace and the bottom row don't. There is no general usage log: input is logged only during an active
  Settings → Typing test session, kept in memory only so it stops on pause, stop, leaving Settings
  or app restart. ⇧ is a drawn
  arrow (`ic_shift_*`).
- Settings: sections that open and close (Setup, Layout, Typing, Typing test, Release notes, Developer), short
  labels and at most one plain sentence under a setting. Typing test (`TypingTest.kt`) is the
  continuous mini-game and holds Share/Save/Copy/Delete for its session log. Developer (closed by
  default) holds the series switch, the latest crash and the test fields (`TestFields.kt`).

## Corrections
- Word engine in `engine/` (pure Kotlin, no Android): one weighted edit-distance trie search,
  tap costs in key units, every constant in `TuningConfig`.
- Space applies a correction only when the typed token is not a dictionary word, the correction
  is within ±1 letter, beats the next one by `SPACE_MARGIN`, and is shown first (`›word` in the
  strip and on Space). A `"typed"` chip keeps the raw typing. Backspace right after a Space
  correction restores the typed word. Settings' Correction level (Off, Gentle, Normal, Bold,
  Custom) is a fixed margin and tap slack (`engine/Correction.kt`); no other constant is a setting.
- Space never corrects a word of the other language (adding an apostrophe or accents is
  allowed), never removes a typed apostrophe or accent, never drops the first letter typed, and never picks a correction when another is
  closer to the taps by more than `SPACE_COST_SLACK`. English `i`/`i'm` get `›I`/`›I'm`.
- The engine runs off the main thread; Space applies only a correction shown for the word as
  typed. Keep per-keystroke main-thread work small.
- Going back into a word (Backspace, tap, cursor) makes it the composing word again via
  `setComposingRegion`; a selected single word gets chips that replace it; with the cursor
  inside a word, chips suggest for the whole word and replace it, and typing there types
  plainly. Words never change without Space, a word-ending mark or a chip.
- French context accents (`ContextAccents`): "a" + set phrase/infinitive -> "à", "<avoir> du" +
  infinitive -> "dû", "là/par/partout/n'importe ou" and "d'ou" -> "où", "bien sur" (no article
  after) and "<être>/pas sur que/de" -> "sûr". Offered like a Space correction; it replaces the
  word before only if that word is still exactly as typed.
- The space Space added is taken back before . , ) … (and ? ! : ; in English; French keeps it).
  A word-ending mark accepts the correction shown on Space, then takes that space's place.
- `AutocorrectCorpusTest` (typos) and `AutoLanguageCorpusTest` (both languages) must not get worse:
  a miss not listed as known fails CI. The dictionary script removes frequent
  misspellings that wordfreq lists as words.

## Context model
- Static second-order Markov chain per language (`engine/NextWordModel.kt`, `{en,fr}_next.txt`
  built in CI by `scripts/generate_bigrams.py` from Tatoeba). Context is the last two words of
  the current sentence or line (`<s>` at its start).
- It only ranks corrections and completions; no next-word chips are offered after a space.
- While typing, likely followers get a capped bonus (`CONTEXT_WEIGHT`, `CONTEXT_MAX_BONUS`,
  `CONTEXT_MAX_BONUS_COMPLETION`) and are offered as completions.
- Series (`engine/Sequences.kt`): counting, ordinals, days, months, seasons continue, when
  Settings → Developer → Series is on (off by default).
- The only thing learnt on the phone is the personal dictionary (`engine/PersonalWords.kt`, W-16
  to W-19): a word in neither dictionary, learnt when Space's fix of it is undone, its `"typed"`
  chip is tapped, or it is typed as is in 3 fields; it goes into both predictors at
  `PERSONAL_FREQ`. Stored in `noBackupFilesDir`, never in backups or the log export. Corpus tests
  run with no personal words.

## Privacy and platform
- The keyboard has no `INTERNET` permission, no telemetry. The separate updater app (`updater/`,
  `com.mirabelle.updater`) is the only part online: it reads this repo's latest GitHub release and
  opens the validated release APK URL for `mirabelle-<version>.apk` / `mirabelle-updater-<version>.apk`
  in the system browser when newer, nothing else.
- A crash is recorded in `crash.jsonl` in `noBackupFilesDir` (exception types and code lines only,
  no messages); Settings → Developer shows the newest.
- Typing-test log on the phone only (in `noBackupFilesDir`, excluded from Android backups);
  recorded only inside the typing test field while a session is running, never in password, email,
  URL, number, phone or incognito fields; emoji and autofill content never logged. No clipboard
  history: the keyboard never reads the clipboard.
- Password-manager inline autofill (Bitwarden) must keep working.
- English and French dictionaries stay separate; auto language picks one per word, never a blend.
- Prediction under 2 ms per keystroke.

## Engineering
- Spec → test → code. `docs/SPEC.md` is the source of truth: a change first adds or edits a
  requirement there, then a test that names it (`// Spec: W-3` as the first line of each
  `@Test`), then the code. Behaviour that only the phone can check is marked P in the spec.
- Merge to `main` often: one pull request per build or small change, merged once CI is green.
  Work never piles up on a long-lived branch; the next change starts from `main`.
- CI fails on ruff, the spec trace check (`scripts/check_spec_trace.py`: every U or C requirement
  has a test), corpus data missing (`MIRABELLE_FULL_DATA=1`), ktlint, unit tests,
  engine coverage below 95% lines / 85% branches, an engine mutation score (Pitest) below 80%,
  and Android lint errors. A new engine rule gets a test that would fail if the rule broke.
- With each change also update `docs/FEATURES.md` (and `docs/USAGE_LOG.md` for new log events).
  Add the version's release notes. Bump `versionCode`/`versionName` in `app/build.gradle.kts` (and in `updater/build.gradle.kts`
  when the updater changes).
