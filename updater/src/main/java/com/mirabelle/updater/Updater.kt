package com.mirabelle.updater

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * Checks this repository's latest GitHub release and installs the keyboard or updater APK it
 * holds (D-1, D-4). Network calls block: call them off the main thread.
 */
object Updater {
    const val PREFS = "updater"
    const val KEY_AUTO = "auto_update"
    const val CHANNEL = "updates"
    private const val TIMEOUT_MS = 20_000

    /** The installed version of [packageName], or null when it is not installed. */
    fun installedVersion(context: Context, packageName: String): String? = try {
        context.packageManager.getPackageInfo(packageName, 0).versionName ?: "0"
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    /** The latest release's keyboard and updater APKs. */
    fun latest(): Release {
        val connection = open(Releases.LATEST_URL)
        connection.setRequestProperty("Accept", "application/vnd.github+json")
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK) { "GitHub answered ${connection.responseCode}" }
            return Releases.parse(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    /** Downloads [apk] and asks Android to install it as [packageName]; the result goes to [InstallReceiver]. */
    fun downloadAndInstall(context: Context, apk: Apk, packageName: String) {
        val file = File(context.cacheDir, "update-$packageName.apk")
        val connection = open(apk.url)
        try {
            check(connection.responseCode == HttpURLConnection.HTTP_OK) { "Download answered ${connection.responseCode}" }
            connection.inputStream.use { input -> file.outputStream().use { input.copyTo(it) } }
        } finally {
            connection.disconnect()
        }
        install(context, file, packageName)
    }

    private fun install(context: Context, file: File, packageName: String) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(packageName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // No confirmation where Android allows it: an app this updater installed before.
            params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            file.inputStream().use { input ->
                session.openWrite(packageName, 0, file.length()).use { out ->
                    input.copyTo(out)
                    session.fsync(out)
                }
            }
            val result = Intent(context, InstallReceiver::class.java).setPackage(context.packageName)
            // Mutable: the installer adds the status and the confirmation screen to it.
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
            session.commit(PendingIntent.getBroadcast(context, id, result, flags).intentSender)
        }
        file.delete()
    }

    /** Checks and installs whatever is newer; returns a short line saying what it did. */
    fun updateAll(context: Context): String {
        val release = latest()
        val keyboard = Releases.newer(release.keyboard, installedVersion(context, Releases.KEYBOARD_PACKAGE))
        val updater = Releases.newer(release.updater, installedVersion(context, context.packageName))
        // The keyboard first: installing the updater ends this process.
        if (keyboard != null) downloadAndInstall(context, keyboard, Releases.KEYBOARD_PACKAGE)
        if (updater != null) downloadAndInstall(context, updater, context.packageName)
        return when {
            keyboard != null -> context.getString(R.string.installing, keyboard.version)
            updater != null -> context.getString(R.string.installing_updater, updater.version)
            else -> context.getString(R.string.up_to_date)
        }
    }

    fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager.getNotificationChannel(CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, context.getString(R.string.channel_name), NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
    }

    private fun open(url: String): HttpURLConnection = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = TIMEOUT_MS
        readTimeout = TIMEOUT_MS
        instanceFollowRedirects = true
        setRequestProperty("User-Agent", "Mirabelle-Updater")
    }
}
