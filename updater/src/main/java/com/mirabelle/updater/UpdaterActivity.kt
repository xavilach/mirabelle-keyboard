package com.mirabelle.updater

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView

/**
 * The updater's screen (D-3): installed and latest versions of the keyboard and of the updater,
 * Download buttons opening the validated APK URL in the system browser (D-4), the latest
 * release's notes (D-7) and "Check now".
 */
class UpdaterActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var release: Release? = null
    private lateinit var status: TextView
    private var checkGeneration = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_updater)
        status = findViewById(R.id.status)
        findViewById<Button>(R.id.checkNow).setOnClickListener { check() }
        findViewById<Button>(R.id.downloadKeyboard).setOnClickListener { openDownload(release?.keyboard) }
        findViewById<Button>(R.id.downloadUpdater).setOnClickListener { openDownload(release?.updater) }
        check()
    }

    override fun onResume() {
        super.onResume()
        show()
    }

    /** Shows [release] as if it had just been read (tests). */
    internal fun showRelease(release: Release) {
        this.release = release
        show()
    }

    private fun check() {
        val gen = ++checkGeneration
        status.setText(R.string.checking)
        Thread {
            val result = runCatching { fetchLatest() }
            main.post {
                if (isDestroyed || isFinishing || gen != checkGeneration) return@post
                result.onSuccess {
                    release = it
                    status.text = ""
                }.onFailure { status.text = getString(R.string.check_failed, it.message ?: it.javaClass.simpleName) }
                show()
            }
        }.start()
    }

    private fun openDownload(apk: Apk?) {
        apk ?: return
        if (!Releases.isAllowedAssetUrl(apk.url)) {
            status.setText(R.string.invalid_url)
            return
        }
        status.text = ""
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(apk.url))
        runCatching { startActivity(intent) }.onFailure {
            status.text = getString(R.string.browser_failed, apk.version)
        }
    }

    /** Fills in both rows from the installed versions and the last release read. */
    private fun show() {
        row(Releases.KEYBOARD_PACKAGE, release?.keyboard, R.id.keyboardVersions, R.id.downloadKeyboard)
        row(packageName, release?.updater, R.id.updaterVersions, R.id.downloadUpdater)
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
            text = getString(R.string.download, newer?.version ?: "")
        }
    }

    companion object {
        @Volatile
        internal var fetchLatest: () -> Release = Updater::latest
    }
}
