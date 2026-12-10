package com.mirabelle.updater

import android.app.job.JobScheduler
import android.content.pm.PackageManager
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdaterActivityTest {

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
}
