# 4. Space applies only a shown, confident correction

Date: 2026-12-08 · Status: accepted (replaces the spec's "Space never corrects")

## Context
Never correcting on Space was too slow in practice; silent correction is what the owner hated.

## Decision
Space applies a correction only when the typed token is not a dictionary word, the correction
is within ±1 letter, beats the next candidate by `SPACE_MARGIN`, and is shown beforehand
(`›word` in the strip and on Space). The raw typing is a `"typed"` chip; Backspace right after
undoes the correction; a setting turns it off. Word-ending punctuation accepts it like Space.

## Consequences
Space can change a word, but never unannounced. A Space right after a picked chip adds no
second space (the chip typed it).
