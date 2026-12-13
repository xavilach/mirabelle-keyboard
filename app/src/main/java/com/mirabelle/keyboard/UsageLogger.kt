package com.mirabelle.keyboard

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

/**
 * On-device usage log for tuning the keyboard. Nothing ever leaves the phone unless the user
 * exports it from Settings (the app has no INTERNET permission).
 *
 * One JSON object per line in files/usage_log/log-YYYY-MM-DD.jsonl. Every event has
 * "t" (epoch ms) and "e" (event type). Coordinates are in keyboard-window pixels, the same
 * space as the key rectangles in the "layout" event, so each tap can be compared with the
 * centre of every key.
 *
 * The service never calls the logger while [active] is false, which is the case in password,
 * email, URL, number and phone fields, in fields that ask for no personalised learning
 * (incognito tabs), and whenever logging is off: off by default, on for [ON_MS] once switched
 * on in Settings, and off again after any update of the app (P-2, P-8).
 */
class UsageLogger(context: Context) {

    private val dir = File(context.filesDir, "usage_log").apply { mkdirs() }
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val writer = Executors.newSingleThreadExecutor { r ->
        Thread(r, "mirabelle-log").apply { priority = Thread.MIN_PRIORITY }
    }
    private var writes = 0
    private val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    /** True while the current field may be logged. Set by the service at each field start. */
    var active: Boolean = false
        private set

    val enabledInSettings: Boolean get() = isEnabled(prefs)

    private var fieldAllowed = false

    fun beginField(allowed: Boolean) {
        fieldAllowed = allowed
        active = allowed && enabledInSettings
    }

    /** For events from the app's own screens (typing test), which are always fine to record. */
    fun logFromApp(type: String, fill: JSONObject.() -> Unit = {}) {
        if (enabledInSettings) write(type, fill)
    }

    fun log(type: String, fill: JSONObject.() -> Unit = {}) {
        if (!active || !enabledInSettings) return
        write(type, fill)
    }

    private fun write(type: String, fill: JSONObject.() -> Unit) {
        val now = System.currentTimeMillis()
        val obj = JSONObject().put("t", now).put("e", type)
        obj.fill()
        val line = obj.toString()
        writer.execute {
            runCatching {
                File(dir, "log-${dayFormat.format(Date(now))}.jsonl").appendText(line + "\n")
                // Listing the folder is slow: only check it every TRIM_EVERY writes.
                if (++writes % TRIM_EVERY == 1) trimIfNeeded()
            }
        }
    }

    private fun trimIfNeeded() {
        val files = dir.listFiles()?.sortedBy { it.name } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= MAX_BYTES || f == files.last()) break
            total -= f.length()
            f.delete()
        }
    }

    companion object {
        const val PREFS = "mirabelle"
        const val KEY_LOG_ENABLED = "usage_log_enabled"
        const val KEY_LOG_ON_AT = "usage_log_on_at"
        const val KEY_LOG_VERSION = "usage_log_version"

        /** How long the log stays on after the Settings switch turns it on. */
        const val ON_MS = 10 * 60 * 1000L
        private const val MAX_BYTES = 50L * 1024 * 1024
        private const val TRIM_EVERY = 500

        /**
         * On only if switched on in Settings less than [ON_MS] ago, by this version of the app:
         * an update or the clock running out turns it off.
         */
        fun isEnabled(
            prefs: android.content.SharedPreferences,
            now: Long = System.currentTimeMillis(),
            version: Int = BuildConfig.VERSION_CODE
        ): Boolean {
            if (!prefs.getBoolean(KEY_LOG_ENABLED, false)) return false
            if (prefs.getInt(KEY_LOG_VERSION, -1) != version) return false
            val since = now - prefs.getLong(KEY_LOG_ON_AT, Long.MIN_VALUE / 2)
            return since in 0 until ON_MS
        }

        /** The Settings switch: on starts the [ON_MS] window for this version. */
        fun setEnabled(
            prefs: android.content.SharedPreferences,
            on: Boolean,
            now: Long = System.currentTimeMillis(),
            version: Int = BuildConfig.VERSION_CODE
        ) {
            prefs.edit()
                .putBoolean(KEY_LOG_ENABLED, on)
                .putLong(KEY_LOG_ON_AT, now)
                .putInt(KEY_LOG_VERSION, version)
                .apply()
        }

        fun logDir(context: Context) = File(context.filesDir, "usage_log")

        /** The newest recorded crash, first lines only, or null. */
        fun lastCrash(context: Context): String? {
            val f = File(logDir(context), "crash.jsonl")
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
         * Records a crash in the log folder, logging on or off, so an export shows it: the
         * exception types and code lines only, never their messages (which could hold text).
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
                File(logDir(context).apply { mkdirs() }, "crash.jsonl").appendText(line.toString() + "\n")
            } catch (_: Throwable) {
                // Never let recording a crash cause another one.
            }
        }

        fun totalBytes(context: Context): Long =
            logDir(context).listFiles()?.sumOf { it.length() } ?: 0L

        fun deleteAll(context: Context) {
            logDir(context).listFiles()?.forEach { it.delete() }
        }

        /** Concatenates all day files into one export file and returns it. */
        fun buildExport(context: Context): File {
            val outDir = File(context.cacheDir, "export").apply { mkdirs() }
            outDir.listFiles()?.forEach { it.delete() }
            val out = File(outDir, exportName())
            out.bufferedWriter().use { w ->
                logDir(context).listFiles()?.sortedBy { it.name }?.forEach { f ->
                    f.bufferedReader().useLines { lines -> lines.forEach { w.write(it); w.newLine() } }
                }
            }
            return out
        }

        /** Export file name: plain .txt (one JSON object per line), which more apps accept than .jsonl. */
        fun exportName(): String =
            "mirabelle-usage-${SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())}.txt"

        /** The newest whole lines of the log, at most [maxChars] characters. */
        fun tail(context: Context, maxChars: Int): String {
            val lines = ArrayDeque<String>()
            var size = 0
            for (f in logDir(context).listFiles()?.sortedByDescending { it.name }.orEmpty()) {
                for (line in f.readLines().asReversed()) {
                    if (size + line.length + 1 > maxChars) return lines.joinToString("\n")
                    lines.addFirst(line)
                    size += line.length + 1
                }
            }
            return lines.joinToString("\n")
        }

        fun jsonList(items: List<String>) = JSONArray(items)
    }
}
