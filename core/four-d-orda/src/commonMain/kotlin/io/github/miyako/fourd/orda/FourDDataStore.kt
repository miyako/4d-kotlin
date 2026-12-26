package io.github.miyako.fourd.orda

import io.github.miyako.fourd.core.FourDCapabilityRegistry
import io.github.miyako.fourd.rest.FourDRawRest
import io.github.miyako.fourd.rest.QueryOptions
import io.github.miyako.fourd.rest.QueryOptionsBuilder
import io.github.miyako.fourd.rest.queryOptions
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** High-level ORDA entry point; all low-level access remains available via [raw]. */
interface FourDDataStore {
    val raw: FourDRawRest
    val capabilities: FourDCapabilityRegistry

    /** Discovery via `$catalog`/`$catalog/$all`. Cached until [forceRefresh]. */
    suspend fun catalog(forceRefresh: Boolean = false): FourDCatalog

    suspend fun dataClassNames(): List<String>

    fun dataClass(name: String): FourDDataClass

    fun singleton(name: String): FourDSingleton

    suspend fun callFunction(
        name: String,
        arguments: JsonArray = JsonArray(emptyList()),
    ): JsonElement?

    /**
     * Uploads raw bytes with `$upload?$binary=true` or `$rawPict=true` and returns the ID
     * that must be assigned to an image/blob attribute through a normal save.
     */
    suspend fun upload(
        bytes: ByteArray,
        isImage: Boolean = false,
        timeoutSeconds: Int? = null,
    ): FourDUpload

    /** Releases server-side entity sets. Returns false when the server rejects release. */
    suspend fun releaseEntitySets(entitySetIds: List<String>): Boolean

    fun newEntity(
        dataClass: String,
        values: JsonObject = JsonObject(emptyMap()),
    ): FourDEntity

    /** Rehydrates an entity from a full server object (metadata included). */
    fun entityFromJson(dataClass: String, json: JsonObject): FourDEntity
}

interface FourDDataClass {
    val name: String

    /** Descriptor from `$catalog/$all`, or null when the catalog does not expose it. */
    suspend fun descriptor(): DataClassDescriptor?

    suspend fun query(options: QueryOptions = QueryOptions()): FourDEntitySelection

    suspend fun query(block: QueryOptionsBuilder.() -> Unit): FourDEntitySelection =
        query(queryOptions(block))

    suspend fun get(
        key: String,
        attributes: List<String> = emptyList(),
        expand: List<String> = emptyList(),
    ): FourDEntity

    /** `DataClass:attribute(value)` lookup; returns null when the server returns 404. */
    suspend fun getByAttribute(attribute: String, value: String): FourDEntity?

    fun create(values: JsonObject = JsonObject(emptyMap())): FourDEntity

    suspend fun save(entity: FourDEntity): SaveResult

    suspend fun save(entities: List<FourDEntity>): List<SaveResult>

    suspend fun delete(key: String, stamp: Long? = null): DeleteResult

    /** Deletes all entities matching a 4D filter expression. */
    suspend fun deleteWhere(filter: String): DeleteResult

    suspend fun call(
        function: String,
        arguments: JsonArray = JsonArray(emptyList()),
    ): JsonElement?

    suspend fun callEntity(
        key: String,
        function: String,
        arguments: JsonArray = JsonArray(emptyList()),
    ): JsonElement?
}

interface FourDSingleton {
    val name: String

    suspend fun call(
        function: String,
        arguments: JsonArray = JsonArray(emptyList()),
    ): JsonElement?

    suspend fun callGet(
        function: String,
        parameters: Map<String, String> = emptyMap(),
    ): JsonElement?
}
