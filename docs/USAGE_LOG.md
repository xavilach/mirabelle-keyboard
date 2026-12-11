# Usage log

The keyboard keeps a log on the phone so it can be tuned to how you type. In Settings:
Share (a `.txt` file, one JSON object per line), Save (file picker) or Copy (the newest ~300 KB).

## Privacy

- Stored in the app's private storage (`files/usage_log/`), up to 50 MB; oldest days go first.
- No internet permission. The log leaves the phone only when you export it.
- Not recorded in password, email, URL, number or phone fields, or in incognito fields
  (`IME_FLAG_NO_PERSONALIZED_LEARNING`). Autofill chips, clipboard contents and emoji are not logged.
- Off by default. The mirabelle key's menu (log), or the Settings switch, turns it on or off; `log_on` and `log_off` mark the change. A `•` after `EN`/`FR` on Space means the field is logged.

## Events

Every line has `t` (epoch ms) and `e` (event).

| `e` | Fields | Meaning |
| --- | --- | --- |
| `field_start` / `field_end` | `app`, `inputType`, `imeOptions`, `lang` | A field gained or lost focus. |
| `layout` | `layout`, `density`, `screenW`, `screenH`, `keys` {char: [left, top, width, height]} | Letter key rectangles, in the same pixels as `tap`. |
| `tap` | `key`, `x`, `y`, `shift`, `composing` (before the tap) | A letter key press. |
| `key` | `key`, `composing` | Another key (⇧, symbols, apostrophe); `digit` for a number-row key (which digit is not logged). |
| `inword_suggest` | `word`, `words` | Cursor placed inside a word: suggestions for the whole word. |
| `crash` | `stack` | An uncaught exception: types and code lines only, no messages. Written to `crash.jsonl` even when the log is off; Settings shows the newest. |
| `word_delete` with `swipe` | `swipe` (word count) | Words highlighted by sliding left on Backspace and deleted on release. |
| `space_key` | `x` (0–1 across Space), `y` (0 = top), `bounce` | A Space tap. `bounce` = ignored second press. |
| `space_slide` | `chars` | Cursor moved by sliding on Space (negative = left). |
| `engine` | `typed`, `space`, `cands` (`word:kind:cost`) | What the engine returned for a keystroke. |
| `shown` | `mode`, `typed`, `words` | Chips shown. `mode` = words, swipe, alternates or selection. |
| `pick` | `via` (chip / keep_typed), `chosen`, `typed`, `shown` | A chip was tapped. |
| `commit` | `via`, `text`, `typed`, `shown` | A word was committed. `space_accept` / `punct_accept`: the fix shown on Space was applied. |
| `undo_accept` | `corrected`, `typed` | Backspace undid a Space fix. |
| `pair_fix` | `applied` | A French context accent ("du" → "dû") was accepted. |
| `backspace` | `composing`, `deleted` | One character deleted. |
| `word_delete` | `composing`, `deleted` | Held ⌫ deleted a word. |
| `reopen` | `word` | The cursor landed after a word and it became active again. |
| `selection_suggest` | `word`, `words` | Chips for a selected word. |
| `long_press` | `key` | Held a letter for its accents. |
| `accent` | `key` | Picked an accent on a held letter's twig. |
| `swipe` | `points`, `words`, `composing` | A swipe and its words. |
| `edit` | `action` | Clipboard history opened (clipboard) or a clip pasted (clip_paste). |
| `page` | `page` | The mirabelle key or Shift moved to a page (letters, symbols_123, symbols_more, emoji). |
| `menu` | `item` | A mirabelle menu item was picked (lang, auto, clip, log, fixes, haptics, tint, app). |
| `emoji` | | An emoji was typed (not which one). |
| `space_after_chip` | | Space right after a chip; no second space typed. |
| `sel` | `old`, `new`, `cand` | Cursor or selection moved. |
| `test_start` / `test_end` | `id`, `lang`, `target`, `typed`, `ms`, `charErrors`, `wpm` | Typing test. Taps in between belong to it. |
| `enter`, `lang`, `space_before_punct_removed` | | Enter pressed, language switched, a space taken back before punctuation. |

## Using it

- Compare each `tap` with the key it was meant for to find keys that get missed, and in which direction.
- `undo_accept`, `keep_typed` and retyped words show bad fixes; add them to `AutocorrectCorpusTest`.
- Two `tap`s far apart in time with a letter missing between them usually mean a press that hit nothing.
