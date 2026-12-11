# Features

What the keyboard does and where the code is. Paths are under
`app/src/main/java/com/mirabelle/keyboard/` unless noted.

## Layout

| Feature | Behaviour | Code |
|---|---|---|
| Layouts | Settings → Layout: Match language (QWERTY for English, AZERTY for French), QWERTY, AZERTY or BÉPO, whatever the dictionary. BÉPO's `é` key counts as `e` for corrections. Rows are built in code; ⇧ and ⌫ fill what the letters leave of ten keys. | `KeyLayouts.letters()`, `keyWeights()`, `renderQwertyRows()` |
| Number row | Settings → Number row (off by default): digits above the letters, on the letter page; the keyboard is one row taller. | `renderNumberRow()`, `row0` |
| `EN`/`FR` | Shown on Space (`◂ EN ▸`); the mirabelle key's menu switches language, dictionary and layout. A `•` after it means the field is logged (the log is off by default). | `setFrench()`, `refreshSpaceLabel()` |
| Auto language | `auto` in the mirabelle menu: the layout stays, and each word goes to the English or the French dictionary, whichever has it, else whichever suggests better, leaning to the language of the sentence's last words. Space shows `◂ FR+EN ▸` (picked language first). French accents on held letters in both layouts. | `engine/AutoLanguage.kt`, `AUTO_LANG_LEAN`, `AUTO_LANG_WORDS` |
| Strip | Under the keys, the full width: suggestions while typing, or the clipboard history. Empty after a space. | `keyboard_root.xml`, `renderChips()` |
| Fixed height | The body is 236dp on screens at least 600dp tall and 210dp on shorter ones; in landscape 140dp; times Settings → Keyboard height (80–130%), plus a row with the number row. The strip is 44dp. Nothing while typing changes its size. | `dimens.xml` (`kb_body_height`), `KeyboardSize`, `applyBodyHeight()` |
| Bottom row | Symbols (the mirabelle) `,` Space `.` Enter, lined up with the keys above, with a 12dp gap under it for the system ⌄. | `layout_qwerty_azerty.xml` |
| No dead zones | Keys fill their cells; the gap between keys is drawn, not empty. A tap between two keys goes to one of them. | `insetKey()`, `insetBottomRow()` |
| Emoji | The third alternate page (Shift from `#+=`): common text faces (`:) ;) :D …`) and the most used emoji, as keys. Never logged by name. | `KeyLayouts.EMOJI`, `commitEmoji()` |
| Symbols | Tap the mirabelle key to switch between the letters and the alternate pages (opening on `123`). On those, Shift cycles `123` → `#+=` → emoji and shows the next page's name. The mirabelle key always shows the mirabelle. A number, phone or date field opens on `123`; other fields open on the page last used in a text field, so the page stays from one text field to the next. On the alternate pages the character keys are a lighter grey, so the page shows at a glance; Shift, Backspace and the bottom row keep their colours. | `KeyLayouts.toggleAlternate()`, `nextAlternate()`, `pageForField()`, `toggleSymbols()` |
| Enter | Shows and does the field's action (Send, Search, Go, Next, Done) or a new line. | `enterLabel()`, `handleEnter()` |
| Look | Dark greys, one mirabelle-gold accent, rounded keys. Sized for 320–480dp-wide phones at any density; a lower body in landscape (`values-land/dimens.xml`); the menu tree scales to the keyboard (`MenuTracker.fit`). `ScreenSizesTest` saves a screenshot of each size in the test reports (`screens/`). The symbols key shows the mirabelle in its colours. Dark only. | `colors.xml`, `styles.xml` |
| Name and icon | Mirabelle (`com.mirabelle.keyboard`), with a mirabelle plum icon. | `strings.xml`, `drawable/ic_launcher_*` |

## Typing

| Feature | Behaviour | Code |
|---|---|---|
| Taps | Letters, comma and period type on press. Each tap's position goes to the engine in key units. | `onQwertyCharTouch()`, `KeyCoordinateTracker.kt` |
| Space | Types on release. Slide left or right to move the cursor (one character per ~9dp); it shows `◂ EN ▸` or `◂ FR ▸`. A second press within 150 ms is ignored. | `attachSpace()` |
| Swipe | Slide from a letter to swipe a word. The first match is typed, the rest are chips. | `SwipeFrameLayout.kt`, `predictSwipe()` |
| Mirabelle menu | Hold the mirabelle key: the keyboard greys out and a mirabelle tree grows from the key, only upwards and sideways: a tapering trunk up and to the right to a fork in the middle, then tapering branches with green leaves to bubbles spread evenly on a symmetric crown (165° to 15° around the fork, wider than tall): other language, auto, options › (in the middle), clip, log. Sliding onto options grows branches up and out to fixes, vibrate, tint, settings on an outer crown, symmetric about options. Lift on a bubble to do it; elsewhere does nothing. The bubble under the finger is gold like the fruit; switches show ✓ while on. Branches grow in over `MENU_GROW_MS` (220 ms). | `engine/MenuTree.kt`, `HoldBubbles.kt`, `attachSymbolsKey()`, `runMenu()` |
| Shift | A drawn arrow: outline when off, filled gold for one capital, filled gold with a bar for caps lock. Tap for one capital, again for caps lock, again for off. Capital at sentence start when the field asks for it. No gestures. | `shiftState`, `updateAutoCaps()` |
| Inside a word | With the cursor inside a word, the strip suggests for the whole word and a tap replaces it. Typing there types plainly (no Space correction on part of a word). | `suggestForWordAroundCursor()`, `letterAfterCursor()` |
| Long press | Hints sit small in the key's top-right corner; the letter stays centred (`KeyButton`). In French, holding a letter opens a row over the keys, one key-height up: the letter under the finger, then its accents (à â é è ê ë î ï ô œ ù û ç). Slide sideways and lift to type the highlighted one; lifting on the letter, or far above or below, keeps it. English has none. No flicks on letters: a slide from a letter is always a swipe. | `alternatesFor()`, `showAlternates()`, `engine/AccentRow.kt`, `HoldBubbles.drawRow()`, `ACCENTS_FR` |
| Key tint | Likely next letters get a gold key: the accent darkened towards black, from 50% to 80% of full gold, never mixed with grey. Looks only; touch areas don't change. | `updateNextLetterHints()`, `engine/KeyTint.kt` |
| Backspace | Deletes one character (a whole emoji). Held, it repeats, then deletes whole words (`⌫w`). Slide left: whole words back from the cursor are highlighted, one more every 40dp (fewer when sliding back); lifting deletes them. | `startBackspaceRepeat()`, `attachBackspaceRepeat()` |
| Haptics | A light tick per key. Can be turned off. | `tap()` |
| Speed | Suggestions are computed on a background thread; keys never wait for them. | `refreshWordSuggestions()` |

## Suggestions and corrections

| Feature | Behaviour | Code |
|---|---|---|
| Chips | Up to 4. Tapping one types it and a space. | `renderSuggestionChips()`, `onChipTapped()` |
| Engine | Weighted edit distance over a letters-only trie; where you tapped sets the cost. Details below. | `engine/DeterministicPredictor.kt` |
| Space correction | Space fixes a word only if it isn't in the dictionary, the fix is ±1 letter and clearly better than the next one, and it's shown first (`›word`, also on Space). Can be turned off. | `spaceChoice()`, `handleSpace()` |
| Space won't fix | A word from the other language, a word with an apostrophe you typed, a word whose first letter it would drop ("gboard"), or when another word is closer to your taps. | `isForeignWord`, `SPACE_COST_SLACK` |
| `i` → `I` | English only, shown on Space like any fix. | `capitalForm()` |
| "typed" chip | Keeps what you typed. | `applyEngineResult()` |
| Undo a fix | Backspace right after a Space fix puts your word back. | `lastAutoAccept`, `revertedWord` |
| Accents and apostrophes | Not needed when typing: `ecole` → `école`, `jai` → `j'ai`, `dont` → `don't`. | `lettersKey()` |
| French elision | `l'ecole` keeps `l'` and corrects `ecole`. | `suggest(elision = true)` |
| Case | `Teh` → `The`, `TEH` → `THE`. | `formatCase()` |
| Split chip | `ibtried` → `I tried`, `ofthe` → `of the`. | `bestSplit()` |
| Merge chip | `aujourd hui` → `aujourd'hui`. | `mergeWith()` |
| French accents from context | `a côté` → `à côté`, `j'ai du dormir` → `dû`, `là ou` → `où`, `bien sur` → `sûr`. Shown on Space; only changes the word before if it's unchanged. | `engine/ContextAccents.kt` |
| Punctuation | `. , ? ! : ; ) …` accept the fix shown on Space. The space Space added is taken back before `. , ) …` (and `? ! : ;` in English). | `commitPunctuation()` |
| Back into a word | When the cursor lands right after a word, it becomes the active word again. | `reopenWordBeforeCursor()` |
| Selected word | Select one word to get chips that replace it. | `suggestForSelection()` |
| Context model | A second-order chain from Tatoeba (the last two words of the sentence or line) that only ranks corrections and completions while a word is typed. Nothing is offered after a space. | `engine/NextWordModel.kt`, `scripts/generate_bigrams.py` |
| Context while typing | A word that often follows the previous one gets a small, capped boost. | `contextBonus()` |
| No double space | Space right after a picked chip adds nothing; the chip already typed one. | `chipSpaceText` |
| Dictionaries | ~40k English and ~60k French words from wordfreq, built in CI, with common misspellings removed. The two languages are never mixed: with auto language each word still uses one of them. | `scripts/generate_dictionaries.py`, `DictionaryManager.kt` |

## Clipboard

| Feature | Behaviour | Code |
|---|---|---|
| Clipboard strip | Mirabelle menu → clip: up to 4 recent clips in the strip; a tap pastes one, `‹` closes it. Typing brings suggestions back. | `renderTools()`, `setToolPage()` |
| Clipboard | Last 10 clips for an hour, in memory only. Skips sensitive clips; never logged. | `ClipboardHistory.kt` |

## Privacy

| Feature | Behaviour | Code |
|---|---|---|
| Sensitive fields | Password, email, URL, number and phone fields: no suggestions, no swipe, no log. | `isSensitiveField` |
| Autofill | Password-manager chips (Bitwarden) show in the strip. | `onInlineSuggestionsResponse()` |
| Offline | The keyboard has no internet permission. Nothing is learnt on the phone. | `AndroidManifest.xml` |

## App

| Feature | Behaviour | Code |
|---|---|---|
| Settings | Sections that open and close (Setup, Layout, Typing, Typing test, Test fields, Usage log): enable and choose the keyboard; layout, number row, keyboard height; autocorrect on Space, next-letter highlight, vibration; typing test; test fields; usage log. | `SettingsActivity.kt`, `activity_settings.xml` |
| Test fields | A card with one field per kind the keyboard treats differently (capitals, multi-line, no suggestions, incognito, email, URL, passwords, PIN, numbers, phone, date, time, Enter actions), each saying what the keyboard should do there. | `TestFields.kt`, `addTestFields()` |
| Typing test | On the settings screen: type the sentence, tap Done, get speed and errors. Logged. | `TypingTest.kt` |
| Usage log | Taps, suggestions and commits, on the phone only. Share, save or copy from Settings. A crash is recorded (types and code lines only) and shown in Settings. | `UsageLogger.kt`, `docs/USAGE_LOG.md` |
| Builds | CI builds dictionaries, runs checks and tests (coverage and mutation score of the engine), and uploads the release builds `mirabelle-<version>.apk` and `mirabelle-updater-<version>.apk` (shrunk, not debuggable) and the keyboard's debug build `mirabelle-<version>-debug.apk`; a build on `main` releases all three. The updater installs only the release builds. | `.github/workflows/build-apk.yml`, `scripts/check_coverage.py`, `scripts/check_mutation.py` |

## Updater

A separate app, `Mirabelle updater` (`updater/`, `com.mirabelle.updater`). It is the only part that goes online.

| Feature | Behaviour | Code |
|---|---|---|
| Release check | Reads this repository's latest GitHub release: `mirabelle-<version>.apk` is the keyboard, `mirabelle-updater-<version>.apk` the updater. Offers one when it is newer than the installed one, or not installed. | `Releases.kt`, `Updater.latest()` |
| Screen | Installed and latest versions of both, Install buttons, Check now, the automatic-updates switch. | `UpdaterActivity.kt`, `activity_updater.xml` |
| Install | Downloads the APK and hands it to Android's package installer, without a confirmation where Android allows it; otherwise Android's confirmation shows (or a notification asks for it). | `Updater.downloadAndInstall()`, `InstallReceiver.kt` |
| Automatic updates | On by default: every 12 hours, with a network, installs a newer keyboard, then a newer updater. | `UpdateJob.kt` |

## How the engine ranks words

Same taps, same text, same result. All numbers are in `engine/TuningConfig.kt`.

1. Tap positions are in key units: 1.0 is one key across or one row down.
2. Words are stored by their bare letters (`aujourd'hui` → `aujourdhui`), so accents and apostrophes are free.
3. One trie walk with a Damerau-Levenshtein row per letter. Costs: neighbouring key 0.6, rising to 1.6 for a far key; swapped letters 0.7; missed double letter 0.4; doubled letter 0.45; extra letter next to its neighbour 0.75; other extra or missing letter 1.0. Budget: 0.7 (2 letters), 1.1 (up to 4), 1.7 (up to 6), 2.3 beyond.
4. Full matches are corrections. Longer words that start the same way are completions, with a penalty per missing letter.
5. Score = 2.5 × cost − Zipf frequency − context bonus. Lowest wins; ties go alphabetical.
6. Space applies the best correction only under the rules in the table above.

`AutocorrectCorpusTest` types real typos on the real key layout. Current misses:
`faot` (gives `fait`) and `finr` (`fine` and `find` tie, so Space does nothing).

## Ideas not built yet

- A per-key touch offset table computed from the log.
- A personal word list you edit in Settings.
- A "don't fix this word" chip after the same fix is undone twice.
