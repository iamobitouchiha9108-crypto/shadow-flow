package com.shadowflow.app

import android.text.InputType
import com.shadowflow.app.data.model.UndoRecord
import com.shadowflow.app.domain.TextInsertionLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextInsertionLogicTest {

    @Test
    fun `isPasswordInput detects all password variations and allows normal fields`() {
        assertTrue(TextInsertionLogic.isPasswordInput(isPasswordFlag = true, inputType = InputType.TYPE_CLASS_TEXT))
        assertTrue(
            TextInsertionLogic.isPasswordInput(
                isPasswordFlag = false,
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            )
        )
        assertTrue(
            TextInsertionLogic.isPasswordInput(
                isPasswordFlag = false,
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )
        )
        assertTrue(
            TextInsertionLogic.isPasswordInput(
                isPasswordFlag = false,
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            )
        )
        assertTrue(
            TextInsertionLogic.isPasswordInput(
                isPasswordFlag = false,
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            )
        )

        assertFalse(
            TextInsertionLogic.isPasswordInput(
                isPasswordFlag = false,
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            )
        )
        assertFalse(
            TextInsertionLogic.isPasswordInput(
                isPasswordFlag = false,
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            )
        )
    }

    @Test
    fun `buildSpliceResult ignores placeholder hint text`() {
        val result = TextInsertionLogic.buildSpliceResult(
            existingText = "Message",
            isShowingHintText = true,
            selectionStart = 0,
            selectionEnd = 0,
            textToInsert = "Kal 5 baje milte hain"
        )
        assertEquals("Kal 5 baje milte hain", result.newText)
        assertEquals(21, result.newCursorPosition)
    }

    @Test
    fun `buildSpliceResult inserts cleanly at cursor with smart spacing in Hindi and English`() {
        val result = TextInsertionLogic.buildSpliceResult(
            existingText = "Hello world",
            isShowingHintText = false,
            selectionStart = 5,
            selectionEnd = 5,
            textToInsert = "Shadow Flow"
        )
        assertEquals("Hello Shadow Flow world", result.newText)

        val hindi = TextInsertionLogic.buildSpliceResult(
            existingText = "नमस्ते",
            isShowingHintText = false,
            selectionStart = 6,
            selectionEnd = 6,
            textToInsert = "आज मीटिंग है।"
        )
        assertEquals("नमस्ते आज मीटिंग है।", hindi.newText)
    }

    @Test
    fun `computeUndoText reverts exact inserted slice cleanly`() {
        val splice = TextInsertionLogic.buildSpliceResult(
            existingText = "Hi team,",
            isShowingHintText = false,
            selectionStart = 8,
            selectionEnd = 8,
            textToInsert = "please check Gmail"
        )
        assertEquals("Hi team, please check Gmail", splice.newText)

        val undoRecord = UndoRecord(
            packageName = "com.google.android.gm",
            previousText = "Hi team,",
            insertedText = splice.insertedSlice,
            insertStart = splice.insertStart,
            insertEnd = splice.insertEnd,
            usedClipboardPaste = false
        )
        val undone = TextInsertionLogic.computeUndoText(splice.newText, undoRecord)
        assertNotNull(undone)
        assertEquals("Hi team,", undone!!.restoredText)
        assertEquals(8, undone.restoredCursorPosition)
    }
}
