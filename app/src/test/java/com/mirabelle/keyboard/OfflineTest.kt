package com.mirabelle.keyboard

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** The keyboard's sources and manifest: offline, and never reading the clipboard. */
class OfflineTest {

    private fun main(): File = listOf("src/main", "app/src/main").map(::File).first { it.isDirectory }

    private fun sources(): Map<String, String> {
        val root = main().resolve("java")
        return root.walkTopDown()
            .filter { it.extension == "kt" || it.extension == "java" }
            .associate { it.relativeTo(root).path to it.readText() }
    }

    @Test
    fun theKeyboardHasNoInternetPermission() {
        // Spec: P-1
        val manifest = main().resolve("AndroidManifest.xml").readText()
        val permissions = Regex("<uses-permission(?:-sdk-23)?[^>]*android:name=\"([^\"]+)\"")
            .findAll(manifest).map { it.groupValues[1] }.toList()
        assertEquals(listOf("android.permission.VIBRATE"), permissions)
    }

    @Test
    fun theKeyboardDisablesAndroidBackup() {
        // Spec: P-1
        val manifest = main().resolve("AndroidManifest.xml").readText()
        assertTrue(
            "expected android:allowBackup=\"false\" in AndroidManifest.xml",
            Regex("""<application\b[^>]*android:allowBackup="false"""").containsMatchIn(manifest)
        )
        assertFalse(
            "unexpected android:allowBackup=\"true\" in AndroidManifest.xml",
            manifest.contains("""android:allowBackup="true"""")
        )
    }

    @Test
    fun nothingIsBackedUpToTheCloudOrTransferredToAnotherPhone() {
        // Spec: P-1
        val manifest = main().resolve("AndroidManifest.xml").readText()
        assertTrue(
            Regex("""<application\b[^>]*android:dataExtractionRules="@xml/data_extraction_rules"""").containsMatchIn(manifest)
        )
        val rules = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(main().resolve("res/xml/data_extraction_rules.xml")).documentElement
        assertEquals("data-extraction-rules", rules.tagName)
        assertEquals(0, rules.getElementsByTagName("include").length)
        for (section in listOf("cloud-backup", "device-transfer")) {
            val excludes = (rules.getElementsByTagName(section).item(0) as Element).getElementsByTagName("exclude")
            val domains = (0 until excludes.length).map { excludes.item(it) as Element }
                .onEach { assertEquals(section, ".", it.getAttribute("path")) }
                .map { it.getAttribute("domain") }
            assertEquals(section, setOf("root", "file", "database", "sharedpref", "external"), domains.toSet())
        }
    }

    @Test
    fun theKeyboardHasNoNetworkCode() {
        // Spec: P-1
        val network = Regex(
            """\b(HttpsURLConnection|HttpURLConnection|URLConnection|java\.net\.URL|""" +
                """DatagramSocket|ServerSocket|SocketChannel|Socket|InetAddress|""" +
                """okhttp3|openConnection|WebView|DownloadManager|ConnectivityManager)\b"""
        )
        val found = sources().filter { (_, text) -> network.containsMatchIn(text) }.keys
        assertTrue("network code in $found", found.isEmpty())
        assertFalse(sources().isEmpty())
    }

    @Test
    fun theKeyboardNeverReadsTheClipboard() {
        // Spec: P-6
        val read = Regex(
            """\b(getPrimaryClip|hasPrimaryClip|getPrimaryClipDescription|""" +
                """addPrimaryClipChangedListener)\b|[.?]primaryClipDescription\b|[.?]primaryClip\b(?!\s*=(?!=))"""
        )
        val found = sources().filter { (_, text) -> read.containsMatchIn(text) }.keys
        assertTrue("clipboard read in $found", found.isEmpty())
    }
}
