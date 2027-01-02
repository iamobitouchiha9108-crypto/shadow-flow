package com.shadowflow.app.service

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import com.shadowflow.app.data.model.UndoRecord

object TextInsertionBridge {
    const val IS_DIRECT_IME_BUILD: Boolean = false
    const val SERVICE_STEP_TITLE: String = "Accessibility Service"
    const val SERVICE_STEP_EXPLANATION: String =
        "Used strictly to detect when your keyboard opens, skip password fields safely, and insert cleaned text into the active input box."
    const val SERVICE_STEP_ACTION: String = "Enable Accessibility"
    const val SERVICE_STEP_HINT: String =
        "Installed from APK? On Android 13+, open App Info → ⋮ → Allow restricted settings. On India phones, Play Protect may require temporarily pausing Scan apps to sideload Accessibility APKs."
    const val SERVICE_STATUS_OK: String = "Accessibility OK"
    const val SERVICE_STATUS_OFF: String = "Accessibility Off"
    const val FALLBACK_OFF_REASON: String = "Copied to clipboard (Accessibility off)"

    fun isServiceEnabled(context: Context): Boolean {
        if (DictationStateBus.isAccessibilityConnected.value) return true
        val expected = ComponentName(context, ShadowFlowAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) {
                return true
            }
        }
        return false
    }

    fun isImeEnabledInSettings(context: Context): Boolean = isServiceEnabled(context)

    fun isServiceConnected(): Boolean = ShadowFlowAccessibilityService.instance != null

    fun openEnableSettings(context: Context) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (_: Exception) {
            try {
                context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {
            }
        }
    }

    fun insertText(text: String): InsertionOutcome? {
        return ShadowFlowAccessibilityService.instance?.insertDictatedText(text)
    }

    fun openKeyboardInActiveApp(context: Context): Boolean {
        return ShadowFlowAccessibilityService.instance?.focusEditableFieldAndOpenKeyboard() == true
    }

    fun undoLastInsert(record: UndoRecord): Boolean {
        return ShadowFlowAccessibilityService.instance?.undoLastInsert(record) == true
    }
}
