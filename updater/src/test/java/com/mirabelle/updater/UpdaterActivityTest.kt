package com.mirabelle.updater

import android.app.job.JobScheduler
import android.content.pm.PackageManager
import android.widget.TextView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdaterActivityTest {

    @Before
    fun stubNetwork() {
        UpdaterActivity.fetchLatest = { Release(null, null, "") }
    }

    @After
    fun restoreNetwork() {
        UpdaterActivity.fetchLatest = Updater::latest
    }

    @Test
    fun theScreenOpensAndSchedulesTheCheck() {
        // Spec: D-3
        val activity = Robolectric.buildActivity(UpdaterActivity::class.java).setup().get()
        val keyboard = activity.findViewById<TextView>(R.id.keyboardVersions).text.toString()
        assertTrue(keyboard, keyboard.contains(activity.getString(R.string.not_installed)))
        val scheduler = activity.getSystemService(JobScheduler::class.java)
        assertEquals(1, scheduler.allPendingJobs.size)
        assertNotNull(scheduler.allPendingJobs.first().networkType)
    }

    @Test
    fun theManifestAsksForWhatTheJobNeeds() {
        // Spec: D-3
        val context = RuntimeEnvironment.getApplication()
        val info = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
        val asked = info.requestedPermissions!!.toSet()
        assertTrue("android.permission.ACCESS_NETWORK_STATE" in asked)
        assertTrue("android.permission.RECEIVE_BOOT_COMPLETED" in asked)
    }

    @Test
    fun theLatestReleasesNotesAreShown() {
        // Spec: D-7
        val activity = Robolectric.buildActivity(UpdaterActivity::class.java).setup().get()
        val notes = activity.findViewById<TextView>(R.id.releaseNotes)
        activity.showRelease(Release(Apk("1.24.0", "https://example.org/k.apk"), null, "• One.\n• Two."))
        assertEquals(android.view.View.VISIBLE, notes.visibility)
        assertEquals("What's new in 1.24.0\n• One.\n• Two.", notes.text.toString())
        activity.showRelease(Release(null, null, ""))
        assertEquals(android.view.View.GONE, notes.visibility)
    }
}
