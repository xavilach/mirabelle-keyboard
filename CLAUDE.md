# CLAUDE.md — Project Briefing & Engineering Instructions for `T9Bilingual`

> **Owner's rules (Dec 8, 2026, override anything below):**
> - No hidden behaviour: every key does one visible thing. The bottom-18% `v`/`b`/`n` → Space zone was removed for this reason; the two-word split stays as a suggestion chip only.
> - (Changed Dec 8 after first use, replaces the ✓ key and invariant 1 below.) Space accepts a correction only when the typed token is NOT a dictionary word and the top suggestion is within ±1 letter of it. The correction is shown before Space is pressed: `›word` in the strip and on the Space key. The raw typing is offered as a `"typed"` chip. Backspace right after a Space-correction restores the typed word. A setting turns Space-accept off.
> - The keyboard is built for the owner's own phone only. Tune it from the usage log (`docs/USAGE_LOG.md`).
> - Password-manager inline autofill (Bitwarden) must keep working.
> - (Changed Dec 8, replaces invariant 2's "never setComposingRegion".) Going back into a word turns correction back on: when the cursor lands right after a word (Backspace, tap, arrow keys) that word becomes the composing word again via `setComposingRegion`; a selected single word gets suggestions that replace the selection. Words are still never changed without the user pressing Space or tapping a chip.
> - Features the owner asked for (Dec 8): number row, cursor movement (◀ ▶ keys until Dec 9, now a slide on Space), accent/digit hints with long-press, haptics toggle, `✎` tools (all/copy/cut/paste/undo/redo/clip, in the top strip), in-memory clipboard history that skips sensitive clips and is never logged.
> - (Changed Dec 9, consolidation.) One keyboard only: AZERTY/QWERTY, tap or swipe on the same keys via `SwipeFrameLayout`. FLICK, the mode menu and every drawn pad (`PadView`) were removed, like RAW, SWIPE-only, HEX, ROUND, T9, MULTI, FLICK9, MORSE, BRAILLE, 1ROW, LOOP, CHORD, DASHER and SPLIT before them: do not bring any of them back. One top-left key, `EN`/`FR`, switches language and layout together (QWERTY for EN, AZERTY for FR); there is no separate layout/mode key. Space shows no language name: it is blank, or `␣ ›word` when it will apply a correction. The keyboard body has one fixed height (`@dimen/kb_body_height`).
> - (Dec 9.) Look: neutral dark greys, one blue accent (`kb_accent`), sans-serif labels, rounded keys without outlines, modifier keys darker (`key_mod_bg`), Enter filled with the accent (`key_enter_bg`). No brackets around top-bar labels. The same look everywhere: settings and typing-test screens too (sans-serif, no monospace), the top strip is flat (chips, digits, tools are text, not keys), and the accent blue is the only colour (`⌫w` included; no green, cyan or amber). Likely next letters are shown by tinting the key background towards blue in proportion to their probability (text colour unchanged). Logging is shown by a small grey dot under `EN`/`FR`.
> - (Dec 9, space saving, after looking at Gboard/HeliBoard/FUTO/SwiftKey/iOS.) No separate number row. The top strip is one shared row: `EN`/`FR` at left, `✎` at right, and between them suggestions while a word is being typed (or accents, selection chips, autofill), tools when `✎` is on; (Dec 9, owner) no digits in the strip: top-row letters show their digit small in the corner and type it on long press. Letter keys keep the height they had with a number row; the keyboard is one row (~42dp) shorter.
> - (Dec 9.) Tools never change the keyboard layout: `✎` swaps the top suggestion strip for the tool strip (all/copy/cut/paste/undo/redo/clip); `clip` shows the clipboard history in that same strip (`‹` goes back). Typing a letter brings the suggestions back. No tool row is ever inserted between the strip and the keys.
> - (Dec 9.) Word engine lives in `engine/` (pure Kotlin, no Android): one weighted edit-distance trie search, tap costs in key units, every constant in `TuningConfig`. Space also needs the correction to beat the next one by `SPACE_MARGIN`. `AutocorrectCorpusTest` must not get worse: add each missed typo from the log to it. The dictionary script removes frequent misspellings that wordfreq lists as words.
> - French context accents (`ContextAccents`): "a" + set phrase/infinitive -> "à", "<avoir> du" + infinitive -> "dû", "là/par/partout/n'importe ou" and "d'ou" -> "où", "bien sur" (no article after) and "<être>/pas sur que/de" -> "sûr". Offered like a Space correction (shown first, Backspace undoes); it also replaces the word before, and only if that word is still exactly as typed.
> - The space that Space adds is taken back before . , ) … (and before ? ! : ; in English; French keeps that space).
> - A word-ending mark (. , ? ! : ; ) …) accepts the correction shown on Space, like Space does, then takes that space's place ("J'ai du dormir" + "." -> "J'ai dû dormir.").
> - (Dec 9.) Emoji: a long press on the symbols key (it shows the mirabelle, with a small ☺ in its corner; no separate ☺ key since Dec 9) opens `EmojiPanel` in the keyboard body (same height, keys hidden): categories, recents kept on the phone (never logged, the log only says an emoji was typed), `ABC` back, `⌫` in the panel. Backspace deletes a whole emoji (grapheme), never half of one.
> - (Dec 9.) Long-press accents follow the language: FR offers only French letters (à â é è ê ë î ï ô œ ù û ç, `ACCENTS_FR`), EN offers none. No ñ, ä, ö, ü, ÿ, æ.
> - (Dec 9.) Next words: a static second-order Markov chain per language (two words of context, falling back to one) (`engine/NextWordModel.kt`, `{en,fr}_next.txt` built in CI by `scripts/generate_bigrams.py` from Tatoeba sentences). Its context is the last two words of the same sentence or line (`<s>` at its start; it restarts after . ! ? … and at a new line). The bottom row is `123 , Space . Enter` (slide on Space moves the cursor) with a 12dp gap under it: the system's close-keyboard ⌄ sits under the left end. After a space, up to 3 next words take the digits' place in the strip (Settings can turn this off); tapping one types it with its space. While typing, a word that often follows the word before gets a capped score bonus (`CONTEXT_WEIGHT`, `CONTEXT_MAX_BONUS` for corrections, `CONTEXT_MAX_BONUS_COMPLETION` for completions), so it can break near-ties, Space included; followers that start with the typed letters are offered as completions. A Space pressed right after a picked chip adds no second space (the chip typed it). Never learnt on the phone. `ContextModelTest` measures it on held-out sentences.
> - (Dec 9.) Engineering: `docs/SPEC.md` (requirement IDs and checks), ADRs in `docs/adr/`, `docs/DEVELOPMENT.md`. CI fails on ruff, ktlint, unit tests, engine coverage below 90% lines / 70% branches, and Android lint errors. Add or supersede an ADR when a decision changes; update SPEC and FEATURES with each change.
> - (Dec 9.) Series (`engine/Sequences.kt`): two consecutive items of counting, ordinals, days, months or seasons predict the next one ("five six" -> seven).
> - (Dec 9.) The app is called **Mirabelle** (`app_name`, `ime_name`; one subtype, "English / Français", since the `EN`/`FR` key switches); package id and code names keep `t9bilingual`; the APK is `mirabelle-<version>.apk` so updates install over earlier builds. Launcher icon: a mirabelle plum (golden fruit with red freckles, stem, green leaf), adaptive + monochrome.
> - (Dec 9.) Space never corrects a word of the other language (only adding an apostrophe/accents is allowed), never removes a typed apostrophe, and never picks a correction when another is closer to the taps by more than `SPACE_COST_SLACK` (ADR 0013). The engine runs off the main thread: keys type at once, suggestions follow; Space applies only a correction shown for the word as typed (ADR 0014). Keep per-keystroke main-thread work small (no view rebuilds on shift, reuse chips). Letter keys have no margins (the gap is an inset background) so there is no dead zone between keys; (Dec 9, owner) No ◀ ▶ keys: sliding on Space moves the cursor one character per step and types nothing; a tap types the space on release (wherever the finger lifts); Space shows `◂ ▸` when blank (ADR 0015). Bottom-row weights 123 1.5, `,` 1, Space 5, `.` 1, Enter 1.5; ⇧ and ⌫ are 1.5 wide too, so key edges line up across rows. (Dec 9, owner) Letters are centred and larger (24sp); long-press hints sit in the key's top-right corner (`KeyButton`); ⇧ and ⌫ are larger (26sp); the symbols key shows the mirabelle instead of "123". English `i`/`i'm` get `›I`/`›I'm` on Space. Comma and period act on press (ACTION_DOWN) like letters; chips update in place. Bottom-row keys absorb their margins too (inset backgrounds). A Space press within 150 ms of a Space that typed a space is ignored as a bounce.
> - (Dec 9, owner) The typing test is not a separate page: it is the "Try it" card of the settings screen (`TypingTest.kt`), which pads itself by the keyboard (edge to edge, SDK 35+).
> - Dark mode only, keyboard and app alike. Do not build a light theme (drop Priority 2 item 7).
> - Target device: Pixel 7 Pro.

Welcome! This archive contains the locked V1 specification, baseline typing benchmarks, and initial Android Studio (Kotlin) project scaffold for **T9Bilingual** (`com.t9bilingual.ime`), a fast, 100% offline, deterministic bilingual (English & French) Android keyboard (IME).

Read this file first, then consult `docs/PROJECT_PLAN_AND_SPEC.md` for the full 30-item locked specification and baseline benchmark data.

---

## 1. Mission & Non-Negotiable Invariants

The user is building this keyboard specifically to escape aggressive neural autocorrect (like Gboard) and recapture the deterministic speed of classic Nokia T9 alongside clean QWERTY/AZERTY typing.

**NEVER violate these 5 core invariants:**

1. **Zero Forced Autocorrect on Space (QWERTY/AZERTY):**
   - Pressing Space MUST always commit the exact raw composing string (`composingWord + " "`).
   - Predictions are **strictly opt-in** (applied only when a user explicitly taps a suggestion chip).
2. **Committed Text Is Immutable (No Retroactive Word Correction):**
   - Strictly forward-only composing on the single active token.
   - NEVER re-score or rewrite earlier words across spaces.
   - NEVER call `InputConnection.setComposingRegion()` to re-open an older word when backspacing into previous text or moving the cursor backward.
   - ALWAYS clear local composing state and call `finishComposingText()` in `onUpdateSelection()` whenever the cursor moves outside the active composing span.
3. **Strict Language Isolation (EN vs. FR):**
   - English (`en_US`) and French (`fr_FR`) dictionaries and Tries MUST stay completely isolated. Never blend both languages into one prediction pool.
4. **100% Offline & Static Dictionary in V1:**
   - NEVER add `android.permission.INTERNET` to `AndroidManifest.xml`.
   - Zero cloud sync, zero telemetry, zero silent background learning of user typos in V1.
5. **Latency Budget:**
   - Prediction lookup `< 2ms` per keystroke; dictionary preload `< 50ms` asynchronously on `Dispatchers.IO`.

---

## 2. Tech Stack & Build Environment

- **Package / App Name:** `com.t9bilingual.ime` / `T9Bilingual`
- **Android SDK:** Min SDK `26` (Android 8.0), Compile/Target SDK `36` (Android 16)
- **Build System:** AGP `9.1.0` (built-in Kotlin support), Gradle `9.1.0`, JDK `17+`
- **UI Toolkit:** Classic Android XML Views (`ViewSwitcher`, `LinearLayout`, `GridLayout`) — intentionally chosen over Jetpack Compose for minimum IME cold-start latency.
- **Dictionaries:** Generated offline via `uv run scripts/generate_dictionaries.py` (`wordfreq`, 25,000 words each for `en_words.txt` and `fr_words.txt`). Starter seed files are already included in `app/src/main/res/raw/` so compilation and unit tests work out of the box.

### Useful Commands
```bash
# 1. Generate full 25,000-word EN & FR offline dictionaries (requires uv)
uv run scripts/generate_dictionaries.py

# 2. Run JVM unit tests (no emulator required)
./gradlew testDebugUnitTest

# 3. Build & install debug APK
./gradlew assembleDebug
./gradlew installDebug
```
*(Note: Gradle wrapper scripts `gradlew` / `gradlew.bat` / `gradle-wrapper.jar` are not yet generated in this zip — run `gradle wrapper --gradle-version 9.1.0` or open in Android Studio first, or let `.github/workflows/build-apk.yml` build in CI.)*

---

## 3. Repository Map (What Is Already Built)

- `docs/PROJECT_PLAN_AND_SPEC.md` — Full locked V1 spec (FR-1 to FR-8, NFR-1 to NFR-4, all 30 locked decisions, phased roadmap, and Dec 7, 2026 baseline benchmark).
- `.github/workflows/build-apk.yml` — GitHub Actions workflow that installs `uv`, generates the 25k EN/FR dictionaries, runs unit tests, and uploads the APK as `mirabelle-<version>.apk`.
- `scripts/generate_dictionaries.py` — PEP 723 `uv` script to generate `en_words.txt` and `fr_words.txt`.
- `app/src/main/java/com/t9bilingual/ime/`:
  - `DeterministicPredictor.kt` — Pure Kotlin engine implementing:
    - Node-based Compressed Trie caching top-5 candidates per node (for both normalized prefix and T9 digit sequences).
    - Exact-length-first T9 candidate ordering.
    - Unicode NFD accent normalization (`ecole` -> `école`, `deja` -> `déjà`).
    - Apostrophe-free contraction indexing (`dont` -> `don't`, `aujourdhui` -> `aujourd'hui`, `jai` -> `j'ai`).
    - Spatial touch-radius beam search (`maxRadiusPx = 0.85 * keyWidth`, `2.0x` exact-key bonus, beam width `8`).
    - Zero-hit Spacebar-collision split chip on `v`/`b`/`n` (`ibtried` -> `I tried`, `maisnc'est` -> `mais c'est`).
    - Zero-hit 1-edit Damerau-Levenshtein fallback (`Aujordhui` -> `Aujourd'hui`, `slwoer` -> `slower`).
  - `DictionaryManager.kt` — Async `Dispatchers.IO` loader + French elision prefix splitter (`l'`, `d'`, `qu'`, `c'`, `j'`, `n'`, `s'`, `m'`, `t'`).
  - `MultiTapHandler.kt` — Classic Nokia multi-tap character cycling (EN + French accented maps, `600ms` timeout).
  - `KeyCoordinateTracker.kt` — Records rendered key `(centerX, centerY)` and average key width for spatial search.
  - `KeyLayouts.kt` — QWERTY, AZERTY, `123`, and `#+=` key row tables.
  - `BilingualImeService.kt` — `InputMethodService` wiring dual-mode `ViewSwitcher`, language toggle, `123`/`#+=` symbol pages, bottom-18% `v`/`b`/`n` Spacebar collision redirect, sensitive field detection (password/email), edge-to-edge `WindowInsetsCompat` bottom padding, and `onUpdateSelection()` immutability guard.
  - `SettingsActivity.kt` — Minimal 2-step setup wizard (Enable IME + Select IME) and live test `EditText`.
- `app/src/test/java/com/t9bilingual/ime/`:
  - `DeterministicPredictorTest.kt` — Unit tests for T9 ranking, NFD accents, contraction aliases, spatial fat-finger search, 1-edit fallback, and EN/FR Spacebar splits.
  - `MultiTapHandlerTest.kt` — Unit tests for EN cycling, timeout commit, and French accented multi-tap.

---

## 4. Prioritized Next Steps for Claude

When the user asks you to continue building or finish V1, follow this order:

### Priority 1 — Verify Build & Fix Scaffold Gaps
1. Verify `build.gradle.kts` / `app/build.gradle.kts` compile cleanly with AGP 9.1 / Gradle 9.1 / SDK 36 (generate Gradle wrapper if running locally) and ensure `./gradlew testDebugUnitTest` passes 100%.
2. **Fix T9 Key `1` quick-punctuation replacement:** Currently in `BilingualImeService.kt`, tapping Key `1` commits `.` and shows punctuation chips (`,`, `?`, `!`, `'`, `-`), but tapping a chip appends `$word ` instead of replacing the `.`. Make punctuation chips replace the immediately preceding punctuation character cleanly and include all 7 spec chips (`,`, `?`, `!`, `'`, `-`, `:`, `;`).
3. **Refresh suggestions on Backspace:** In `handleBackspace()`, when deleting a character from `composingWord` in QWERTY/AZERTY mode, re-run `predictSpatial()` on the shortened `composingWord` / `touchHistory` so the suggestion strip updates dynamically instead of staying stale.
4. **Update dynamic Enter key label/icon:** Inspect `EditorInfo.imeOptions` in `onStartInputView()` and update `btnEnter.text` dynamically (`Send`, `Search`, `Go`, `Next`, `Done`, or `↵`).

### Priority 2 — Phase 5 Ergonomics & Complete `SettingsActivity`
5. **Wire `SharedPreferences` + full Settings UI (`SettingsActivity.kt`):**
   - Layout vs. Dictionary decoupling (Auto EN=QWERTY/FR=AZERTY, Lock QWERTY, or Lock AZERTY).
   - Permanent number row toggle.
   - Auto-capitalization toggle (default ON) & double-space period `. ` toggle (default ON).
   - French typographic punctuation spacing toggle (default OFF / raw characters).
   - Haptic feedback toggle (default ON, light tap via `HapticFeedbackConstants.KEYBOARD_TAP` / `VibrationEffect`).
   - Key preview popup toggle.
   - Key height selector (`Compact` / `Standard` / `Tall`).
   - Multi-tap timeout slider (`300ms–1000ms`, default `600ms`).
6. **Long-press key actions & Backspace hold acceleration:**
   - Top-row long-press inserts digits `1–0`.
   - Long-press on vowels / `c` / `n` opens a lightweight diacritics popup (`é è ê ë`, `à â`, `ç`, `î ï`, `ô`, `ù û ü`).
   - Holding Backspace triggers continuous repeat-delete, accelerating after `~600ms` (while still strictly respecting forward-only deletion — never re-composing older words).
7. **System Light/Dark Theme (`values/` vs. `values-night/`):**
   - Keep `#121212` / `#242424` / `#FFFFFF` as the dark palette (`values-night/colors.xml`) and add a clean high-contrast light palette in `values/colors.xml`.

### Priority 3 — Baseline Verification & Tuning
8. Expand unit tests to cover: French elision splitting (`l'ecole` -> `l'école`, `qu'est`), double-space period, sensitive field bypass, and `Key 1` punctuation replacement.
9. Keep tunable constants cleanly centralized (e.g., `TuningConfig` object) for easy post-dogfooding calibration: `maxRadiusFactor = 0.85f`, `primaryKeyBonus = 2.0`, `spacebarGuardRatio = 0.82f`, `multiTapTimeoutMs = 600L`.

---

## 5. Pre-V1 Baseline Context (Why These Heuristics Exist)

Real unassisted typing tests on the user's phone (Dec 7, 2026) showed:
- **English (QWERTY, 30 words):** 37% affected tokens, 23% true typos/space misses (`tomorroe`, `wothoit`, `emenbered`, `alwoer`, `ibtried`, `Yesterqu`, `dont`).
- **French (AZERTY, 25 tokens):** 60% affected tokens, 32% true typos/space misses (`szns`, `d'zrreurs`, `vouli`, `faot`, `predictio'`, `maisnc'est`, `Aujordhui`, `ecrire`, `penible`, `l'ecole`, `ca`, `jlai`).

Every heuristic in `DeterministicPredictor.kt` and the `v`/`b`/`n` Spacebar guard directly targets these measured failure modes.

---

## 6. Out of Scope for V1 (V2 Backlog — Do Not Build Unless Requested)

- Opt-in `"+"` custom user dictionary (Room/SQLite + management UI)
- Horizontal Spacebar swipe cursor navigation
- Swipe-left-from-Backspace whole-word delete
- Optional Unicode emoji picker tab
- Retro Nokia monochrome theme
