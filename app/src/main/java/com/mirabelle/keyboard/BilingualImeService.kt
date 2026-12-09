package com.mirabelle.keyboard

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.Size
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InlineSuggestionsRequest
import android.view.inputmethod.InlineSuggestionsResponse
import android.widget.Button
import android.widget.LinearLayout
import android.widget.inline.InlinePresentationSpec
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.mirabelle.keyboard.engine.ContextAccents
import com.mirabelle.keyboard.engine.DeterministicPredictor
import com.mirabelle.keyboard.engine.KeyGeometry
import com.mirabelle.keyboard.engine.KeyLayouts
import com.mirabelle.keyboard.engine.KeyTouch
import com.mirabelle.keyboard.engine.NextWordModel
import com.mirabelle.keyboard.engine.Suggestions
import com.mirabelle.keyboard.engine.TuningConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/**
 * The keyboard service: English (QWERTY) and French (AZERTY), offline.
 *
 *  - Space fixes a word only if it isn't in the dictionary, and only with the fix shown on
 *    Space (`›word`). Backspace right after puts the typed word back.
 *  - Words change only when the user presses Space or taps a chip.
 *  - Every key does one visible thing.
 */
class BilingualImeService : InputMethodService() {

    private enum class FullKeyPage { LETTERS, SYMBOLS_123, SYMBOLS_MORE }

    /** What the suggestion strip currently holds, which decides what a chip tap does. */
    private enum class StripMode { NONE, WORDS, SWIPE, PUNCTUATION, ALTERNATES, SELECTION, NEXT }

    /** What ✎ shows in the strip instead of suggestions; the keys never change. */
    private enum class ToolPage { OFF, CLIPS }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var dictionaryManager: DictionaryManager
    private val coordinateTracker = KeyCoordinateTracker()

    private var isFrench = false
    private var toolPage = ToolPage.OFF

    private lateinit var letterArea: SwipeFrameLayout
    private var fullKeyPage = FullKeyPage.LETTERS
    private var shiftState = 1 // 0 = lower, 1 = shift once, 2 = caps lock
    private var isSensitiveField = false

    private val composingWord = StringBuilder()
    private val touchHistory = ArrayList<KeyTouch>()

    private var stripMode = StripMode.NONE
    private var stripWords: List<String> = emptyList()
    private var activeChipIndex = 0

    /** Index in [stripWords] of the correction Space will apply, or -1. */
    private var autoIndex = -1

    /** Index in [stripWords] of the "keep what I typed" chip, or -1. */
    private var rawIndex = -1
    private var spaceAccepts = true
    private var showNextWords = true
    private var haptics = true
    private var showNextLetters = true

    /** Letter key buttons of the current page, for the next-letter highlight. */
    private val letterButtons = HashMap<Char, Button>()

    /** Tint level (0 = none) currently drawn on each letter key. */
    private var keyTints: Map<Char, Int> = emptyMap()
    private var shiftButton: KeyButton? = null

    /** Suggestions are computed here, off the main thread; results apply only if still current. */
    private lateinit var engineExecutor: java.util.concurrent.ExecutorService
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var engineGeneration = 0

    /** Set before our own commits that may leave letters before the cursor (paste). */
    private var suppressReopenOnce = false

    /** Clipboard history: memory only, never logged, sensitive clips skipped. */
    private val clipHistory by lazy { ClipboardHistory(this) { isSensitiveField } }
    private var clipShown: List<String> = emptyList()

    private val longPressHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pendingLongPress: Runnable? = null

    /**
     * Last correction applied by Space: the text committed (incl. space), what was typed, and
     * for a fix that also changed the word before ("a côté" -> "à côté") that word as typed.
     */
    private data class Accepted(val committed: String, val typed: String, val restorePrefix: String = "")
    private var lastAutoAccept: Accepted? = null

    /** The strip's context fix ("à côté"), at [pairIndex]: it also replaces the word before. */
    private var pairFix: ContextAccents.Fix? = null
    private var pairIndex = -1

    /** The last thing typed was the space that Space adds after a word (so "." can take its place). */
    private var spaceJustTyped = false

    /** Text before the cursor right after a chip typed its word and space (see [handleSpace]). */
    private var chipSpaceText: String? = null

    /** A word the user reverted to; Space keeps it as typed. */
    private var revertedWord: String? = null

    private lateinit var rootView: View
    private lateinit var btnSymbols: KeyButton
    private var emojiPanel: EmojiPanel? = null
    private lateinit var btnSpace: KeyButton
    private lateinit var btnEnter: Button
    private lateinit var suggestionContainer: LinearLayout
    private lateinit var row1: LinearLayout
    private lateinit var row2: LinearLayout
    private lateinit var row3: LinearLayout

    private lateinit var logger: UsageLogger

    /** Autofill chips from a password manager (e.g. Bitwarden), shown when the strip is empty. */
    private val inlineAutofillViews = ArrayList<View>()

    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            UsageLogger.recordCrash(applicationContext, error)
            previous?.uncaughtException(thread, error)
        }
        engineExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "mirabelle-engine").apply { priority = Thread.NORM_PRIORITY + 1 }
        }
        logger = UsageLogger(this)
        dictionaryManager = DictionaryManager(this)
        clipHistory.start()
        serviceScope.launch { dictionaryManager.preload() }
    }

    override fun onCreateInputView(): View {
        rootView = layoutInflater.inflate(R.layout.keyboard_root, null)

        // Apply Android edge-to-edge bottom navigation bar insets
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { view, insets ->
            val navBar = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
            view.setPadding(view.paddingLeft, view.paddingTop, view.paddingRight, navBar.bottom)
            insets
        }

        btnSymbols = rootView.findViewById(R.id.btnSymbols)
        btnSpace = rootView.findViewById(R.id.btnSpace)
        btnEnter = rootView.findViewById(R.id.btnEnter)
        suggestionContainer = rootView.findViewById(R.id.suggestionContainer)
        chipsInStrip = -1
        row1 = rootView.findViewById(R.id.row1)
        row2 = rootView.findViewById(R.id.row2)
        row3 = rootView.findViewById(R.id.row3)
        insetBottomRow(rootView.findViewById(R.id.row4))

        letterArea = rootView.findViewById(R.id.letterArea)
        // Tap or swipe on the same keys: a slide that starts on a letter becomes a swipe.
        letterArea.canSwipe = { x, y -> canStartSwipe(x, y) }
        letterArea.onSwipeStart = { onSwipeStart() }
        letterArea.onSwipe = { points -> onSwipe(points) }

        attachSymbolsKey(btnSymbols)
        attachSpace(btnSpace)
        btnEnter.setOnClickListener { tap(it); handleEnter() }
        attachPunctuationKey(rootView.findViewById(R.id.btnComma), ",", COMMA_FLICKS)
        attachPunctuationKey(rootView.findViewById(R.id.btnPeriod), ".", PERIOD_FLICKS)

        // Emoji: the panel takes the place of the keys and the strip, at the same height.
        val panel = EmojiPanel(
            this,
            recents = { emojiRecents() },
            onEmoji = { commitEmoji(it) },
            onBackspace = { deleteBeforeCursor() },
            onEnter = { handleEnter() },
            enterLabel = { enterLabel(currentInputEditorInfo) },
            onClose = { showEmojiPanel(false) },
            haptic = { tap(it) }
        ).apply { visibility = View.GONE }
        rootView.findViewById<ViewGroup>(R.id.keyboardBody).addView(
            panel,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        emojiPanel = panel
        // Emoji: hold the symbols key (its ☺ hint says so).
        updateSymbolsKey()

        updateLetterArea()
        updateLangLabel()
        renderQwertyRows()
        // Hold menus show as bubbles drawn over the keys, around the finger.
        val frame = android.widget.FrameLayout(this)
        frame.addView(
            rootView,
            android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        val bubbles = HoldBubbles(this)
        frame.addView(
            bubbles,
            android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        holdBubbles = bubbles
        return frame
    }

    private var holdBubbles: HoldBubbles? = null

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        resetComposingState()

        val inputClass = (info?.inputType ?: 0) and InputType.TYPE_MASK_CLASS
        val variation = (info?.inputType ?: 0) and InputType.TYPE_MASK_VARIATION
        isSensitiveField = inputClass == InputType.TYPE_CLASS_NUMBER ||
            inputClass == InputType.TYPE_CLASS_PHONE ||
            (
                inputClass == InputType.TYPE_CLASS_TEXT &&
                    variation in setOf(
                        InputType.TYPE_TEXT_VARIATION_PASSWORD,
                        InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                        InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                        InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                        InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
                        InputType.TYPE_TEXT_VARIATION_URI
                    )
                )

        val incognito = ((info?.imeOptions ?: 0) and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING) != 0
        logger.beginField(allowed = !isSensitiveField && !incognito)
        logger.log("field_start") {
            put("app", info?.packageName ?: "")
            put("inputType", Integer.toHexString(info?.inputType ?: 0))
            put("imeOptions", Integer.toHexString(info?.imeOptions ?: 0))
            put("lang", if (isFrench) "fr" else "en")
            put("restarting", restarting)
        }

        val prefs = getSharedPreferences(UsageLogger.PREFS, MODE_PRIVATE)
        spaceAccepts = prefs.getBoolean(KEY_SPACE_ACCEPTS, true)
        showNextWords = prefs.getBoolean(KEY_NEXT_WORDS, true)
        haptics = prefs.getBoolean(KEY_HAPTICS, true)
        lastAutoAccept = null
        revertedWord = null

        showNextLetters = prefs.getBoolean(KEY_NEXT_LETTERS, true)
        shiftState = 0
        setToolPage(ToolPage.OFF)
        updateAutoCaps(render = false)
        fullKeyPage = FullKeyPage.LETTERS
        if (::btnSymbols.isInitialized) {
            showEmojiPanel(false)
            updateSymbolsKey()
            btnEnter.text = enterLabel(info)
            updateLangLabel()
            renderQwertyRows()
            refreshShiftViews()
            clearSuggestions()
        }
    }

    /** Auto-capitalise only when the text field itself asks for it (visible on the Shift key). */
    private fun wantsAutoCaps(info: EditorInfo?): Boolean {
        val type = info?.inputType ?: return false
        return type and (
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_CAP_WORDS or
                InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            ) != 0
    }

    private fun enterLabel(info: EditorInfo?): String {
        val options = info?.imeOptions ?: 0
        if (options and EditorInfo.IME_FLAG_NO_ENTER_ACTION != 0) return "↵"
        return when (options and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_SEND -> if (isFrench) "Envoyer" else "Send"
            EditorInfo.IME_ACTION_SEARCH -> "🔍"
            EditorInfo.IME_ACTION_GO -> if (isFrench) "OK" else "Go"
            EditorInfo.IME_ACTION_NEXT -> "⇥"
            EditorInfo.IME_ACTION_DONE -> "✔"
            EditorInfo.IME_ACTION_PREVIOUS -> "⇤"
            else -> "↵"
        }
    }

    /**
     * Committed text immutability: if the cursor leaves the active composing span, flush
     * composing state and never re-open or re-score previously committed words.
     */
    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        logger.log("sel") {
            put("old", JSONArray(listOf(oldSelStart, oldSelEnd)))
            put("new", JSONArray(listOf(newSelStart, newSelEnd)))
            put("cand", JSONArray(listOf(candidatesStart, candidatesEnd)))
        }
        if (cursorGesture) return
        if (composingWord.isNotEmpty() && (newSelStart != candidatesEnd || newSelEnd != candidatesEnd)) {
            currentInputConnection?.finishComposingText()
            resetComposingState()
            clearSuggestions()
        }
        val suppress = suppressReopenOnce
        suppressReopenOnce = false
        val moved = newSelStart != oldSelStart || oldSelStart != oldSelEnd
        if (composingWord.isEmpty() && newSelStart == newSelEnd && moved) {
            // Recompute the capital from the real text before the cursor.
            updateAutoCaps()
            if (!suppress && (stripMode == StripMode.NONE || stripMode == StripMode.NEXT)) clearSuggestions()
        }
        if (suppress || composingWord.isNotEmpty() || isSensitiveField) return
        if (newSelStart != newSelEnd) {
            suggestForSelection()
        } else if (moved) {
            // The cursor was moved (tap, arrows): going back to the end of a word reopens it.
            if (stripMode == StripMode.SELECTION) clearSuggestions()
            reopenWordBeforeCursor(newSelStart)
            if (composingWord.isEmpty()) suggestForWordAroundCursor(newSelStart)
            if (composingWord.isNotEmpty() && shiftState == 1) {
                shiftState = 0
                refreshShiftViews()
            }
        }
    }

    // --- Going back into a word turns correction back on ---

    /**
     * Called whenever the cursor moves with nothing being composed: after Backspace, a tap in
     * the text or the arrow keys.
     * If the cursor sits right after a word (no letter after it), make that word the active
     * composing word again so suggestions and Space-correction apply to it.
     */
    private fun reopenWordBeforeCursor(cursor: Int) {
        if (isSensitiveField || composingWord.isNotEmpty()) return
        val ic = currentInputConnection ?: return
        val after = ic.getTextAfterCursor(1, 0)?.toString() ?: ""
        if (after.isNotEmpty() && isWordChar(after[0])) return
        val before = ic.getTextBeforeCursor(48, 0)?.toString() ?: return
        var i = before.length
        while (i > 0 && isWordChar(before[i - 1])) i--
        val word = before.substring(i).trimStart('\'')
        if (word.isEmpty() || !word[0].isLetter()) return
        if (cursor < word.length) return
        ic.setComposingRegion(cursor - word.length, cursor)
        composingWord.append(word)
        touchHistory.clear()
        // Not typed just now: no tap positions, the engine uses the key centres.
        for (c in word) touchHistory.add(KeyTouch(Float.NaN, Float.NaN, c))
        logger.log("reopen") { put("word", word) }
        refreshWordSuggestions()
    }

    /** Text range of the word the cursor sits inside, while its suggestions are shown. */
    private var selectionWordRange: IntRange? = null

    /**
     * The cursor sits inside a word (letters on both sides): suggest for the whole word;
     * tapping a suggestion replaces the whole word. Typing there types plainly.
     */
    private fun suggestForWordAroundCursor(cursor: Int) {
        selectionWordRange = null
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(48, 0)?.toString() ?: return
        val after = ic.getTextAfterCursor(48, 0)?.toString() ?: return
        if (before.isEmpty() || after.isEmpty() || !isWordChar(before.last()) || !isWordChar(after.first())) return
        var i = before.length
        while (i > 0 && isWordChar(before[i - 1])) i--
        var j = 0
        while (j < after.length && isWordChar(after[j])) j++
        val head = before.substring(i)
        val lead = head.length - head.trimStart('\'').length
        val word = head.substring(lead) + after.substring(0, j)
        if (word.length !in 2..40 || !word[0].isLetter()) return
        val start = cursor - head.length + lead
        val results = suggest(word, emptyList()).words.filter { it != word }
        logger.log("inword_suggest") { put("word", word); put("words", JSONArray(results)) }
        if (results.isEmpty()) return
        showSuggestions(results, StripMode.SELECTION)
        selectionWordRange = start until start + word.length
    }

    private fun letterAfterCursor(): Boolean =
        currentInputConnection?.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetter() == true

    private fun isWordChar(c: Char) = c.isLetter() || c == '\'' || c == '’' || c == '-'

    /** A selected word gets suggestions; tapping one replaces the selection. */
    private fun suggestForSelection() {
        selectionWordRange = null
        val selected = currentInputConnection?.getSelectedText(0)?.toString() ?: return
        if (selected.length !in 2..40 || !selected.all { isWordChar(it) } || !selected[0].isLetter()) {
            if (stripMode == StripMode.SELECTION) clearSuggestions()
            return
        }
        val results = suggest(selected, emptyList()).words.filter { it != selected }
        logger.log("selection_suggest") { put("word", selected); put("words", JSONArray(results)) }
        showSuggestions(results, StripMode.SELECTION)
    }

    private fun setFrench(french: Boolean) {
        isFrench = french
        if (!::btnSpace.isInitialized) return
        updateLangLabel()
        btnEnter.text = enterLabel(currentInputEditorInfo)
        fullKeyPage = FullKeyPage.LETTERS
        updateSymbolsKey()
        clearSuggestions()
        renderQwertyRows()
    }

    /** Letter layout follows the language: AZERTY for French, QWERTY for English. */
    private fun letterLayout() = if (isFrench) KeyLayouts.AZERTY else KeyLayouts.QWERTY

    /** Swipe starts after a slide of [TuningConfig.SWIPE_START_KEYS] key widths. */
    private fun updateLetterArea() {
        if (!::letterArea.isInitialized) return
        val keyW = coordinateTracker.averageKeyWidthPx
        if (keyW > 0f) {
            letterArea.swipeSlopPx = keyW * TuningConfig.SWIPE_START_KEYS
        }
    }

    // --- Swipe, on the same keys as tapping ---

    /** Letter count and shift before the last letter key went down, so a swipe can undo that tap. */
    private var lengthBeforeTap = -1
    private var shiftBeforeTap = 0

    private fun canStartSwipe(x: Float, y: Float): Boolean {
        if (isSensitiveField || fullKeyPage != FullKeyPage.LETTERS) return false
        return coordinateTracker.rects.values.any { r -> x >= r.left && x < r.left + r.width && y >= r.top && y < r.top + r.height }
    }

    /** The finger slid away from the key it pressed: take back the letter that press typed. */
    private fun onSwipeStart() {
        cancelLongPress()
        if (lengthBeforeTap >= 0 && composingWord.length == lengthBeforeTap + 1) {
            composingWord.setLength(lengthBeforeTap)
            if (touchHistory.isNotEmpty()) touchHistory.removeAt(touchHistory.lastIndex)
            currentInputConnection?.setComposingText(composingWord.toString(), 1)
        }
        if (shiftBeforeTap > 0 && shiftState == 0) shiftState = shiftBeforeTap
        lengthBeforeTap = -1
    }

    /** Long-press characters per letter key (French accents). */
    private val keyAlternates = HashMap<Char, String>()

    private fun onSwipe(points: List<Pair<Float, Float>>) {
        spaceJustTyped = false
        chipSpaceText = null
        val words = dictionaryManager.predictor(
            isFrench
        ).predictSwipe(points, coordinateTracker.centers, coordinateTracker.averageKeyWidthPx)
        val step = maxOf(1, points.size / 32)
        logger.log("swipe") {
            put(
                "points",
                JSONArray(
                    points.filterIndexed { i, _ ->
                        i % step == 0
                    }.map { JSONArray(listOf(it.first.toDouble(), it.second.toDouble())) }
                )
            )
            put("words", JSONArray(words))
            put("composing", composingWord.toString())
        }
        if (words.isEmpty()) {
            refreshWordSuggestions()
            return
        }
        val ic = currentInputConnection ?: return
        // A swipe after a word: that word is done, separate with a space.
        if (composingWord.isNotEmpty()) {
            ic.commitText("$composingWord ", 1)
            resetComposingState()
        } else {
            val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
            if (before.isNotEmpty() && before[0].isLetterOrDigit()) ic.commitText(" ", 1)
        }
        val caps = shiftState > 0
        // Caps lock: whole word in capitals; one-shot shift: first letter only.
        val shown = words.map { w ->
            if (shiftState == 2) {
                w.uppercase()
            } else if (caps) {
                w.replaceFirstChar { it.uppercase() }
            } else {
                w
            }
        }
        if (shiftState == 1) {
            shiftState = 0
            refreshShiftViews()
        }
        composingWord.append(shown[0])
        ic.setComposingText(shown[0], 1)
        activeChipIndex = 0
        showSuggestions(shown, StripMode.SWIPE)
    }

    /**
     * Space names the language when it has no correction to show: "◂ EN ▸", with a grey dot
     * after EN/FR while this field is being logged, so logging is never hidden.
     */
    private fun updateLangLabel() = refreshSpaceLabel()

    private fun refreshSpaceLabel() {
        if (!::btnSpace.isInitialized) return
        val correction = if (stripMode == StripMode.WORDS) stripWords.getOrNull(autoIndex) else null
        if (correction != null) {
            btnSpace.text = "␣ ›$correction"
            btnSpace.setTextColor(getColor(R.color.kb_accent))
        } else {
            val lang = if (isFrench) "FR" else "EN"
            btnSpace.text = if (logger.active) "◂   $lang •   ▸" else "◂   $lang   ▸"
            btnSpace.setTextColor(getColor(R.color.kb_subtext))
        }
        // Slide up for the other language, printed at the top of Space.
        btnSpace.edgeHints = mapOf('u' to if (isFrench) "EN" else "FR")
    }

    override fun onFinishInput() {
        commitActiveComposingSilently()
        logger.log("field_end")
        inlineAutofillViews.clear()
        super.onFinishInput()
    }

    private fun commitActiveComposingSilently() {
        // The editor is going away; it keeps the composing text as-is.
        resetComposingState()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun renderQwertyRows() {
        val layoutRows = when (fullKeyPage) {
            FullKeyPage.LETTERS -> letterLayout()
            FullKeyPage.SYMBOLS_123 -> KeyLayouts.SYMBOLS_123
            FullKeyPage.SYMBOLS_MORE -> KeyLayouts.SYMBOLS_MORE
        }
        val rowViews = listOf(row1, row2, row3)
        coordinateTracker.clear()
        letterButtons.clear()
        keyAlternates.clear()
        shiftButton = null
        keyTints = emptyMap()

        layoutRows.forEachIndexed { idx, keys ->
            val rowLayout = rowViews[idx]
            rowLayout.removeAllViews()
            // A 9-key row (QWERTY a..l) gets half-key margins so keys keep the top row's width.
            val halfOffset = keys.size == 9 && keys.all { it.length == 1 && it[0].isLetter() }
            if (halfOffset) rowLayout.addView(View(this), LinearLayout.LayoutParams(0, 1, 0.5f))
            for (rawKey in keys) {
                val btn = KeyButton(this, null, 0, R.style.QwertyKey).apply {
                    insetX = KEY_GAP_X
                    insetY = KEY_GAP_Y
                }
                val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT).apply {
                    // 1.5 + 7 + 1.5 = 10 keys wide, so the edges line up with the row above and
                    // with the bottom row (123 1.5, comma 1, Space 5, period 1, Enter 1.5).
                    weight = if (rawKey in setOf("⇧", "⌫", "#+=", "123")) 1.5f else 1.0f
                }
                // No margins: each key's touch area fills its cell, so a tap in the visible gap
                // between keys goes to the nearest key instead of nowhere. The gap is drawn by
                // the inset background.
                btn.layoutParams = params
                if (rawKey in MOD_KEYS) {
                    btn.background = insetKey(getDrawable(R.drawable.key_mod_bg)!!)
                    btn.textSize = if (rawKey == "⇧" || rawKey == "⌫") 26f else 16f
                } else {
                    btn.background = keyBackground(0)
                }

                val displayLabel = when (rawKey) {
                    "⇧" -> if (shiftState == 2) "⇪" else "⇧"
                    "⌫", "#+=", "123" -> rawKey
                    else -> if (fullKeyPage == FullKeyPage.LETTERS && shiftState > 0) rawKey.uppercase() else rawKey
                }
                btn.text = displayLabel
                if (fullKeyPage == FullKeyPage.LETTERS && rawKey.length == 1 && rawKey[0].isLetter()) {
                    // The letter stays centred; its long-press hint goes in the corner.
                    btn.cornerHint = alternatesFor(rawKey[0]).take(3)
                }
                if (rawKey == "⇧") {
                    shiftButton = btn
                    btn.text = ""
                    btn.iconScale = 0.55f
                    btn.centerIcon = shiftIcon()
                }

                if (fullKeyPage == FullKeyPage.LETTERS && rawKey.length == 1 && rawKey[0].isLetter()) {
                    val lowerChar = rawKey[0].lowercaseChar()
                    coordinateTracker.registerKey(btn, lowerChar)
                    letterButtons[lowerChar] = btn
                    val alternates = alternatesFor(lowerChar)
                    keyAlternates[lowerChar] = alternates
                    btn.setOnTouchListener { view, event ->
                        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                            cancelLongPress()
                        }
                        if (event.action == MotionEvent.ACTION_DOWN) {
                            tap(view)
                            // Key centres are tracked in window coordinates, so convert the
                            // touch the same way (rawX/rawY are screen coordinates and do not match).
                            val loc = IntArray(2)
                            view.getLocationInWindow(loc)
                            val ch = if (shiftState > 0) lowerChar.uppercaseChar() else lowerChar
                            val x = loc[0] + event.x
                            val y = loc[1] + event.y
                            lengthBeforeTap = composingWord.length
                            shiftBeforeTap = shiftState
                            logger.log("tap") {
                                put("key", lowerChar.toString())
                                put("x", x.toDouble())
                                put("y", y.toDouble())
                                put("shift", shiftState)
                                put("composing", composingWord.toString())
                            }
                            onQwertyCharTouch(ch, x, y)
                            if (alternates.isNotEmpty()) scheduleLongPress(ch, alternates)
                        }
                        false
                    }
                } else if (rawKey == "⌫") {
                    attachBackspaceRepeat(btn)
                } else {
                    btn.setOnClickListener {
                        tap(it)
                        logger.log("key") { put("key", rawKey); put("composing", composingWord.toString()) }
                        when (rawKey) {
                            "⇧" -> {
                                shiftState = (shiftState + 1) % 3
                                refreshShiftViews()
                            }
                            "⌫" -> handleBackspace()
                            "#+=" -> {
                                fullKeyPage = FullKeyPage.SYMBOLS_MORE
                                renderQwertyRows()
                            }
                            "123" -> {
                                fullKeyPage = FullKeyPage.SYMBOLS_123
                                renderQwertyRows()
                            }
                            "'" -> {
                                if (fullKeyPage == FullKeyPage.LETTERS) {
                                    onQwertyCharTouch('\'', Float.NaN, Float.NaN)
                                } else {
                                    commitPunctuation("'")
                                }
                            }
                            else -> commitPunctuation(rawKey)
                        }
                    }
                }
                rowLayout.addView(btn)
            }
            if (halfOffset) rowLayout.addView(View(this), LinearLayout.LayoutParams(0, 1, 0.5f))
        }
        updateNextLetterHints()
        updateLetterArea()
        if (fullKeyPage == FullKeyPage.LETTERS) {
            // Runs after every key's own post(), so all rectangles are known.
            row1.post { logLayout() }
        }
    }

    private fun logLayout() {
        if (coordinateTracker.rects.isEmpty()) return
        logger.log("layout") {
            put("layout", if (isFrench) "azerty" else "qwerty")
            put("density", resources.displayMetrics.density.toDouble())
            put("screenW", resources.displayMetrics.widthPixels)
            put("screenH", resources.displayMetrics.heightPixels)
            val keys = JSONObject()
            for ((ch, r) in coordinateTracker.rects) {
                keys.put(ch.toString(), JSONArray(listOf(r.left.toDouble(), r.top.toDouble(), r.width.toDouble(), r.height.toDouble())))
            }
            put("keys", keys)
        }
    }

    /** Keeps the visible shift indicators in sync. */
    private fun refreshShiftViews() {
        if (!::row1.isInitialized) return
        val shift = shiftButton
        if (fullKeyPage != FullKeyPage.LETTERS || shift == null || letterButtons.isEmpty()) {
            renderQwertyRows()
            return
        }
        // Relabel in place: rebuilding every key on each shift change cost a frame or more.
        for ((c, btn) in letterButtons) {
            val label = if (shiftState > 0) c.uppercase() else c.toString()
            btn.text = label
        }
        shift.centerIcon = shiftIcon()
    }

    /** Outline arrow when off, filled gold for one capital, filled gold with a bar for caps lock. */
    private fun shiftIcon(): android.graphics.drawable.Drawable {
        val res = when (shiftState) {
            0 -> R.drawable.ic_shift_off
            1 -> R.drawable.ic_shift_on
            else -> R.drawable.ic_shift_lock
        }
        return getDrawable(res)!!.mutate().apply {
            setTint(getColor(if (shiftState > 0) R.color.kb_accent else R.color.kb_text))
        }
    }

    private fun onQwertyCharTouch(ch: Char, x: Float, y: Float) {
        spaceJustTyped = false
        chipSpaceText = null
        lastAutoAccept = null
        if (isSensitiveField || (composingWord.isEmpty() && letterAfterCursor())) {
            // Typing inside a word (a letter right after the cursor) types the letter plainly:
            // suggestions and Space-correction only ever apply at the end of a word.
            currentInputConnection?.commitText(ch.toString(), 1)
            if (shiftState == 1) {
                shiftState = 0
                refreshShiftViews()
            }
            return
        }
        composingWord.append(ch)
        touchHistory.add(KeyTouch(x, y, ch))
        currentInputConnection?.setComposingText(composingWord.toString(), 1)

        if (shiftState == 1) {
            shiftState = 0
            refreshShiftViews()
        }
        refreshWordSuggestions()
    }

    /**
     * Asks the engine for suggestions on its own thread, so a key shows pressed and its letter
     * appears at once; the strip and key tints follow when the result arrives.
     * Until then Space applies no correction: it only applies one shown for the word as typed.
     */
    private fun refreshWordSuggestions() {
        val generation = ++engineGeneration
        // The strip on screen is for the word before this keystroke: Space must not apply it.
        autoIndex = -1
        pairFix = null
        pairIndex = -1
        if (composingWord.isEmpty()) {
            clearSuggestions()
            return
        }
        val typed = composingWord.toString()
        val french = isFrench
        val predictor = dictionaryManager.predictor(french)
        val before = if (isSensitiveField) null else cachedTextBeforeWord(typed)
        val centers = coordinateTracker.unitCenters() ?: KeyGeometry.centers(letterLayout())
        val units = if (touchHistory.size == typed.length) touchHistory.map { coordinateTracker.toUnits(it) } else emptyList()
        val previous = before?.let { NextWordModel.contextOf(it, complete = it.length < 60) }
        val wantTints = showNextLetters && !isSensitiveField && fullKeyPage == FullKeyPage.LETTERS
        engineExecutor.execute {
            val work = runCatching {
                val result = predictor.suggest(typed, units, centers, elision = french, previous = previous)
                val contextFix = if (french && before != null) {
                    ContextAccents.pairFix(before, typed) { dictionaryManager.frPredictor.isWord(it) }
                } else {
                    null
                }
                // "aujourd hui" -> "aujourd'hui": joins the word before, as a chip only.
                val merge = before?.let { mergeChip(it, typed, predictor) }
                val tints = if (wantTints) letterProbabilities(typed, french, predictor) else emptyMap()
                EngineResult(typed, result, contextFix, merge, tints)
            }.getOrNull() ?: return@execute
            mainHandler.post {
                if (generation == engineGeneration && composingWord.toString() == typed) applyEngineResult(work)
            }
        }
    }

    private class EngineResult(
        val typed: String,
        val result: Suggestions,
        val contextFix: ContextAccents.Fix?,
        val merge: Pair<ContextAccents.Fix, String>?,
        val tints: Map<Char, Double>
    )

    private fun applyEngineResult(r: EngineResult) {
        val typed = r.typed
        val result = r.result
        logger.log("engine") {
            put("typed", typed)
            put("space", result.spaceWord ?: "")
            put(
                "cands",
                JSONArray(
                    result.candidates.take(6).map {
                        "${it.word}:${it.kind.name.lowercase()}:${(it.cost * 100).toInt() / 100.0}"
                    }
                )
            )
        }
        val words = result.words
        val space = result.spaceWord?.takeIf { spaceAccepts && typed != revertedWord }
        val contextFix = r.contextFix?.takeIf { space == null && spaceAccepts && typed != revertedWord }
        val merge = r.merge
        when {
            space != null -> {
                // [correction, "typed", others...]
                val rest = words.filter { it != space }
                showSuggestions(listOf(space, typed) + rest, StripMode.WORDS, auto = 0, raw = 1)
            }
            contextFix != null -> {
                // ["à côté", "côté" (typed), others...]: Space applies the fix, as it shows.
                showSuggestions(
                    listOf(contextFix.newPrefix + typed, typed) + words,
                    StripMode.WORDS,
                    auto = 0,
                    raw = 1,
                    pair = contextFix,
                    pairAt = 0
                )
            }
            merge != null -> {
                val (fix, joined) = merge
                val list = listOf(joined) + words.filter { it != joined }
                showSuggestions(list, StripMode.WORDS, pair = fix, pairAt = 0)
            }
            else -> showSuggestions(words, StripMode.WORDS)
        }
        applyLetterTints(r.tints)
    }

    /** Engine suggestions for [typed] (used for a selected word), with its taps converted to key units. */
    private fun suggest(typed: String, touches: List<KeyTouch>): Suggestions {
        val centers = coordinateTracker.unitCenters() ?: KeyGeometry.centers(letterLayout())
        val units = if (touches.size == typed.length) touches.map { coordinateTracker.toUnits(it) } else emptyList()
        val previous = if (isSensitiveField) null else textBeforeWord(typed)?.let { NextWordModel.contextOf(it, complete = it.length < 60) }
        return dictionaryManager.predictor(isFrench).suggest(typed, units, centers, elision = isFrench, previous = previous)
    }

    /**
     * [textBeforeWord], asked of the app once per word: the text before a word does not change
     * while letters are added to it, and each question is a round trip to the app.
     */
    private var beforeCache: Pair<String, String?>? = null

    private fun cachedTextBeforeWord(typed: String): String? {
        val cached = beforeCache
        if (cached != null && typed.length > cached.first.length && typed.startsWith(cached.first)) return cached.second
        return textBeforeWord(typed).also { beforeCache = typed to it }
    }

    /** The text just before [typed] (it must end right before it), or null. */
    private fun textBeforeWord(typed: String): String? {
        val text = currentInputConnection?.getTextBeforeCursor(60 + typed.length, 0)?.toString() ?: return null
        if (!text.endsWith(typed)) return null
        return text.substring(0, text.length - typed.length)
    }

    /** A chip joining the word before (one space before [typed]) with [typed], if that makes a word. */
    private fun mergeChip(before: String, typed: String, predictor: DeterministicPredictor): Pair<ContextAccents.Fix, String>? {
        if (!before.endsWith(" ") || before.endsWith("  ")) return null
        val prev = before.trimEnd().substringAfterLast(' ')
        if (prev.isEmpty() || !prev.all { it.isLetter() || it == '\'' || it == '-' }) return null
        val joined = predictor.mergeWith(prev, typed) ?: return null
        return ContextAccents.Fix("$prev ", "") to joined
    }

    /**
     * Commits [word] (chosen at [index] of the strip) and a space. When it is the context fix,
     * the word before is replaced too ("a " -> "à "), only if it is still exactly as typed.
     * Returns the word before as typed when it was replaced, else "".
     */
    private fun commitStripWord(index: Int, word: String): String {
        val ic = currentInputConnection ?: return ""
        val fix = pairFix
        if (fix == null || index != pairIndex) {
            ic.commitText("$word ", 1)
            return ""
        }
        // Check before editing: some editors (Compose fields) only apply a batch at its end, so
        // a read inside the batch still sees the composing word and the fix was silently dropped.
        val typed = composingWord.toString()
        val replaced = ic.getTextBeforeCursor(fix.oldPrefix.length + typed.length, 0)?.toString() ==
            fix.oldPrefix + typed
        ic.beginBatchEdit()
        ic.setComposingText("", 1)
        if (replaced) {
            ic.deleteSurroundingText(fix.oldPrefix.length, 0)
            ic.commitText("$word ", 1)
        } else {
            ic.commitText("$typed ", 1)
        }
        ic.endBatchEdit()
        logger.log("pair_fix") { put("applied", replaced) }
        return if (replaced) fix.oldPrefix else ""
    }

    private fun handleSpace(via: String = "space") {
        // A picked suggestion already typed its space: a Space pressed right after it (out of
        // habit) does not add a second one. Pressed again, it types a space as usual.
        val chipText = chipSpaceText
        chipSpaceText = null
        if (composingWord.isEmpty() &&
            chipText != null &&
            currentInputConnection?.getTextBeforeCursor(CHIP_SPACE_CHARS, 0)?.toString() == chipText
        ) {
            logger.log("space_after_chip")
            return
        }
        lastAutoAccept = null
        val typed = composingWord.toString()
        val correction = if (stripMode == StripMode.WORDS) stripWords.getOrNull(autoIndex) else null
        val text = correction ?: typed
        logger.log("commit") {
            put("via", if (correction != null) "${via}_accept" else via)
            put("text", text)
            put("typed", typed)
            put("shown", JSONArray(stripWords))
        }
        val restore = if (correction != null) {
            commitStripWord(autoIndex, correction)
        } else {
            currentInputConnection?.commitText("$text ", 1)
            ""
        }
        if (correction != null) lastAutoAccept = Accepted("$correction ", typed, restore)
        revertedWord = null
        afterWordCommitted()
        spaceJustTyped = true
    }

    private fun onChipTapped(index: Int, via: String = "chip") {
        val word = stripWords.getOrNull(index) ?: return
        val ic = currentInputConnection ?: return
        lastAutoAccept = null
        revertedWord = null
        logger.log("pick") {
            put("via", if (index == rawIndex) "keep_typed" else via)
            put("mode", stripMode.name.lowercase())
            put("index", index)
            put("chosen", word)
            put("typed", composingWord.toString())
            put("shown", JSONArray(stripWords))
        }
        when (stripMode) {
            StripMode.WORDS -> {
                commitStripWord(index, word)
                afterWordCommitted()
                spaceJustTyped = true
                rememberChipSpace()
            }
            StripMode.NEXT -> {
                // A predicted next word: typed whole, with its space, like a picked suggestion.
                ic.commitText("$word ", 1)
                if (shiftState == 1) {
                    shiftState = 0
                    refreshShiftViews()
                }
                afterWordCommitted()
                spaceJustTyped = true
                rememberChipSpace()
            }
            StripMode.SWIPE -> {
                // Swap the previewed word; Space (0) commits it.
                composingWord.clear()
                composingWord.append(word)
                ic.setComposingText(word, 1)
                activeChipIndex = index
                renderChips()
            }
            StripMode.PUNCTUATION -> {
                ic.deleteSurroundingText(1, 0)
                ic.commitText(word, 1)
                clearSuggestions()
            }
            StripMode.ALTERNATES -> {
                // Replace the letter just typed by the chosen accent/digit.
                if (composingWord.isNotEmpty()) {
                    composingWord.setLength(composingWord.length - 1)
                    if (word[0].isLetter()) {
                        composingWord.append(word)
                        if (touchHistory.isNotEmpty()) {
                            val last = touchHistory.removeAt(touchHistory.lastIndex)
                            touchHistory.add(KeyTouch(last.x, last.y, word[0]))
                        }
                        ic.setComposingText(composingWord.toString(), 1)
                        refreshWordSuggestions()
                    } else {
                        if (touchHistory.isNotEmpty()) touchHistory.removeAt(touchHistory.lastIndex)
                        ic.setComposingText(composingWord.toString(), 1)
                        commitActiveComposing("digit")
                        ic.commitText(word, 1)
                        clearSuggestions()
                    }
                } else {
                    ic.deleteSurroundingText(1, 0)
                    ic.commitText(word, 1)
                    clearSuggestions()
                }
            }
            StripMode.SELECTION -> {
                // Inside a word: replace the whole word; a selection: replace the selection.
                selectionWordRange?.let { ic.setComposingRegion(it.first, it.last + 1) }
                selectionWordRange = null
                ic.commitText(word, 1)
                clearSuggestions()
            }
            StripMode.NONE -> Unit
        }
    }

    private fun rememberChipSpace() {
        chipSpaceText = currentInputConnection?.getTextBeforeCursor(CHIP_SPACE_CHARS, 0)?.toString()
            ?.takeIf { it.endsWith(" ") }
    }

    private fun afterWordCommitted() {
        revertedWord = null
        resetComposingState()
        clearSuggestions()
    }

    private fun commitPunctuation(punct: String) {
        // "château ." -> "château.": the space Space just added goes before . and , (and before
        // ? ! : ; in English; French keeps its space there).
        // A correction shown on Space ("›dû dormir") is accepted by a word-ending mark too, then
        // the mark takes the place of that space: "J'ai du dormir" + "." -> "J'ai dû dormir."
        if (punct in ACCEPT_ON_PUNCT &&
            composingWord.isNotEmpty() &&
            stripMode == StripMode.WORDS &&
            stripWords.getOrNull(autoIndex) != null
        ) {
            handleSpace("punct")
        }
        val takeSpace = spaceJustTyped && (punct in NO_SPACE_BEFORE || (!isFrench && punct in NO_SPACE_BEFORE_EN))
        spaceJustTyped = false
        chipSpaceText = null
        lastAutoAccept = null
        commitActiveComposing("punct")
        clearSuggestions()
        val ic = currentInputConnection
        if (takeSpace && ic != null && ic.getTextBeforeCursor(1, 0)?.toString() == " ") {
            ic.deleteSurroundingText(1, 0)
            logger.log("space_before_punct_removed") { put("punct", punct) }
        }
        ic?.commitText(punct, 1)
        updateAutoCaps()
    }

    /**
     * One-shot capital only where the text before the cursor starts a sentence (as the app's
     * field asks), never in the middle of a sentence or inside a word. Caps lock is left alone.
     */
    private fun updateAutoCaps(render: Boolean = true) {
        if (shiftState == 2) return
        val ic = currentInputConnection
        val info = currentInputEditorInfo
        val caps = !isSensitiveField &&
            composingWord.isEmpty() &&
            wantsAutoCaps(info) &&
            ic != null &&
            ic.getCursorCapsMode(info?.inputType ?: 0) != 0
        val next = if (caps) 1 else 0
        if (next != shiftState) {
            shiftState = next
            if (render) refreshShiftViews()
        }
    }

    // --- Backspace: tap = one letter; hold = repeat letters, then whole words ---

    private val repeatHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var repeatCount = 0
    private var repeatButton: Button? = null
    private var repeatLabel: CharSequence = "⌫"

    private var repeating = false

    private val repeatTick = object : Runnable {
        override fun run() {
            if (!repeating) return
            repeatCount++
            if (repeatCount <= TuningConfig.BACKSPACE_LETTER_REPEATS) {
                handleBackspace()
                repeatHandler.postDelayed(this, TuningConfig.BACKSPACE_LETTER_INTERVAL_MS)
            } else {
                // Word mode: the key says so while it lasts, so nothing happens out of sight.
                repeatButton?.let { btn ->
                    btn.text = "⌫w"
                    btn.setTextColor(getColor(R.color.kb_accent))
                }
                deletePreviousWord()
                repeatHandler.postDelayed(this, TuningConfig.BACKSPACE_WORD_INTERVAL_MS)
            }
        }
    }

    /**
     * Backspace: a press deletes a character; held, it repeats, then deletes whole words. A
     * slide left highlights whole words back from the cursor, one more every
     * [BACKSPACE_SWIPE_STEP_DP]; lifting the finger deletes them, and sliding back right
     * highlights fewer (back at the start, nothing is deleted).
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun attachBackspaceRepeat(btn: Button) {
        val density = resources.displayMetrics.density
        val slop = SPACE_SLIDE_SLOP_DP * density
        val step = BACKSPACE_SWIPE_STEP_DP * density
        var downX = 0f
        var swiping = false
        var cursor = 0
        var starts = IntArray(0)
        var selected = 0
        btn.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    downX = event.x
                    swiping = false
                    selected = 0
                    tap(view)
                    startBackspaceRepeat(btn)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = downX - event.x
                    if (!swiping && dx > slop) {
                        val ic = currentInputConnection
                        val extracted = ic?.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
                        if (ic != null && extracted != null && extracted.selectionStart == extracted.selectionEnd) {
                            stopBackspaceRepeat()
                            commitActiveComposing("backspace_swipe")
                            swiping = true
                            cursorGesture = true
                            cursor = extracted.startOffset + extracted.selectionStart
                            starts = wordStartsBefore(ic.getTextBeforeCursor(BACKSPACE_SWIPE_CHARS, 0)?.toString().orEmpty())
                        }
                    }
                    if (swiping) {
                        val n = if (dx <= slop) 0 else minOf(starts.size, ((dx - slop) / step).toInt() + 1)
                        if (n != selected) {
                            selected = n
                            val back = if (n == 0) 0 else starts[n - 1]
                            currentInputConnection?.setSelection(cursor - back, cursor)
                            tap(view)
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    stopBackspaceRepeat()
                    if (swiping) {
                        swiping = false
                        cursorGesture = false
                        val ic = currentInputConnection
                        if (selected > 0 && event.actionMasked == MotionEvent.ACTION_UP) {
                            logger.log("word_delete") { put("swipe", selected) }
                            ic?.commitText("", 1)
                        } else {
                            ic?.setSelection(cursor, cursor)
                        }
                        clearSuggestions()
                    }
                }
            }
            true
        }
    }

    /**
     * How far back each word before the cursor starts, nearest first: "a bc d " -> [2, 5, 7]
     * (each word with the spaces after it).
     */
    private fun wordStartsBefore(text: String): IntArray {
        val out = ArrayList<Int>()
        var i = text.length
        while (i > 0) {
            while (i > 0 && text[i - 1].isWhitespace()) i--
            if (i == 0) break
            while (i > 0 && !text[i - 1].isWhitespace()) i--
            out.add(text.length - i)
        }
        return out.toIntArray()
    }

    /** Deletes one letter now; if the finger stays down, repeats, then deletes whole words. */
    private fun startBackspaceRepeat(btn: Button?) {
        stopBackspaceRepeat()
        repeatButton = btn
        if (btn != null) repeatLabel = btn.text
        repeatCount = 0
        repeating = true
        handleBackspace()
        repeatHandler.postDelayed(repeatTick, TuningConfig.BACKSPACE_HOLD_DELAY_MS)
    }

    private fun stopBackspaceRepeat() {
        repeating = false
        repeatHandler.removeCallbacks(repeatTick)
        repeatButton?.let {
            it.text = repeatLabel
            it.setTextColor(getColor(R.color.kb_text))
        }
        repeatButton = null
    }

    /**
     * Deletes the word before the cursor (and the spaces after it). Forward-only: it removes
     * text, it never re-opens or rewrites an older word.
     */
    private fun deletePreviousWord() {
        val ic = currentInputConnection ?: return
        if (composingWord.isNotEmpty()) {
            logger.log("word_delete") { put("composing", composingWord.toString()); put("deleted", "") }
            ic.setComposingText("", 1)
            ic.finishComposingText()
            resetComposingState()
            clearSuggestions()
            return
        }
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }
        val before = ic.getTextBeforeCursor(64, 0)?.toString() ?: return
        if (before.isEmpty()) return
        var i = before.length
        while (i > 0 && before[i - 1].isWhitespace()) i--
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        val count = before.length - i
        logger.log("word_delete") { put("composing", ""); put("deleted", before.substring(i)) }
        ic.deleteSurroundingText(count, 0)
        clearSuggestions()
    }

    private fun handleBackspace() {
        spaceJustTyped = false
        chipSpaceText = null
        val undo = lastAutoAccept
        lastAutoAccept = null
        if (undo != null && composingWord.isEmpty()) {
            val (committed, typed, restorePrefix) = undo
            val ic = currentInputConnection
            if (ic != null && ic.getTextBeforeCursor(committed.length, 0)?.toString() == committed) {
                // Undo the correction Space just made: put back exactly what was typed.
                logger.log("undo_accept") { put("corrected", committed.trim()); put("typed", restorePrefix + typed) }
                ic.deleteSurroundingText(committed.length, 0)
                if (restorePrefix.isNotEmpty()) ic.commitText(restorePrefix, 1)
                composingWord.append(typed)
                touchHistory.clear()
                revertedWord = typed
                ic.setComposingText(typed, 1)
                refreshWordSuggestions()
                return
            }
        }
        if (logger.active) {
            val before = if (composingWord.isEmpty()) {
                currentInputConnection?.getTextBeforeCursor(1, 0)?.toString() ?: ""
            } else {
                ""
            }
            logger.log("backspace") {
                put("composing", composingWord.toString())
                put("deleted", before)
            }
        }
        if (composingWord.isNotEmpty()) {
            composingWord.deleteCharAt(composingWord.lastIndex)
            if (touchHistory.isNotEmpty()) touchHistory.removeAt(touchHistory.lastIndex)
            currentInputConnection?.setComposingText(composingWord.toString(), 1)
            refreshWordSuggestions()
        } else {
            // Strictly forward-only: delete a raw character, never re-open an older word.
            clearSuggestions()
            val selected = currentInputConnection?.getSelectedText(0)
            if (!selected.isNullOrEmpty()) {
                currentInputConnection?.commitText("", 1)
            } else {
                // onUpdateSelection then reopens the word the cursor lands on, if any.
                deleteBeforeCursor()
            }
        }
    }

    private fun handleEnter() {
        spaceJustTyped = false
        chipSpaceText = null
        lastAutoAccept = null
        commitActiveComposing("enter")
        logger.log("enter")
        clearSuggestions()
        val info = currentInputEditorInfo
        val options = info?.imeOptions ?: 0
        val imeAction = options and EditorInfo.IME_MASK_ACTION
        val multiLine = (info?.inputType ?: 0) and InputType.TYPE_TEXT_FLAG_MULTI_LINE != 0
        if (!multiLine &&
            options and EditorInfo.IME_FLAG_NO_ENTER_ACTION == 0 &&
            imeAction != EditorInfo.IME_ACTION_NONE &&
            imeAction != EditorInfo.IME_ACTION_UNSPECIFIED
        ) {
            currentInputConnection?.performEditorAction(imeAction)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    private fun commitActiveComposing(via: String = "other") {
        if (composingWord.isNotEmpty()) {
            logger.log("commit") {
                put("via", via)
                put("text", composingWord.toString())
                put("shown", JSONArray(stripWords))
            }
            currentInputConnection?.commitText(composingWord.toString(), 1)
        }
        resetComposingState()
    }

    /**
     * On the letters the symbols key shows the mirabelle (tap: symbols) with a small ☺ in its
     * corner (long press: emoji); on a symbol page it shows "ABC".
     */
    private fun updateSymbolsKey() {
        if (fullKeyPage == FullKeyPage.LETTERS) {
            btnSymbols.text = ""
            btnSymbols.centerIcon = plumIcon
            btnSymbols.cornerHint = "☺\uFE0E"
        } else {
            btnSymbols.text = "ABC"
            btnSymbols.centerIcon = null
            btnSymbols.cornerHint = ""
        }
    }

    /** The mirabelle key: symbols page, or back to letters. */
    private fun toggleSymbols() {
        commitActiveComposing("symbols")
        fullKeyPage = if (fullKeyPage == FullKeyPage.LETTERS) FullKeyPage.SYMBOLS_123 else FullKeyPage.LETTERS
        updateSymbolsKey()
        clearSuggestions()
        renderQwertyRows()
    }

    private val plumIcon by lazy {
        getDrawable(R.drawable.ic_key_plum)!!
    }

    private var lastSpacePress = 0L

    /**
     * The bottom row's keys fill their cells and draw the same gap as the letter keys with an
     * inset background, so their edges line up with the keys above and a tap between two keys
     * goes to one of them, not nowhere.
     */
    private fun insetBottomRow(row: ViewGroup) {
        for (i in 0 until row.childCount) {
            val v = row.getChildAt(i)
            val lp = v.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
            val bg = v.background ?: continue
            v.background = insetKey(bg)
            (v as? KeyButton)?.apply { insetX = KEY_GAP_X; insetY = KEY_GAP_Y }
            lp.setMargins(0, 0, 0, 0)
            v.layoutParams = lp
        }
    }

    private fun resetComposingState() {
        beforeCache = null
        composingWord.clear()
        touchHistory.clear()
        activeChipIndex = 0
    }

    /** Shows the emoji panel in place of the keys and the strip (same height), or brings them back. */
    private fun showEmojiPanel(show: Boolean) {
        val panel = emojiPanel ?: return
        if (show == (panel.visibility == View.VISIBLE)) return
        rootView.findViewById<View>(R.id.qwertyContainer).visibility = if (show) View.INVISIBLE else View.VISIBLE
        panel.visibility = if (show) View.VISIBLE else View.GONE
        // The strip hides and the panel grows into its place: the keyboard keeps its height.
        val strip = rootView.findViewById<View>(R.id.strip)
        val divider = rootView.findViewById<View>(R.id.stripDivider)
        strip.visibility = if (show) View.GONE else View.VISIBLE
        divider.visibility = strip.visibility
        val body = rootView.findViewById<View>(R.id.keyboardBody)
        val bodyParams = body.layoutParams as ViewGroup.MarginLayoutParams
        val stripParams = strip.layoutParams as ViewGroup.MarginLayoutParams
        val baseHeight = resources.getDimensionPixelSize(R.dimen.kb_body_height)
        bodyParams.height = if (show) baseHeight + stripParams.height + divider.layoutParams.height else baseHeight
        bodyParams.bottomMargin = if (show) stripParams.bottomMargin else 0
        body.layoutParams = bodyParams
        clearSuggestions()
        if (show) panel.open()
        logger.log("emoji_panel") { put("open", show) }
    }

    private fun commitEmoji(emoji: String) {
        spaceJustTyped = false
        chipSpaceText = null
        lastAutoAccept = null
        currentInputConnection?.commitText(emoji, 1)
        // Recents stay on the phone; the log only notes that an emoji was typed, never which.
        val prefs = getSharedPreferences(UsageLogger.PREFS, MODE_PRIVATE)
        val list = (listOf(emoji) + emojiRecents().filter { it != emoji }).take(EMOJI_RECENTS)
        prefs.edit().putString(KEY_EMOJI_RECENTS, list.joinToString(" ")).apply()
        logger.log("emoji")
    }

    private fun emojiRecents(): List<String> =
        getSharedPreferences(UsageLogger.PREFS, MODE_PRIVATE).getString(KEY_EMOJI_RECENTS, "")
            .orEmpty().split(' ').filter { it.isNotEmpty() }

    /**
     * Deletes the last character before the cursor, whole: an emoji made of several code points
     * (surrogate pairs, skin tones, ZWJ families, flags, variation selectors) goes in one press.
     */
    private fun deleteBeforeCursor() {
        val ic = currentInputConnection ?: return
        if (!ic.getSelectedText(0).isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }
        val before = ic.getTextBeforeCursor(32, 0)?.toString().orEmpty()
        ic.deleteSurroundingText(lastGraphemeLength(before), 0)
    }

    private fun clearSuggestions() {
        val next = nextWordPredictions()
        showSuggestions(next, if (next.isEmpty()) StripMode.NONE else StripMode.NEXT)
        updateNextLetterHints()
    }

    /**
     * Likely next words, from the word before in the same sentence or line (or the sentence
     * start), when nothing is being typed and the cursor follows a space or starts the field.
     * They show in the strip; Settings can turn them off.
     */
    private fun nextWordPredictions(): List<String> {
        if (!showNextWords ||
            isSensitiveField ||
            composingWord.isNotEmpty() ||
            toolPage != ToolPage.OFF ||
            fullKeyPage != FullKeyPage.LETTERS ||
            emojiPanel?.visibility == View.VISIBLE
        ) {
            return emptyList()
        }
        val ic = currentInputConnection ?: return emptyList()
        if (!ic.getSelectedText(0).isNullOrEmpty()) return emptyList()
        val before = ic.getTextBeforeCursor(CONTEXT_CHARS, 0)?.toString() ?: return emptyList()
        if (before.isNotEmpty() && !before.last().isWhitespace()) return emptyList()
        val previous = NextWordModel.contextOf(before, complete = before.length < CONTEXT_CHARS) ?: return emptyList()
        val recent = NextWordModel.recentWords(before)
        return dictionaryManager.predictor(isFrench).predictNext(previous, TuningConfig.NEXT_WORDS, recent).map { w ->
            when (shiftState) {
                2 -> w.uppercase()
                1 -> w.replaceFirstChar { it.uppercase() }
                else -> w
            }
        }
    }

    /**
     * Visual only: each letter key's background is tinted towards the accent by how likely
     * that letter is to come next in the word being typed. Touch areas and what each key types
     * never change.
     */
    private fun updateNextLetterHints() {
        val probs = if (!showNextLetters ||
            isSensitiveField ||
            fullKeyPage != FullKeyPage.LETTERS ||
            composingWord.isEmpty()
        ) {
            emptyMap()
        } else {
            letterProbabilities(composingWord.toString(), isFrench, dictionaryManager.predictor(isFrench))
        }
        applyLetterTints(probs)
    }

    /** Next-letter probabilities for [typed] (after a French elision, for the word after it). */
    private fun letterProbabilities(typed: String, french: Boolean, predictor: DeterministicPredictor): Map<Char, Double> {
        val apostrophe = typed.lastIndexOf('\'')
        val stem = if (french && apostrophe in 1..3) typed.substring(apostrophe + 1) else typed
        return if (stem.isEmpty()) emptyMap() else predictor.nextLetterProbabilities(stem)
    }

    private fun applyLetterTints(probs: Map<Char, Double>) {
        val levels = HashMap<Char, Int>()
        for ((c, p) in probs) {
            val level = (p * TINT_LEVELS).toInt().coerceIn(0, TINT_LEVELS)
            if (p >= MIN_TINT_PROBABILITY) levels[c] = maxOf(1, level)
        }
        if (levels == keyTints) return
        for ((c, btn) in letterButtons) {
            val level = levels[c] ?: 0
            if (level == (keyTints[c] ?: 0)) continue
            btn.background = keyBackground(level)
        }
        keyTints = levels
    }

    /**
     * A fresh key background for a tint level (0 = plain). Built per key: copies made from a
     * shared code-built drawable lost their corner radius and inset on the phone (round keys).
     */
    private fun keyBackground(level: Int): android.graphics.drawable.Drawable =
        insetKey(if (level == 0) getDrawable(R.drawable.key_bg)!! else tintedKeyBackground(level))

    /** A key background drawn inside its cell, leaving the gap between keys (3 px across, 4 px down). */
    private fun insetKey(d: android.graphics.drawable.Drawable): android.graphics.drawable.Drawable =
        android.graphics.drawable.InsetDrawable(d, KEY_GAP_X, KEY_GAP_Y, KEY_GAP_X, KEY_GAP_Y)

    /** A letter key background blended towards the accent: level 1..[TINT_LEVELS]. */
    private fun tintedKeyBackground(level: Int): android.graphics.drawable.Drawable {
        val radius = 6 * resources.displayMetrics.density
        val alpha = MAX_TINT * level / TINT_LEVELS
        fun shape(base: Int) = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = radius
            setColor(androidx.core.graphics.ColorUtils.blendARGB(base, getColor(R.color.kb_accent), alpha))
        }
        return android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), shape(getColor(R.color.kb_key_pressed)))
            addState(intArrayOf(), shape(getColor(R.color.kb_key_bg)))
        }
    }

    private fun showSuggestions(
        words: List<String>,
        mode: StripMode,
        auto: Int = -1,
        raw: Int = -1,
        pair: ContextAccents.Fix? = null,
        pairAt: Int = -1
    ) {
        pairFix = pair
        pairIndex = if (pair != null) pairAt else -1
        autoIndex = if (words.isEmpty()) -1 else auto
        rawIndex = if (words.isEmpty()) -1 else raw
        if (words.isNotEmpty() && words != stripWords) {
            logger.log("shown") {
                put("mode", mode.name.lowercase())
                put("typed", composingWord.toString())
                put("words", JSONArray(words))
            }
        }
        stripMode = if (words.isEmpty()) StripMode.NONE else mode
        stripWords = words
        // Typing brings the suggestions back: tools close as soon as there is something to pick.
        if (words.isNotEmpty() && mode != StripMode.SELECTION && toolPage != ToolPage.OFF) {
            setToolPage(ToolPage.OFF, render = false)
        }
        renderChips()
    }

    private fun renderChips() {
        if (!::suggestionContainer.isInitialized) return
        val count = stripWords.size.coerceAtMost(maxChips())
        if (toolPage == ToolPage.OFF && count > 0 && count == chipsInStrip) {
            // Same number of chips: update them in place, which spares a layout pass of the keyboard.
            renderSuggestionChips(inPlace = true)
        } else {
            suggestionContainer.removeAllViews()
            if (toolPage != ToolPage.OFF) {
                renderTools()
            } else {
                renderSuggestionChips(inPlace = false)
            }
            chipsInStrip = if (toolPage == ToolPage.OFF && count > 0) count else -1
        }
        // The Space key says what it will type when it is about to apply a correction.
        refreshSpaceLabel()
    }

    /** Pooled chips now in the strip and nothing else, or -1. */
    private var chipsInStrip = -1

    private fun maxChips() = when (stripMode) {
        StripMode.PUNCTUATION, StripMode.ALTERNATES -> 7
        else -> 4
    }

    private fun renderSuggestionChips(inPlace: Boolean) {
        val maxChips = maxChips()
        val highlighted = when (stripMode) {
            StripMode.WORDS -> autoIndex // what Space will apply
            StripMode.SWIPE -> activeChipIndex // what Space will commit
            else -> -1
        }
        stripWords.take(maxChips).forEachIndexed { index, word ->
            val chip = (if (inPlace) chipPool[index] else pooledChip(index)).apply {
                text = when (index) {
                    highlighted -> "›$word"
                    rawIndex -> "\"$word\""
                    else -> word
                }
                if (index == highlighted) {
                    setTextColor(getColor(R.color.kb_accent))
                    typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                } else {
                    setTextColor(getColor(R.color.kb_text))
                    typeface = Typeface.DEFAULT
                }
                setOnClickListener { onChipTapped(index) }
            }
            if (!inPlace) addToStrip(chip)
        }
        if (stripWords.isEmpty()) {
            for (v in inlineAutofillViews) {
                (v.parent as? ViewGroup)?.removeView(v)
                suggestionContainer.addView(v)
            }
        }
    }

    // --- Haptics ---

    private fun tap(view: View) {
        if (haptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    // --- Hints and long-press alternatives ---

    /** French accents for the letter; none in English. */
    private fun alternatesFor(c: Char): String =
        if (isFrench) KeyLayouts.ACCENTS_FR[c.lowercaseChar()] ?: "" else ""

    private fun scheduleLongPress(typed: Char, alternates: String) {
        cancelLongPress()
        val r = Runnable {
            pendingLongPress = null
            showAlternates(typed, alternates)
        }
        pendingLongPress = r
        longPressHandler.postDelayed(r, TuningConfig.LONG_PRESS_MS)
    }

    /** Long-press result: the strip offers the key's accents to replace the letter just typed. */
    private fun showAlternates(typed: Char, alternates: String) {
        if (composingWord.isEmpty() || composingWord.last() != typed) return
        val upper = typed.isUpperCase()
        val options = alternates.map { if (upper) it.uppercaseChar().toString() else it.toString() }
        if (haptics) rootView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        logger.log("long_press") { put("key", typed.toString()) }
        showSuggestions(options, StripMode.ALTERNATES)
    }

    private fun cancelLongPress() {
        pendingLongPress?.let { longPressHandler.removeCallbacks(it) }
        pendingLongPress = null
    }

    private fun switchLanguage() {
        commitActiveComposing("lang_switch")
        setFrench(!isFrench)
        logger.log("lang") { put("lang", if (isFrench) "fr" else "en") }
    }

    /** Usage log on or off. The grey dot under EN/FR shows it is on. */
    private fun toggleLog() {
        val on = !logger.enabledInSettings
        if (!on) logger.log("log_off")
        logger.setEnabled(on)
        if (on) logger.log("log_on")
        updateLangLabel()
        android.widget.Toast.makeText(this, if (on) "Usage log on" else "Usage log off", android.widget.Toast.LENGTH_SHORT).show()
    }

    // --- Hold, then swipe: a key held still shows its menu in the strip; the swipe picks ---

    /** Shows [choices] as bubbles around the finger at ([x], [y]) in [key]'s coordinates. */
    private fun showHoldBubbles(key: View, x: Float, y: Float, choices: Map<Char, String>) {
        if (haptics) rootView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        val bubbles = holdBubbles ?: return
        val keyAt = IntArray(2)
        val overlayAt = IntArray(2)
        key.getLocationInWindow(keyAt)
        bubbles.getLocationInWindow(overlayAt)
        bubbles.show(keyAt[0] - overlayAt[0] + x, keyAt[1] - overlayAt[1] + y, choices)
    }

    /** Direction of a slide (dx, dy) longer than [min]: 'u' up, 'r' right, 'd' down, 'l' left; null if shorter. */
    private fun direction4(dx: Float, dy: Float, min: Float): Char? {
        if (kotlin.math.hypot(dx, dy) < min) return null
        return if (kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
            if (dx > 0) 'r' else 'l'
        } else {
            if (dy > 0) 'd' else 'u'
        }
    }

    /** Direction of a slide longer than [min] for a key at the left edge: 'u' up (or up-left), 'e' up-right, 'r' right; null otherwise. */
    private fun directionUpRight(dx: Float, dy: Float, min: Float): Char? {
        if (kotlin.math.hypot(dx, dy) < min) return null
        val angle = Math.toDegrees(kotlin.math.atan2(-dy.toDouble(), dx.toDouble()))
        return when {
            angle >= 67.5 && angle < 180 -> 'u'
            angle >= 22.5 && angle < 67.5 -> 'e'
            angle >= -30 && angle < 22.5 -> 'r'
            else -> null
        }
    }

    /**
     * A key with a menu: a tap calls [onTap]; held still ([TuningConfig.LONG_PRESS_MS]), bubbles
     * show [choices] round the finger and the slide's direction ([direction]) is picked on
     * release ([onPick], null when released without a slide). With [flicks], a quick slide
     * without holding picks too.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun attachHoldMenu(
        btn: View,
        choices: () -> Map<Char, String>,
        direction: (Float, Float, Float) -> Char?,
        flicks: Boolean,
        onTap: (View) -> Unit,
        onPick: (View, Char?) -> Unit
    ) {
        val min = SPACE_SLIDE_SLOP_DP * resources.displayMetrics.density
        var downX = 0f
        var downY = 0f
        var held = false
        val hold = Runnable {
            held = true
            showHoldBubbles(btn, downX, downY, choices())
        }
        btn.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    downX = event.x
                    downY = event.y
                    held = false
                    tap(view)
                    longPressHandler.postDelayed(hold, TuningConfig.LONG_PRESS_MS)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dir = direction(event.x - downX, event.y - downY, min)
                    if (held) {
                        holdBubbles?.point(dir?.takeIf { it in choices() })
                    } else if (dir != null) {
                        longPressHandler.removeCallbacks(hold)
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    longPressHandler.removeCallbacks(hold)
                    val up = event.actionMasked == MotionEvent.ACTION_UP
                    val dir = direction(event.x - downX, event.y - downY, min)
                    if (held) {
                        held = false
                        holdBubbles?.hide()
                        if (up) onPick(view, dir)
                    } else if (up && dir == null) {
                        onTap(view)
                    } else if (up && flicks) {
                        onPick(view, dir)
                    }
                }
            }
            true
        }
    }

    /**
     * Comma and period: a tap types the mark; a flick (or a hold, then a slide) types the one
     * printed on that side of the key.
     */
    private fun attachPunctuationKey(btn: KeyButton, mark: String, sides: Map<Char, String>) {
        btn.edgeHints = sides
        attachHoldMenu(
            btn,
            choices = { sides },
            direction = ::direction4,
            flicks = true,
            onTap = { commitPunctuation(mark) },
            onPick = { v, dir ->
                val typed = dir?.let { sides[it] } ?: return@attachHoldMenu
                tap(v)
                logger.log("punct_flick") { put("key", mark); put("typed", typed) }
                // An apostrophe or a hyphen inside a word belongs to the word ("aujourd'hui", "peut-être").
                if ((typed == "'" || typed == "-") && composingWord.isNotEmpty()) {
                    onQwertyCharTouch(typed[0], Float.NaN, Float.NaN)
                } else {
                    commitPunctuation(typed)
                }
            }
        )
    }

    /**
     * The mirabelle key: a tap opens the symbols (or goes back to letters); held, bubbles offer
     * ↑ emoji, ↗ clipboard history and → usage log on/off. Released without a slide, it opens
     * the emoji.
     */
    private fun attachSymbolsKey(btn: KeyButton) {
        attachHoldMenu(
            btn,
            choices = {
                mapOf('u' to "☺", 'e' to "clip", 'r' to (if (logger.enabledInSettings) "log off" else "log on"))
            },
            direction = ::directionUpRight,
            flicks = false,
            onTap = { toggleSymbols() },
            onPick = { _, dir ->
                when (dir) {
                    null, 'u' -> {
                        commitActiveComposing("emoji")
                        showEmojiPanel(true)
                    }
                    'e' -> {
                        commitActiveComposing("clipboard")
                        logger.log("edit") { put("action", "clipboard") }
                        showClipboardHistory()
                    }
                    'r' -> toggleLog()
                }
            }
        )
    }

    // --- Cursor keys ---

    /** True while a gesture (trackpad, Backspace slide) moves the cursor: those moves are not the user's. */
    private var cursorGesture = false

    private fun sendArrow(keyCode: Int, select: Boolean) {
        val ic = currentInputConnection ?: return
        val meta = if (select) KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON else 0
        val now = android.os.SystemClock.uptimeMillis()
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0, meta))
        ic.sendKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0, meta))
    }

    /**
     * Space: a tap types a space when the finger lifts (wherever it lifts, so a thumb that
     * drifts still counts). A slide left or right moves the cursor one character per step and
     * types nothing (Space shows ◂ ▸). A slide up switches EN/FR (the other language is printed
     * at the top of Space). Held still, the keyboard becomes a trackpad: the keys fade, moving
     * the finger moves the cursor in two directions (lines up and down), and a pause, then a
     * move, selects. A held Space types nothing.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun attachSpace(btn: KeyButton) {
        val density = resources.displayMetrics.density
        val slop = SPACE_SLIDE_SLOP_DP * density
        val step = SPACE_SLIDE_STEP_DP * density
        val lineStep = TRACKPAD_LINE_DP * density
        var downX = 0f
        var downY = 0f
        var sliding = false
        var moved = 0
        var pad = false
        var selecting = false
        var padX = 0f
        var padY = 0f
        var lastX = 0f
        var lastY = 0f
        var padMoves = 0
        val select = Runnable {
            if (pad && !selecting && padMoves > 0) {
                selecting = true
                holdBubbles?.showPad("select")
                if (haptics) rootView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        }
        val hold = Runnable {
            pad = true
            selecting = false
            padMoves = 0
            padX = lastX
            padY = lastY
            spaceJustTyped = false
            chipSpaceText = null
            commitActiveComposing("trackpad")
            clearSuggestions()
            cursorGesture = true
            holdBubbles?.showPad("trackpad")
            if (haptics) rootView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        }
        btn.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    downX = event.x
                    downY = event.y
                    lastX = event.x
                    lastY = event.y
                    sliding = false
                    pad = false
                    moved = 0
                    tap(view)
                    longPressHandler.postDelayed(hold, TuningConfig.LONG_PRESS_MS)
                }
                MotionEvent.ACTION_MOVE -> {
                    lastX = event.x
                    lastY = event.y
                    if (pad) {
                        // Trackpad: one character per step sideways, one line per step up or down.
                        val sx = ((event.x - padX) / step).toInt()
                        val sy = ((event.y - padY) / lineStep).toInt()
                        repeat(kotlin.math.abs(sx)) {
                            sendArrow(if (sx > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT, selecting)
                        }
                        repeat(kotlin.math.abs(sy)) {
                            sendArrow(if (sy > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP, selecting)
                        }
                        padX += sx * step
                        padY += sy * lineStep
                        val stepped = sx != 0 || sy != 0
                        if (stepped) {
                            padMoves++
                            // A pause after moving turns selection on.
                            longPressHandler.removeCallbacks(select)
                            if (!selecting) longPressHandler.postDelayed(select, TRACKPAD_SELECT_PAUSE_MS)
                        }
                        return@setOnTouchListener true
                    }
                    val dx = event.x - downX
                    if (kotlin.math.hypot(dx, event.y - downY) > slop) longPressHandler.removeCallbacks(hold)
                    if (!sliding && kotlin.math.abs(dx) > slop && kotlin.math.abs(dx) >= kotlin.math.abs(event.y - downY)) {
                        sliding = true
                        spaceJustTyped = false
                        chipSpaceText = null
                        commitActiveComposing("cursor")
                        clearSuggestions()
                    }
                    if (sliding) {
                        val target = ((kotlin.math.abs(dx) - slop) / step).toInt() * (if (dx < 0) -1 else 1) +
                            (if (dx < 0) -1 else 1)
                        while (moved != target) {
                            val right = target > moved
                            sendDownUpKeyEvents(if (right) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT)
                            moved += if (right) 1 else -1
                            tap(view)
                        }
                    }
                }
                MotionEvent.ACTION_UP -> {
                    view.isPressed = false
                    longPressHandler.removeCallbacks(hold)
                    longPressHandler.removeCallbacks(select)
                    val dy = event.y - downY
                    if (pad) {
                        pad = false
                        cursorGesture = false
                        holdBubbles?.hidePad()
                        logger.log("trackpad") { put("moves", padMoves); put("select", selecting) }
                    } else if (sliding) {
                        logger.log("space_slide") { put("chars", moved) }
                    } else if (dy < -slop && kotlin.math.abs(dy) > kotlin.math.abs(event.x - downX)) {
                        switchLanguage()
                    } else if (kotlin.math.hypot(event.x - downX, dy) <= slop) {
                        // A thumb that bounces on Space (presses ~0.1 s apart, nothing typed between) types one space.
                        val now = android.os.SystemClock.uptimeMillis()
                        val bounce = now - lastSpacePress < SPACE_BOUNCE_MS && composingWord.isEmpty() && spaceJustTyped
                        lastSpacePress = now
                        logger.log("space_key") {
                            put("x", (downX / view.width.coerceAtLeast(1)).toDouble())
                            // Height in the key (0 = top): a press near the top may be a letter that missed.
                            put("y", (downY / view.height.coerceAtLeast(1)).toDouble())
                            put("bounce", bounce)
                        }
                        if (!bounce) handleSpace()
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false
                    longPressHandler.removeCallbacks(hold)
                    longPressHandler.removeCallbacks(select)
                    if (pad) holdBubbles?.hidePad()
                    pad = false
                    cursorGesture = false
                }
            }
            true
        }
    }

    // --- Clipboard history, shown in the strip ---

    private fun setToolPage(page: ToolPage, render: Boolean = true) {
        toolPage = page
        if (!::btnSpace.isInitialized) return
        if (render && page == ToolPage.OFF && stripMode == StripMode.NONE) {
            clearSuggestions() // next words come back
        } else if (render) {
            renderChips()
        }
    }

    /** Adds [view] to the strip, with a thin divider before it unless it is the first. */
    /** Chips and separators are made once and reused: building styled views on each keystroke was slow. */
    private val chipPool = ArrayList<Button>()
    private val separatorPool = ArrayList<View>()
    private var separatorsUsed = 0

    private fun pooledChip(index: Int): Button {
        while (chipPool.size <= index) {
            chipPool += Button(this, null, 0, R.style.TopBarButton).apply {
                isAllCaps = false
                minWidth = 0
                minimumWidth = 0
                setPadding(4, 0, 4, 0)
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            }
        }
        return chipPool[index].also { (it.parent as? ViewGroup)?.removeView(it) }
    }

    private fun addToStrip(view: View) {
        if (suggestionContainer.childCount == 0) separatorsUsed = 0
        if (suggestionContainer.childCount > 0) {
            val density = resources.displayMetrics.density
            if (separatorPool.size <= separatorsUsed) {
                separatorPool += View(this).apply {
                    setBackgroundColor(getColor(R.color.kb_outline))
                    layoutParams = LinearLayout.LayoutParams((1 * density).toInt().coerceAtLeast(1), (20 * density).toInt())
                }
            }
            val sep = separatorPool[separatorsUsed++]
            (sep.parent as? ViewGroup)?.removeView(sep)
            suggestionContainer.addView(sep)
        }
        suggestionContainer.addView(view)
    }

    private fun stripButton(label: String, color: Int, onClick: (View) -> Unit) =
        Button(this, null, 0, R.style.TopBarButton).apply {
            text = label
            isAllCaps = false
            minWidth = 0
            minimumWidth = 0
            setPadding(2, 0, 2, 0)
            textSize = 14f
            typeface = Typeface.DEFAULT
            setTextColor(getColor(color))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            setOnClickListener(onClick)
        }

    /** The clipboard history (Shift held, slid down-right). */
    private fun renderTools() {
        // "‹" closes it; a clip pastes it and closes it too.
        addToStrip(
            stripButton("‹", R.color.kb_subtext) { v -> tap(v); setToolPage(ToolPage.OFF) }.apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 0.5f)
            }
        )
        if (clipShown.isEmpty()) {
            addToStrip(
                stripButton("(clipboard empty)", R.color.kb_subtext) {}.apply {
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 4f)
                }
            )
            return
        }
        clipShown.take(4).forEachIndexed { index, full ->
            val oneLine = full.replace('\n', ' ')
            val label = if (oneLine.length > 12) oneLine.take(11) + "…" else oneLine
            addToStrip(
                stripButton(label, R.color.kb_text) { v ->
                    tap(v)
                    commitActiveComposing("paste")
                    suppressReopenOnce = true
                    currentInputConnection?.commitText(full, 1)
                    logger.log("edit") { put("action", "clip_paste") }
                    setToolPage(ToolPage.OFF)
                }
            )
        }
    }

    private fun showClipboardHistory() {
        clipShown = clipHistory.current()
        setToolPage(ToolPage.CLIPS)
    }

    // --- Password manager inline autofill (Android 11+), e.g. Bitwarden ---

    @TargetApi(Build.VERSION_CODES.R)
    override fun onCreateInlineSuggestionsRequest(uiExtras: Bundle): InlineSuggestionsRequest? {
        val density = resources.displayMetrics.density
        val height = (36 * density).toInt()
        val style = InlineSuggestionUi.newStyleBuilder().build()
        val styles = UiVersions.newStylesBuilder().addStyle(style).build()
        val spec = InlinePresentationSpec.Builder(
            Size((60 * density).toInt(), height),
            Size((260 * density).toInt(), height)
        ).setStyle(styles).build()
        return InlineSuggestionsRequest.Builder(listOf(spec))
            .setMaxSuggestionCount(4)
            .build()
    }

    @TargetApi(Build.VERSION_CODES.R)
    override fun onInlineSuggestionsResponse(response: InlineSuggestionsResponse): Boolean {
        inlineAutofillViews.clear()
        val suggestions = response.inlineSuggestions
        if (suggestions.isEmpty()) {
            renderChips()
            return true
        }
        val height = (36 * resources.displayMetrics.density).toInt()
        for (suggestion in suggestions) {
            suggestion.inflate(this, Size(ViewGroup.LayoutParams.WRAP_CONTENT, height), mainExecutor) { view ->
                if (view != null) {
                    inlineAutofillViews.add(view)
                    renderChips()
                }
            }
        }
        return true
    }

    companion object {
        const val KEY_SPACE_ACCEPTS = "space_accepts_correction"
        const val KEY_NEXT_WORDS = "next_words"
        private const val CONTEXT_CHARS = 160
        private const val CHIP_SPACE_CHARS = 40
        const val KEY_HAPTICS = "haptics"
        const val KEY_EMOJI_RECENTS = "emoji_recents"
        const val EMOJI_RECENTS = 32

        /** Length in chars of the last user-perceived character of [text] (1 for plain text). */
        fun lastGraphemeLength(text: String): Int {
            if (text.isEmpty()) return 1
            val it = android.icu.text.BreakIterator.getCharacterInstance()
            it.setText(text)
            val end = text.length
            val start = it.preceding(end)
            return if (start == android.icu.text.BreakIterator.DONE) 1 else (end - start).coerceAtLeast(1)
        }
        const val KEY_NEXT_LETTERS = "next_letters"

        /** Punctuation that takes the place of the space Space just added. */
        private val NO_SPACE_BEFORE = setOf(".", ",", ")", "…")
        private val ACCEPT_ON_PUNCT = setOf(".", ",", "?", "!", ":", ";", ")", "…")
        private val NO_SPACE_BEFORE_EN = setOf("?", "!", ":", ";")

        /** Keys drawn darker than letters. */
        private val MOD_KEYS = setOf("⇧", "⌫", "#+=", "123", "ABC")

        /** Next-letter tint: how many shades, the strongest blend towards the accent, the least probability shown. */
        private const val TINT_LEVELS = 5
        const val KEY_GAP_X = 3
        const val KEY_GAP_Y = 4
        private const val SPACE_BOUNCE_MS = 150L
        private const val SPACE_SLIDE_SLOP_DP = 14f
        private const val SPACE_SLIDE_STEP_DP = 9f

        /** Comma and period flicks: direction -> mark, printed on that side of the key. */
        private val COMMA_FLICKS = mapOf('u' to "'", 'r' to "-", 'l' to ";", 'd' to "\"")
        private val PERIOD_FLICKS = mapOf('u' to "?", 'r' to "!", 'l' to "…", 'd' to ":")

        /** Trackpad: finger travel per line up or down, and the pause that starts a selection. */
        private const val TRACKPAD_LINE_DP = 28f
        private const val TRACKPAD_SELECT_PAUSE_MS = 400L
        private const val BACKSPACE_SWIPE_STEP_DP = 24f
        private const val BACKSPACE_SWIPE_CHARS = 400
        private const val MAX_TINT = 0.4f
        private const val MIN_TINT_PROBABILITY = 0.08
    }

    override fun onDestroy() {
        stopBackspaceRepeat()
        cancelLongPress()
        clipHistory.stop()
        engineExecutor.shutdownNow()
        serviceScope.cancel()
        super.onDestroy()
    }
}
