package com.mirabelle.keyboard

import android.content.Context
import android.util.AttributeSet
import android.view.ContentInfo
import android.view.DragEvent
import androidx.annotation.RequiresApi
import androidx.appcompat.widget.AppCompatEditText
import androidx.core.view.ContentInfoCompat

/** The typing test field: it takes typing only, so nothing pasted or dropped reaches the log (P-2). */
class NoPasteEditText(context: Context, attrs: AttributeSet?) : AppCompatEditText(context, attrs) {

    override fun onTextContextMenuItem(id: Int): Boolean =
        if (id == android.R.id.paste || id == android.R.id.pasteAsPlainText) true else super.onTextContextMenuItem(id)

    /** Null: the content is used up, and none of it is inserted. */
    @RequiresApi(31)
    override fun onReceiveContent(payload: ContentInfo): ContentInfo? = null

    override fun onReceiveContent(payload: ContentInfoCompat): ContentInfoCompat? = null

    /** Before Android 12 a drop does not go through [onReceiveContent]. */
    override fun onDragEvent(event: DragEvent): Boolean = false
}
