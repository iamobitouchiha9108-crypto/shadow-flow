package com.shadowflow.app.data.remote

import com.shadowflow.app.data.model.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import org.json.JSONObject
import java.io.File

data class TranscriptionResponse(
    val text: String,
    val detectedLanguage: String
)

class WhisperClient(
    private val httpClient: OkHttpClient
) {
    suspend fun transcribe(
        provider: AiProvider,
        apiKey: String,
        model: String,
        audioFile: File,
        dictionaryPrompt: String?,
        languageCode: String? = null,
        baseUrlOverride: String? = null
    ): ApiResult<TranscriptionResponse> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext ApiResult.Failure(ApiError.MissingApiKey)
        }
        if (!audioFile.exists() || audioFile.length() <= 44L) {
            return@withContext ApiResult.Failure(ApiError.AudioTooShortOrSilent)
        }

        val resolvedModel = provider.resolveWhisperModel(model)
        val responseFormat = if (resolvedModel.startsWith("gpt-4o") || resolvedModel.startsWith("gpt-transcribe")) {
            "json"
        } else {
            "verbose_json"
        }
        val baseUrl = (baseUrlOverride ?: provider.baseUrl).trimEnd('/')

        val bodyBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                audioFile.name,
                audioFile.asRequestBody("audio/wav".toMediaType())
            )
            .addFormDataPart("model", resolvedModel)
            .addFormDataPart("response_format", responseFormat)
            .addFormDataPart("temperature", "0")

        val cleanLang = languageCode?.trim().orEmpty()
        if (cleanLang.isNotEmpty()) {
            bodyBuilder.addFormDataPart("language", cleanLang)
        }

        if (!dictionaryPrompt.isNullOrBlank()) {
            bodyBuilder.addFormDataPart("prompt", dictionaryPrompt)
        }

        val request = Request.Builder()
            .url("$baseUrl/audio/transcriptions")
            .header("Authorization", "Bearer $cleanKey")
            .post(bodyBuilder.build())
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
                val text = if (!json.isNull("text")) json.optString("text", "").trim() else ""
                val language = if (!json.isNull("language")) {
                    json.optString("language", "auto").ifBlank { "auto" }
                } else {
                    "auto"
                }
                if (text.isBlank()) {
                    return@withContext ApiResult.Failure(ApiError.AudioTooShortOrSilent)
                }
                ApiResult.Success(TranscriptionResponse(text = text, detectedLanguage = language))
            }
        } catch (e: Exception) {
            ApiResult.Failure(ErrorMapper.fromException(e))
        }
    }

    suspend fun validateApiKey(
        provider: AiProvider,
        apiKey: String,
        baseUrlOverride: String? = null
    ): ApiResult<Unit> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return@withContext ApiResult.Failure(ApiError.MissingApiKey)

        if (provider == AiProvider.OPENAI && cleanKey.startsWith("gsk_")) {
            return@withContext ApiResult.Failure(
                ApiError.BadRequest(400, "This looks like a Groq key (gsk_...). Switch provider above to Groq.")
            )
        }
        if (provider == AiProvider.GROQ && cleanKey.startsWith("sk-")) {
            return@withContext ApiResult.Failure(
                ApiError.BadRequest(400, "This looks like an OpenAI key (sk-...). Switch provider above to OpenAI.")
            )
        }

        val baseUrl = (baseUrlOverride ?: provider.baseUrl).trimEnd('/')
        val request = Request.Builder()
            .url("$baseUrl/models")
            .header("Authorization", "Bearer $cleanKey")
            .get()
            .build()

        try {
            httpClient.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    ApiResult.Failure(
                        ErrorMapper.fromHttpStatus(provider.displayName, response.code, rawBody)
                    )
                } else {
                    ApiResult.Success(Unit)
                }
            }
        } catch (e: Exception) {
            ApiResult.Failure(ErrorMapper.fromException(e))
        }
    }
}
