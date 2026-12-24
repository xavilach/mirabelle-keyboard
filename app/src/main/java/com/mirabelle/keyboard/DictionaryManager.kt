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
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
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
        // Words given before the dictionaries were loaded are shared out again: each language's own words count.
        synchronized(personalLock) { applyPersonal() }
        isLoaded = true
    }

    /** The personal dictionary (W-16 to W-19), as last read from or written to its file. */
    private var personal = PersonalWords()

    /** The revision when [personal] was read or written; -1 before the first read. */
    private var seenVersion = -1L

    /** The file's (lastModified, length) when [personal] was read; catches out-of-process changes. */
    private var seenStamp: Pair<Long, Long> = -2L to -2L

    /**
     * Reads the personal dictionary again if its file changed (Settings edits it), for both
     * predictors. False when the file could not be read: the words last read stay in use.
     */
    fun refreshPersonal(): Boolean {
        synchronized(personalLock) {
            val file = personalFile(context)
            val version = personalVersion.get()
            val stamp = if (file.exists()) file.lastModified() to file.length() else -1L to -1L
            if (version == seenVersion && stamp == seenStamp) return true
            personal = runCatching { readPersonalLocked(context) }.getOrElse { return false }
            seenVersion = version
            seenStamp = stamp
            applyPersonal()
            return true
        }
    }

    /**
     * [token] was committed [how] in the field opened at [field] (W-16): counts it, and learns it
     * when the rule says so. Returns the word learnt, or null. Nothing is counted while the file
     * cannot be read, so it is never overwritten with less. Called off the main thread.
     */
    fun learn(token: String, how: Commit, field: Long, elision: Boolean): Learnt? = synchronized(personalLock) {
        if (!refreshPersonal()) return null
        val before = personal.serialize()
        val learnt = personal.committed(token, how, field, elision) { enPredictor.isWord(it) || frPredictor.isWord(it) }
        if (learnt != null) applyPersonal()
        val after = personal.serialize()
        if (after != before) {
            runCatching { writePersonalLocked(context, after) }
            seenVersion = personalVersion.get()
            val file = personalFile(context)
            seenStamp = if (file.exists()) file.lastModified() to file.length() else -1L to -1L
        }
        learnt
    }

    private fun applyPersonal() {
        val words = personal.words
        enPredictor.setPersonal(words, other = frPredictor)
        frPredictor.setPersonal(words, other = enPredictor)
    }

    /** Series continue (N-4) when on (Settings → Developer). */
    @Volatile
    var series: Boolean = false
        set(on) {
            field = on
            applySeries()
        }

    /** The Correction setting's Space rule (W-13), for both languages. */
    @Volatile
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
        private val personalLock = Any()
        private val personalVersion = AtomicLong(0L)

        /** Kept out of Android backups and of the usage log export (W-19). */
        fun personalFile(context: Context) = File(context.noBackupFilesDir, "personal_words.tsv")

        /** The stored words, for showing them; none when the file cannot be read. */
        fun readPersonal(context: Context): PersonalWords = synchronized(personalLock) {
            runCatching { readPersonalLocked(context) }.getOrElse { PersonalWords() }
        }

        /**
         * Reads the personal dictionary, applies [mutate] and stores the result, as one step no
         * other change can come between (W-19). False when it could not be read or stored; the
         * file is then as it was.
         */
        fun editPersonal(context: Context, mutate: (PersonalWords) -> Unit): Boolean = synchronized(personalLock) {
            runCatching {
                val words = readPersonalLocked(context)
                val before = words.serialize()
                mutate(words)
                val after = words.serialize()
                if (after != before) writePersonalLocked(context, after)
            }.isSuccess
        }

        private fun readPersonalLocked(context: Context): PersonalWords {
            val file = personalFile(context)
            if (!file.exists()) return PersonalWords()
            return PersonalWords.parse(file.readText())
        }

        /** Replaces the whole file at once, through a temp file; throws when it cannot. */
        private fun writePersonalLocked(context: Context, text: String) {
            val file = personalFile(context)
            file.parentFile?.mkdirs()
            val tmp = File(file.path + ".tmp")
            try {
                tmp.writeText(text)
                if (!tmp.renameTo(file)) throw IOException("Could not replace ${file.name}")
                personalVersion.incrementAndGet()
            } finally {
                tmp.delete()
            }
        }
    }
}
