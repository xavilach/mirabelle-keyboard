# Features

What the keyboard does and where the code is. Paths are under
`app/src/main/java/com/mirabelle/keyboard/` unless noted.

## Layout

| Feature | Behaviour | Code |
|---|---|---|
| Layouts | Settings → Layout: one each for English, French and both languages, QWERTY, AZERTY or BÉPO (QWERTY for English and both, AZERTY for French until changed). BÉPO's `é` key counts as `e` for corrections. Rows are built in code; ⇧ and ⌫ fill what the letters leave of ten keys. | `KeyLayouts.letters()`, `currentLayout()`, `KEY_LAYOUT_EN`/`KEY_LAYOUT_FR`/`KEY_LAYOUT_BOTH`, `keyWeights()`, `renderQwertyRows()` |
| Number row | Settings → Number row (off by default): digits above the letters, on the letter page; the keyboard is one row taller. | `renderNumberRow()`, `row0` |
| `EN`/`FR` | Shown on Space (`◂ EN ▸`) and small in Enter's corner (`∅` for both). Hold Enter: a row `EN` `FR` `∅` (both; always in that order) opens over the keys, the one in use highlighted; slide and lift to switch dictionary and layout. Kept for the next fields. | `attachEnter()`, `setLanguage()`, `engine/LanguageRow.kt`, `KEY_FRENCH` |
| Both languages | `∅` on Enter's row: its own layout, and each word goes to the English or the French dictionary. The sentence's last words lean to the language where they are clearly more frequent, with or without their accents and apostrophes; a typed word counts as a word of a language when it spells one, accents aside ("tres" is French "très"); short tokens of the other language ("au", "re") stay in the sentence's language as the start of a word; a common English word that French has only with accents or an apostrophe ("ten", "creation") is English unless the sentence leans French; a word of both languages follows the lean, or at the start of a sentence goes where it is clearly more frequent, else follows the sentences before; otherwise the better match wins, helped by the lean (per word, up to 3; no help at the start of a sentence). Space shows only `◂ ▸`. French accents on held letters on all layouts. | `engine/AutoLanguage.kt`, `AUTO_LANG_*` in `TuningConfig`, `KEY_AUTO_LANG`; spec L-1 to L-8 |
| Strip | Under the keys, the full width: suggestions while typing. Empty after a space. | `keyboard_root.xml`, `renderChips()` |
| Fixed height | The body is 236dp on screens at least 600dp tall and 210dp on shorter ones; in landscape 140dp; times Settings → Keyboard height (80–130%), plus a row with the number row. The strip is 44dp. Nothing while typing changes its size. | `dimens.xml` (`kb_body_height`), `KeyboardSize`, `applyBodyHeight()` |
| Bottom row | Symbols (the mirabelle) `,` Space `.` Enter, lined up with the keys above, with a 12dp gap under it for the system ⌄. The third row takes the extra 0.1 row weight below its drawn keys so low taps above Space go to the letter row while all four rows draw at the same key height. | `layout_qwerty_azerty.xml`, `KeyboardSize.row3Extra()` |
| No dead zones | Keys fill their cells; the gap between keys is drawn, not empty. A tap between two keys goes to one of them. | `insetKey()`, `insetBottomRow()` |
| Emoji | The third alternate page (Shift from `#+=`): common text faces (`:) ;) :D …`) and the most used emoji, as keys. Never logged by name. | `KeyLayouts.EMOJI`, `commitEmoji()` |
| Symbols | Tap the mirabelle key to switch between the letters and the alternate pages (opening on `123`). On those, Shift cycles `123` → `#+=` → emoji and shows the next page's name. The mirabelle key always shows the mirabelle. Switching to an alternate page keeps the word being typed so punctuation there still accepts its fix. Text fields open on the page last used in a text field, so the page stays from one text field to the next and comes back after a dedicated keypad field (the typing test field opens on letters). On the alternate pages the character keys are a lighter grey, so the page shows at a glance; Shift, Backspace and the bottom row keep their colours. | `KeyLayouts.toggleAlternate()`, `nextAlternate()`, `toggleSymbols()` |
| Field keypads | The keyboard adapts to the field: PIN and whole-number fields show a 3×4 keypad (`1`–`9`, `⌫`, `0`, Enter); signed and decimal number fields add `-` and/or `.`; phone fields show a 4×4 dialpad (`*`, `#`, `+`, `-`); date, time and date-time fields show only their digits and separators (`-`, `/`, `:`, `␣`), with no letters, symbols, language switch or extra number-row height. Email and URL fields put `@` or `/` in place of `,` on the bottom row on the letter page (`,` returns on alternate pages). | `KeypadKind`, `KeyLayouts.keypad()`, `KeyLayouts.bottomLeftKey()`, `FieldPolicy.of()`, `renderNumberPad()` |
| Enter | Shows and does the field's action (Send, Search, Go, Next, Done) or a new line, on release; one rule decides both, so a multi-line field that asks for Send sends. Held: the language row; its corner shows the language in use. | `TextHelpers.enterAction()`, `enterLabel()`, `handleEnter()`, `attachEnter()` |
| Look | Dark greys, one mirabelle-gold accent, rounded keys. Sized for 320–480dp-wide phones at any density; a lower body in landscape (`values-land/dimens.xml`), never Android's full-screen editor (`onEvaluateFullscreenMode()`); `ScreenSizesTest` saves a screenshot of each size in the test reports (`screens/`). The symbols key shows the mirabelle in its colours. Dark only. | `colors.xml`, `styles.xml` |
| Name and icon | Mirabelle (`com.mirabelle.keyboard`), with a mirabelle plum icon. | `strings.xml`, `drawable/ic_launcher_*` |

## Typing

| Feature | Behaviour | Code |
|---|---|---|
| Taps | Letters, digits, comma and period type on press, or on a TalkBack click. Each tap's position goes to the engine in key units. | `onPress()`, `onQwertyCharTouch()`, `KeyCoordinateTracker.kt` |
| Space | Types on release. Slide left or right to move the cursor (one character per 9dp after 14dp; a press that moved no character, including sliding toward an edge with no text, types its space); it shows `◂ EN ▸` or `◂ FR ▸`, `◂ ▸` with auto language. A second press within 150 ms is ignored. | `attachSpace()`, `engine/SpaceSlide.kt` |
| Swipe | Slide from a letter to swipe a word. The slide becomes a swipe once it has left the pressed key by 0.8 key widths; a press that stays on its key, or a slide in the middle of a word typed by taps or before a letter, types the tapped letter. A swipe takes back what its first press typed. The first match is typed, the rest are chips. With both languages the path is read in both dictionaries and the sentence's lean helps pick one. Settings → Typing → Swipe typing turns it off. | `SwipeFrameLayout.kt`, `engine/SwipeStart.kt`, `takeBackTap()`, `predictSwipe()`, `AutoLanguage.swipe()`; spec L-9 |
| Mirabelle key | Tap: letters ↔ the alternate pages. Hold: opens Settings. While the field is logged it is gold-tinted (`kb_log_key`, activated state of `key_symbols_bg`). | `attachSymbolsKey()`, `openSettings()`, `updateSymbolsKey()` |
| Shift | A drawn arrow: outline when off, filled gold for one capital, filled gold with a bar for caps lock. Tap for one capital, again for caps lock, again for off. Capital at sentence start when the field asks for it; in an all-capitals field it stays on until turned off by hand. TalkBack reads its state. No gestures. | `shiftState`, `releaseShift()`, `updateAutoCaps()` |
| Inside a word | With the cursor inside a word, the strip suggests for the whole word and a tap replaces it. Typing there types plainly (no Space correction on part of a word). | `suggestForWordAroundCursor()`, `letterAfterCursor()` |
| Long press | Hints sit small in the key's top-right corner; the letter stays centred (`KeyButton`). In French, holding a letter opens a row over the keys, one key-height up: the letter under the finger, then its accents (à â é è ê ë î ï ô œ ù û ç). Slide sideways and lift to type the highlighted one; lifting on the letter, or far above or below, keeps it. English has none. Another key pressed meanwhile closes the row. No flicks on letters: a slide off a letter is a swipe. | `alternatesFor()`, `showAlternates()`, `engine/AccentRow.kt`, `RowOverlay.kt`, `ACCENTS_FR` |
| Key tint | Likely next letters get a gold key: the accent darkened towards black, from 50% to 80% of full gold, never mixed with grey. Looks only; touch areas don't change. | `updateNextLetterHints()`, `engine/KeyTint.kt` |
| Backspace | Deletes one character (a whole emoji). Held, it repeats, then deletes whole words (`⌫w`). Slide left: whole words back from the cursor are highlighted, one more every 40dp (fewer when sliding back); lifting deletes them. In raw fields, and where no text can be read before the cursor, it sends the Delete key. | `deleteBeforeCursor()`, `startBackspaceRepeat()`, `attachBackspaceRepeat()` |
| Haptics | A light tick per key. Can be turned off. | `tap()` |
| Speed | Suggestions are computed on a background thread; keys never wait for them. | `refreshWordSuggestions()` |

## Suggestions and corrections

| Feature | Behaviour | Code |
|---|---|---|
| Chips | Up to 4. Tapping one types it and a space. | `renderSuggestionChips()`, `onChipTapped()` |
| Engine | Weighted edit distance over a letters-only trie; where you tapped sets the cost. Details below. | `engine/DeterministicPredictor.kt` |
| Space correction | Space fixes a word only if it isn't in the dictionary, the fix is ±1 letter and clearly better than the next one, and it's shown first (`›word`, also on Space). Settings → Typing → Correction: Off, Gentle, Normal, Bold or Custom (Must win by, Tap leeway); each level is a fixed margin and tap slack. | `spaceChoice()`, `handleSpace()`, `engine/Correction.kt` (`CorrectionLevel`, `SpaceRule`) |
| Space won't fix | A word from the other language, a word with an apostrophe or hyphen you typed (or an accent it would take away: `Â`), a word whose first letter it would drop ("gboard", also with another slip or after `l'`; a first key typed twice, `tthe`, is fixed), or when another word is closer to your taps. | `isForeignWord`, `dropsFirstLetter()`, `SPACE_COST_SLACK` |
| `i` → `I` | English only, shown on Space like any fix. | `capitalForm()` |
| "typed" chip | Keeps what you typed. | `applyEngineResult()` |
| Undo a fix | Backspace right after a Space fix, or right after a mark that accepted one, puts your word back (the space or mark goes too), unless the cursor moved since. | `lastAutoAccept`, `revertedWord`, `forgetSpaceIfMoved()` |
| Personal dictionary | A word in neither dictionary is learnt when Space's fix of it is undone and it is then committed as typed, when its "typed" chip is tapped, or when it is committed as typed with no fix shown in 3 different fields (the newest 200 words counted are kept). Never from swipes, emoji, autofill, sensitive, no-suggestion or incognito fields, or with Settings → Typing → Learn words off. A learnt word goes into both dictionaries at Zipf 4.5 (a word one of them already has, added in Settings, stays in that one only): Space never changes it, it is offered as a fix, a completion and a swiped word, and it tips neither language. Settings → Typing → Personal words lists them (delete, add, clear all). Stored in `personal_words.tsv` in the no-backup folder; each change replaces the file as one step, and Settings says when it could not. | `engine/PersonalWords.kt`, `DeterministicPredictor.setPersonal()`, `DictionaryManager.learn()`, `DictionaryManager.editPersonal()`, `learnCommitted()`, `bindPersonalWords()`; spec W-16 to W-19 |
| Accents and apostrophes | Not needed when typing: `ecole` → `école`, `jai` → `j'ai`, `dont` → `don't`. | `lettersKey()` |
| Hyphenated words | Whole hyphenated dictionary words match first (`la-bas` → `là-bas`, `peut-etr` → `peut-être`); otherwise compounds whose parts before `-` are words keep that prefix and correct the part after `-`; a trailing `-` offers no correction. | `suggest()`, `hyphenPrefixIndex()` |
| French elision | `l'ecole` keeps `l'` and corrects `ecole`; one list of elisions, `quoiqu'` included. | `suggest(elision = true)`, `PersonalWords.ELISIONS` |
| Case | `Teh` → `The`, `TEH` → `THE`. | `formatCase()` |
| Split chip | `ibtried` → `I tried`, `ofthe` → `of the`. | `bestSplit()` |
| Merge chip | `aujourd hui` → `aujourd'hui`. | `mergeWith()` |
| French accents from context | `a côté` → `à côté`, `j'ai du dormir` → `dû`, `là ou` → `où`, `bien sur` → `sûr`. Verbs are told from nouns and adverbs with the same ending ("Paul a encore", "j'ai du sucre" stay). Shown on Space; only changes the word before if it's unchanged. A setting turns them off. | `engine/ContextAccents.kt` |
| Punctuation | `. , ? ! : ; ) …` accept the fix shown on Space. A setting turns that off. The space Space added is taken back before `. , ) …` (and `? ! : ;` in English). In French a no-break space goes before `? ! : ; »` (added if missing) and after `«`, and with both languages the last word's language decides. | `commitPunctuation()`, `engine/PunctuationSpace.kt` |
| Back into a word | When the cursor lands right after a word, or the keyboard opens with the cursor right after one, it becomes the active word again; a held Backspace does this once, on release. Cursor reports older than the text are ignored, and a word whose composing span the app dropped is kept only if it is still before the cursor. | `reopenWordBeforeCursor()`, `onUpdateSelection()`, `keepDroppedWord()`, `onStartInputView()` |
| Selected word | Select one word to get chips that replace it. | `suggestForSelection()` |
| Context model | A second-order chain from Tatoeba (the last two words of the sentence or line) that only ranks corrections and completions while a word is typed. Nothing is offered after a space. | `engine/NextWordModel.kt`, `scripts/generate_bigrams.py` |
| Context while typing | A word that often follows the previous one gets a small, capped boost. | `contextBonus()` |
| No double space | Space right after a picked chip adds nothing; the chip already typed one. | `chipSpaceText` |
| Dictionaries | ~40k English and ~60k French words from wordfreq, built in CI, with common misspellings removed and everyday words that look like one kept (`REAL_WORDS`, W-22). The two languages are never mixed: with auto language each word still uses one of them. | `scripts/generate_dictionaries.py`, `DictionaryManager.kt` |

## Privacy

| Feature | Behaviour | Code |
|---|---|---|
| Sensitive fields | Password, email, URL, number and phone fields: no suggestions, no swipe, no log. Raw (`TYPE_NULL`) fields: no suggestions, no swipe, no learning. | `FieldPolicy.of()`, `isSensitiveField` |
| Autofill | Password-manager chips (Bitwarden) show in the strip, up to 4 in the manager's order; it scrolls sideways when they don't fit. | `onInlineSuggestionsResponse()`, `renderAutofill()` |
| Offline | The keyboard asks for no Android permission and disables Android backup (`android:allowBackup="false"`) and, on Android 12 and later, cloud backup and device transfer (`dataExtractionRules`). The only thing learnt on the phone is the personal dictionary, which stays there (out of backups and the log export). | `AndroidManifest.xml`, `res/xml/data_extraction_rules.xml`, `DictionaryManager.personalFile()` |

## App

| Feature | Behaviour | Code |
|---|---|---|
| Settings | Sections that open and close: Setup (enable and choose the keyboard, check for updates); Layout (a layout for EN, FR and both, number row, keyboard height); Typing (correction level, French accents from context, punctuation accepting fixes, swipe typing, learn words, personal words, next-letter highlight, vibration); Typing test; Release notes; Developer, closed by default (series, latest crash, test fields). | `SettingsActivity.kt`, `activity_settings.xml` |
| Release notes | Settings → Release notes: every release, newest first; tap a version to open its notes. Bundled from `res/raw/release_notes.txt`; CI publishes the newest as the GitHub release's notes. | `WhatsNew.kt`, `showReleaseNotes()` |
| Test fields | Settings → Developer: one field per kind the keyboard treats differently (capitals, multi-line, no suggestions, incognito, email, URL, passwords, PIN, numbers, phone, date, time, Enter actions), each saying what the keyboard should do there. | `TestFields.kt`, `addTestFields()` |
| Typing test | Settings → Typing test: continuous mini-game with three diversified sets (English, Français, EN+FR), Start/Pause/Stop controls, live match highlighting and auto-advance only when the typed text matches the target. Starting a session sets the keyboard language to the chosen set and opens each sentence on letters. The field takes no pasted or dropped content. Share, save, copy or delete the session log; a failure shows a message. | `TypingTest.kt`, `NoPasteEditText.kt`, `UsageLogger.kt`, `SettingsActivity.kt` |
| Logging & crashes | No general usage log. Input is logged in the no-backup folder only while a typing test session is running in its field, never persisted across restarts. Log reads, exports and deletes are serialized on the log executor, each Share has its own cached file, deleted once it is over an hour old, and a usage log left outside the no-backup folder is deleted at startup. A crash is recorded in `crash.jsonl` in the no-backup folder (types and code lines only) and shown in Settings → Developer. | `UsageLogger.kt`, `MirabelleApplication.kt`, `docs/USAGE_LOG.md` |
| Builds | CI builds dictionaries, runs checks and tests (coverage and mutation score of the engine) without signing secrets, and that the version is new and the built APK asks for no `INTERNET` permission; on `main`, the `sign` job signs only the keyboard's release build `mirabelle-<version>.apk` (shrunk, not debuggable) and the `publish` job releases it. Debug builds use Android's debug key and are not published on releases. | `.github/workflows/build-apk.yml`, `scripts/check_coverage.py`, `scripts/check_mutation.py` |

## Updates

| Feature | Behaviour | Code |
|---|---|---|
| Check for updates | Settings → Setup opens the repository's latest GitHub release page in the system browser, with no `INTERNET` permission in the keyboard. | `SettingsActivity.openReleases()`, `activity_settings.xml` |

## How the engine ranks words

Same taps, same text, same result. All numbers are in `engine/TuningConfig.kt`.

1. Tap positions are in key units: 1.0 is one key across or one row down.
2. Words are stored by their bare letters (`aujourd'hui` → `aujourdhui`), so accents and apostrophes are free.
3. One trie walk with a Damerau-Levenshtein row per letter. Costs: neighbouring key 0.6, rising to 1.6 for a far key; swapped letters 0.7; missed double letter 0.4; doubled letter 0.45; extra letter next to its neighbour 0.75; other extra or missing letter 1.0. Budget: 0.7 (2 letters), 1.1 (up to 4), 1.7 (up to 6), 2.3 beyond. Cells too far from the diagonal to fit the budget are skipped, a branch without the letters still to match is left early, and a token over 40 characters gets no search. On BÉPO the letter `e` is at both the `e` and the `é` key.
4. Full matches are corrections. Longer words that start the same way are completions, with a penalty per missing letter.
5. Score = 2.5 × cost − Zipf frequency − context bonus. Lowest wins; ties go alphabetical.
6. Space applies the best correction only under the rules in the table above.

`AutocorrectCorpusTest` types real typos on the real key layout. Its known misses
(`KNOWN_MISSES`): `faot` (gives `fait`) and `finr` (`fine` and `find` tie, so Space does
nothing); any other miss fails CI. `AutoLanguageCorpusTest` types whole sentences with both
languages (English, French and mixed) and made-up regression cases of the same kind ("the",
"tres", "Je", "On", "Ten"); nothing may change.
