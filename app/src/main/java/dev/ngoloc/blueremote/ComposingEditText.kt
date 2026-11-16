package dev.ngoloc.blueremote

import android.content.Context
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import androidx.appcompat.widget.AppCompatEditText

/** Notify after IME operations settle, including span-only composition completion. */
class ComposingEditText(context: Context) : AppCompatEditText(context) {
    override fun getText(): android.text.Editable = requireNotNull(super.getText())
    var onImeSettled: () -> Unit = {}
    var onDeleteEmpty: () -> Unit = {}
    var onEnter: () -> Unit = {}
    private val settled = Runnable { onImeSettled() }
    private fun notifySettled() { removeCallbacks(settled); post(settled) }
    override fun onCreateInputConnection(info: EditorInfo): InputConnection? {
        val connection = super.onCreateInputConnection(info) ?: return null
        return object : InputConnectionWrapper(connection, false) {
            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                if (this@ComposingEditText.text.isEmpty() && beforeLength == 1 && afterLength == 0) {
                    onDeleteEmpty(); return true
                }
                return super.deleteSurroundingText(beforeLength, afterLength)
            }
            override fun sendKeyEvent(event: android.view.KeyEvent): Boolean {
                if (event.action == android.view.KeyEvent.ACTION_DOWN && event.keyCode == android.view.KeyEvent.KEYCODE_DEL && this@ComposingEditText.text.isEmpty()) {
                    onDeleteEmpty(); return true
                }
                return super.sendKeyEvent(event)
            }
            override fun performEditorAction(actionCode: Int): Boolean {
                if (actionCode == EditorInfo.IME_ACTION_SEND) { onEnter(); return true }
                return super.performEditorAction(actionCode)
            }
            override fun finishComposingText(): Boolean = super.finishComposingText().also { notifySettled() }
            override fun endBatchEdit(): Boolean = super.endBatchEdit().also { notifySettled() }
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean =
                super.commitText(text, newCursorPosition).also { notifySettled() }
        }
    }
    override fun onDetachedFromWindow() { removeCallbacks(settled); super.onDetachedFromWindow() }
}
