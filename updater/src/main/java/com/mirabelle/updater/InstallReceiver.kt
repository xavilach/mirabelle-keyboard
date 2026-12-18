package com.mirabelle.updater

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build

/**
 * The package installer's answer (D-4): shows Android's confirmation screen when needed and
 * reports the result on [UpdaterActivity].
 */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val name = intent.getStringExtra(PackageInstaller.EXTRA_PACKAGE_NAME)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = confirmation(intent) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(confirm) }.onFailure {
                    UpdaterActivity.report(context.getString(R.string.confirm_failed))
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
}
