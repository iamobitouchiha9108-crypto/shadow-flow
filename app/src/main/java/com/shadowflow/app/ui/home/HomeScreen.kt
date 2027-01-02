package com.shadowflow.app.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.ui.res.painterResource
import com.shadowflow.app.R
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shadowflow.app.data.local.UserSettings
import com.shadowflow.app.data.model.DictationHistoryItem
import com.shadowflow.app.data.model.DictationMode
import com.shadowflow.app.data.model.HinglishScript
import com.shadowflow.app.data.model.SpeechLanguage
import com.shadowflow.app.ui.DictationStats
import com.shadowflow.app.ui.PermissionSnapshot
import com.shadowflow.app.ui.theme.AmberWarn
import com.shadowflow.app.ui.theme.CoralError
import com.shadowflow.app.ui.theme.CyanGlow
import com.shadowflow.app.ui.theme.EmeraldReady
import com.shadowflow.app.ui.theme.IndigoPulse
import com.shadowflow.app.ui.theme.ObsidianBg
import com.shadowflow.app.ui.theme.ObsidianCard
import com.shadowflow.app.ui.theme.ObsidianElevated
import com.shadowflow.app.ui.theme.SubtleBorder
import com.shadowflow.app.ui.theme.TextPrimary
import com.shadowflow.app.ui.theme.TextSecondary

@Composable
fun HomeScreen(
    settings: UserSettings,
    permissions: PermissionSnapshot,
    hasSavedKey: Boolean,
    isOverlayRunning: Boolean,
    isAccessibilityConnected: Boolean,
    stats: DictationStats,
    pendingRetries: List<DictationHistoryItem>,
    canUndoLastInsert: Boolean,
    waveformBars: List<Float>,
    isRecordingInApp: Boolean,
    inAppStatus: String?,
    playgroundText: String,
    onToggleBubbleService: (Boolean) -> Unit,
    onOpenPermissionsSetup: () -> Unit,
    onOpenApiKeySettings: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onSelectMode: (DictationMode) -> Unit,
    onSelectSpeechLanguage: (SpeechLanguage) -> Unit,
    onSelectScript: (HinglishScript) -> Unit,
    onRetryItem: (DictationHistoryItem) -> Unit,
    onDeletePending: (DictationHistoryItem) -> Unit,
    onUndoLastInsert: () -> Unit,
    onToggleInAppDictation: () -> Unit,
    onPlaygroundTextChange: (String) -> Unit,
    onCopyPlayground: () -> Unit,
    onSetHandsFreeAutoSend: (Boolean) -> Unit,
    onSetHandsFreeContinuous: (Boolean) -> Unit,
    onSetWakeWordEnabled: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Bubble Master Toggle
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(ObsidianCard)
                .border(1.dp, SubtleBorder, RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Floating Mic Bubble",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Text(
                        text = if (isOverlayRunning) {
                            "Active • ${settings.bubbleVisibilityMode.displayName}"
                        } else {
                            "Paused • Tap switch to start"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isOverlayRunning) EmeraldReady else TextSecondary
                    )
                }
                Switch(
                    checked = settings.bubbleServiceEnabled && permissions.hasOverlayPermission,
                    onCheckedChange = onToggleBubbleService
                )
            }

            // Status pills
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusBadge(
                    label = if (permissions.hasMicPermission) "Mic OK" else "Mic Needed",
                    ok = permissions.hasMicPermission
                )
                StatusBadge(
                    label = if (permissions.hasOverlayPermission) "Overlay OK" else "Overlay Needed",
                    ok = permissions.hasOverlayPermission
                )
                StatusBadge(
                    label = if (isAccessibilityConnected || permissions.hasAccessibilityPermission) {
                        com.shadowflow.app.service.TextInsertionBridge.SERVICE_STATUS_OK
                    } else {
                        com.shadowflow.app.service.TextInsertionBridge.SERVICE_STATUS_OFF
                    },
                    ok = isAccessibilityConnected || permissions.hasAccessibilityPermission
                )
                StatusBadge(
                    label = if (hasSavedKey) "${settings.provider.name} Key Encrypted" else "API Key Missing",
                    ok = hasSavedKey
                )
                if (!permissions.isBatteryUnrestricted) {
                    StatusBadge(label = "Battery Restricted", ok = false)
                }
            }

            if (!permissions.allCoreGranted || !hasSavedKey || !permissions.isBatteryUnrestricted) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (!permissions.allCoreGranted) {
                        Button(
                            onClick = if (!permissions.hasAccessibilityPermission && permissions.hasMicPermission && permissions.hasOverlayPermission) {
                                onOpenAccessibilitySettings
                            } else {
                                onOpenPermissionsSetup
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = IndigoPulse),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                if (!permissions.hasAccessibilityPermission &&
                                    permissions.hasMicPermission &&
                                    permissions.hasOverlayPermission &&
                                    com.shadowflow.app.service.TextInsertionBridge.IS_DIRECT_IME_BUILD &&
                                    permissions.isImeEnabledInSettings
                                ) {
                                    "Switch Keyboard"
                                } else {
                                    "Fix Permissions"
                                }
                            )
                        }
                    }
                    if (!hasSavedKey) {
                        OutlinedButton(onClick = onOpenApiKeySettings) {
                            Text("Add API Key")
                        }
                    }
                    if (!permissions.isBatteryUnrestricted) {
                        OutlinedButton(onClick = onOpenBatterySettings) {
                            Text("Allow Unrestricted Battery")
                        }
                    }
                }
            }

            if (canUndoLastInsert) {
                OutlinedButton(
                    onClick = onUndoLastInsert,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(painterResource(R.drawable.ic_undo), contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Undo Last Dictation Insert")
                }
            }
        }

        // Hands-Free & Hey Shadow Voice Commands
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianCard)
                .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Hands-Free & \"Hey Shadow\"",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-Send on Pause", fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Text("Automatically stops & types when you pause speaking", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                Switch(
                    checked = settings.handsFreeAutoSend,
                    onCheckedChange = onSetHandsFreeAutoSend
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Continuous Hands-Free Loop", fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Text("Keeps listening after each sentence (or double-tap bubble)", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                Switch(
                    checked = settings.handsFreeContinuous,
                    onCheckedChange = onSetHandsFreeContinuous
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("\"Hey Shadow\" Wake Mode (0 Tokens)", fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Text(
                        "Say \"Hey Shadow WhatsApp kholo\", \"WhatsApp par keyboard kholo\", or \"Hey Shadow\" to type. (Android blocks unlocking screen PIN/password.)",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
                Switch(
                    checked = settings.wakeWordEnabled,
                    onCheckedChange = onSetWakeWordEnabled
                )
            }
        }

        // Pending Network Retries (saved audio never lost!)
        if (pendingRetries.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(CoralError.copy(alpha = 0.14f))
                    .border(1.dp, CoralError.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Warning, contentDescription = null, tint = AmberWarn)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${pendingRetries.size} Saved Recording(s) Ready to Retry",
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                }
                pendingRetries.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(ObsidianCard)
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${item.targetAppLabel} • ${(item.durationMs / 1000.0).let { String.format(java.util.Locale.US, "%.1fs", it) }}",
                                style = MaterialTheme.typography.labelLarge,
                                color = TextPrimary
                            )
                            Text(
                                text = item.errorMessage ?: "Saved offline audio",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary
                            )
                        }
                        IconButton(onClick = { onRetryItem(item) }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Retry", tint = CyanGlow)
                        }
                        IconButton(onClick = { onDeletePending(item) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = CoralError)
                        }
                    }
                }
            }
        }

        // Dictation Mode & Speech Language
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianCard)
                .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Speech Language (What You Speak)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpeechLanguage.entries.forEach { lang ->
                    FilterChip(
                        selected = settings.speechLanguage == lang,
                        onClick = { onSelectSpeechLanguage(lang) },
                        label = { Text(lang.displayName) }
                    )
                }
            }
            Text(
                text = settings.speechLanguage.description,
                style = MaterialTheme.typography.bodySmall,
                color = CyanGlow
            )

            Spacer(Modifier.height(4.dp))
            Text(
                text = "Dictation Mode",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DictationMode.entries.forEach { mode ->
                    FilterChip(
                        selected = settings.dictationMode == mode,
                        onClick = { onSelectMode(mode) },
                        label = { Text(mode.displayName) }
                    )
                }
            }
            Text(
                text = settings.dictationMode.description,
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            if (settings.dictationMode == DictationMode.TRANSLATE_TO_ENGLISH) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(AmberWarn.copy(alpha = 0.14f))
                        .border(1.dp, AmberWarn.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Translate to English is ON — your Hinglish/Hindi speech is being converted into English.",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = AmberWarn
                    )
                    OutlinedButton(
                        onClick = {
                            onSelectSpeechLanguage(SpeechLanguage.HINGLISH)
                            onSelectMode(DictationMode.RAW)
                        }
                    ) {
                        Text("Switch to Exact Hinglish (Raw)")
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = "Hinglish & Hindi Script",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HinglishScript.entries.forEach { script ->
                    FilterChip(
                        selected = settings.hinglishScript == script,
                        onClick = { onSelectScript(script) },
                        label = { Text(script.displayName) }
                    )
                }
            }
            Text(
                text = "Example: \"${settings.hinglishScript.example}\"",
                style = MaterialTheme.typography.bodySmall,
                color = CyanGlow
            )
        }

        // Word Count & Speed Stats
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianCard)
                .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Dictation Stats",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = TextPrimary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatTile("Today Words", "${stats.todayWords}", Modifier.weight(1f))
                StatTile("Total Words", "${stats.totalWords}", Modifier.weight(1f))
                StatTile("Avg Speed", "${stats.averageWpm} WPM", Modifier.weight(1f))
                StatTile("Time Saved", "${stats.minutesSaved}m", Modifier.weight(1f))
            }
        }

        // In-App Test Pad with Live Waveform
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianCard)
                .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Quick Dictation Test Pad",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                if (playgroundText.isNotBlank()) {
                    TextButton(onClick = onCopyPlayground) {
                        Text("Copy", color = CyanGlow)
                    }
                }
            }

            if (isRecordingInApp) {
                ComposeWaveformBar(
                    amplitudes = waveformBars,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(40.dp)
                )
            }

            OutlinedTextField(
                value = playgroundText,
                onValueChange = onPlaygroundTextChange,
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 6,
                placeholder = {
                    Text("Tap Mic below or use the floating bubble to test English, Hindi, or Hinglish...")
                }
            )

            if (!inAppStatus.isNullOrBlank()) {
                Text(
                    text = inAppStatus,
                    style = MaterialTheme.typography.bodySmall,
                    color = CyanGlow
                )
            }

            Button(
                onClick = onToggleInAppDictation,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isRecordingInApp) CoralError else IndigoPulse
                ),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    painter = painterResource(if (isRecordingInApp) R.drawable.ic_stop else R.drawable.ic_mic_wave),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(if (isRecordingInApp) "Stop & Transcribe" else "Dictate Here")
            }
        }
    }
}

@Composable
private fun StatusBadge(label: String, ok: Boolean) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (ok) EmeraldReady.copy(alpha = 0.16f) else AmberWarn.copy(alpha = 0.16f))
            .border(
                1.dp,
                if (ok) EmeraldReady.copy(alpha = 0.45f) else AmberWarn.copy(alpha = 0.45f),
                RoundedCornerShape(20.dp)
            )
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (ok) EmeraldReady else AmberWarn)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextPrimary
        )
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(ObsidianElevated)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = CyanGlow
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
    }
}

@Composable
private fun ComposeWaveformBar(amplitudes: List<Float>, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val bars = if (amplitudes.isEmpty()) List(20) { 0.1f } else amplitudes
        val slotWidth = size.width / bars.size
        val barWidth = (slotWidth * 0.56f).coerceAtLeast(4f)
        val centerY = size.height / 2f
        val brush = Brush.horizontalGradient(listOf(IndigoPulse, CyanGlow))

        bars.forEachIndexed { idx, amp ->
            val clamped = amp.coerceIn(0.08f, 1f)
            val h = (size.height * 0.9f * clamped).coerceAtLeast(barWidth)
            val x = idx * slotWidth + (slotWidth - barWidth) / 2f
            drawRoundRect(
                brush = brush,
                topLeft = Offset(x, centerY - h / 2f),
                size = Size(barWidth, h),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
