package io.github.miyako.fourd.orda

import io.github.miyako.fourd.core.FourDCapabilityRegistry
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.core.FourDErrorDetail
import io.github.miyako.fourd.core.statusCode
import io.github.miyako.fourd.core.statusSuccess
import io.github.miyako.fourd.core.statusText
import io.github.miyako.fourd.core.toEntityValues
import io.github.miyako.fourd.rest.FourDRawRest
import io.github.miyako.fourd.rest.FourDRestResponse
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

internal class DefaultFourDDataStore(
    override val raw: FourDRawRest,
    override val capabilities: FourDCapabilityRegistry,
    private val onUnauthorized: suspend (String?) -> Unit,
) : FourDDataStore {

    private val catalogMutex = Mutex()
    private var cachedCatalog: FourDCatalog? = null

    override suspend fun catalog(forceRefresh: Boolean): FourDCatalog {
        if (!forceRefresh) cachedCatalog?.let { return it }
        return catalogMutex.withLock {
            if (!forceRefresh) cachedCatalog?.let { return@withLock it }
            val full = raw.get(raw.uri.catalogAll())
            val parsed = when {
                full.isSuccessful -> FourDCatalogParser.parse(full.json ?: JsonObject(emptyMap()))
                full.status == 404 -> {
                    val basic = raw.get(raw.uri.catalog())
                    check(basic)
                    FourDCatalogParser.parse(basic.json ?: JsonObject(emptyMap()))
                }
                else -> {
                    check(full)
                    FourDCatalog.EMPTY
                }
            }
            cachedCatalog = parsed
            parsed
        }
    }

    override suspend fun dataClassNames(): List<String> = catalog().dataClassNames()

    override fun dataClass(name: String): FourDDataClass = DefaultFourDDataClass(this, name)

    override fun singleton(name: String): FourDSingleton = DefaultFourDSingleton(this, name)

    override suspend fun callFunction(name: String, arguments: JsonArray): JsonElement? {
        val response = raw.post(raw.uri.dataStoreFunction(name), body = arguments)
        check(response)
        return response.json.unwrapResult()
    }

    override suspend fun upload(
        bytes: ByteArray,
        isImage: Boolean,
        @Suppress("UNUSED_PARAMETER") timeoutSeconds: Int?,
    ): FourDUpload {
        val parameters = if (isImage) mapOf("\$rawPict" to "true") else mapOf("\$binary" to "true")
        val response = raw.postBytes(
            path = raw.uri.upload(),
            bytes = bytes,
            contentType = "application/octet-stream",
            parameters = parameters,
        )
        check(response)
        val obj = response.json as? JsonObject
            ?: throw FourDException(FourDError.Serialization("Upload response was not a JSON object"))
        val id = obj.stringOrNull("ID") ?: obj.stringOrNull("id")
            ?: throw FourDException(FourDError.Serialization("Upload response did not contain an ID"))
        return FourDUpload(id, isImage)
    }

    override suspend fun releaseEntitySets(entitySetIds: List<String>): Boolean {
        if (entitySetIds.isEmpty()) return true
        val body = JsonArray(entitySetIds.map { JsonPrimitive(it) })
        val response = raw.post(raw.uri.entitySetRelease(), body = body)
        check(response)
        return true
    }

    override fun newEntity(dataClass: String, values: JsonObject): FourDEntity =
        DefaultFourDEntity(
            dataClass = dataClass(dataClass),
            key = null,
            stamp = null,
            timestamp = null,
            initialValues = values.toEntityValues(),
            isNew = true,
        )

    override fun entityFromJson(dataClass: String, json: JsonObject): FourDEntity =
        DefaultFourDEntity(
            dataClass = dataClass(dataClass),
            key = json.stringOrNull("__KEY"),
            stamp = json.longOrNull("__STAMP"),
            timestamp = json.stringOrNull("__TIMESTAMP"),
            initialValues = json.toEntityValues(),
            isNew = false,
        )

    internal suspend fun check(response: FourDRestResponse): FourDRestResponse {
        if (response.status == 401) onUnauthorized("HTTP 401 Unauthorized")
        return response.requireSuccess()
    }

    internal suspend fun expand(reference: DeferredReference): JsonElement? {
        val response = raw.get(raw.uri.resolve(reference.uri))
        check(response)
        return response.json
    }

    internal suspend fun download(reference: DeferredReference): ByteArray {
        val response = raw.get(raw.uri.resolve(reference.uri))
        check(response)
        return response.bodyBytes
    }
}

internal class DefaultFourDSingleton(
    private val store: DefaultFourDDataStore,
    override val name: String,
) : FourDSingleton {
    override suspend fun call(function: String, arguments: JsonArray): JsonElement? {
        val response = store.raw.post(
            store.raw.uri.singletonFunction(name, function),
            body = arguments,
        )
        store.check(response)
        return response.json.unwrapResult()
    }

    override suspend fun callGet(function: String, parameters: Map<String, String>): JsonElement? {
        val response = store.raw.get(
            store.raw.uri.singletonFunction(name, function),
            parameters = parameters,
        )
        store.check(response)
        return response.json.unwrapResult()
    }
}

/** 4D function responses use a top-level `result`; return it when present, else the payload. */
internal fun JsonElement?.unwrapResult(): JsonElement? {
    val obj = this as? JsonObject ?: return this
    return if (obj.containsKey("result")) obj["result"] else this
}

internal fun JsonObject.stringOrNull(key: String): String? =
    (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

internal fun JsonObject.longOrNull(key: String): Long? =
    (this[key] as? JsonPrimitive)?.content?.toLongOrNull()

internal fun JsonObject.intOrNull(key: String): Int? =
    (this[key] as? JsonPrimitive)?.content?.toIntOrNull()

internal fun JsonObject.boolOrNull(key: String): Boolean? =
    (this[key] as? JsonPrimitive)?.booleanOrNull

internal fun JsonObject.isFailureStatus(): Boolean = statusSuccess() == false

internal fun JsonObject.statusCodeOrNull(): Int? = statusCode()

internal fun JsonObject.statusMessageOrNull(): String? = statusText()

internal fun JsonObject.statusErrorOrNull(): FourDError? {
    if (!isFailureStatus()) return null
    val code = statusCode()
    val message = statusText()
    return if (code == 2 || message?.contains("stamp", ignoreCase = true) == true) {
        FourDError.StampConflict(details = listOf(FourDErrorDetail(message = message)))
    } else {
        FourDError.Server(status = code ?: 0, body = this)
    }
}
