package com.mirabelle.keyboard.engine

import java.util.Locale

/** How a word was committed, as far as learning it goes (W-16). */
enum class Commit {
    /** Committed unchanged right after Backspace undid Space's correction of it. */
    UNDONE,

    /** Its `"typed"` chip was tapped. */
    TYPED_CHIP,

    /** Committed as typed, with no correction shown. */
    PLAIN
}

/** A word just learnt, and why: `via` of the usage log's `learn` event. */
data class Learnt(val word: String, val via: String)

/**
 * The personal dictionary (W-16 to W-19): the words learnt on the phone, and the words not
 * learnt yet with the fields they were typed in. Pure: the service stores [serialize]'s text
 * and gives [words] to the predictors ([DeterministicPredictor.setPersonal]).
 */
class PersonalWords {
    /** Learnt words: lower case -> spelling. */
    private val learnt = HashMap<String, String>()

    /** Words counted towards [TuningConfig.LEARN_REPEAT_FIELDS]: lower case -> fields, oldest first. */
    private val pending = LinkedHashMap<String, Pending>()

    private class Pending(val spelling: String, val fields: List<Long>)

    /** The learnt words, A to Z. */
    val words: List<String> get() = learnt.values.sortedWith(compareBy({ it.lowercase(Locale.ROOT) }, { it }))

    /** The words counted towards the repeat rule, oldest first (for tests and the file). */
    val counted: List<String> get() = pending.values.map { it.spelling }

    fun contains(word: String): Boolean = keyOf(word) in learnt

    /**
     * [token] was committed [how], in the field that opened at [field]. [isWord]: the word is in
     * the English or the French dictionary. [elision]: a French elision in front is left out.
     * Returns the word learnt, or null.
     */
    fun committed(token: String, how: Commit, field: Long, elision: Boolean, isWord: (String) -> Boolean): Learnt? {
        val word = learnable(token, elision) ?: return null
        val key = word.lowercase(Locale.ROOT)
        if (key in learnt || isWord(word)) return null
        when (how) {
            Commit.UNDONE -> return learn(word, "undo")
            Commit.TYPED_CHIP -> return learn(word, "typed_chip")
            Commit.PLAIN -> Unit
        }
        val fields = pending.remove(key)?.fields ?: emptyList()
        val seen = if (field in fields) fields else fields + field
        if (seen.size >= TuningConfig.LEARN_REPEAT_FIELDS) return learn(word, "repeat")
        pending[key] = Pending(word, seen)
        while (pending.size > TuningConfig.LEARN_PENDING_MAX) pending.remove(pending.keys.first())
        return null
    }

    /** Adds [token] as typed in Settings (W-18); the word added, or null when it cannot be one. */
    fun add(token: String): String? {
        val word = learnable(token, elision = false, keepCase = true) ?: return null
        if (word.lowercase(Locale.ROOT) in learnt) return null
        return learn(word, "added").word
    }

    /** Forgets [word]; true when it was learnt. */
    fun forget(word: String): Boolean = learnt.remove(keyOf(word)) != null

    /** Forgets every word and every count. */
    fun clear() {
        learnt.clear()
        pending.clear()
    }

    private fun learn(word: String, via: String): Learnt {
        val key = word.lowercase(Locale.ROOT)
        pending.remove(key)
        learnt[key] = word
        return Learnt(word, via)
    }

    /** The file's text (W-19): `learnt<TAB>word` lines A to Z, then `typed<TAB>word<TAB>fields` oldest first. */
    fun serialize(): String = buildString {
        for (w in words) append(LEARNT).append('\t').append(w).append('\n')
        for (p in pending.values) {
            append(TYPED).append('\t').append(p.spelling).append('\t').append(p.fields.joinToString(",")).append('\n')
        }
    }

    companion object {
        private const val LEARNT = "learnt"
        private const val TYPED = "typed"

        /** Longest word kept: anything longer is not a word typed on purpose. */
        const val MAX_LETTERS = 40

        /** The French elisions, without their apostrophe: what stands in front of a word ("l'aib" -> "aib"). */
        internal val ELISIONS = setOf("l", "d", "j", "m", "n", "s", "t", "c", "qu", "jusqu", "lorsqu", "puisqu", "quoiqu")

        private fun keyOf(word: String): String = word.trim().replace('’', '\'').lowercase(Locale.ROOT)

        /** Reads [serialize]'s text; a line it cannot read is skipped. */
        fun parse(text: String): PersonalWords {
            val p = PersonalWords()
            for (line in text.lineSequence()) {
                val parts = line.split('\t')
                val word = parts.getOrNull(1)?.let { learnable(it, elision = false, keepCase = true) } ?: continue
                when {
                    parts[0] == LEARNT && parts.size == 2 -> p.learnt[word.lowercase(Locale.ROOT)] = word
                    parts[0] == TYPED && parts.size == 3 -> {
                        val fields = parts[2].split(',').mapNotNull { it.toLongOrNull() }.distinct()
                        if (fields.isNotEmpty()) p.pending[word.lowercase(Locale.ROOT)] = Pending(word, fields)
                    }
                }
            }
            for (key in p.learnt.keys) p.pending.remove(key)
            while (p.pending.size > TuningConfig.LEARN_PENDING_MAX) p.pending.remove(p.pending.keys.first())
            return p
        }

        /**
         * The word [token] would be learnt as, or null when it cannot be learnt: at least 2
         * letters, no digits, only letters with `'` or `-` inside. Unless [keepCase], a capital
         * on the first letter only is dropped ("Aib" -> "aib", "iPhone" and "NASA" stay); ’ is
         * spelled '.
         */
        fun learnable(token: String, elision: Boolean, keepCase: Boolean = false): String? {
            var word = token.trim().replace('’', '\'')
            if (elision) {
                val i = word.indexOf('\'')
                if (i > 0 && word.substring(0, i).lowercase(Locale.ROOT) in ELISIONS) word = word.substring(i + 1)
            }
            if (word.length > MAX_LETTERS || word.count { it.isLetter() } < 2) return null
            if (!word.first().isLetter() || !word.last().isLetter()) return null
            if (word.any { !it.isLetter() && it != '\'' && it != '-' }) return null
            val rest = word.substring(1)
            return if (!keepCase && word.first().isUpperCase() && rest == rest.lowercase(Locale.ROOT)) {
                word.lowercase(Locale.ROOT)
            } else {
                word
            }
        }
    }
}
