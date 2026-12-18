package com.mirabelle.updater

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/**
 * Checks this repository's latest GitHub release and installs the keyboard or updater APK it
 * holds (D-1, D-4). Network calls block: call them off the main thread.
 */
object Updater {
    const val PREFS = "updater"
    const val KEY_AUTO = "auto_update"
    const val CHANNEL = "updates"
    private const val TIMEOUT_MS = 20_000
    private const val MAX_REDIRECTS = 5
    private const val MAX_JSON_BYTES = 1024L * 1024L
    private const val MAX_APK_BYTES = 100L * 1024L * 1024L

    private val installLock = Any()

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

    /** Downloads [apk], verifies its signing certificate matches this updater, and installs it. */
    fun downloadAndInstall(context: Context, apk: Apk, packageName: String) {
        check(Releases.isAllowedAssetUrl(apk.url)) { "Refused download URL" }
        synchronized(installLock) {
            val file = File.createTempFile("update-$packageName-", ".apk", context.cacheDir)
            try {
                val connection = openFollowing(apk.url, Releases::isAllowedDownloadUrl)
                try {
                    check(connection.responseCode == HttpURLConnection.HTTP_OK) { "Download answered ${connection.responseCode}" }
                    val length = connection.contentLengthLong
                    check(length <= MAX_APK_BYTES) { "APK too large ($length bytes)" }
                    connection.inputStream.use { input ->
                        file.outputStream().use { out -> copyBounded(input, out, MAX_APK_BYTES) }
                    }
                } finally {
                    connection.disconnect()
                }
                check(matchesOwnSignature(context, file)) { "APK signature does not match updater" }
                install(context, file, packageName)
            } finally {
                file.delete()
            }
        }
    }

    private fun matchesOwnSignature(context: Context, apkFile: File): Boolean {
        val pm = context.packageManager
        val own = signerDigests(pm, context.packageName, isArchive = false)
        if (own.isEmpty()) return false
        val incoming = signerDigests(pm, apkFile.path, isArchive = true)
        return incoming.isNotEmpty() && incoming.any { it in own }
    }

    @Suppress("DEPRECATION")
    private fun signerDigests(pm: PackageManager, target: String, isArchive: Boolean): Set<String> {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            PackageManager.GET_SIGNATURES
        }
        val info = if (isArchive) pm.getPackageArchiveInfo(target, flags) else pm.getPackageInfo(target, flags)
        info ?: return emptySet()
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners
        } else {
            info.signatures
        } ?: return emptySet()
        val md = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig -> md.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    private fun install(context: Context, file: File, packageName: String) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(packageName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                file.inputStream().use { input ->
                    session.openWrite(packageName, 0, file.length()).use { out ->
                        input.copyTo(out)
                        session.fsync(out)
                    }
                }
                val result = Intent(context, InstallReceiver::class.java).setPackage(context.packageName)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                session.commit(PendingIntent.getBroadcast(context, id, result, flags).intentSender)
            }
        } catch (t: Throwable) {
            runCatching { installer.abandonSession(id) }
            throw t
        }
    }

    /**
     * Checks and installs what is newer; when both are newer, installs the keyboard first and
     * leaves the updater for the next check so self-update never kills the keyboard's callback.
     */
    fun updateAll(context: Context): String {
        val release = latest()
        val keyboard = Releases.newer(release.keyboard, installedVersion(context, Releases.KEYBOARD_PACKAGE))
        if (keyboard != null) {
            downloadAndInstall(context, keyboard, Releases.KEYBOARD_PACKAGE)
            return context.getString(R.string.installing, keyboard.version)
        }
        val updater = Releases.newer(release.updater, installedVersion(context, context.packageName))
        if (updater != null) {
            downloadAndInstall(context, updater, context.packageName)
            return context.getString(R.string.installing_updater, updater.version)
        }
        return context.getString(R.string.up_to_date)
    }

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.channel_name), NotificationManager.IMPORTANCE_DEFAULT)
            )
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
        var current = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            check(allow(current)) { "Refused URL host or scheme" }
            val connection = open(current).apply(configure)
            val code = connection.responseCode
            if (code in setOf(301, 302, 303, 307, 308)) {
                val location = connection.getHeaderField("Location")
                connection.disconnect()
                check(!location.isNullOrBlank()) { "Redirect missing Location" }
                current = URI(current).resolve(location).toString()
                continue
            }
            return connection
        }
        error("Too many redirects")
    }

    private fun open(url: String): HttpsURLConnection {
        val conn = URL(url).openConnection()
        check(conn is HttpsURLConnection) { "HTTPS required" }
        return conn.apply {
            connectTimeout = TIMEOUT_MS
            readTimeout = TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("User-Agent", "Mirabelle-Updater")
        }
    }
}
