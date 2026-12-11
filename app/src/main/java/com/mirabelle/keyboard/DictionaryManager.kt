package com.mirabelle.keyboard

import android.content.Context
import androidx.annotation.RawRes
import com.mirabelle.keyboard.engine.AutoLanguage
import com.mirabelle.keyboard.engine.DeterministicPredictor
import com.mirabelle.keyboard.engine.NextWordModel
import com.mirabelle.keyboard.engine.Sequences
import com.mirabelle.keyboard.engine.SpaceRule
import com.mirabelle.keyboard.engine.WordEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class DictionaryManager(private val context: Context) {
    val enPredictor = DeterministicPredictor()
    val frPredictor = DeterministicPredictor()

    @Volatile
    var isLoaded: Boolean = false
        private set

    suspend fun preload() = withContext(Dispatchers.IO) {
        val enId = context.resources.getIdentifier("en_words", "raw", context.packageName)
        val frId = context.resources.getIdentifier("fr_words", "raw", context.packageName)
        if (enId != 0) enPredictor.loadDictionary(parseRaw(enId))
        if (frId != 0) frPredictor.loadDictionary(parseRaw(frId))
        // Next-word chains (built in CI from Tatoeba; absent with the seed files).
        enPredictor.nextWords = loadChain("en_next", Sequences.EN)
        frPredictor.nextWords = loadChain("fr_next", Sequences.FR)
        applySeries()
        // Space never corrects a word of the other language ; suggestions stay separate.
        enPredictor.isForeignWord = { frPredictor.isWordWithElision(it, elision = true) }
        frPredictor.isForeignWord = { enPredictor.isWord(it) }
        isLoaded = true
    }

    /** Series continue (N-4) when on (Settings → Developer). */
    @Volatile
    var series: Boolean = false
        set(on) {
            field = on
            applySeries()
        }

    /** The Correction setting's Space rule (W-13), for both languages. */
    var spaceRule: SpaceRule = SpaceRule.NORMAL
        set(rule) {
            field = rule
            enPredictor.spaceRule = rule
            frPredictor.spaceRule = rule
        }

    private fun applySeries() {
        enPredictor.nextWords?.series = if (series) Sequences.EN else emptyList()
        frPredictor.nextWords?.series = if (series) Sequences.FR else emptyList()
    }

    private fun loadChain(name: String, series: List<List<String>>): NextWordModel {
        val model = NextWordModel(series)
        val id = context.resources.getIdentifier(name, "raw", context.packageName)
        if (id != 0) context.resources.openRawResource(id).bufferedReader().useLines { model.load(it) }
        return model
    }

    private fun parseRaw(@RawRes resId: Int): List<WordEntry> =
        context.resources.openRawResource(resId).bufferedReader().useLines { lines ->
            lines.mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size == 2) {
                    parts[1].trim().toIntOrNull()?.let { freq ->
                        WordEntry(parts[0].trim(), freq)
                    }
                } else {
                    null
                }
            }.toList()
        }

    fun predictor(french: Boolean) = if (french) frPredictor else enPredictor

    /** Auto language: one dictionary per word, chosen per word (K-16). */
    val auto by lazy { AutoLanguage(enPredictor, frPredictor) }
}
