package io.github.miyako.fourd.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Central JSON configuration. Unknown fields are preserved on raw elements and ignored
 * when decoding typed wrappers, never silently rewritten.
 */
val FourDJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    encodeDefaults = true
    explicitNulls = true
    allowStructuredMapKeys = true
}

fun parseFourDJson(text: String): JsonElement = try {
    FourDJson.parseToJsonElement(text)
} catch (t: Throwable) {
    throw FourDException(FourDError.Serialization("Invalid JSON from 4D server", t))
}

fun JsonObject.stringOrNull(key: String): String? =
    this[key]?.let { if (it is JsonNull) null else (it as? JsonPrimitive)?.contentOrNull }

fun JsonObject.longOrNull(key: String): Long? =
    this[key]?.let { if (it is JsonNull) null else (it as? JsonPrimitive)?.longOrNull }

fun JsonObject.intOrNull(key: String): Int? = longOrNull(key)?.toInt()

fun JsonObject.doubleOrNull(key: String): Double? =
    this[key]?.let { if (it is JsonNull) null else (it as? JsonPrimitive)?.doubleOrNull }

fun JsonObject.booleanOrNull(key: String): Boolean? =
    this[key]?.let { if (it is JsonNull) null else (it as? JsonPrimitive)?.booleanOrNull }

fun JsonObject.objectOrNull(key: String): JsonObject? = this[key] as? JsonObject

fun JsonObject.arrayOrNull(key: String): JsonArray? = this[key] as? JsonArray

fun JsonObject.asObject(key: String): JsonObject? = try {
    this[key]?.jsonObject
} catch (_: Throwable) {
    null
}

fun JsonElement.asJsonString(): String? = (this as? JsonPrimitive)?.contentOrNull

fun JsonElement.asJsonLong(): Long? = (this as? JsonPrimitive)?.longOrNull

fun JsonPrimitive.isJsonNull(): Boolean = this is JsonNull

/** 4D metadata keys. Kept as constants so that they are never accidentally renamed. */
object FourDMetadata {
    const val KEY = "__KEY"
    const val STAMP = "__STAMP"
    const val TIMESTAMP = "__TIMESTAMP"
    const val ENTITY_MODEL = "__entityModel"
    const val DATACLASS = "__DATACLASS"
    const val COUNT = "__COUNT"
    const val FIRST = "__FIRST"
    const val SENT = "__SENT"
    const val ENTITIES = "__ENTITIES"
    const val DEFERRED = "__deferred"
    const val STATUS = "__STATUS"
    const val ERROR = "__ERROR"
    const val ENTITYSET = "__ENTITYSET"
    const val URI = "uri"
    const val DATASET = "__DATASET"
    const val ENTITY = "__ENTITY"
}

/** Parses the `__STATUS` / `__ERROR` blocks 4D returns for operations and queries. */
fun JsonObject.statusSuccess(): Boolean? {
    val status = this[FourDMetadata.STATUS] as? JsonObject ?: return null
    return status.booleanOrNull("success")
}

fun JsonObject.statusCode(): Int? =
    (this[FourDMetadata.STATUS] as? JsonObject)?.intOrNull("status")

fun JsonObject.statusText(): String? =
    (this[FourDMetadata.STATUS] as? JsonObject)?.stringOrNull("statusText")

fun JsonObject.errorDetails(): List<FourDErrorDetail> {
    val array = this[FourDMetadata.ERROR] as? JsonArray ?: return emptyList()
    return array.mapNotNull { element ->
        val obj = element as? JsonObject ?: return@mapNotNull null
        FourDErrorDetail(
            message = obj.stringOrNull("message"),
            componentSignature = obj.stringOrNull("componentSignature"),
            errCode = obj.intOrNull("errCode"),
            raw = obj,
        )
    }
}

fun JsonObject.toEntityValues(): JsonObject = JsonObject(filterKeys { key ->
    key !in setOf(
        FourDMetadata.KEY, FourDMetadata.STAMP, FourDMetadata.TIMESTAMP,
        FourDMetadata.ENTITY_MODEL, FourDMetadata.DATACLASS, FourDMetadata.URI,
        FourDMetadata.DEFERRED, FourDMetadata.STATUS, FourDMetadata.ERROR,
    )
})

@Suppress("unused")
internal fun JsonArray.mapObjects(): List<JsonObject> = mapNotNull { it as? JsonObject }

@Suppress("unused")
internal fun JsonElement.requireObject(): JsonObject = try {
    jsonObject
} catch (t: Throwable) {
    throw FourDException(FourDError.Serialization("Expected a JSON object", t))
}

@Suppress("unused")
internal fun JsonElement.requireArray(): JsonArray = try {
    jsonArray
} catch (t: Throwable) {
    throw FourDException(FourDError.Serialization("Expected a JSON array", t))
}

@Suppress("unused")
internal fun JsonElement.requirePrimitive(): JsonPrimitive = try {
    jsonPrimitive
} catch (t: Throwable) {
    throw FourDException(FourDError.Serialization("Expected a JSON primitive", t))
}

@Suppress("unused")
internal fun safeSerialize(element: JsonElement): String = try {
    FourDJson.encodeToString(JsonElement.serializer(), element)
} catch (t: Throwable) {
    throw FourDException(FourDError.Serialization("Unable to serialize JSON", t))
}

@Suppress("unused")
internal fun safeDeserialize(text: String): JsonElement = try {
    FourDJson.decodeFromString(JsonElement.serializer(), text)
} catch (e: SerializationException) {
    throw FourDException(FourDError.Serialization("Unable to deserialize JSON", e))
}
