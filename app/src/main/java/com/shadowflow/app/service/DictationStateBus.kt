package com.shadowflow.app.service

import com.shadowflow.app.data.model.UndoRecord
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class BubbleUiState {
    data object Idle : BubbleUiState()
    data class Recording(val isHoldToTalk: Boolean) : BubbleUiState()
    data class Processing(val status: String) : BubbleUiState()
    data class Inserted(val preview: String, val appLabel: String, val canUndo: Boolean) : BubbleUiState()
    data class CopiedToClipboard(val preview: String, val reason: String) : BubbleUiState()
    data object PasswordBlocked : BubbleUiState()
    data class Error(
        val message: String,
        val canRetry: Boolean,
        val pendingHistoryId: Long? = null
    ) : BubbleUiState()
}

object DictationStateBus {
    private val _isAccessibilityConnected = MutableStateFlow(false)
    val isAccessibilityConnected: StateFlow<Boolean> = _isAccessibilityConnected.asStateFlow()

    private val _isOverlayRunning = MutableStateFlow(false)
    val isOverlayRunning: StateFlow<Boolean> = _isOverlayRunning.asStateFlow()

    @Volatile
    var pendingOverlayStop: Boolean = false

    private val _keyboardVisible = MutableStateFlow(false)
    val keyboardVisible: StateFlow<Boolean> = _keyboardVisible.asStateFlow()

    private val _hasEditableFocus = MutableStateFlow(false)
    val hasEditableFocus: StateFlow<Boolean> = _hasEditableFocus.asStateFlow()

    private val _isPasswordFocused = MutableStateFlow(false)
    val isPasswordFocused: StateFlow<Boolean> = _isPasswordFocused.asStateFlow()

    private val _activeTargetPackage = MutableStateFlow("")
    val activeTargetPackage: StateFlow<String> = _activeTargetPackage.asStateFlow()

    private val _activeTargetLabel = MutableStateFlow("Current App")
    val activeTargetLabel: StateFlow<String> = _activeTargetLabel.asStateFlow()

    private val _lastUndoRecord = MutableStateFlow<UndoRecord?>(null)
    val lastUndoRecord: StateFlow<UndoRecord?> = _lastUndoRecord.asStateFlow()

    private val _bubbleUiState = MutableStateFlow<BubbleUiState>(BubbleUiState.Idle)
    val bubbleUiState: StateFlow<BubbleUiState> = _bubbleUiState.asStateFlow()

    private val _isExternalRecording = MutableStateFlow(false)
    val isExternalRecording: StateFlow<Boolean> = _isExternalRecording.asStateFlow()

    @Volatile
    private var wakePauseHandler: ((Boolean) -> Unit)? = null

    fun setAccessibilityConnected(connected: Boolean) {
        _isAccessibilityConnected.value = connected
    }

    fun setOverlayRunning(running: Boolean) {
        _isOverlayRunning.value = running
    }

    fun registerWakePauseHandler(handler: ((Boolean) -> Unit)?) {
        wakePauseHandler = handler
    }

    fun setExternalRecordingActive(active: Boolean) {
        _isExternalRecording.value = active
        wakePauseHandler?.invoke(active)
    }

    fun updateWindowFocusState(
        keyboardVisible: Boolean,
        hasEditableFocus: Boolean,
        isPasswordFocused: Boolean,
        targetPackage: String,
        targetLabel: String
    ) {
        _keyboardVisible.value = keyboardVisible
        _hasEditableFocus.value = hasEditableFocus
        _isPasswordFocused.value = isPasswordFocused
        if (targetPackage.isNotBlank()) {
            _activeTargetPackage.value = targetPackage
            _activeTargetLabel.value = targetLabel
        }
    }

    fun setLastUndoRecord(record: UndoRecord?) {
        _lastUndoRecord.value = record
    }

    fun setBubbleUiState(state: BubbleUiState) {
        _bubbleUiState.value = state
    }
}
