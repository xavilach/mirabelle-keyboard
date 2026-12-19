package com.mirabelle.updater

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the updater talks to (D-1) and asks of Android (D-5). */
class OnlineScopeTest {

    private fun root(): File = listOf("src/main/java", "updater/src/main/java").map(::File).first { it.isDirectory }

    private fun manifest(): File =
        listOf("src/main/AndroidManifest.xml", "updater/src/main/AndroidManifest.xml").map(::File).first { it.isFile }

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
    fun connectionsOpenOnlyTheReleaseAndNoInstallerApisAreUsed() {
        // Spec: D-1, D-5
        val all = files().values.joinToString("\n")
        val opened = Regex("""\bopen\(([^)]*)\)""").findAll(all).map { it.groupValues[1].trim() }.toSet()
        assertEquals(setOf("current", "uri: URI"), opened)

        val direct = Regex("""\b(openConnection|openStream|Socket|DownloadManager|WebView)\b""")
        val outside = files().filter { (path, text) -> !path.endsWith("/Updater.kt") && direct.containsMatchIn(text) }.keys
        assertTrue("direct network calls outside Updater.kt: $outside", outside.isEmpty())

        val forbidden = Regex(
            """\b(PackageInstaller|PendingIntent|InstallReceiver|REQUEST_INSTALL_PACKAGES|ACTION_MANAGE_UNKNOWN_APP_SOURCES)\b"""
        )
        assertFalse("forbidden installer APIs found", forbidden.containsMatchIn(all))
    }

    @Test
    fun manifestRequestsOnlyInternetAndHasNoInstallReceiver() {
        // Spec: D-5
        val xml = manifest().readText()
        val permissions = Regex("""<uses-permission\s+android:name="([^"]+)"""").findAll(xml).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("android.permission.INTERNET"), permissions)
        assertFalse(xml.contains("REQUEST_INSTALL_PACKAGES"))
        assertFalse(xml.contains("InstallReceiver"))
        assertFalse(xml.contains("<receiver"))
        assertTrue(xml.contains("""android:allowBackup="false""""))
        assertTrue(xml.contains("""android:usesCleartextTraffic="false""""))
        assertTrue(xml.contains("""<package android:name="com.mirabelle.keyboard" />"""))
    }
}
