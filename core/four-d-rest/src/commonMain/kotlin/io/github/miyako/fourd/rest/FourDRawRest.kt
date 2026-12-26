package io.github.miyako.fourd.rest

import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.core.FourDJson
import io.github.miyako.fourd.core.FourDLogLevel
import io.github.miyako.fourd.core.FourDLogger
import io.github.miyako.fourd.core.NoOpFourDLogger
import io.github.miyako.fourd.transport.FourDHttpMethod
import io.github.miyako.fourd.transport.FourDHttpRequest
import io.github.miyako.fourd.transport.FourDHttpTransport
import kotlinx.serialization.json.JsonElement

/**
 * Permanent raw REST escape hatch. It bypasses high-level resource abstractions and
 * returns the complete response, so any 4D endpoint or future directive is reachable.
 */
class FourDRawRest internal constructor(
    val uri: FourDRestUri,
    private val transport: FourDHttpTransport,
    private val defaultHeaders: Map<String, String> = emptyMap(),
    private val logger: FourDLogger = NoOpFourDLogger,
) {
    suspend fun get(
        path: String,
        parameters: Map<String, String> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
    ): FourDRestResponse = execute(FourDHttpMethod.GET, path, parameters, null, headers, contentType = null)

    suspend fun post(
        path: String,
        body: JsonElement? = null,
        parameters: Map<String, String> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
    ): FourDRestResponse = execute(
        FourDHttpMethod.POST, path, parameters, body?.let { encodeJson(it) }, headers,
        contentType = if (body != null) "application/json" else null,
    )

    suspend fun put(
        path: String,
        body: JsonElement,
        parameters: Map<String, String> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
    ): FourDRestResponse = execute(
        FourDHttpMethod.PUT, path, parameters, encodeJson(body), headers, contentType = "application/json",
    )

    suspend fun patch(
        path: String,
        body: JsonElement,
        parameters: Map<String, String> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
    ): FourDRestResponse = execute(
        FourDHttpMethod.PATCH, path, parameters, encodeJson(body), headers, contentType = "application/json",
    )

    suspend fun delete(
        path: String,
        parameters: Map<String, String> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
    ): FourDRestResponse = execute(FourDHttpMethod.DELETE, path, parameters, null, headers, contentType = null)

    /** Executes a fully formed request. Relative URLs are resolved against the REST root. */
    suspend fun request(request: FourDHttpRequest): FourDRestResponse {
        val url = uri.resolveResource(request.url)
        val resolvedHeaders = LinkedHashMap<String, List<String>>()
        defaultHeaders.forEach { (key, value) -> resolvedHeaders[key] = listOf(value) }
        resolvedHeaders.putAll(request.headers)
        val outgoing = FourDHttpRequest(
            method = request.method,
            url = url,
            headers = resolvedHeaders,
            body = request.body,
            contentType = request.contentType,
        )
        logger.log(FourDLogLevel.DEBUG, "4D REST ${outgoing.method} $url")
        val response = transport.execute(outgoing)
        return FourDRestResponse.from(FourDHttpRequestInfo(outgoing.method.name, url), response)
    }

    /** Sends raw bytes (for uploads or application-defined endpoints). */
    suspend fun postBytes(
        path: String,
        bytes: ByteArray,
        contentType: String,
        parameters: Map<String, String> = emptyMap(),
        headers: Map<String, String> = emptyMap(),
    ): FourDRestResponse = execute(FourDHttpMethod.POST, path, parameters, bytes, headers, contentType)

    suspend fun downloadBytes(uri: String): ByteArray {
        val response = request(FourDHttpRequest(FourDHttpMethod.GET, uri))
        response.requireSuccess()
        return response.bodyBytes
    }

    private suspend fun execute(
        method: FourDHttpMethod,
        path: String,
        parameters: Map<String, String>,
        body: ByteArray?,
        headers: Map<String, String>,
        contentType: String?,
    ): FourDRestResponse {
        val base = uri.resolveResource(path)
        val url = uri.withQuery(base, parameters)
        val merged = LinkedHashMap<String, List<String>>()
        defaultHeaders.forEach { (key, value) -> merged[key] = listOf(value) }
        headers.forEach { (key, value) ->
            val existing = merged.keys.firstOrNull { it.equals(key, ignoreCase = true) }
            if (existing != null) merged.remove(existing)
            merged[key] = listOf(value)
        }
        return request(
            FourDHttpRequest(
                method = method,
                url = url,
                headers = merged,
                body = body,
                contentType = contentType,
            ),
        )
    }

    private fun encodeJson(element: JsonElement): ByteArray =
        FourDJson.encodeToString(JsonElement.serializer(), element).encodeToByteArray()
}

/** Convenience for code that needs checked JSON access. */
internal suspend fun FourDRawRest.getChecked(
    path: String,
    parameters: Map<String, String> = emptyMap(),
): JsonElement? = get(path, parameters).requireSuccess().json

internal fun FourDRestResponse.bodyObjectOrThrow(): kotlinx.serialization.json.JsonObject =
    (json as? kotlinx.serialization.json.JsonObject)
        ?: throw FourDException(
            FourDError.Serialization(
                "Expected a JSON object response from $uri (HTTP $status)",
            ),
        )


/** Public construction point so higher-level modules can create the raw escape hatch. */
fun createFourDRawRest(
    uri: FourDRestUri,
    transport: FourDHttpTransport,
    defaultHeaders: Map<String, String> = emptyMap(),
    logger: FourDLogger = NoOpFourDLogger,
): FourDRawRest = FourDRawRest(uri, transport, defaultHeaders, logger)
