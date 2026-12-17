package com.mirabelle.keyboard.engine

import java.util.Locale

/**
 * Fixed series where the next word is certain once two in a row were typed: counting, days,
 * months, ordinals. "one two three four five six" -> seven, "lundi mardi" -> mercredi.
 * Deterministic rules, checked before the Markov chain, which rarely saw long series.
 */
object Sequences {

    private fun list(s: String) = s.trim().split(Regex("\\s+"))

    val EN: List<List<String>> = listOf(
        list(
            "one two three four five six seven eight nine ten eleven twelve thirteen fourteen fifteen " +
                "sixteen seventeen eighteen nineteen twenty"
        ),
        list("first second third fourth fifth sixth seventh eighth ninth tenth"),
        list("monday tuesday wednesday thursday friday saturday sunday monday tuesday"),
        list("january february march april may june july august september october november december january february"),
        list("spring summer autumn winter spring summer")
    )

    val FR: List<List<String>> = listOf(
        list("un deux trois quatre cinq six sept huit neuf dix onze douze treize quatorze quinze seize dix-sept dix-huit dix-neuf vingt"),
        list("premier deuxième troisième quatrième cinquième sixième septième huitième neuvième dixième"),
        list("lundi mardi mercredi jeudi vendredi samedi dimanche lundi mardi"),
        list("janvier février mars avril mai juin juillet août septembre octobre novembre décembre janvier février"),
        list("printemps été automne hiver printemps été")
    )

    /**
     * The next item when the last two words of [context] (oldest first) are consecutive items
     * of one series, else null. One word alone is not enough ("one" is rarely counting).
     */
    fun next(context: List<String>?, series: List<List<String>>): String? {
        if (context == null || context.size < 2) return null
        val a = context[context.size - 2].lowercase(Locale.ROOT)
        val b = context.last().lowercase(Locale.ROOT)
        for (s in series) {
            for (i in 0 until s.size - 2) {
                if (s[i] == a && s[i + 1] == b) return s[i + 2]
            }
        }
        return null
    }
}
