# 1. Record architecture decisions

Date: 2026-12-09 · Status: accepted

## Context
The keyboard changed fast (T9, pads, flick, swipe, then one keyboard). Without a record, the
reasons behind a rule get lost and removed features come back.

## Decision
Every decision that shapes behaviour or structure gets a short ADR in `docs/adr/`
(context, decision, consequences). A superseded ADR stays, marked "superseded by N".
The owner's rules at the top of `CLAUDE.md` stay the short, binding summary.

## Consequences
New features cite or add an ADR in their pull request.
