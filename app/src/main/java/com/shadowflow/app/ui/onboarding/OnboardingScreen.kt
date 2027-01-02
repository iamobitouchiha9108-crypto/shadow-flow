package com.shadowflow.app.ui.onboarding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.material3.IconButton
import androidx.compose.ui.text.input.VisualTransformation
import com.shadowflow.app.R
import com.shadowflow.app.data.model.AiProvider
import com.shadowflow.app.ui.PermissionSnapshot
import com.shadowflow.app.ui.theme.AmberWarn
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
fun OnboardingScreen(
    permissions: PermissionSnapshot,
    selectedProvider: AiProvider,
    hasSavedKey: Boolean,
    isTestingKey: Boolean,
    keyTestMessage: Pair<Boolean, String>?,
    onRequestMic: () -> Unit,
    onRequestOverlay: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenAppInfoForRestricted: () -> Unit,
    onRequestNotifications: () -> Unit,
    onSelectProvider: (AiProvider) -> Unit,
    onTestAndSaveKey: (String) -> Unit,
    onFinish: (String) -> Unit
) {
    var apiKeyInput by remember(selectedProvider) { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBg)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Spacer(Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(IndigoPulse, CyanGlow))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_graphic_eq),
                    contentDescription = null,
                    tint = TextPrimary,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = "Welcome to Shadow Flow",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary
                )
                Text(
                    text = "AI voice dictation across any Android app",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(ObsidianCard)
                .border(1.dp, IndigoPulse.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = EmeraldReady, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Privacy-First Guarantee",
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "• Microphone activates ONLY when you tap or hold the bubble.\n" +
                    "• Shadow Flow NEVER reads or types into password fields.\n" +
                    "• Your API key stays encrypted on-device via Android Keystore.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }

        PermissionStepCard(
            stepNumber = "1",
            painter = painterResource(R.drawable.ic_mic_wave),
            title = "Microphone Access",
            explanation = "Needed so Shadow Flow can capture your speech when you tap or hold the floating mic bubble. Never listens in the background.",
            granted = permissions.hasMicPermission,
            actionLabel = "Grant Microphone",
            onAction = onRequestMic
        )

        PermissionStepCard(
            stepNumber = "2",
            painter = painterResource(R.drawable.ic_layers),
            title = "Display Over Other Apps",
            explanation = "Lets the draggable mic bubble float above WhatsApp, Gmail, Chrome, or any app whenever your keyboard opens.",
            granted = permissions.hasOverlayPermission,
            actionLabel = "Allow Overlay",
            onAction = onRequestOverlay
        )

        val step3ActionLabel = if (com.shadowflow.app.service.TextInsertionBridge.IS_DIRECT_IME_BUILD &&
            permissions.isImeEnabledInSettings &&
            !permissions.hasAccessibilityPermission
        ) {
            "Switch Keyboard Now"
        } else {
            com.shadowflow.app.service.TextInsertionBridge.SERVICE_STEP_ACTION
        }

        PermissionStepCard(
            stepNumber = "3",
            painter = painterResource(R.drawable.ic_accessibility),
            title = com.shadowflow.app.service.TextInsertionBridge.SERVICE_STEP_TITLE,
            explanation = com.shadowflow.app.service.TextInsertionBridge.SERVICE_STEP_EXPLANATION,
            granted = permissions.hasAccessibilityPermission,
            actionLabel = step3ActionLabel,
            onAction = onOpenAccessibility,
            extraHint = com.shadowflow.app.service.TextInsertionBridge.SERVICE_STEP_HINT,
            extraActionLabel = if (com.shadowflow.app.service.TextInsertionBridge.IS_DIRECT_IME_BUILD) null else "Open App Info",
            onExtraAction = if (com.shadowflow.app.service.TextInsertionBridge.IS_DIRECT_IME_BUILD) null else onOpenAppInfoForRestricted
        )

        if (!permissions.hasNotificationPermission) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(ObsidianCard)
                    .border(1.dp, SubtleBorder, RoundedCornerShape(16.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(IndigoPulse.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = null,
                                tint = CyanGlow,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Text("4. Notifications (Recommended)", fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    }
                    Text("Needed", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = AmberWarn)
                }
                Text(
                    text = "Displays the lightweight foreground indicator when the bubble service is active.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Button(
                    onClick = onRequestNotifications,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = IndigoPulse)
                ) {
                    Text("Allow Notifications")
                }
            }
        }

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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_key), contentDescription = null, tint = CyanGlow, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Connect Whisper AI Key", fontWeight = FontWeight.SemiBold, color = TextPrimary)
                }
                if (hasSavedKey) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = "Saved", tint = EmeraldReady)
                }
            }

            Text(
                text = "Choose Groq (super fast & free tier friendly) or OpenAI. Your key is stored encrypted on-device.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AiProvider.entries.forEach { provider ->
                    FilterChip(
                        selected = selectedProvider == provider,
                        onClick = { onSelectProvider(provider) },
                        label = { Text(provider.displayName) }
                    )
                }
            }

            OutlinedTextField(
                value = apiKeyInput,
                onValueChange = { apiKeyInput = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                label = { Text("${selectedProvider.displayName} API Key (${selectedProvider.keyHint})") },
                visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { revealKey = !revealKey }) {
                        Icon(
                            painter = painterResource(if (revealKey) R.drawable.ic_visibility_off else R.drawable.ic_visibility),
                            contentDescription = "Toggle key visibility",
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

            OutlinedButton(
                onClick = { onTestAndSaveKey(apiKeyInput) },
                enabled = !isTestingKey,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (isTestingKey) "Verifying..." else "Test & Save Encrypted Key")
            }
        }

        Spacer(Modifier.height(4.dp))

        Button(
            onClick = { onFinish(apiKeyInput) },
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (permissions.allCoreGranted) IndigoPulse else ObsidianCard
            ),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(
                text = if (permissions.allCoreGranted) {
                    "Start Shadow Flow"
                } else {
                    "Continue to App (Setup Remaining Later)"
                },
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        }

        if (!permissions.allCoreGranted) {
            Text(
                text = "Note: You can complete any skipped permission anytime from the Home screen.",
                style = MaterialTheme.typography.labelSmall,
                color = AmberWarn
            )
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun PermissionStepCard(
    stepNumber: String,
    painter: Painter,
    title: String,
    explanation: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    extraHint: String? = null,
    extraActionLabel: String? = null,
    onExtraAction: (() -> Unit)? = null
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(ObsidianCard)
            .border(
                1.dp,
                if (granted) EmeraldReady.copy(alpha = 0.55f) else SubtleBorder,
                RoundedCornerShape(16.dp)
            )
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (granted) EmeraldReady.copy(alpha = 0.2f) else IndigoPulse.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        painter = painter,
                        contentDescription = null,
                        tint = if (granted) EmeraldReady else CyanGlow,
                        modifier = Modifier.size(16.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "$stepNumber. $title",
                    fontWeight = FontWeight.SemiBold,
                    color = TextPrimary
                )
            }
            Text(
                text = if (granted) "Granted" else "Needed",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = if (granted) EmeraldReady else AmberWarn
            )
        }

        Text(
            text = explanation,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )

        if (extraHint != null) {
            Text(
                text = extraHint,
                style = MaterialTheme.typography.labelSmall,
                color = AmberWarn
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!granted) {
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = IndigoPulse)
                ) {
                    Text(actionLabel)
                }
            }
            if (!granted && extraActionLabel != null && onExtraAction != null) {
                TextButton(onClick = onExtraAction) {
                    Text(extraActionLabel, color = CyanGlow)
                }
            }
        }
    }
}
