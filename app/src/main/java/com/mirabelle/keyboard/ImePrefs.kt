package com.mirabelle.keyboard

import android.content.SharedPreferences
import com.mirabelle.keyboard.engine.CorrectionLevel
import com.mirabelle.keyboard.engine.KeyLayouts
import com.mirabelle.keyboard.engine.KeyboardSize
import com.mirabelle.keyboard.engine.LetterLayout
import com.mirabelle.keyboard.engine.SpaceRule

/** Snapshot of all keyboard settings read once at field start. */
internal data class ImeConfig(
    val isFrench: Boolean,
    val autoLanguage: Boolean,
    val spaceRule: SpaceRule?,
    val contextAccents: Boolean,
    val punctAccepts: Boolean,
    val haptics: Boolean,
    val swipeTyping: Boolean,
    val series: Boolean,
    val layoutEn: LetterLayout,
    val layoutFr: LetterLayout,
    val layoutBoth: LetterLayout,
    val numberRow: Boolean,
    val sizePercent: Int,
    val learnWords: Boolean,
    val showNextLetters: Boolean
) {
    val spaceAccepts: Boolean get() = spaceRule != null
}

/** Preference keys and typed loader shared between [BilingualImeService] and [SettingsActivity]. */
object ImePrefs {
    const val KEY_SPACE_ACCEPTS = "space_accepts_correction"
    const val KEY_CORRECTION = "correction_level"
    const val KEY_CUSTOM_MARGIN = "correction_custom_margin"
    const val KEY_CUSTOM_SLACK = "correction_custom_slack"
    const val KEY_CONTEXT_ACCENTS = "context_accents"
    const val KEY_PUNCT_ACCEPTS = "punct_accepts_correction"
    const val KEY_HAPTICS = "haptics"
    const val KEY_AUTO_LANG = "auto_language"
    const val KEY_FRENCH = "french"
    const val KEY_SWIPE = "swipe"
    const val KEY_SERIES = "series"
    const val KEY_LAYOUT_EN = "layout_en"
    const val KEY_LAYOUT_FR = "layout_fr"
    const val KEY_LAYOUT_BOTH = "layout_both"
    const val KEY_NUMBER_ROW = "number_row"
    const val KEY_SIZE = "keyboard_size"
    const val KEY_LEARN_WORDS = "learn_words"
    const val KEY_NEXT_LETTERS = "next_letters"

    internal fun read(prefs: SharedPreferences): ImeConfig {
        val level = CorrectionLevel.of(prefs.getString(KEY_CORRECTION, null), prefs.getBoolean(KEY_SPACE_ACCEPTS, true))
        val custom = SpaceRule(
            prefs.getFloat(KEY_CUSTOM_MARGIN, SpaceRule.NORMAL.margin.toFloat()).toDouble(),
            prefs.getFloat(KEY_CUSTOM_SLACK, SpaceRule.NORMAL.slack.toFloat()).toDouble()
        )
        return ImeConfig(
            isFrench = prefs.getBoolean(KEY_FRENCH, false),
            autoLanguage = prefs.getBoolean(KEY_AUTO_LANG, false),
            spaceRule = level.rule(custom),
            contextAccents = prefs.getBoolean(KEY_CONTEXT_ACCENTS, true),
            punctAccepts = prefs.getBoolean(KEY_PUNCT_ACCEPTS, true),
            haptics = prefs.getBoolean(KEY_HAPTICS, true),
            swipeTyping = prefs.getBoolean(KEY_SWIPE, true),
            series = prefs.getBoolean(KEY_SERIES, false),
            layoutEn = KeyLayouts.layoutNamed(prefs.getString(KEY_LAYOUT_EN, null), french = false),
            layoutFr = KeyLayouts.layoutNamed(prefs.getString(KEY_LAYOUT_FR, null), french = true),
            layoutBoth = KeyLayouts.layoutNamed(prefs.getString(KEY_LAYOUT_BOTH, null), french = false),
            numberRow = prefs.getBoolean(KEY_NUMBER_ROW, false),
            sizePercent = KeyboardSize.clamp(prefs.getInt(KEY_SIZE, KeyboardSize.DEFAULT_PERCENT)),
            learnWords = prefs.getBoolean(KEY_LEARN_WORDS, true),
            showNextLetters = prefs.getBoolean(KEY_NEXT_LETTERS, true)
        )
    }
}
