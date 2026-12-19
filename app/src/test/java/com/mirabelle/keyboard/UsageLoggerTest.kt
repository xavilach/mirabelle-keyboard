package com.mirabelle.keyboard

import android.view.inputmethod.EditorInfo
import java.io.File
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Typing-test logging: off by default, game-only, in-memory state, no-backup storage. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UsageLoggerTest {

    private val app get() = RuntimeEnvironment.getApplication()

    @Before
    fun setUp() {
        UsageLogger.setRecording(false)
        UsageLogger.deleteAll(app)
        UsageLogger.crashFile(app).delete()
    }

    @After
    fun tearDown() {
        UsageLogger.setRecording(false)
    }

    @Test
    fun offByDefaultAndRequiresBothFieldAndRecording() {
        // Spec: P-2, P-8
        val logger = UsageLogger(app)
        assertFalse(UsageLogger.isRecording)
        assertFalse(logger.active)

        logger.beginField(allowed = true)
        assertFalse(logger.active)

        UsageLogger.setRecording(true)
        assertTrue(logger.active)

        logger.beginField(allowed = false)
        assertFalse(logger.active)

        logger.beginField(allowed = true)
        UsageLogger.setRecording(false)
        assertFalse(logger.active)
    }

    @Test
    fun identifiesOnlyTheAppsTypingGameField() {
        // Spec: P-2
        val pkg = "com.mirabelle.keyboard"
        assertFalse(UsageLogger.isTypingGameField(pkg, null))
        assertFalse(UsageLogger.isTypingGameField(pkg, EditorInfo().apply { packageName = "com.other" }))
        assertFalse(UsageLogger.isTypingGameField(pkg, EditorInfo().apply { packageName = pkg }))
        assertFalse(
            UsageLogger.isTypingGameField(
                pkg,
                EditorInfo().apply {
                    packageName = "com.other"
                    privateImeOptions = UsageLogger.TYPING_GAME_IME_OPTION
                }
            )
        )
        assertTrue(
            UsageLogger.isTypingGameField(
                pkg,
                EditorInfo().apply {
                    packageName = pkg
                    privateImeOptions = UsageLogger.TYPING_GAME_IME_OPTION
                }
            )
        )
    }

    @Test
    fun writesOnlyWhileRecordingAndStopsImmediately() {
        // Spec: P-2, P-8
        val logger = UsageLogger(app)
        logger.beginField(allowed = true)
        logger.log("before_start")
        UsageLogger.flush()
        assertTrue(UsageLogger.totalBytes(app) == 0L)

        UsageLogger.setRecording(true)
        logger.log("during_game")
        UsageLogger.setRecording(false)
        logger.log("after_pause")
        UsageLogger.flush()

        val exported = UsageLogger.buildExport(app).readText()
        assertTrue(exported.contains("\"during_game\""))
        assertFalse(exported.contains("\"before_start\""))
        assertFalse(exported.contains("\"after_pause\""))
    }

    @Test
    fun storesLogsAndCrashesInNoBackupFolderAndDeleteClearsExportsAndLegacy() {
        // Spec: P-2, P-7
        val noBackup = app.noBackupFilesDir.canonicalPath
        assertTrue(UsageLogger.logDir(app).canonicalPath.startsWith(noBackup))
        assertTrue(UsageLogger.crashFile(app).canonicalPath.startsWith(noBackup))

        val logger = UsageLogger(app)
        UsageLogger.setRecording(true)
        logger.logFromApp("test_session_start")
        UsageLogger.flush()
        val export = UsageLogger.buildExport(app)
        assertTrue(export.exists())

        val legacyDir = File(app.filesDir, "usage_log").apply { mkdirs() }
        val legacyFile = File(legacyDir, "old.jsonl").apply { writeText("old\n") }
        UsageLogger.recordCrash(app, IllegalStateException("secret typed text"))

        UsageLogger.deleteAll(app)
        assertTrue(UsageLogger.totalBytes(app) == 0L)
        assertFalse(export.exists())
        assertFalse(legacyFile.exists())

        // Crash log survives deleting typing-test logs and omits the exception message.
        val crash = UsageLogger.lastCrash(app)
        assertNotNull(crash)
        assertTrue(crash!!.contains("IllegalStateException"))
        assertFalse(crash.contains("secret typed text"))
    }

    @Test
    fun tailReturnsNewestWholeLinesAndCrashLogIsCapped() {
        // Spec: P-2, P-7
        val dir = UsageLogger.logDir(app).apply { mkdirs() }
        val file = File(dir, "log-2026-01-01.jsonl")
        file.writeText((1..200).joinToString("\n", postfix = "\n") { "line-$it-${"x".repeat(40)}" })
        val tail = UsageLogger.tail(app, 120)
        assertTrue(tail.length <= 120)
        assertTrue(tail.endsWith("line-200-${"x".repeat(40)}"))
        assertFalse(tail.contains("line-1-"))

        val crashFile = UsageLogger.crashFile(app)
        crashFile.parentFile?.mkdirs()
        crashFile.writeText((1..3000).joinToString("\n", postfix = "\n") { """{"t":$it,"e":"crash","stack":["E","${"a".repeat(100)}"]}""" })
        UsageLogger.recordCrash(app, RuntimeException("boom"))
        assertTrue(crashFile.readLines().count { it.isNotBlank() } <= 100)
        assertTrue(UsageLogger.lastCrash(app)!!.contains("RuntimeException"))
    }

    @Test
    fun clearExportCacheRemovesLeftoverExportsAndRunsOnStartup() {
        // Spec: P-2
        val logger = UsageLogger(app)
        logger.beginField(allowed = true)
        UsageLogger.setRecording(true)
        logger.log("during_game")

        val export = UsageLogger.buildExport(app)
        assertTrue(export.exists())

        UsageLogger.clearExportCache(app)
        UsageLogger.flush()
        assertFalse(export.exists())
        assertTrue(UsageLogger.totalBytes(app) > 0L)

        val startupExport = UsageLogger.buildExport(app)
        assertTrue(startupExport.exists())
        app.onCreate()
        UsageLogger.flush()
        assertFalse(startupExport.exists())
        assertTrue(UsageLogger.totalBytes(app) > 0L)
    }

    @Test
    fun fileOperationsSerializeBehindQueuedWrites() {
        // Spec: P-2, P-8
        val logger = UsageLogger(app)
        logger.beginField(allowed = true)
        UsageLogger.setRecording(true)

        for (i in 0 until 50) logger.log("evt_$i")

        // Reads serialize on the writer executor without needing an explicit flush.
        assertTrue(UsageLogger.totalBytes(app) > 0L)
        val exported = UsageLogger.buildExport(app).readText()
        assertTrue(exported.contains("\"evt_0\""))
        assertTrue(exported.contains("\"evt_49\""))
        assertTrue(UsageLogger.tail(app, 200).contains("\"evt_49\""))

        for (i in 0 until 20) logger.log("after_tail_$i")
        UsageLogger.deleteAll(app)
        UsageLogger.flush()

        assertTrue(UsageLogger.totalBytes(app) == 0L)
        assertTrue(UsageLogger.tail(app, 200).isEmpty())
    }
}
