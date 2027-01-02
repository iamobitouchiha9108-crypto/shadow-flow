package com.shadowflow.app.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import com.shadowflow.app.data.model.UndoRecord

object TextInsertionBridge {
    const val IS_DIRECT_IME_BUILD: Boolean = true
    const val SERVICE_STEP_TITLE: String = "Shadow Flow Voice Keyboard"
    const val SERVICE_STEP_EXPLANATION: String =
        "Play-Protect-friendly mode: inserts dictated text directly into WhatsApp, Gmail, Chrome, and any app via Android's official keyboard API — no Accessibility permission required."
    const val SERVICE_STEP_ACTION: String = "Enable Voice Keyboard"
    const val SERVICE_STEP_HINT: String =
        "After enabling 'Shadow Flow Voice', tap the keyboard icon (🌐) while typing anytime to dictate, and tap 'Keyboard' inside Shadow Flow to switch back to Gboard/Samsung Keyboard."
    const val SERVICE_STATUS_OK: String = "Voice Keyboard OK"
    const val SERVICE_STATUS_OFF: String = "Enable Keyboard"
    const val FALLBACK_OFF_REASON: String = "Copied to clipboard (Switch to Shadow Flow Voice keyboard to auto-insert)"

    fun isServiceEnabled(context: Context): Boolean {
        if (DictationStateBus.isAccessibilityConnected.value) return true
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return false
        val expected = ComponentName(context, ShadowFlowInputMethodService::class.java).flattenToShortString()
        return imm.enabledInputMethodList.any {
            it.packageName == context.packageName || it.id.equals(expected, ignoreCase = true)
        }
    }

    fun isServiceConnected(): Boolean = ShadowFlowInputMethodService.instance != null

    fun openEnableSettings(context: Context) {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        if (isServiceEnabled(context) && imm != null) {
            imm.showInputMethodPicker()
        } else {
            context.startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
    }

    fun insertText(text: String): InsertionOutcome? {
        return ShadowFlowInputMethodService.instance?.insertDictatedText(text)
    }

    fun openKeyboardInActiveApp(context: Context): Boolean {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return false
        if (ShadowFlowInputMethodService.instance == null) {
            imm.showInputMethodPicker()
            return false
        }
        return true
    }

    fun undoLastInsert(record: UndoRecord): Boolean {
        return ShadowFlowInputMethodService.instance?.undoLastInsert(record) == true
    }
}
