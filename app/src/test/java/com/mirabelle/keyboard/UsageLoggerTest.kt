package com.mirabelle.keyboard

import android.content.Context
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** When the usage log is on: off by default, on for ten minutes, off after an update. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UsageLoggerTest {

    private val prefs =
        RuntimeEnvironment.getApplication().getSharedPreferences(UsageLogger.PREFS, Context.MODE_PRIVATE)
    private val start = 1_000_000_000L

    @Before
    fun clear() {
        prefs.edit().clear().commit()
    }

    @Test
    fun offByDefault() {
        // Spec: P-8
        assertFalse(UsageLogger.isEnabled(prefs))
        assertFalse(UsageLogger.isEnabled(prefs, start, 7))
    }

    @Test
    fun onForTenMinutesThenOff() {
        // Spec: P-8
        UsageLogger.setEnabled(prefs, true, start, 7)
        assertTrue(UsageLogger.isEnabled(prefs, start, 7))
        assertTrue(UsageLogger.isEnabled(prefs, start + UsageLogger.ON_MS - 1, 7))
        assertFalse(UsageLogger.isEnabled(prefs, start + UsageLogger.ON_MS, 7))
        assertFalse(UsageLogger.isEnabled(prefs, start - 1, 7))
        assertTrue(UsageLogger.ON_MS == 10 * 60 * 1000L)
    }

    @Test
    fun anUpdateTurnsItOff() {
        // Spec: P-8
        UsageLogger.setEnabled(prefs, true, start, 7)
        assertFalse(UsageLogger.isEnabled(prefs, start + 1, 8))
    }

    @Test
    fun theSwitchTurnsItOff() {
        // Spec: P-8
        UsageLogger.setEnabled(prefs, true, start, 7)
        UsageLogger.setEnabled(prefs, false, start + 1, 7)
        assertFalse(UsageLogger.isEnabled(prefs, start + 2, 7))
    }

    @Test
    fun aLoggerStopsWritingWhenTheTenMinutesAreUp() {
        // Spec: P-8
        val logger = UsageLogger(RuntimeEnvironment.getApplication())
        UsageLogger.setEnabled(prefs, true)
        logger.beginField(allowed = true)
        assertTrue(logger.active && logger.enabledInSettings)
        prefs.edit().putLong(UsageLogger.KEY_LOG_ON_AT, System.currentTimeMillis() - UsageLogger.ON_MS).commit()
        assertFalse(logger.enabledInSettings)
    }
}
