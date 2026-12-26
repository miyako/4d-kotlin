package io.github.miyako.fourd.orda

import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDErrorDetail
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.rest.QueryOptions
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

internal class DefaultFourDDataClass(
    private val store: DefaultFourDDataStore,
    override val name: String,
) : FourDDataClass {
    private val rest get() = store.raw
    private val uri get() = rest.uri

    override suspend fun descriptor(): DataClassDescriptor? = store.catalog().dataClass(name)

    override suspend fun query(options: QueryOptions): FourDEntitySelection {
        val response = store.check(rest.get(uri.query(name, options)))
        return buildSelection(options, response, null)
    }

    override suspend fun get(key: String, attributes: List<String>, expand: List<String>): FourDEntity {
        val parameters = QueryOptions(attributes = attributes, expand = expand).toQueryParameters()
        val response = store.check(rest.get(uri.entity(name, key), parameters))
        val entityObject = responseEntityObject(response.json)
            ?: throw FourDException(FourDError.Serialization("4D returned no entity for $name($key)"))
        return store.entityFromJson(name, entityObject)
    }

    override suspend fun getByAttribute(attribute: String, value: String): FourDEntity? {
        val response = rest.get(uri.entityByAttribute(name, attribute, value))
        if (response.status == 404) return null
        store.check(response)
        val entityObject = responseEntityObject(response.json) ?: return null
        return store.entityFromJson(name, entityObject)
    }

    override fun create(values: JsonObject): FourDEntity = store.newEntity(name, values)

    override suspend fun save(entity: FourDEntity): SaveResult {
        val impl = entity as? DefaultFourDEntity
        if (impl == null || impl.dataClassName != name) {
            return SaveResult.Rejected(
                entity,
                FourDError.InvalidRequest("Entity does not belong to data class $name"),
            )
        }
        return saveSingle(impl)
    }

    private suspend fun saveSingle(impl: DefaultFourDEntity): SaveResult {
        if (!impl.isNew && (impl.key == null || impl.stamp == null)) {
            return SaveResult.Rejected(
                impl,
                FourDError.InvalidRequest(
                    "Updating an entity requires both __KEY and __STAMP; fetch it through ORDA first",
                ),
            )
        }
        if (!impl.isNew && !impl.isDirty) return SaveResult.Saved(impl)

        val response = rest.post(
            path = uri.dataClass(name),
            body = impl.savePayload(),
            parameters = mapOf("\$method" to "update"),
        )
        if (response.status == 401) store.check(response)
        response.error?.let { error ->
            return singleSaveFailure(impl, response, error)
        }
        val entityObject = extractSingleEntityObject(response.json)
            ?: return SaveResult.Rejected(
                impl,
                FourDError.Serialization("Update response did not contain an entity"),
            )
        impl.applyServerEntity(entityObject)
        return SaveResult.Saved(impl)
    }

    private suspend fun singleSaveFailure(
        impl: DefaultFourDEntity,
        response: io.github.miyako.fourd.rest.FourDRestResponse,
        error: FourDError,
    ): SaveResult {
        throwIfSessionLevel(error)
        val serverEntity = serverEntityFrom(response)
        return when (error) {
            is FourDError.StampConflict -> SaveResult.Conflict(impl, serverEntity, error)
            else -> SaveResult.Rejected(impl, error, serverEntity)
        }
    }

    override suspend fun save(entities: List<FourDEntity>): List<SaveResult> {
        if (entities.isEmpty()) return emptyList()
        if (entities.size == 1) return listOf(save(entities[0]))

        val results = MutableList<SaveResult?>(entities.size) { null }
        val valid = ArrayList<Pair<Int, DefaultFourDEntity>>()
        for ((index, entity) in entities.withIndex()) {
            val impl = entity as? DefaultFourDEntity
            results[index] = when {
                impl == null || impl.dataClassName != name ->
                    SaveResult.Rejected(
                        entity,
                        FourDError.InvalidRequest("Entity does not belong to data class $name"),
                    )
                !impl.isNew && (impl.key == null || impl.stamp == null) ->
                    SaveResult.Rejected(
                        impl,
                        FourDError.InvalidRequest(
                            "Updating an entity requires both __KEY and __STAMP",
                        ),
                    )
                else -> null
            }
            if (results[index] == null) valid.add(index to impl!!)
        }
        if (valid.isEmpty()) return results.map { it!! }

        val response = rest.post(
            path = uri.dataClass(name),
            body = JsonArray(valid.map { it.second.savePayload() }),
            parameters = mapOf("\$method" to "update"),
        )
        if (response.status == 401) store.check(response)

        response.error?.let { error ->
            throwIfSessionLevel(error)
            for ((index, impl) in valid) {
                results[index] = when (error) {
                    is FourDError.StampConflict -> SaveResult.Conflict(impl, null, error)
                    else -> SaveResult.Rejected(impl, error)
                }
            }
            return results.map { it!! }
        }

        val items = extractBatchEntityObjects(response.json)
        for ((position, pair) in valid.withIndex()) {
            val (index, impl) = pair
            val item = items.getOrNull(position)
            results[index] = when {
                item == null -> SaveResult.Rejected(
                    impl,
                    FourDError.Serialization("Update response contained fewer entities than requested"),
                )
                item.isFailureStatus() -> {
                    val error = item.statusErrorOrNull() ?: FourDError.Server(
                        status = 0,
                        body = item,
                    )
                    val entityObject = (item["__ENTITY"] as? JsonObject) ?: item
                    val serverEntity = if (entityObject.containsKey("__KEY")) {
                        store.entityFromJson(name, entityObject)
                    } else {
                        null
                    }
                    if (error is FourDError.StampConflict) {
                        SaveResult.Conflict(impl, serverEntity, error)
                    } else {
                        SaveResult.Rejected(impl, error, serverEntity)
                    }
                }
                else -> {
                    val entityObject = (item["__ENTITY"] as? JsonObject) ?: item
                    if (entityObject.containsKey("__KEY") || entityObject.containsKey("__STAMP")) {
                        impl.applyServerEntity(entityObject)
                        SaveResult.Saved(impl)
                    } else {
                        SaveResult.Rejected(
                            impl,
                            FourDError.Serialization("Update response item did not contain an entity"),
                        )
                    }
                }
            }
        }
        return results.map { it!! }
    }

    override suspend fun delete(key: String, stamp: Long?): DeleteResult {
        if (stamp != null) {
            val current = try {
                get(key)
            } catch (e: FourDException) {
                if (e.error is FourDError.NotFound) {
                    return DeleteResult.Deleted(key, 0)
                }
                throw e
            }
            if (current.stamp != null && current.stamp != stamp) {
                return DeleteResult.Conflict(
                    FourDError.StampConflict(
                        serverEntity = current.toJson(),
                        details = listOf(FourDErrorDetail(message = "Entity was modified before delete")),
                    ),
                )
            }
        }
        val response = rest.post(
            path = uri.entity(name, key),
            parameters = mapOf("\$method" to "delete"),
        )
        return interpretDelete(key, response)
    }

    override suspend fun deleteWhere(filter: String): DeleteResult {
        val response = rest.post(
            path = uri.query(name, QueryOptions(filter = filter, method = "delete")),
        )
        return interpretDelete(null, response)
    }

    private suspend fun interpretDelete(key: String?, response: io.github.miyako.fourd.rest.FourDRestResponse): DeleteResult {
        if (response.status == 401) store.check(response)
        val error = response.error
        if (error != null) {
            throwIfSessionLevel(error)
            return when (error) {
                is FourDError.NotFound -> DeleteResult.Deleted(key.orEmpty(), 0)
                is FourDError.StampConflict -> DeleteResult.Conflict(error)
                else -> DeleteResult.Rejected(error)
            }
        }
        val count = (response.json as? JsonObject)?.intOrNull("__COUNT") ?: 1
        return DeleteResult.Deleted(key.orEmpty(), count)
    }

    override suspend fun call(function: String, arguments: JsonArray): JsonElement? {
        val response = rest.post(uri.dataClassFunction(name, function), body = arguments)
        store.check(response)
        return response.json.unwrapResult()
    }

    override suspend fun callEntity(key: String, function: String, arguments: JsonArray): JsonElement? {
        val response = rest.post(uri.entityFunction(name, key, function), body = arguments)
        store.check(response)
        return response.json.unwrapResult()
    }

    internal suspend fun refreshEntity(
        entity: DefaultFourDEntity,
        attributes: List<String>,
    ): FourDEntity {
        val key = entity.key
            ?: throw FourDException(FourDError.InvalidRequest("Cannot refresh an unsaved entity"))
        val parameters = QueryOptions(attributes = attributes).toQueryParameters()
        val response = store.check(rest.get(uri.entity(name, key), parameters))
        val obj = responseEntityObject(response.json)
            ?: throw FourDException(FourDError.Serialization("4D returned no entity for $name($key)"))
        entity.applyServerEntity(obj)
        return entity
    }

    internal suspend fun expand(reference: DeferredReference): JsonElement? = store.expand(reference)

    internal suspend fun download(reference: DeferredReference): ByteArray = store.download(reference)

    internal suspend fun lock(key: String, lock: Boolean): LockResult {
        // 4D 21 requires valid JSON on POST even though $lock carries the directive.
        // An empty body yields a 400 JSON parse error on a real server.
        val response = rest.post(
            path = uri.entity(name, key),
            body = JsonObject(emptyMap()),
            parameters = mapOf("\$lock" to lock.toString()),
        )
        if (response.status == 401) store.check(response)
        val error = response.error
        if (error != null) {
            throwIfSessionLevel(error)
            return LockResult.Failed(error)
        }
        val obj = response.json as? JsonObject
        val result = when (val element = obj?.get("result")) {
            is JsonPrimitive -> element.booleanOrNull
            else -> null
        }
        return LockResult.Locked(result ?: response.isHttpSuccessful)
    }

    private suspend fun throwIfSessionLevel(error: FourDError) {
        if (error is FourDError.Unauthorized || error is FourDError.SessionLimitReached) {
            throw FourDException(error)
        }
    }

    // ---------------------------------------------------------------------
    // Response interpretation
    // ---------------------------------------------------------------------

    private fun buildSelection(
        options: QueryOptions,
        response: io.github.miyako.fourd.rest.FourDRestResponse,
        existingHandle: FourDEntitySetHandle?,
    ): DefaultFourDEntitySelection {
        val json = response.json
        val obj = json as? JsonObject
        val rawEntities: List<JsonObject> = when {
            obj != null && obj["__ENTITIES"] is JsonArray ->
                (obj["__ENTITIES"] as JsonArray).mapNotNull { it as? JsonObject }
            json is JsonArray -> json.mapNotNull { it as? JsonObject }
            else -> emptyList()
        }
        val entities = rawEntities.map { store.entityFromJson(name, it) }
        val count = obj?.longOrNull("__COUNT")
        val first = obj?.intOrNull("__FIRST")
        val sent = obj?.intOrNull("__SENT") ?: if (json is JsonArray) entities.size else null

        val handle = existingHandle ?: extractEntitySetHandle(obj)
        val snapshot = QueryOptionsSnapshot(options)
        return DefaultFourDEntitySelection(
            dataClassName = name,
            entities = entities,
            count = count,
            first = first,
            sent = sent,
            entitySet = handle,
            options = snapshot,
            requery = { next -> fetchPage(next, handle) },
            releaseAction = { active -> store.releaseEntitySets(listOf(active.id)) },
        )
    }

    private suspend fun fetchPage(
        snapshot: QueryOptionsSnapshot,
        handle: FourDEntitySetHandle?,
    ): DefaultFourDEntitySelection {
        val options = snapshot.value
        val response = if (handle != null) {
            store.check(rest.get(uri.withQuery(handle.uri, options.toQueryParameters())))
        } else {
            store.check(rest.get(uri.query(name, options)))
        }
        return buildSelection(options, response, handle)
    }

    private fun extractEntitySetHandle(obj: JsonObject?): FourDEntitySetHandle? {
        if (obj == null) return null
        val setUri = obj.stringOrNull("__ENTITYSET")
            ?: ((obj["__entityset"] as? JsonObject)?.stringOrNull("uri"))
            ?: return null
        return FourDEntitySetHandle(name, entitySetId(setUri), setUri)
    }

    private fun entitySetId(uri: String): String {
        val marker = "/\$entityset/"
        val index = uri.lastIndexOf(marker)
        val tail = if (index >= 0) uri.substring(index + marker.length) else uri.substringAfterLast('/')
        return tail.substringBefore('?').substringBefore('/')
    }

    private fun responseEntityObject(json: JsonElement?): JsonObject? = when (json) {
        is JsonArray -> json.firstOrNull() as? JsonObject
        is JsonObject -> when {
            json["__ENTITY"] is JsonObject -> json["__ENTITY"] as JsonObject
            json["__ENTITIES"] is JsonArray ->
                (json["__ENTITIES"] as JsonArray).firstOrNull() as? JsonObject
            else -> json
        }
        else -> null
    }

    private fun extractSingleEntityObject(json: JsonElement?): JsonObject? {
        val candidate = responseEntityObject(json) ?: return null
        return candidate.takeIf { it.containsKey("__KEY") || it.containsKey("__STAMP") }
    }

    private fun extractBatchEntityObjects(json: JsonElement?): List<JsonObject> = when (json) {
        is JsonArray -> json.mapNotNull { it as? JsonObject }
        is JsonObject -> when {
            json["__ENTITIES"] is JsonArray ->
                (json["__ENTITIES"] as JsonArray).mapNotNull { it as? JsonObject }
            json["__ENTITY"] is JsonObject -> listOf(json["__ENTITY"] as JsonObject)
            json.containsKey("__KEY") -> listOf(json)
            else -> emptyList()
        }
        else -> emptyList()
    }

    private fun serverEntityFrom(response: io.github.miyako.fourd.rest.FourDRestResponse): FourDEntity? {
        val obj = responseEntityObject(response.json) ?: return null
        return if (obj.containsKey("__KEY") && obj.statusSuccessOrNull() != false) {
            store.entityFromJson(name, obj)
        } else if (obj.containsKey("__KEY") && response.json != null && obj.containsKey("__STAMP")) {
            store.entityFromJson(name, obj)
        } else {
            null
        }
    }

    private fun JsonObject.statusSuccessOrNull(): Boolean? {
        val status = this["__STATUS"] as? JsonObject ?: return null
        return (status["success"] as? JsonPrimitive)?.booleanOrNull
    }
}
