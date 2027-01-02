package com.shadowflow.app.domain

import com.shadowflow.app.data.local.DictionaryDao
import com.shadowflow.app.data.local.HistoryDao
import com.shadowflow.app.data.local.KeyVault
import com.shadowflow.app.data.local.PreferencesRepository
import com.shadowflow.app.data.local.SnippetDao
import com.shadowflow.app.data.local.UserSettings
import com.shadowflow.app.data.model.DictationHistoryItem
import com.shadowflow.app.data.model.DictationMode
import com.shadowflow.app.data.model.DictationStatus
import com.shadowflow.app.data.model.HinglishScript
import com.shadowflow.app.data.model.SpeechLanguage
import com.shadowflow.app.data.remote.ApiError
import com.shadowflow.app.data.remote.ApiResult
import com.shadowflow.app.data.remote.PromptBuilder
import com.shadowflow.app.data.remote.TextCleanupClient
import com.shadowflow.app.data.remote.WhisperClient
import kotlinx.coroutines.delay
import java.io.File

sealed class PipelineOutcome {
    data class ReadyToInsert(
        val historyId: Long,
        val rawTranscript: String,
        val finalText: String,
        val detectedLanguage: String,
        val wordCount: Int
    ) : PipelineOutcome()

    data class FailedSavedAudio(
        val historyId: Long?,
        val error: ApiError,
        val audioFilePath: String?
    ) : PipelineOutcome()
}

class DictationPipeline(
    private val whisperClient: WhisperClient,
    private val cleanupClient: TextCleanupClient,
    private val dictionaryDao: DictionaryDao,
    private val snippetDao: SnippetDao,
    private val historyDao: HistoryDao,
    private val preferencesRepository: PreferencesRepository,
    private val keyVault: KeyVault,
    private val baseUrlOverride: String? = null
) {

    suspend fun processAudio(
        audioFile: File,
        durationMs: Long,
        peakLevel: Float,
        targetAppPackage: String,
        targetAppLabel: String,
        existingPendingHistoryId: Long? = null,
        onStatusUpdate: (String) -> Unit = {}
    ): PipelineOutcome {
        // Silence / ultra-short tap protection
        if (durationMs < MIN_DURATION_MS || peakLevel < MIN_PEAK_LEVEL) {
            if (existingPendingHistoryId == null) {
                audioFile.delete()
            }
            return PipelineOutcome.FailedSavedAudio(
                historyId = existingPendingHistoryId,
                error = ApiError.AudioTooShortOrSilent,
                audioFilePath = null
            )
        }

        val settings = preferencesRepository.currentSettings()
        val apiKey = keyVault.getApiKey(settings.provider)?.trim().orEmpty()
        if (apiKey.isEmpty()) {
            val savedId = persistPendingFailure(
                existingId = existingPendingHistoryId,
                settings = settings,
                targetAppPackage = targetAppPackage,
                targetAppLabel = targetAppLabel,
                durationMs = durationMs,
                audioFilePath = audioFile.absolutePath,
                error = ApiError.MissingApiKey
            )
            return PipelineOutcome.FailedSavedAudio(savedId, ApiError.MissingApiKey, audioFile.absolutePath)
        }

        val dictionary = dictionaryDao.getAll()
        val snippets = snippetDao.getAll()
        val whisperPrompt = PromptBuilder.buildWhisperHint(
            dictionary = dictionary,
            hinglishScript = settings.hinglishScript,
            speechLanguage = settings.speechLanguage
        )

        onStatusUpdate("Transcribing...")
        val whisperResult = executeWithRetry(
            onRetry = { attempt, max -> onStatusUpdate("Network retry ($attempt/$max)...") }
        ) {
            whisperClient.transcribe(
                provider = settings.provider,
                apiKey = apiKey,
                model = settings.whisperModel,
                audioFile = audioFile,
                dictionaryPrompt = whisperPrompt,
                languageCode = settings.speechLanguage.whisperCode,
                baseUrlOverride = baseUrlOverride
            )
        }

        val transcription = when (whisperResult) {
            is ApiResult.Success -> whisperResult.data
            is ApiResult.Failure -> {
                val savedId = persistPendingFailure(
                    existingId = existingPendingHistoryId,
                    settings = settings,
                    targetAppPackage = targetAppPackage,
                    targetAppLabel = targetAppLabel,
                    durationMs = durationMs,
                    audioFilePath = audioFile.absolutePath,
                    error = whisperResult.error
                )
                return PipelineOutcome.FailedSavedAudio(
                    historyId = savedId,
                    error = whisperResult.error,
                    audioFilePath = audioFile.absolutePath
                )
            }
        }

        val rawText = transcription.text
        val detectedLang = transcription.detectedLanguage

        return applyModeAndSave(
            settings = settings,
            apiKey = apiKey,
            rawText = rawText,
            detectedLang = detectedLang,
            durationMs = durationMs,
            targetAppPackage = targetAppPackage,
            targetAppLabel = targetAppLabel,
            existingPendingHistoryId = existingPendingHistoryId,
            audioFileToDelete = audioFile,
            onStatusUpdate = onStatusUpdate
        )
    }

    suspend fun processWakeCommandText(
        rawText: String,
        targetAppPackage: String,
        targetAppLabel: String
    ): PipelineOutcome {
        val trimmed = rawText.trim()
        if (trimmed.isEmpty()) {
            return PipelineOutcome.FailedSavedAudio(null, ApiError.AudioTooShortOrSilent, null)
        }
        val settings = preferencesRepository.currentSettings()
        val apiKey = keyVault.getApiKey(settings.provider)?.trim().orEmpty()
        val estDurationMs = (SnippetExpander.countWords(trimmed) * 420L).coerceAtLeast(1000L)

        return applyModeAndSave(
            settings = settings,
            apiKey = apiKey,
            rawText = trimmed,
            detectedLang = "auto",
            durationMs = estDurationMs,
            targetAppPackage = targetAppPackage,
            targetAppLabel = targetAppLabel,
            existingPendingHistoryId = null,
            audioFileToDelete = null,
            onStatusUpdate = {}
        )
    }

    private suspend fun applyModeAndSave(
        settings: UserSettings,
        apiKey: String,
        rawText: String,
        detectedLang: String,
        durationMs: Long,
        targetAppPackage: String,
        targetAppLabel: String,
        existingPendingHistoryId: Long?,
        audioFileToDelete: File?,
        onStatusUpdate: (String) -> Unit
    ): PipelineOutcome {
        val dictionary = dictionaryDao.getAll()
        val snippets = snippetDao.getAll()

        val effectiveScript = when (settings.speechLanguage) {
            SpeechLanguage.HINGLISH -> HinglishScript.ROMAN
            SpeechLanguage.HINDI -> HinglishScript.DEVANAGARI
            SpeechLanguage.ENGLISH -> HinglishScript.ROMAN
            SpeechLanguage.AUTO -> settings.hinglishScript
        }
        val needsRomanTranslit = effectiveScript == HinglishScript.ROMAN &&
            LocalTranscriptCleaner.containsDevanagari(rawText)

        fun buildSafeLocalText(stripFillers: Boolean): String {
            val base = if (needsRomanTranslit) HinglishTransliterator.toRomanHinglish(rawText) else rawText
            val cleaned = if (stripFillers) LocalTranscriptCleaner.cleanLocally(base) else base
            return SnippetExpander.applyDictionaryAndSnippets(cleaned, dictionary, snippets)
        }

        fun pickValidatedCleanup(candidate: String, stripFillersFallback: Boolean): String {
            val trimmedCandidate = candidate.trim()
            val invalid = trimmedCandidate.isBlank() ||
                (effectiveScript == HinglishScript.ROMAN && LocalTranscriptCleaner.containsDevanagari(trimmedCandidate)) ||
                HinglishTransliterator.looksLikeUnauthorizedEnglishTranslation(rawText, trimmedCandidate)
            return if (invalid) {
                buildSafeLocalText(stripFillers = stripFillersFallback)
            } else {
                SnippetExpander.applyDictionaryAndSnippets(trimmedCandidate, dictionary, snippets)
            }
        }

        val finalText = when (settings.dictationMode) {
            DictationMode.RAW -> {
                if (!needsRomanTranslit || apiKey.isBlank()) {
                    // Zero LLM tokens used! Deterministic Roman conversion if Devanagari was returned offline.
                    buildSafeLocalText(stripFillers = false)
                } else {
                    onStatusUpdate("Converting script...")
                    val cleanupResult = executeWithRetry(
                        onRetry = { attempt, max -> onStatusUpdate("Cleanup retry ($attempt/$max)...") }
                    ) {
                        cleanupClient.cleanup(
                            provider = settings.provider,
                            apiKey = apiKey,
                            model = settings.cleanupModel,
                            rawTranscript = rawText,
                            mode = DictationMode.RAW,
                            hinglishScript = effectiveScript,
                            detectedLanguage = detectedLang,
                            dictionary = dictionary,
                            snippets = snippets,
                            baseUrlOverride = baseUrlOverride
                        )
                    }
                    when (cleanupResult) {
                        is ApiResult.Success -> pickValidatedCleanup(cleanupResult.data, stripFillersFallback = false)
                        is ApiResult.Failure -> buildSafeLocalText(stripFillers = false)
                    }
                }
            }

            DictationMode.CLEAN -> {
                if (!needsRomanTranslit || apiKey.isBlank()) {
                    // Zero LLM tokens used!
                    buildSafeLocalText(stripFillers = true)
                } else {
                    onStatusUpdate("Converting script...")
                    val cleanupResult = executeWithRetry(
                        onRetry = { attempt, max -> onStatusUpdate("Cleanup retry ($attempt/$max)...") }
                    ) {
                        cleanupClient.cleanup(
                            provider = settings.provider,
                            apiKey = apiKey,
                            model = settings.cleanupModel,
                            rawTranscript = rawText,
                            mode = settings.dictationMode,
                            hinglishScript = effectiveScript,
                            detectedLanguage = detectedLang,
                            dictionary = dictionary,
                            snippets = snippets,
                            baseUrlOverride = baseUrlOverride
                        )
                    }
                    when (cleanupResult) {
                        is ApiResult.Success -> pickValidatedCleanup(cleanupResult.data, stripFillersFallback = true)
                        is ApiResult.Failure -> buildSafeLocalText(stripFillers = true)
                    }
                }
            }

            DictationMode.FORMAL,
            DictationMode.CASUAL,
            DictationMode.TRANSLATE_TO_ENGLISH -> {
                if (apiKey.isBlank()) {
                    if (settings.dictationMode != DictationMode.TRANSLATE_TO_ENGLISH) {
                        buildSafeLocalText(stripFillers = true)
                    } else {
                        return PipelineOutcome.FailedSavedAudio(null, ApiError.MissingApiKey, null)
                    }
                } else {
                    onStatusUpdate("Polishing (${settings.dictationMode.shortLabel})...")
                    val cleanupResult = executeWithRetry(
                        onRetry = { attempt, max -> onStatusUpdate("Cleanup retry ($attempt/$max)...") }
                    ) {
                        cleanupClient.cleanup(
                            provider = settings.provider,
                            apiKey = apiKey,
                            model = settings.cleanupModel,
                            rawTranscript = rawText,
                            mode = settings.dictationMode,
                            hinglishScript = effectiveScript,
                            detectedLanguage = detectedLang,
                            dictionary = dictionary,
                            snippets = snippets,
                            baseUrlOverride = baseUrlOverride
                        )
                    }

                    when (cleanupResult) {
                        is ApiResult.Success -> {
                            if (settings.dictationMode == DictationMode.TRANSLATE_TO_ENGLISH) {
                                SnippetExpander.applyDictionaryAndSnippets(
                                    cleanupResult.data,
                                    dictionary,
                                    snippets
                                )
                            } else {
                                pickValidatedCleanup(cleanupResult.data, stripFillersFallback = true)
                            }
                        }
                        is ApiResult.Failure -> {
                            if (settings.dictationMode != DictationMode.TRANSLATE_TO_ENGLISH) {
                                // Never lose user's dictation if optional tone-polish hits rate limit/404
                                buildSafeLocalText(stripFillers = true)
                            } else if (audioFileToDelete != null) {
                                val savedId = persistPendingFailure(
                                    existingId = existingPendingHistoryId,
                                    settings = settings,
                                    targetAppPackage = targetAppPackage,
                                    targetAppLabel = targetAppLabel,
                                    durationMs = durationMs,
                                    audioFilePath = audioFileToDelete.absolutePath,
                                    error = cleanupResult.error,
                                    rawTranscript = rawText
                                )
                                return PipelineOutcome.FailedSavedAudio(
                                    historyId = savedId,
                                    error = cleanupResult.error,
                                    audioFilePath = audioFileToDelete.absolutePath
                                )
                            } else {
                                return PipelineOutcome.FailedSavedAudio(
                                    historyId = null,
                                    error = cleanupResult.error,
                                    audioFilePath = null
                                )
                            }
                        }
                    }
                }
            }
        }

        // Transcription + cleanup succeeded; safe to remove temporary audio file.
        audioFileToDelete?.delete()

        val wordCount = SnippetExpander.countWords(finalText)
        val entry = DictationHistoryItem(
            id = existingPendingHistoryId ?: 0L,
            rawTranscript = rawText,
            finalText = finalText,
            mode = settings.dictationMode.name,
            hinglishScript = effectiveScript.name,
            detectedLanguage = detectedLang,
            targetAppPackage = targetAppPackage,
            targetAppLabel = targetAppLabel,
            wordCount = wordCount,
            durationMs = durationMs,
            status = DictationStatus.COMPLETED.name,
            audioFilePath = null,
            errorMessage = null,
            createdAt = System.currentTimeMillis()
        )

        val historyId = if (existingPendingHistoryId != null) {
            historyDao.update(entry)
            existingPendingHistoryId
        } else {
            historyDao.insert(entry)
        }

        return PipelineOutcome.ReadyToInsert(
            historyId = historyId,
            rawTranscript = rawText,
            finalText = finalText,
            detectedLanguage = detectedLang,
            wordCount = wordCount
        )
    }

    suspend fun retryPendingItem(
        item: DictationHistoryItem,
        onStatusUpdate: (String) -> Unit = {}
    ): PipelineOutcome {
        val path = item.audioFilePath
        if (path.isNullOrBlank()) {
            return PipelineOutcome.FailedSavedAudio(
                historyId = item.id,
                error = ApiError.AudioTooShortOrSilent,
                audioFilePath = null
            )
        }
        val file = File(path)
        if (!file.exists()) {
            return PipelineOutcome.FailedSavedAudio(
                historyId = item.id,
                error = ApiError.BadRequest(0, "Saved audio file is no longer available."),
                audioFilePath = null
            )
        }
        return processAudio(
            audioFile = file,
            durationMs = item.durationMs.coerceAtLeast(1000L),
            peakLevel = 0.5f,
            targetAppPackage = item.targetAppPackage,
            targetAppLabel = item.targetAppLabel,
            existingPendingHistoryId = item.id,
            onStatusUpdate = onStatusUpdate
        )
    }

    suspend fun markCopiedOnly(historyId: Long) {
        val existing = historyDao.getById(historyId) ?: return
        historyDao.update(existing.copy(status = DictationStatus.COPIED_ONLY.name))
    }

    private suspend fun persistPendingFailure(
        existingId: Long?,
        settings: UserSettings,
        targetAppPackage: String,
        targetAppLabel: String,
        durationMs: Long,
        audioFilePath: String,
        error: ApiError,
        rawTranscript: String = ""
    ): Long {
        val item = DictationHistoryItem(
            id = existingId ?: 0L,
            rawTranscript = rawTranscript,
            finalText = "",
            mode = settings.dictationMode.name,
            hinglishScript = settings.hinglishScript.name,
            detectedLanguage = "pending",
            targetAppPackage = targetAppPackage,
            targetAppLabel = targetAppLabel,
            wordCount = 0,
            durationMs = durationMs,
            status = DictationStatus.FAILED_PENDING.name,
            audioFilePath = audioFilePath,
            errorMessage = error.userMessage,
            createdAt = System.currentTimeMillis()
        )
        return if (existingId != null) {
            historyDao.update(item)
            existingId
        } else {
            historyDao.insert(item)
        }
    }

    private suspend fun <T> executeWithRetry(
        maxAttempts: Int = 3,
        onRetry: (Int, Int) -> Unit,
        block: suspend () -> ApiResult<T>
    ): ApiResult<T> {
        var attempt = 1
        var delayMs = 700L
        while (true) {
            val result = block()
            if (result is ApiResult.Success) return result
            val error = (result as ApiResult.Failure).error
            if (!error.retryable || attempt >= maxAttempts) {
                return result
            }
            onRetry(attempt, maxAttempts - 1)
            delay(delayMs)
            delayMs *= 2
            attempt++
        }
    }

    companion object {
        private const val MIN_DURATION_MS = 350L
        private const val MIN_PEAK_LEVEL = 0.005f
    }
}
