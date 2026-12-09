package com.mirabelle.keyboard

import android.content.ClipboardManager
import android.content.Context
import com.mirabelle.keyboard.engine.TuningConfig

/**
 * The last few copied texts, in memory only: never written to disk, never logged.
 * Clips marked sensitive (passwords from a password manager) and clips copied while a
 * sensitive field is open are skipped. Each clip is kept for [TuningConfig.CLIP_TTL_MS].
 */
class ClipboardHistory(private val context: Context, private val skipNow: () -> Boolean) {
    private val items = ArrayDeque<Pair<String, Long>>()
    private val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private val listener = ClipboardManager.OnPrimaryClipChangedListener {
        runCatching {
            val clip = manager.primaryClip ?: return@runCatching
            if (skipNow()) return@runCatching
            if (clip.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true) return@runCatching
            val text = clip.getItemAt(0)?.coerceToText(context)?.toString()?.trim() ?: return@runCatching
            if (text.isEmpty() || text.length > 5000) return@runCatching
            items.removeAll { it.first == text }
            items.addFirst(text to System.currentTimeMillis())
            while (items.size > TuningConfig.CLIP_HISTORY_SIZE) items.removeLast()
        }
    }

    fun start() = manager.addPrimaryClipChangedListener(listener)

    fun stop() {
        manager.removePrimaryClipChangedListener(listener)
        items.clear()
    }

    /** Clips still within their time limit, newest first. */
    fun current(): List<String> {
        val cutoff = System.currentTimeMillis() - TuningConfig.CLIP_TTL_MS
        items.removeAll { it.second < cutoff }
        return items.map { it.first }
    }
}
