package com.mirabelle.keyboard

/**
 * The release notes (`res/raw/release_notes.txt`, K-24): a `# <version>` line per release,
 * newest first, then one `- ` line per change. CI publishes the newest release's lines as the
 * GitHub release's notes, which the updater shows (D-7).
 */
object WhatsNew {
    /** One release: its version and its changes. */
    data class Release(val version: String, val changes: List<String>)

    /** The releases of [notes], in the file's order. */
    fun parse(notes: String): List<Release> {
        val releases = mutableListOf<Release>()
        for (raw in notes.lines()) {
            val line = raw.trim()
            when {
                line.startsWith("# ") -> releases += Release(line.removePrefix("# ").trim(), emptyList())
                line.startsWith("- ") && releases.isNotEmpty() ->
                    releases[releases.lastIndex] = releases.last().let { it.copy(changes = it.changes + line.removePrefix("- ").trim()) }
            }
        }
        return releases
    }

    /** [release]'s changes, one "• change" per line. */
    fun text(release: Release): String = release.changes.joinToString("\n") { "• $it" }
}
