package com.mirabelle.keyboard

import android.os.SystemClock
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import java.util.UUID
import kotlin.math.min

/**
 * Typing test, in Settings → Developer (K-23): a sentence to type, the field, the set
 * (English, Français or EN+FR, [SentenceSet]), New sentence and Done. The target, the result and the
 * timing go into the usage log as "test_start" / "test_end" (logged when typing starts, so
 * opening the app logs nothing). The keyboard logs every tap in between.
 */
class TypingTest(
    private val logger: UsageLogger,
    private val txtTarget: TextView,
    private val etTyped: EditText,
    private val txtResult: TextView,
    private val btnLang: Button,
    btnNext: Button,
    btnDone: Button
) {
    private var set = SentenceSet.EN
    private var target = ""
    private var testId = ""
    private var startedAt = 0L
    private var started = false

    init {
        btnLang.setOnClickListener {
            set = set.next()
            btnLang.text = set.label
            newSentence()
        }
        btnNext.setOnClickListener { newSentence() }
        btnDone.setOnClickListener { finishTest() }
        etTyped.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                if (!started && !s.isNullOrEmpty()) {
                    started = true
                    startedAt = SystemClock.elapsedRealtime()
                    logger.logFromApp("test_start") {
                        put("id", testId)
                        put("lang", set.name.lowercase())
                        put("target", target)
                    }
                }
            }
        })
        newSentence(focus = false)
    }

    private fun newSentence(focus: Boolean = true) {
        val pool = set.sentences
        var next = pool.random()
        if (pool.size > 1) while (next == target) next = pool.random()
        target = next
        testId = UUID.randomUUID().toString().take(8)
        started = false
        txtTarget.text = target
        txtResult.text = ""
        etTyped.setText("")
        if (focus) etTyped.requestFocus()
    }

    private fun finishTest() {
        if (!started) return
        val typed = etTyped.text.toString().trim()
        val elapsedMs = if (started) SystemClock.elapsedRealtime() - startedAt else 0L
        val charErrors = levenshtein(typed, target)
        val wpm = if (elapsedMs > 0) (typed.length / 5.0) / (elapsedMs / 60000.0) else 0.0

        val targetWords = target.split(" ")
        val typedWords = typed.split(Regex("\\s+"))
        val wrongWords = targetWords.indices.filter { i -> typedWords.getOrNull(i) != targetWords[i] }
            .map { i -> "${targetWords[i]} → ${typedWords.getOrNull(i) ?: "∅"}" }

        logger.logFromApp("test_end") {
            put("id", testId)
            put("target", target)
            put("typed", typed)
            put("ms", elapsedMs)
            put("charErrors", charErrors)
            put("wpm", wpm)
        }

        txtResult.text = buildString {
            append("%.0f wpm, %d %s".format(wpm, charErrors, if (charErrors == 1) "error" else "errors"))
            wrongWords.forEach { append("\n$it") }
        }
    }

    private fun levenshtein(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = min(min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            prev = cur
        }
        return prev[b.length]
    }

    /** A set of sentences, and the next one the button goes to. */
    enum class SentenceSet(val label: String) {
        EN("English"),
        FR("Français"),
        BOTH("EN+FR");

        val sentences: List<String> get() = when (this) {
            EN -> EN_SENTENCES
            FR -> FR_SENTENCES
            BOTH -> BOTH_SENTENCES
        }

        fun next(): SentenceSet = entries[(ordinal + 1) % entries.size]
    }

    companion object {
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
            "My phone keeps changing the words I write.",
            "What time does the movie start on Saturday?",
            "Without a doubt this is the best keyboard I have used."
        )
        val FR_SENTENCES = listOf(
            "Aujourd'hui je voulais écrire sans erreurs.",
            "C'est pénible quand le clavier change mes mots.",
            "Mais c'est déjà l'heure de partir à l'école.",
            "J'ai oublié mes clés chez toi hier soir.",
            "Tu peux m'appeler quand tu arrives à la gare ?",
            "Ça fait longtemps qu'on ne s'est pas vus.",
            "Peut-être qu'on pourrait dîner ensemble vendredi.",
            "Il faut que je réponde à ce message avant ce soir.",
            "Qu'est-ce que tu veux faire ce week-end ?",
            "Je n'ai pas encore reçu le colis, c'est bizarre.",
            "On se retrouve devant le café à midi et demi.",
            "Merci beaucoup pour ton aide, à très bientôt."
        )

        /** Sentences that switch language halfway, for both languages at once (K-16). */
        val BOTH_SENTENCES = listOf(
            "On se voit tomorrow pour le meeting ?",
            "I'll send you le dossier ce soir.",
            "C'est un bug, I will fix it tomorrow.",
            "Can you check si le build passe ?",
            "Merci for the help, à bientôt.",
            "The new version est beaucoup plus rapide.",
            "Je suis en retard, sorry, the train was late.",
            "Tu as vu the message I sent this morning ?",
            "Let me know quand tu es prêt.",
            "J'ai déjà fixed the problem with the update.",
            "We could go au cinéma vendredi soir.",
            "Peut-être next week, I'm really busy."
        )
    }
}
