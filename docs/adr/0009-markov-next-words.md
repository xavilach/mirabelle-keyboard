# 9. Next words from a static Markov chain

Date: 2026-12-09 · Status: accepted

## Context
The owner asked for next-word prediction that stays deterministic and offline.

## Decision
A second-order chain per language counted in CI from Tatoeba sentences
(`scripts/generate_bigrams.py`): followers of each word and word pair, restarting at sentence
ends and new lines (`<s>` state). On the phone it is packed into sorted arrays (`NextWordModel`).
It drives up to 3 next-word chips after a space, a capped score bonus while typing, and
completions of likely followers. Fixed series (counting, days, months, ordinals) are rules
(`Sequences`). 2% of sentences are held out and measured in `ContextModelTest`.

## Consequences
APK +2 MB, a few MB of memory, loaded off the main thread. Quality is bounded by Tatoeba's style;
misses from the usage log become tests.
