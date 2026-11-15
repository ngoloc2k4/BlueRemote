package dev.ngoloc.blueremote

import android.content.Context
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.widget.EditText

/** Notify after IME operations settle, including span-only composition completion. */
class ComposingEditText(context: Context) : EditText(context) {
    var onImeSettled: () -> Unit = {}
    private val settled = Runnable { onImeSettled() }
    private fun notifySettled() { removeCallbacks(settled); post(settled) }
    override fun onCreateInputConnection(info: EditorInfo): InputConnection? {
        val connection = super.onCreateInputConnection(info) ?: return null
        return object : InputConnectionWrapper(connection, false) {
            override fun finishComposingText(): Boolean = super.finishComposingText().also { notifySettled() }
            override fun endBatchEdit(): Boolean = super.endBatchEdit().also { notifySettled() }
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean =
                super.commitText(text, newCursorPosition).also { notifySettled() }
        }
    }
    override fun onDetachedFromWindow() { removeCallbacks(settled); super.onDetachedFromWindow() }
}
