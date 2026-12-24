# To do

Planned work, not yet in `SPEC.md`. Each item becomes its own pull request: spec first, then
tests, then code. Nothing here is built.

## Personal dictionary

- [ ] Read Android's system personal dictionary (read-only), so words added there count as
      personal words too (edits W-16 to W-19).

## Gestures

Gestures stay on Space, Backspace, the mirabelle key and Enter, all with one grammar: hold, a
row over the keys, slide, lift. Letters, Shift, comma and period only type.

- [ ] Hold the mirabelle key: a row `123` `#+=` `☺` `⚙`, the page in use under the finger;
      lift on a page to open it, on `⚙` to open Settings (edits K-15).
- [ ] Hold a chip of a personal word: a row with `Forget`; lift on it removes the word (W-18).
- [ ] Slide up or down on Space: the cursor moves one line per key height
      (`SpaceSlide.lines`), only past one key height so a sideways slide never jumps a line
      (edits K-11).
- [ ] Hold Space still for `LONG_PRESS_MS`, then slide: selects from the cursor, by character
      sideways and by line up and down; Space shows `← select →` while held. Backspace deletes
      the selection, typing replaces it; cut, copy and paste stay in the app's own menu, so
      the keyboard never reads the clipboard (edits K-11).

## Ideas

Not planned yet.

- [ ] A per-key touch offset table computed from the typing test log.
