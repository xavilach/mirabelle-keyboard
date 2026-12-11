# Specification

The source of truth for what the keyboard does. Work goes spec → test → code: a change starts
here, then a test that names the requirement, then the code. `FEATURES.md` says where the code
is.

Each requirement has an ID and how it is checked:
U = JVM unit test, C = typo corpus or held-out sentences, P = on the phone (usage log),
L = lint/CI, R = review. Every JVM test starts with a `// Spec: <IDs>` line;
`scripts/check_spec_trace.py` (run in CI) fails on a test without one or with an unknown ID,
and prints which requirements no test checks yet.

## Layout and keys

| ID | Requirement | Check |
|---|---|---|
| K-1 | One keyboard: `EN` = English, `FR` = French; one action switches language (the mirabelle key's menu, K-15). The letter layout follows the language (QWERTY for EN, AZERTY for FR) unless Settings picks one (K-19). | U (`ImeStartTest`), P |
| K-2 | Tap or swipe on the same keys; a slide that starts on a letter is always a swipe. The first swiped word is typed, the others are chips. Gestures only on keys that never start a swipe, each shown on the key or by bubbles. | U (`swipeFindsWordFromGesturePath`), P |
| K-3 | Fixed body height (`kb_body_height`: 236dp on screens at least 600dp tall, 210dp on shorter ones, 140dp in landscape) plus the strip, times the size picked in Settings (K-21), plus one row when the number row is on (K-20). Nothing while typing changes its size. | U (`inputViewWrapsItsContent`), P |
| K-4 | One strip under the keys: suggestions / clips, no buttons of its own, no digits; 12dp above the system ⌄. Space shows `EN`/`FR` and the log `•`. | P |
| K-5 | Bottom row: symbols key `,` Space `.` Enter, just above the strip, key edges lined up with the row above. The symbols key always shows the mirabelle, never a page name; a tap switches between the letters and the alternate pages (it opens on `123`). On the alternate pages the Shift key cycles them, `123` → `#+=` → emoji → `123`, and shows the name of the next one. A number, phone or date field opens on `123`; any other field opens on the page last used in a text field, so the page stays from one text field to the next and comes back after a number field. Otherwise only the mirabelle key, Shift on an alternate page or a language switch changes it. On the alternate pages the character keys (digits, symbols, emoji) are a lighter grey (`kb_alt_key_bg`), so which page is shown is seen at a glance; Shift, Backspace and the bottom row keep their colours. | U (`KeyPagesTest`, `ImeStartTest`), P |
| K-6 | Letters centred; hints in the top-right corner. Hints are French accents only (à â é è ê ë î ï ô œ ù û ç); EN has none. A long press opens a row of keys over the keyboard, one key-height above the pressed key (or as high as fits): the letter itself, under the finger, then its accents (towards the side with room). Nothing greys out. Sliding sideways moves the highlight; lifting types the highlighted one in place of the letter just typed (the letter itself changes nothing). Sliding more than a key above or below the row highlights nothing, and lifting there keeps the letter. | U (`AccentRowTest`), P |
| K-7 | Next-letter hint: key background in a shade of the gold accent by probability: the accent darkened towards black (`KeyTint`, from `MIN_SHADE` for the least likely shown to `MAX_SHADE` for the likeliest), never mixed with the grey key, so it stays gold; the label stays white; visual only. | U (`KeyTintTest`), P |
| K-8 | Emoji page: a key page like the symbol pages, at the same size, with the common text faces (`:) ;) :D :( :P :/ :O <3 xD ^^`) and the most used emoji. Backspace deletes a whole emoji. Which emoji is typed is never logged. | U (`KeyPagesTest`), P |
| K-9 | Every key does one visible thing; a held key shows its slide choices as bubbles around the finger before any is picked. | R |
| K-10 | No dead zones: a tap between keys goes to a key. | P |
| K-11 | Space types on release; a slide sideways moves the cursor and types nothing; a second Space within 150 ms of one that typed a space is ignored. Shift, comma and period have no gestures. Slide left on Backspace: highlight words back (one per 40dp, fewer sliding back), delete on release; held, Backspace repeats, then deletes whole words. | P |
| K-12 | Shift on the letters: tap for one capital, again for caps lock, again for off; a capital at sentence start when the field asks for it. | P |
| K-13 | Enter shows and does the field's action (Send, Search, Go, Next, Done) or a new line. | P |
| K-14 | Letters, comma and period act on press; a light vibration per key, which Settings can turn off. | P |
| K-16 | Auto language (a switch in the menu, off by default): the layout stays the one picked (QWERTY for EN, AZERTY for FR) and each word is handled by one dictionary, chosen per word: the language that has the typed word, else the one whose best suggestion scores better, with `AUTO_LANG_LEAN` for the language the sentence's last words lean to (the picked language when they lean neither way). The dictionaries are never blended. Space shows both languages, the picked one first (`◂ FR+EN ▸`). French accents are offered on held letters in either layout. | U (`AutoLanguageTest`), P |
| K-17 | Looks right on every phone: 320 to 480dp wide, any density, portrait and landscape. Keys are at least 28dp wide and 34dp tall (32dp in landscape); the keyboard takes at most half the screen height in portrait and 62% in landscape. The menu tree fits the keyboard's height (`MenuTracker.fit`: its crowns shrink on a low keyboard and widen on a wide one) and its bubbles stay inside. Screenshots of each size are saved with the test reports. | U (`ScreenSizesTest`, `MenuTreeTest`), P |
| K-18 | Settings has a "Test fields" card: one field for each kind the keyboard treats differently, each labelled with what it should do: text with sentence, word and letter capitals, multi-line, no suggestions, incognito, email, URL, password (hidden, visible, PIN), number (whole, decimal and signed), phone, date, time, and the Enter actions (Search, Send, Next, Done). | U (`TestFieldsTest`), P |
| K-19 | Settings → Layout: Match language (default: QWERTY for English, AZERTY for French), QWERTY, AZERTY or BÉPO, whatever the dictionary (EN, FR or auto). BÉPO: `b é p o v d l j z w` / `a u i e c t s r n m` / `⇧ y x k ' q g h f ⌫`, ⇧ and ⌫ one key wide so all 26 letters fit; a tap on `é` counts as a tap on the `e` key for corrections. | U (`KeyGeometryTest`, `LayoutPagesTest`), P |
| K-20 | Settings → Number row (off by default): a row of digits `1`–`0` above the letters, on the letter page only; a digit types itself. The keyboard grows by one row; the letter keys keep their size. | U (`KeyboardSizeTest`, `ImeStartTest`), P |
| K-21 | Settings → Keyboard height: 80% to 130% of the standard height in 10% steps (default 100%). Every row scales with it. | U (`KeyboardSizeTest`, `ImeStartTest`), P |
| K-22 | Settings reads like a finished app: short labels, at most one plain sentence under a setting, no explanations of how the keyboard works inside. | R |
| K-15 | Hold the mirabelle key: the keyboard greys out and a mirabelle tree grows from the key: a tapering trunk up and to the right to a fork in the middle of the keyboard, then branches up and out to the root bubbles, spread evenly and symmetrically on a crown (an arc around the fork, wider than tall, 165° to 15°), the node with children in the middle. Sliding onto it grows branches up and out from it to its children on an outer crown above, spread symmetrically about its direction from the fork (`CHILD_STEP_DEG` apart). The tree only grows upwards and sideways. Green leaves grow along the branches. Releasing on a leaf item does it, anywhere else does nothing. Branches grow in over `MENU_GROW_MS`; once grown, every bubble shows its label. Root, left to right: other language, auto language (K-16), options, clipboard, usage log. Options: Space fixes, vibration, key tint, app settings. A switch shows ✓ while on; picking it turns it the other way. | U (`MenuTreeTest`), P |

## Words and corrections

| ID | Requirement | Check |
|---|---|---|
| W-1 | Suggestions: corrections and completions from one weighted edit-distance search over the language's own dictionary (with auto language, the word's language, K-16); tap position sets the cost. | U, C |
| W-2 | Accents and apostrophes are free: `ecole` → `école`, `jai` → `j'ai`, French elisions kept, Space included (`l'ecole` → `l'école`, `qu'ecole` → `qu'école`). | U, C |
| W-3 | Space applies a correction only if the typed word is not a word, the correction is ±1 letter, beats the next by `SPACE_MARGIN`, and is shown on Space first. A dictionary word is never changed, except English `i` → `I`. A setting turns Space corrections off. | U, C (`AutocorrectCorpusTest`, KEEP cases) |
| W-4 | Backspace right after a Space correction restores the typed word; a `"typed"` chip keeps the raw typing. | P |
| W-5 | Splits (`ibtried` → `I tried`) and merges are chips only. | U |
| W-6 | French context accents (à, dû, où, sûr) are offered like a Space correction and replace the word before only if unchanged. | U (`ContextAccentsTest`) |
| W-7 | Going back into a word (Backspace, tap, Space slide) makes it the active word again; with the cursor inside a word, chips suggest for the whole word and replace it; a selected word gets chips that replace it; nothing changes without Space, a word-ending mark or a chip. | P |
| W-8 | Lookup under 2 ms per keystroke. | U |
| W-9 | Space never corrects a word of the other language (except adding an apostrophe or accents), never removes a typed apostrophe, never drops the first letter typed ("gboard" stays, not "board"), and never picks a correction when another is closer to the taps by more than `SPACE_COST_SLACK`. | U, C |
| W-10 | Keys never wait for suggestions. Space only applies a fix shown for the word as typed. | P |
| W-11 | Case is kept: `Teh` → `The`, `TEH` → `THE`. | U |
| W-12 | A word-ending mark (`. , ? ! : ; ) …`) accepts the fix shown on Space. The space Space added is taken back before `. , ) …` (and `? ! : ;` in English; French keeps it). | P |

## Context

| ID | Requirement | Check |
|---|---|---|
| N-1 | Context = the last two words of the current sentence or line; `<s>` at its start; resets at . ! ? … and newline. | U |
| N-2 | No next-word chips: after a space the strip stays empty (clips and autofill still show there). The chain only ranks corrections and completions while a word is typed (N-3, N-5). | P |
| N-3 | While typing, likely followers get a capped bonus and are offered as completions. | U, C |
| N-4 | Series continue: counting, ordinals, days, months, seasons (EN, FR). | U |
| N-5 | With context, one-key slips are never fixed less often than without. | C |

## Privacy and platform

| ID | Requirement | Check |
|---|---|---|
| P-1 | The keyboard has no `INTERNET` permission, no telemetry, nothing learnt on the phone. Only the separate updater app (D-1) goes online. | L (manifest review) |
| P-2 | Usage log off by default (the mirabelle key's menu, or Settings, turns it on); on the phone only; clipboard, emoji and autofill content never logged. | P |
| P-3 | Password-manager inline autofill (Bitwarden) keeps working. | P |
| P-4 | Dark theme only, one accent colour (gold); the tree's leaves are the icon's leaf green. | R |
| P-5 | Password, email, URL, number and phone fields: no suggestions, no swipe, no log. Incognito fields: no log. | P |
| P-6 | Clipboard history: the last 10 clips for an hour, in memory only, sensitive clips skipped. | P |
| P-7 | A crash is recorded on the phone even with the log off (exception types and code lines only) and the newest shows in Settings. | P |

## Updater

A separate app, `Mirabelle updater` (`updater/`, `com.mirabelle.updater`), keeps the keyboard up
to date, so the keyboard itself stays offline.

| ID | Requirement | Check |
|---|---|---|
| D-1 | The updater is the only part with `INTERNET`. It talks only to this repository's latest GitHub release (`api.github.com`) and its APK downloads; it sends nothing about the phone or the typing. | R |
| D-2 | It reads the release's assets: `mirabelle-<version>.apk` is the keyboard, `mirabelle-updater-<version>.apk` the updater. An asset is offered when its version is newer than the installed one (versions compared number by number: 1.10.0 > 1.9.2), or when that app is not installed. A release without the asset offers nothing, and a debug build (`mirabelle-<version>-debug.apk`) is never offered. | U (`ReleasesTest`) |
| D-3 | Its screen shows, for the keyboard and the updater, the installed and the latest version, with an Install button when there is a newer one, and a "Check now" button. It opens whatever the phone allows: the automatic check is scheduled with the permissions Android asks for (network state, boot), and a refused schedule is shown on the screen, never a crash. | U (`UpdaterActivityTest`), P |
| D-4 | Installing downloads the APK and hands it to Android's package installer, asking without user action where Android allows it (an app the updater installed before); otherwise Android's own confirmation is shown. The first time, Android asks to allow installs from the updater. | P |
| D-5 | Automatic updates (on by default, a switch on its screen): about twice a day, with a network, it checks and installs a newer keyboard or updater; when Android needs a confirmation, a notification asks for it. | P |
| D-6 | Each build on `main` releases the release builds of the keyboard and the updater (shrunk, not debuggable) and the keyboard's debug build as `mirabelle-<version>-debug.apk`, all signed with the same key, so each installs over the last. | L |

## Quality gates (CI)

| ID | Requirement | Check |
|---|---|---|
| Q-1 | ruff, ktlint, Android lint (errors) and the spec trace check pass. | L |
| Q-2 | All JVM tests pass; the typo corpus misses at most 1 per language. | C |
| Q-3 | Engine coverage ≥ 95% lines, ≥ 85% branches (JaCoCo). | L |
| Q-4 | Engine mutation score ≥ 80% (Pitest on the seed dictionaries, `scripts/check_mutation.py`). | L |
