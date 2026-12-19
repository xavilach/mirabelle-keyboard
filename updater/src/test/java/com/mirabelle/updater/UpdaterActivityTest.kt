package com.mirabelle.updater

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.view.View
import android.widget.Button
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdaterActivityTest {

    private val validBase = "https://github.com/xavilach/mirabelle-keyboard/releases/download/v1.36.3"

    @Before
    fun stubNetwork() {
        UpdaterActivity.fetchLatest = { Release(null, null, "") }
    }

    @After
    fun restoreNetwork() {
        UpdaterActivity.fetchLatest = Updater::latest
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).checkActivities(false)
    }

    @Test
    fun theScreenOpensAndShowsInstalledVersions() {
        // Spec: D-3
        val activity = Robolectric.buildActivity(UpdaterActivity::class.java).setup().get()
        val keyboard = activity.findViewById<TextView>(R.id.keyboardVersions).text.toString()
        assertTrue(keyboard, keyboard.contains(activity.getString(R.string.not_installed)))
    }

    @Test
    fun theManifestAsksOnlyForMinimalPermissions() {
        // Spec: D-5
        val context = RuntimeEnvironment.getApplication()
        val info = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS or PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS
        )
        val asked = info.requestedPermissions?.toSet().orEmpty()
        assertEquals(setOf("android.permission.INTERNET"), asked)
        assertTrue(info.services.isNullOrEmpty())
        assertTrue(info.receivers.isNullOrEmpty())
    }

    @Test
    fun theLatestReleasesNotesAreShown() {
        // Spec: D-7
        val activity = Robolectric.buildActivity(UpdaterActivity::class.java).setup().get()
        val notes = activity.findViewById<TextView>(R.id.releaseNotes)
        activity.showRelease(Release(Apk("1.24.0", "$validBase/mirabelle-1.24.0.apk"), null, "• One.\n• Two."))
        assertEquals(View.VISIBLE, notes.visibility)
        assertEquals("What's new in 1.24.0\n• One.\n• Two.", notes.text.toString())
        activity.showRelease(Release(null, null, ""))
        assertEquals(View.GONE, notes.visibility)
    }

    @Test
    fun tappingDownloadOpensValidatedReleaseAssetInBrowser() {
        // Spec: D-3, D-4
        val activity = Robolectric.buildActivity(UpdaterActivity::class.java).setup().get()
        val keyboardUrl = "$validBase/mirabelle-1.36.3.apk"
        val updaterUrl = "$validBase/mirabelle-updater-9.9.9.apk"
        activity.showRelease(Release(Apk("1.36.3", keyboardUrl), Apk("9.9.9", updaterUrl)))

        val keyboardBtn = activity.findViewById<Button>(R.id.downloadKeyboard)
        assertEquals(View.VISIBLE, keyboardBtn.visibility)
        assertEquals(activity.getString(R.string.download, "1.36.3"), keyboardBtn.text.toString())
        keyboardBtn.performClick()

        val keyboardIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, keyboardIntent.action)
        assertEquals(Uri.parse(keyboardUrl), keyboardIntent.data)

        val updaterBtn = activity.findViewById<Button>(R.id.downloadUpdater)
        assertEquals(View.VISIBLE, updaterBtn.visibility)
        updaterBtn.performClick()

        val updaterIntent = Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, updaterIntent.action)
        assertEquals(Uri.parse(updaterUrl), updaterIntent.data)
    }

    @Test
    fun tappingDownloadRefusesInvalidUrl() {
        // Spec: D-1, D-4
        val activity = Robolectric.buildActivity(UpdaterActivity::class.java).setup().get()
        activity.showRelease(Release(Apk("1.36.3", "https://example.org/mirabelle-1.36.3.apk"), null))

        activity.findViewById<Button>(R.id.downloadKeyboard).performClick()

        assertNull(Shadows.shadowOf(activity).nextStartedActivity)
        assertEquals(
            activity.getString(R.string.invalid_url),
            activity.findViewById<TextView>(R.id.status).text.toString()
        )
    }

    @Test
    fun tappingDownloadHandlesMissingBrowserGracefully() {
        // Spec: D-4
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)
        val activity = Robolectric.buildActivity(UpdaterActivity::class.java).setup().get()
        val keyboardUrl = "$validBase/mirabelle-1.36.3.apk"
        activity.showRelease(Release(Apk("1.36.3", keyboardUrl), null))

        activity.findViewById<Button>(R.id.downloadKeyboard).performClick()

        assertEquals(
            activity.getString(R.string.browser_failed, "1.36.3"),
            activity.findViewById<TextView>(R.id.status).text.toString()
        )
    }
}
