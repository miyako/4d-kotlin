package io.github.miyako.fourd.offline

import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.core.FourDMetadata
import io.github.miyako.fourd.orda.DeleteResult
import io.github.miyako.fourd.orda.FourDCatalog
import io.github.miyako.fourd.orda.FourDCatalogParser
import io.github.miyako.fourd.orda.FourDDataStore
import io.github.miyako.fourd.orda.FourDEntity
import io.github.miyako.fourd.orda.FourDEntitySelection
import io.github.miyako.fourd.orda.SaveResult
import io.github.miyako.fourd.rest.QueryOptions
import io.github.miyako.fourd.rest.QueryOptionsBuilder
import io.github.miyako.fourd.rest.queryOptions
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.Clock
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.random.Random

/**
 * Cache-aware facade over [FourDDataStore].
 *
 * Local queries use the exact result set previously cached for the same query; 4D filters
 * are not re-evaluated locally. Modes that return cached data (CACHE_FIRST/OFFLINE_FIRST)
 * therefore cannot answer a query that was never downloaded. Paging a cached result is not
 * supported; use the server selection when `nextPage()` is needed.
 */
class FourDOfflineRepository(
    private val dataStore: FourDDataStore,
    val store: FourDOfflineStore,
    val configuration: OfflineConfiguration,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    val synchronizer: FourDSynchronizer = DefaultFourDSynchronizer(
        dataStore = dataStore,
        store = store,
        configuration = configuration,
        clock = clock,
    )

    val syncState: StateFlow<SyncState> get() = synchronizer.state

    suspend fun catalog(forceRefresh: Boolean = false): FourDCatalog {
        val cached = store.loadCatalog(configuration.serverId)
        if (!forceRefresh && preferCache() && cached != null) {
            return FourDCatalogParser.parse(cached.schemaJson)
        }
        try {
            val response = dataStore.raw.get("\$catalog/\$all")
            val json = try {
                requireNotNull(response.requireSuccess().jsonObject) { "The catalog response was not a JSON object" }
            } catch (e: FourDException) {
                if (e.error is FourDError.NotFound) {
                    requireNotNull(dataStore.raw.get("\$catalog").requireSuccess().jsonObject) {
                        "The catalog response was not a JSON object"
                    }
                } else {
                    throw e
                }
            }
            val parsed = FourDCatalogParser.parse(json)
            store.saveCatalog(
                CachedCatalog(
                    serverId = configuration.serverId,
                    schemaJson = json,
                    schemaVersion = null,
                    updatedAt = clock(),
                ),
            )
            return parsed
        } catch (e: FourDException) {
            if (!preferCache() && cached != null && isConnectivityFailure(e.error)) {
                return FourDCatalogParser.parse(cached.schemaJson)
            }
            throw e
        }
    }

    suspend fun query(
        dataClass: String,
        options: QueryOptions = QueryOptions(),
    ): FourDEntitySelection {
        val id = queryId(dataClass, options)
        val cachedQuery = store.loadQuery(configuration.serverId, id)
        if (preferCache() && cachedQuery != null) {
            return cachedSelection(cachedQuery, options)
        }
        try {
            val selection = dataStore.dataClass(dataClass).query(options)
            cacheSelection(dataClass, id, options, selection)
            return selection
        } catch (e: FourDException) {
            if (cachedQuery != null && isConnectivityFailure(e.error)) {
                return cachedSelection(cachedQuery, options)
            }
            throw e
        }
    }

    suspend fun query(
        dataClass: String,
        block: QueryOptionsBuilder.() -> Unit,
    ): FourDEntitySelection = query(dataClass, queryOptions(block))

    suspend fun get(
        dataClass: String,
        key: String,
        attributes: List<String> = emptyList(),
        expand: List<String> = emptyList(),
    ): FourDEntity {
        val cached = store.getEntity(configuration.serverId, dataClass, key)
        if (preferCache() && cached != null) {
            return dataStore.entityFromJson(dataClass, cached.entityJson)
        }
        try {
            val entity = dataStore.dataClass(dataClass).get(key, attributes, expand)
            cacheEntity(dataClass, entity)
            return entity
        } catch (e: FourDException) {
            if (cached != null && isConnectivityFailure(e.error)) {
                return dataStore.entityFromJson(dataClass, cached.entityJson)
            }
            throw e
        }
    }

    /** Applies a save remotely when possible, otherwise queues it according to the mode. */
    suspend fun save(entity: FourDEntity): OfflineSaveOutcome {
        if (configuration.mode == DataAccessMode.OFFLINE_FIRST) {
            return OfflineSaveOutcome.Queued(enqueueSave(entity))
        }
        if (!entity.isNew && !entity.isDirty) {
            return OfflineSaveOutcome.Applied(SaveResult.Saved(entity))
        }
        try {
            val result = dataStore.dataClass(entity.dataClassName).save(entity)
            if (result is SaveResult.Saved) cacheEntity(entity.dataClassName, result.entity)
            return OfflineSaveOutcome.Applied(result)
        } catch (e: FourDException) {
            if (configuration.mode == DataAccessMode.REMOTE_ONLY || !isConnectivityFailure(e.error)) {
                throw e
            }
            return OfflineSaveOutcome.Queued(enqueueSave(entity))
        }
    }

    suspend fun delete(entity: FourDEntity): OfflineDeleteOutcome {
        if (entity.isNew) {
            throw FourDException(FourDError.InvalidRequest("Cannot delete an unsaved entity"))
        }
        if (configuration.mode == DataAccessMode.OFFLINE_FIRST) {
            return OfflineDeleteOutcome.Queued(enqueueDelete(entity))
        }
        try {
            val result = dataStore.dataClass(entity.dataClassName).delete(
                key = entity.key.orEmpty(),
                stamp = entity.stamp,
            )
            if (result is DeleteResult.Deleted) {
                store.deleteEntity(configuration.serverId, entity.dataClassName, entity.key.orEmpty())
            }
            return OfflineDeleteOutcome.Applied(result)
        } catch (e: FourDException) {
            if (configuration.mode == DataAccessMode.REMOTE_ONLY || !isConnectivityFailure(e.error)) {
                throw e
            }
            return OfflineDeleteOutcome.Queued(enqueueDelete(entity))
        }
    }

    suspend fun enqueueSave(entity: FourDEntity): OfflineMutation {
        if (entity.isNew) {
            return enqueue(
                dataClass = entity.dataClassName,
                entityKey = null,
                operationType = OfflineOperationType.CREATE,
                baseStamp = null,
                payload = JsonObject(entity.values),
            )
        }
        return enqueue(
            dataClass = entity.dataClassName,
            entityKey = entity.key,
            operationType = OfflineOperationType.UPDATE,
            baseStamp = entity.stamp,
            payload = JsonObject(entity.dirtyFields()),
        )
    }

    suspend fun enqueueDelete(entity: FourDEntity): OfflineMutation = enqueue(
        dataClass = entity.dataClassName,
        entityKey = entity.key,
        operationType = OfflineOperationType.DELETE,
        baseStamp = entity.stamp,
        payload = entity.toJson(),
    )

    suspend fun enqueue(
        dataClass: String,
        entityKey: String?,
        operationType: OfflineOperationType,
        baseStamp: Long?,
        payload: JsonObject,
    ): OfflineMutation {
        val sequence = store.nextSequence(configuration.serverId)
        val mutation = OfflineMutation(
            operationId = "op-${clock()}-${Random.nextLong().toString(16)}",
            serverId = configuration.serverId,
            dataClass = dataClass,
            entityKey = entityKey,
            operationType = operationType,
            baseStamp = baseStamp,
            payload = payload,
            sequence = sequence,
            createdAt = clock(),
        )
        store.enqueue(mutation)
        return mutation
    }

    private fun preferCache(): Boolean =
        configuration.mode == DataAccessMode.CACHE_FIRST || configuration.mode == DataAccessMode.OFFLINE_FIRST

    private fun isConnectivityFailure(error: FourDError): Boolean = when (error) {
        is FourDError.Transport, is FourDError.Cancelled -> true
        is FourDError.Server -> error.status >= 500
        else -> false
    }

    private fun queryId(dataClass: String, options: QueryOptions): String {
        val params = options.toQueryParameters().entries.sortedBy { it.key }
        return dataClass + ":" + params.joinToString("&") { "${it.key}=${it.value}" }
    }

    private suspend fun cacheSelection(
        dataClass: String,
        queryId: String,
        options: QueryOptions,
        selection: FourDEntitySelection,
    ) {
        if (!configuration.cacheQueries) return
        for (entity in selection.entities) cacheEntity(dataClass, entity)
        store.saveQuery(
            CachedQuery(
                serverId = configuration.serverId,
                queryId = queryId,
                dataClass = dataClass,
                queryJson = JsonObject(options.toQueryParameters().mapValues { JsonPrimitive(it.value) }),
                resultKeys = selection.entities.mapNotNull { it.key },
                cachedAt = clock(),
            ),
        )
    }

    private suspend fun cacheEntity(dataClass: String, entity: FourDEntity) {
        val key = entity.key ?: return
        store.putEntity(
            CachedEntity(
                serverId = configuration.serverId,
                dataClass = dataClass,
                key = key,
                stamp = entity.stamp,
                timestamp = entity.timestamp,
                entityJson = entity.toJson(),
                cachedAt = clock(),
            ),
        )
    }

    private suspend fun cachedSelection(cached: CachedQuery, options: QueryOptions): FourDEntitySelection {
        val entities = cached.resultKeys.mapNotNull { key ->
            store.getEntity(configuration.serverId, cached.dataClass, key)?.let {
                dataStore.entityFromJson(cached.dataClass, it.entityJson)
            }
        }
        return CachedEntitySelection(
            dataClassName = cached.dataClass,
            entities = entities,
            refreshAction = { _, _ -> cachedSelection(cached, options) },
        )
    }
}

/** A locally-served page. Its `nextPage` is deliberately null because only that page was cached. */
private class CachedEntitySelection(
    override val dataClassName: String,
    override val entities: List<FourDEntity>,
    private val refreshAction: suspend (Int?, Int?) -> FourDEntitySelection,
) : FourDEntitySelection {
    override val count: Long = entities.size.toLong()
    override val first: Int = 0
    override val sent: Int = entities.size
    override val entitySet: io.github.miyako.fourd.orda.FourDEntitySetHandle? = null

    override suspend fun nextPage(): FourDEntitySelection? = null
    override suspend fun previousPage(): FourDEntitySelection = this
    override suspend fun refresh(): FourDEntitySelection = refreshAction(first, sent)
    override suspend fun release(): Boolean = false
}
