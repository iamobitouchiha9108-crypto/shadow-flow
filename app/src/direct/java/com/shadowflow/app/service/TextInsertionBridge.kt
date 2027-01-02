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
        "After enabling 'Shadow Flow Voice', tap 'Switch Keyboard' below (or the 🌐 keyboard icon anytime) to activate it, and tap 'Keyboard' inside Shadow Flow to switch back to Gboard."
    const val SERVICE_STATUS_OK: String = "Voice Keyboard Ready"
    const val SERVICE_STATUS_OFF: String = "Switch Keyboard"
    const val FALLBACK_OFF_REASON: String = "Copied to clipboard (Switch to Shadow Flow Voice keyboard to auto-insert)"

    fun isImeEnabledInSettings(context: Context): Boolean {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return false
        val expected = ComponentName(context, ShadowFlowInputMethodService::class.java).flattenToShortString()
        return imm.enabledInputMethodList.any {
            it.packageName == context.packageName || it.id.equals(expected, ignoreCase = true)
        }
    }

    fun isImeSelectedAsDefault(context: Context): Boolean {
        if (ShadowFlowInputMethodService.instance != null) return true
        return try {
            val current = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.DEFAULT_INPUT_METHOD
            ).orEmpty()
            val expectedShort = ComponentName(context, ShadowFlowInputMethodService::class.java).flattenToShortString()
            val expectedFull = ComponentName(context, ShadowFlowInputMethodService::class.java).flattenToString()
            current.equals(expectedShort, ignoreCase = true) ||
                current.equals(expectedFull, ignoreCase = true) ||
                current.startsWith("${context.packageName}/")
        } catch (_: Exception) {
            false
        }
    }

    fun isServiceEnabled(context: Context): Boolean {
        if (DictationStateBus.isAccessibilityConnected.value) return true
        return isImeEnabledInSettings(context) && isImeSelectedAsDefault(context)
    }

    fun isServiceConnected(): Boolean = ShadowFlowInputMethodService.instance != null

    fun openEnableSettings(context: Context) {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        if (isImeEnabledInSettings(context) && imm != null) {
            try {
                imm.showInputMethodPicker()
                return
            } catch (_: Exception) {
            }
        }
        try {
            context.startActivity(
                Intent(Settings.ACTION_INPUT_METHOD_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }

    fun insertText(text: String): InsertionOutcome? {
        return ShadowFlowInputMethodService.instance?.insertDictatedText(text)
    }

    fun openKeyboardInActiveApp(context: Context): Boolean {
        val ime = ShadowFlowInputMethodService.instance ?: return false
        return try {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                ime.requestShowSelf(0)
            }
            true
        } catch (_: Exception) {
            true
        }
    }

    fun undoLastInsert(record: UndoRecord): Boolean {
        return ShadowFlowInputMethodService.instance?.undoLastInsert(record) == true
    }
}
