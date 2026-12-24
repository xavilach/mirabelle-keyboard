package com.mirabelle.keyboard

import android.content.ClipData
import android.content.ClipboardManager
import android.view.ContentInfo
import android.widget.Button
import android.widget.EditText
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/** When a typing test session records, and what its field accepts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TypingTestLifecycleTest {

    @Before
    fun setUp() = UsageLogger.setRecording(false)

    @After
    fun tearDown() {
        UsageLogger.setRecording(false)
        UsageLogger.deleteAll(RuntimeEnvironment.getApplication())
    }

    private fun open(): ActivityController<SettingsActivity> = Robolectric.buildActivity(SettingsActivity::class.java).setup()

    private fun ActivityController<SettingsActivity>.click(id: Int) = get().findViewById<Button>(id).performClick()

    private fun started() = open().also {
        assertFalse(UsageLogger.isRecording)
        it.click(R.id.btnTestStart)
        assertTrue(UsageLogger.isRecording)
    }

    @Test
    fun pauseStopLeavingAndClosingSettingsEachStopRecording() {
        // Spec: P-8
        val endings = mapOf<String, (ActivityController<SettingsActivity>) -> Unit>(
            "Pause" to { it.click(R.id.btnTestPause) },
            "Stop" to { it.click(R.id.btnTestStop) },
            "onPause" to { it.pause() },
            "destroy" to { it.destroy() }
        )
        for ((name, end) in endings) {
            val settings = started()
            end(settings)
            assertFalse("still recording after $name", UsageLogger.isRecording)
        }
    }

    @Test
    fun resumeRecordsAgainAndComingBackToSettingsDoesNot() {
        // Spec: P-8
        val settings = started()
        settings.pause().resume()
        assertFalse(UsageLogger.isRecording)
        settings.click(R.id.btnTestStart)
        assertTrue(UsageLogger.isRecording)
    }

    @Test
    fun closingAnIdleOrPausedSettingsLeavesTheRunningSessionRecording() {
        // Spec: P-8
        val idle = open()
        val paused = started()
        paused.click(R.id.btnTestPause)
        val running = started()

        idle.destroy()
        assertTrue(UsageLogger.isRecording)
        paused.destroy()
        assertTrue(UsageLogger.isRecording)
        running.destroy()
        assertFalse(UsageLogger.isRecording)
    }

    @Test
    fun settingsOpensOnTopOfItselfOnlyOnce() {
        // Spec: P-8
        val manifest = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml")
            .map(::File).first { it.isFile }.readText()
        val settings = Regex("<activity\\b[^>]*\"\\.SettingsActivity\"[^>]*>").find(manifest)!!.value
        assertTrue(settings.contains("android:launchMode=\"singleTop\""))
    }

    @Test
    fun theTypingFieldTakesNoPastedOrDroppedContent() {
        // Spec: P-2
        val settings = started()
        val field = settings.get().findViewById<EditText>(R.id.etTestArea)
        val clip = ClipData.newPlainText("", "pasted")
        settings.get().getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)

        assertTrue(field.onTextContextMenuItem(android.R.id.paste))
        assertTrue(field.onTextContextMenuItem(android.R.id.pasteAsPlainText))
        assertNull(field.performReceiveContent(ContentInfo.Builder(clip, ContentInfo.SOURCE_DRAG_AND_DROP).build()))

        assertEquals("", field.text.toString())
        assertFalse(field.isSaveEnabled)
    }
}
