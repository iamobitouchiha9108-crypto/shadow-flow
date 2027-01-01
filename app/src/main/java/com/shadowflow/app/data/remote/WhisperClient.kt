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
        baseUrlOverride: String? = null
    ): ApiResult<TranscriptionResponse> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext ApiResult.Failure(ApiError.MissingApiKey)
        }
        if (!audioFile.exists() || audioFile.length() <= 44L) {
            return@withContext ApiResult.Failure(ApiError.AudioTooShortOrSilent)
        }

        val responseFormat = if (model.startsWith("gpt-4o")) "json" else "verbose_json"
        val baseUrl = (baseUrlOverride ?: provider.baseUrl).trimEnd('/')

        val bodyBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "file",
                audioFile.name,
                audioFile.asRequestBody("audio/wav".toMediaType())
            )
            .addFormDataPart("model", model)
            .addFormDataPart("response_format", responseFormat)
            .addFormDataPart("temperature", "0")

        if (!dictionaryPrompt.isNullOrBlank()) {
            bodyBuilder.addFormDataPart("prompt", dictionaryPrompt)
        }

        val request = Request.Builder()
            .url("$baseUrl/audio/transcriptions")
            .header("Authorization", "Bearer $apiKey")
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
                val text = json.optString("text", "").trim()
                val language = json.optString("language", "auto").ifBlank { "auto" }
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
        if (apiKey.isBlank()) return@withContext ApiResult.Failure(ApiError.MissingApiKey)
        val baseUrl = (baseUrlOverride ?: provider.baseUrl).trimEnd('/')
        val request = Request.Builder()
            .url("$baseUrl/models")
            .header("Authorization", "Bearer ${apiKey.trim()}")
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
