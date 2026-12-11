package com.mirabelle.updater

import org.json.JSONObject

/** An APK of a release: its version (from its file name) and where to download it. */
data class Apk(val version: String, val url: String)

/** The APKs of a GitHub release that the updater knows, the keyboard's and its own, and its notes. */
data class Release(val keyboard: Apk?, val updater: Apk?, val notes: String = "")

/** Reads a GitHub release and decides what to offer (D-2). */
object Releases {
    const val REPO = "xavilach/mirabelle-keyboard"
    const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
    const val KEYBOARD_PACKAGE = "com.mirabelle.keyboard"
    const val KEYBOARD_PREFIX = "mirabelle-"
    const val UPDATER_PREFIX = "mirabelle-updater-"

    private val VERSION = Regex("""\d+(\.\d+)*""")

    /** The keyboard and updater APKs and the notes of the release JSON from [LATEST_URL]. */
    fun parse(json: String): Release {
        val release = JSONObject(json)
        val assets = release.optJSONArray("assets")
        var keyboard: Apk? = null
        var updater: Apk? = null
        for (i in 0 until (assets?.length() ?: 0)) {
            val asset = assets!!.getJSONObject(i)
            val name = asset.optString("name")
            val url = asset.optString("browser_download_url")
            if (url.isEmpty()) continue
            versionOf(name, UPDATER_PREFIX)?.let { updater = Apk(it, url) }
            versionOf(name, KEYBOARD_PREFIX)?.let { keyboard = Apk(it, url) }
        }
        return Release(keyboard, updater, notes(release.optString("body")))
    }

    /** The release notes (D-7): the body's "- " lines, each as "• line"; nothing else of the body. */
    fun notes(body: String): String =
        body.lines().map { it.trim() }.filter { it.startsWith("- ") }
            .joinToString("\n") { "• " + it.removePrefix("- ").trim() }

    /** "1.18.0" for "mirabelle-1.18.0.apk" and [KEYBOARD_PREFIX]; null for any other name. */
    fun versionOf(name: String, prefix: String): String? {
        if (!name.startsWith(prefix) || !name.endsWith(".apk")) return null
        val version = name.substring(prefix.length, name.length - ".apk".length)
        return version.takeIf { VERSION.matches(it) }
    }

    /** [apk] when it is newer than [installed] (null: not installed), else null. */
    fun newer(apk: Apk?, installed: String?): Apk? {
        if (apk == null) return null
        if (installed == null) return apk
        return apk.takeIf { compare(it.version, installed) > 0 }
    }

    /** Compares versions number by number ("1.10.0" > "1.9.2"); anything after the numbers is ignored. */
    fun compare(a: String, b: String): Int {
        val x = numbers(a)
        val y = numbers(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    private fun numbers(version: String): List<Int> =
        VERSION.find(version)?.value?.split('.')?.map { it.toInt() } ?: emptyList()
}
