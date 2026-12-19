package com.mirabelle.updater

import android.content.Context
import android.content.pm.PackageManager
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import javax.net.ssl.HttpsURLConnection

/**
 * Checks this repository's latest GitHub release (D-1). Network calls block: call them off the
 * main thread.
 */
object Updater {
    private const val TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_JSON_BYTES = 1024L * 1024L

    /** The installed version of [packageName], or null when it is not installed. */
    fun installedVersion(context: Context, packageName: String): String? = try {
        context.packageManager.getPackageInfo(packageName, 0).versionName ?: "0"
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    /** The latest release's keyboard and updater APKs. */
    fun latest(): Release {
        val connection = openFollowing(Releases.LATEST_URL, { it == Releases.LATEST_URL }) {
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK) { "GitHub answered ${connection.responseCode}" }
            val length = connection.contentLengthLong
            check(length <= MAX_JSON_BYTES) { "Release JSON too large ($length bytes)" }
            val body = ByteArrayOutputStream()
            connection.inputStream.use { copyBounded(it, body, MAX_JSON_BYTES) }
            return Releases.parse(body.toString(Charsets.UTF_8.name()))
        } finally {
            connection.disconnect()
        }
    }

    private fun copyBounded(input: InputStream, output: OutputStream, maxBytes: Long) {
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buf)
            if (read < 0) break
            total += read
            check(total <= maxBytes) { "Response exceeded $maxBytes bytes" }
            output.write(buf, 0, read)
        }
    }

    private fun openFollowing(
        initialUrl: String,
        allow: (String) -> Boolean,
        configure: HttpsURLConnection.() -> Unit = {}
    ): HttpsURLConnection {
        var current = URI(initialUrl)
        for (hop in 0..MAX_REDIRECTS) {
            check(allow(current.toString())) { "Refused URL host or scheme" }
            val connection = open(current).apply(configure)
            val code = connection.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                check(!location.isNullOrBlank()) { "Redirect missing Location" }
                current = current.resolve(location)
                continue
            }
            return connection
        }
        error("Too many redirects")
    }

    private fun open(uri: URI): HttpsURLConnection {
        val conn = uri.toURL().openConnection()
        check(conn is HttpsURLConnection) { "HTTPS required" }
        return conn.apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "Mirabelle-Updater")
        }
    }
}
