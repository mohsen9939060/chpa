package org.pocketpad.app.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context

/** Small helpers for the system clipboard. */
internal object ClipboardUtil {

    /** The text on the clipboard, or null when it is empty. */
    fun read(context: Context): String? {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = manager.primaryClip ?: return null
        if (clip.itemCount == 0) return null
        return clip.getItemAt(0).coerceToText(context)?.toString()
    }

    fun copy(context: Context, label: String, text: String) {
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        manager.setPrimaryClip(ClipData.newPlainText(label, text))
    }
}
