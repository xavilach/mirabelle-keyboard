package com.mirabelle.updater

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.Switch
import android.widget.TextView
import java.lang.ref.WeakReference

/**
 * The updater's screen (D-3): installed and latest versions of the keyboard and of the updater,
 * Install buttons, the latest release's notes (D-7), "Check now" and the automatic-updates switch.
 */
class UpdaterActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var release: Release? = null
    private lateinit var status: TextView
    private var scheduleError: String? = null
    private var checkGeneration = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_updater)
        status = findViewById(R.id.status)
        val prefs = getSharedPreferences(Updater.PREFS, Context.MODE_PRIVATE)
        findViewById<Switch>(R.id.autoUpdate).apply {
            isChecked = prefs.getBoolean(Updater.KEY_AUTO, true)
            setOnCheckedChangeListener { _, on ->
                prefs.edit().putBoolean(Updater.KEY_AUTO, on).apply()
                runCatching { UpdateJob.schedule(this@UpdaterActivity) }
                    .onSuccess { scheduleError = null }
                    .onFailure {
                        scheduleError = it.message ?: it.javaClass.simpleName
                        status.text = scheduleError
                    }
            }
        }
        findViewById<Button>(R.id.checkNow).setOnClickListener { check() }
        findViewById<Button>(R.id.installKeyboard).setOnClickListener {
            install(release?.keyboard, Releases.KEYBOARD_PACKAGE)
        }
        findViewById<Button>(R.id.installUpdater).setOnClickListener { install(release?.updater, packageName) }
        // A refused schedule must not keep the screen from opening: show it instead.
        runCatching { UpdateJob.schedule(this) }.onFailure {
            scheduleError = it.message ?: it.javaClass.simpleName
            status.text = scheduleError
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
        }
        check()
    }

    override fun onResume() {
        super.onResume()
        current = WeakReference(this)
        isShown = true
        show()
    }

    override fun onPause() {
        isShown = false
        current = WeakReference(null)
        super.onPause()
    }

    /** Shows [release] as if it had just been read (tests). */
    internal fun showRelease(release: Release) {
        this.release = release
        show()
    }

    private fun check() {
        val gen = ++checkGeneration
        if (scheduleError == null) status.setText(R.string.checking)
        Thread {
            val result = runCatching { fetchLatest() }
            main.post {
                if (isDestroyed || isFinishing || gen != checkGeneration) return@post
                result.onSuccess {
                    release = it
                    status.text = scheduleError ?: ""
                }.onFailure { status.text = getString(R.string.check_failed, it.message ?: it.javaClass.simpleName) }
                show()
            }
        }.start()
    }

    private fun install(apk: Apk?, packageName: String) {
        apk ?: return
        if (!packageManager.canRequestPackageInstalls()) {
            status.setText(R.string.allow_text)
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${this.packageName}")))
            return
        }
        val btn = findViewById<Button>(if (packageName == this.packageName) R.id.installUpdater else R.id.installKeyboard)
        btn.isEnabled = false
        status.text = getString(R.string.downloading, apk.version)
        Thread {
            val result = runCatching { Updater.downloadAndInstall(applicationContext, apk, packageName) }
            main.post {
                if (isDestroyed || isFinishing) return@post
                btn.isEnabled = true
                result.onFailure { status.text = getString(R.string.check_failed, it.message ?: it.javaClass.simpleName) }
            }
        }.start()
    }

    /** Fills in both rows from the installed versions and the last release read. */
    private fun show() {
        row(Releases.KEYBOARD_PACKAGE, release?.keyboard, R.id.keyboardVersions, R.id.installKeyboard)
        row(packageName, release?.updater, R.id.updaterVersions, R.id.installUpdater)
        val notes = release?.notes.orEmpty()
        findViewById<TextView>(R.id.releaseNotes).apply {
            visibility = if (notes.isBlank()) View.GONE else View.VISIBLE
            text = getString(R.string.whats_new, release?.keyboard?.version ?: "", notes)
        }
    }

    private fun row(packageName: String, latest: Apk?, versionsId: Int, buttonId: Int) {
        val installed = Updater.installedVersion(this, packageName)
        findViewById<TextView>(versionsId).text = getString(
            R.string.versions,
            installed ?: getString(R.string.not_installed),
            latest?.version ?: "–"
        )
        val newer = Releases.newer(latest, installed)
        findViewById<Button>(buttonId).apply {
            visibility = if (newer != null) View.VISIBLE else View.GONE
            text = getString(R.string.install, newer?.version ?: "")
        }
    }

    companion object {
        /** True while the screen is in front: an install confirmation can be shown at once. */
        @Volatile
        internal var fetchLatest: () -> Release = Updater::latest

        @Volatile var isShown = false

        @Volatile
        private var current = WeakReference<UpdaterActivity>(null)

        /** Shows [message] on the screen if it is open, and refreshes the versions. */
        fun report(message: String) {
            val activity = current.get() ?: return
            activity.main.post {
                if (activity.isDestroyed || activity.isFinishing) return@post
                activity.status.text = message
                activity.show()
            }
        }
    }
}
