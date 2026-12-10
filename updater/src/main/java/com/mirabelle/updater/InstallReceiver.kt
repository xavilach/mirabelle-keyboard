package com.mirabelle.updater

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/**
 * The package installer's answer (D-4): when Android wants a confirmation, it is shown at once
 * if the updater's screen is open, otherwise a notification asks for it.
 */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val name = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = confirmation(intent) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (UpdaterActivity.isShown) {
                    context.startActivity(confirm)
                } else {
                    notify(context, context.getString(R.string.confirm_title), context.getString(R.string.confirm_text), confirm)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> {
                UpdaterActivity.report(context.getString(R.string.installed_done, label(context, name)))
            }
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: status.toString()
                UpdaterActivity.report(context.getString(R.string.install_failed, label(context, name), message))
            }
        }
    }

    private fun label(context: Context, packageName: String?) =
        context.getString(if (packageName == context.packageName) R.string.updater_name else R.string.keyboard_name)

    private fun confirmation(intent: Intent): Intent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
    } else {
        @Suppress("DEPRECATION")
        intent.getParcelableExtra(Intent.EXTRA_INTENT)
    }

    companion object {
        private const val NOTIFICATION_ID = 1

        /** Posts the updater's one notification; tapping it opens [target]. */
        fun notify(context: Context, title: String, text: String, target: Intent) {
            Updater.ensureChannel(context)
            val tap = PendingIntent.getActivity(
                context,
                0,
                target,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = Notification.Builder(context, Updater.CHANNEL)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(text)
                .setContentIntent(tap)
                .setAutoCancel(true)
                .build()
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.areNotificationsEnabled()) manager.notify(NOTIFICATION_ID, notification)
        }
    }
}
