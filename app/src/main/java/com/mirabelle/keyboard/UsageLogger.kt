package com.mirabelle.keyboard

import android.content.Context
import android.view.inputmethod.EditorInfo
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import kotlin.math.abs
import org.json.JSONArray
import org.json.JSONObject

/**
 * On-device typing-test log for tuning the keyboard. Nothing ever leaves the phone unless the user
 * exports it from Settings (the app has no INTERNET permission).
 *
 * One JSON object per line in `no_backup/usage_log/log-YYYY-MM-DD.jsonl` (excluded from Android
 * backups). Every event has "t" (epoch ms) and "e" (event type). Coordinates are in keyboard-window
 * pixels, the same space as the key rectangles in the "layout" event.
 *
 * There is no general usage log: recording is held in memory only, off by default, enabled only
 * while a [TypingTest] session is actively running, and limited to the typing test field itself
 * (P-2, P-8).
 */
class UsageLogger(context: Context) {

    private val appContext = context.applicationContext
    private var fieldAllowed = false

    /** True while the current field is the typing test and a session is actively recording. */
    val active: Boolean get() = fieldAllowed && isRecording

    fun beginField(allowed: Boolean) {
        fieldAllowed = allowed
    }

    /** For events from the typing test screen itself, written only while a session is recording. */
    fun logFromApp(type: String, fill: JSONObject.() -> Unit = {}) {
        if (isRecording) write(type, fill)
    }

    fun log(type: String, fill: JSONObject.() -> Unit = {}) {
        if (!active) return
        write(type, fill)
    }

    private fun write(type: String, fill: JSONObject.() -> Unit) {
        val now = System.currentTimeMillis()
        val obj = JSONObject().put("t", now).put("e", type)
        obj.fill()
        val line = obj.toString()
        val dir = logDir(appContext)
        writer.execute {
            runCatching {
                dir.mkdirs()
                File(dir, "log-${dayFormat.format(Date(now))}.jsonl").appendText(line + "\n")
                // Listing the folder is slow: only check it every TRIM_EVERY writes.
                if (++writes % TRIM_EVERY == 1) trimIfNeeded(dir)
            }
        }
    }

    companion object {
        const val PREFS = "mirabelle"
        const val TYPING_GAME_IME_OPTION = "com.mirabelle.keyboard.TYPING_GAME"

        private const val MAX_BYTES = 50L * 1024 * 1024
        private const val TRIM_EVERY = 500
        private const val EXPORT_MAX_AGE_MS = 60L * 60 * 1000
        private const val LEGACY_PREF_PREFIX = "usage_log_"
        private const val MAX_CRASH_BYTES = 256L * 1024L
        private const val MAX_CRASH_LINES = 100

        private val writer = Executors.newSingleThreadExecutor { r ->
            Thread(r, "mirabelle-log").apply {
                isDaemon = true
                priority = Thread.MIN_PRIORITY
            }
        }
        private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        private var writes = 0

        private val listeners = CopyOnWriteArrayList<(Boolean) -> Unit>()

        /** True only while a typing test session is actively running (never persisted across restarts). */
        @Volatile
        var isRecording: Boolean = false
            private set

        fun setRecording(on: Boolean) {
            if (isRecording == on) return
            isRecording = on
            for (listener in listeners) listener(on)
        }

        fun addRecordingListener(listener: (Boolean) -> Unit) {
            listeners.add(listener)
        }

        fun removeRecordingListener(listener: (Boolean) -> Unit) {
            listeners.remove(listener)
        }

        /** True only when [info] belongs to this app's typing test input field. */
        fun isTypingGameField(packageName: String, info: EditorInfo?): Boolean =
            info != null && info.packageName == packageName && info.privateImeOptions == TYPING_GAME_IME_OPTION

        private fun trimIfNeeded(dir: File) {
            val files = dir.listFiles()?.sortedBy { it.name } ?: return
            var total = files.sumOf { it.length() }
            for (f in files) {
                if (total <= MAX_BYTES || f == files.last()) break
                total -= f.length()
                f.delete()
            }
        }

        /** Blocks until queued log writes finish (tests). */
        internal fun flush() {
            writer.submit {}.get()
        }

        private fun <T> runOnWriter(block: () -> T): T = try {
            writer.submit(Callable { block() }).get()
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }

        fun logDir(context: Context): File = File(context.noBackupFilesDir, "usage_log")

        /** A usage log folder outside the no-backup storage; only ever deleted. */
        private fun legacyLogDir(context: Context): File = File(context.filesDir, "usage_log")

        private fun exportDir(context: Context): File = File(context.cacheDir, "export")

        /**
         * Deletes the cached exports over an hour old, on the log executor. Newer ones
         * stay: the app picked in Share may still be reading its file.
         */
        fun clearOldExports(context: Context) {
            val dir = exportDir(context)
            writer.execute { runCatching { deleteOldExports(dir) } }
        }

        private fun deleteOldExports(dir: File) {
            val now = System.currentTimeMillis()
            // The distance either way: a clock set back must not keep a file for longer.
            dir.listFiles()?.filter { abs(now - it.lastModified()) > EXPORT_MAX_AGE_MS }?.forEach { it.delete() }
        }

        /** Deletes a usage log folder and settings that no session writes, on the log executor (P-2). */
        fun deleteLegacyLogs(context: Context) {
            val dir = legacyLogDir(context)
            writer.execute {
                runCatching { dir.deleteRecursively() }
                runCatching {
                    val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                    val keys = prefs.all.keys.filter { it.startsWith(LEGACY_PREF_PREFIX) }
                    if (keys.isNotEmpty()) prefs.edit().also { edit -> keys.forEach(edit::remove) }.apply()
                }
            }
        }

        fun crashFile(context: Context): File = File(context.noBackupFilesDir, "crash.jsonl")

        /** The newest recorded crash, first lines only, or null. */
        fun lastCrash(context: Context): String? {
            val f = crashFile(context)
            if (!f.exists()) return null
            return try {
                val o = JSONObject(f.readLines().last { it.isNotBlank() })
                val stack = o.getJSONArray("stack")
                val time = SimpleDateFormat("d MMM HH:mm", Locale.US).format(Date(o.getLong("t")))
                time + "\n" + (0 until minOf(stack.length(), 6)).joinToString("\n") { stack.getString(it) }
            } catch (_: Exception) {
                null
            }
        }

        /**
         * Records a crash in the no-backup folder (P-7): exception types and code lines only,
         * never their messages (which could hold text).
         */
        fun recordCrash(context: Context, error: Throwable) {
            try {
                val frames = JSONArray()
                var t: Throwable? = error
                var depth = 0
                while (t != null && depth < 4) {
                    frames.put(t.javaClass.name)
                    t.stackTrace.take(25).forEach { frames.put("  at $it") }
                    t = t.cause
                    depth++
                }
                val line = JSONObject().put("t", System.currentTimeMillis()).put("e", "crash").put("stack", frames)
                val f = crashFile(context)
                f.parentFile?.mkdirs()
                f.appendText(line.toString() + "\n")
                if (f.length() > MAX_CRASH_BYTES) {
                    val kept = f.readLines().filter { it.isNotBlank() }.takeLast(MAX_CRASH_LINES)
                    f.writeText(kept.joinToString("\n", postfix = "\n"))
                }
            } catch (_: Throwable) {
                // Never let recording a crash cause another one.
            }
        }

        fun totalBytes(context: Context): Long {
            val dir = logDir(context)
            return runOnWriter { dir.listFiles()?.sumOf { it.length() } ?: 0L }
        }

        /** Deletes all typing-test logs, any legacy log folder and cached exports; keeps crashes. */
        fun deleteAll(context: Context) {
            val dir = logDir(context)
            val legacy = legacyLogDir(context)
            val exports = exportDir(context)
            runOnWriter {
                dir.listFiles()?.forEach { it.delete() }
                legacy.deleteRecursively()
                exports.listFiles()?.forEach { it.delete() }
            }
        }

        /** Concatenates all day files into an export file of its own and returns it; none is left on failure. */
        fun buildExport(context: Context): File {
            val dir = logDir(context)
            val outDir = exportDir(context)
            return runOnWriter {
                outDir.mkdirs()
                deleteOldExports(outDir)
                val file = File(outDir, exportName("-" + UUID.randomUUID().toString().take(8)))
                try {
                    file.outputStream().use { copyLog(dir, it) }
                } catch (e: Exception) {
                    file.delete()
                    throw e
                }
                file
            }
        }

        /** Writes all day files to [out], which stays open. */
        fun writeExport(context: Context, out: OutputStream) {
            val dir = logDir(context)
            runOnWriter { copyLog(dir, out) }
        }

        private fun copyLog(dir: File, out: OutputStream) {
            val w = out.bufferedWriter()
            dir.listFiles()?.sortedBy { it.name }?.forEach { f ->
                f.bufferedReader().useLines { lines -> lines.forEach { w.write(it); w.newLine() } }
            }
            w.flush()
        }

        /** Export file name: plain .txt (one JSON object per line), which more apps accept than .jsonl. */
        fun exportName(suffix: String = ""): String =
            "mirabelle-usage-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}$suffix.txt"

        /** The newest whole lines of the log, at most [maxChars] characters (reads from the end). */
        fun tail(context: Context, maxChars: Int): String {
            if (maxChars <= 0) return ""
            val dir = logDir(context)
            return runOnWriter {
                val lines = ArrayDeque<String>()
                var size = 0
                val budgetBytes = maxChars.toLong() * 4L + 1024L
                for (f in dir.listFiles()?.sortedByDescending { it.name }.orEmpty()) {
                    val chunk = readTailUtf8(f, budgetBytes)
                    for (line in chunk.lineSequence().toList().asReversed()) {
                        if (line.isEmpty() && lines.isEmpty()) continue
                        if (size + line.length + 1 > maxChars) return@runOnWriter lines.joinToString("\n")
                        lines.addFirst(line)
                        size += line.length + 1
                    }
                }
                lines.joinToString("\n")
            }
        }

        private fun readTailUtf8(file: File, maxBytes: Long): String {
            val len = file.length()
            if (len <= 0L) return ""
            val start = (len - maxBytes).coerceAtLeast(0L)
            val bytes = ByteArray((len - start).toInt())
            RandomAccessFile(file, "r").use { raf ->
                raf.seek(start)
                raf.readFully(bytes)
            }
            var offset = 0
            if (start > 0L) {
                val nl = bytes.indexOf('\n'.code.toByte())
                if (nl < 0) return ""
                offset = nl + 1
            }
            return String(bytes, offset, bytes.size - offset, Charsets.UTF_8)
        }

        fun jsonList(items: List<String>) = JSONArray(items)
    }
}
