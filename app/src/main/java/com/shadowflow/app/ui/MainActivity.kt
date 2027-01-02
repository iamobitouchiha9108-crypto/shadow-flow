package com.shadowflow.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shadowflow.app.R
import com.shadowflow.app.ui.history.HistoryScreen
import com.shadowflow.app.ui.home.HomeScreen
import com.shadowflow.app.ui.library.LibraryScreen
import com.shadowflow.app.ui.onboarding.OnboardingScreen
import com.shadowflow.app.ui.settings.SettingsScreen
import com.shadowflow.app.ui.theme.ObsidianBg
import com.shadowflow.app.ui.theme.ObsidianSurface
import com.shadowflow.app.ui.theme.ShadowFlowTheme
import com.shadowflow.app.ui.theme.TextPrimary

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            ShadowFlowTheme {
                ShadowFlowRoot(viewModel = viewModel)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShadowFlowRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val permissions by viewModel.permissions.collectAsStateWithLifecycle()
    val hasSavedKeyMap by viewModel.hasSavedKeyMap.collectAsStateWithLifecycle()
    val isOverlayRunning by viewModel.isOverlayRunning.collectAsStateWithLifecycle()
    val isAccessibilityConnected by viewModel.isAccessibilityConnected.collectAsStateWithLifecycle()
    val stats by viewModel.stats.collectAsStateWithLifecycle()
    val pendingRetries by viewModel.pendingRetries.collectAsStateWithLifecycle()
    val lastUndo by viewModel.lastUndoRecord.collectAsStateWithLifecycle()
    val waveformBars by viewModel.waveformBars.collectAsStateWithLifecycle()
    val isRecordingInApp by viewModel.isRecordingInApp.collectAsStateWithLifecycle()
    val inAppStatus by viewModel.inAppStatus.collectAsStateWithLifecycle()
    val playgroundText by viewModel.playgroundTextState()
    val dictionaryEntries by viewModel.dictionaryEntries.collectAsStateWithLifecycle()
    val snippets by viewModel.snippets.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val isTestingKey by viewModel.isTestingKey.collectAsStateWithLifecycle()
    val keyTestMessage by viewModel.keyTestMessage.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableIntStateOf(0) }
    var pendingActionAfterMic by rememberSaveable { mutableIntStateOf(0) } // 1 = wake word, 2 = in-app pad

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.refreshPermissions()
        if (granted) {
            when (pendingActionAfterMic) {
                1 -> viewModel.setWakeWordEnabled(true)
                2 -> viewModel.toggleInAppDictation()
            }
        } else if (pendingActionAfterMic != 0) {
            android.widget.Toast.makeText(
                context,
                "Allow Microphone in App Info if prompt didn't appear.",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
        pendingActionAfterMic = 0
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshPermissions()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
                viewModel.syncOverlayService()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(
        settings.onboardingCompleted,
        settings.bubbleServiceEnabled,
        permissions.hasOverlayPermission
    ) {
        if (settings.onboardingCompleted) {
            viewModel.syncOverlayService()
        }
    }

    fun startActivitySafely(primary: Intent, fallback: Intent? = null, errorMsg: String) {
        try {
            context.startActivity(primary)
        } catch (_: Exception) {
            if (fallback != null) {
                try {
                    context.startActivity(fallback)
                    return
                } catch (_: Exception) {
                }
            }
            android.widget.Toast.makeText(context, errorMsg, android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    val openAppInfo = {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        startActivitySafely(intent, errorMsg = "Open System Settings → Apps → Shadow Flow.")
    }

    val openOverlaySettings = {
        val primary = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        val fallback = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
        startActivitySafely(primary, fallback, "Enable Display Over Other Apps in Settings.")
    }

    val openAccessibilitySettings = {
        com.shadowflow.app.service.TextInsertionBridge.openEnableSettings(context)
    }

    val requestNotifications = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    if (!settings.onboardingCompleted) {
        OnboardingScreen(
            permissions = permissions,
            selectedProvider = settings.provider,
            hasSavedKey = hasSavedKeyMap[settings.provider] == true,
            isTestingKey = isTestingKey,
            keyTestMessage = keyTestMessage,
            onRequestMic = {
                pendingActionAfterMic = 0
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onRequestOverlay = openOverlaySettings,
            onOpenAccessibility = openAccessibilitySettings,
            onOpenAppInfoForRestricted = openAppInfo,
            onRequestNotifications = requestNotifications,
            onSelectProvider = viewModel::setProvider,
            onTestAndSaveKey = { entered -> viewModel.testAndSaveApiKey(settings.provider, entered) },
            onFinish = { draftKey -> viewModel.completeOnboarding(draftKey) }
        )
        return
    }

    val openBatterySettings = {
        val primary = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        val fallback = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        startActivitySafely(primary, fallback, "Set Shadow Flow battery to Unrestricted in Settings.")
    }

    Scaffold(
        containerColor = ObsidianBg,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Shadow Flow",
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianSurface)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = ObsidianSurface) {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = { Icon(painterResource(R.drawable.ic_graphic_eq), contentDescription = "Home") },
                    label = { Text("Flow") }
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = { Icon(painterResource(R.drawable.ic_library), contentDescription = "Library") },
                    label = { Text("Library") }
                )
                NavigationBarItem(
                    selected = currentTab == 2,
                    onClick = { currentTab = 2 },
                    icon = { Icon(painterResource(R.drawable.ic_history), contentDescription = "History") },
                    label = { Text("History") }
                )
                NavigationBarItem(
                    selected = currentTab == 3,
                    onClick = { currentTab = 3 },
                    icon = { Icon(Icons.Rounded.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (currentTab) {
                0 -> HomeScreen(
                    settings = settings,
                    permissions = permissions,
                    hasSavedKey = hasSavedKeyMap[settings.provider] == true,
                    isOverlayRunning = isOverlayRunning,
                    isAccessibilityConnected = isAccessibilityConnected,
                    stats = stats,
                    pendingRetries = pendingRetries,
                    canUndoLastInsert = lastUndo != null,
                    waveformBars = waveformBars,
                    isRecordingInApp = isRecordingInApp,
                    inAppStatus = inAppStatus,
                    playgroundText = playgroundText,
                    onToggleBubbleService = { enabled ->
                        if (enabled && !permissions.hasOverlayPermission) {
                            openOverlaySettings()
                        } else {
                            viewModel.setBubbleServiceEnabled(enabled)
                        }
                    },
                    onOpenPermissionsSetup = { viewModel.reopenOnboarding() },
                    onOpenApiKeySettings = { currentTab = 3 },
                    onOpenAccessibilitySettings = openAccessibilitySettings,
                    onSelectMode = viewModel::setDictationMode,
                    onSelectSpeechLanguage = viewModel::setSpeechLanguage,
                    onSelectScript = viewModel::setHinglishScript,
                    onRetryItem = viewModel::retryHistoryItem,
                    onDeletePending = viewModel::deleteHistoryItem,
                    onUndoLastInsert = viewModel::undoLastInsert,
                    onToggleInAppDictation = {
                        if (!permissions.hasMicPermission) {
                            pendingActionAfterMic = 2
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            viewModel.toggleInAppDictation()
                        }
                    },
                    onPlaygroundTextChange = viewModel::updatePlaygroundText,
                    onCopyPlayground = { viewModel.copyTextToClipboard(playgroundText, showInAppFeedback = true) },
                    onSetHandsFreeAutoSend = viewModel::setHandsFreeAutoSend,
                    onSetHandsFreeContinuous = viewModel::setHandsFreeContinuous,
                    onSetWakeWordEnabled = { enabled ->
                        if (enabled && !permissions.hasMicPermission) {
                            pendingActionAfterMic = 1
                            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        } else {
                            viewModel.setWakeWordEnabled(enabled)
                        }
                    },
                    onOpenBatterySettings = openBatterySettings
                )
                1 -> LibraryScreen(
                    dictionaryEntries = dictionaryEntries,
                    snippets = snippets,
                    onAddDictionary = viewModel::addDictionaryEntry,
                    onDeleteDictionary = viewModel::deleteDictionaryEntry,
                    onAddSnippet = viewModel::addVoiceSnippet,
                    onDeleteSnippet = viewModel::deleteVoiceSnippet
                )
                2 -> HistoryScreen(
                    items = history,
                    onCopy = { viewModel.copyTextToClipboard(it) },
                    onDelete = viewModel::deleteHistoryItem,
                    onRetry = viewModel::retryHistoryItem,
                    onClearAll = viewModel::clearHistory
                )
                3 -> SettingsScreen(
                    settings = settings,
                    hasSavedKeyMap = hasSavedKeyMap,
                    maskedKeyHint = viewModel.getMaskedKeyHint(settings.provider),
                    isTestingKey = isTestingKey,
                    keyTestMessage = keyTestMessage,
                    onSelectProvider = viewModel::setProvider,
                    onSelectWhisperModel = viewModel::setWhisperModel,
                    onSelectCleanupModel = viewModel::setCleanupModel,
                    onSaveApiKey = viewModel::saveApiKey,
                    onTestAndSaveKey = { provider, key, onSuccess ->
                        viewModel.testAndSaveApiKey(provider, key, onSuccess)
                    },
                    onClearApiKey = viewModel::clearApiKey,
                    onSelectVisibilityMode = viewModel::setBubbleVisibilityMode,
                    onSetHapticFeedback = viewModel::setHapticFeedback,
                    onReopenOnboarding = viewModel::reopenOnboarding,
                    onOpenBatterySettings = openBatterySettings
                )
            }
        }
    }
}

@Composable
private fun MainViewModel.playgroundTextState() =
    inAppPlaygroundText.collectAsStateWithLifecycle()
