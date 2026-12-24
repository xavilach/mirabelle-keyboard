package com.mirabelle.keyboard

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.Intent
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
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
import com.mirabelle.keyboard.engine.AccentRow
import com.mirabelle.keyboard.engine.AutoLanguage
import com.mirabelle.keyboard.engine.Commit
import com.mirabelle.keyboard.engine.ContextAccents
import com.mirabelle.keyboard.engine.DeterministicPredictor
import com.mirabelle.keyboard.engine.KeyGeometry
import com.mirabelle.keyboard.engine.KeyLayouts
import com.mirabelle.keyboard.engine.KeyPage
import com.mirabelle.keyboard.engine.KeyTint
import com.mirabelle.keyboard.engine.KeyTouch
import com.mirabelle.keyboard.engine.KeyboardSize
import com.mirabelle.keyboard.engine.KeypadKind
import com.mirabelle.keyboard.engine.Language
import com.mirabelle.keyboard.engine.LanguageRow
import com.mirabelle.keyboard.engine.LetterLayout
import com.mirabelle.keyboard.engine.NextWordModel
import com.mirabelle.keyboard.engine.PunctuationSpace
import com.mirabelle.keyboard.engine.Suggestions
import com.mirabelle.keyboard.engine.SwipeStart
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

    /** What the suggestion strip currently holds, which decides what a chip tap does. */
    private enum class StripMode { NONE, WORDS, SWIPE, SELECTION }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var dictionaryManager: DictionaryManager
    private val coordinateTracker = KeyCoordinateTracker()

    private var isFrench = false

    /** The language picked for the word typed last (W-20); with one language, that language. */
    private var lastWordFrench = false

    private lateinit var letterArea: SwipeFrameLayout
    private var fullKeyPage = KeyPage.LETTERS

    /** Dedicated numeric/phone/date keypad when the field asks for one, else null for the full keyboard (K-25). */
    private var keypadKind: KeypadKind? = null
    private var renderedKeypad: KeypadKind? = null

    /** Bottom-row key to the left of Space on the letter page (`@` email, `/` URL, else `,`) (K-25). */
    private var fieldBottomLeftKey = ","

    /** The page last used in a text field, where the next text field opens (K-5). */
    private var textPage = KeyPage.LETTERS
    private var shiftState = 1 // 0 = lower, 1 = shift once, 2 = caps lock

    /** Shift was turned off by hand in an all-capitals field, which then leaves it off (K-12). */
    private var shiftTurnedOff = false
    private var isSensitiveField = false

    /** A `TYPE_NULL` field: its text may not be readable, so keys are sent instead (P-5, K-11). */
    private var isRawField = false
    private var suppressSuggestions = false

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

    /** French accents from context (W-6), Settings → Typing (W-15). */
    @Volatile
    private var contextAccents = true

    /** A word-ending mark accepts the correction shown on Space (W-12), Settings → Typing (W-15). */
    private var punctAccepts = true
    private var haptics = true

    /** Auto language (K-16): each word goes to the dictionary of its own language. */
    private var autoLanguage = false
    private var showNextLetters = true

    /** Letter key buttons of the current page, for the next-letter highlight. */
    private val letterButtons = HashMap<Char, Button>()

    /** Tint level (0 = none) currently drawn on each letter key. */
    private var keyTints: Map<Char, Int> = emptyMap()
    private var shiftButton: KeyButton? = null

    /** Suggestions are computed here, off the main thread; results apply only if still current. */
    private lateinit var engineExecutor: java.util.concurrent.ExecutorService
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val engineGeneration = java.util.concurrent.atomic.AtomicInteger(0)
    private val hintsGeneration = java.util.concurrent.atomic.AtomicInteger(0)
    private var autofillGeneration = 0
    private val keyLoc = IntArray(2)
    private val overlayLoc = IntArray(2)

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

    /** Where the cursor stands after that space or fix, once the app reports it, or -1. */
    private var spaceCursor = -1

    /** A word the user reverted to; Space keeps it as typed. */
    private var revertedWord: String? = null

    /**
     * The word whose suggestions the strip shows (null until they arrive): a word committed as
     * typed with no correction shown counts towards learning it (W-16).
     */
    private var resultTyped: String? = null

    /** The word being typed was swiped: it is never learnt (W-16). */
    private var swipedWord = false

    /** Words may be learnt in this field (W-16): Learn words is on and the field allows it. */
    private var learnHere = false

    /** When the current field opened: tells different fields apart for the repeat rule (W-16). */
    private var fieldId = 0L

    private lateinit var rootView: View
    private lateinit var qwertyContainer: View
    private lateinit var numberPadContainer: LinearLayout
    private var numberPadEnterButton: KeyButton? = null
    private lateinit var btnSymbols: KeyButton
    private lateinit var btnComma: Button
    private lateinit var btnSpace: Button
    private lateinit var btnEnter: KeyButton
    private lateinit var suggestionContainer: LinearLayout
    private lateinit var row0: LinearLayout
    private lateinit var row1: LinearLayout
    private lateinit var row2: LinearLayout
    private lateinit var row3: LinearLayout

    private lateinit var logger: UsageLogger
    private val recordingListener: (Boolean) -> Unit = {
        mainHandler.post { if (::btnSymbols.isInitialized) updateSymbolsKey() }
    }

    /**
     * Autofill chips from a password manager (e.g. Bitwarden), shown when the strip is empty, by
     * their place in its answer: they are drawn in any order (P-3).
     */
    private val autofillViews = java.util.TreeMap<Int, View>()
    private lateinit var autofillScroll: View
    private lateinit var autofillContainer: LinearLayout

    override fun onCreate() {
        super.onCreate()
        engineExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "mirabelle-engine").apply { priority = Thread.NORM_PRIORITY + 1 }
        }
        logger = UsageLogger(this)
        UsageLogger.addRecordingListener(recordingListener)
        dictionaryManager = DictionaryManager(this)
        serviceScope.launch {
            dictionaryManager.preload()
            if (::btnSymbols.isInitialized) {
                if (composingWord.isNotEmpty()) refreshWordSuggestions() else syncWordAtCursor()
            }
        }
    }

    override fun onCreateInputView(): View {
        chipPool.clear()
        separatorPool.clear()
        rootView = layoutInflater.inflate(R.layout.keyboard_root, null)

        // Apply Android edge-to-edge system bar and display cutout insets.
        ViewCompat.setOnApplyWindowInsetsListener(rootView) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(bars.left, view.paddingTop, bars.right, bars.bottom)
            insets
        }

        qwertyContainer = rootView.findViewById(R.id.qwertyContainer)
        numberPadContainer = rootView.findViewById(R.id.numberPadContainer)
        renderedKeypad = null
        numberPadEnterButton = null
        btnSymbols = rootView.findViewById(R.id.btnSymbols)
        btnComma = rootView.findViewById(R.id.btnComma)
        btnSpace = rootView.findViewById(R.id.btnSpace)
        btnEnter = rootView.findViewById(R.id.btnEnter)
        btnEnter.hintColor = getColor(R.color.kb_on_accent)
        suggestionContainer = rootView.findViewById(R.id.suggestionContainer)
        autofillScroll = rootView.findViewById(R.id.autofillScroll)
        autofillContainer = rootView.findViewById(R.id.autofillContainer)
        chipsInStrip = -1
        row0 = rootView.findViewById(R.id.row0)
        row1 = rootView.findViewById(R.id.row1)
        row2 = rootView.findViewById(R.id.row2)
        row3 = rootView.findViewById(R.id.row3)
        insetBottomRow(rootView.findViewById(R.id.row4))

        letterArea = rootView.findViewById(R.id.letterArea)
        // Tap or swipe on the same keys: a slide that starts on a letter becomes a swipe.
        letterArea.canSwipe = { x, y -> canStartSwipe(x, y) }
        letterArea.startsSwipe = { dx, dy, x, y -> startsSwipe(dx, dy, x, y) }
        letterArea.onSwipeStart = { onSwipeStart() }
        letterArea.onSwipe = { points -> onSwipe(points) }

        attachSymbolsKey(btnSymbols)
        attachSpace(btnSpace)
        attachEnter(btnEnter)
        // Comma and period act when pressed, like letters: a thumb that slides off before
        // lifting does not lose the press.
        onPress(btnComma) { v -> tap(v); commitPunctuation(KeyLayouts.bottomLeftKey(fullKeyPage, fieldBottomLeftKey)) }
        onPress(rootView.findViewById(R.id.btnPeriod)) { v -> tap(v); commitPunctuation(".") }

        updateSymbolsKey()

        updateLangLabel()
        updateKeyboardMode()
        if (keypadKind != null) renderNumberPad() else renderQwertyRows()
        // A held letter's accent row is drawn over the keys (K-6).
        val frame = android.widget.FrameLayout(this)
        frame.addView(
            rootView,
            android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        val overlay = RowOverlay(this)
        frame.addView(
            overlay,
            android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        rowOverlay = overlay
        return frame
    }

    private var wasTypingGame = false
    private var rowOverlay: RowOverlay? = null

    /** The keys stay under the app in landscape too, never Android's full-screen editor (K-17). */
    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        cursorGesture = false
        closeAccentRow()
        if (!restarting) {
            stopBackspaceRepeat()
            cancelLongPress()
            shiftTurnedOff = false
        }
        resetComposingState()
        forgetSpace()
        reportedSelection = null

        val policy = FieldPolicy.of(packageName, info)
        // A text field opens on the last text page (K-5); a keypad field leaves that page intact (K-25).
        // The typing test opens each sentence on letters without overwriting the remembered page (K-23).
        if (!restarting) {
            if (keypadKind == null && !wasTypingGame) textPage = fullKeyPage
            keypadKind = policy.keypad
            wasTypingGame = policy.isTypingGame
            if (keypadKind == null) fullKeyPage = if (policy.isTypingGame) KeyPage.LETTERS else textPage
        } else {
            keypadKind = policy.keypad
            wasTypingGame = policy.isTypingGame
            if (policy.isTypingGame && keypadKind == null) fullKeyPage = KeyPage.LETTERS
        }
        fieldBottomLeftKey = policy.bottomLeftKey
        isSensitiveField = policy.isSensitive
        isRawField = policy.isRaw
        suppressSuggestions = policy.suppressSuggestions
        val incognito = policy.incognito
        val noSuggestions = policy.noSuggestions
        if (!restarting) fieldId = System.currentTimeMillis()
        val prefs = getSharedPreferences(UsageLogger.PREFS, MODE_PRIVATE)
        val config = ImePrefs.read(prefs)
        isFrench = config.isFrench
        lastWordFrench = isFrench
        autoLanguage = config.autoLanguage
        logger.beginField(allowed = policy.isTypingGame && !isSensitiveField && !incognito)
        fieldShown = true
        logger.log("field_start") {
            put("app", info?.packageName ?: "")
            put("inputType", Integer.toHexString(info?.inputType ?: 0))
            put("imeOptions", Integer.toHexString(info?.imeOptions ?: 0))
            put("lang", Language.of(isFrench, autoLanguage).name.lowercase())
            put("restarting", restarting)
        }

        spaceAccepts = config.spaceAccepts
        config.spaceRule?.let { dictionaryManager.spaceRule = it }
        contextAccents = config.contextAccents
        punctAccepts = config.punctAccepts
        haptics = config.haptics
        swipeTyping = config.swipeTyping
        dictionaryManager.series = config.series
        layoutEn = config.layoutEn
        layoutFr = config.layoutFr
        layoutBoth = config.layoutBoth
        numberRow = config.numberRow
        sizePercent = config.sizePercent
        if (::rootView.isInitialized) applyBodyHeight()
        revertedWord = null
        learnHere = config.learnWords && !isSensitiveField && !incognito && !noSuggestions
        // Settings may have changed the personal words (W-18).
        if (dictionaryManager.isLoaded) engineExecutor.execute { runCatching { dictionaryManager.refreshPersonal() } }

        showNextLetters = config.showNextLetters
        shiftState = 0
        updateAutoCaps(render = false)
        if (::btnSymbols.isInitialized) {
            updateSymbolsKey()
            val actionLabel = enterLabel(info)
            btnEnter.text = actionLabel
            updateLangLabel()
            updateKeyboardMode()
            if (keypadKind != null) {
                renderNumberPad()
                numberPadEnterButton?.text = actionLabel
            } else {
                renderQwertyRows()
                refreshShiftViews()
            }
            clearSuggestions()
            // Opening or reopening the keyboard with the cursor after, inside or selecting a word
            // restores suggestions (W-7), even when EditorInfo omits initialSelStart/End.
            // A Backspace still held does it on release.
            if (!repeating) syncWordAtCursor(info)
        }
    }

    private fun wantsAutoCaps(info: EditorInfo?): Boolean = TextHelpers.wantsAutoCaps(info)

    private fun enterLabel(info: EditorInfo?): String = TextHelpers.enterLabel(info, isFrench)

    /**
     * When the cursor leaves the active composing span, flushes composing state and restores
     * suggestions for the word at the new cursor or selection (W-7).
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
        reportedSelection = if (newSelStart < 0 || newSelEnd < 0) null else minOf(newSelStart, newSelEnd) to maxOf(newSelStart, newSelEnd)
        if (cursorGesture) return
        var dropped = false
        if (composingWord.isNotEmpty()) {
            val kept = if (candidatesEnd == -1) {
                keepDroppedWord(newSelStart, newSelEnd)
            } else {
                newSelStart == candidatesEnd && newSelEnd == candidatesEnd
            }
            if (!kept) {
                // A word whose span was already put back once is let go for good: reopening it
                // would ask an app that refuses spans again and again.
                dropped = restoredWord != composingWord.toString()
                currentInputConnection?.finishComposingText()
                resetComposingState()
                clearSuggestions()
            }
        }
        if (newSelStart < 0 || newSelEnd < 0) return
        val moved = newSelStart != oldSelStart || oldSelStart != oldSelEnd
        if (composingWord.isEmpty() && newSelStart == newSelEnd && moved) {
            // Recompute the capital from the real text before the cursor.
            updateAutoCaps()
            if (stripMode == StripMode.NONE) clearSuggestions()
        }
        if (composingWord.isNotEmpty()) return
        val resync = !suppressSuggestions && (moved || dropped || newSelStart != newSelEnd)
        if (!resync && !spaceRemembered()) return
        // While keys go fast, a report can be older than the text: its offsets point at the wrong
        // letters, and the report of the latest edit is still to come.
        val live = liveSelection()
        if (live != null && live != reportedSelection) return
        forgetSpaceIfMoved(newSelStart, newSelEnd, live != null)
        // A held Backspace reopens the word it stops at, once, on release.
        if (!resync || repeating) return
        if (newSelStart != newSelEnd) {
            suggestForSelection(minOf(newSelStart, newSelEnd), maxOf(newSelStart, newSelEnd))
        } else {
            // The cursor was moved (tap, Space slide): going back to or inside a word restores suggestions.
            if (stripMode == StripMode.SELECTION) clearSuggestions()
            syncWordAtCursor(newSelStart, newSelEnd)
        }
    }

    /** The selection the app reported last in this field, or null. */
    private var reportedSelection: Pair<Int, Int>? = null

    /** The composing word whose span was put back after the app dropped it (see [keepDroppedWord]). */
    private var restoredWord: String? = null

    /**
     * The app reports no composing span while a word is active (W-7). If the word still ends at the
     * cursor its span is put back, once per word as typed; false when the word is to be let go.
     */
    private fun keepDroppedWord(selStart: Int, selEnd: Int): Boolean {
        val word = composingWord.toString()
        if (word == restoredWord) return false
        val ic = currentInputConnection ?: return false
        val live = liveSelection()
        // The app says nothing about its cursor at all: there is nothing to check.
        if (live == null && selStart < 0) return true
        val (start, end) = live ?: (selStart to selEnd)
        if (start != end || start < word.length) return false
        if (ic.getTextBeforeCursor(word.length, 0)?.toString() != word) return false
        // An app that does not tell where its cursor is now may be reporting an older one: a span
        // set from it could cover other letters.
        if (live != null) {
            restoredWord = word
            ic.setComposingRegion(start - word.length, start)
        }
        return true
    }

    /** Space, a chip or a mark left something that only holds while the cursor stays there. */
    private fun spaceRemembered() = spaceJustTyped || chipSpaceText != null || lastAutoAccept != null

    private fun forgetSpace() {
        spaceJustTyped = false
        chipSpaceText = null
        lastAutoAccept = null
        spaceCursor = -1
    }

    /**
     * The first report after Space, a chip or a mark says where the cursor stands ([exact]: checked
     * against the text); once it is anywhere else, that space or fix is no longer the last thing
     * typed (W-4, W-12).
     */
    private fun forgetSpaceIfMoved(selStart: Int, selEnd: Int, exact: Boolean) {
        if (!spaceRemembered()) return
        if (selStart == selEnd) {
            if (selStart == spaceCursor) return
            val typed = chipSpaceText ?: lastAutoAccept?.committed ?: " "
            if (spaceCursor < 0 && currentInputConnection?.getTextBeforeCursor(typed.length, 0)?.toString() == typed) {
                if (exact) spaceCursor = selStart
                return
            }
        }
        forgetSpace()
    }

    // --- Going back into a word turns correction back on ---

    /** The (start, end) selection offsets in the app's text right now, or null if it does not tell. */
    private fun liveSelection(): Pair<Int, Int>? {
        val extracted = currentInputConnection?.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
        if (extracted == null || extracted.selectionStart < 0 || extracted.selectionEnd < 0) return null
        val a = extracted.startOffset + extracted.selectionStart
        val b = extracted.startOffset + extracted.selectionEnd
        return minOf(a, b) to maxOf(a, b)
    }

    /** Current (start, end) selection offsets: from the app's text, else as last reported, else as [info] opened. */
    private fun currentSelection(info: EditorInfo? = currentInputEditorInfo): Pair<Int, Int>? {
        (liveSelection() ?: reportedSelection)?.let { return it }
        val s = info?.initialSelStart ?: -1
        val e = info?.initialSelEnd ?: -1
        return if (s >= 0 && e >= 0) minOf(s, e) to maxOf(s, e) else null
    }

    /** Reopens or suggests for whatever word sits at the current cursor or selection (W-7). */
    private fun syncWordAtCursor(info: EditorInfo? = currentInputEditorInfo) {
        if (suppressSuggestions || composingWord.isNotEmpty()) return
        val (start, end) = currentSelection(info) ?: return
        syncWordAtCursor(start, end)
    }

    private fun syncWordAtCursor(selStart: Int, selEnd: Int) {
        if (suppressSuggestions || composingWord.isNotEmpty()) return
        if (selStart != selEnd) {
            suggestForSelection(minOf(selStart, selEnd), maxOf(selStart, selEnd))
            return
        }
        if (selStart > 0) {
            reopenWordBeforeCursor(selStart)
            if (composingWord.isEmpty()) suggestForWordAroundCursor(selStart)
            if (composingWord.isNotEmpty()) releaseShift()
        }
    }

    /**
     * Called whenever the cursor moves or typing resumes with nothing being composed: after
     * Backspace, a tap in the text, Space slide, keyboard reopen or returning from another page.
     * If the cursor sits right after a word (no letter after it), make that word the active
     * composing word again so suggestions and Space-correction apply to it.
     */
    private fun reopenWordBeforeCursor(cursor: Int, refresh: Boolean = true) {
        if (suppressSuggestions || composingWord.isNotEmpty() || cursor <= 0) return
        val ic = currentInputConnection ?: return
        val after = ic.getTextAfterCursor(1, 0)?.toString() ?: ""
        val before = ic.getTextBeforeCursor(48, 0)?.toString() ?: return
        val word = TextHelpers.wordBeforeCursor(before, after, cursor) ?: return
        ic.setComposingRegion(cursor - word.length, cursor)
        composingWord.append(word)
        touchHistory.clear()
        // Not typed just now: no tap positions, the engine uses the key centres.
        for (c in word) touchHistory.add(KeyTouch(Float.NaN, Float.NaN, c))
        logger.log("reopen") { put("word", word) }
        if (refresh) refreshWordSuggestions()
    }

    /** Text range of the word the cursor sits inside, while its suggestions are shown. */
    private var selectionWordRange: IntRange? = null

    /**
     * The cursor sits inside a word (letters on both sides): suggest for the whole word;
     * tapping a suggestion replaces the whole word. Typing there types plainly.
     */
    private fun suggestForWordAroundCursor(cursor: Int) {
        selectionWordRange = null
        if (cursor <= 0) return
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(CONTEXT_CHARS + 48, 0)?.toString() ?: return
        val after = ic.getTextAfterCursor(48, 0)?.toString() ?: return
        val (word, range) = TextHelpers.wordAroundCursor(before, after, cursor) ?: return
        suggestSelectionAsync(word, range, before.dropLast(cursor - range.first), "inword_suggest")
    }

    private fun letterAfterCursor(): Boolean =
        currentInputConnection?.getTextAfterCursor(1, 0)?.firstOrNull()?.isLetter() == true

    private fun isWordChar(c: Char) = TextHelpers.isWordChar(c)

    /** A selected word gets suggestions; tapping one replaces the selection (or just the trimmed word). */
    private fun suggestForSelection(selStart: Int = -1, selEnd: Int = -1) {
        selectionWordRange = null
        val raw = currentInputConnection?.getSelectedText(0)?.toString() ?: return
        val parsed = TextHelpers.trimSelectedWord(raw, selStart, selEnd)
        if (parsed == null) {
            if (stripMode == StripMode.SELECTION) clearSuggestions()
            return
        }
        val (word, range) = parsed
        // What was trimmed off the front of the selection stands before the word too.
        val lead = if (range != null) raw.take(range.first - selStart) else ""
        val before = currentInputConnection?.getTextBeforeCursor(CONTEXT_CHARS, 0)?.toString().orEmpty() + lead
        suggestSelectionAsync(word, range, before, "selection_suggest")
    }

    /** Suggests for [word], already in the text; [textBefore] is what stands before it (L-5, N-1). */
    private fun suggestSelectionAsync(word: String, range: IntRange?, textBefore: String, event: String) {
        val generation = engineGeneration.incrementAndGet()
        val centers = coordinateTracker.unitCenters() ?: KeyGeometry.centers(letterLayout())
        val before = textBefore.takeLast(CONTEXT_CHARS)
        val previous = NextWordModel.contextOf(before, complete = before.length < CONTEXT_CHARS)
        val auto = autoLanguage
        val french = isFrench
        engineExecutor.execute {
            if (generation != engineGeneration.get()) return@execute
            val suggestions = runCatching {
                if (auto) {
                    val recent = AutoLanguage.recentWords(before)
                    val earlier = AutoLanguage.earlierWords(before)
                    dictionaryManager.auto.suggest(word, emptyList(), centers, recent, previous, french, earlier).suggestions
                } else {
                    dictionaryManager.predictor(french).suggest(word, emptyList(), centers, elision = french, previous = previous)
                }
            }.getOrNull() ?: return@execute
            val results = suggestions.words.filter { it != word }
            mainHandler.post {
                if (generation != engineGeneration.get() || composingWord.isNotEmpty()) return@post
                logger.log(event) { put("word", word); put("words", JSONArray(results)) }
                if (results.isEmpty()) {
                    if (stripMode == StripMode.SELECTION) clearSuggestions()
                    return@post
                }
                showSuggestions(results, StripMode.SELECTION)
                selectionWordRange = range
            }
        }
    }

    /** Settings: swipe typing (K-2). */
    private var swipeTyping = true

    /** Each language's layout, picked in Settings (K-19) and read when a field starts. */
    private var layoutEn = LetterLayout.QWERTY
    private var layoutFr = LetterLayout.AZERTY
    private var layoutBoth = LetterLayout.QWERTY

    /** Settings: the number row above the letters (K-20) and the keyboard's size (K-21). */
    private var numberRow = false
    private var sizePercent = KeyboardSize.DEFAULT_PERCENT

    /** Letter rows: the layout picked in Settings, by default AZERTY for French and QWERTY for English. */
    /** Each language's layout (and a dedicated layout for both languages, K-19). */
    private fun currentLayout() = when {
        autoLanguage -> layoutBoth
        isFrench -> layoutFr
        else -> layoutEn
    }

    private fun letterLayout() = KeyLayouts.letters(currentLayout())

    /** The body's height from the size and number-row settings; fixed while typing (K-3). */
    private fun applyBodyHeight() {
        val body = rootView.findViewById<View>(R.id.keyboardBody) ?: return
        val height = KeyboardSize.bodyHeight(
            resources.getDimension(R.dimen.kb_body_height),
            sizePercent,
            numberRow && keypadKind == null
        ).toInt()
        if (body.layoutParams.height != height) {
            body.layoutParams.height = height
            body.requestLayout()
        }
    }

    /** Shows only the dedicated keypad for number/phone/date fields (K-25), else the full keyboard. */
    private fun updateKeyboardMode() {
        val showPad = keypadKind != null
        qwertyContainer.visibility = if (showPad) View.GONE else View.VISIBLE
        numberPadContainer.visibility = if (showPad) View.VISIBLE else View.GONE
        if (showPad) {
            coordinateTracker.clear()
            letterButtons.clear()
            keyAlternates.clear()
            shiftButton = null
            keyTints = emptyMap()
        }
    }

    /** Builds the dedicated keypad (K-25) when its kind changes. */
    @SuppressLint("ClickableViewAccessibility")
    private fun renderNumberPad() {
        val kind = keypadKind ?: return
        if (kind == renderedKeypad && numberPadContainer.childCount > 0) return
        renderedKeypad = kind
        val pad = KeyLayouts.keypad(kind)
        numberPadContainer.removeAllViews()
        numberPadEnterButton = null

        val grid = LinearLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 3f)
            orientation = LinearLayout.VERTICAL
        }
        for (keys in pad.rows) {
            val rowLayout = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER
            }
            val weights = KeyLayouts.numberPadWeights(keys)
            keys.forEachIndexed { i, rawKey ->
                rowLayout.addView(
                    buildNumberPadKey(rawKey, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, weights[i]))
                )
            }
            grid.addView(rowLayout)
        }
        numberPadContainer.addView(grid)

        if (pad.sideKeys.isNotEmpty()) {
            val side = LinearLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                orientation = LinearLayout.VERTICAL
            }
            for (rawKey in pad.sideKeys) {
                side.addView(
                    buildNumberPadKey(rawKey, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
                )
            }
            numberPadContainer.addView(side)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildNumberPadKey(rawKey: String, params: LinearLayout.LayoutParams): KeyButton {
        val btn = KeyButton(this, null, 0, R.style.QwertyKey).apply {
            insetX = KEY_GAP_X
            insetY = KEY_GAP_Y
            layoutParams = params
        }
        when (rawKey) {
            "⌫" -> {
                btn.background = insetKey(getDrawable(R.drawable.key_mod_bg)!!)
                btn.text = rawKey
                btn.textSize = 26f
                attachNumberPadBackspace(btn)
            }
            "↵" -> {
                btn.background = insetKey(getDrawable(R.drawable.key_enter_bg)!!)
                btn.setTextColor(getColor(R.color.kb_on_accent))
                btn.textSize = 18f
                btn.setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                btn.text = rawKey
                numberPadEnterButton = btn
                attachNumberPadEnter(btn)
            }
            else -> {
                val bgRes = if (rawKey[0].isDigit()) R.drawable.key_bg else R.drawable.key_mod_bg
                btn.background = insetKey(getDrawable(bgRes)!!)
                btn.text = rawKey
                btn.textSize = if (rawKey[0].isDigit()) 26f else 24f
                onPress(btn) { view ->
                    tap(view)
                    commitNumberPadChar(if (rawKey == "␣") " " else rawKey)
                }
            }
        }
        return btn
    }

    private fun commitNumberPadChar(ch: String) {
        forgetSpace()
        currentInputConnection?.commitText(ch, 1)
    }

    private fun attachNumberPadBackspace(btn: Button) {
        KeyboardGestures.attachBackspace(
            btn = btn,
            density = resources.displayMetrics.density,
            stepDp = BACKSPACE_SWIPE_STEP_DP,
            onTap = ::tap,
            onDown = ::startBackspaceRepeat,
            onStopRepeat = ::releaseBackspace,
            onSwipeStart = { null },
            onSwipeSelect = {},
            onSwipeEnd = {}
        )
    }

    private fun attachNumberPadEnter(btn: Button) {
        KeyboardGestures.attachEnter(
            btn = btn,
            handler = longPressHandler,
            onTap = ::tap,
            onHoldStart = { false },
            onMove = { _, _, _ -> },
            onHoldEnd = {},
            onReleaseTap = ::handleEnter
        )
    }

    /** The digits above the letters, on the letter page only (K-20). */
    private fun renderNumberRow() {
        val show = numberRow && fullKeyPage == KeyPage.LETTERS
        row0.visibility = if (show) View.VISIBLE else View.GONE
        if (!show || row0.childCount > 0) return
        for (digit in KeyLayouts.NUMBER_ROW) {
            val btn = KeyButton(this, null, 0, R.style.QwertyKey).apply {
                insetX = KEY_GAP_X
                insetY = KEY_GAP_Y
                text = digit
                background = keyBackground(0)
            }
            btn.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
            onPress(btn) { view ->
                tap(view)
                logger.log("key") { put("key", "digit") }
                commitPunctuation(digit)
            }
            row0.addView(btn)
        }
    }

    // --- Swipe, on the same keys as tapping ---

    /** What the last letter key pressed did to the text, so a swipe can take exactly that back (K-2). */
    private enum class TapEffect { NONE, COMPOSED, PLAIN }

    private var tapEffect = TapEffect.NONE
    private var tapChar = ' '

    /** Letters of the active word before that letter was added (after reopening a word, all of its). */
    private var lengthBeforeTap = 0
    private var shiftBeforeTap = 0

    /** At the press: letters of the word being typed were tapped before it (not a swiped word). */
    private var typedWordBeforePress = false

    private fun canStartSwipe(x: Float, y: Float): Boolean {
        typedWordBeforePress = composingWord.isNotEmpty() && stripMode != StripMode.SWIPE
        if (!swipeTyping || suppressSuggestions || fullKeyPage != KeyPage.LETTERS) return false
        val onLetter = coordinateTracker.rects.values.any { r ->
            x >= r.left && x < r.left + r.width && y >= r.top && y < r.top + r.height
        }
        // Inside a word letters are typed plainly: a swiped word has no place there.
        return onLetter && !(composingWord.isEmpty() && letterAfterCursor())
    }

    /**
     * A slide becomes a swipe once it has left the pressed key far enough, never in the middle
     * of a word typed by taps (K-2). Checked before the pressed key's own letter is typed.
     */
    private fun startsSwipe(downX: Float, downY: Float, x: Float, y: Float): Boolean {
        val pressed = coordinateTracker.rects.values
            .firstOrNull { r -> downX >= r.left && downX < r.left + r.width && downY >= r.top && downY < r.top + r.height }
            ?.let { SwipeStart.Key(it.left, it.top, it.width, it.height) }
        val keyWidth = coordinateTracker.averageKeyWidthPx.takeIf { it > 0f } ?: return false
        return SwipeStart.starts(pressed, downX, downY, x, y, keyWidth, midWord = typedWordBeforePress)
    }

    /** The finger slid away from the key it pressed: take back the letter that press typed. */
    private fun onSwipeStart() {
        cancelLongPress()
        takeBackTap()
        if (shiftBeforeTap > 0 && shiftState == 0) shiftState = shiftBeforeTap
    }

    private fun takeBackTap() {
        val ic = currentInputConnection
        when (tapEffect) {
            TapEffect.COMPOSED -> if (composingWord.length == lengthBeforeTap + 1 && composingWord.last() == tapChar) {
                composingWord.setLength(lengthBeforeTap)
                if (touchHistory.isNotEmpty()) touchHistory.removeAt(touchHistory.lastIndex)
                ic?.setComposingText(composingWord.toString(), 1)
            }
            TapEffect.PLAIN -> if (ic?.getTextBeforeCursor(1, 0)?.lastOrNull() == tapChar) ic.deleteSurroundingText(1, 0)
            TapEffect.NONE -> Unit
        }
        tapEffect = TapEffect.NONE
    }

    /** Long-press characters per letter key (French accents). */
    private val keyAlternates = HashMap<Char, String>()

    private fun onSwipe(points: List<Pair<Float, Float>>) {
        forgetSpace()
        val generation = engineGeneration.incrementAndGet()
        val centers = HashMap(coordinateTracker.centers)
        val keyWidth = coordinateTracker.averageKeyWidthPx
        val auto = autoLanguage
        val baseFrench = isFrench
        // With both languages the sentence, a word still active included, leans to one (L-9).
        val before = if (auto) currentInputConnection?.getTextBeforeCursor(CONTEXT_CHARS, 0)?.toString().orEmpty() else ""
        val composingSnapshot = composingWord.toString()
        val shiftSnapshot = shiftState
        engineExecutor.execute {
            if (generation != engineGeneration.get()) return@execute
            val pick = runCatching {
                if (auto) {
                    val recent = AutoLanguage.recentWords(before)
                    dictionaryManager.auto.swipe(points, centers, keyWidth, recent, baseFrench, AutoLanguage.earlierWords(before))
                } else {
                    AutoLanguage.SwipePick(baseFrench, dictionaryManager.predictor(baseFrench).predictSwipe(points, centers, keyWidth))
                }
            }.getOrElse { AutoLanguage.SwipePick(baseFrench, emptyList()) }
            mainHandler.post {
                if (generation != engineGeneration.get()) return@post
                applySwipeResult(points, pick.words, pick.french, composingSnapshot, shiftSnapshot)
            }
        }
    }

    private fun applySwipeResult(
        points: List<Pair<Float, Float>>,
        words: List<String>,
        useFrench: Boolean,
        composingSnapshot: String,
        shiftSnapshot: Int
    ) {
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
            put("composing", composingSnapshot)
        }
        if (words.isEmpty()) {
            refreshWordSuggestions()
            return
        }
        val ic = currentInputConnection ?: return
        ic.beginBatchEdit()
        try {
            if (composingWord.isNotEmpty()) {
                ic.commitText("$composingWord ", 1)
                resetComposingState()
            } else {
                val before = ic.getTextBeforeCursor(1, 0)?.toString() ?: ""
                if (before.isNotEmpty() && before[0].isLetterOrDigit()) ic.commitText(" ", 1)
            }
            val caps = shiftSnapshot > 0
            val allCaps = shiftSnapshot == 2 || (caps && allCapsField())
            val shown = words.map { w ->
                if (allCaps) {
                    w.uppercase(java.util.Locale.ROOT)
                } else if (caps) {
                    w.replaceFirstChar { it.uppercaseChar().toString() }
                } else {
                    w
                }
            }
            releaseShift()
            lastWordFrench = useFrench
            composingWord.append(shown[0])
            swipedWord = true
            ic.setComposingText(shown[0], 1)
            activeChipIndex = 0
            showSuggestions(shown, StripMode.SWIPE)
        } finally {
            ic.endBatchEdit()
        }
    }

    /**
     * Space names the language when it has no correction to show: "◂ EN ▸"; with auto language,
     * only "◂ ▸" (K-4). Enter's corner names the language its hold picks from (K-1).
     */
    private fun updateLangLabel() {
        if (::btnEnter.isInitialized) btnEnter.cornerHint = Language.of(isFrench, autoLanguage).label
        refreshSpaceLabel()
    }

    private fun refreshSpaceLabel() {
        if (!::btnSpace.isInitialized) return
        val correction = if (stripMode == StripMode.WORDS) stripWords.getOrNull(autoIndex) else null
        if (correction != null) {
            btnSpace.text = "␣ ›$correction"
            btnSpace.setTextColor(getColor(R.color.kb_accent))
        } else {
            btnSpace.text = when {
                autoLanguage -> "◂   ▸"
                isFrench -> "◂   FR   ▸"
                else -> "◂   EN   ▸"
            }
            btnSpace.setTextColor(getColor(R.color.kb_subtext))
        }
    }

    /** The keyboard was shown on the current field: its end is logged once (`field_end`). */
    private var fieldShown = false

    override fun onFinishInputView(finishingInput: Boolean) {
        if (composingWord.isNotEmpty()) currentInputConnection?.finishComposingText()
        resetComposingState()
        clearSuggestions()
        stopBackspaceRepeat()
        cancelLongPress()
        cursorGesture = false
        closeAccentRow()
        super.onFinishInputView(finishingInput)
    }

    override fun onFinishInput() {
        commitActiveComposingSilently()
        if (fieldShown) logger.log("field_end")
        fieldShown = false
        cursorGesture = false
        closeAccentRow()
        autofillGeneration++
        logger.beginField(allowed = false)
        autofillViews.clear()
        renderChips()
        super.onFinishInput()
    }

    private fun commitActiveComposingSilently() {
        // The editor is going away; it keeps the composing text as-is.
        resetComposingState()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun renderQwertyRows() {
        closeAccentRow()
        val layoutRows = if (fullKeyPage == KeyPage.LETTERS) letterLayout() else KeyLayouts.symbolRows(fullKeyPage)
        val rowViews = listOf(row1, row2, row3)
        renderNumberRow()
        if (::btnComma.isInitialized) btnComma.text = KeyLayouts.bottomLeftKey(fullKeyPage, fieldBottomLeftKey)
        coordinateTracker.clear()
        letterButtons.clear()
        keyAlternates.clear()
        shiftButton = null
        keyTints = emptyMap()

        val row3ExtraPx = KeyboardSize.row3Extra(resources.getDimension(R.dimen.kb_body_height), sizePercent).toInt()
        layoutRows.forEachIndexed { idx, keys ->
            val rowLayout = rowViews[idx]
            rowLayout.removeAllViews()
            val bottomExtra = if (idx == 2) row3ExtraPx else 0
            val bottomInset = KEY_GAP_Y + bottomExtra
            // A 9-key row (QWERTY a..l) gets half-key margins so keys keep the top row's width.
            val halfOffset = keys.size == 9 && keys.all { it.length == 1 && it[0].isLetter() }
            if (halfOffset) rowLayout.addView(View(this), LinearLayout.LayoutParams(0, 1, 0.5f))
            val rowWeights = KeyLayouts.keyWeights(keys)
            for ((keyIndex, rawKey) in keys.withIndex()) {
                val btn = KeyButton(this, null, 0, R.style.QwertyKey).apply {
                    insetX = KEY_GAP_X
                    insetY = KEY_GAP_Y
                    insetBottom = bottomInset
                }
                val params = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT).apply {
                    // ⇧ and ⌫ fill what the other keys leave of 10 (1.5 beside seven keys), so the
                    // edges line up with the row above and the bottom row (K-5, K-19).
                    weight = rowWeights[keyIndex]
                }
                // No margins: each key's touch area fills its cell, so a tap in the visible gap
                // between keys goes to the nearest key instead of nowhere. The gap is drawn by
                // the inset background.
                btn.layoutParams = params
                if (rawKey in MOD_KEYS) {
                    btn.background = insetKey(getDrawable(R.drawable.key_mod_bg)!!, bottomInset)
                    btn.textSize = 26f
                } else {
                    btn.background = keyBackground(0, bottomInset)
                }

                val displayLabel = when (rawKey) {
                    "⇧" -> if (shiftState == 2) "⇪" else "⇧"
                    "⌫" -> rawKey
                    else -> if (fullKeyPage == KeyPage.LETTERS && shiftState > 0) rawKey.uppercase() else rawKey
                }
                btn.text = displayLabel
                if (fullKeyPage == KeyPage.LETTERS && rawKey.length == 1 && rawKey[0].isLetter()) {
                    // The letter stays centred; its long-press hint goes in the corner.
                    btn.cornerHint = alternatesFor(rawKey[0]).take(3)
                }
                if (rawKey == "⇧" && fullKeyPage != KeyPage.LETTERS) {
                    // On an alternate page Shift names the page it leads to (K-5).
                    btn.text = KeyLayouts.pageName(KeyLayouts.nextAlternate(fullKeyPage))
                    btn.textSize = 16f
                } else if (rawKey == "⇧") {
                    shiftButton = btn
                    btn.text = ""
                    btn.iconScale = 0.55f
                    btn.centerIcon = shiftIcon()
                    btn.contentDescription = shiftDescription()
                }

                if (fullKeyPage == KeyPage.LETTERS && rawKey.length == 1 && rawKey[0].isLetter()) {
                    val lowerChar = rawKey[0].lowercaseChar()
                    coordinateTracker.registerKey(btn, lowerChar, bottomExtra)
                    letterButtons[lowerChar] = btn
                    val alternates = alternatesFor(lowerChar)
                    keyAlternates[lowerChar] = alternates
                    btn.setOnTouchListener { view, event ->
                        val lifted = event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL
                        if (lifted) {
                            view.isPressed = false
                            if (longPressKey === view) cancelLongPress()
                        }
                        // A held letter's accent row takes the rest of that finger's touch (K-6).
                        accentHold?.takeIf { it.key === view }?.let { hold ->
                            val row = hold.row
                            if (event.actionMasked == MotionEvent.ACTION_MOVE) {
                                val (ox, oy) = overlayPoint(view, event.x, event.y)
                                val was = row.highlighted
                                row.move(ox, oy)
                                if (row.highlighted != was) {
                                    rowOverlay?.invalidate()
                                    if (row.highlighted != null) tap(view)
                                }
                            } else if (lifted) {
                                closeAccentRow()
                                if (event.actionMasked == MotionEvent.ACTION_UP) row.release()?.let { replaceTypedLetter(hold.typed, it) }
                            }
                            return@setOnTouchListener true
                        }
                        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                            view.isPressed = true
                            tap(view)
                            // Key centres are tracked in window coordinates, so convert the
                            // touch the same way (rawX/rawY are screen coordinates and do not match).
                            view.getLocationInWindow(keyLoc)
                            val ch = if (shiftState > 0) lowerChar.uppercaseChar() else lowerChar
                            // An accented key (BÉPO's é) counts as its letter's key for corrections (K-19).
                            val plain = lowerChar in 'a'..'z'
                            val tapX = keyLoc[0] + event.x
                            val tapY = keyLoc[1] + event.y
                            val x = if (plain) tapX else Float.NaN
                            val y = if (plain) tapY else Float.NaN
                            logger.log("tap") {
                                put("key", lowerChar.toString())
                                put("x", tapX.toDouble())
                                put("y", tapY.toDouble())
                                put("shift", shiftState)
                                put("composing", composingWord.toString())
                            }
                            onQwertyCharTouch(ch, x, y)
                            if (alternates.isNotEmpty()) scheduleLongPress(ch, alternates, view, event.x, event.y)
                        }
                        true
                    }
                    // TalkBack clicks; a touch never gets here (the listener above takes it all).
                    btn.setOnClickListener { view ->
                        tap(view)
                        onQwertyCharTouch(if (shiftState > 0) lowerChar.uppercaseChar() else lowerChar, Float.NaN, Float.NaN)
                    }
                } else if (rawKey == "⌫") {
                    attachBackspaceRepeat(btn)
                } else {
                    btn.setOnClickListener {
                        tap(it)
                        // Emoji are never logged by name (P-2); digits are logged as "digit".
                        if (fullKeyPage != KeyPage.EMOJI) {
                            val logged = if (rawKey.length == 1 && rawKey[0].isDigit()) "digit" else rawKey
                            logger.log("key") { put("key", logged); put("composing", composingWord.toString()) }
                        }
                        when (rawKey) {
                            "⇧" -> if (fullKeyPage == KeyPage.LETTERS) {
                                shiftState = (shiftState + 1) % 3
                                shiftTurnedOff = shiftState == 0
                                refreshShiftViews()
                            } else {
                                fullKeyPage = KeyLayouts.nextAlternate(fullKeyPage)
                                renderQwertyRows()
                                logger.log("page") { put("page", fullKeyPage.name.lowercase()) }
                            }
                            "'" -> {
                                if (fullKeyPage == KeyPage.LETTERS) {
                                    onQwertyCharTouch('\'', Float.NaN, Float.NaN)
                                } else {
                                    commitPunctuation("'")
                                }
                            }
                            else -> if (fullKeyPage == KeyPage.EMOJI) commitEmoji(rawKey) else commitPunctuation(rawKey)
                        }
                    }
                }
                rowLayout.addView(btn)
            }
            if (halfOffset) rowLayout.addView(View(this), LinearLayout.LayoutParams(0, 1, 0.5f))
        }
        updateNextLetterHints()
        if (fullKeyPage == KeyPage.LETTERS) {
            // Runs after every key's own post(), so all rectangles are known.
            row1.post { logLayout() }
        }
    }

    private fun logLayout() {
        if (coordinateTracker.rects.isEmpty()) return
        logger.log("layout") {
            put("layout", currentLayout().name.lowercase())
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
        if (!::row1.isInitialized || keypadKind != null) return
        val shift = shiftButton
        if (fullKeyPage != KeyPage.LETTERS || shift == null || letterButtons.isEmpty()) {
            renderQwertyRows()
            return
        }
        // Relabel in place: rebuilding every key on each shift change cost a frame or more.
        for ((c, btn) in letterButtons) {
            val label = if (shiftState > 0) c.uppercase() else c.toString()
            btn.text = label
        }
        shift.centerIcon = shiftIcon()
        shift.contentDescription = shiftDescription()
    }

    /** Shift's state for TalkBack (K-12): the key itself only draws an arrow. */
    private fun shiftDescription(): String = when (shiftState) {
        0 -> "Shift"
        1 -> "Shift on"
        else -> "Caps lock"
    }

    /** The field asks for all capitals and Shift was not turned off by hand (K-12). */
    private fun allCapsField() = !isSensitiveField && !shiftTurnedOff && TextHelpers.wantsAllCaps(currentInputEditorInfo)

    /** One capital was typed: Shift goes off, unless it is locked or the field asks for all capitals. */
    private fun releaseShift() {
        if (shiftState != 1 || allCapsField()) return
        shiftState = 0
        refreshShiftViews()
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
        forgetSpace()
        tapChar = ch
        shiftBeforeTap = shiftState
        if (suppressSuggestions || (composingWord.isEmpty() && letterAfterCursor())) {
            // Typing inside a word (a letter right after the cursor) types the letter plainly:
            // suggestions and Space-correction only ever apply at the end of a word.
            selectionWordRange = null
            if (stripMode == StripMode.SELECTION) clearSuggestions()
            currentInputConnection?.commitText(ch.toString(), 1)
            tapEffect = TapEffect.PLAIN
            releaseShift()
            return
        }
        if (composingWord.isEmpty() && currentInputConnection?.getTextBeforeCursor(1, 0)?.firstOrNull()?.let(::isWordChar) == true) {
            currentSelection()?.takeIf { it.first == it.second }?.let { reopenWordBeforeCursor(it.first, refresh = false) }
        }
        // Counted here: the lines above may have made the word before the cursor active again.
        lengthBeforeTap = composingWord.length
        tapEffect = TapEffect.COMPOSED
        composingWord.append(ch)
        touchHistory.add(KeyTouch(x, y, ch))
        currentInputConnection?.setComposingText(composingWord.toString(), 1)
        releaseShift()
        refreshWordSuggestions()
    }

    /**
     * Asks the engine for suggestions on its own thread, so a key shows pressed and its letter
     * appears at once; the strip and key tints follow when the result arrives.
     * Until then Space applies no correction: it only applies one shown for the word as typed.
     */
    private fun refreshWordSuggestions() {
        val generation = engineGeneration.incrementAndGet()
        // The strip on screen is for the word before this keystroke: Space must not apply it.
        autoIndex = -1
        pairFix = null
        pairIndex = -1
        resultTyped = null
        if (composingWord.isEmpty() || suppressSuggestions) {
            clearSuggestions()
            return
        }
        val typed = composingWord.toString()
        val baseFrench = isFrench
        val auto = autoLanguage
        val before = if (suppressSuggestions) null else cachedTextBeforeWord(typed)
        val centers = coordinateTracker.unitCenters() ?: KeyGeometry.centers(letterLayout())
        val units = if (touchHistory.size == typed.length) touchHistory.map { coordinateTracker.toUnits(it) } else emptyList()
        val previous = before?.let { NextWordModel.contextOf(it, complete = it.length < 60) }
        val wantTints = showNextLetters && !suppressSuggestions && fullKeyPage == KeyPage.LETTERS
        engineExecutor.execute {
            if (generation != engineGeneration.get()) return@execute
            val work = runCatching {
                val pick = if (auto) {
                    val recent = before?.let { AutoLanguage.recentWords(it) } ?: emptyList()
                    val earlier = before?.let { AutoLanguage.earlierWords(it) } ?: emptyList()
                    dictionaryManager.auto.suggest(typed, units, centers, recent, previous, baseFrench, earlier)
                } else {
                    null
                }
                val french = pick?.french ?: baseFrench
                val predictor = dictionaryManager.predictor(french)
                val result = pick?.suggestions ?: predictor.suggest(typed, units, centers, elision = french, previous = previous)
                val contextFix = if (french && before != null && contextAccents) {
                    ContextAccents.pairFix(before, typed) { dictionaryManager.frPredictor.isWord(it) }
                } else {
                    null
                }
                // "aujourd hui" -> "aujourd'hui": joins the word before, as a chip only.
                val merge = before?.let { mergeChip(it, typed, predictor) }
                val tints = if (wantTints) letterProbabilities(typed, french, predictor) else emptyMap()
                EngineResult(typed, result, contextFix, merge, tints, french)
            }.getOrNull() ?: return@execute
            mainHandler.post {
                if (generation == engineGeneration.get() && composingWord.toString() == typed) applyEngineResult(work)
            }
        }
    }

    private class EngineResult(
        val typed: String,
        val result: Suggestions,
        val contextFix: ContextAccents.Fix?,
        val merge: Pair<ContextAccents.Fix, String>?,
        val tints: Map<Char, Double>,
        val french: Boolean
    )

    private fun applyEngineResult(r: EngineResult) {
        val typed = r.typed
        val result = r.result
        lastWordFrench = r.french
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
        resultTyped = typed
        hintsGeneration.incrementAndGet()
        applyLetterTints(r.tints)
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
        spaceCursor = -1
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
        val correction = if (composingWord.isNotEmpty() && stripMode == StripMode.WORDS) stripWords.getOrNull(autoIndex) else null
        val text = correction ?: typed
        if (correction == null) learnCommitted(typed)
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
        spaceCursor = -1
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
                if (index == rawIndex) learn(word, Commit.TYPED_CHIP)
                commitStripWord(index, word)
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
            StripMode.SELECTION -> {
                // Inside a word: replace the whole word; a selection: replace the selection.
                ic.beginBatchEdit()
                try {
                    selectionWordRange?.let { ic.setComposingRegion(it.first, it.last + 1) }
                    selectionWordRange = null
                    ic.commitText(word, 1)
                } finally {
                    ic.endBatchEdit()
                }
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
        // ? ! : ; in English); French puts a no-break space before ? ! : ; » (W-21).
        // A correction shown on Space ("›dû dormir") is accepted by a word-ending mark too, then
        // the mark takes the place of that space: "J'ai du dormir" + "." -> "J'ai dû dormir."
        var accepted: Accepted? = null
        if (punctAccepts &&
            punct in ACCEPT_ON_PUNCT &&
            composingWord.isNotEmpty() &&
            stripMode == StripMode.WORDS &&
            stripWords.getOrNull(autoIndex) != null
        ) {
            handleSpace("punct")
            accepted = lastAutoAccept
        }
        val french = PunctuationSpace.french(autoLanguage, isFrench, lastWordFrench) && !isSensitiveField
        val wasSpaceJustTyped = spaceJustTyped
        forgetSpace()
        commitActiveComposing(if (punct in ACCEPT_ON_PUNCT) "punct" else "symbol")
        clearSuggestions()
        val ic = currentInputConnection
        val prev = ic?.getTextBeforeCursor(1, 0)?.lastOrNull()
        val fix = PunctuationSpace.before(punct, french, wasSpaceJustTyped, prev)
        if (fix.delete > 0 && fix.insert.isEmpty()) {
            logger.log("space_before_punct_removed") { put("punct", punct) }
        } else if (fix.insert.isNotEmpty()) {
            logger.log("nobreak_space_before_punct") { put("punct", punct); put("replaced", fix.delete > 0) }
        }
        val text = PunctuationSpace.text(punct, french)
        if (ic != null) {
            ic.beginBatchEdit()
            try {
                if (fix.delete > 0) ic.deleteSurroundingText(fix.delete, 0)
                ic.commitText(fix.insert + text, 1)
            } finally {
                ic.endBatchEdit()
            }
        }
        // "« " brings its space: a Space pressed right after it adds none (as after a chip).
        if (text != punct) chipSpaceText = ic?.getTextBeforeCursor(CHIP_SPACE_CHARS, 0)?.toString()
        // Backspace right after takes back the fix and the mark together (W-4).
        if (accepted != null) {
            val word = accepted.committed.dropLast(fix.delete)
            lastAutoAccept = accepted.copy(committed = word + fix.insert + text)
        }
        updateAutoCaps()
    }

    /**
     * One-shot capital only where the text before the cursor starts a sentence (as the app's
     * field asks), never in the middle of a sentence or inside a word; always in an all-capitals
     * field, unless turned off by hand (K-12). Caps lock is left alone.
     */
    private fun updateAutoCaps(render: Boolean = true) {
        if (shiftState == 2) return
        val ic = currentInputConnection
        val info = currentInputEditorInfo
        val caps = when {
            isSensitiveField -> false
            TextHelpers.wantsAllCaps(info) -> !shiftTurnedOff
            else -> composingWord.isEmpty() &&
                wantsAutoCaps(info) &&
                ic != null &&
                ic.getCursorCapsMode(info?.inputType ?: 0) != 0
        }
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
            if (keypadKind != null || repeatCount <= TuningConfig.BACKSPACE_LETTER_REPEATS) {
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
    private fun attachBackspaceRepeat(btn: Button) {
        var cursor = 0
        var starts = IntArray(0)
        var selected = 0
        KeyboardGestures.attachBackspace(
            btn = btn,
            density = resources.displayMetrics.density,
            stepDp = BACKSPACE_SWIPE_STEP_DP,
            onTap = ::tap,
            onDown = ::startBackspaceRepeat,
            onStopRepeat = ::releaseBackspace,
            onSwipeStart = {
                val ic = currentInputConnection
                val extracted = ic?.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
                if (ic != null &&
                    extracted != null &&
                    extracted.selectionStart >= 0 &&
                    extracted.selectionStart == extracted.selectionEnd
                ) {
                    stopBackspaceRepeat()
                    commitActiveComposing("backspace_swipe")
                    cursorGesture = true
                    selected = 0
                    cursor = extracted.startOffset + extracted.selectionStart
                    starts = TextHelpers.wordStartsBefore(ic.getTextBeforeCursor(BACKSPACE_SWIPE_CHARS, 0)?.toString().orEmpty())
                    starts.size
                } else {
                    null
                }
            },
            onSwipeSelect = { n ->
                selected = n
                val back = if (n == 0) 0 else starts[n - 1]
                currentInputConnection?.setSelection((cursor - back).coerceAtLeast(0), cursor)
            },
            onSwipeEnd = { commit ->
                cursorGesture = false
                val ic = currentInputConnection
                if (commit) {
                    logger.log("word_delete") { put("swipe", selected) }
                    ic?.commitText("", 1)
                } else {
                    ic?.setSelection(cursor, cursor)
                }
                clearSuggestions()
                syncWordAtCursor()
            }
        )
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

    /** Backspace is let go: the word the cursor landed on, if any, is reopened once (W-7). */
    private fun releaseBackspace() {
        val deleting = repeating
        stopBackspaceRepeat()
        // Only offsets read right now: the deletes may not have been reported yet.
        if (deleting) liveSelection()?.let { (start, end) -> syncWordAtCursor(start, end) }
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
        val before = if (isRawField) "" else ic.getTextBeforeCursor(64, 0)?.toString().orEmpty()
        if (before.isEmpty()) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            return
        }
        var i = before.length
        while (i > 0 && before[i - 1].isWhitespace()) i--
        while (i > 0 && !before[i - 1].isWhitespace()) i--
        val count = before.length - i
        val deleted = before.substring(i)
        logger.log("word_delete") {
            put("composing", "")
            put("deleted", TextHelpers.redactSurrogates(deleted))
        }
        ic.deleteSurroundingText(count, 0)
        clearSuggestions()
    }

    private fun handleBackspace() {
        val undo = lastAutoAccept
        forgetSpace()
        if (undo != null && composingWord.isEmpty()) {
            val (committed, typed, restorePrefix) = undo
            val ic = currentInputConnection
            if (ic != null && ic.getTextBeforeCursor(committed.length, 0)?.toString() == committed) {
                // Undo the correction Space just made: put back exactly what was typed.
                logger.log("undo_accept") { put("corrected", committed.trim()); put("typed", restorePrefix + typed) }
                ic.beginBatchEdit()
                try {
                    ic.deleteSurroundingText(committed.length, 0)
                    if (restorePrefix.isNotEmpty()) ic.commitText(restorePrefix, 1)
                    composingWord.append(typed)
                    touchHistory.clear()
                    revertedWord = typed
                    ic.setComposingText(typed, 1)
                } finally {
                    ic.endBatchEdit()
                }
                refreshWordSuggestions()
                return
            }
        }
        if (logger.active) {
            val before = if (composingWord.isEmpty()) {
                TextHelpers.redactSurrogates(currentInputConnection?.getTextBeforeCursor(1, 0)?.toString().orEmpty())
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
            // Deletes the selection or the previous grapheme; the word landed on is reopened on
            // release, or by onUpdateSelection when that comes later (W-7).
            clearSuggestions()
            deleteBeforeCursor()
        }
    }

    private fun handleEnter() {
        forgetSpace()
        commitActiveComposing("enter")
        logger.log("enter")
        clearSuggestions()
        val action = TextHelpers.enterAction(currentInputEditorInfo)
        if (action != null) {
            currentInputConnection?.performEditorAction(action)
        } else {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_ENTER)
        }
    }

    /**
     * [typed] is committed as typed (Space, a word-ending mark or Enter) (W-16): right after
     * undoing Space's correction of it, it is learnt; with no correction shown, it is counted.
     */
    private fun learnCommitted(typed: String) {
        when {
            typed == revertedWord -> learn(typed, Commit.UNDONE)
            typed == resultTyped && stripWords.getOrNull(autoIndex) == null -> learn(typed, Commit.PLAIN)
        }
    }

    /** Learns or counts [token] off the main thread (W-16); a word learnt is logged (`learn`). */
    private fun learn(token: String, how: Commit) {
        if (!learnHere || swipedWord || token.isEmpty() || !dictionaryManager.isLoaded) return
        val field = fieldId
        val elision = isFrench || autoLanguage
        engineExecutor.execute {
            val learnt = runCatching { dictionaryManager.learn(token, how, field, elision) }.getOrNull() ?: return@execute
            mainHandler.post {
                logger.log("learn") {
                    put("word", learnt.word)
                    put("via", learnt.via)
                }
            }
        }
    }

    private fun commitActiveComposing(via: String = "other") {
        if (composingWord.isNotEmpty() && (via == "punct" || via == "enter")) learnCommitted(composingWord.toString())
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
     * The symbols key always shows the mirabelle, never a page name; the small ⚙ in its corner
     * says a hold opens Settings (K-5, K-15). While the field is logged it is gold-tinted (K-4).
     */
    private fun updateSymbolsKey() {
        btnSymbols.text = ""
        btnSymbols.centerIcon = plumIcon
        btnSymbols.cornerHint = "⚙\uFE0E"
        btnSymbols.isActivated = logger.active
    }

    /** The mirabelle key: letters ↔ the alternate pages (Shift cycles those, K-5). */
    private fun toggleSymbols() {
        if (keypadKind != null) return
        fullKeyPage = KeyLayouts.toggleAlternate(fullKeyPage)
        if (composingWord.isEmpty()) clearSuggestions()
        renderQwertyRows()
        logger.log("page") { put("page", fullKeyPage.name.lowercase()) }
    }

    private val plumIcon by lazy {
        getDrawable(R.drawable.ic_key_plum)!!
    }

    /** [action] on press, or on a TalkBack click (a touch never gets to the click listener) (K-14). */
    @SuppressLint("ClickableViewAccessibility")
    private fun onPress(view: View, action: (View) -> Unit) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    action(v)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.isPressed = false
            }
            true
        }
        view.setOnClickListener(action)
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
        engineGeneration.incrementAndGet()
        hintsGeneration.incrementAndGet()
        beforeCache = null
        resultTyped = null
        revertedWord = null
        selectionWordRange = null
        swipedWord = false
        restoredWord = null
        composingWord.clear()
        touchHistory.clear()
        activeChipIndex = 0
    }

    private fun commitEmoji(emoji: String) {
        commitActiveComposing("emoji")
        clearSuggestions()
        forgetSpace()
        currentInputConnection?.commitText(emoji, 1)
        // The log only notes that an emoji was typed, never which.
        logger.log("emoji")
    }

    /**
     * Deletes the last character before the cursor, whole: an emoji made of several code points
     * (surrogate pairs, skin tones, ZWJ families, flags, variation selectors) goes in one press.
     * A raw field, or one with no text to read there, gets the Delete key instead (P-5).
     */
    private fun deleteBeforeCursor() {
        val ic = currentInputConnection ?: return
        if (isRawField) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
            return
        }
        if (!ic.getSelectedText(0).isNullOrEmpty()) {
            ic.commitText("", 1)
            return
        }
        val before = ic.getTextBeforeCursor(32, 0)?.toString().orEmpty()
        if (before.isEmpty()) {
            sendDownUpKeyEvents(KeyEvent.KEYCODE_DEL)
        } else {
            ic.deleteSurroundingText(lastGraphemeLength(before), 0)
        }
    }

    /** Empties the strip: after a space nothing is offered (N-2). */
    private fun clearSuggestions() {
        showSuggestions(emptyList(), StripMode.NONE)
        updateNextLetterHints()
    }

    /**
     * Visual only: each letter key's background is tinted towards the accent by how likely
     * that letter is to come next in the word being typed. Touch areas and what each key types
     * never change.
     */
    private fun updateNextLetterHints() {
        val gen = hintsGeneration.incrementAndGet()
        if (!showNextLetters ||
            suppressSuggestions ||
            fullKeyPage != KeyPage.LETTERS ||
            composingWord.isEmpty()
        ) {
            applyLetterTints(emptyMap())
            return
        }
        val typed = composingWord.toString()
        val langFrench = if (autoLanguage) lastWordFrench else isFrench
        engineExecutor.execute {
            if (gen != hintsGeneration.get()) return@execute
            val probs = runCatching {
                letterProbabilities(typed, langFrench, dictionaryManager.predictor(langFrench))
            }.getOrElse { emptyMap() }
            mainHandler.post {
                if (gen == hintsGeneration.get() && composingWord.toString() == typed) applyLetterTints(probs)
            }
        }
    }

    private fun letterProbabilities(typed: String, french: Boolean, predictor: DeterministicPredictor): Map<Char, Double> =
        TextHelpers.letterProbabilities(typed, french, predictor)

    private fun applyLetterTints(probs: Map<Char, Double>) {
        val levels = HashMap<Char, Int>()
        for ((c, p) in probs) {
            val level = (p * KeyTint.LEVELS).toInt().coerceIn(0, KeyTint.LEVELS)
            if (p >= MIN_TINT_PROBABILITY) levels[c] = maxOf(1, level)
        }
        if (levels == keyTints) return
        for ((c, btn) in letterButtons) {
            val level = levels[c] ?: 0
            if (level == (keyTints[c] ?: 0)) continue
            val bottom = (btn as? KeyButton)?.insetBottom?.takeIf { it > 0 } ?: KEY_GAP_Y
            btn.background = keyBackground(level, bottom)
        }
        keyTints = levels
    }

    /**
     * A fresh key background for a tint level (0 = plain). Built per key: copies made from a
     * shared code-built drawable lost their corner radius and inset on the phone (round keys).
     */
    private fun keyBackground(level: Int, bottomInset: Int = KEY_GAP_Y): android.graphics.drawable.Drawable = insetKey(
        when {
            level > 0 -> tintedKeyBackground(level)
            fullKeyPage != KeyPage.LETTERS -> getDrawable(R.drawable.key_alt_bg)!! // lighter character keys (K-5)
            else -> getDrawable(R.drawable.key_bg)!!
        },
        bottomInset
    )

    /** A key background drawn inside its cell, leaving the gap between keys (3 px across, 4 px down). */
    private fun insetKey(d: android.graphics.drawable.Drawable, bottomInset: Int = KEY_GAP_Y): android.graphics.drawable.Drawable =
        android.graphics.drawable.InsetDrawable(d, KEY_GAP_X, KEY_GAP_Y, KEY_GAP_X, bottomInset)

    /** A letter key background in a shade of the gold accent (K-7): level 1..[KeyTint.LEVELS]. */
    private fun tintedKeyBackground(level: Int): android.graphics.drawable.Drawable {
        val radius = 6 * resources.displayMetrics.density
        fun shape(color: Int) = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = radius
            setColor(color)
        }
        val accent = getColor(R.color.kb_accent)
        return android.graphics.drawable.StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_pressed), shape(accent))
            addState(intArrayOf(), shape(KeyTint.shade(accent, level)))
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
        renderChips()
    }

    private fun renderChips() {
        if (!::suggestionContainer.isInitialized) return
        val count = stripWords.size.coerceAtMost(maxChips())
        if (count > 0 && count == chipsInStrip) {
            // Same number of chips: update them in place, which spares a layout pass of the keyboard.
            renderSuggestionChips(inPlace = true)
        } else {
            suggestionContainer.removeAllViews()
            renderSuggestionChips(inPlace = false)
            chipsInStrip = if (count > 0) count else -1
        }
        renderAutofill()
        // The Space key says what it will type when it is about to apply a correction.
        refreshSpaceLabel()
    }

    /** The autofill chips take the strip when it has no suggestions; it scrolls if they don't fit (P-3). */
    private fun renderAutofill() {
        if (autofillViews.isEmpty() && autofillContainer.childCount == 0) return
        val views = if (stripWords.isEmpty()) autofillViews.values.toList() else emptyList()
        // Left alone when nothing changes: putting a chip back in makes it blink.
        if (views != (0 until autofillContainer.childCount).map(autofillContainer::getChildAt)) {
            autofillContainer.removeAllViews()
            for (v in views) {
                (v.parent as? ViewGroup)?.removeView(v)
                autofillContainer.addView(v)
            }
            autofillScroll.scrollTo(0, 0)
        }
        autofillScroll.visibility = if (views.isEmpty()) View.GONE else View.VISIBLE
        suggestionContainer.visibility = if (views.isEmpty()) View.VISIBLE else View.GONE
    }

    /** The autofill chip at [index] of the password manager's answer is drawn. */
    internal fun addAutofillView(index: Int, view: View) {
        autofillViews[index] = view
        renderChips()
    }

    /** Pooled chips now in the strip and nothing else, or -1. */
    private var chipsInStrip = -1

    private fun maxChips() = TuningConfig.MAX_CHIPS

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
    }

    // --- Haptics ---

    /** A key acts: a letter held for its accents gives way to any other key (K-6), then the tick. */
    private fun tap(view: View) {
        if (accentHold?.key !== view) closeAccentRow()
        if (longPressKey !== view) cancelLongPress()
        if (haptics) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    // --- Hints and long-press alternatives ---

    /** French accents for the letter; none in English. */
    private fun alternatesFor(c: Char): String =
        if (isFrench || autoLanguage) KeyLayouts.ACCENTS_FR[c.lowercaseChar()] ?: "" else ""

    private fun scheduleLongPress(typed: Char, alternates: String, key: View, x: Float, y: Float) {
        cancelLongPress()
        val r = Runnable {
            pendingLongPress = null
            longPressKey = null
            showAlternates(typed, alternates, key, x, y)
        }
        pendingLongPress = r
        longPressKey = key
        longPressHandler.postDelayed(r, TuningConfig.LONG_PRESS_MS)
    }

    /** The key whose long press is pending, or null. */
    private var longPressKey: View? = null

    /** An open accent row, the key held for it (whose touches alone move it) and the letter it typed. */
    private class AccentHold(val row: AccentRow, val key: View, val typed: Char)

    private var accentHold: AccentHold? = null

    private fun closeAccentRow() {
        if (accentHold == null) return
        accentHold = null
        rowOverlay?.hideRow()
    }

    /** ([x], [y]) on [view] in the row overlay's coordinates. */
    private fun overlayPoint(view: View, x: Float, y: Float): Pair<Float, Float> {
        view.getLocationInWindow(keyLoc)
        overlayLoc[0] = 0
        overlayLoc[1] = 0
        rowOverlay?.getLocationInWindow(overlayLoc)
        return (keyLoc[0] - overlayLoc[0] + x) to (keyLoc[1] - overlayLoc[1] + y)
    }

    /**
     * Long-press result (K-6): a row over the keys, the letter under the finger and its accents
     * beside it, one key-height above the key.
     */
    private fun showAlternates(typed: Char, alternates: String, key: View, x: Float, y: Float) {
        val matchesLast = if (composingWord.isNotEmpty()) {
            composingWord.last() == typed
        } else {
            currentInputConnection?.getTextBeforeCursor(1, 0)?.lastOrNull() == typed
        }
        if (!matchesLast) return
        val overlay = rowOverlay ?: return
        val upper = typed.isUpperCase()
        val items = listOf(typed.toString()) + alternates.map { if (upper) it.uppercaseChar().toString() else it.toString() }
        val (cx, _) = overlayPoint(key, x, y)
        val (_, keyTop) = overlayPoint(key, 0f, 0f)
        val bottomExtra = ((key as? KeyButton)?.insetBottom?.minus(KEY_GAP_Y) ?: 0).coerceAtLeast(0)
        val r = AccentRow(items, cx, keyTop, key.width.toFloat(), (key.height - bottomExtra).toFloat(), overlay.width.toFloat())
        letterArea.stopTracking()
        accentHold = AccentHold(r, key, typed)
        overlay.showRow(r)
        if (haptics) rootView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        logger.log("long_press") { put("key", typed.toString()) }
    }

    /** Replaces the letter just [typed], if it is still right before the cursor, by the [accent] picked on its row. */
    private fun replaceTypedLetter(typed: Char, accent: String) {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(1, 0)?.lastOrNull()
        if (composingWord.isNotEmpty()) {
            if (composingWord.last() != typed || (before != null && before != typed)) return
            composingWord.setLength(composingWord.length - 1)
            composingWord.append(accent)
            if (touchHistory.isNotEmpty()) {
                val last = touchHistory.removeAt(touchHistory.lastIndex)
                touchHistory.add(KeyTouch(last.x, last.y, accent[0]))
            }
            ic.setComposingText(composingWord.toString(), 1)
            refreshWordSuggestions()
        } else {
            if (before != typed) return
            ic.beginBatchEdit()
            try {
                ic.deleteSurroundingText(1, 0)
                ic.commitText(accent, 1)
            } finally {
                ic.endBatchEdit()
            }
        }
        logger.log("accent") { put("key", accent) }
    }

    private fun cancelLongPress() {
        pendingLongPress?.let { longPressHandler.removeCallbacks(it) }
        pendingLongPress = null
        longPressKey = null
    }

    /** Opens the app's Settings (the mirabelle key held, K-15). */
    private fun openSettings() {
        commitActiveComposing("settings")
        logger.log("settings_open")
        runCatching { startActivity(Intent(this, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    private fun attachSymbolsKey(btn: View) {
        KeyboardGestures.attachSymbols(
            btn = btn,
            handler = longPressHandler,
            density = resources.displayMetrics.density,
            onTap = ::tap,
            onHold = {
                if (haptics) rootView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                openSettings()
            },
            onClick = ::toggleSymbols
        )
    }

    // --- Cursor keys ---

    /** True while a Backspace slide moves the selection: those moves are not the user's. */
    private var cursorGesture = false

    private fun attachSpace(btn: Button) {
        KeyboardGestures.attachSpace(
            btn = btn,
            density = resources.displayMetrics.density,
            onTap = ::tap,
            canSlide = { right ->
                val ic = currentInputConnection
                when {
                    ic == null -> false
                    isRawField -> true
                    !ic.getSelectedText(0).isNullOrEmpty() -> true
                    else -> {
                        val edge = if (right) ic.getTextAfterCursor(1, 0) else ic.getTextBeforeCursor(1, 0)
                        edge == null || edge.isNotEmpty()
                    }
                }
            },
            onSlideStart = {
                forgetSpace()
                commitActiveComposing("cursor")
                clearSuggestions()
            },
            onStep = { right -> sendDownUpKeyEvents(if (right) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT) },
            onSlideEnd = { moved -> logger.log("space_slide") { put("chars", moved) } },
            onReleaseTap = { view, downX, downY ->
                val now = android.os.SystemClock.uptimeMillis()
                val bounce = now - lastSpacePress < SPACE_BOUNCE_MS && composingWord.isEmpty() && spaceJustTyped
                lastSpacePress = now
                logger.log("space_key") {
                    put("x", (downX / view.width.coerceAtLeast(1)).toDouble())
                    put("y", (downY / view.height.coerceAtLeast(1)).toDouble())
                    put("bounce", bounce)
                }
                if (!bounce) handleSpace()
            }
        )
    }

    private fun attachEnter(btn: Button) {
        var row: AccentRow? = null
        KeyboardGestures.attachEnter(
            btn = btn,
            handler = longPressHandler,
            onTap = ::tap,
            onHoldStart = { downX ->
                val overlay = rowOverlay ?: return@attachEnter false
                val (cx, _) = overlayPoint(btn, downX, 0f)
                val (_, top) = overlayPoint(btn, 0f, 0f)
                val r = AccentRow(
                    LanguageRow.items,
                    cx,
                    top,
                    btn.width.toFloat(),
                    btn.height.toFloat(),
                    overlay.width.toFloat(),
                    anchor = LanguageRow.anchor(Language.of(isFrench, autoLanguage))
                )
                row = r
                overlay.showRow(r)
                if (haptics) rootView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                true
            },
            onMove = { view, x, y ->
                val open = row ?: return@attachEnter
                val (ox, oy) = overlayPoint(view, x, y)
                val before = open.highlighted
                open.move(ox, oy)
                if (open.highlighted != before) {
                    rowOverlay?.invalidate()
                    tap(view)
                }
            },
            onHoldEnd = { commit ->
                val open = row
                row = null
                rowOverlay?.hideRow()
                if (commit && open != null) LanguageRow.picked(open.release())?.let(::setLanguage)
            },
            onReleaseTap = ::handleEnter
        )
    }

    /** Switches to [language] (K-1); each language and `∅` keep their own layout (K-19). */
    private fun setLanguage(language: Language) {
        if (language == Language.of(isFrench, autoLanguage)) return
        commitActiveComposing("lang_switch")
        autoLanguage = language == Language.BOTH
        if (language != Language.BOTH) isFrench = language == Language.FR
        lastWordFrench = isFrench
        getSharedPreferences(UsageLogger.PREFS, MODE_PRIVATE).edit()
            .putBoolean(KEY_FRENCH, isFrench)
            .putBoolean(KEY_AUTO_LANG, autoLanguage)
            .apply()
        logger.log("lang") { put("lang", language.name.lowercase()) }
        btnEnter.text = enterLabel(currentInputEditorInfo)
        fullKeyPage = KeyPage.LETTERS
        clearSuggestions()
        updateLangLabel()
        updateKeyboardMode()
        if (keypadKind != null) renderNumberPad() else renderQwertyRows()
    }

    // --- The strip's chips ---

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

    /** Adds [view] to the strip, with a thin divider before it unless it is the first. */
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
        val generation = ++autofillGeneration
        autofillViews.clear()
        renderChips()
        val height = (36 * resources.displayMetrics.density).toInt()
        response.inlineSuggestions.forEachIndexed { index, suggestion ->
            suggestion.inflate(this, Size(ViewGroup.LayoutParams.WRAP_CONTENT, height), mainExecutor) { view ->
                if (generation == autofillGeneration && view != null) addAutofillView(index, view)
            }
        }
        return true
    }

    companion object {
        const val KEY_SPACE_ACCEPTS = ImePrefs.KEY_SPACE_ACCEPTS
        const val KEY_CORRECTION = ImePrefs.KEY_CORRECTION
        const val KEY_CUSTOM_MARGIN = ImePrefs.KEY_CUSTOM_MARGIN
        const val KEY_CUSTOM_SLACK = ImePrefs.KEY_CUSTOM_SLACK
        const val KEY_CONTEXT_ACCENTS = ImePrefs.KEY_CONTEXT_ACCENTS
        const val KEY_PUNCT_ACCEPTS = ImePrefs.KEY_PUNCT_ACCEPTS
        private const val CHIP_SPACE_CHARS = 40

        /** Text read before a word for its context: about ten words. */
        private const val CONTEXT_CHARS = 60
        const val KEY_HAPTICS = ImePrefs.KEY_HAPTICS
        const val KEY_AUTO_LANG = ImePrefs.KEY_AUTO_LANG
        const val KEY_FRENCH = ImePrefs.KEY_FRENCH
        const val KEY_SWIPE = ImePrefs.KEY_SWIPE
        const val KEY_SERIES = ImePrefs.KEY_SERIES
        const val KEY_LAYOUT_EN = ImePrefs.KEY_LAYOUT_EN
        const val KEY_LAYOUT_FR = ImePrefs.KEY_LAYOUT_FR
        const val KEY_LAYOUT_BOTH = ImePrefs.KEY_LAYOUT_BOTH
        const val KEY_NUMBER_ROW = ImePrefs.KEY_NUMBER_ROW
        const val KEY_SIZE = ImePrefs.KEY_SIZE
        const val KEY_LEARN_WORDS = ImePrefs.KEY_LEARN_WORDS

        /** Length in chars of the last user-perceived character of [text] (1 for plain text). */
        fun lastGraphemeLength(text: String): Int = TextHelpers.lastGraphemeLength(text)
        const val KEY_NEXT_LETTERS = ImePrefs.KEY_NEXT_LETTERS

        /** Punctuation that takes the place of the space Space just added. */
        private val ACCEPT_ON_PUNCT = setOf(".", ",", "?", "!", ":", ";", ")", "…")

        /** Keys drawn darker than letters. */
        private val MOD_KEYS = setOf("⇧", "⌫")

        const val KEY_GAP_X = 3
        const val KEY_GAP_Y = 4
        private const val SPACE_BOUNCE_MS = 150L

        /** Backspace slide: finger travel per extra word highlighted. */
        private const val BACKSPACE_SWIPE_STEP_DP = 40f
        private const val BACKSPACE_SWIPE_CHARS = 400

        /** Next-letter tint: the least probability shown (the shades are in [KeyTint]). */
        private const val MIN_TINT_PROBABILITY = 0.08
    }

    override fun onDestroy() {
        UsageLogger.removeRecordingListener(recordingListener)
        stopBackspaceRepeat()
        cancelLongPress()
        mainHandler.removeCallbacksAndMessages(null)
        longPressHandler.removeCallbacksAndMessages(null)
        repeatHandler.removeCallbacksAndMessages(null)
        engineExecutor.shutdown()
        serviceScope.cancel()
        super.onDestroy()
    }
}
