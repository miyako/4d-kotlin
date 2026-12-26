package io.github.miyako.fourd.orda

import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDErrorDetail
import io.github.miyako.fourd.core.toEntityValues
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * A mutable ORDA entity. Metadata (`__KEY`, `__STAMP`, `__TIMESTAMP`) stays visible
 * through typed properties; original server values are retained for dirty tracking.
 */
interface FourDEntity {
    val dataClass: FourDDataClass
    val dataClassName: String
    val key: String?
    val stamp: Long?
    val timestamp: String?
    val isNew: Boolean
    val isDirty: Boolean

    /** Snapshot of user attributes, excluding metadata. */
    val values: Map<String, JsonElement>

    fun get(attribute: String): JsonElement?
    fun getString(attribute: String): String?
    fun getLong(attribute: String): Long?
    fun getDouble(attribute: String): Double?
    fun getBoolean(attribute: String): Boolean?
    fun getObject(attribute: String): JsonObject?
    fun getArray(attribute: String): JsonArray?
    fun has(attribute: String): Boolean

    fun set(attribute: String, value: String?)
    fun set(attribute: String, value: Long)
    fun set(attribute: String, value: Int)
    fun set(attribute: String, value: Double)
    fun set(attribute: String, value: Boolean)
    fun set(attribute: String, value: JsonElement?)
    fun setNull(attribute: String)
    fun remove(attribute: String)

    /** Only changed calls for existing entities; all values for new entities. */
    fun dirtyFields(): Map<String, JsonElement>

    fun deferred(attribute: String): DeferredReference?

    /** Fetches the deferred relation and returns its JSON; the entity is not mutated. */
    suspend fun expand(attribute: String): JsonElement?

    /** Downloads the deferred image/blob attribute bytes with the session cookies. */
    suspend fun download(attribute: String): ByteArray

    suspend fun save(): SaveResult
    suspend fun delete(): DeleteResult
    suspend fun refresh(attributes: List<String> = emptyList()): FourDEntity
    suspend fun call(function: String, arguments: JsonArray = JsonArray(emptyList())): JsonElement?
    suspend fun lock(): LockResult
    suspend fun unlock(): LockResult

    /** Full representation, including metadata, for local persistence. */
    fun toJson(): JsonObject

    /** Discards local edits, restoring the last server snapshot. */
    fun discardChanges()
}

internal class DefaultFourDEntity(
    override val dataClass: FourDDataClass,
    key: String?,
    stamp: Long?,
    timestamp: String?,
    initialValues: Map<String, JsonElement>,
    isNew: Boolean,
) : FourDEntity {
    private val attributeValues = LinkedHashMap<String, JsonElement>(initialValues)
    private var originalValues: Map<String, JsonElement> = if (isNew) emptyMap() else initialValues.toMap()
    override var key: String? = key
        private set
    override var stamp: Long? = stamp
        private set
    override var timestamp: String? = timestamp
        private set
    private var newEntity: Boolean = isNew

    override val dataClassName: String get() = dataClass.name
    override val isNew: Boolean get() = newEntity
    override val values: Map<String, JsonElement> get() = attributeValues.toMap()
    override val isDirty: Boolean
        get() = newEntity || dirtyFields().isNotEmpty()

    override fun get(attribute: String): JsonElement? = when (attribute) {
        "__KEY" -> key?.let(::JsonPrimitive)
        "__STAMP" -> stamp?.let(::JsonPrimitive)
        "__TIMESTAMP" -> timestamp?.let(::JsonPrimitive)
        else -> attributeValues[attribute]
    }

    override fun getString(attribute: String): String? =
        (get(attribute) as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content

    override fun getLong(attribute: String): Long? =
        getString(attribute)?.toLongOrNull()

    override fun getDouble(attribute: String): Double? =
        getString(attribute)?.toDoubleOrNull()

    override fun getBoolean(attribute: String): Boolean? = when (val value = get(attribute)) {
        is JsonPrimitive -> when (value.content.lowercase()) {
            "true" -> true
            "false" -> false
            else -> null
        }
        else -> null
    }

    override fun getObject(attribute: String): JsonObject? = get(attribute) as? JsonObject
    override fun getArray(attribute: String): JsonArray? = get(attribute) as? JsonArray
    override fun has(attribute: String): Boolean = attributeValues.containsKey(attribute)

    override fun set(attribute: String, value: String?) {
        attributeValues[attribute] = if (value == null) JsonNull else JsonPrimitive(value)
    }

    override fun set(attribute: String, value: Long) { attributeValues[attribute] = JsonPrimitive(value) }
    override fun set(attribute: String, value: Int) { attributeValues[attribute] = JsonPrimitive(value) }
    override fun set(attribute: String, value: Double) { attributeValues[attribute] = JsonPrimitive(value) }
    override fun set(attribute: String, value: Boolean) { attributeValues[attribute] = JsonPrimitive(value) }

    override fun set(attribute: String, value: JsonElement?) {
        attributeValues[attribute] = value ?: JsonNull
    }

    override fun setNull(attribute: String) { attributeValues[attribute] = JsonNull }
    override fun remove(attribute: String) { attributeValues.remove(attribute) }

    override fun dirtyFields(): Map<String, JsonElement> {
        if (newEntity) return attributeValues.toMap()
        val result = LinkedHashMap<String, JsonElement>()
        val keys = LinkedHashSet<String>().apply {
            addAll(originalValues.keys)
            addAll(attributeValues.keys)
        }
        for (keyName in keys) {
            val current = attributeValues[keyName]
            val original = originalValues[keyName]
            if (current != original) {
                result[keyName] = current ?: JsonNull
            }
        }
        return result
    }

    override fun deferred(attribute: String): DeferredReference? {
        val value = attributeValues[attribute] as? JsonObject ?: return null
        val deferred = value["__deferred"] as? JsonObject ?: return null
        val uri = (deferred["uri"] as? JsonPrimitive)?.content ?: return null
        val image = (deferred["image"] as? JsonPrimitive)?.content?.toBooleanStrictOrNull() ?: false
        val deferredKey = (deferred["__KEY"] as? JsonPrimitive)?.content
        return DeferredReference(uri, image, deferredKey, value)
    }

    override suspend fun expand(attribute: String): JsonElement? {
        val reference = deferred(attribute) ?: return attributeValues[attribute]
        return (dataClass as? DefaultFourDDataClass)?.expand(reference)
    }

    override suspend fun download(attribute: String): ByteArray {
        val reference = deferred(attribute)
            ?: throw io.github.miyako.fourd.core.FourDException(
                FourDError.InvalidRequest("Attribute $attribute is not a deferred blob/image"),
            )
        return (dataClass as? DefaultFourDDataClass)?.download(reference)
            ?: throw io.github.miyako.fourd.core.FourDException(
                FourDError.Unsupported("This entity's data class is not backed by a managed transport"),
            )
    }

    override suspend fun save(): SaveResult = dataClass.save(this)

    override suspend fun delete(): DeleteResult {
        if (newEntity) {
            return DeleteResult.Rejected(FourDError.InvalidRequest("Cannot delete an unsaved entity"))
        }
        return (dataClass as DefaultFourDDataClass).delete(key ?: "", stamp)
    }

    override suspend fun refresh(attributes: List<String>): FourDEntity =
        (dataClass as DefaultFourDDataClass).refreshEntity(this, attributes)

    override suspend fun call(function: String, arguments: JsonArray): JsonElement? =
        (dataClass as DefaultFourDDataClass).callEntity(key ?: "", function, arguments)

    override suspend fun lock(): LockResult =
        (dataClass as DefaultFourDDataClass).lock(key ?: "", true)

    override suspend fun unlock(): LockResult =
        (dataClass as DefaultFourDDataClass).lock(key ?: "", false)

    override fun discardChanges() {
        if (newEntity) {
            attributeValues.clear()
        } else {
            attributeValues.clear()
            attributeValues.putAll(originalValues)
        }
    }

    override fun toJson(): JsonObject {
        val result = LinkedHashMap<String, JsonElement>()
        key?.let { result["__KEY"] = JsonPrimitive(it) }
        stamp?.let { result["__STAMP"] = JsonPrimitive(it) }
        timestamp?.let { result["__TIMESTAMP"] = JsonPrimitive(it) }
        result.putAll(attributeValues)
        return JsonObject(result)
    }

    internal fun savePayload(): JsonObject {
        val result = LinkedHashMap<String, JsonElement>()
        if (newEntity) {
            result.putAll(attributeValues)
        } else {
            result.putAll(dirtyFields())
            key?.let { result["__KEY"] = JsonPrimitive(it) }
            stamp?.let { result["__STAMP"] = JsonPrimitive(it) }
        }
        return JsonObject(result)
    }

    internal fun applyServerEntity(obj: JsonObject) {
        val incoming = obj.toEntityValues()
        attributeValues.clear()
        attributeValues.putAll(incoming)
        originalValues = incoming.toMap()
        key = obj.stringOrNull("__KEY") ?: key
        stamp = obj.longOrNull("__STAMP") ?: stamp
        timestamp = obj.stringOrNull("__TIMESTAMP") ?: timestamp
        newEntity = false
    }

    internal fun markLocallyDeleted() {
        attributeValues.clear()
        originalValues = emptyMap()
        key = null
        stamp = null
        timestamp = null
        newEntity = true
    }

    internal fun replaceFromJson(obj: JsonObject) {
        applyServerEntity(obj)
    }
}
