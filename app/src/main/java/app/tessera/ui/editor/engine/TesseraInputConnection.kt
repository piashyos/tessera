package app.tessera.ui.editor.engine

import android.view.KeyEvent
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputConnectionWrapper
import android.view.inputmethod.TextAttribute
import androidx.annotation.RequiresApi

/**
 * Spec §6.3 (1): the ways an IME says "Enter" or "Backspace" all end in [TesseraEditText.performEnter] / [TesseraEditText.performBackspace],
 * the same `EditRules` as the hardware keyboard. `commitText("\n")` (with or without a `TextAttribute`), `sendKeyEvent(ENTER)`,
 * `sendKeyEvent(DEL)`, and `deleteSurroundingText(1, 0)` / `deleteSurroundingTextInCodePoints(1, 0)` (what Gboard sends for Backspace; Samsung
 * sends `DEL`). Anything else passes through unchanged.
 */
internal class TesseraInputConnection(target: InputConnection, private val host: TesseraEditText) : InputConnectionWrapper(target, true) {

    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean =
        enter(text) || super.commitText(text, newCursorPosition)

    // the wrapper of API 33 hands this one to the target, past the override above
    @RequiresApi(33)
    override fun commitText(text: CharSequence, newCursorPosition: Int, textAttribute: TextAttribute?): Boolean =
        enter(text) || super.commitText(text, newCursorPosition, textAttribute)

    private fun enter(text: CharSequence?): Boolean {
        if (text == null || text.length != 1 || text[0] != '\n') return false
        finishComposingText() // Enter ends the word being composed, it does not replace it
        return host.performEnter()
    }

    override fun sendKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode.isEnter() && event.isPlain()) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                finishComposingText()
                if (!host.performEnter()) return super.sendKeyEvent(event)
            }
            return host.editable
        }
        if (event.keyCode == KeyEvent.KEYCODE_DEL && event.isPlain()) {
            if (event.action == KeyEvent.ACTION_DOWN && !host.performBackspace()) return super.sendKeyEvent(event)
            return host.editable
        }
        return super.sendKeyEvent(event)
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean =
        backspace(beforeLength, afterLength) || super.deleteSurroundingText(beforeLength, afterLength)

    override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean =
        backspace(beforeLength, afterLength) || super.deleteSurroundingTextInCodePoints(beforeLength, afterLength)

    private fun backspace(beforeLength: Int, afterLength: Int): Boolean {
        if (beforeLength != 1 || afterLength != 0 || !host.hasCollapsedSelection()) return false
        // as BaseInputConnection: the character before the composing region, if there is one, else before the caret
        val composing = host.text?.let { BaseInputConnection.getComposingSpanStart(it) } ?: -1
        val sel = host.selectionStart
        return host.performBackspace(if (composing in 0 until sel) composing else -1)
    }

    override fun getCursorCapsMode(reqModes: Int): Int = host.capsModeAfterSentinel(reqModes) ?: super.getCursorCapsMode(reqModes)

    private fun Int.isEnter() = this == KeyEvent.KEYCODE_ENTER || this == KeyEvent.KEYCODE_NUMPAD_ENTER
    private fun KeyEvent.isPlain() = !isCtrlPressed && !isAltPressed && !isMetaPressed
}
