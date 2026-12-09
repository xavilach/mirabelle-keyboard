> **Historical (Dec 7, 2026).** The current behaviour is in [SPEC.md](SPEC.md) and the [ADRs](adr/); T9, multi-tap, the `v`/`b`/`n` Space zone and "Space never corrects" were superseded.

# Bilingual Android Keyboard (EN/FR) — Full Project Plan & Technical Specification

**Status:** V1 Specification Locked — Ready for Implementation (Refinement-Driven)
**App Name / Package ID (V1):** `T9Bilingual` (`com.t9bilingual.ime`)
**Build Target:** Min SDK 26 (Android 8.0), Compile/Target SDK 36 (Android 16), AGP 9.1 (built-in Kotlin), Gradle 9.1+, JDK 17+, classic Android XML Views
**Target Platform:** Android (Custom Input Method Editor / IME)
**Languages:** English (`en_US`) & French (`fr_FR`)
**Last Updated:** December 8, 2026

---

## 1. Executive Summary & Design Philosophy

### Problem Statement
Modern Android keyboards such as Gboard rely on heavy neural language models and aggressive automatic correction. When typing in two languages (English and French), these models frequently blend dictionaries, hijack short words across languages, silently rewrite previously typed words, and accumulate corrupted typos in local prediction caches. The result feels slower and less predictable than classic hardware T9 phones.

### Design North Star
Build a fast, 100% offline, deterministic Android keyboard app for English and French that combines the predictability and blind-friendly speed of classic Nokia T9 with modern QWERTY/AZERTY ergonomics:
- **Deterministic by default:** The keyboard never silently overwrites what you typed when you press Space.
- **Committed text is immutable:** Once a word is committed, the keyboard never goes back to rewrite, re-score, or silently modify older words.
- **Strict language isolation:** English and French dictionaries never bleed into one another.
- **Dual-mode flexibility:** Instant one-tap switching between a standard QWERTY/AZERTY layout (with spatial touch-radius tolerance) and an oversized 12-key T9 keypad (with classic Nokia multi-tap fallback).
- **Zero cloud bloat:** Zero network permissions, zero telemetry, sub-50ms startup, and sub-2ms prediction lookup.

---

## 2. Requirements Specification

### 2.1 Functional Requirements
- **FR-1: Native Android IME Service**
  - Register a subclass of `InputMethodService` protected by `android.permission.BIND_INPUT_METHOD`.
  - Declare explicit `InputMethodSubtype` entries for English (`en_US`) and French (`fr_FR`) in `res/xml/method.xml` with `supportsSwitchingToNextInputMethod` enabled.
- **FR-2: Dual Input Modes**
  - Provide a top-bar toggle (`T9` / `QWERTY-AZERTY`) using a `ViewSwitcher` to switch layouts instantaneously without closing the keyboard.
  - **Full Keyboard Mode:** Dynamically swap between QWERTY (when EN is active) and AZERTY (when FR is active) by default, with a Settings toggle to decouple layout from dictionary language. Dedicated `123` and `#+=` symbol pages are provided (with an optional permanent number row toggle in Settings).
  - **12-Key T9 Mode:** 3x4 oversized thumb grid (`1 .,?!`, `2 ABC`, `3 DEF`, `4 GHI`, `5 JKL`, `6 MNO`, `7 PQRS`, `8 TUV`, `9 WXYZ`, `* Shift [abc/Abc/ABC] / Long-press T9/ABC`, `0 Space`, `Backspace`).
- **FR-3: Deterministic Commit Rules**
  - **QWERTY/AZERTY mode:** Every key tap appends the exact primary character to the composing buffer via `InputConnection.setComposingText()`. Pressing Space always commits the exact raw composing string plus a space via `commitText()` — predictions are strictly opt-in and only replace the composing word when a suggestion chip is explicitly tapped.
  - **12-Key T9 mode:** Pressing digits `2–9` builds a digit sequence; exact-length word matches rank ahead of longer prefix completions. The top candidate previews inline via `setComposingText()`; tapping another chip swaps the candidate; pressing Space commits the active candidate plus a space. Key `1` inserts `.` and populates quick punctuation chips (`,`, `?`, `!`, `'`, `-`, `:`, `;`) in the top strip for one-tap replacement.
  - **Committed Text Immutability (No Retroactive Correction):** Once a word is committed (via Space, punctuation, Enter, or suggestion tap), it is permanently off-limits to the prediction engine. The IME operates strictly forward-only on the single active token: it never runs multi-word back-correction across spaces, never calls `setComposingRegion()` to re-open an older word when backspacing into it or tapping the cursor back into previous text, and immediately clears its composing buffer on external cursor jumps (`onUpdateSelection`).
- **FR-4: Classic Nokia Multi-Tap Fallback (ABC Mode)**
  - Inside 12-key mode, long-pressing `*` (or toggling in the top bar) switches between T9 predictive mode and ABC multi-tap mode so out-of-dictionary words, proper names, and acronyms can be entered reliably.
  - Multi-tap cycles through characters assigned to a key on repeated taps within a `600ms` timeout window (configurable `300ms–1000ms` in Settings), automatically committing on timeout or when a different key is pressed.
  - French multi-tap maps include accented characters on keys `2` (`à, â, ç`), `3` (`é, è, ê, ë`), `4` (`î, ï`), `6` (`ô`), and `8` (`ù, û, ü`).
- **FR-5: Unified Bilingual Prediction Engine**
  - Maintain completely isolated English and French indices loaded asynchronously from bundled raw assets (`25,000` curated words per language, explicitly retaining French contractions and hyphens like `aujourd'hui` and `peut-être`). Both normalized text and T9 digit sequences are indexed using a node-based Compressed Trie caching the top-5 candidates per node.
  - **French accent normalization:** Strip diacritics via Unicode NFD normalization when indexing and querying so typing unaccented characters (`ecole`, `deja`) surfaces properly accented French words (`école`, `déjà`).
  - **French elision handling:** Split composing tokens on apostrophes for common 1–3 character French elisions (`l'`, `d'`, `qu'`, `c'`, `j'`, `n'`, `s'`, `m'`, `t'`) so predictions match the stem and prepend the elision prefix back onto returned chips (`qu'est` -> `qu'est`, `qu'était`).
  - **Apostrophe-free contraction indexing:** Index stripped, unpunctuated forms alongside canonical punctuated entries (`dont` -> `don't`, `aujourdhui` -> `aujourd'hui`, `jai` -> `j'ai`, `cest` -> `c'est`).
  - **Zero-hit 1-edit Damerau-Levenshtein fallback:** Triggered strictly when exact prefix and spatial search return 0 hits, catching dropped letters (`Aujordhui` -> `Aujourd'hui`) and adjacent transpositions (`slwoer` -> `slower`) without impacting normal `< 2ms` lookup latency.
  - **Zero-hit Spacebar-collision split chip (`v`/`b`/`n`):** When a token returns 0 Trie hits and contains `b`, `v`, or `n`, test splitting into two valid dictionary words (`ibtried` -> `I tried`, `maisnc'est` -> `mais c'est`) and surface the two-word split in the suggestion strip.
  - Preserve initial capitalization when the user starts a word with an uppercase letter.
- **FR-6: Spatial Touch-Radius Matching (Fat-Finger Tolerance)**
  - Register the window center coordinates `(cx, cy)` of every character key button after layout.
  - Record each touch event's `(x, y)` coordinates and primary character during a word.
  - Evaluate up to the 2 closest keys within `maxRadiusPx` (`0.85 * keyWidth`) per touch, applying a `2.0x` weight bonus to the exact tapped key and weighting candidates by inverse distance multiplied by dictionary word frequency, with bounded beam width (top 8 prefix paths).
  - Surface proximity-corrected words only in the suggestion strip — never auto-replacing raw typed characters on Space. Punctuation outputs raw characters by default, with an optional French typographic spacing toggle in Settings.
  - **Spacebar Collision Guard:** Shift upward touch-hit boundary into the bottom 15–20% of the `v`, `b`, and `n` keys so low thumb taps resolve cleanly to Space instead of `b`/`n` misfires.
- **FR-7: Sensitive Input Field Protection**
  - Inspect `EditorInfo.inputType` inside `onStartInputView()`.
  - Disable composing text buffering and prediction chips for password fields (`TYPE_TEXT_VARIATION_PASSWORD`, `TYPE_TEXT_VARIATION_WEB_PASSWORD`, `TYPE_TEXT_VARIATION_VISIBLE_PASSWORD`) and email/URI fields.
- **FR-8: Ergonomics, Insets & Onboarding**
  - Auto-capitalization and double-space period enabled by default with Settings toggles; dynamic Enter key adapting to `EditorInfo.imeOptions` via `performEditorAction()` or newline.
  - Long-press top-row inserts digits `1–0`; long-press vowels/`c`/`n` provides French diacritics popup; holding Backspace triggers accelerating repeat-delete after ~600ms.
  - Apply `WindowInsetsCompat.Type.navigationBars()` edge-to-edge bottom padding, configurable key height (Compact / Standard / Tall), slightly increased vertical Spacebar height with upward collision guard over the bottom 15–20% of `v`, `b`, and `n`, System Light/Dark theme with dark default, light configurable haptics (sound off by default), and a 2-step setup onboarding Activity with a live test field.

### 2.2 Non-Functional Requirements
- **NFR-1: Latency:** Keystroke-to-suggestion render time `< 2ms`; dictionary preload `< 50ms` on `Dispatchers.IO`.
- **NFR-2: Privacy & Security:** Strictly offline. No `android.permission.INTERNET` declared in `AndroidManifest.xml`.
- **NFR-3: Footprint:** Compact bundled dictionaries (~25,000 words per language, ~300 KB uncompressed each).
- **NFR-4: Maintainability:** Clean separation between Android Service lifecycle, UI layouts, spatial tracker, multi-tap state machine, and pure Kotlin prediction engine so core logic is 100% JVM unit-testable.

---

## 3. Technical Architecture & Modules

| Module / File | Layer | Responsibility |
| :--- | :--- | :--- |
| `BilingualImeService.kt` | IME Service | Subclasses `InputMethodService`; handles lifecycle, `InputConnection` composing/commit, `EditorInfo` inspection, subtype changes, `ViewSwitcher` state, Spacebar `v`/`b`/`n` collision guard, and committed-text immutability (`onUpdateSelection`). |
| `DeterministicPredictor.kt` | Prediction Engine | Pure Kotlin dual-index engine (Node-based Compressed Trie caching top-5 per node) for normalized prefix queries, T9 digit sequences, apostrophe-free contraction aliases, spatial beam search (`0.85 * keyWidth`, `2.0x` primary bonus), zero-hit 1-edit Damerau-Levenshtein fallback, and zero-hit `v`/`b`/`n` word-split chips. |
| `DictionaryManager.kt` | Data Layer | Async background loading of `res/raw/en_words.txt` and `res/raw/fr_words.txt`; isolates `enPredictor` and `frPredictor`; wraps queries with French elision prefix splitting. |
| `MultiTapHandler.kt` | Input State Machine | Classic Nokia multi-tap character cycling for EN and FR character maps with `600ms` commit timeout and flush control. |
| `KeyCoordinateTracker.kt` | Spatial UI Helper | Captures `(centerX, centerY)` coordinates of rendered QWERTY/AZERTY key buttons on layout for spatial radius calculation. |
| `KeyLayouts.kt` | Layout Definitions | Defines QWERTY, AZERTY, `123`, and `#+=` rows for dynamic view binding. |
| `SettingsActivity.kt` | UI & Settings | Launcher Activity with 2-step setup wizard (enable IME, select IME) and live test `EditText`. |
| `res/layout/keyboard_root.xml` | UI Shell | Root `LinearLayout` with 44dp top bar (T9 toggle, suggestion chips, EN/FR toggle) and `ViewSwitcher`. |
| `res/layout/layout_qwerty_azerty.xml` | UI Mode 0 | 4-row dynamic horizontal `LinearLayout` container with `123` switch, taller Spacebar, and dynamic Enter. |
| `res/layout/layout_t9_grid.xml` | UI Mode 1 | 3x4 `GridLayout` with 64dp oversized `T9Key` buttons. |
| `res/xml/method.xml` | IME Metadata | Registers `en_US` and `fr_FR` keyboard subtypes. |

---

## 4. Locked V1 Implementation Decisions (All 30 Items)

1. **App Name & Package ID:** `T9Bilingual` (`com.t9bilingual.ime`).
2. **Android SDK & UI Toolkit:** Min SDK 26, Compile/Target SDK 36 (Android 16), AGP 9.1 (built-in Kotlin), classic Android XML Views.
3. **Layout vs. Dictionary Decoupling:** Default EN -> QWERTY and FR -> AZERTY; Settings toggle to lock layout independently.
4. **Number Row & Symbols Layer:** Dedicated `123` and `#+=` symbol pages; optional permanent number row toggle in Settings.
5. **Long-Press Key Actions:** Top row digits `1–0`; vowels/`c`/`n` French diacritics popup.
6. **Backspace Hold Behavior:** Continuous repeat-delete accelerating after ~600ms (swipe-left whole-word delete -> V2).
7. **Cursor Navigation:** Spacebar swipe-to-move-cursor deferred to V2.
8. **Auto-Capitalization & Double-Space:** Both ON by default, toggleable in Settings.
9. **Dynamic Enter / IME Action:** Adapts to `EditorInfo.imeOptions` (`performEditorAction()` vs. newline).
10. **Emoji Support:** Omitted in V1 (lean core; optional Unicode emoji tab -> V2).
11. **T9 Candidate Ordering:** Exact-length word matches rank ahead of longer prefix completions.
12. **T9 Key 1 Punctuation:** Inserts `.` and populates quick punctuation chips (`,`, `?`, `!`, `'`, `-`, `:`, `;`) in top bar.
13. **T9 Shift & Mode Cycling:** `*` cycles Shift (`abc`/`Abc`/`ABC`); long-press `*` and top bar toggle `T9`/`ABC` mode.
14. **Multi-Tap Commit Timeout:** `600ms` default (`300ms–1000ms` Settings slider).
15. **Prediction Index Structure:** Node-based Compressed Trie caching top-5 candidates per node for text and T9 digits.
16. **Dictionary Size & Curation:** `25,000` words/language via `wordfreq`, retaining French hyphens/apostrophes (`aujourd'hui`, `peut-être`).
17. **User Dictionary / Learning:** 100% static in V1 (zero typo pollution); explicit opt-in `"+"` custom words UI -> V2.
18. **Next-Word Prediction (Bigrams):** Deferred to V2.
19. **Touch-Radius Tuning:** `maxRadiusPx = 0.85 * keyWidth`; `2.0x` primary key bonus; beam width `8`.
20. **French Typographic Spacing:** Raw characters by default; optional Settings toggle.
21. **Visual Theme:** System Light/Dark with high-contrast dark default (`#121212` / `#242424` / `#FFFFFF`).
22. **Haptics, Audio & Popups:** Light haptics ON (configurable), sound OFF, optional key preview popups.
23. **Edge-to-Edge & Insets:** `WindowInsetsCompat.Type.navigationBars()` padding + Compact/Standard/Tall height option.
24. **Companion Settings & Setup:** `SettingsActivity` with 2-step setup wizard and live test field.
25. **Testing Strategy:** JVM unit tests for Trie, T9, spatial ranking, elisions, 1-edit fallback, Spacebar split chips, and multi-tap + real-device smoke testing.
26. **Distribution & Signing:** Local GitHub repo + GitHub Actions / ADB sideload APK.
27. **Spacebar Collision Guard (`v`/`b`/`n`):** Taller Spacebar + upward touch-hit boundary into bottom 15–20% of `v`/`b`/`n` keys + zero-hit two-word split chip (`ibtried` -> `I tried`, `maisnc'est` -> `mais c'est`).
28. **Zero-Hit 1-Edit Fallback:** Lightweight 1-edit Damerau-Levenshtein lookup triggered only on 0 spatial hits.
29. **Apostrophe-Free Contraction Indexing:** Stripped aliases (`dont`, `jai`, `aujourdhui`, `cest`) indexed alongside canonical punctuated words.
30. **No Retroactive Word Correction:** Permanent non-negotiable invariant — strictly forward-only composing; committed words are immutable; never call `setComposingRegion()` on older text; flush composing state cleanly in `onUpdateSelection()`.

---

## 5. Phased Implementation Roadmap
- **Phase 1:** Project skeleton, IME registration, onboarding Activity, QWERTY/AZERTY/Symbols typing, password-field guard.
- **Phase 2:** Offline `wordfreq` 25k EN/FR dictionary pipeline, Compressed Trie `DeterministicPredictor`, NFD normalization, elisions, contraction aliases, 1-edit fallback, `v`/`b`/`n` split chips, JVM unit tests.
- **Phase 3:** `KeyCoordinateTracker`, spatial touch-radius beam search, and `v`/`b`/`n` Spacebar collision guard tuning.
- **Phase 4:** 12-key T9 grid, exact-length-first T9 ranking, Key `1` quick punctuation chips, `*` Shift cycling, and `600ms` Nokia multi-tap fallback.
- **Phase 5:** Long-press digits/diacritics, edge-to-edge insets, Settings toggles, and latency profiling.
- **Phase 6 (V2 Backlog):** Opt-in `+` custom user dictionary (Room DB), Spacebar cursor swipe, swipe-left backspace word delete, offline bigram next-word prediction, optional Unicode emoji tab.

---

## 6. Pre-V1 Baseline Benchmark (No-Prediction Keyboard — Dec 7, 2026)
- **English (QWERTY, 30 words):** 11/30 affected tokens (37%), 7/30 true typos/space misses (23%). Patterns: adjacent-key misses (`tomorroe`, `wothoit`, `emenbered`, `alwoer`), Spacebar `b` drift (`ibtried`), dropped/transposed letters (`Yesterqu`, `alwoer`), skipped apostrophes/caps (`dont`, `it s`, `even`).
- **French (AZERTY, 25 tokens):** 15/25 affected tokens (60%), 8/25 true typos/space misses (32%). Patterns: adjacent-key misses (`szns`, `d'zrreurs`, `vouli`, `faot`, `predictio'`), Spacebar `n` drift (`maisnc'est`), dropped letter (`Aujordhui`), skipped accents/apostrophes (`ecrire`, `penible`, `l'ecole`, `ca`, `jlai`).
- **V1 Target:** Cut true typo/accent error rate by `>75%` in QWERTY/AZERTY via spatial + NFD + 1-edit + Spacebar guard, and eliminate horizontal crowding errors in 12-key T9 mode.
