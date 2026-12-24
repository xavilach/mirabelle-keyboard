package com.mirabelle.keyboard.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Both languages (∅) on the full generated dictionaries: whole sentences typed word by word,
 * Space applying what it shows, as on the phone. CI generates the dictionaries
 * (MIRABELLE_FULL_DATA=1 makes them required); with the seed files in the repo this is skipped.
 *
 * Add a made-up sentence of the same kind for each auto-language mistake: a sentence that must come out as typed
 * ([SENTENCES]), or a word with what Space must make of it ([WORDS]).
 */
class AutoLanguageCorpusTest {

    /** [typed] after [before]: Space gives [expected], in [french] (null: either language). */
    data class Word(val before: String, val typed: String, val expected: String, val french: Boolean?)

    companion object {
        private val qwerty = KeyGeometry.centers(KeyLayouts.QWERTY)
        private val azerty = KeyGeometry.centers(KeyLayouts.AZERTY)

        /** Typed exactly, each comes out unchanged whichever language was picked before. */
        val SENTENCES = listOf(
            // English
            "I tried to call you yesterday but you didn't answer.",
            "Don't forget we are meeting tomorrow at noon.",
            "Can you send me the address before you leave?",
            "I'm not sure the train will be on time tonight.",
            "The quick brown fox jumps over the lazy dog.",
            "On the other hand, the weather is nice.",
            "On my way, see you soon.",
            "Not now, I am busy.",
            "A message for you.",
            "Ten people are waiting outside.",
            "Men and women work here.",
            "Grace called me this morning.",
            "I feel ill and we wed in June.",
            // French
            "Aujourd'hui je voulais écrire sans erreurs.",
            "C'est pénible quand le clavier change mes mots.",
            "J'ai oublié mes clés chez toi hier soir.",
            "Je n'ai pas encore reçu le colis, c'est bizarre.",
            "On se retrouve devant le café à midi et demi.",
            "On va au cinéma ce soir.",
            "Je pense que tu as raison.",
            "Il fait très beau. On sort ?",
            "Merci beaucoup pour ton aide, à très bientôt.",
            // Both
            "On se voit tomorrow pour le meeting ?",
            "I'll send you le dossier ce soir.",
            "C'est un bug, I will fix it tomorrow.",
            "Merci for the help, à bientôt.",
            "The new version est beaucoup plus rapide.",
            "Je suis en retard, sorry, the train was late.",
            "Tu as vu the message I sent this morning ?",
            "Let me know quand tu es prêt.",
            "We could go au cinéma vendredi soir.",
            "Peut-être next week, I'm really busy."
        )

        /** What Space makes of a word: made-up regressions and their neighbours. */
        val WORDS = listOf(
            // "the" is a French word too ("thé"): Space never makes it "thé".
            Word("", "the", "the", false),
            Word("", "The", "The", false),
            Word("I like ", "the", "the", false),
            Word("Je suis ", "the", "the", null),
            Word("On ", "the", "the", false),
            // "tres" is French "très" without its accent, and a rare English word: never "trees".
            Word("", "tres", "très", true),
            Word("", "Tres", "Très", true),
            Word("C'est ", "tres", "très", true),
            Word("Il est ", "tres", "très", true),
            Word("It is ", "tres", "tres", null),
            // "Je" is only French: never "He", even after English.
            Word("", "Je", "Je", true),
            Word("", "je", "je", true),
            Word("I think. ", "Je", "Je", true),
            Word("Bonjour. ", "Je", "Je", true),
            Word("", "He", "He", false),
            // "On" starts sentences in both: the sentences before decide.
            Word("Il fait beau. ", "On", "On", true),
            Word("Ça va. ", "On", "On", true),
            Word("It is nice. ", "On", "On", false),
            Word("We left. ", "On", "On", false),
            Word("On ", "va", "va", true),
            Word("On ", "est", "est", true),
            Word("on ", "fait", "fait", true),
            // Common first words of a sentence.
            Word("", "Le", "Le", true),
            Word("", "Il", "Il", true),
            Word("", "Les", "Les", true),
            Word("", "Not", "Not", false),
            Word("", "Can", "Can", false),
            // Common English words that are French ones without their accents or apostrophe.
            Word("", "Ten", "Ten", false),
            Word("", "Men", "Men", false),
            Word("", "Grace", "Grace", false),
            Word("", "grace", "grace", false),
            Word("", "creation", "creation", false),
            Word("", "debut", "debut", false),
            Word("", "telephone", "telephone", false),
            Word("", "regime", "regime", false),
            Word("Ten ", "minutes", "minutes", false),
            Word("The ", "creation", "creation", false),
            // In a French sentence they get their accents.
            Word("C'est la ", "creation", "création", true),
            Word("Il est au ", "telephone", "téléphone", true),
            // Short French words typed without their cedilla or apostrophe.
            Word("", "Ca", "Ça", true)
        )
    }

    private val pair get() = FullData.pair

    private fun touches(typed: String, centers: KeyCenters) =
        typed.map { c ->
            val p = centers[c.lowercaseChar()]
            KeyTouch(p?.first ?: Float.NaN, p?.second ?: Float.NaN, c)
        }

    private fun pick(auto: AutoLanguage, before: String, typed: String, base: Boolean, centers: KeyCenters, t: List<KeyTouch>? = null) =
        auto.suggest(
            typed,
            t ?: touches(typed, centers),
            centers,
            AutoLanguage.recentWords(before),
            NextWordModel.contextOf(before, complete = true),
            base,
            AutoLanguage.earlierWords(before)
        )

    /** Types [sentence] word by word, each ended by Space (or its mark), and returns the text. */
    private fun type(auto: AutoLanguage, sentence: String, base: Boolean, centers: KeyCenters): String {
        val out = StringBuilder()
        for (token in sentence.split(' ')) {
            val word = token.trimEnd { !it.isLetter() }
            val mark = token.substring(word.length)
            if (word.isNotEmpty()) {
                val p = pick(auto, out.toString(), word, base, centers)
                out.append(p.suggestions.spaceWord ?: word)
            }
            out.append(mark).append(' ')
        }
        return out.toString().trimEnd()
    }

    @Test
    fun sentencesTypedExactlyComeOutUnchanged() {
        // Spec: L-8, W-3
        val (en, fr) = pair ?: return FullData.assume("full dictionaries", false)
        val auto = AutoLanguage(en, fr)
        val wrong = mutableListOf<String>()
        for (s in SENTENCES) {
            for (base in listOf(false, true)) {
                for (centers in listOf(qwerty, azerty)) {
                    val got = type(auto, s, base, centers)
                    if (got != s) wrong += "${if (base) "FR" else "EN"} before: $s -> $got"
                }
            }
        }
        wrong.forEach(::println)
        assertTrue("changed:\n${wrong.joinToString("\n")}", wrong.isEmpty())
    }

    @Test
    fun spaceMakesWhatEachWordNeeds() {
        // Spec: L-1, L-3, L-4, L-5, L-7
        val (en, fr) = pair ?: return FullData.assume("full dictionaries", false)
        val auto = AutoLanguage(en, fr)
        val wrong = mutableListOf<String>()
        for (w in WORDS) {
            for (base in listOf(false, true)) {
                for (centers in listOf(qwerty, azerty)) {
                    val p = pick(auto, w.before, w.typed, base, centers)
                    val got = p.suggestions.spaceWord ?: w.typed
                    val lang = if (p.french) "FR" else "EN"
                    if (got != w.expected || (w.french != null && w.french != p.french)) {
                        wrong += "[${w.before}|${w.typed}] base=${if (base) "FR" else "EN"}: $got in $lang"
                    }
                }
            }
        }
        wrong.forEach(::println)
        assertTrue("wrong:\n${wrong.joinToString("\n")}", wrong.isEmpty())
    }

    @Test
    fun jeTappedTowardsHStaysJe() {
        // Spec: L-7, W-3
        // "Je" with the J tapped a third of the way to H: a French word, never "He".
        val (en, fr) = pair ?: return FullData.assume("full dictionaries", false)
        val auto = AutoLanguage(en, fr)
        for (centers in listOf(qwerty, azerty)) {
            val j = centers.getValue('j')
            val h = centers.getValue('h')
            val t = touches("Je", centers).toMutableList()
            t[0] = KeyTouch(j.first + 0.33f * (h.first - j.first), j.second, 'J')
            for (base in listOf(false, true)) {
                val p = pick(auto, "", "Je", base, centers, t)
                assertEquals("Je", p.suggestions.spaceWord ?: "Je")
                assertTrue(p.french)
            }
        }
    }
}
