package io.github.miyako.fourd.orda

import io.github.miyako.fourd.core.FourDJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

enum class AttributeKind {
    STORAGE,
    RELATED_ENTITY,
    RELATED_ENTITIES,
    CALCULATED,
    ALIAS,
    UNKNOWN,
}

data class AttributeDescriptor(
    val name: String,
    val type: String? = null,
    val kind: AttributeKind = AttributeKind.UNKNOWN,
    val readOnly: Boolean = false,
    val identifying: Boolean = false,
    val raw: JsonObject? = null,
)

data class FunctionDescriptor(
    val name: String,
    val exposed: Boolean = true,
    val allowedOnHTTPGet: Boolean = false,
)

data class DataClassDescriptor(
    val name: String,
    val uri: String? = null,
    val dataURI: String? = null,
    val attributes: Map<String, AttributeDescriptor> = emptyMap(),
    val primaryKey: List<String> = emptyList(),
    val raw: JsonObject? = null,
) {
    val keyAttribute: AttributeDescriptor?
        get() = primaryKey.firstOrNull()?.let { attributes[it] }

    fun attribute(name: String): AttributeDescriptor? = attributes[name]
}

data class SingletonDescriptor(
    val name: String,
    val uri: String? = null,
    val methods: List<FunctionDescriptor> = emptyList(),
    val raw: JsonObject? = null,
)

data class FourDCatalog(
    val dataClasses: Map<String, DataClassDescriptor> = emptyMap(),
    val singletons: Map<String, SingletonDescriptor> = emptyMap(),
) {
    fun dataClass(name: String): DataClassDescriptor? = dataClasses[name]
    fun singleton(name: String): SingletonDescriptor? = singletons[name]
    fun dataClassNames(): List<String> = dataClasses.keys.toList()

    companion object {
        val EMPTY = FourDCatalog()
    }
}

/**
 * Parses both `$catalog` (names/URIs only) and `$catalog/$all` (with attributes) and
 * tolerates the documented list/map representations. The entire raw catalog stays
 * reachable through the described raw objects; nothing is discarded silently.
 */
object FourDCatalogParser {
    fun parse(element: JsonElement): FourDCatalog {
        val root = when (element) {
            is JsonObject -> (element["result"] as? JsonObject) ?: element
            else -> return FourDCatalog.EMPTY
        }
        val dataClasses = LinkedHashMap<String, DataClassDescriptor>()
        val rawDataClasses = root["dataClasses"] ?: root["dataclasses"]
        when (rawDataClasses) {
            is JsonArray -> rawDataClasses.forEach { item ->
                val obj = item as? JsonObject ?: return@forEach
                parseDataClass(obj)?.let { dataClasses[it.name] = it }
            }
            is JsonObject -> rawDataClasses.forEach { (name, value) ->
                val obj = value as? JsonObject ?: return@forEach
                parseDataClass(obj, fallbackName = name)?.let { dataClasses[it.name] = it }
            }
            else -> Unit
        }
        val singletons = LinkedHashMap<String, SingletonDescriptor>()
        when (val rawSingletons = root["singletons"]) {
            is JsonArray -> rawSingletons.forEach { item ->
                val obj = item as? JsonObject ?: return@forEach
                parseSingleton(obj)?.let { singletons[it.name] = it }
            }
            is JsonObject -> rawSingletons.forEach { (name, value) ->
                val obj = value as? JsonObject ?: return@forEach
                parseSingleton(obj, fallbackName = name)?.let { singletons[it.name] = it }
            }
            else -> Unit
        }
        return FourDCatalog(dataClasses, singletons)
    }

    private fun parseDataClass(obj: JsonObject, fallbackName: String? = null): DataClassDescriptor? {
        val name = obj.string("name") ?: fallbackName ?: return null
        val attributes = parseAttributes(obj["attributes"])
        val primaryKey = parsePrimaryKey(obj["key"]).ifEmpty {
            attributes.values.filter { it.identifying }.map { it.name }
        }
        return DataClassDescriptor(
            name = name,
            uri = obj.string("uri"),
            dataURI = obj.string("dataURI") ?: obj.string("dataUri"),
            attributes = attributes,
            primaryKey = primaryKey,
            raw = obj,
        )
    }

    private fun parseAttributes(element: JsonElement?): Map<String, AttributeDescriptor> {
        val result = LinkedHashMap<String, AttributeDescriptor>()
        when (element) {
            is JsonObject -> element.forEach { (name, value) ->
                val obj = value as? JsonObject ?: return@forEach
                result[name] = parseAttribute(name, obj)
            }
            is JsonArray -> element.forEach { item ->
                val obj = item as? JsonObject ?: return@forEach
                val name = obj.string("name") ?: return@forEach
                result[name] = parseAttribute(name, obj)
            }
            else -> Unit
        }
        return result
    }

    private fun parseAttribute(name: String, obj: JsonObject): AttributeDescriptor {
        val kindText = (obj.string("kind") ?: obj.string("type"))?.lowercase()
        val kind = when (kindText?.replace("_", "")?.replace("-", "")) {
            "storage" -> AttributeKind.STORAGE
            "relatedentity" -> AttributeKind.RELATED_ENTITY
            "relatedentities" -> AttributeKind.RELATED_ENTITIES
            "calculated" -> AttributeKind.CALCULATED
            "alias" -> AttributeKind.ALIAS
            else -> AttributeKind.UNKNOWN
        }
        val writable = obj.bool("writable")
        val readOnly = obj.bool("readOnly") ?: (writable == false) ||
            kind == AttributeKind.CALCULATED || kind == AttributeKind.ALIAS
        return AttributeDescriptor(
            name = name,
            type = obj.string("type"),
            kind = kind,
            readOnly = readOnly,
            identifying = obj.bool("identifying") ?: false,
            raw = obj,
        )
    }

    private fun parsePrimaryKey(element: JsonElement?): List<String> {
        return when (element) {
            is JsonArray -> element.mapNotNull { item ->
                when (item) {
                    is JsonPrimitive -> item.content
                    is JsonObject -> item.string("name") ?: item.string("attribute")
                    else -> null
                }
            }
            is JsonObject -> listOfNotNull(element.string("name") ?: element.string("attribute"))
            is JsonPrimitive -> listOf(element.content)
            else -> emptyList()
        }
    }

    private fun parseSingleton(obj: JsonObject, fallbackName: String? = null): SingletonDescriptor? {
        val name = obj.string("name") ?: fallbackName ?: return null
        val methods = (obj["methods"] as? JsonArray)?.mapNotNull { item ->
            val method = item as? JsonObject ?: return@mapNotNull null
            val methodName = method.string("name") ?: return@mapNotNull null
            FunctionDescriptor(
                name = methodName,
                exposed = method.bool("exposed") ?: true,
                allowedOnHTTPGet = method.bool("allowedOnHTTPGET") ?: false,
            )
        }.orEmpty()
        return SingletonDescriptor(name, obj.string("uri"), methods, obj)
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.content?.takeIf { it.isNotEmpty() }

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.booleanOrNull

    @Suppress("unused")
    fun parseJson(text: String): FourDCatalog = parse(FourDJson.parseToJsonElement(text))
}
