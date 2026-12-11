package com.mirabelle.keyboard.engine

import java.io.File
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue

/**
 * The full generated dictionaries for the tests that need them. With the seed files in the repo
 * those tests are skipped, unless MIRABELLE_FULL_DATA=1 (set in CI), which makes missing data a
 * failure: a green CI run has always checked them.
 */
object FullData {
    private val dirs = listOfNotNull(System.getenv("MIRABELLE_DICT_DIR"), "src/main/res/raw", "app/src/main/res/raw")

    val required: Boolean get() = System.getenv("MIRABELLE_FULL_DATA") == "1"

    fun file(name: String): File? = dirs.map { File(it, name) }.firstOrNull { it.exists() }

    /** The words of `<lang>_words.txt`, or null when only the seed file is there. */
    fun words(lang: String): List<WordEntry>? {
        val entries = file("${lang}_words.txt")?.readLines()?.mapNotNull { line ->
            val parts = line.split('\t')
            parts.getOrNull(1)?.trim()?.toIntOrNull()?.let { WordEntry(parts[0].trim(), it) }
        } ?: return null
        return entries.takeIf { it.size >= 5000 }
    }

    /** Skips the test when [present] is false, or fails it when the data is required. */
    fun assume(what: String, present: Boolean) {
        if (!present && required) fail("$what missing, and MIRABELLE_FULL_DATA=1")
        assumeTrue("$what not generated", present)
    }

    /** English and French predictors that know each other's words, as on the phone. */
    val pair: Pair<DeterministicPredictor, DeterministicPredictor>? by lazy {
        val e = words("en") ?: return@lazy null
        val f = words("fr") ?: return@lazy null
        val en = DeterministicPredictor().apply { loadDictionary(e) }
        val fr = DeterministicPredictor().apply { loadDictionary(f) }
        en.isForeignWord = { fr.isWordWithElision(it, elision = true) }
        fr.isForeignWord = { en.isWord(it) }
        en to fr
    }
}
