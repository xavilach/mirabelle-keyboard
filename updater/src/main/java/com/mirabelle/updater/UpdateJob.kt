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
    @Volatile
    private var worker: Thread? = null

    @Volatile
    private var stopped = false

    override fun onStartJob(params: JobParameters): Boolean {
        stopped = false
        val t = Thread {
            var retry = false
            try {
                if (packageManager.canRequestPackageInstalls()) {
                    Updater.updateAll(this)
                } else {
                    val release = Updater.latest()
                    val kbNew = Releases.newer(release.keyboard, Updater.installedVersion(this, Releases.KEYBOARD_PACKAGE)) != null
                    val upNew = Releases.newer(release.updater, Updater.installedVersion(this, packageName)) != null
                    if (kbNew || upNew) {
                        val allow = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))
                        InstallReceiver.notify(this, packageName, getString(R.string.allow_title), getString(R.string.allow_text), allow)
                    }
                }
            } catch (_: Exception) {
                retry = true // no network or GitHub busy: try again later
            } finally {
                if (!stopped) jobFinished(params, retry)
            }
        }
        worker = t
        t.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        stopped = true
        worker?.interrupt()
        return true
    }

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
            check(scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS) { "Could not schedule automatic update check" }
        }
    }
}
