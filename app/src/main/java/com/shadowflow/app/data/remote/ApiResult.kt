package com.shadowflow.app.data.remote

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

sealed class ApiError(
    val userMessage: String,
    val retryable: Boolean,
    val httpStatus: Int? = null
) {
    data object MissingApiKey : ApiError(
        userMessage = "No API key configured. Add your Groq or OpenAI key in Settings.",
        retryable = false
    )

    data class InvalidApiKey(val providerName: String, val code: Int) : ApiError(
        userMessage = "$providerName rejected the API key (HTTP $code). Check your key in Settings.",
        retryable = false,
        httpStatus = code
    )

    data class RateLimited(val detail: String? = null) : ApiError(
        userMessage = detail ?: "Rate limit or quota reached (HTTP 429). Recording saved — tap Retry shortly.",
        retryable = true,
        httpStatus = 429
    )

    data class NetworkFailure(val detail: String? = null) : ApiError(
        userMessage = detail ?: "Network error. Your audio is safely saved — tap Retry when connected.",
        retryable = true
    )

    data class ServerError(val code: Int, val detail: String? = null) : ApiError(
        userMessage = detail ?: "AI service error (HTTP $code). Recording saved — tap Retry.",
        retryable = true,
        httpStatus = code
    )

    data class BadRequest(val code: Int, val detail: String) : ApiError(
        userMessage = "Request rejected (HTTP $code): $detail",
        retryable = false,
        httpStatus = code
    )

    data object AudioTooShortOrSilent : ApiError(
        userMessage = "Didn't hear speech clearly. Hold or speak slightly longer.",
        retryable = false
    )
}

sealed class ApiResult<out T> {
    data class Success<T>(val data: T) : ApiResult<T>()
    data class Failure(val error: ApiError) : ApiResult<Nothing>()
}

object ErrorMapper {
    fun fromHttpStatus(providerName: String, code: Int, body: String): ApiError {
        val message = extractErrorMessage(body)
        return when (code) {
            401, 403 -> ApiError.InvalidApiKey(providerName, code)
            429 -> ApiError.RateLimited(
                if (message.isNotBlank()) "Rate/quota limit (429): $message" else null
            )
            in 500..599 -> ApiError.ServerError(
                code = code,
                detail = if (message.isNotBlank()) "Server error ($code): $message" else null
            )
            else -> ApiError.BadRequest(code, message.ifBlank { "Unexpected response" })
        }
    }

    fun fromException(e: Throwable): ApiError {
        return when (e) {
            is UnknownHostException -> ApiError.NetworkFailure(
                "No internet or DNS unreachable. Audio is saved — tap Retry when online."
            )
            is SocketTimeoutException -> ApiError.NetworkFailure(
                "Connection timed out. Audio is saved — tap Retry."
            )
            is ConnectException -> ApiError.NetworkFailure(
                "Could not connect to AI server. Audio is saved — tap Retry."
            )
            is IOException -> ApiError.NetworkFailure(
                "Network interrupted (${e.message ?: "I/O error"}). Audio is saved — tap Retry."
            )
            else -> ApiError.BadRequest(0, e.message ?: "Unexpected failure")
        }
    }

    private fun extractErrorMessage(body: String): String {
        if (body.isBlank()) return ""
        return try {
            val json = org.json.JSONObject(body)
            val errObj = json.optJSONObject("error")
            val errMsg = if (errObj != null && !errObj.isNull("message")) {
                errObj.optString("message", "")
            } else {
                ""
            }
            val topMsg = if (!json.isNull("message")) json.optString("message", "") else ""
            errMsg.takeIf { it.isNotBlank() }
                ?: topMsg.takeIf { it.isNotBlank() }
                ?: body.take(180)
        } catch (_: Exception) {
            body.take(180)
        }
    }
}
