package com.shadowflow.app.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.shadowflow.app.data.model.AiProvider
import com.shadowflow.app.data.model.BubbleVisibilityMode
import com.shadowflow.app.data.model.DictationMode
import com.shadowflow.app.data.model.HinglishScript
import com.shadowflow.app.data.model.SpeechLanguage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "shadow_flow_prefs")

data class UserSettings(
    val provider: AiProvider = AiProvider.GROQ,
    val whisperModel: String = AiProvider.GROQ.defaultWhisperModel,
    val cleanupModel: String = AiProvider.GROQ.defaultCleanupModel,
    val dictationMode: DictationMode = DictationMode.RAW,
    val speechLanguage: SpeechLanguage = SpeechLanguage.HINGLISH,
    val hinglishScript: HinglishScript = HinglishScript.ROMAN,
    val bubbleVisibilityMode: BubbleVisibilityMode = BubbleVisibilityMode.WHEN_KEYBOARD_OPEN,
    val bubbleServiceEnabled: Boolean = true,
    val onboardingCompleted: Boolean = false,
    val hapticFeedback: Boolean = true,
    val bubbleX: Int = 24,
    val bubbleY: Int = 420,
    val handsFreeAutoSend: Boolean = true,
    val handsFreeContinuous: Boolean = false,
    val wakeWordEnabled: Boolean = false
)

class PreferencesRepository(private val context: Context) {

    val settingsFlow: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        val provider = prefs[KEY_PROVIDER]?.let { runCatching { AiProvider.valueOf(it) }.getOrNull() }
            ?: AiProvider.GROQ
        val mode = prefs[KEY_MODE]?.let { runCatching { DictationMode.valueOf(it) }.getOrNull() }
            ?: DictationMode.RAW
        val script = prefs[KEY_SCRIPT]?.let { runCatching { HinglishScript.valueOf(it) }.getOrNull() }
            ?: HinglishScript.ROMAN
        val speechLang = prefs[KEY_SPEECH_LANGUAGE]?.let { runCatching { SpeechLanguage.valueOf(it) }.getOrNull() }
            ?: if (script == HinglishScript.DEVANAGARI) SpeechLanguage.HINDI else SpeechLanguage.HINGLISH
        val visibility = prefs[KEY_VISIBILITY]?.let {
            runCatching { BubbleVisibilityMode.valueOf(it) }.getOrNull()
        } ?: if (com.shadowflow.app.service.TextInsertionBridge.IS_DIRECT_IME_BUILD) {
            BubbleVisibilityMode.ALWAYS_ON
        } else {
            BubbleVisibilityMode.WHEN_KEYBOARD_OPEN
        }

        UserSettings(
            provider = provider,
            whisperModel = provider.resolveWhisperModel(prefs[KEY_WHISPER_MODEL]),
            cleanupModel = provider.resolveCleanupModel(prefs[KEY_CLEANUP_MODEL]),
            dictationMode = mode,
            speechLanguage = speechLang,
            hinglishScript = script,
            bubbleVisibilityMode = visibility,
            bubbleServiceEnabled = prefs[KEY_BUBBLE_ENABLED] ?: true,
            onboardingCompleted = prefs[KEY_ONBOARDING_DONE] ?: false,
            hapticFeedback = prefs[KEY_HAPTICS] ?: true,
            bubbleX = prefs[KEY_BUBBLE_X] ?: 24,
            bubbleY = prefs[KEY_BUBBLE_Y] ?: 420,
            handsFreeAutoSend = prefs[KEY_HANDS_FREE_AUTO_SEND] ?: true,
            handsFreeContinuous = prefs[KEY_HANDS_FREE_CONTINUOUS] ?: false,
            wakeWordEnabled = prefs[KEY_WAKE_WORD_ENABLED] ?: false
        )
    }

    suspend fun currentSettings(): UserSettings = settingsFlow.first()

    internal suspend fun resetAll() {
        context.dataStore.edit { it.clear() }
    }

    suspend fun setProvider(provider: AiProvider) {
        context.dataStore.edit { prefs ->
            prefs[KEY_PROVIDER] = provider.name
            prefs[KEY_WHISPER_MODEL] = provider.defaultWhisperModel
            prefs[KEY_CLEANUP_MODEL] = provider.defaultCleanupModel
        }
    }

    suspend fun setWhisperModel(model: String) {
        context.dataStore.edit { it[KEY_WHISPER_MODEL] = model }
    }

    suspend fun setCleanupModel(model: String) {
        context.dataStore.edit { it[KEY_CLEANUP_MODEL] = model }
    }

    suspend fun setDictationMode(mode: DictationMode) {
        context.dataStore.edit { it[KEY_MODE] = mode.name }
    }

    suspend fun setSpeechLanguage(language: SpeechLanguage) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SPEECH_LANGUAGE] = language.name
            when (language) {
                SpeechLanguage.HINGLISH -> prefs[KEY_SCRIPT] = HinglishScript.ROMAN.name
                SpeechLanguage.HINDI -> prefs[KEY_SCRIPT] = HinglishScript.DEVANAGARI.name
                else -> {}
            }
        }
    }

    suspend fun setHinglishScript(script: HinglishScript) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SCRIPT] = script.name
            val curLang = prefs[KEY_SPEECH_LANGUAGE]?.let { runCatching { SpeechLanguage.valueOf(it) }.getOrNull() }
            if (curLang == SpeechLanguage.HINGLISH && script == HinglishScript.DEVANAGARI) {
                prefs[KEY_SPEECH_LANGUAGE] = SpeechLanguage.HINDI.name
            } else if (curLang == SpeechLanguage.HINDI && script == HinglishScript.ROMAN) {
                prefs[KEY_SPEECH_LANGUAGE] = SpeechLanguage.HINGLISH.name
            }
        }
    }

    suspend fun setBubbleVisibilityMode(mode: BubbleVisibilityMode) {
        context.dataStore.edit { it[KEY_VISIBILITY] = mode.name }
    }

    suspend fun setBubbleServiceEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_BUBBLE_ENABLED] = enabled }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[KEY_ONBOARDING_DONE] = completed }
    }

    suspend fun setHapticFeedback(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HAPTICS] = enabled }
    }

    suspend fun setHandsFreeAutoSend(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HANDS_FREE_AUTO_SEND] = enabled }
    }

    suspend fun setHandsFreeContinuous(enabled: Boolean) {
        context.dataStore.edit { it[KEY_HANDS_FREE_CONTINUOUS] = enabled }
    }

    suspend fun setWakeWordEnabled(enabled: Boolean) {
        context.dataStore.edit { it[KEY_WAKE_WORD_ENABLED] = enabled }
    }

    suspend fun saveBubblePosition(x: Int, y: Int) {
        context.dataStore.edit {
            it[KEY_BUBBLE_X] = x
            it[KEY_BUBBLE_Y] = y
        }
    }

    companion object {
        private val KEY_PROVIDER = stringPreferencesKey("provider")
        private val KEY_WHISPER_MODEL = stringPreferencesKey("whisper_model")
        private val KEY_CLEANUP_MODEL = stringPreferencesKey("cleanup_model")
        private val KEY_MODE = stringPreferencesKey("dictation_mode")
        private val KEY_SPEECH_LANGUAGE = stringPreferencesKey("speech_language")
        private val KEY_SCRIPT = stringPreferencesKey("hinglish_script")
        private val KEY_VISIBILITY = stringPreferencesKey("bubble_visibility_mode")
        private val KEY_BUBBLE_ENABLED = booleanPreferencesKey("bubble_service_enabled")
        private val KEY_ONBOARDING_DONE = booleanPreferencesKey("onboarding_completed")
        private val KEY_HAPTICS = booleanPreferencesKey("haptics_enabled")
        private val KEY_BUBBLE_X = intPreferencesKey("bubble_x")
        private val KEY_BUBBLE_Y = intPreferencesKey("bubble_y")
        private val KEY_HANDS_FREE_AUTO_SEND = booleanPreferencesKey("hands_free_auto_send")
        private val KEY_HANDS_FREE_CONTINUOUS = booleanPreferencesKey("hands_free_continuous")
        private val KEY_WAKE_WORD_ENABLED = booleanPreferencesKey("wake_word_enabled")
    }
}
