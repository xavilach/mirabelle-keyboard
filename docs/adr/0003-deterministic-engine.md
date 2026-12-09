# 3. Deterministic word engine in pure Kotlin

Date: 2026-12-09 · Status: accepted

## Context
The owner left Gboard because its neural autocorrect is unpredictable. Corrections must be
explainable and reproducible, and the engine must be testable without a phone.

## Decision
`engine/` holds pure Kotlin with no Android imports. One weighted Damerau-Levenshtein search over
a letters-only trie (accents and apostrophes cost nothing), tap costs in key units from the real
key geometry, completions and corrections ranked separately. Every constant is in
`TuningConfig`. Same input, same output.

## Consequences
`AutocorrectCorpusTest` (real typos) and `ContextModelTest` (held-out sentences) run in CI on
the full dictionaries; the corpus must never get worse. Lookup stays under 2 ms (measured ~0.3 ms).
