# To do

Planned work, not yet in `SPEC.md`. Each item becomes its own pull request: spec first, then
tests, then code. Nothing here is built.

## Personal dictionary

Words you keep typing stop being corrected. Changes P-1 ("nothing learnt on the phone").

- [ ] Spec: edit P-1; add W-13 (when a word is learnt), W-14 (what a learnt word does), W-15
      (Settings and Forget), W-16 (storage).
- [ ] A word is learnt when:
  - a Space correction of it is undone with Backspace and it is then committed unchanged;
  - its `"typed"` chip is tapped and it is in neither dictionary;
  - it is in neither dictionary and is committed unchanged, with no correction shown, in 3
    different fields.
- [ ] Never learnt: in the fields of P-5, fields with no suggestions, incognito fields; tokens
      with digits or one letter; emoji, autofill, swiped words. Counts of words not yet learnt
      are capped at 200, oldest dropped.
- [ ] A learnt word goes into both the English and the French predictor at one fixed frequency
      (`PERSONAL_FREQ` in `TuningConfig`, about Zipf 4.5): Space never changes it, it is
      offered as a correction, completion and swiped word, and it counts for neither language
      in the auto-language lean. Spelled as typed most often, capitals kept.
- [ ] `engine/PersonalWords.kt` (pure Kotlin): the learning rule and the file format, unit- and
      mutation-tested. `DeterministicPredictor.setPersonal()` adds the entries to the trie,
      frequencies and swipe index. Corpus tests run with an empty list.
- [ ] Stored in `personal_words.tsv` in `noBackupFilesDir` (the app allows Android backup;
      this folder is never backed up). Never in the usage log export.
- [ ] Settings → Typing: Learn words (on by default); Personal words: the list, delete, add,
      clear all.
- [ ] Usage log: a `learn` event with `via` (undo, typed_chip, repeat).
- [ ] `scripts/preview_personal_words.py <log>`: prints what the rule would learn from a usage
      log given on the command line, to check the threshold of 3 fields. The log itself is
      never committed.
- [ ] Later: read Android's system personal dictionary (read-only) so words added there count.

## Gestures

Gestures stay on Space, Backspace, the mirabelle key and Enter, all with one grammar: hold, a
row over the keys, slide, lift. Letters, Shift, comma and period only type.

- [ ] Hold the mirabelle key: a row `123` `#+=` `☺` `⚙`, the page in use under the finger;
      lift on a page to open it, on `⚙` to open Settings (edits K-15).
- [ ] Hold a chip of a personal word: a row with `Forget`; lift on it removes the word (W-15).
- [ ] Slide up or down on Space: the cursor moves one line per key height
      (`SpaceSlide.lines`), only past one key height so a sideways slide never jumps a line
      (edits K-11).
- [ ] Hold Space still for `LONG_PRESS_MS`, then slide: selects from the cursor, by character
      sideways and by line up and down; Space shows `← select →` while held. Backspace deletes
      the selection, typing replaces it; cut, copy and paste stay in the app's own menu, so
      the keyboard never reads the clipboard (edits K-11).

## Correction settings

Settings → Typing → Correction: Off, Gentle, Normal (default), Bold. Each level is a fixed set
of `TuningConfig` values, so the same taps and level always give the same word.

- [ ] Spec: replace the Space corrections switch of W-3 with the four levels.
- [ ] Off = no Space corrections. Gentle, Normal and Bold set `SPACE_MARGIN` and
      `SPACE_COST_SLACK` (Normal = today's values); W-3's ±1 letter and W-9's rules hold at
      every level.
- [ ] `AutocorrectCorpusTest` runs at each level, each with its own list of known misses;
      Normal must not get worse, Gentle must make no change that Normal does not.
- [ ] Separate switches, both on by default: French context accents (W-6) and punctuation
      accepting the correction shown on Space (W-12).
- [ ] Not exposed: the edit costs, the context weight and the auto-language thresholds. Their
      values are tuned together against the corpora and would break the corpus guarantees.
