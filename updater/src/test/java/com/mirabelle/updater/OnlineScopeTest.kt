package com.mirabelle.updater

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the updater talks to (D-1): only this repository's latest release, and its APKs. */
class OnlineScopeTest {

    private fun root(): File = listOf("src/main/java", "updater/src/main/java").map(::File).first { it.isDirectory }

    private fun files(): Map<String, String> =
        root().walkTopDown()
            .filter { it.extension == "kt" || it.extension == "java" }
            .associate { it.relativeTo(root()).path to it.readText() }

    @Test
    fun theOnlyAddressIsThisRepositorysLatestRelease() {
        // Spec: D-1
        assertEquals("xavilach/mirabelle-keyboard", Releases.REPO)
        assertEquals("https://api.github.com/repos/xavilach/mirabelle-keyboard/releases/latest", Releases.LATEST_URL)
        val all = files().values.joinToString("\n")
        val addresses = Regex("\"(https?://[^\"]*)\"").findAll(all).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("https://api.github.com/repos/\$REPO/releases/latest"), addresses)
    }

    @Test
    fun connectionsOpenOnlyTheReleaseAndItsApks() {
        // Spec: D-1
        val all = files().values.joinToString("\n")
        val opened = Regex("""\bopen\(([^)]*)\)""").findAll(all).map { it.groupValues[1].trim() }.toSet()
        assertEquals(setOf("current", "url: String"), opened)

        val direct = Regex("""\b(openConnection|openStream|Socket|DownloadManager|WebView)\b""")
        val outside = files().filter { (path, text) -> !path.endsWith("/Updater.kt") && direct.containsMatchIn(text) }.keys
        assertTrue("direct network calls outside Updater.kt: $outside", outside.isEmpty())
    }
}
