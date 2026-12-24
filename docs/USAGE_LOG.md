# Typing test log

The keyboard records typing events on the phone only while a **Typing test** session is running in
Settings → Typing test. There is no general usage log. In Settings → Typing test: Share (a `.txt`
file, one JSON object per line), Save (file picker), Copy (the newest ~300 KB) or Delete.

## Privacy

- Stored in the app's no-backup storage (`no_backup/usage_log/`), excluded from Android backups, up
  to 50 MB; oldest days go first.
- No internet permission. The log leaves the phone only when you export it. A shared file stays in
  the app's cache for an hour at least, then is deleted the next time the app starts, Settings opens
  or a log is shared.
- Recorded only inside the typing test field (`com.mirabelle.keyboard.TYPING_GAME`) while a session
  is actively running. Off by default, kept in memory only, and stops immediately on Pause, Stop,
  leaving Settings or restarting the app (P-2, P-8).
- Never recorded in any other app or field (including password, email, URL, number, phone or
  incognito fields). Autofill chips and emoji are not logged, and the field takes no pasted or
  dropped content. A gold-tinted mirabelle key means the typing test session is currently recording.

## Events

Every line has `t` (epoch ms) and `e` (event).

| `e` | Fields | Meaning |
| --- | --- | --- |
| `field_start` | `app`, `inputType`, `imeOptions`, `lang` (en, fr, both), `restarting` | The keyboard opened on a field. |
| `field_end` | | That field lost focus (once per `field_start`). |
| `layout` | `layout`, `density`, `screenW`, `screenH`, `keys` {char: [left, top, width, height]} | Letter key touch rectangles, in the same pixels as `tap` (row 3 heights include the extra downward reach above Space). |
| `tap` | `key`, `x`, `y`, `shift`, `composing` (before the tap) | A letter key press. |
| `key` | `key`, `composing` | Another key (⇧, symbols, apostrophe); `digit` for a number-row or `123` digit key (which digit is not logged). |
| `inword_suggest` | `word`, `words` | Cursor placed inside a word: suggestions for the whole word. |
| `crash` | `stack` | An uncaught exception: types and code lines only, no messages. Written to `no_backup/crash.jsonl`; Settings → Developer shows the newest. |
| `word_delete` with `swipe` | `swipe` (word count) | Words highlighted by sliding left on Backspace and deleted on release. |
| `space_key` | `x` (0–1 across Space), `y` (0 = top), `bounce` | A Space tap. `bounce` = ignored second press. |
| `space_slide` | `chars` | Cursor moved by sliding on Space (negative = left). |
| `engine` | `typed`, `space`, `cands` (`word:kind:cost`) | What the engine returned for a keystroke. |
| `shown` | `mode`, `typed`, `words` | Chips shown. `mode` = words, swipe or selection. |
| `pick` | `via` (chip / keep_typed), `mode`, `index`, `chosen`, `typed`, `shown` | A chip was tapped. |
| `commit` | `via`, `text`, `typed` (when present), `shown` | A word was committed. `space_accept` / `punct_accept`: the fix shown on Space was applied. Any other `via` says what ended a word kept as typed: `space`, `punct`, `enter`, `emoji`, `settings`, `cursor` (slide on Space), `lang_switch`, `backspace_swipe`. |
| `undo_accept` | `corrected`, `typed` | Backspace undid a Space fix. |
| `learn` | `word`, `via` (undo, typed_chip, repeat) | A word went into the personal dictionary. |
| `pair_fix` | `applied` | A French context accent ("du" → "dû") was accepted. |
| `backspace` | `composing`, `deleted` | One character deleted. |
| `word_delete` | `len` | Held ⌫ deleted a word: the characters deleted, never the word. |
| `reopen` | `word` | The cursor landed after a word and it became active again. |
| `selection_suggest` | `word`, `words` | Chips for a selected word. |
| `long_press` | `key` | Held a letter for its accents. |
| `accent` | `key` | Picked an accent on a held letter's row. |
| `swipe` | `points`, `words`, `composing` | A swipe and its words. |
| `page` | `page` | The mirabelle key or Shift moved to a page (letters, symbols_123, symbols_more, emoji). |
| `settings_open` | | The mirabelle key was held: Settings opened. |
| `emoji` | | An emoji was typed (not which one). |
| `space_after_chip` | | Space right after a chip; no second space typed. |
| `sel` | `old`, `new`, `cand` | Cursor or selection moved. |
| `test_session_start` / `test_session_pause` / `test_session_resume` / `test_session_stop` | `session`, `lang` (start), `completed`, `chars`, `ms`, `wpm` (pause/stop) | Typing test session lifecycle. |
| `test_start` / `test_end` | `session`, `id`, `lang` (start), `target`, `typed`, `ms`, `wpm` (end) | Typing test sentence; `lang` is the set (`en`, `fr`, `both`). Taps in between belong to it. |
| `lang` | `lang` | Language picked on Enter's row (en, fr, both). |
| `enter` | | Enter pressed. |
| `space_before_punct_removed` | `punct` | A space taken back before punctuation. |
| `nobreak_space_before_punct` | `punct`, `replaced` | French: a no-break space put before a mark; `replaced` when it took the place of a space. |

## Using it

- Compare each `tap` with the key it was meant for to find keys that get missed, and in which direction.
- `undo_accept`, `keep_typed` and retyped words show bad fixes; test each with a made-up case of the same kind, never the logged word.
- `scripts/preview_personal_words.py <log>` prints the words the personal dictionary would learn from a log.
- Two `tap`s far apart in time with a letter missing between them usually mean a press that hit nothing.
