# 10. Offline, with a local usage log

Date: 2026-12-07 · Status: accepted

## Context
A keyboard sees everything typed. Tuning still needs data.

## Decision
No `INTERNET` permission, no telemetry, no learning. A usage log (on by default, off in Settings) is stored on the phone only,
shown by a grey dot under `EN`/`FR`, never kept for password/email/number fields or incognito
fields, and never records clipboard contents or which emoji was typed (`docs/USAGE_LOG.md`).

## Consequences
Tuning is done by the owner sharing the log; missed typos are added to the corpus tests.
