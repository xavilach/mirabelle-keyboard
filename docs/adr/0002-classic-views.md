# 2. Classic Android views, no Compose

Date: 2026-12-07 · Status: accepted

## Context
An input method is created often and must show at once. Compose adds start-up cost and a
large runtime to an app that draws a few dozen buttons.

## Decision
XML layouts and `View`s (`LinearLayout`, `Button`, `GridView`), built or changed in code where
needed (letter rows, strip, emoji grid).

## Consequences
Fast cold start, small APK. UI logic lives in `BilingualImeService.kt` and is checked on the
phone; anything worth unit-testing moves to `engine/` (ADR 3).
