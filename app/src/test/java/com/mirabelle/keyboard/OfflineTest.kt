package com.mirabelle.keyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The keyboard's sources and manifest: offline, and never reading the clipboard. */
class OfflineTest {

    private fun main(): File = listOf("src/main", "app/src/main").map(::File).first { it.isDirectory }

    private fun sources(): Map<String, String> =
        main().resolve("java").walkTopDown().filter { it.extension == "kt" }.associate { it.name to it.readText() }

    @Test
    fun theKeyboardHasNoInternetPermission() {
        // Spec: P-1
        val manifest = main().resolve("AndroidManifest.xml").readText()
        val permissions = Regex("<uses-permission[^>]*android:name=\"([^\"]+)\"").findAll(manifest).map { it.groupValues[1] }.toList()
        assertEquals(listOf("android.permission.VIBRATE"), permissions)
    }

    @Test
    fun theKeyboardHasNoNetworkCode() {
        // Spec: P-1
        val network = Regex("""\b(HttpURLConnection|URLConnection|java\.net\.URL|Socket|okhttp3|openConnection)\b""")
        val found = sources().filter { (_, text) -> network.containsMatchIn(text) }.keys
        assertTrue("network code in $found", found.isEmpty())
        assertFalse(sources().isEmpty())
    }

    @Test
    fun theKeyboardNeverReadsTheClipboard() {
        // Spec: P-6
        val read =
            Regex(
                """\b(getPrimaryClip|hasPrimaryClip|getPrimaryClipDescription|addPrimaryClipChangedListener)\b|[.?]primaryClip\b(?!\s*=)"""
            )
        val found = sources().filter { (_, text) -> read.containsMatchIn(text) }.keys
        assertTrue("clipboard read in $found", found.isEmpty())
    }
}
