package com.mirabelle.keyboard

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.UnderlineSpan
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import java.util.Locale
import java.util.UUID
import kotlin.math.min

/**
 * Continuous typing mini-game in Settings → Typing test (K-23).
 *
 * The user picks a language set (English, Français or EN+FR) and presses Start. A shuffled sentence
 * is shown and replaced only once the typed text matches the target (exact case and accents, with
 * French no-break spaces and curly apostrophes normalized), repeating until Stop. Pause freezes the
 * timer and stops recording; Resume continues. Input is logged only while a session is running
 * (P-2, P-8).
 */
class TypingTest(
    private val logger: UsageLogger,
    private val langGroup: RadioGroup,
    private val langButtons: Map<SentenceSet, Int>,
    private val txtStats: TextView,
    private val txtTarget: TextView,
    private val etTyped: EditText,
    private val btnStart: Button,
    private val btnPause: Button,
    private val btnStop: Button,
    private val txtResult: TextView,
    private val onLogChanged: () -> Unit
) {
    private val game = GameState()
    private val handler = Handler(Looper.getMainLooper())
    private var sessionId = ""
    private var sentenceId = ""
    private var ignoreTextChange = false

    private val colorMatched = txtTarget.context.getColor(R.color.kb_text)
    private val colorRemaining = txtTarget.context.getColor(R.color.kb_subtext)
    private val colorMismatch = txtTarget.context.getColor(R.color.kb_accent)
    private val colorMismatchBg = txtTarget.context.getColor(R.color.kb_log_key)

    private val tick = object : Runnable {
        override fun run() {
            if (game.state != State.RUNNING) return
            renderStats()
            handler.postDelayed(this, TICK_MS)
        }
    }

    init {
        etTyped.privateImeOptions = UsageLogger.TYPING_GAME_IME_OPTION
        langGroup.check(langButtons.getValue(game.set))
        langGroup.setOnCheckedChangeListener { _, checkedId ->
            val picked = langButtons.entries.firstOrNull { it.value == checkedId }?.key ?: return@setOnCheckedChangeListener
            if (game.setLanguage(picked)) {
                txtResult.text = ""
                render()
            }
        }
        btnStart.setOnClickListener {
            when (game.state) {
                State.IDLE -> start()
                State.PAUSED -> resume()
                State.RUNNING -> Unit
            }
        }
        btnPause.setOnClickListener { pause() }
        btnStop.setOnClickListener { stop() }
        etTyped.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (ignoreTextChange || game.state != State.RUNNING) return
                handleTyped(s?.toString().orEmpty())
            }
        })
        render()
    }

    private fun start() {
        val now = SystemClock.elapsedRealtime()
        val target = game.start(now)
        sessionId = newId()
        sentenceId = newId()
        val (french, auto) = game.set.keyboardLanguage
        etTyped.context.getSharedPreferences(UsageLogger.PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(BilingualImeService.KEY_FRENCH, french)
            .putBoolean(BilingualImeService.KEY_AUTO_LANG, auto)
            .apply()
        UsageLogger.setRecording(true)
        logger.logFromApp("test_session_start") {
            put("session", sessionId)
            put("lang", game.set.code)
        }
        logSentenceStart(target)
        clearInput()
        txtResult.text = ""
        render()
        focusInput()
        scheduleTick()
    }

    /** Pauses a running session and immediately stops logging (also called when leaving Settings). */
    fun pause() {
        if (game.state != State.RUNNING) return
        val now = SystemClock.elapsedRealtime()
        if (!game.pause(now)) return
        val ms = game.activeSessionMs(now)
        logger.logFromApp("test_session_pause") {
            put("session", sessionId)
            put("completed", game.completed)
            put("chars", game.totalChars)
            put("ms", ms)
            put("wpm", wpm(game.totalChars, ms))
        }
        UsageLogger.setRecording(false)
        stopTick()
        render()
        notifyLogChanged()
    }

    private fun resume() {
        val now = SystemClock.elapsedRealtime()
        if (!game.resume(now)) return
        UsageLogger.setRecording(true)
        logger.logFromApp("test_session_resume") {
            put("session", sessionId)
        }
        render()
        focusInput()
        scheduleTick()
    }

    /** Stops a running or paused session, stops logging and shows the session summary. */
    fun stop() {
        val now = SystemClock.elapsedRealtime()
        val wasRunning = game.state == State.RUNNING
        val summary = game.stop(now) ?: return
        val speed = wpm(summary.totalChars, summary.elapsedMs)
        if (wasRunning) {
            logger.logFromApp("test_session_stop") {
                put("session", sessionId)
                put("completed", summary.completed)
                put("chars", summary.totalChars)
                put("ms", summary.elapsedMs)
                put("wpm", speed)
            }
        }
        UsageLogger.setRecording(false)
        stopTick()
        clearInput()
        val noun = if (summary.completed == 1) "sentence" else "sentences"
        txtResult.text = if (summary.completed == 0) {
            "Stopped."
        } else {
            "Stopped: %d %s, %s, %.0f wpm.".format(
                Locale.US,
                summary.completed,
                noun,
                formatDuration(summary.elapsedMs),
                speed
            )
        }
        render()
        notifyLogChanged()
    }

    /** Releases timers and stops any active session when Settings is destroyed. */
    fun destroy() {
        if (game.state != State.IDLE) stop()
        handler.removeCallbacksAndMessages(null)
    }

    private fun handleTyped(typed: String) {
        val now = SystemClock.elapsedRealtime()
        val completion = game.onTyped(typed, now)
        if (completion != null) {
            logger.logFromApp("test_end") {
                put("session", sessionId)
                put("id", sentenceId)
                put("target", completion.finishedTarget)
                put("typed", typed.trim())
                put("ms", completion.elapsedMs)
                put("wpm", completion.wpm)
            }
            sentenceId = newId()
            logSentenceStart(completion.nextTarget)
            clearInput()
            txtResult.text = "Last sentence: %.0f wpm".format(Locale.US, completion.wpm)
            render()
            notifyLogChanged()
            return
        }
        val match = evaluate(typed, game.currentTarget)
        txtTarget.text = highlight(game.currentTarget, typed, match)
        txtResult.text = when {
            match.extraChars > 0 -> "Too many characters (+${match.extraChars})."
            match.hasMismatch -> "Check the highlighted text."
            else -> ""
        }
    }

    private fun highlight(target: String, typed: String, match: Match): CharSequence {
        val span = SpannableString(target)
        val matched = match.matchedPrefix.coerceIn(0, target.length)
        if (matched > 0) {
            span.setSpan(ForegroundColorSpan(colorMatched), 0, matched, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val typedLen = normalizeChars(typed).trimStart().length
        val mismatchEnd = if (match.hasMismatch && matched < target.length) {
            min(target.length, maxOf(matched + 1, typedLen))
        } else {
            matched
        }
        if (mismatchEnd > matched) {
            span.setSpan(ForegroundColorSpan(colorMismatch), matched, mismatchEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            span.setSpan(BackgroundColorSpan(colorMismatchBg), matched, mismatchEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            span.setSpan(UnderlineSpan(), matched, mismatchEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        if (mismatchEnd < target.length) {
            span.setSpan(ForegroundColorSpan(colorRemaining), mismatchEnd, target.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return span
    }

    private fun logSentenceStart(target: String) {
        logger.logFromApp("test_start") {
            put("session", sessionId)
            put("id", sentenceId)
            put("lang", game.set.code)
            put("target", target)
        }
    }

    private fun render() {
        val idle = game.state == State.IDLE
        val running = game.state == State.RUNNING
        val paused = game.state == State.PAUSED
        for (id in langButtons.values) {
            langGroup.findViewById<View>(id)?.apply {
                isEnabled = idle
                alpha = if (idle) 1f else 0.4f
            }
        }
        btnStart.text = if (paused) "Resume" else "Start"
        setButtonEnabled(btnStart, idle || paused)
        setButtonEnabled(btnPause, running)
        setButtonEnabled(btnStop, running || paused)
        etTyped.isEnabled = running
        if (idle) {
            txtTarget.setTextColor(colorRemaining)
            txtTarget.text = "Press Start to begin."
        } else if (paused) {
            txtTarget.setTextColor(colorRemaining)
            txtTarget.text = game.currentTarget
        } else {
            val typed = etTyped.text?.toString().orEmpty()
            txtTarget.text = highlight(game.currentTarget, typed, evaluate(typed, game.currentTarget))
        }
        renderStats()
    }

    private fun renderStats() {
        if (game.state == State.IDLE) {
            txtStats.text = "Not recording."
            return
        }
        val ms = game.activeSessionMs(SystemClock.elapsedRealtime())
        val prefix = if (game.state == State.PAUSED) "Paused  ·  " else ""
        val speed = if (game.completed > 0 && ms > 0L) "  ·  %.0f wpm".format(Locale.US, wpm(game.totalChars, ms)) else ""
        txtStats.text = "$prefix${game.completed} done  ·  ${formatDuration(ms)}$speed"
    }

    private fun setButtonEnabled(button: Button, enabled: Boolean) {
        button.isEnabled = enabled
        button.alpha = if (enabled) 1f else 0.4f
    }

    private fun clearInput() {
        ignoreTextChange = true
        etTyped.setText("")
        ignoreTextChange = false
    }

    private fun focusInput() {
        etTyped.requestFocus()
        val imm = etTyped.context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(etTyped, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun scheduleTick() {
        stopTick()
        handler.postDelayed(tick, TICK_MS)
    }

    private fun stopTick() {
        handler.removeCallbacks(tick)
    }

    private fun notifyLogChanged() {
        handler.postDelayed({ onLogChanged() }, LOG_REFRESH_DELAY_MS)
    }

    private fun newId(): String = UUID.randomUUID().toString().take(8)

    enum class State { IDLE, RUNNING, PAUSED }

    data class Match(val matchedPrefix: Int, val hasMismatch: Boolean, val extraChars: Int, val complete: Boolean)

    data class Completion(val finishedTarget: String, val elapsedMs: Long, val wpm: Double, val nextTarget: String)

    data class Summary(val completed: Int, val totalChars: Int, val elapsedMs: Long)

    /** Shuffled sentence deck that avoids repeating any sentence until the full set is used. */
    class Deck(
        private val items: List<String>,
        private val shuffle: (List<String>) -> List<String> = { it.shuffled() }
    ) {
        private val queue = ArrayDeque<String>()
        private var last: String? = null

        fun next(): String {
            require(items.isNotEmpty()) { "Deck cannot be empty" }
            if (queue.isEmpty()) {
                val batch = shuffle(items).toMutableList()
                if (batch.size > 1 && batch.first() == last) {
                    val swap = batch[1]
                    batch[1] = batch[0]
                    batch[0] = swap
                }
                queue.addAll(batch)
            }
            val item = queue.removeFirst()
            last = item
            return item
        }
    }

    /** Pure-Kotlin session state machine for the typing mini-game. */
    class GameState(
        private val shuffle: (List<String>) -> List<String> = { it.shuffled() }
    ) {
        var state: State = State.IDLE
            private set
        var set: SentenceSet = SentenceSet.EN
            private set
        var currentTarget: String = ""
            private set
        var completed: Int = 0
            private set
        var totalChars: Int = 0
            private set

        private val decks = HashMap<SentenceSet, Deck>()
        private var sessionElapsedMs = 0L
        private var sentenceElapsedMs = 0L
        private var resumedAtMs = 0L

        fun setLanguage(next: SentenceSet): Boolean {
            if (state != State.IDLE) return false
            set = next
            return true
        }

        fun start(nowMs: Long): String {
            state = State.RUNNING
            completed = 0
            totalChars = 0
            sessionElapsedMs = 0L
            sentenceElapsedMs = 0L
            resumedAtMs = nowMs
            currentTarget = draw()
            return currentTarget
        }

        fun pause(nowMs: Long): Boolean {
            if (state != State.RUNNING) return false
            val delta = (nowMs - resumedAtMs).coerceAtLeast(0L)
            sessionElapsedMs += delta
            sentenceElapsedMs += delta
            state = State.PAUSED
            return true
        }

        fun resume(nowMs: Long): Boolean {
            if (state != State.PAUSED) return false
            resumedAtMs = nowMs
            state = State.RUNNING
            return true
        }

        fun stop(nowMs: Long): Summary? {
            if (state == State.IDLE) return null
            if (state == State.RUNNING) {
                sessionElapsedMs += (nowMs - resumedAtMs).coerceAtLeast(0L)
            }
            val summary = Summary(completed, totalChars, sessionElapsedMs)
            state = State.IDLE
            currentTarget = ""
            sentenceElapsedMs = 0L
            return summary
        }

        /** Advances to the next sentence only when [typed] matches [currentTarget]. */
        fun onTyped(typed: String, nowMs: Long): Completion? {
            if (state != State.RUNNING || !isComplete(typed, currentTarget)) return null
            val delta = (nowMs - resumedAtMs).coerceAtLeast(0L)
            val sentenceMs = sentenceElapsedMs + delta
            val finished = currentTarget
            sessionElapsedMs += delta
            sentenceElapsedMs = 0L
            resumedAtMs = nowMs
            completed++
            totalChars += finished.length
            val next = draw()
            currentTarget = next
            return Completion(finished, sentenceMs, wpm(finished.length, sentenceMs), next)
        }

        fun activeSessionMs(nowMs: Long): Long =
            sessionElapsedMs + if (state == State.RUNNING) (nowMs - resumedAtMs).coerceAtLeast(0L) else 0L

        private fun draw(): String = decks.getOrPut(set) { Deck(set.sentences, shuffle) }.next()
    }

    /** A set of sentences, and the next one when cycling. */
    enum class SentenceSet(val label: String, val code: String) {
        EN("English", "en"),
        FR("Français", "fr"),
        BOTH("EN+FR", "both");

        val sentences: List<String> get() = when (this) {
            EN -> EN_SENTENCES
            FR -> FR_SENTENCES
            BOTH -> BOTH_SENTENCES
        }

        /** Keyboard language preference `(isFrench, autoLanguage)` for this set (K-23). */
        val keyboardLanguage: Pair<Boolean, Boolean> get() = when (this) {
            EN -> false to false
            FR -> true to false
            BOTH -> false to true
        }

        fun next(): SentenceSet = entries[(ordinal + 1) % entries.size]
    }

    companion object {
        private const val TICK_MS = 500L
        private const val LOG_REFRESH_DELAY_MS = 250L

        /** Normalizes French no-break spaces and curly apostrophes while preserving length 1:1. */
        fun normalizeChars(text: String): String =
            text.replace('\u202F', ' ').replace('\u00A0', ' ').replace('’', '\'')

        fun normalizeComplete(text: String): String = normalizeChars(text).trim()

        fun isComplete(typed: String, target: String): Boolean =
            normalizeComplete(typed) == normalizeComplete(target)

        fun evaluate(typed: String, target: String): Match {
            val a = normalizeChars(typed).trimStart()
            val b = normalizeComplete(target)
            var i = 0
            val limit = min(a.length, b.length)
            while (i < limit && a[i] == b[i]) i++
            if (i == b.length && a.substring(b.length).isBlank()) {
                return Match(matchedPrefix = b.length, hasMismatch = false, extraChars = 0, complete = true)
            }
            val extra = (a.length - b.length).coerceAtLeast(0)
            return Match(matchedPrefix = i, hasMismatch = i < a.length, extraChars = extra, complete = false)
        }

        fun wpm(chars: Int, ms: Long): Double = if (ms > 0L) (chars / 5.0) / (ms / 60_000.0) else 0.0

        fun formatDuration(ms: Long): String {
            val totalSec = (ms / 1000L).coerceAtLeast(0L)
            return "%d:%02d".format(Locale.US, totalSec / 60, totalSec % 60)
        }

        val EN_SENTENCES = listOf(
            "I tried to call you yesterday but you didn't answer.",
            "Don't forget we are meeting tomorrow at noon.",
            "It's always slower when I type without looking.",
            "Can you send me the address before you leave?",
            "We should remember to buy milk and bread on the way home.",
            "I'm not sure the train will be on time tonight.",
            "Thanks for the help, I owe you one.",
            "The quick brown fox jumps over the lazy dog.",
            "Let me know when you're back so we can talk about it.",
            "What time does the movie start on Saturday?",
            "Watch out! The pavement is still wet near the corner.",
            "I'll bring a USB cable, two pens, and the printed PDF.",
            "They're parking their car over there by the entrance.",
            "Your jacket is on the chair if you're heading out now.",
            "The cat chased its shadow; it's been playful all morning.",
            "This route is shorter than the highway, then turns left.",
            "Her flight lands at 3:45 at gate #7 (terminal B).",
            "The total came to $42 after a 15% student discount.",
            "Please keep the contact list up-to-date before Monday.",
            "We booked a twenty-five-minute follow-up for Thursday.",
            "Check-in opens at 8:15, and breakfast runs until 10:00.",
            "Is it really necessary to rewrite the whole schedule?",
            "I'm definitely bringing a separate umbrella this week.",
            "We shouldn't leave the coffee mug on the keyboard.",
            "She wouldn't have missed it if the GPS had updated.",
            "Wait a second: did you save the draft before closing?",
            "The restaurant around the corner serves fresh broccoli soup.",
            "After a long-term project, a quiet weekend feels great.",
            "Pack my box with five dozen liquor jugs.",
            "Hold on... let me double-check the calendar for November.",
            "My brother works part-time at a well-known bakery in Seattle.",
            "Could you explain the difference between affect and effect?",
            "He said, \"Bring snacks, water, and a spare jacket.\"",
            "Routine maintenance starts tonight at midnight; expect a brief pause.",
            "One, two, three, four: count the boxes on the top shelf.",
            "Although I thought I knew the answer, I still checked the FAQ."
        )

        val FR_SENTENCES = listOf(
            "Aujourd'hui je voulais écrire sans erreurs.",
            "Mais c'est déjà l'heure de partir à l'école.",
            "J'ai oublié mes clés chez toi hier soir.",
            "Tu peux m'appeler quand tu arrives à la gare ?",
            "Ça fait longtemps qu'on ne s'est pas vus.",
            "Peut-être qu'on pourrait dîner ensemble vendredi.",
            "Il faut que je réponde à ce message avant ce soir.",
            "Qu'est-ce que tu veux faire ce week-end ?",
            "Je n'ai pas encore reçu le colis, c'est bizarre.",
            "On se retrouve devant le café à midi et demi.",
            "Merci beaucoup pour ton aide, à très bientôt.",
            "Attention ! Le sol vient tout juste d'être lavé.",
            "J'ai dû partir plus tôt à cause de la pluie.",
            "Bien sûr, on ira où tu préfères samedi matin.",
            "Tu es sûr qu'il a pris son parapluie ou son manteau ?",
            "Il a dit : « Bonjour ! Comment allez-vous ? »",
            "À Noël, ma sœur prépare un gâteau aux pommes et des œufs mimosa.",
            "Le TGV pour Lyon part à 18h30, voie 4 (SNCF).",
            "La place coûte 25 € avec une réduction de 10%.",
            "Il fait 19°C cet après-midi, avec un peu de vent.",
            "Prends une salade de maïs, du pain frais et du fromage.",
            "C'est un peu naïf, mais son idée me plaît vraiment.",
            "Nous sommes restés jusqu'au bout du spectacle hier.",
            "Lorsqu'il pleut en Bretagne, on voit souvent un arc-en-ciel.",
            "Puisqu'elle a fini, elle peut envoyer le fichier PDF.",
            "Le rendez-vous est fixé à mercredi ; note-le dans l'agenda.",
            "C'est-à-dire que nous avons vingt-quatre heures pour décider.",
            "Écoute bien : dix-sept, dix-huit, dix-neuf, vingt.",
            "Ces livres sont à lui, et ses cahiers sont sur la table.",
            "Elle n'a pas pu venir à la fête, mais elle envoie ses vœux.",
            "Mon cœur battait vite avant de monter sur scène !",
            "Le menu du jour est affiché là-bas, près de la fenêtre.",
            "J'ai fait un tour en canoë sur le lac en juillet.",
            "Zéro souci : envoie-moi un message dès que tu es prêt.",
            "Pourriez-vous confirmer votre présence avant le 12 janvier ?",
            "Portez ce vieux whisky au juge blond qui fume."
        )

        /** Sentences that mix English and French, for both languages at once (K-16). */
        val BOTH_SENTENCES = listOf(
            "On se voit tomorrow pour la réunion ?",
            "I'll send you le dossier ce soir.",
            "Can you check si le train part ?",
            "Merci for the help, à bientôt.",
            "The new version est beaucoup plus rapide.",
            "Je suis en retard, sorry, the bus was late.",
            "Let me know quand tu es prêt.",
            "We could go au cinéma vendredi soir.",
            "Peut-être next week, I'm really busy.",
            "On a trouvé a nice café near the park.",
            "Just wanted to say merci beaucoup pour hier !",
            "Comment tu fais to stay so calm during exams?",
            "Bon, I'll take the early flight instead.",
            "Super, on garde the same plan for Monday.",
            "Tu viens demain or should we wait?",
            "I'm not sure si j'ai encore les clés.",
            "C'est déjà fixed, you can test it now.",
            "Don't forget de fermer la fenêtre en partant.",
            "J'ai acheté fresh bread and du fromage au marché.",
            "She asked me, \"Tu veux un café ?\"",
            "Pour le dîner, I was thinking pasta or a quick soup.",
            "Bien sûr, we can reschedule to 4:30 if needed.",
            "You're right, ça n'a aucun sens d'attendre ici.",
            "Note that le bureau ferme à 17h00 ce vendredi.",
            "I've never been en Bretagne, mais j'aimerais beaucoup.",
            "D'accord, send me the link dès que possible.",
            "Le fichier PDF is attached; let me know if it opens.",
            "We're leaving at 8:00, alors mets ton réveil !",
            "Pause rapide : I need a glass of water.",
            "Il a pris a photo of the sunset before leaving.",
            "Actually, je préfère qu'on se retrouve devant la gare.",
            "What a great chance de revoir toute l'équipe !",
            "My sister loves Noël, mais elle déteste le froid.",
            "Attention ! The coffee is still très chaud.",
            "Entre nous, I think that menu looks amazing.",
            "J'ai dû cancel my trip, so I'm staying in Paris."
        )
    }
}
