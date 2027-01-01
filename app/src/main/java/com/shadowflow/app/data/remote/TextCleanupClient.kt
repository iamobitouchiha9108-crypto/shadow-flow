package com.shadowflow.app.data.remote

import com.shadowflow.app.data.model.AiProvider
import com.shadowflow.app.data.model.DictationMode
import com.shadowflow.app.data.model.DictionaryEntry
import com.shadowflow.app.data.model.HinglishScript
import com.shadowflow.app.data.model.VoiceSnippet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class TextCleanupClient(
    private val httpClient: OkHttpClient
) {
    suspend fun cleanup(
        provider: AiProvider,
        apiKey: String,
        model: String,
        rawTranscript: String,
        mode: DictationMode,
        hinglishScript: HinglishScript,
        detectedLanguage: String,
        dictionary: List<DictionaryEntry>,
        snippets: List<VoiceSnippet>,
        baseUrlOverride: String? = null
    ): ApiResult<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext ApiResult.Failure(ApiError.MissingApiKey)
        }
        if (rawTranscript.isBlank()) {
            return@withContext ApiResult.Failure(ApiError.AudioTooShortOrSilent)
        }

        val systemPrompt = PromptBuilder.buildCleanupSystemPrompt(
            mode = mode,
            hinglishScript = hinglishScript,
            detectedLanguage = detectedLanguage,
            dictionary = dictionary,
            snippets = snippets
        )
        val userMessage = PromptBuilder.buildCleanupUserMessage(rawTranscript)

        val payload = JSONObject().apply {
            put("model", model)
            put("temperature", 0.0)
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", systemPrompt))
                    put(JSONObject().put("role", "user").put("content", userMessage))
                }
            )
        }

        val baseUrl = (baseUrlOverride ?: provider.baseUrl).trimEnd('/')
        val request = Request.Builder()
            .url("$baseUrl/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext ApiResult.Failure(
                        ErrorMapper.fromHttpStatus(provider.displayName, response.code, rawBody)
                    )
                }

                val json = JSONObject(rawBody)
                val choices = json.optJSONArray("choices")
                val content = choices
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content", "")
                    ?.let { stripAccidentalQuotes(it, rawTranscript) }
                    ?.trim()
                    .orEmpty()

                if (content.isBlank()) {
                    ApiResult.Success(rawTranscript.trim())
                } else {
                    ApiResult.Success(content)
                }
            }
        } catch (e: Exception) {
            ApiResult.Failure(ErrorMapper.fromException(e))
        }
    }

    internal fun stripAccidentalQuotes(output: String, rawInput: String): String {
        val trimmed = output.trim()
        if (trimmed.length >= 2 &&
            ((trimmed.startsWith("\"") && trimmed.endsWith("\"") && !rawInput.trim().startsWith("\"")) ||
                (trimmed.startsWith("<<<") && trimmed.endsWith(">>>")))
        ) {
            return trimmed.removePrefix("<<<").removeSuffix(">>>").trim('"').trim()
        }
        return trimmed
    }
}
