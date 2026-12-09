# 14. Keys never wait for the engine

Date: 2026-12-09 · Status: accepted

## Context
The owner found the keyboard laggy and some presses got lost. The log showed 8–30 ms of engine
work before each key could draw, a full key rebuild on every shift change, and taps landing in
the gaps between keys, where there was no key.

## Decision
- A key types its letter at once. Suggestions, context accents and key tints are computed on
  one background thread and shown only if the word hasn't changed since.
- Space only applies a fix shown for the word as typed, so a late result is never applied.
- Shift relabels keys instead of rebuilding them. Chips are reused.
- Keys fill their cells and the gap is drawn inside them, so there are no dead zones.
- A second Space press within 150 ms is ignored (a bouncing thumb typed three spaces).

## Consequences
The engine must have no mutable state after loading. Suggestions for a selection and swipe
still run on the main thread.
