package com.mirabelle.updater

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleasesTest {

    private val base = "https://github.com/xavilach/mirabelle-keyboard/releases/download/v1.18.0"

    private val json = """
        {"tag_name": "v1.18.0", "assets": [
          {"name": "mirabelle-1.18.0.apk", "browser_download_url": "$base/mirabelle-1.18.0.apk"},
          {"name": "mirabelle-updater-1.2.0.apk", "browser_download_url": "$base/mirabelle-updater-1.2.0.apk"},
          {"name": "notes.txt", "browser_download_url": "$base/notes.txt"}
        ]}
    """.trimIndent()

    @Test
    fun theReleaseNamesTheKeyboardAndTheUpdater() {
        // Spec: D-2
        val release = Releases.parse(json)
        assertEquals("1.18.0", release.keyboard?.version)
        assertEquals("$base/mirabelle-1.18.0.apk", release.keyboard?.url)
        assertEquals("1.2.0", release.updater?.version)
        assertEquals("$base/mirabelle-updater-1.2.0.apk", release.updater?.url)
    }

    @Test
    fun rejectsNonHttpsWrongHostAndNullAssets() {
        // Spec: D-1, D-2
        assertFalse(Releases.isAllowedAssetUrl("http://github.com/xavilach/mirabelle-keyboard/releases/download/v1/a.apk"))
        assertFalse(Releases.isAllowedAssetUrl("https://example.org/mirabelle-1.18.0.apk"))
        assertFalse(Releases.isAllowedAssetUrl("https://github.com/other/repo/releases/download/v1/a.apk"))
        assertFalse(Releases.isAllowedDownloadUrl("http://objects.githubusercontent.com/a.apk"))
        assertFalse(Releases.isAllowedDownloadUrl("https://evil.example/a.apk"))
        assertTrue(Releases.isAllowedDownloadUrl("https://objects.githubusercontent.com/a.apk"))
        assertTrue(Releases.isAllowedDownloadUrl("https://release-assets.githubusercontent.com/a.apk"))

        val bad = """
            {"body": null, "assets": [
              "not-an-object",
              {"name": "mirabelle-2.0.0.apk", "browser_download_url": null},
              {"name": "mirabelle-2.0.0.apk", "browser_download_url": "https://example.org/k.apk"}
            ]}
        """.trimIndent()
        val parsed = Releases.parse(bad)
        assertNull(parsed.keyboard)
        assertNull(parsed.updater)
        assertEquals("", parsed.notes)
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
        assertTrue(Releases.compare("99999999999999999999.0", "1.0") > 0)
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
