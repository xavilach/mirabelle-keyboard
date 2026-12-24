package com.mirabelle.keyboard

import android.app.Activity
import android.content.ClipboardManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Button
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileNotFoundException
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

/** Settings → Typing test: Share, Save, Copy and Delete of the session log (P-2). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsLogTest {

    private val app get() = RuntimeEnvironment.getApplication()
    private val target get() = File(app.filesDir, "saved.txt")

    /** Stands for the app that owns the picked file: `file` opens [target], `null` and `broken` fail. */
    class PickedFiles : ContentProvider() {
        override fun onCreate() = true
        override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? = when (uri.lastPathSegment) {
            // Like some file apps, it empties the file only when asked to ("wt").
            "file" -> ParcelFileDescriptor.open(
                File(context!!.filesDir, "saved.txt"),
                ParcelFileDescriptor.MODE_WRITE_ONLY or if ('t' in mode) ParcelFileDescriptor.MODE_TRUNCATE else 0
            )
            "null" -> null
            else -> throw FileNotFoundException("gone")
        }
        override fun getType(uri: Uri) = "text/plain"
        override fun query(u: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?): Cursor? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
        override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
    }

    @Before
    fun setUp() {
        UsageLogger.setRecording(false)
        UsageLogger.deleteAll(app)
        // FileProvider keeps the cache folder it first saw; each test has its own.
        FileProvider::class.java.getDeclaredField("sCache").run {
            isAccessible = true
            (get(null) as MutableMap<*, *>).clear()
        }
        Robolectric.buildContentProvider(PickedFiles::class.java)
            .create(ProviderInfo().apply { authority = "picked"; grantUriPermissions = true })
    }

    @After
    fun tearDown() {
        UsageLogger.setRecording(false)
        UsageLogger.deleteAll(app)
    }

    private fun settings(): SettingsActivity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()

    private fun SettingsActivity.click(id: Int) = findViewById<Button>(id).performClick()

    private fun awaitToast(text: String) = awaitMain("toast \"$text\"") { ShadowToast.getTextOfLatestToast() == text }

    /** A folder where a log file is expected: reading the log fails half-way. */
    private fun breakLog() = File(UsageLogger.logDir(app), "log-unreadable.jsonl").mkdirs()

    private fun SettingsActivity.share(): Intent {
        click(R.id.btnShareLog)
        awaitMain("the share sheet") { shadowOf(this).peekNextStartedActivity() != null }
        val chooser = shadowOf(this).nextStartedActivity
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        return chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)!!
    }

    private fun Intent.stream(): Uri = getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)!!

    private fun SettingsActivity.saveTo(name: String) {
        click(R.id.btnSaveLog)
        awaitMain("the file picker") { shadowOf(this).peekNextStartedActivityForResult() != null }
        val picker = shadowOf(this).nextStartedActivityForResult
        assertEquals(Intent.ACTION_CREATE_DOCUMENT, picker.intent.action)
        shadowOf(this).receiveResult(picker.intent, Activity.RESULT_OK, Intent().setData(Uri.parse("content://picked/$name")))
    }

    @Test
    fun shareGrantsReadOnlyAccessToAContentUri() {
        // Spec: P-2
        writeLogEvent("shared_event")
        val activity = settings()

        val send = activity.share()

        assertEquals(Intent.ACTION_SEND, send.action)
        assertEquals("content", send.stream().scheme)
        assertEquals("com.mirabelle.keyboard.fileprovider", send.stream().authority)
        assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
        assertEquals(0, send.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        assertTrue(cachedExports().single().readText().contains("\"shared_event\""))
    }

    @Test
    fun aSecondShareLeavesTheFirstFileReadable() {
        // Spec: P-2
        writeLogEvent("first_event")
        val activity = settings()
        val first = activity.share().stream()
        val firstFile = cachedExports().single()
        writeLogEvent("second_event")

        val second = activity.share().stream()

        assertNotEquals(first, second)
        assertEquals(2, cachedExports().size)
        assertFalse(firstFile.readText().contains("second_event"))
    }

    @Test
    fun aFailedShareSaysSoAndLeavesNoPartialExport() {
        // Spec: P-2
        writeLogEvent("shared_event")
        breakLog()
        val activity = settings()

        activity.click(R.id.btnShareLog)

        awaitToast("Could not share the log.")
        assertEquals(emptyList<File>(), cachedExports())
    }

    @Test
    fun anExportNoAppTakesIsDeleted() {
        // Spec: P-2
        writeLogEvent("shared_event")
        val activity = settings()
        shadowOf(app).checkActivities(true)
        try {
            activity.click(R.id.btnShareLog)
            awaitToast("Could not share the log.")
        } finally {
            shadowOf(app).checkActivities(false)
        }
        assertEquals(emptyList<File>(), cachedExports())
    }

    @Test
    fun saveReplacesTheWholePickedFile() {
        // Spec: P-2
        writeLogEvent("saved_event")
        target.writeText("old ".repeat(1000))
        val activity = settings()

        activity.saveTo("file")

        awaitToast("Log saved")
        assertTrue(target.readText().contains("\"saved_event\""))
        assertFalse(target.readText().contains("old"))
        assertEquals(emptyList<File>(), cachedExports())
    }

    @Test
    fun saveSaysWhenThePickedFileCannotBeOpened() {
        // Spec: P-2
        writeLogEvent("saved_event")
        for (name in listOf("null", "broken")) {
            ShadowToast.reset()
            settings().saveTo(name)
            awaitToast("Could not save the log.")
        }
    }

    @Test
    fun saveSaysWhenTheLogCannotBeRead() {
        // Spec: P-2
        writeLogEvent("saved_event")
        target.writeText("")
        val activity = settings()
        breakLog()

        activity.saveTo("file")

        awaitToast("Could not save the log.")
    }

    @Test
    fun copyMarksTheClipSensitive() {
        // Spec: P-2
        writeLogEvent("copied_event")
        settings().click(R.id.btnCopyLog)

        awaitToast("Copied the last 1 KB")
        val clip = app.getSystemService(ClipboardManager::class.java).primaryClip!!
        assertTrue(clip.getItemAt(0).text.contains("\"copied_event\""))
        assertTrue(clip.description.extras.getBoolean("android.content.extra.IS_SENSITIVE"))
    }

    @Test
    fun aFailedCopySaysSo() {
        // Spec: P-2
        breakLog()
        settings().click(R.id.btnCopyLog)
        awaitToast("Could not copy the log.")
    }

    @Test
    fun anEmptyLogIsNeitherSharedSavedNorCopied() {
        // Spec: P-2
        val activity = settings()
        for (id in listOf(R.id.btnShareLog, R.id.btnSaveLog, R.id.btnCopyLog)) {
            ShadowToast.reset()
            activity.click(id)
            awaitToast("The log is empty.")
        }
        assertEquals(null, shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun deleteAsksThenRemovesTheLogAndItsExports() {
        // Spec: P-2
        writeLogEvent("deleted_event")
        UsageLogger.buildExport(app)
        val activity = settings()

        activity.click(R.id.btnDeleteLog)
        assertTrue(UsageLogger.totalBytes(app) > 0L)
        clickDialogButton(DialogInterface.BUTTON_POSITIVE)

        awaitMain("the log to be deleted") { UsageLogger.totalBytes(app) == 0L }
        assertEquals(emptyList<File>(), cachedExports())
    }

    @Test
    fun openingSettingsDeletesOldExportsOnly() {
        // Spec: P-2
        writeLogEvent("shared_event")
        val old = UsageLogger.buildExport(app)
        assertTrue(old.setLastModified(System.currentTimeMillis() - 2 * 3_600_000L))
        val recent = File(old.parentFile, "recent.txt").apply { writeText("x") }

        settings()
        UsageLogger.flush()

        assertFalse(old.exists())
        assertTrue(recent.exists())
    }
}
