package com.shadowflow.app.domain

import android.text.InputType
import com.shadowflow.app.data.model.UndoRecord

data class SpliceResult(
    val newText: String,
    val newCursorPosition: Int,
    val insertStart: Int,
    val insertEnd: Int,
    val insertedSlice: String
)

data class UndoResult(
    val restoredText: String,
    val restoredCursorPosition: Int
)

object TextInsertionLogic {

    /**
     * Strictly detects password/PIN fields so Shadow Flow NEVER types into sensitive fields.
     */
    fun isPasswordInput(isPasswordFlag: Boolean, inputType: Int): Boolean {
        if (isPasswordFlag) return true
        val typeClass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        return when (typeClass) {
            InputType.TYPE_CLASS_TEXT -> {
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            }
            InputType.TYPE_CLASS_NUMBER -> {
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            }
            else -> false
        }
    }

    /**
     * Splices dictated text into existing field content at the active selection/cursor,
     * safely ignoring placeholder hint text and applying natural word spacing.
     */
    fun buildSpliceResult(
        existingText: String,
        isShowingHintText: Boolean,
        selectionStart: Int,
        selectionEnd: Int,
        textToInsert: String
    ): SpliceResult {
        val base = if (isShowingHintText) "" else existingText
        val cleanInsert = textToInsert.trim()
        if (cleanInsert.isEmpty()) {
            val pos = base.length
            return SpliceResult(base, pos, pos, pos, "")
        }

        val hasValidSelection = selectionStart in 0..base.length && selectionEnd in selectionStart..base.length
        val start = if (hasValidSelection) selectionStart else base.length
        val end = if (hasValidSelection) selectionEnd else base.length

        val before = base.substring(0, start)
        val after = base.substring(end)

        val needsLeadingSpace = before.isNotEmpty() &&
            !before.last().isWhitespace() &&
            before.last() !in charArrayOf('(', '[', '"', '\'', '\n') &&
            cleanInsert.first() !in charArrayOf('.', ',', '!', '?', ':', ';', ')', ']', '"', '\'')

        val needsTrailingSpace = after.isNotEmpty() &&
            !after.first().isWhitespace() &&
            after.first() !in charArrayOf('.', ',', '!', '?', ':', ';', ')', ']', '\n')

        val prefix = if (needsLeadingSpace) " " else ""
        val suffix = if (needsTrailingSpace) " " else ""
        val insertedSlice = "$prefix$cleanInsert$suffix"

        val newText = before + insertedSlice + after
        val insertStart = before.length
        val insertEnd = insertStart + insertedSlice.length
        val cursorPos = before.length + prefix.length + cleanInsert.length

        return SpliceResult(
            newText = newText,
            newCursorPosition = cursorPos,
            insertStart = insertStart,
            insertEnd = insertEnd,
            insertedSlice = insertedSlice
        )
    }

    /**
     * Computes text to restore when undoing the most recent dictation insertion.
     */
    fun computeUndoText(currentText: String, record: UndoRecord): UndoResult? {
        if (record.insertedText.isEmpty()) return null

        // Fast path: if the inserted slice is still at the recorded range, remove only that slice.
        if (record.insertStart >= 0 &&
            record.insertEnd <= currentText.length &&
            record.insertStart <= record.insertEnd
        ) {
            val slice = currentText.substring(record.insertStart, record.insertEnd)
            if (slice == record.insertedText) {
                val restored = currentText.removeRange(record.insertStart, record.insertEnd)
                return UndoResult(
                    restoredText = restored,
                    restoredCursorPosition = record.insertStart.coerceIn(0, restored.length)
                )
            }
        }

        // Fallback: if inserted text appears near the end, strip the last occurrence.
        val trimmedInsert = record.insertedText.trim()
        val lastIdx = currentText.lastIndexOf(record.insertedText).takeIf { it >= 0 }
            ?: if (trimmedInsert.isNotEmpty()) currentText.lastIndexOf(trimmedInsert) else -1
        if (lastIdx >= 0) {
            val matchLen = if (currentText.startsWith(record.insertedText, lastIdx)) {
                record.insertedText.length
            } else {
                trimmedInsert.length
            }
            val restored = currentText.removeRange(lastIdx, (lastIdx + matchLen).coerceAtMost(currentText.length))
                .replace("  ", " ")
                .trimEnd()
            return UndoResult(
                restoredText = restored,
                restoredCursorPosition = lastIdx.coerceIn(0, restored.length)
            )
        }

        // If we captured previousText before SET_TEXT, restore it directly.
        if (!record.usedClipboardPaste) {
            return UndoResult(
                restoredText = record.previousText,
                restoredCursorPosition = record.insertStart.coerceIn(0, record.previousText.length)
            )
        }

        return null
    }
}
