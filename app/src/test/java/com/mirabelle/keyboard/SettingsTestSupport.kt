package com.mirabelle.keyboard

import androidx.appcompat.app.AlertDialog
import java.io.File
import org.junit.Assert.assertTrue
import org.robolectric.RuntimeEnvironment
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowLooper

/** Runs the main looper until [done]: Settings does its file work on background threads. */
internal fun awaitMain(what: String, done: () -> Boolean) {
    val end = System.nanoTime() + 10_000_000_000L
    while (System.nanoTime() < end) {
        ShadowLooper.idleMainLooper()
        if (done()) return
        Thread.sleep(5)
    }
    assertTrue("timed out waiting for $what", done())
}

/** Writes one event to the typing test log, as a running session does. */
internal fun writeLogEvent(type: String) {
    UsageLogger.setRecording(true)
    UsageLogger(RuntimeEnvironment.getApplication()).logFromApp(type)
    UsageLogger.setRecording(false)
    UsageLogger.flush()
}

/** The export files in the app's cache. */
internal fun cachedExports(): List<File> =
    File(RuntimeEnvironment.getApplication().cacheDir, "export").listFiles()?.toList().orEmpty()

/** Presses [which] on the dialog in front. */
internal fun clickDialogButton(which: Int) {
    ShadowLooper.idleMainLooper()
    val dialog = ShadowDialog.getLatestDialog() as AlertDialog
    dialog.getButton(which).performClick()
    ShadowLooper.idleMainLooper()
}
