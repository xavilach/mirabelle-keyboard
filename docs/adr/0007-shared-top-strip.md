# 7. One shared top strip instead of a number row

Date: 2026-12-09 · Status: accepted

## Context
A number row, a tool row and a suggestion row cost height or shrank keys. Gboard, HeliBoard and
FUTO use one strip whose content changes.

## Decision
One strip: `EN`/`FR` left, `✎` right; between them suggestions while typing, next words after
a space, tools when `✎` is on, emoji/clipboard as their own views. Top-row
letters show and long-press their digit.

Update (Dec 9): the owner asked to drop the digits from the strip, since top-row long
press already types them. The strip is empty when there is nothing to suggest, and the
"Numbers above the keys" setting is gone.

## Consequences
The keyboard is one row shorter with the same key size. Tools never move the keys.
