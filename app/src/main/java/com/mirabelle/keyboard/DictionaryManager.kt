package com.mirabelle.keyboard

import android.content.Context
import androidx.annotation.RawRes
import com.mirabelle.keyboard.engine.AutoLanguage
import com.mirabelle.keyboard.engine.Commit
import com.mirabelle.keyboard.engine.DeterministicPredictor
import com.mirabelle.keyboard.engine.Learnt
import com.mirabelle.keyboard.engine.NextWordModel
import com.mirabelle.keyboard.engine.PersonalWords
import com.mirabelle.keyboard.engine.Sequences
import com.mirabelle.keyboard.engine.SpaceRule
import com.mirabelle.keyboard.engine.WordEntry
import java.io.File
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
        refreshPersonal()
        isLoaded = true
    }

    /** The personal dictionary (W-16 to W-19), as last read from or written to its file. */
    private var personal = PersonalWords()

    /** The file's modification time when [personal] was read or written; -2 before the first read. */
    private var personalStamp = -2L

    /** Reads the personal dictionary again if its file changed (Settings edits it), for both predictors. */
    @Synchronized
    fun refreshPersonal() {
        val file = personalFile(context)
        val stamp = if (file.exists()) file.lastModified() else -1L
        if (stamp == personalStamp) return
        personalStamp = stamp
        personal = readPersonal(context)
        applyPersonal()
    }

    /**
     * [token] was committed [how] in the field opened at [field] (W-16): counts it, and learns it
     * when the rule says so. Returns the word learnt, or null. Called off the main thread.
     */
    @Synchronized
    fun learn(token: String, how: Commit, field: Long, elision: Boolean): Learnt? {
        refreshPersonal()
        val before = personal.serialize()
        val learnt = personal.committed(token, how, field, elision) { enPredictor.isWord(it) || frPredictor.isWord(it) }
        if (learnt != null) applyPersonal()
        if (personal.serialize() != before) {
            writePersonal(context, personal)
            personalStamp = personalFile(context).lastModified()
        }
        return learnt
    }

    private fun applyPersonal() {
        val words = personal.words
        enPredictor.setPersonal(words)
        frPredictor.setPersonal(words)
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

    companion object {
        /** Kept out of Android backups and of the usage log export (W-19). */
        fun personalFile(context: Context) = File(context.noBackupFilesDir, "personal_words.tsv")

        fun readPersonal(context: Context): PersonalWords {
            val file = personalFile(context)
            if (!file.exists()) return PersonalWords()
            return runCatching { PersonalWords.parse(file.readText()) }.getOrElse { PersonalWords() }
        }

        /** Writes the whole file at once (a new file renamed over the old), so a reader never sees half of it. */
        fun writePersonal(context: Context, words: PersonalWords) {
            val file = personalFile(context)
            val tmp = File(file.parentFile, file.name + ".tmp")
            runCatching {
                tmp.writeText(words.serialize())
                if (!tmp.renameTo(file)) {
                    file.writeText(words.serialize())
                    tmp.delete()
                }
            }
        }
    }
}
