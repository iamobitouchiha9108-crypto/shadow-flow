package com.shadowflow.app

import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.core.app.ApplicationProvider
import com.shadowflow.app.domain.TextInsertionLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@Suppress("DEPRECATION")
@RunWith(RobolectricTestRunner::class)
class AccessibilityNodeBehaviorTest {

    @Test
    fun `password node is blocked even when editable`() {
        val node = AccessibilityNodeInfo.obtain()
        node.isEditable = true
        node.isEnabled = true
        node.isPassword = true
        node.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD

        assertTrue(TextInsertionLogic.isPasswordInput(node.isPassword, node.inputType))
    }

    @Test
    fun `WhatsApp or Gmail style EditText splice avoids hint text leakage`() {
        val node = AccessibilityNodeInfo.obtain()
        node.isEditable = true
        node.isEnabled = true
        node.isPassword = false
        node.inputType = InputType.TYPE_CLASS_TEXT
        node.text = "Message"
        node.isShowingHintText = true

        assertFalse(TextInsertionLogic.isPasswordInput(node.isPassword, node.inputType))
        val splice = TextInsertionLogic.buildSpliceResult(
            existingText = node.text.toString(),
            isShowingHintText = node.isShowingHintText,
            selectionStart = 0,
            selectionEnd = 0,
            textToInsert = "Bhai 10 min mein pahunch raha hoon"
        )
        assertEquals("Bhai 10 min mein pahunch raha hoon", splice.newText)
    }

    @Test
    fun `ErrorMapper maps common failures clearly`() {
        val context: Context = ApplicationProvider.getApplicationContext()
        assertEquals("com.shadowflow.app", context.packageName)
        val err429 = com.shadowflow.app.data.remote.ErrorMapper.fromHttpStatus("Groq", 429, """{"error":{"message":"Too many requests"}}""")
        assertTrue(err429.retryable)
        assertTrue(err429.userMessage.contains("429"))
    }
}
