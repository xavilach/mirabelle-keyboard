package com.mirabelle.keyboard.engine

import java.util.Locale

/**
 * French accent fixes that need the word before: "a" and "à", "du" and "dû" are all real
 * words, so the dictionary alone cannot tell which was meant. Only pairs that are never
 * right without the accent are handled, and only once the next word is typed:
 *
 *  - "a" + a set phrase word or an infinitive -> "à" ("a côté" -> "à côté", "a faire" ->
 *    "à faire"), unless a subject or a pronoun comes just before ("il a ...", "il nous a ...").
 *    Words that follow the verb as well ("a peu", "a plusieurs") only at the start of a clause
 *    ("A quelle heure"), where "a" cannot be the verb.
 *  - "<avoir> du" + an infinitive -> "dû" ("j'ai du dormir" -> "j'ai dû dormir").
 *  - "ou" after "là", "par", "partout", "n'importe" -> "où" (not "partout ou presque"); "d'ou", "jusqu'ou" -> "d'où", "jusqu'où".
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
        val line = before.substring(before.lastIndexOf('\n') + 1)
        val words = line.trimEnd().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val prev = words.lastOrNull() ?: return null
        val prevPrev = words.getOrNull(words.size - 2)?.let { afterElision(it.lowercase(Locale.ROOT)) }
        val next = typed.lowercase(Locale.ROOT).replace('’', '\'')

        if (prev == "a" || prev == "A") {
            if (prevPrev != null && prevPrev in BEFORE_VERB_A) return null
            val clauseStart = prevPrev == null || prevPrev.last() in CLAUSE_END
            if (next in A_PHRASES || (clauseStart && next in A_PHRASES_AT_START) || isInfinitive(next, isWord)) {
                return Fix("$prev ", if (prev == "A") "À " else "à ")
            }
        }
        if (prev.equals("du", ignoreCase = true) &&
            prevPrev != null &&
            prevPrev in AVOIR &&
            next !in NOUN_INFINITIVES &&
            isInfinitive(next, isWord)
        ) {
            return Fix("$prev ", accentLast(prev, 'û') + " ")
        }
        val prevLower = prev.lowercase(Locale.ROOT).replace('’', '\'')
        if (prevLower == "ou" && prevPrev != null && prevPrev in OU_PLACE && !(prevPrev == "partout" && next == "presque")) {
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

    /**
     * [w] is an infinitive. The endings alone do not tell: "encore", "octobre", "pouvoir" and
     * "papier" have them too. An "-er" verb also has its participle in the dictionary
     * ("manger", "mangé"); the "-ir" and "-re" verbs are listed.
     */
    fun isInfinitive(w: String, isWord: (String) -> Boolean): Boolean = when {
        w.endsWith("er") -> w.length >= 4 && w !in NOT_ER_VERBS && isWord(w) && isWord(w.dropLast(2) + "é")
        else -> w in IR_VERBS || w in RE_VERBS
    }

    /** Words just before "a" that make it the verb: its subject or a pronoun ("il a", "il nous a"). */
    private val BEFORE_VERB_A = setOf(
        "il", "elle", "on", "qui", "ça", "ca", "cela", "ce", "y", "tout", "personne", "rien",
        "nous", "vous", "lui", "leur"
    )

    /** A word ending with one of these closes its clause: "Bonjour, a quelle heure". */
    private const val CLAUSE_END = ".,;:!?…("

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
            "serai", "seras", "sera", "serons", "serez", "seront",
            "serais", "serait", "serions", "seriez", "seraient", "être", "soit", "sois"
        )

    /** After "bien sur", these mean the preposition "sur" ("bien sur la table"). */
    private val DETERMINERS = setOf(
        "le", "la", "les", "un", "une", "des", "ce", "cet", "cette", "ces", "mon", "ma", "mes",
        "ton", "ta", "tes", "son", "sa", "ses", "notre", "nos", "votre", "vos", "leur", "leurs",
        "lui", "elle", "eux", "moi", "toi", "nous", "vous", "place", "internet"
    )

    /** Words that follow "à" in set phrases (and never the verb "a"). */
    private val A_PHRASES = setOf(
        "côté", "cause", "travers", "peine", "nouveau", "part", "droite", "gauche",
        "condition", "propos", "pied", "temps", "mesure", "priori", "posteriori",
        "demain", "bientôt", "toi", "moi", "lui", "eux", "elles", "nous", "vous",
        "partir", "vélo", "cheval", "midi", "minuit", "paris"
    )

    /** Words that follow "à" in set phrases and the verb "a" as well ("Marie a plusieurs amis"). */
    private val A_PHRASES_AT_START = setOf(
        "peu", "moins", "jamais", "chaque", "chacun", "plusieurs", "quel", "quelle", "quels", "quelles"
    )

    /** Words that look like an "-er" verb beside its participle, but are mostly something else. */
    private val NOT_ER_VERBS = setOf(
        "cher", "officier", "berger", "boucher", "amer", "river", "inter", "user", "booster", "trainer", "hacker"
    )

    /** Infinitives that are nouns after "du" ("il y a du rire"). */
    private val NOUN_INFINITIVES = setOf(
        "savoir", "devoir", "rire", "sourire", "dîner", "déjeuner", "goûter", "souper", "poster", "scanner"
    )

    private fun words(list: String): Set<String> = list.split(' ').toHashSet()

    /** The common verbs in "-ir"; "pouvoir" is left out, as it is mostly a noun after "a" and "du". */
    private val IR_VERBS = words(
        "avoir voir savoir vouloir recevoir devoir revoir prévoir entrevoir concevoir apercevoir " +
            "percevoir décevoir promouvoir émouvoir pourvoir valoir pleuvoir asseoir partir repartir sortir " +
            "ressortir venir devenir redevenir revenir prévenir intervenir parvenir survenir subvenir " +
            "convenir tenir obtenir soutenir maintenir retenir contenir entretenir détenir appartenir " +
            "abstenir ouvrir rouvrir couvrir recouvrir découvrir redécouvrir offrir souffrir courir parcourir " +
            "recourir secourir concourir mourir servir dormir endormir rendormir sentir ressentir mentir " +
            "démentir vêtir revêtir fuir enfuir bouillir cueillir accueillir recueillir acquérir conquérir " +
            "reconquérir finir choisir réfléchir fournir établir rétablir réussir remplir investir réinvestir " +
            "saisir subir définir redéfinir nourrir réagir agir interagir garantir réunir accomplir grandir " +
            "agrandir franchir bâtir guérir aboutir punir enrichir convertir vomir ralentir élargir jouir " +
            "réjouir obéir désobéir avertir unir approfondir envahir trahir pourrir affaiblir faiblir " +
            "atterrir vieillir rajeunir applaudir abolir maigrir refroidir répartir démolir éclaircir " +
            "rebondir divertir rafraîchir ravir rougir épanouir blanchir surgir embellir fleurir assouvir " +
            "adoucir évanouir périr raccourcir durcir arrondir bénir garnir jaillir mûrir frémir assouplir " +
            "alourdir engloutir gémir ternir pâlir chérir rétrécir enfouir polir noircir rôtir éblouir " +
            "attendrir"
    )

    /** The common verbs in "-re". */
    private val RE_VERBS = words(
        "être faire refaire défaire satisfaire distraire extraire soustraire dire redire interdire " +
            "contredire prédire lire relire élire écrire réécrire décrire inscrire prescrire souscrire rire " +
            "sourire survivre vivre revivre suivre poursuivre prendre reprendre apprendre comprendre " +
            "surprendre entreprendre rendre vendre revendre attendre entendre étendre détendre prétendre " +
            "défendre descendre redescendre dépendre suspendre pendre répandre fendre fondre confondre " +
            "répondre correspondre tondre perdre mordre tordre coudre résoudre dissoudre peindre repeindre " +
            "éteindre atteindre craindre plaindre contraindre restreindre feindre enfreindre joindre " +
            "rejoindre mettre remettre admettre permettre promettre compromettre soumettre commettre " +
            "transmettre émettre omettre battre abattre combattre débattre rabattre rompre interrompre " +
            "corrompre connaître reconnaître paraître apparaître disparaître comparaître naître renaître " +
            "croître accroître croire boire conduire reconduire produire reproduire construire reconstruire " +
            "détruire réduire traduire introduire séduire instruire déduire induire nuire cuire luire " +
            "conclure inclure exclure clore plaire taire vaincre convaincre foutre"
    )
}
