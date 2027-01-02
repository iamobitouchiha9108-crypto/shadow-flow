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
        val baseUrl = (baseUrlOverride ?: provider.baseUrl).trimEnd('/')

        val primaryModel = provider.resolveCleanupModel(model)
        val primaryResult = executeCleanupRequest(
            provider = provider,
            apiKey = apiKey,
            model = primaryModel,
            baseUrl = baseUrl,
            systemPrompt = systemPrompt,
            userMessage = userMessage,
            rawTranscript = rawTranscript
        )

        if (primaryResult is ApiResult.Failure &&
            primaryResult.error.httpStatus == 404 &&
            primaryModel != provider.defaultCleanupModel
        ) {
            return@withContext executeCleanupRequest(
                provider = provider,
                apiKey = apiKey,
                model = provider.defaultCleanupModel,
                baseUrl = baseUrl,
                systemPrompt = systemPrompt,
                userMessage = userMessage,
                rawTranscript = rawTranscript
            )
        }

        primaryResult
    }

    private fun executeCleanupRequest(
        provider: AiProvider,
        apiKey: String,
        model: String,
        baseUrl: String,
        systemPrompt: String,
        userMessage: String,
        rawTranscript: String
    ): ApiResult<String> {
        val payload = JSONObject().apply {
            put("model", model)
            put("temperature", 0.2)
            if (provider == AiProvider.GROQ) {
                put("max_completion_tokens", 1024)
                when {
                    model.startsWith("openai/gpt-oss") -> {
                        put("reasoning_effort", "low")
                        put("include_reasoning", false)
                    }
                    model.startsWith("qwen/qwen3") -> {
                        put("reasoning_effort", "none")
                        put("reasoning_format", "hidden")
                    }
                }
            } else {
                put("max_tokens", 512)
            }
            put(
                "messages",
                JSONArray().apply {
                    put(JSONObject().put("role", "system").put("content", systemPrompt))
                    put(JSONObject().put("role", "user").put("content", userMessage))
                }
            )
        }

        val request = Request.Builder()
            .url("$baseUrl/chat/completions")
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        return try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return ApiResult.Failure(
                        ErrorMapper.fromHttpStatus(provider.displayName, response.code, rawBody)
                    )
                }

                val json = JSONObject(rawBody)
                val choices = json.optJSONArray("choices")
                val msgObj = choices?.optJSONObject(0)?.optJSONObject("message")
                val rawContent = if (msgObj != null && !msgObj.isNull("content")) {
                    msgObj.optString("content", "")
                } else {
                    ""
                }
                val content = rawContent
                    .let { stripThinkTags(it) }
                    .let { stripAccidentalQuotes(it, rawTranscript) }
                    .trim()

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

    internal fun stripThinkTags(output: String): String {
        return output.replace(Regex("(?s)<think>.*?</think>"), "").trim()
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
