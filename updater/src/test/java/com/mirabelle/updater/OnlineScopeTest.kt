package com.mirabelle.updater

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the updater talks to (D-1): only this repository's latest release, and its APKs. */
class OnlineScopeTest {

    private fun sources(): String = listOf("src/main/java", "updater/src/main/java").map(::File).first { it.isDirectory }
        .walkTopDown().filter { it.extension == "kt" }.joinToString("\n") { it.readText() }

    @Test
    fun theOnlyAddressIsThisRepositorysLatestRelease() {
        // Spec: D-1
        assertEquals("xavilach/mirabelle-keyboard", Releases.REPO)
        assertEquals("https://api.github.com/repos/xavilach/mirabelle-keyboard/releases/latest", Releases.LATEST_URL)
        val addresses = Regex("\"(https?://[^\"]*)\"").findAll(sources()).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("https://api.github.com/repos/\$REPO/releases/latest"), addresses)
    }

    @Test
    fun connectionsOpenOnlyTheReleaseAndItsApks() {
        // Spec: D-1
        val opened = Regex("""\bopen\(([^)]*)\)""").findAll(sources()).map { it.groupValues[1].trim() }.toSet()
        assertEquals(setOf("Releases.LATEST_URL", "apk.url", "url: String"), opened)
    }
}
