package com.shadowflow.app.service

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.shadowflow.app.data.model.UndoRecord
import com.shadowflow.app.domain.TextInsertionLogic

class ShadowFlowAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastKnownEditablePackage: String = ""
    private var lastKnownPasswordState: Boolean = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        DictationStateBus.setAccessibilityConnected(true)
        refreshWindowAndFocusState()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        refreshWindowAndFocusState(event)
    }

    override fun onInterrupt() {
        DictationStateBus.setAccessibilityConnected(false)
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
        }
        DictationStateBus.setAccessibilityConnected(false)
        super.onDestroy()
    }

    fun refreshWindowAndFocusState(event: AccessibilityEvent? = null) {
        val currentWindows = try {
            windows ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val bounds = android.graphics.Rect()
        val imeVisible = currentWindows.any { win ->
            if (win.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD) return@any false
            win.getBoundsInScreen(bounds)
            bounds.width() > 0 && bounds.height() > 0
        }

        val activeNode = findFocusedEditableNode(currentWindows)
        val isPassword = activeNode?.let {
            TextInsertionLogic.isPasswordInput(it.isPassword, it.inputType)
        } ?: false

        val pkg = activeNode?.packageName?.toString()
            ?: event?.packageName?.toString()?.takeIf { it != "com.android.systemui" }
            ?: findTopApplicationPackage(currentWindows)
            ?: lastKnownEditablePackage

        if (activeNode != null) {
            lastKnownEditablePackage = pkg
            lastKnownPasswordState = isPassword
        }

        val label = resolveAppLabel(pkg)
        DictationStateBus.updateWindowFocusState(
            keyboardVisible = imeVisible,
            hasEditableFocus = activeNode != null,
            isPasswordFocused = isPassword,
            targetPackage = pkg,
            targetLabel = label
        )
    }

    fun insertDictatedText(text: String): InsertionOutcome {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return InsertionOutcome.Failed("Nothing to insert.")
        }

        val currentWindows = try {
            windows ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val targetNode = findFocusedEditableNode(currentWindows)
            ?: findAnyEditableNode(currentWindows)?.also {
                it.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            }
        if (targetNode == null) {
            return InsertionOutcome.Failed("No active editable text field found.")
        }

        if (TextInsertionLogic.isPasswordInput(targetNode.isPassword, targetNode.inputType)) {
            return InsertionOutcome.PasswordFieldBlocked
        }

        val pkg = targetNode.packageName?.toString().orEmpty()
        val appLabel = resolveAppLabel(pkg)

        val isShowingHint = targetNode.isShowingHintText
        val existingText = if (isShowingHint) "" else targetNode.text?.toString().orEmpty()
        val selStart = targetNode.textSelectionStart
        val selEnd = targetNode.textSelectionEnd

        val splice = TextInsertionLogic.buildSpliceResult(
            existingText = existingText,
            isShowingHintText = isShowingHint,
            selectionStart = selStart,
            selectionEnd = selEnd,
            textToInsert = cleanText
        )

        val supportsSetText = targetNode.actionList.any {
            it.id == AccessibilityNodeInfo.ACTION_SET_TEXT
        }
        val supportsPaste = targetNode.actionList.any {
            it.id == AccessibilityNodeInfo.ACTION_PASTE
        }

        val preferPaste = shouldPreferPaste(targetNode, existingText, isShowingHint, supportsPaste)

        if (preferPaste) {
            if (performClipboardPaste(targetNode, splice.insertedSlice)) {
                val undo = UndoRecord(
                    packageName = pkg,
                    previousText = existingText,
                    insertedText = splice.insertedSlice,
                    insertStart = splice.insertStart,
                    insertEnd = splice.insertEnd,
                    usedClipboardPaste = true
                )
                DictationStateBus.setLastUndoRecord(undo)
                return InsertionOutcome.Inserted(undo, appLabel)
            }
        }

        if (supportsSetText) {
            val args = Bundle().apply {
                putCharSequence(
                    AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                    splice.newText
                )
            }
            val setOk = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            if (setOk) {
                val selArgs = Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, splice.newCursorPosition)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, splice.newCursorPosition)
                }
                targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)

                val undo = UndoRecord(
                    packageName = pkg,
                    previousText = existingText,
                    insertedText = splice.insertedSlice,
                    insertStart = splice.insertStart,
                    insertEnd = splice.insertEnd,
                    usedClipboardPaste = false
                )
                DictationStateBus.setLastUndoRecord(undo)
                return InsertionOutcome.Inserted(undo, appLabel)
            }
        }

        // Secondary fallback: paste via clipboard if SET_TEXT was unavailable or rejected.
        if (supportsPaste && performClipboardPaste(targetNode, splice.insertedSlice)) {
            val undo = UndoRecord(
                packageName = pkg,
                previousText = existingText,
                insertedText = splice.insertedSlice,
                insertStart = splice.insertStart,
                insertEnd = splice.insertEnd,
                usedClipboardPaste = true
            )
            DictationStateBus.setLastUndoRecord(undo)
            return InsertionOutcome.Inserted(undo, appLabel)
        }

        return InsertionOutcome.Failed("Target field in $appLabel blocked direct text insertion.")
    }

    fun undoLastInsert(record: UndoRecord): Boolean {
        val currentWindows = try {
            windows ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
        val targetNode = findFocusedEditableNode(currentWindows) ?: return false
        if (TextInsertionLogic.isPasswordInput(targetNode.isPassword, targetNode.inputType)) {
            return false
        }

        val isShowingHint = targetNode.isShowingHintText
        val currentText = if (isShowingHint) "" else targetNode.text?.toString().orEmpty()
        val undoResult = TextInsertionLogic.computeUndoText(currentText, record) ?: return false

        val args = Bundle().apply {
            putCharSequence(
                AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                undoResult.restoredText
            )
        }
        val ok = targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (ok) {
            val selArgs = Bundle().apply {
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, undoResult.restoredCursorPosition)
                putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, undoResult.restoredCursorPosition)
            }
            targetNode.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, selArgs)
            DictationStateBus.setLastUndoRecord(null)
        }
        return ok
    }

    /**
     * WebView / Gmail rich-text body / Chrome page inputs often expose null or partial node.text
     * or ignore ACTION_SET_TEXT. Using ACTION_PASTE inserts cleanly at the exact caret without
     * clobbering existing rich email/web content.
     */
    private fun shouldPreferPaste(
        node: AccessibilityNodeInfo,
        existingText: String,
        isShowingHint: Boolean,
        supportsPaste: Boolean
    ): Boolean {
        if (!supportsPaste) return false
        val pkg = node.packageName?.toString().orEmpty()
        val cls = node.className?.toString().orEmpty()
        val viewId = node.viewIdResourceName.orEmpty()

        val isChromeWebInput = pkg == "com.android.chrome" && !viewId.contains("url_bar", ignoreCase = true)
        val isGmailRichBody = pkg == "com.google.android.gm" &&
            (cls.contains("WebView", ignoreCase = true) || viewId.contains("body", ignoreCase = true) || hasWebViewAncestor(node))
        val isWebView = cls.contains("WebView", ignoreCase = true) || hasWebViewAncestor(node)

        if ((isChromeWebInput || isGmailRichBody || isWebView) && existingText.isEmpty() && !isShowingHint) {
            return true
        }
        return isGmailRichBody
    }

    private fun hasWebViewAncestor(node: AccessibilityNodeInfo): Boolean {
        var parent = node.parent
        var depth = 0
        while (parent != null && depth < 6) {
            val cls = parent.className?.toString().orEmpty()
            if (cls.contains("WebView", ignoreCase = true)) return true
            parent = parent.parent
            depth++
        }
        return false
    }

    private fun performClipboardPaste(node: AccessibilityNodeInfo, text: String): Boolean {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        val previousClip: ClipData? = try {
            clipboard.primaryClip
        } catch (_: Exception) {
            null
        }

        return try {
            if (!node.isFocused) {
                node.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            }
            clipboard.setPrimaryClip(ClipData.newPlainText("Shadow Flow Dictation", text))
            val pasted = node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            if (pasted && previousClip != null) {
                mainHandler.postDelayed({
                    try {
                        clipboard.setPrimaryClip(previousClip)
                    } catch (_: Exception) {
                    }
                }, 400L)
            }
            pasted
        } catch (_: Exception) {
            false
        }
    }

    fun focusEditableFieldAndOpenKeyboard(): Boolean {
        val currentWindows = try {
            windows ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }

        val targetNode = findFocusedEditableNode(currentWindows)
            ?: findAnyEditableNode(currentWindows)
            ?: return false

        if (TextInsertionLogic.isPasswordInput(targetNode.isPassword, targetNode.inputType)) {
            return false
        }

        val focused = targetNode.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val clicked = targetNode.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        refreshWindowAndFocusState()
        return focused || clicked || targetNode.isFocused
    }

    private fun findFocusedEditableNode(windows: List<AccessibilityWindowInfo>): AccessibilityNodeInfo? {
        // 1. Standard active window input focus
        rootInActiveWindow?.let { root ->
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { focused ->
                if (isUsableInputNode(focused)) return focused
            }
        }

        // 2. Scan application windows in z-order (handles split-screen / Chrome / custom dialogs)
        for (window in windows) {
            if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
            val root = window.root ?: continue
            root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.let { focused ->
                if (isUsableInputNode(focused)) return focused
            }
            findEditableRecursive(root, 0, requireFocused = true)?.let { return it }
        }
        return null
    }

    private fun findAnyEditableNode(windows: List<AccessibilityWindowInfo>): AccessibilityNodeInfo? {
        val candidates = mutableListOf<AccessibilityNodeInfo>()
        rootInActiveWindow?.let { root ->
            collectEditableNodes(root, 0, candidates)
        }
        if (candidates.isEmpty()) {
            for (window in windows) {
                if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val root = window.root ?: continue
                collectEditableNodes(root, 0, candidates)
            }
        }
        if (candidates.isEmpty()) return null
        val rect = android.graphics.Rect()
        // Prefer visually bottom-most visible editable field (e.g. WhatsApp/Telegram message box over top search bar)
        return candidates.maxByOrNull { node ->
            node.getBoundsInScreen(rect)
            rect.bottom
        }
    }

    private fun collectEditableNodes(node: AccessibilityNodeInfo, depth: Int, out: MutableList<AccessibilityNodeInfo>) {
        if (depth > 16) return
        if (node.isVisibleToUser && isUsableInputNode(node) && !TextInsertionLogic.isPasswordInput(node.isPassword, node.inputType)) {
            out.add(node)
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collectEditableNodes(child, depth + 1, out)
        }
    }

    private fun findEditableRecursive(node: AccessibilityNodeInfo, depth: Int, requireFocused: Boolean): AccessibilityNodeInfo? {
        if (depth > 14) return null
        if ((!requireFocused || node.isFocused) && isUsableInputNode(node)) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            val found = findEditableRecursive(child, depth + 1, requireFocused)
            if (found != null) return found
        }
        return null
    }

    private fun isUsableInputNode(node: AccessibilityNodeInfo): Boolean {
        if (!node.isEnabled) return false
        if (node.isEditable) return true
        val cls = node.className?.toString().orEmpty()
        return cls.contains("EditText", ignoreCase = true) ||
            node.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }
    }

    private fun findTopApplicationPackage(windows: List<AccessibilityWindowInfo>): String? {
        return windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
            ?.root
            ?.packageName
            ?.toString()
    }

    fun resolveAppLabel(pkg: String): String {
        if (pkg.isBlank()) return "Current App"
        KNOWN_APPS[pkg]?.let { return it }
        return try {
            val pm = packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
            }
            pm.getApplicationLabel(info).toString()
        } catch (_: Exception) {
            pkg.substringAfterLast('.').replaceFirstChar { it.uppercase() }
        }
    }

    companion object {
        @Volatile
        var instance: ShadowFlowAccessibilityService? = null
            private set

        private val KNOWN_APPS = mapOf(
            "com.whatsapp" to "WhatsApp",
            "com.whatsapp.w4b" to "WhatsApp Business",
            "com.google.android.gm" to "Gmail",
            "com.android.chrome" to "Chrome",
            "org.mozilla.firefox" to "Firefox",
            "org.telegram.messenger" to "Telegram",
            "com.Slack" to "Slack",
            "com.discord" to "Discord",
            "com.google.android.apps.messaging" to "Messages",
            "com.google.android.keep" to "Google Keep",
            "com.shadowflow.app" to "Shadow Flow"
        )
    }
}
