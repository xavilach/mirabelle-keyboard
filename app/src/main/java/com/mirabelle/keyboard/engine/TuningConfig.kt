package com.mirabelle.keyboard.engine

/**
 * Every number that decides what the keyboard suggests, in one place, so tuning from the
 * usage log is a one-file change. Costs are in "edits": 1.0 = one clearly wrong letter.
 * Frequencies are wordfreq Zipf values ×1000 (a word at 6000 is 10× more common than at 5000).
 * Distances are in key units: 1.0 = one key width across, one row down.
 */
object TuningConfig {
    // --- Letter costs (weighted Damerau-Levenshtein) ---
    /** Substituting a key at distance d (key units) from the tap costs SUB_NEAR × d up to one key away... */
    const val SUB_NEAR = 0.6

    /** ...then SUB_SLOPE per extra key... */
    const val SUB_SLOPE = 0.8

    /** ...capped here (a far key: about as bad as a missing plus an extra letter). */
    const val SUB_FAR = 1.6

    /** A typed letter that is not in the word. */
    const val INSERT = 1.0

    /** The same letter typed twice ("helllo" -> "hello"). */
    const val INSERT_DOUBLE = 0.45

    /** An extra letter that sits next to the letter before or after it (finger slipped). */
    const val INSERT_SLIP = 0.75

    /** A letter of the word that was not typed. */
    const val DELETE = 1.0

    /** A doubled letter typed once ("tomorow" -> "tomorrow"). */
    const val DELETE_DOUBLE = 0.4

    /** Two letters swapped ("teh" -> "the"). */
    const val TRANSPOSE = 0.7

    /** Typed accent differs from the word's ("côte" typed, "côté" offered). Missing accents are free. */
    const val ACCENT_MISMATCH = 0.3

    /** Letters too far apart to count as neighbours for INSERT_SLIP. */
    const val SLIP_RADIUS = 1.5

    // --- Search budget: the most a candidate may cost, by typed length ---
    fun budget(typedLength: Int): Double = when {
        typedLength <= 1 -> 0.0
        typedLength == 2 -> 0.7
        typedLength <= 4 -> 1.1
        typedLength <= 6 -> 1.7
        else -> 2.3
    }

    /** Completions are only taken from prefixes that cost at most this much. */
    const val COMPLETION_BUDGET = 0.75

    // --- Ranking: score = COST_WEIGHT × cost − frequency/1000 (+ penalties), lower is better ---
    /** One edit is worth this many Zipf points (2.5 ≈ a word 300× more common). */
    const val COST_WEIGHT = 2.5

    /** A completion is ranked as if it cost this much more than a same-length word. */
    const val COMPLETION_PENALTY = 0.4

    /** ...plus this much per extra letter the user has not typed yet. */
    const val COMPLETION_LETTER_PENALTY = 0.15

    /** A two-word split ranks as if it cost this much. */
    const val SPLIT_COST = 1.2

    /** A dictionary word this rare made of two words this common also gets the split chip ("ofthe"). */
    const val RARE_WORD = 3500
    const val COMMON_WORD = 6000

    // --- Space accepts a correction only when ---
    /** ...its score beats the next correction by at least this many Zipf points. */
    const val SPACE_MARGIN = 0.6

    /** ...and its letter count is within this many letters of what was typed. */
    const val SPACE_MAX_LENGTH_DIFF = 1

    /** ...and no other correction is closer to the taps by more than this many edit units. */
    const val SPACE_COST_SLACK = 0.5

    /** ...and the typed word, if it has at least this many letters, is not a word of the other language. */
    const val FOREIGN_MIN_LETTERS = 3

    // --- Personal dictionary (W-16, W-17) ---
    /** A learnt word's frequency in both languages (Zipf × 1000): a fairly common word. */
    const val PERSONAL_FREQ = 4500

    /** A word committed as typed, with no correction shown, in this many different fields is learnt. */
    const val LEARN_REPEAT_FIELDS = 3

    /** Words counted towards [LEARN_REPEAT_FIELDS] kept at most (the oldest go first). */
    const val LEARN_PENDING_MAX = 200

    // --- Service side ---
    /** A slide this long (in key widths), once off the pressed letter, turns the press into a swipe (`SwipeStart`). */
    const val SWIPE_START_KEYS = 0.8f

    const val LONG_PRESS_MS = 350L
    const val BACKSPACE_HOLD_DELAY_MS = 400L
    const val BACKSPACE_LETTER_INTERVAL_MS = 60L
    const val BACKSPACE_LETTER_REPEATS = 8
    const val BACKSPACE_WORD_INTERVAL_MS = 120L

    /** Suggestions shown in the strip. */
    const val MAX_CHIPS = 4

    // --- Next-word chain (context) ---
    /** Weight of log10(1 + P(w|prev)/P(w)) in the score; 1.0 = one Zipf unit per 10x. */
    const val CONTEXT_WEIGHT = 0.6

    /** Most the word before can add to a candidate's score (Zipf units). */
    const val CONTEXT_MAX_BONUS = 1.2

    /** Same for a completion (only ever a chip, never applied by Space). */
    const val CONTEXT_MAX_BONUS_COMPLETION = 2.5

    /** Bonus for the next item of a series in progress ("five six" -> seven), as a completion. */
    const val SERIES_BONUS = 5.0

    // --- Auto language (K-16) ---
    /**
     * Score bonus (Zipf units) for the language the sentence leans to, per word of lean
     * (none with no lean: a tie then keeps the language picked before), up to [AUTO_LANG_LEAN_WORDS] words.
     */
    const val AUTO_LANG_LEAN = 2.0
    const val AUTO_LANG_LEAN_WORDS = 3

    /** A word leans to a language only when it is this much more frequent there (Zipf × 1000). */
    const val AUTO_LANG_FREQ_MARGIN = 500

    /**
     * A typed word of one language only takes the word there outright when it has at least
     * [AUTO_LANG_SWITCH_LETTERS] letters, or when it is common there ([AUTO_LANG_SWITCH_FREQ])
     * and the sentence does not lean the other way by [AUTO_LANG_STICK] words or more. Shorter
     * tokens are usually the start of a word of the sentence's language ("au" of "auto").
     */
    const val AUTO_LANG_SWITCH_LETTERS = 4
    const val AUTO_LANG_SWITCH_FREQ = 5000
    const val AUTO_LANG_STICK = 2

    /**
     * An English word this common (Zipf × 1000), of at least [FOREIGN_MIN_LETTERS] letters and not a
     * French one as typed, is English unless the sentence leans French: a French word spelled
     * with the same letters once its accents and apostrophes are gone ("ten", "t'en") does not count more.
     */
    const val AUTO_LANG_COMMON = 4000

    /** How many words of the sentence before decide its lean. */
    const val AUTO_LANG_WORDS = 6
}
