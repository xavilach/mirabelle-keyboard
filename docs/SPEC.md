# Specification

The source of truth for what the keyboard does. Work goes spec → test → code: a change starts
here, then a test that names the requirement, then the code. `FEATURES.md` says where the code
is.

Each requirement has an ID and how it is checked:

- U: JVM unit test (engine tests, or Robolectric for the Android side).
- C: corpus on the full generated dictionaries (typos, auto-language sentences, held-out
  sentences).
- P: only on the phone (usage log, typing test).
- L: lint or CI configuration.
- R: review.

Every JVM test starts with a `// Spec: <IDs>` line. `scripts/check_spec_trace.py` (run in CI)
fails on a test without one, on an ID this file does not have, and on a requirement checked by
U or C that no test names; it prints which tests check each requirement. Rules marked only P,
L or R are the ones CI cannot check.

## Keys

| ID | Requirement | Check |
|---|---|---|
| K-2 | Tap or swipe on the same keys; a slide that starts on a letter becomes a swipe once the finger has left that key and travelled `SWIPE_START_KEYS` key widths (`SwipeStart`); a press that stays on its key, or a slide in the middle of a word typed by taps, is a tap. Settings → Typing → Swipe typing (on by default) turns swiping off: letters then only tap. The first swiped word is typed, the others are chips. Gestures only on keys that never start a swipe, each shown on the key or by a row over the keys. | U, P |
| K-3 | Fixed body height (`kb_body_height`: 236dp on screens at least 600dp tall, 210dp on shorter ones, 140dp in landscape) plus the strip, times the size picked in Settings (K-21), plus one row when the number row is on (K-20). Nothing while typing changes its size. | U, P |
| K-4 | One strip under the keys: suggestions, no buttons of its own, no digits; 12dp above the system ⌄. Space shows `◂ EN ▸`/`◂ FR ▸`, only `◂ ▸` with auto language (K-16). While a typing test session is running in the typing test field, the mirabelle key is gold-tinted (`kb_log_key`); nothing else marks it. | U, P |
| K-5 | Bottom row: symbols key `,` (or `@` in email and `/` in URL fields on the letter page, K-25) Space `.` Enter, just above the strip, key edges lined up with the row above. The third row takes the extra `0.1` row weight below its drawn keys so low taps above Space go to the letter row while all four rows draw at the same key height (K-3, K-10). The symbols key always shows the mirabelle, never a page name; a tap switches between the letters and the alternate pages (it opens on `123`). On the alternate pages the Shift key cycles them, `123` → `#+=` → emoji → `123`, and shows the name of the next one. A text field opens on the page last used in a text field, so the page stays from one text field to the next and comes back after a dedicated keypad field (K-25); the typing test field opens on the letter page without overwriting that remembered page (K-23). Otherwise only the mirabelle key, Shift on an alternate page or a language switch changes it. On the alternate pages the character keys (digits, symbols, emoji) are a lighter grey (`kb_alt_key_bg`), so which page is shown is seen at a glance; Shift, Backspace and the bottom row keep their colours. | U, P |
| K-6 | Letters centred; hints in the top-right corner. Hints are French accents only (à â é è ê ë î ï ô œ ù û ç); EN has none. A long press opens a row of keys over the keyboard, one key-height above the pressed key (or as high as fits): the letter itself, under the finger, then its accents (towards the side with room). Nothing greys out. Sliding sideways moves the highlight; lifting types the highlighted one in place of the letter just typed (the letter itself changes nothing). Sliding more than a key above or below the row highlights nothing, and lifting there keeps the letter. | U, P |
| K-7 | Next-letter hint: key background in a shade of the gold accent by probability: the accent darkened towards black (`KeyTint`, from `MIN_SHADE` for the least likely shown to `MAX_SHADE` for the likeliest), never mixed with the grey key, so it stays gold; the label stays white; visual only. | U, P |
| K-8 | Emoji page: a key page like the symbol pages, at the same size, with the common text faces (`:) ;) :D :( :P :/ :O <3 xD ^^`) and the most used emoji. Backspace deletes a whole emoji. Which emoji is typed is never logged. | U, P |
| K-9 | Every key does one visible thing; a held key shows its slide choices as a row over the keys before any is picked. | R |
| K-10 | No dead zones: a tap between keys goes to a key. | P |
| K-11 | Space types on release; a slide sideways moves the cursor and types nothing; the first step needs `SpaceSlide.SLOP_DP` + `STEP_DP` of travel, and a press that moved the cursor no step (including a slide toward an edge where no text lies) is a tap and types its space (`SpaceSlide`); a second Space within 150 ms of one that typed a space is ignored. Shift, comma and period have no gestures. Slide left on Backspace: highlight words back (one per 40dp, fewer sliding back), delete on release; held, Backspace repeats, then deletes whole words. | U, P |
| K-12 | Shift on the letters: tap for one capital, again for caps lock, again for off; a capital at sentence start when the field asks for it. | P |
| K-13 | Enter shows and does the field's action (Send, Search, Go, Next, Done) or a new line, on release; held, it opens the language row (K-1) and does nothing else. | U, P |
| K-14 | Letters, comma and period act on press; a light vibration per key, which Settings can turn off. | P |
| K-15 | Holding the mirabelle key opens the app's Settings; the hold does nothing else (no page change). There is no menu on the keyboard. | U, P |
| K-17 | Looks right on every phone: 320 to 480dp wide, any density, portrait and landscape. Keys are at least 28dp wide and 34dp tall (32dp in landscape); the keyboard takes at most half the screen height in portrait and 62% in landscape. Screenshots of each size are saved with the test reports. | U, P |
| K-20 | Settings → Number row (off by default): a row of digits `1`–`0` above the letters, on the letter page only; a digit types itself. The keyboard grows by one row; the letter keys keep their size. | U, P |
| K-21 | Settings → Keyboard height: 80% to 130% of the standard height in 10% steps (default 100%). Every row scales with it. | U, P |
| K-25 | The keyboard adapts to what the field asks for: number (`TYPE_CLASS_NUMBER`, including PIN `TYPE_NUMBER_VARIATION_PASSWORD`), phone (`TYPE_CLASS_PHONE`) and date/time (`TYPE_CLASS_DATETIME`) fields show only a dedicated keypad (no letters, symbols, emoji, language switch or page switch): PIN and whole-number fields show a 3×4 pad (`1`–`9`, `⌫`, `0`, Enter with the field's action); signed and decimal fields add only `-` and/or `.`; phone shows `1`–`9`, `*`, `0`, `#` with `+`, `-`, `⌫`, Enter; date adds `-` and `/`, time adds `:`, and date-time adds `-`, `/`, `:` and `␣`. The number-row setting does not add a row to a keypad, and leaving it for a text field restores the text page used before (K-5). Email and URL fields keep the full keyboard and put `@` or `/` in place of `,` on the bottom row on the letter page (`,` returns on the alternate pages). | U, P |

## Languages

English, French or both, picked on Enter's row; a layout for each; with both, a language per word.

| ID | Requirement | Check |
|---|---|---|
| K-1 | One keyboard: `EN` = English, `FR` = French, `∅` = both (K-16), like the blank Space. Holding Enter opens a row of the three over the keys, like an accent row, always in the order EN, FR, ∅, each cell as wide as Enter, its label shrunk to fit. Enter shows the one in use small in its corner. The one in use is highlighted (under the finger when the row fits there); the highlight follows the finger once it leaves its first cell; lift to pick. The choice is kept for the next fields. Each language has its own letter layout (K-19). | U, P |
| K-19 | Settings → Layout: one layout per language, QWERTY, AZERTY or BÉPO and one for both languages (K-16) (default: QWERTY for English and for both, AZERTY for French). BÉPO: `b é p o v d l j z w` / `a u i e c t s r n m` / `⇧ y x k ' q g h f ⌫`, ⇧ and ⌫ one key wide so all 26 letters fit; a tap on `é` counts as a tap on the `e` key for corrections, and a tap near either key as near an `e` (`bcole` → `école`). | U, P |
| K-16 | Both languages (`∅` on Enter's row, K-1; off by default): its own layout (K-19); Space shows only `◂ ▸` (K-4); French accents on held letters (K-6); each word goes to English or French as L-1 to L-8 say. | U, P |
| L-1 | One dictionary per word: each word goes to English or French, and its suggestions and Space correction come from that dictionary alone, never a blend. French elisions are kept (`l'ecole` → `l'école`). | U, C |
| L-2 | The lean: the last 6 words of the current sentence or line (none after `. ! ? …` or a new line). A word counts for a language when it is at least `AUTO_LANG_FREQ_MARGIN` more frequent there, spelled with or without its accents and apostrophes ("the" is English though French lists it); words as frequent in both count for neither. An English word at least `AUTO_LANG_COMMON` frequent, of 3 letters or more, that French has only with accents or an apostrophe added ("ten" for "t'en", "creation" for "création") counts for English. | U |
| L-3 | A typed word that spells a word of one language only, accents and apostrophes aside ("tres" is French "très"), goes to that language when it has 4 letters or more, or when it is common there (`AUTO_LANG_SWITCH_FREQ`) and the sentence does not lean the other way by 2 words or more. A shorter one is the start of a word of the sentence ("au" of "auto" in English). | U, C |
| L-4 | A word of both languages follows the lean. | U, C |
| L-5 | Sentence start (no lean): a word of both languages goes where it is clearly more frequent ("The", "Not", "Can" English, and "Ten", "Grace" by L-2; "Le", "Il" French), else to the language of the sentences before ("On" after a French sentence is French, after an English one English), else to the language picked before (EN or FR on Enter's row). | U, C |
| L-6 | Any other word (a typo, or not in either dictionary): the language whose best suggestion scores better, with `AUTO_LANG_LEAN` per word of lean, up to 3, for the language the sentence leans to; with no lean, no bonus, and a tie keeps the language picked before. | U |
| L-7 | Space with both languages follows W-3 and W-9 in the word's language: a word of either dictionary is never changed ("the" never becomes "thé", "tres" in an English sentence never "trees", "Je" never "He", even tapped towards H); French typed without accents gets them in French ("tres" → "très"), but a common English word (L-2) is only taken for one in a sentence that leans French ("Grace" stays, "la creation" → "la création"). | U, C |
| L-8 | Sentences in English, in French and switching between them, typed exactly, come out unchanged, whichever language was picked before and on QWERTY or AZERTY (`AutoLanguageCorpusTest`; the typing test's sentences among them). | C |

## Settings

| ID | Requirement | Check |
|---|---|---|
| K-22 | Settings reads like a finished app: short labels, at most one plain sentence under a setting, no explanations of how the keyboard works inside. Sections open and close: Setup, Layout, Typing, Typing test (K-23), Release notes (K-24) and Developer (series, latest crash, test fields; closed by default). | R |
| K-18 | Settings → Developer has test fields: one field for each kind the keyboard treats differently, each labelled with what it should do: text with sentence, word and letter capitals, multi-line, no suggestions, incognito, email, URL, password (hidden, visible, PIN), number (whole, decimal and signed), phone, date, time, and the Enter actions (Search, Send, Next, Done). | U, P |
| K-23 | Settings → Typing test is a continuous typing mini-game with three sets (English, Français and EN+FR, mixing both languages in a sentence), shuffled without repeating until exhausted, and Start, Pause/Resume and Stop controls (no skip). Starting a session sets the keyboard language to the chosen set (`EN`, `FR` or `∅`), and each sentence opens on the letter page. A new sentence loads only when the typed text matches the target (case and accents exact; French no-break spaces `\u202F`/`\u00A0` normalized to regular spaces, curly apostrophes `’` to `'`, leading and trailing spaces ignored), continuing until Stop. Every character in every sentence is typeable on the keyboard. Live highlighting marks matched, mismatched and remaining text with greys and the gold accent; paused time is excluded from elapsed time and WPM. `test_start` / `test_end` log each sentence (`lang`: `en`, `fr`, `both`), and `test_session_start` / `test_session_pause` / `test_session_resume` / `test_session_stop` log the session. | U, P |
| K-24 | Settings → Release notes (closed by default) lists every release, newest first, each a row with its version that opens and closes its notes (all closed at first). The notes are bundled with the app (`res/raw/release_notes.txt`: a `# <version>` line per release, then one `- ` line per change, short and in the user's words). CI publishes the newest release's lines as the GitHub release's notes. | U, P |

## Words and corrections

| ID | Requirement | Check |
|---|---|---|
| W-1 | Suggestions: corrections and completions from one weighted edit-distance search over the language's own dictionary (with auto language, the word's language, K-16); tap position sets the cost. Swapped letters are found in words of any length, two letters included (`fo` → `of`, `ym` → `my`). | U, C |
| W-2 | Accents and apostrophes are free: `ecole` → `école`, `jai` → `j'ai`, French elisions kept, Space included (`l'ecole` → `l'école`, `qu'ecole` → `qu'école`). The elisions are one list for the whole keyboard (`PersonalWords.ELISIONS`: l, d, j, m, n, s, t, c, qu, jusqu, lorsqu, puisqu, quoiqu). Hyphenated words match whole dictionary entries first (`la-bas` → `là-bas`, `peut-etr` → `peut-être`), else keep the prefix before `-` when each part before `-` is a word and correct the part after `-` (`fast-trcak` → `fast-track`); a trailing `-` offers no correction. | U, C |
| W-3 | Space applies a correction only if the typed word is not a word, the correction is ±1 letter, beats the next by `SPACE_MARGIN`, and is shown on Space first. A dictionary word is never changed, except English `i` → `I`. Settings → Typing → Correction sets how clear the winner must be, or turns Space corrections off (W-13). | U, C |
| W-4 | Backspace right after a Space correction, or right after a word-ending mark that accepted one (W-12), restores the typed word (the space or mark goes too); a `"typed"` chip keeps the raw typing. | P |
| W-5 | Splits (`ibtried` → `I tried`) and merges are chips only. | U |
| W-6 | French context accents (à, dû, où, sûr) are offered like a Space correction and replace the word before only if unchanged. "a" becomes "à" before a set phrase or an infinitive, never after a subject or `nous`, `vous`, `lui`, `leur`; before a word that follows the verb too (`plusieurs`, `peu`, `moins`, `jamais`, `chaque`, `chacun`, `quel…`) only at the start of a clause ("A quelle heure"). An infinitive is a listed "-ir" or "-re" verb, or an "-er" word whose participle is a word, so a noun or an adverb with the same ending (`encore`, `sucre`, `papier`, `pouvoir`) changes nothing; after "<avoir> du", nor does an infinitive that is a noun (`dîner`, `savoir`). "partout ou presque" keeps its "ou". | U, C |
| W-7 | Going back into a word (Backspace, tap, Space slide), reopening the keyboard with the cursor after, inside or selecting a word, or typing right after an uncommitted word makes it active again (even when `EditorInfo` omits cursor offsets); with the cursor inside a word, chips suggest for the whole word and replace it; a selected word gets chips that replace only the word (preserving outer spaces/punctuation when offsets are known); nothing changes without Space, a word-ending mark or a chip. | P |
| W-8 | Lookup under 2 ms per keystroke on average, long words and both languages (`∅`) included. A token longer than `PersonalWords.MAX_LETTERS` (40) gets no suggestions. | U, C |
| W-9 | Space never corrects a word of the other language (except adding an apostrophe or accents), never removes a typed apostrophe, hyphen or accent, never drops the first letter typed, another slip or an elision in front or not ("gboard" stays, not "board"; nor `wfreind` → `friend`, `l'xecole` → `l'école`), though a first key typed twice is a slip (`tthe` → `the`), and never picks a correction when another is closer to the taps by more than `SPACE_COST_SLACK`. | U, C |
| W-10 | Keys never wait for suggestions. Space only applies a fix shown for the word as typed. | P |
| W-11 | Case is kept: `Teh` → `The`, `TEH` → `THE`. | U |
| W-12 | A word-ending mark (`. , ? ! : ; ) …`) accepts the fix shown on Space, including after switching to an alternate page, unless Settings turns that off (W-15). The space Space added is taken back before `. , ) …` (and `? ! : ;` in English; French keeps a no-break space there, W-21). | U, P |
| W-13 | Settings → Typing → Correction: Off, Gentle, Normal (default), Bold or Custom. Off: Space never corrects (nor offers W-6). Each other level is a fixed Space rule (`SpaceRule`): the correction must beat the next by its margin, and no correction may be closer to the taps by more than its slack (W-3, W-9). Normal is `SPACE_MARGIN` and `SPACE_COST_SLACK`; Gentle has a larger margin and a smaller slack, so it corrects only words Normal corrects; Bold the reverse, so it corrects every word Normal corrects. The same taps at the same level always give the same word. Every other rule of W-3 and W-9 holds at every level, and a dictionary word is never changed. Without a stored level, the stored Space switch (`space_accepts_correction`) gives Normal or Off. | U, C |
| W-14 | Custom: two sliders, Must win by (margin, 0 to 2.0) and Tap leeway (slack, 0 to 1.5), in steps of 0.1, shown only when Custom is picked; they start at Normal's values. | U, P |
| W-15 | Settings → Typing: French accents from context (W-6) and Punctuation accepts fixes (W-12) are switches, on by default; off, the keyboard offers no context accents, and a word-ending mark leaves the word as typed. | P |
| W-16 | Personal dictionary: a word is learnt when Space's correction of it is undone with Backspace and it is then committed unchanged; when its `"typed"` chip is tapped; or when it is committed unchanged with no correction shown in `LEARN_REPEAT_FIELDS` (3) different fields. Only a word in neither dictionary is learnt: at least 2 letters, no digits, only letters with `'` or `-` inside; a French elision is left out (`l'aib` learns `aib`). Never learnt: swiped words, emoji, autofill, in the fields of P-5, in fields that ask for no suggestions or are incognito, or with Settings → Typing → Learn words off (on by default). Words counted towards the 3 fields are kept for the newest `LEARN_PENDING_MAX` (200) only. | U, P |
| W-17 | A learnt word goes into the English and the French dictionary at one fixed frequency (`PERSONAL_FREQ`), unless either dictionary already has it: a word of one language, added in Settings, stays a word of that language only. It is a word, so Space never changes it (W-3); it is offered as a correction, a completion and a swiped word; with both languages a word in neither dictionary counts for neither in the lean (L-2). It keeps the spelling it was learnt with, except that a capital on its first letter only is dropped (a word added in Settings keeps the spelling typed there); the case typed is applied as for any word (W-11). | U |
| W-18 | Settings → Typing → Personal words lists the learnt words, A to Z; each can be deleted, a word can be added, and Clear all (after a confirmation) forgets every word and every count. A change that cannot be stored shows a message. The keyboard uses the list from the next field on. | U, P |
| W-19 | The personal dictionary is stored in `personal_words.tsv` in the app's no-backup folder, never in an Android backup or the usage log export: one `learnt` line per word and one `typed` line per counted word with its fields, oldest first; a line it cannot read is skipped. Each change reads, edits and replaces the whole file as one step, and a file that cannot be read is never overwritten. | U |
| W-20 | With both languages (`∅`), a mark follows the language picked for the word before it (K-16): after a French word the space before `? ! : ;` stays. | U |
| W-21 | In French, `? ! ; »` follow a narrow no-break space (U+202F) and `:` a no-break space (U+00A0), so a mark never starts a line: a space before the mark becomes that space, and one is added when the mark comes right after a letter, `)` or `»` (`»` after any character but a space or `«`). Nothing is added after a digit, another space or at the start of the field. In French `«` types `«` and a no-break space, and a Space pressed right after it adds none. Not in password, email, URL or number fields. `«` and `»` are on the `#+=` page. | U |
| W-22 | The dictionaries leave out frequent misspellings (`scripts/generate_dictionaries.py`) but keep everyday words that look like one (`ill`, `prefect`, `quelle`, `tas`, `tu utilises`): `REAL_WORDS` lists them for each language, and the script fails when one is missing. | C |

## Context

| ID | Requirement | Check |
|---|---|---|
| N-1 | Context = the last two words of the current sentence or line; `<s>` at its start; resets at . ! ? … and newline. | U |
| N-2 | No next-word chips: after a space the strip stays empty (autofill still shows there). The chain only ranks corrections and completions while a word is typed (N-3, N-5). | P |
| N-3 | While typing, likely followers get a capped bonus and are offered as completions. | U, C |
| N-4 | Series continue: counting, ordinals, days, months, seasons (EN, FR), when Settings → Developer → Series is on (off by default). | U |
| N-5 | With context, one-key slips are never fixed less often than without. | C |

## Privacy and platform

| ID | Requirement | Check |
|---|---|---|
| P-1 | The keyboard has no `INTERNET` permission and no network code, no telemetry, and disables Android backup (`android:allowBackup="false"`, and data extraction rules that exclude every domain from cloud backup and device transfer). The only thing learnt on the phone is the personal dictionary (W-16 to W-19), which stays on the phone. CI also checks that the built release APK, all libraries' manifests merged in, does not ask for `INTERNET`. | U, L, R |
| P-2 | No general usage log: input is logged only inside the typing test field while a typing test session is running (K-23), never in any other field or app. Stored in the app's no-backup folder on the phone only; Share, Save, Copy and Delete are always available in Settings → Typing test. A running logged session shows as a gold-tinted mirabelle key (K-4). Clipboard, emoji and autofill content are never logged: the typing test field takes no pasted or dropped content and is not kept in saved state, and a deleted word is logged by its length only. A usage log folder or setting outside that no-backup storage is deleted at startup. Each Share writes its own file in the app's cache, deleted once it is over an hour old (checked at startup, when Settings opens and before each Share). Save replaces what the chosen file held. A Share, Save or Copy that fails says so and leaves no partial cached export. | U, P |
| P-3 | Password-manager inline autofill (Bitwarden) keeps working. | P |
| P-4 | Dark theme only, one accent colour (gold). | R |
| P-5 | Password, email, URL, number and phone fields: no suggestions, no swipe, no log. Raw (`TYPE_NULL`) fields: no suggestions, no swipe, no learning. Incognito fields: no log. | U, P |
| P-6 | No clipboard history: the keyboard never reads the clipboard (Settings may copy the usage log to it). | U, R |
| P-7 | A crash is recorded in `crash.jsonl` in the app's no-backup folder (exception types and code lines only, no messages) and the newest shows in Settings → Developer. | U, P |
| P-8 | Logging is off by default, kept in memory only (never persisted across app restarts), turns on only when a typing test session starts, and stops immediately on Pause, Stop, leaving Settings or restarting the app. Closing a Settings screen whose session is not running leaves a session running in another one alone. | U |

## Updates

| ID | Requirement | Check |
|---|---|---|
| D-6 | Each build on `main` signs and releases only the keyboard's release build (`mirabelle-<version>.apk`, shrunk, not debuggable) with the personal signing key, so each release installs over the last. The job that signs (`sign`) cannot write to the repository; the one that tags and releases (`publish`) has no signing key and fails if the version's tag is on another commit; debug builds use Android's debug key and are not published on releases. | L |
| D-8 | Settings → Setup has a "Check for updates" button that opens the repository's latest GitHub release page in the system browser (showing a message if no browser is available). The keyboard asks for no `INTERNET` permission (P-1). | U, P |

## Quality gates (CI)

A pull request is merged once CI is green, so CI fails on any of these.

| ID | Requirement | Check |
|---|---|---|
| Q-1 | ruff, ktlint and Android lint (errors) pass. The spec trace check (`scripts/check_spec_trace.py`) passes: every test names its requirements, every name is in this file, and every requirement checked by U or C has at least one test. | L |
| Q-2 | All JVM tests pass. The typo corpus (`AutocorrectCorpusTest`) misses only the cases it lists as known misses, never a KEEP case; the auto-language corpus (`AutoLanguageCorpusTest`) misses nothing. | C |
| Q-3 | Engine coverage ≥ 95% lines, ≥ 85% branches (JaCoCo). | L |
| Q-4 | Engine mutation score ≥ 80% (Pitest on the seed dictionaries, `scripts/check_mutation.py`). | L |
| Q-5 | Tests that need the generated dictionaries, chains or held-out sentences fail in CI when those are missing (`MIRABELLE_FULL_DATA=1`) instead of being skipped. | L |
| Q-6 | A pull request's `versionName` is not tagged yet and its `versionCode` is greater than on the base branch. | L |
