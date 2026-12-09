# 13. When Space doesn't fix a word

Date: 2026-12-09 · Status: accepted · Refines [4](0004-space-accepts-shown-corrections.md)

## Context
Space could make fixes the user then has to undo: "Remove" → "Rénové" (English typed in French),
"J'ai" → "Jai" (French typed in English), and "Aok" → "All" when the taps pointed at "Apk".

## Decision
Space applies no fix when:
- the word (3+ letters) is a word in the other language, unless the fix only adds an apostrophe
  or accents ("dont" → "don't"). The other language is only checked, never suggested.
- the fix would remove an apostrophe the user typed.
- another candidate is closer to the taps by more than `SPACE_COST_SLACK`.

English `i`, `i'm`… become `I`, `I'm`… on Space, shown first like any fix.
Common keyboard words that wordfreq lacks (refactor, azerty, qwerty…) are added by the
dictionary script.

## Consequences
Each case is a test in `AutocorrectCorpusTest`.
