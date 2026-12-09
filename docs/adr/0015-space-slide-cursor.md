# 15. Slide on Space to move the cursor

Date: 2026-12-09 · Status: accepted · Replaces the ◀ ▶ keys

## Context
The bottom row was too crowded and Space taps landed on ▶. The owner asked for "space + slide
for left/right".

## Decision
- No ◀ ▶ keys. The bottom row is `123 , Space . Enter`.
- Sliding on Space moves the cursor one character per ~9dp, with a tick, and types nothing.
- A tap types the space on release. Space shows `◂ ▸` so the slide can be seen.
- Emoji moved to a long press on `123`.

## Consequences
Space acts on release, unlike letters, because it has to tell a tap from a slide.
