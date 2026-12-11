package com.mirabelle.keyboard

import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class WhatsNewTest {

    private fun bundled(): List<WhatsNew.Release> {
        val context = RuntimeEnvironment.getApplication()
        return WhatsNew.parse(context.resources.openRawResource(R.raw.release_notes).bufferedReader().use { it.readText() })
    }

    @Test
    fun eachReleaseHasItsVersionAndChanges() {
        // Spec: K-24
        val releases = WhatsNew.parse("# 2.0.0\n- One.\n  - Two.\n\nother\n# 1.0.0\n- Three.")
        assertEquals(listOf("2.0.0", "1.0.0"), releases.map { it.version })
        assertEquals("• One.\n• Two.", WhatsNew.text(releases[0]))
        assertEquals(listOf("Three."), releases[1].changes)
        assertEquals(emptyList<WhatsNew.Release>(), WhatsNew.parse("- No version."))
    }

    @Test
    fun theNewestNotesAreThisVersions() {
        // Spec: K-24
        val context = RuntimeEnvironment.getApplication()
        val version = context.packageManager.getPackageInfo(context.packageName, 0).versionName
        val releases = bundled()
        assertEquals(version, releases.first().version)
        for (release in releases) {
            assertTrue(release.version, release.changes.isNotEmpty())
            for (change in release.changes) assertTrue(change, change.length <= 100)
        }
    }

    @Test
    fun settingsListsEveryReleaseClosed() {
        // Spec: K-24
        val activity = Robolectric.buildActivity(SettingsActivity::class.java).setup().get()
        val list = activity.findViewById<LinearLayout>(R.id.listReleases)
        val releases = bundled()
        assertEquals(releases.size * 2, list.childCount)
        val header = list.getChildAt(0) as TextView
        val body = list.getChildAt(1) as TextView
        assertEquals("▸  ${releases[0].version}", header.text.toString())
        assertEquals(View.GONE, body.visibility)
        header.performClick()
        assertEquals(View.VISIBLE, body.visibility)
        assertEquals(WhatsNew.text(releases[0]), body.text.toString())
        assertEquals("▾  ${releases[0].version}", header.text.toString())
    }
}
