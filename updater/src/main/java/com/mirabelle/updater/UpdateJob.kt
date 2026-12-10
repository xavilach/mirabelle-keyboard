package com.mirabelle.updater

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import java.util.concurrent.TimeUnit

/** Automatic updates (D-5): about twice a day, with a network, installs whatever is newer. */
class UpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            var retry = false
            try {
                if (packageManager.canRequestPackageInstalls()) {
                    Updater.updateAll(this)
                } else if (Releases.newer(Updater.latest().keyboard, Updater.installedVersion(this, Releases.KEYBOARD_PACKAGE)) != null) {
                    // Installs from the updater are not allowed yet: ask for it.
                    val allow = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
                    InstallReceiver.notify(this, getString(R.string.allow_title), getString(R.string.allow_text), allow)
                }
            } catch (_: Exception) {
                retry = true // no network or GitHub busy: try again later
            }
            jobFinished(params, retry)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = true

    companion object {
        private const val JOB_ID = 1
        private val PERIOD_MS = TimeUnit.HOURS.toMillis(12)

        /** Schedules the check when automatic updates are on, cancels it when off. */
        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java)
            val on = context.getSharedPreferences(Updater.PREFS, Context.MODE_PRIVATE).getBoolean(Updater.KEY_AUTO, true)
            if (!on) {
                scheduler.cancel(JOB_ID)
                return
            }
            if (scheduler.getPendingJob(JOB_ID) != null) return
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, UpdateJob::class.java))
                .setPeriodic(PERIOD_MS)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .build()
            scheduler.schedule(job)
        }
    }
}
