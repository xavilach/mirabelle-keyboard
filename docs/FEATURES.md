# Features

What the keyboard does and where the code is. Paths are under
`app/src/main/java/com/mirabelle/keyboard/` unless noted.

## Layout

| Feature | Behaviour | Code |
|---|---|---|
| QWERTY / AZERTY | English uses QWERTY, French uses AZERTY. Rows are built in code. | `KeyLayouts.kt`, `renderQwertyRows()` |
| `EN`/`FR` | Shown on Space (`◂ EN ▸`), with the other language small at its top; slide up on Space to switch language, dictionary and layout. A `•` after it means the field is logged (the log is off by default). | `setFrench()`, `refreshSpaceLabel()` |
| Strip | Under the keys, the full width: suggestions while typing, next words after a space, or the clipboard history. | `keyboard_root.xml`, `renderChips()` |
| Fixed height | The body is always 236dp, the strip 44dp. Nothing in the keyboard changes its size. | `dimens.xml` (`kb_body_height`) |
| Bottom row | Symbols (the mirabelle) `,` Space `.` Enter, lined up with the keys above, with a 12dp gap under it for the system ⌄. | `layout_qwerty_azerty.xml` |
| No dead zones | Keys fill their cells; the gap between keys is drawn, not empty. A tap between two keys goes to one of them. | `insetKey()`, `insetBottomRow()` |
| Emoji | Long-press the mirabelle key (it shows a small ☺ in its corner). The panel covers the keys and the strip, so the keyboard keeps its height. The mirabelle key (back to letters), ⌫ and Enter stay where they are; the emoji grid is in the middle; categories fill the rest of the side columns (3 left, 2 right) and the strip's row (3). Recents stay on the phone and aren't logged. | `EmojiPanel.kt`, `showEmojiPanel()` |
| Symbols | `123` and `#+=` pages. | `KeyLayouts.SYMBOLS_123`, `SYMBOLS_MORE` |
| Enter | Shows and does the field's action (Send, Search, Go, Next, Done) or a new line. | `enterLabel()`, `handleEnter()` |
| Look | Dark greys, one mirabelle-gold accent, rounded keys. The symbols key shows the mirabelle in its colours. Dark only. | `colors.xml`, `styles.xml` |
| Name and icon | Mirabelle (`com.mirabelle.keyboard`), with a mirabelle plum icon. | `strings.xml`, `drawable/ic_launcher_*` |

## Typing

| Feature | Behaviour | Code |
|---|---|---|
| Taps | Letters type on press; comma and period on release (they also flick). Each tap's position goes to the engine in key units. | `onQwertyCharTouch()`, `KeyCoordinateTracker.kt` |
| Space | Types on release. Slide left or right to move the cursor (one character per ~9dp); slide up to switch language. Hold still: trackpad (keys fade; move sideways for characters, up/down for lines, ~28dp per line; pause after moving, then move, to select). A second press within 150 ms is ignored. | `attachSpace()`, `HoldBubbles.showPad()` |
| Swipe | Slide from a letter to swipe a word. The first match is typed, the rest are chips. | `SwipeFrameLayout.kt`, `predictSwipe()` |
| Hold, then slide | A held key shows its choices as bubbles around the finger; the one the slide points at fills gold. Mirabelle key: ↑ emoji (also on release without a slide), ↗ clipboard history, → usage log on/off. Comma and period: their four flick marks. | `HoldBubbles.kt`, `attachHoldMenu()`, `attachSymbolsKey()` |
| Shift | A drawn arrow: outline when off, filled gold for one capital, filled gold with a bar for caps lock. Tap for one capital, again for caps lock, again for off. Capital at sentence start when the field asks for it. No gestures. | `shiftState`, `updateAutoCaps()` |
| Inside a word | With the cursor inside a word, the strip suggests for the whole word and a tap replaces it. Typing there types plainly (no Space correction on part of a word). | `suggestForWordAroundCursor()`, `letterAfterCursor()` |
| Long press | Hints sit small in the key's top-right corner; the letter stays centred (`KeyButton`). In French, holding a letter offers its accents (à â é è ê ë î ï ô œ ù û ç). English has none. No flicks on letters: a slide from a letter is always a swipe. | `alternatesFor()`, `ACCENTS_FR` |
| Key tint | Likely next letters get a key tinted towards gold. Looks only; touch areas don't change. | `updateNextLetterHints()` |
| Backspace | Deletes one character (a whole emoji). Held, it repeats, then deletes whole words (`⌫w`). Slide left: whole words back from the cursor are highlighted, one more every 24dp (fewer when sliding back); lifting deletes them. | `startBackspaceRepeat()`, `attachBackspaceRepeat()` |
| Haptics | A light tick per key. Can be turned off. | `tap()` |
| Speed | Suggestions are computed on a background thread; keys never wait for them. | `refreshWordSuggestions()` |

## Suggestions and corrections

| Feature | Behaviour | Code |
|---|---|---|
| Chips | Up to 4. Tapping one types it and a space. | `renderSuggestionChips()`, `onChipTapped()` |
| Engine | Weighted edit distance over a letters-only trie; where you tapped sets the cost. Details below. | `engine/DeterministicPredictor.kt` |
| Space correction | Space fixes a word only if it isn't in the dictionary, the fix is ±1 letter and clearly better than the next one, and it's shown first (`›word`, also on Space). Can be turned off. | `spaceChoice()`, `handleSpace()` |
| Space won't fix | A word from the other language, a word with an apostrophe you typed, or when another word is closer to your taps. | `isForeignWord`, `SPACE_COST_SLACK` |
| `i` → `I` | English only, shown on Space like any fix. | `capitalForm()` |
| "typed" chip | Keeps what you typed. | `applyEngineResult()` |
| Undo a fix | Backspace right after a Space fix puts your word back. | `lastAutoAccept`, `revertedWord` |
| Accents and apostrophes | Not needed when typing: `ecole` → `école`, `jai` → `j'ai`, `dont` → `don't`. | `lettersKey()` |
| French elision | `l'ecole` keeps `l'` and corrects `ecole`. | `suggest(elision = true)` |
| Case | `Teh` → `The`, `TEH` → `THE`. | `formatCase()` |
| Split chip | `ibtried` → `I tried`, `ofthe` → `of the`. | `bestSplit()` |
| Merge chip | `aujourd hui` → `aujourd'hui`. | `mergeWith()` |
| French accents from context | `a côté` → `à côté`, `j'ai du dormir` → `dû`, `là ou` → `où`, `bien sur` → `sûr`. Shown on Space; only changes the word before if it's unchanged. | `engine/ContextAccents.kt` |
| Punctuation | `. , ? ! : ; ) …` accept the fix shown on Space. The space Space added is taken back before `. , ) …` (and `? ! : ;` in English). Flicks: period ↑ `?` → `!` ← `…` ↓ `:`; comma ↑ `'` → `-` ← `;` ↓ `"`, printed on the key's sides. `'` and `-` inside a word join the word. | `commitPunctuation()`, `attachPunctuationKey()`, `KeyButton.edgeHints` |
| Back into a word | When the cursor lands right after a word, it becomes the active word again. | `reopenWordBeforeCursor()` |
| Selected word | Select one word to get chips that replace it. | `suggestForSelection()` |
| Next words | After a space, up to 3 likely next words show in the strip. They come from the last two words of the sentence or line, counted from Tatoeba in CI. Counting, days, months and seasons continue ("five six" → seven). A pair already written in the last 24 words is not offered again, so tapping only next words never loops. Can be turned off. | `engine/NextWordModel.kt` (`recentWords()`), `engine/Sequences.kt` |
| Context while typing | A word that often follows the previous one gets a small, capped boost. | `contextBonus()` |
| No double space | Space right after a picked chip adds nothing; the chip already typed one. | `chipSpaceText` |
| Dictionaries | ~40k English and ~60k French words from wordfreq, built in CI, with common misspellings removed. The two languages are never mixed. | `scripts/generate_dictionaries.py`, `DictionaryManager.kt` |

## Clipboard

| Feature | Behaviour | Code |
|---|---|---|
| Clipboard strip | Hold the mirabelle key, slide up-right: up to 4 recent clips in the strip; a tap pastes one, `‹` closes it. Typing brings suggestions back. | `renderTools()`, `setToolPage()` |
| Clipboard | Last 10 clips for an hour, in memory only. Skips sensitive clips; never logged. | `ClipboardHistory.kt` |

## Privacy

| Feature | Behaviour | Code |
|---|---|---|
| Sensitive fields | Password, email, URL, number and phone fields: no suggestions, no swipe, no log. | `isSensitiveField` |
| Autofill | Password-manager chips (Bitwarden) show in the strip. | `onInlineSuggestionsResponse()` |
| Offline | No internet permission. Nothing is learnt on the phone. | `AndroidManifest.xml` |

## App

| Feature | Behaviour | Code |
|---|---|---|
| Settings | Enable/switch keyboard, Space fixes, vibration, next words, numbers, key tint, typing test, usage log. | `SettingsActivity.kt` |
| Typing test | On the settings screen: type the sentence, tap Done, get speed and errors. Logged. | `TypingTest.kt` |
| Usage log | Taps, suggestions and commits, on the phone only. Share, save or copy from Settings. A crash is recorded (types and code lines only) and shown in Settings. | `UsageLogger.kt`, `docs/USAGE_LOG.md` |
| Builds | CI builds dictionaries, runs checks and tests, and uploads `mirabelle-<version>.apk`. | `.github/workflows/build-apk.yml` |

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
