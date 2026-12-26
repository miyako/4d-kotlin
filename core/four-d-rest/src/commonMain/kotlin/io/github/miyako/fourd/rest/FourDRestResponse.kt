package io.github.miyako.fourd.rest

import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDErrorDetail
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.core.FourDJson
import io.github.miyako.fourd.core.FourDMetadata
import io.github.miyako.fourd.core.errorDetails
import io.github.miyako.fourd.core.statusCode
import io.github.miyako.fourd.core.statusSuccess
import io.github.miyako.fourd.core.statusText
import io.github.miyako.fourd.transport.FourDHttpResponse
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Lossless REST response. HTTP status, headers, raw body, parsed JSON, request URI
 * and timing all remain available, even when high-level helpers wrap the call.
 */
class FourDRestResponse(
    val method: String,
    val uri: String,
    val status: Int,
    val headers: Map<String, List<String>>,
    val bodyBytes: ByteArray,
    val elapsedMillis: Long,
) {
    val bodyText: String get() = bodyBytes.decodeToString()

    val json: JsonElement? = runCatching {
        if (bodyBytes.isEmpty()) null else FourDJson.parseToJsonElement(bodyText)
    }.getOrNull()

    val jsonObject: JsonObject? get() = json as? JsonObject

    val isHttpSuccessful: Boolean get() = status in 200..299

    /** Structured error if the response is a failure, otherwise null. */
    val error: FourDError? by lazy { FourDErrorParser.from(this) }

    val isSuccessful: Boolean get() = error == null

    fun header(name: String): List<String> =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value.orEmpty()

    fun firstHeader(name: String): String? = header(name).firstOrNull()

    /** Throws [FourDException] if this response represents a failure. */
    fun requireSuccess(): FourDRestResponse {
        error?.let { throw FourDException(it) }
        return this
    }

    companion object {
        internal fun from(request: FourDHttpRequestInfo, response: FourDHttpResponse): FourDRestResponse =
            FourDRestResponse(
                method = request.method,
                uri = request.url,
                status = response.status,
                headers = response.headers,
                bodyBytes = response.body,
                elapsedMillis = response.elapsedMillis,
            )
    }
}

internal data class FourDHttpRequestInfo(val method: String, val url: String)

/** Maps HTTP and 4D operation status into the structured error model. */
object FourDErrorParser {
    fun from(response: FourDRestResponse): FourDError? {
        val json = response.json
        val obj = json as? JsonObject
        val status = response.status

        if (status in 200..299) {
            if (obj != null && obj.statusSuccess() == false) {
                return operationError(status, obj, json)
            }
            return null
        }

        val details = obj?.errorDetails().orEmpty()
        val message = obj?.statusText()
            ?: obj?.get("message")?.let { (it as? JsonPrimitive)?.content }
            ?: obj?.get("error")?.let { (it as? JsonPrimitive)?.content }

        return when {
            status == 401 -> FourDError.Unauthorized(message)
            status == 402 -> FourDError.SessionLimitReached(message)
            status == 403 -> FourDError.PermissionDenied(message)
            status == 404 -> FourDError.NotFound(message)
            obj?.statusCode() == 2 || isStampConflict(obj) -> FourDError.StampConflict(json, details)
            status == 400 || status == 422 -> {
                val effective = details.ifEmpty {
                    listOf(FourDErrorDetail(message = message, raw = json))
                }
                FourDError.Validation(effective)
            }
            else -> FourDError.Server(status, json)
        }
    }

    private fun operationError(status: Int, obj: JsonObject, json: JsonElement?): FourDError {
        val details = obj.errorDetails()
        val code = obj.statusCode()
        val text = obj.statusText()
        return when {
            code == 2 || text?.contains("stamp", ignoreCase = true) == true ->
                FourDError.StampConflict(json, details)
            code == 3 || code == 5 -> FourDError.Server(status, json)
            details.isNotEmpty() -> FourDError.Validation(details)
            else -> FourDError.Server(status, json)
        }
    }

    private fun isStampConflict(obj: JsonObject?): Boolean {
        if (obj == null) return false
        val text = obj.statusText()?.lowercase() ?: return false
        return text.contains("stamp")
    }
}
