# 6. One keyboard: QWERTY/AZERTY, tap or swipe

Date: 2026-12-09 · Status: accepted

## Context
Fifteen experimental modes (T9, multi-tap, flick, hex, round, Morse, Braille, chord, Dasher…)
were tried; the owner kept typing on the normal layout.

## Decision
One keyboard. `EN` = English + QWERTY, `FR` = French + AZERTY, switched by one key. Tap or
swipe on the same keys (`SwipeFrameLayout`). Fixed body height. The removed modes stay removed.

## Consequences
Less code, one geometry to tune. Language dictionaries stay strictly separate.
