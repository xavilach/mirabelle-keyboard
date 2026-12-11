package com.mirabelle.updater

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleasesTest {

    private val json = """
        {"tag_name": "v1.18.0", "assets": [
          {"name": "mirabelle-1.18.0.apk", "browser_download_url": "https://example.org/k.apk"},
          {"name": "mirabelle-updater-1.2.0.apk", "browser_download_url": "https://example.org/u.apk"},
          {"name": "notes.txt", "browser_download_url": "https://example.org/n.txt"}
        ]}
    """.trimIndent()

    @Test
    fun theReleaseNamesTheKeyboardAndTheUpdater() {
        // Spec: D-2
        val release = Releases.parse(json)
        assertEquals("1.18.0", release.keyboard?.version)
        assertEquals("https://example.org/k.apk", release.keyboard?.url)
        assertEquals("1.2.0", release.updater?.version)
        assertEquals("https://example.org/u.apk", release.updater?.url)
    }

    @Test
    fun aReleaseWithoutTheApkOffersNothing() {
        // Spec: D-2
        val release = Releases.parse("""{"tag_name": "v1.0.0", "assets": []}""")
        assertNull(release.keyboard)
        assertNull(release.updater)
        assertNull(Releases.newer(release.keyboard, "1.0.0"))
        assertNull(Releases.newer(release.keyboard, null))
    }

    @Test
    fun versionsCompareNumberByNumber() {
        // Spec: D-2
        assertTrue(Releases.compare("1.10.0", "1.9.2") > 0)
        assertTrue(Releases.compare("1.9.2", "1.10.0") < 0)
        assertEquals(0, Releases.compare("1.17.0", "1.17"))
        assertTrue(Releases.compare("2", "1.99.99") > 0)
        // A suffix after the numbers does not count.
        assertEquals(0, Releases.compare("1.17.0-debug", "1.17.0"))
    }

    @Test
    fun onlyANewerOrMissingAppIsOffered() {
        // Spec: D-2
        val keyboard = Releases.parse(json).keyboard
        assertEquals(keyboard, Releases.newer(keyboard, "1.17.0"))
        assertEquals(keyboard, Releases.newer(keyboard, null))
        assertNull(Releases.newer(keyboard, "1.18.0"))
        assertNull(Releases.newer(keyboard, "1.19.0"))
    }

    @Test
    fun theKeyboardAssetIsNotTakenForTheUpdater() {
        // Spec: D-2
        assertEquals("1.18.0", Releases.versionOf("mirabelle-1.18.0.apk", Releases.KEYBOARD_PREFIX))
        assertNull(Releases.versionOf("mirabelle-updater-1.2.0.apk", Releases.KEYBOARD_PREFIX))
        assertEquals("1.2.0", Releases.versionOf("mirabelle-updater-1.2.0.apk", Releases.UPDATER_PREFIX))
        assertNull(Releases.versionOf("mirabelle-1.18.0.apk", Releases.UPDATER_PREFIX))
        assertNull(Releases.versionOf("mirabelle-1.18.0.zip", Releases.KEYBOARD_PREFIX))
        // The debug build is released too, but never installed by the updater.
        assertNull(Releases.versionOf("mirabelle-1.18.0-debug.apk", Releases.KEYBOARD_PREFIX))
    }

    @Test
    fun theNotesAreTheBodysListLines() {
        // Spec: D-7
        val body = "Intro text.\r\n- Enter shows the language.\n  - Space shows the slide.\nAPK built from abc."
        val release = Releases.parse(JSONObject().put("body", body).put("assets", JSONArray()).toString())
        assertEquals("• Enter shows the language.\n• Space shows the slide.", release.notes)
        assertEquals("", Releases.parse("""{"assets": []}""").notes)
    }
}
