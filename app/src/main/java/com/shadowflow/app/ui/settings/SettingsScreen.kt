package com.shadowflow.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.ui.res.painterResource
import com.shadowflow.app.R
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.shadowflow.app.data.local.UserSettings
import com.shadowflow.app.data.model.AiProvider
import com.shadowflow.app.data.model.BubbleVisibilityMode
import com.shadowflow.app.ui.theme.CoralError
import com.shadowflow.app.ui.theme.CyanGlow
import com.shadowflow.app.ui.theme.EmeraldReady
import com.shadowflow.app.ui.theme.IndigoPulse
import com.shadowflow.app.ui.theme.ObsidianBg
import com.shadowflow.app.ui.theme.ObsidianCard
import com.shadowflow.app.ui.theme.SubtleBorder
import com.shadowflow.app.ui.theme.TextPrimary
import com.shadowflow.app.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
    settings: UserSettings,
    hasSavedKeyMap: Map<AiProvider, Boolean>,
    maskedKeyHint: String,
    isTestingKey: Boolean,
    keyTestMessage: Pair<Boolean, String>?,
    onSelectProvider: (AiProvider) -> Unit,
    onSelectWhisperModel: (String) -> Unit,
    onSelectCleanupModel: (String) -> Unit,
    onSaveApiKey: (AiProvider, String) -> Unit,
    onTestAndSaveKey: (AiProvider, String, () -> Unit) -> Unit,
    onClearApiKey: (AiProvider) -> Unit,
    onSelectVisibilityMode: (BubbleVisibilityMode) -> Unit,
    onSetHapticFeedback: (Boolean) -> Unit,
    onReopenOnboarding: () -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    var apiKeyDraft by remember(settings.provider) { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Settings",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = TextPrimary
        )

        // AI Provider & Models
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianCard)
                .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Speech & Cleanup AI Provider", fontWeight = FontWeight.Bold, color = TextPrimary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiProvider.entries.forEach { provider ->
                    FilterChip(
                        selected = settings.provider == provider,
                        onClick = { onSelectProvider(provider) },
                        label = { Text(provider.displayName) }
                    )
                }
            }

            Text("Whisper Speech Model", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                settings.provider.whisperModels.forEach { model ->
                    FilterChip(
                        selected = settings.whisperModel == model,
                        onClick = { onSelectWhisperModel(model) },
                        label = { Text(model) }
                    )
                }
            }

            Text("Cleanup & Rewrite Model", style = MaterialTheme.typography.labelLarge, color = TextSecondary)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                settings.provider.cleanupModels.forEach { model ->
                    FilterChip(
                        selected = settings.cleanupModel == model,
                        onClick = { onSelectCleanupModel(model) },
                        label = { Text(model) }
                    )
                }
            }
            Text(
                text = "Token Saver: Raw & Clean modes run locally with 0 LLM tokens unless Devanagari→Roman conversion is needed.",
                style = MaterialTheme.typography.bodySmall,
                color = EmeraldReady
            )
        }

        // Encrypted API Key Card
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianCard)
                .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val isSaved = hasSavedKeyMap[settings.provider] == true
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${settings.provider.displayName} API Key", fontWeight = FontWeight.Bold, color = TextPrimary)
                Text(
                    text = if (isSaved) "Encrypted (AES-256)" else "Not set",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSaved) EmeraldReady else CoralError
                )
            }

            if (isSaved && maskedKeyHint.isNotBlank()) {
                Text(
                    text = "Saved key: $maskedKeyHint",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }

            OutlinedTextField(
                value = apiKeyDraft,
                onValueChange = { apiKeyDraft = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("Enter new ${settings.provider.displayName} key (${settings.provider.keyHint})") },
                visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { revealKey = !revealKey }) {
                        Icon(
                            painter = painterResource(if (revealKey) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                            contentDescription = "Toggle visibility",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            )

            if (keyTestMessage != null) {
                Text(
                    text = keyTestMessage.second,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (keyTestMessage.first) EmeraldReady else CoralError
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        onSaveApiKey(settings.provider, apiKeyDraft)
                        if (apiKeyDraft.isNotBlank()) apiKeyDraft = ""
                    },
                    enabled = apiKeyDraft.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = IndigoPulse),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save Encrypted")
                }

                OutlinedButton(
                    onClick = {
                        onTestAndSaveKey(settings.provider, apiKeyDraft) {
                            apiKeyDraft = ""
                        }
                    },
                    enabled = !isTestingKey,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (isTestingKey) "Testing..." else "Test Key")
                }
            }

            if (isSaved) {
                TextButton(onClick = { onClearApiKey(settings.provider) }) {
                    Text("Remove Saved Key", color = CoralError)
                }
            }

            Text(
                text = "Keys are encrypted with Android Keystore hardware-backed AES-256-GCM and excluded from cloud backups. Never hardcoded.",
                style = MaterialTheme.typography.labelSmall,
                color = TextSecondary
            )
        }

        // Bubble Behavior & Haptics
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianCard)
                .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text("Floating Bubble Visibility", fontWeight = FontWeight.Bold, color = TextPrimary)
            BubbleVisibilityMode.entries.forEach { mode ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (settings.bubbleVisibilityMode == mode) IndigoPulse.copy(alpha = 0.16f) else ObsidianBg
                        )
                        .border(
                            1.dp,
                            if (settings.bubbleVisibilityMode == mode) IndigoPulse else SubtleBorder,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelectVisibilityMode(mode) }
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(mode.displayName, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        Text(mode.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    FilterChip(
                        selected = settings.bubbleVisibilityMode == mode,
                        onClick = { onSelectVisibilityMode(mode) },
                        label = { Text(if (settings.bubbleVisibilityMode == mode) "Active" else "Select") }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Haptic Feedback", fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Text("Subtle pulse on hold-to-talk and text insert", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                Switch(
                    checked = settings.hapticFeedback,
                    onCheckedChange = onSetHapticFeedback
                )
            }
        }

        OutlinedButton(
            onClick = onOpenBatterySettings,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Background Reliability (Allow Unrestricted Battery)", color = CyanGlow)
        }

        OutlinedButton(
            onClick = onReopenOnboarding,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("Re-open Permissions Walkthrough", color = CyanGlow)
        }
        Spacer(Modifier.height(12.dp))
    }
}
