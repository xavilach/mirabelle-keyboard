# 8. Static dictionaries from wordfreq, cleaned

Date: 2026-12-09 · Status: accepted

## Context
wordfreq lists frequent misspellings (teh, recieve, déja) as words, and a dictionary word is
never corrected.

## Decision
`scripts/generate_dictionaries.py` builds EN (40k) and FR (60k) lists in CI, drops words that
are much rarer than a word one slip or one accent away, and adds elisions/hyphenated forms.
Nothing is learnt on the phone.

## Consequences
The repo keeps small seed files; full dictionaries exist only in CI builds and local test runs.
