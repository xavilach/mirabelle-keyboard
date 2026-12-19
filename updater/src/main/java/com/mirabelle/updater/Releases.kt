package com.mirabelle.updater

import java.math.BigInteger
import java.net.URI
import org.json.JSONObject

/** An APK of a release: its version (from its file name) and where to download it. */
data class Apk(val version: String, val url: String)

/** The APKs of a GitHub release that the updater knows, the keyboard's and its own, and its notes. */
data class Release(val keyboard: Apk?, val updater: Apk?, val notes: String = "")

/** Reads a GitHub release and decides what to offer (D-1, D-2). */
object Releases {
    const val REPO = "xavilach/mirabelle-keyboard"
    const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"
    const val KEYBOARD_PACKAGE = "com.mirabelle.keyboard"
    const val KEYBOARD_PREFIX = "mirabelle-"
    const val UPDATER_PREFIX = "mirabelle-updater-"

    private val VERSION = Regex("""\d+(\.\d+)*""")

    /** True only for canonical HTTPS release asset URLs belonging directly to [REPO] on github.com (D-1). */
    fun isAllowedAssetUrl(url: String): Boolean {
        val uri = runCatching { URI(url) }.getOrNull() ?: return false
        val rawPath = uri.rawPath ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (!uri.host.equals("github.com", ignoreCase = true)) return false
        if (uri.port != -1 || uri.userInfo != null) return false
        if (!uri.rawAuthority.equals("github.com", ignoreCase = true)) return false
        if (uri.normalize().rawPath != rawPath) return false
        if (rawPath.split('/').any { it == "." || it == ".." }) return false
        if (rawPath.contains("%2e", ignoreCase = true) ||
            rawPath.contains("%2f", ignoreCase = true) ||
            rawPath.contains("%5c", ignoreCase = true)
        ) {
            return false
        }
        return uri.path?.startsWith("/$REPO/releases/download/") == true
    }

    /** The keyboard and updater APKs and the notes of the release JSON from [LATEST_URL]. */
    fun parse(json: String): Release {
        val release = JSONObject(json)
        val assets = release.optJSONArray("assets")
        var keyboard: Apk? = null
        var updater: Apk? = null
        for (i in 0 until (assets?.length() ?: 0)) {
            val asset = assets?.optJSONObject(i) ?: continue
            if (asset.isNull("name") || asset.isNull("browser_download_url")) continue
            val name = asset.optString("name")
            val url = asset.optString("browser_download_url")
            if (!isAllowedAssetUrl(url)) continue
            versionOf(name, UPDATER_PREFIX)?.let { v ->
                if (updater == null || compare(v, updater!!.version) > 0) updater = Apk(v, url)
            }
            versionOf(name, KEYBOARD_PREFIX)?.let { v ->
                if (keyboard == null || compare(v, keyboard!!.version) > 0) keyboard = Apk(v, url)
            }
        }
        val body = if (release.isNull("body")) "" else release.optString("body")
        return Release(keyboard, updater, notes(body))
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
            val d = x.getOrElse(i) { BigInteger.ZERO }.compareTo(y.getOrElse(i) { BigInteger.ZERO })
            if (d != 0) return d
        }
        return 0
    }

    private fun numbers(version: String): List<BigInteger> =
        VERSION.find(version)?.value?.split('.')?.mapNotNull { it.toBigIntegerOrNull() } ?: emptyList()
}
