# Specification

What the keyboard must do. Each line has an ID and how it's checked:
U = unit test, C = typo corpus or held-out sentences, P = on the phone (usage log), L = lint/CI.
`FEATURES.md` says where the code is.

## Layout and keys

| ID | Requirement | Check |
|---|---|---|
| K-1 | One keyboard: `EN` = English + QWERTY, `FR` = French + AZERTY, one key switches both. | P, U (`ImeStartTest`: the keyboard starts in a text field) |
| K-2 | Tap or swipe on the same keys; a slide that starts on a letter is always a swipe. Gestures only on keys that never start a swipe, each shown on the key or by bubbles. | P |
| K-3 | Fixed body height (`kb_body_height`); nothing in the keyboard changes its size. | P |
| K-4 | One strip under the keys: suggestions / next words / clips, no buttons of its own, no digits; 12dp above the system ⌄. Space shows `EN`/`FR` and the log `•`. | P |
| K-5 | Bottom row: symbols key (shows the mirabelle) `,` Space `.` Enter, just above the strip, key edges lined up with the row above. Hold the symbols key: ↑ emoji, ↗ clipboard, → log on/off. Comma and period flick to the marks printed on their sides. | P |
| K-10 | No dead zones: a tap between keys goes to a key. | P |
| K-6 | Letters centred; hints in the top-right corner; long press offers them. Hints are French accents only (à â é è ê ë î ï ô œ ù û ç); EN has none. | P |
| K-7 | Next-letter hint: key background tinted towards the accent by probability; visual only. | U (`nextLetterProbabilities`) |
| K-8 | Emoji panel over the body and the strip (same total height; mirabelle key, ⌫ and Enter in their keyboard places; categories in the side columns and the strip's row), recents on the phone, never logged. Backspace deletes a whole emoji. | P |
| K-9 | Every key does one visible thing; a held key shows its slide choices as bubbles around the finger before any is picked. | review |
| K-11 | Space: slide sideways moves the cursor; slide up switches language; hold turns the keyboard into a trackpad (pause, then move, selects). Shift has no gestures. Slide left on Backspace: highlight words back, delete on release. | P |

## Words and corrections

| ID | Requirement | Check |
|---|---|---|
| W-1 | Suggestions: corrections and completions from one weighted edit-distance search over the language's own dictionary. | U, C |
| W-2 | Accents and apostrophes are free: `ecole` → `école`, `jai` → `j'ai`, French elisions kept (`l'ecole` → `l'école`). | U, C |
| W-3 | Space applies a correction only if the typed word is not a word, the correction is ±1 letter, beats the next by `SPACE_MARGIN`, and is shown on Space first. A dictionary word is never changed, except English `i` → `I`. | C (`AutocorrectCorpusTest`, KEEP cases) |
| W-4 | Backspace right after a Space correction restores the typed word. | P |
| W-5 | Splits (`ibtried` → `I tried`) and merges are chips only. | U |
| W-6 | French context accents (à, dû, où, sûr) are offered like a Space correction and replace the word before only if unchanged. | U (`ContextAccentsTest`) |
| W-7 | Going back into a word (Backspace, tap, arrows) makes it the active word again; with the cursor inside a word, chips suggest for the whole word and replace it; nothing changes without Space or a chip. | P |
| W-8 | Lookup under 2 ms per keystroke. | U (`lookupIsFast`, `contextLookupIsFast`) |
| W-9 | Space never corrects a word of the other language (except adding an apostrophe or accents), never removes a typed apostrophe, and never picks a correction when another is closer to the taps by more than `SPACE_COST_SLACK`. | C (`AutocorrectCorpusTest`, `tapsBeatFrequencyOnSpace`) |
| W-10 | Keys never wait for suggestions. Space only applies a fix shown for the word as typed. A second Space within 150 ms is ignored. | P |

## Context and next words

| ID | Requirement | Check |
|---|---|---|
| N-1 | Context = the last two words of the current sentence or line; `<s>` at its start; resets at . ! ? … and newline. | U (`contextIsTheCurrentSentenceOrLine`) |
| N-2 | After a space, up to 3 next words show in the strip (switch in Settings); a tap types word + space. A pair written in the last `RECENT_WORDS` words is not offered again. | U, C (`pickingOnlyNextWordsNeverLoops`) |
| N-3 | While typing, likely followers get a capped bonus and are offered as completions. | U, C (`ContextModelTest`) |
| N-4 | Series continue: counting, ordinals, days, months, seasons (EN, FR). | U (`seriesContinue`) |
| N-5 | With context, one-key slips are never fixed less often than without. | C (assertion) |

## Privacy and platform

| ID | Requirement | Check |
|---|---|---|
| P-1 | No `INTERNET` permission, no telemetry, nothing learnt on the phone. | L (manifest review) |
| P-2 | Usage log off by default (hold the mirabelle key and slide right, or Settings, turns it on); on the phone only, never in password/email/number/incognito fields; clipboard and emoji content never logged. | P |
| P-3 | Password-manager inline autofill (Bitwarden) keeps working. | P |
| P-4 | Dark theme only, one accent colour. | review |

## Quality gates (CI)

| ID | Requirement |
|---|---|
| Q-1 | ruff, ktlint, Android lint (errors) pass. |
| Q-2 | All JVM tests pass; the typo corpus misses at most 1 per language. |
| Q-3 | Engine coverage ≥ 90% lines, ≥ 70% branches. |
