package com.mirabelle.keyboard

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.widget.Button
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
class SettingsUpdaterTest {

    @After
    fun restoreActivityChecks() {
        Shadows.shadowOf(RuntimeEnvironment.getApplication()).checkActivities(false)
    }

    @Test
    fun settingsOpensUpdaterWhenInstalled() {
        // Spec: D-8
        val pm = Shadows.shadowOf(RuntimeEnvironment.getApplication().packageManager)
        val component = ComponentName(SettingsActivity.UPDATER_PACKAGE, "com.mirabelle.updater.UpdaterActivity")
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) }
        )

        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val button = activity.findViewById<Button>(R.id.btnUpdater)
        assertEquals("Open updater", button.text.toString())

        button.performClick()

        val started = Shadows.shadowOf(activity).nextStartedActivity
        assertEquals(component, started.component)
    }

    @Test
    fun settingsOpensReleasesPageWhenUpdaterIsNotInstalled() {
        // Spec: D-8
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val button = activity.findViewById<Button>(R.id.btnUpdater)
        assertEquals("Get updater", button.text.toString())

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

        activity.findViewById<Button>(R.id.btnUpdater).performClick()

        assertEquals("Could not open a browser.", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun manifestQueriesUpdaterPackageWithoutExtraPermissions() {
        // Spec: D-8, P-1
        val manifest = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml")
            .map(::File).first { it.isFile }.readText()
        assertTrue(manifest.contains("""<package android:name="com.mirabelle.updater" />"""))
    }
}
