package com.mirabelle.keyboard.engine

/**
 * French accent fixes that need the word before: "a" and "à", "du" and "dû" are all real
 * words, so the dictionary alone cannot tell which was meant. Only pairs that are never
 * right without the accent are handled, and only once the next word is typed:
 *
 *  - "a" + a set phrase word or an infinitive -> "à" ("a côté" -> "à côté", "a faire" ->
 *    "à faire"), unless a subject comes just before ("il a ...").
 *  - "<avoir> du" + an infinitive -> "dû" ("j'ai du dormir" -> "j'ai dû dormir").
 *  - "ou" after "là", "par", "partout", "n'importe" -> "où"; "d'ou", "jusqu'ou" -> "d'où", "jusqu'où".
 *  - "sur" -> "sûr" in "bien sur" (unless an article follows: "bien sur la table"), and after
 *    "pas" or a form of "être" when "que" or "de" follows ("je suis sur que" -> "sûr que").
 *
 * The fix is offered like any other correction: shown on the strip and on the Space key
 * before Space is pressed, and Backspace right after puts back what was typed.
 * Pure Kotlin, no Android, so it is unit tested.
 */
object ContextAccents {

    /** Replace [oldPrefix] (the previous word and its space, as typed) by [newPrefix]. */
    data class Fix(val oldPrefix: String, val newPrefix: String)

    /**
     * [before]: the text just before the word being typed (it ends with the space that
     * separates them); [typed]: that word; [isWord]: the French dictionary.
     */
    fun pairFix(before: String, typed: String, isWord: (String) -> Boolean): Fix? {
        if (!before.endsWith(" ") || before.endsWith("  ")) return null
        val words = before.trimEnd().split(' ').filter { it.isNotEmpty() }
        val prev = words.lastOrNull() ?: return null
        val prevPrev = words.getOrNull(words.size - 2)?.let { afterElision(it.lowercase()) }
        val next = typed.lowercase()

        if (prev == "a" || prev == "A") {
            if (prevPrev != null && prevPrev in SUBJECTS) return null
            if (next in A_PHRASES || isInfinitive(next, isWord)) {
                return Fix("$prev ", if (prev == "A") "À " else "à ")
            }
        }
        if (prev.equals("du", ignoreCase = true) &&
            prevPrev != null &&
            prevPrev in AVOIR &&
            isInfinitive(next, isWord)
        ) {
            return Fix("$prev ", if (prev[0].isUpperCase()) "Dû " else "dû ")
        }
        val prevLower = prev.lowercase()
        if (prevLower == "ou" && prevPrev != null && prevPrev in OU_PLACE) {
            return Fix("$prev ", accentLast(prev, 'ù') + " ")
        }
        if (prevLower == "d'ou" || prevLower == "jusqu'ou") {
            return Fix("$prev ", accentLast(prev, 'ù') + " ")
        }
        if (prevLower == "sur" && prevPrev != null) {
            val sure = when {
                prevPrev == "bien" -> next !in DETERMINERS && !next.startsWith("l'")
                prevPrev == "pas" || prevPrev in ETRE ->
                    next == "que" ||
                        next == "de" ||
                        next.startsWith("qu'") ||
                        next.startsWith("d'")
                else -> false
            }
            if (sure) return Fix("$prev ", prev.substring(0, 1) + (if (prev[1].isUpperCase()) "Û" else "û") + prev.substring(2) + " ")
        }
        return null
    }

    /** "ou" -> "où", "D'ou" -> "D'où": the last letter gets the accent, case kept. */
    private fun accentLast(word: String, accented: Char): String =
        word.dropLast(1) + if (word.last().isUpperCase()) accented.uppercaseChar() else accented

    /** "j'ai" -> "ai", "qu'il" -> "il". */
    private fun afterElision(w: String): String {
        val i = maxOf(w.lastIndexOf('\''), w.lastIndexOf('’'))
        return if (i in 0 until w.lastIndex) w.substring(i + 1) else w
    }

    fun isInfinitive(w: String, isWord: (String) -> Boolean): Boolean =
        w.length >= 4 && INFINITIVE_ENDINGS.any { w.endsWith(it) } && w !in NOT_INFINITIVES && isWord(w)

    private val INFINITIVE_ENDINGS = listOf("er", "ir", "re", "oir")

    /** Words after which "a" is the verb ("il a ..."). */
    private val SUBJECTS = setOf("il", "elle", "on", "qui", "ça", "ca", "cela", "ce", "y", "tout", "personne", "rien")

    private val AVOIR = setOf(
        "ai", "as", "a", "avons", "avez", "ont", "avais", "avait", "avions", "aviez", "avaient",
        "aurai", "auras", "aura", "aurons", "aurez", "auront",
        "aurais", "aurait", "aurions", "auriez", "auraient", "aie", "aies", "ait", "ayons", "ayez", "aient", "avoir"
    )

    /** Words after which "ou" is the place/time "où" ("là où", "par où", "n'importe où"). */
    private val OU_PLACE = setOf("là", "par", "partout", "importe")

    private val ETRE =
        setOf(
            "suis", "es", "est", "sommes", "êtes", "sont", "étais", "était", "étions", "étiez", "étaient",
            "serai", "sera", "serais", "serait", "être", "soit", "sois"
        )

    /** After "bien sur", these mean the preposition "sur" ("bien sur la table"). */
    private val DETERMINERS = setOf(
        "le", "la", "les", "un", "une", "des", "ce", "cet", "cette", "ces", "mon", "ma", "mes",
        "ton", "ta", "tes", "son", "sa", "ses", "notre", "nos", "votre", "vos", "leur", "leurs",
        "lui", "elle", "eux", "moi", "toi", "nous", "vous", "place", "internet"
    )

    /** Words that follow "à" in set phrases (and never the verb "a"). */
    private val A_PHRASES = setOf(
        "côté", "cause", "travers", "peine", "peu", "nouveau", "part", "droite", "gauche",
        "condition", "propos", "moins", "pied", "temps", "mesure", "priori", "posteriori",
        "jamais", "demain", "bientôt", "toi", "moi", "lui", "eux", "elles", "nous", "vous",
        "chaque", "chacun", "plusieurs", "quel", "quelle", "quels", "quelles", "partir",
        "vélo", "cheval", "midi", "minuit", "Paris", "paris", "la", "l'", "ma", "ta", "sa",
        "mon", "ton", "son", "notre", "votre", "leur", "leurs", "ces", "cette", "cet", "ce"
    )

    /** Common words with an infinitive ending that are not verbs. */
    private val NOT_INFINITIVES = setOf(
        "hier", "cher", "fier", "mer", "fer", "hiver", "premier", "dernier", "entier", "léger",
        "plaisir", "désir", "avenir", "souvenir", "loisir", "soir", "noir", "espoir", "miroir",
        "couloir", "trottoir", "frère", "père", "mère", "autre", "notre", "votre", "lettre",
        "livre", "libre", "centre", "contre", "entre", "ordre", "nombre", "membre", "titre",
        "prière", "manière", "matière", "lumière", "guerre", "terre", "pierre", "verre", "genre",
        "quatre", "propre", "chambre", "ombre", "rivière", "carrière", "frontière", "première",
        "dernière", "chaire", "affaire", "salaire", "histoire", "gloire", "mémoire", "victoire",
        "foire", "poire", "boire_", "dossier", "papier", "métier", "quartier", "chantier",
        "panier", "escalier", "janvier", "février", "monsieur", "messieurs", "acier", "bouclier",
        "pire", "sire", "empire", "navire", "cire", "lire_", "rire_", "sourire", "désert",
        "super", "laser", "poker", "user", "power", "timer", "hacker", "leader", "manager",
        "never", "over", "ever", "other", "water", "after", "under", "paper", "letter",
        "nature", "culture", "voiture", "aventure", "structure", "lecture", "écriture", "ouverture",
        "heure", "beurre", "meilleure", "intérieure", "extérieure", "supérieure", "mesure",
        "année", "barre", "tour", "jour", "amour", "retour", "pour", "four", "cour", "sur",
        "leur", "fleur", "peur", "coeur", "cœur", "soeur", "sœur", "valeur", "couleur",
        "ailleurs", "plusieurs"
    )
}
