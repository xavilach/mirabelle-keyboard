package com.mirabelle.keyboard

import android.content.Intent
import android.net.Uri
import android.widget.Button
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsUpdatesTest {

    @After
    fun restoreActivityChecks() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).checkActivities(false)
    }

    @Test
    fun settingsCheckForUpdatesOpensReleasesPage() {
        // Spec: D-8
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val button = activity.findViewById<Button>(R.id.btnCheckUpdates)
        assertEquals("Check for updates", button.text.toString())

        button.performClick()

        val started = Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, started.action)
        assertEquals(Uri.parse(SettingsActivity.RELEASES_URL), started.data)
    }

    @Test
    fun settingsHandlesMissingBrowserGracefully() {
        // Spec: D-8
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).checkActivities(true)
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()

        activity.findViewById<Button>(R.id.btnCheckUpdates).performClick()

        assertEquals("Could not open a browser.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun manifestHasNoUpdaterQueriesOrInternetPermission() {
        // Spec: D-8, P-1
        val manifest = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml")
            .map(::File).first { it.isFile }.readText()
        assertFalse(manifest.contains("com.mirabelle.updater"))
        assertFalse(manifest.contains("<queries>"))
        assertFalse(manifest.contains("android.permission.INTERNET"))
    }
}
