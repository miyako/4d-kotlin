package io.github.miyako.fourd.offline

import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.core.FourDMetadata
import io.github.miyako.fourd.orda.DeleteResult
import io.github.miyako.fourd.orda.FourDDataStore
import io.github.miyako.fourd.orda.FourDEntity
import io.github.miyako.fourd.orda.SaveResult
import io.github.miyako.fourd.rest.queryOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

interface FourDSynchronizer {
    val state: StateFlow<SyncState>
    suspend fun synchronize()
    suspend fun pull()
    suspend fun push()
    suspend fun retryFailed()
    suspend fun resolveConflict(operationId: String, resolution: ConflictResolution)
}

/**
 * Explicit outbox synchronizer. It never claims a generic incremental sync protocol:
 * `pull` uses the configured full queries, and `push` applies queued mutations in order.
 *
 * A transport failure after a mutation may mean the server committed it; those operations
 * are marked [OfflineMutationStatus.UNCERTAIN] and are not replayed automatically.
 */
class DefaultFourDSynchronizer(
    private val dataStore: FourDDataStore,
    private val store: FourDOfflineStore,
    private val configuration: OfflineConfiguration,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : FourDSynchronizer {
    private val mutex = Mutex()
    private val _state = MutableStateFlow(SyncState())
    override val state: StateFlow<SyncState> = _state.asStateFlow()

    override suspend fun synchronize() = mutex.withLock {
        val pendingBefore = store.pendingMutations(configuration.serverId).size
        _state.value = _state.value.copy(isSyncing = true, pending = pendingBefore, lastError = null)
        try {
            pullLocked()
            pushLocked()
            store.putMetadata(configuration.serverId, LAST_SYNC, clock().toString())
            _state.value = _state.value.copy(lastSyncAt = clock())
        } catch (e: CancellationException) {
            throw e
        } catch (e: FourDException) {
            _state.value = _state.value.copy(lastError = e.error)
            throw e
        } finally {
            _state.value = _state.value.copy(isSyncing = false)
            refreshCounts()
        }
    }

    override suspend fun pull() = mutex.withLock {
        _state.value = _state.value.copy(isSyncing = true, lastError = null)
        try {
            pullLocked()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FourDException) {
            _state.value = _state.value.copy(lastError = e.error)
            throw e
        } finally {
            _state.value = _state.value.copy(isSyncing = false)
            refreshCounts()
        }
    }

    override suspend fun push() = mutex.withLock {
        _state.value = _state.value.copy(isSyncing = true, lastError = null)
        try {
            pushLocked()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FourDException) {
            _state.value = _state.value.copy(lastError = e.error)
            throw e
        } finally {
            _state.value = _state.value.copy(isSyncing = false)
            refreshCounts()
        }
    }

    override suspend fun retryFailed() = mutex.withLock {
        val retryable = store.mutations(configuration.serverId)
            .filter { it.status == OfflineMutationStatus.RETRYABLE_FAILURE }
        for (mutation in retryable) {
            store.updatesStatus(
                mutation.operationId,
                OfflineMutationStatus.PENDING,
                mutation.retryCount,
                null,
                mutation.serverEntity,
            )
        }
        _state.value = _state.value.copy(isSyncing = true, lastError = null)
        try {
            pushLocked()
        } finally {
            _state.value = _state.value.copy(isSyncing = false)
            refreshCounts()
        }
    }

    override suspend fun resolveConflict(operationId: String, resolution: ConflictResolution) =
        mutex.withLock {
            val mutation = store.mutation(operationId)
                ?: throw FourDException(FourDError.NotFound("Queued operation $operationId was not found"))
            if (mutation.status != OfflineMutationStatus.CONFLICT) {
                throw FourDException(FourDError.InvalidRequest("Operation $operationId is not in conflict"))
            }
            when (resolution) {
                ConflictResolution.SERVER_WINS -> {
                    mutation.serverEntity?.let { serverJson ->
                        mutation.entityKey?.let { key ->
                            store.putEntity(
                                CachedEntity(
                                    serverId = mutation.serverId,
                                    dataClass = mutation.dataClass,
                                    key = key,
                                    stamp = longOrNull(serverJson[FourDMetadata.STAMP]),
                                    timestamp = (serverJson[FourDMetadata.TIMESTAMP] as? JsonPrimitive)?.content,
                                    entityJson = serverJson,
                                    cachedAt = clock(),
                                ),
                            )
                        }
                    }
                    store.deleteMutation(operationId)
                }

                ConflictResolution.CLIENT_WINS -> {
                    val server = mutation.serverEntity
                        ?: throw FourDException(
                            FourDError.InvalidRequest(
                                "The server entity is required before client-wins can be applied",
                            ),
                        )
                    val key = (server[FourDMetadata.KEY] as? JsonPrimitive)?.content ?: mutation.entityKey
                    val stamp = longOrNull(server[FourDMetadata.STAMP])
                    store.updatePayload(
                        operationId = operationId,
                        payload = mutation.payload,
                        baseStamp = stamp,
                        status = OfflineMutationStatus.PENDING,
                        errorMessage = null,
                    )
                    if (key != null) {
                        // The identity is stored with the payload for the next push.
                        val withKey = JsonObject(mutation.payload + (FourDMetadata.KEY to JsonPrimitive(key)))
                        store.updatePayload(
                            operationId = operationId,
                            payload = withKey,
                            baseStamp = stamp,
                            status = OfflineMutationStatus.PENDING,
                            errorMessage = null,
                        )
                    }
                }

                ConflictResolution.RETRY -> {
                    store.updatesStatus(
                        operationId,
                        OfflineMutationStatus.PENDING,
                        mutation.retryCount,
                        null,
                        mutation.serverEntity,
                    )
                }
            }
            refreshCounts()
        }

    private suspend fun pullLocked() {
        for (spec in configuration.bootstrap) {
            val dataClass = dataStore.dataClass(spec.dataClass)
            var selection = dataClass.query(
                queryOptions {
                    spec.filter?.let { filterRaw(it) }
                    if (spec.attributes.isNotEmpty()) attributes(*spec.attributes.toTypedArray())
                    if (spec.expand.isNotEmpty()) expand(*spec.expand.toTypedArray())
                    spec.top?.let { top(it) }
                },
            )
            var pages = 0
            var lastFirst: Int? = null
            while (true) {
                for (entity in selection.entities) {
                    cacheEntity(spec.dataClass, entity)
                }
                if (pages >= MAX_PULL_PAGES) break
                val next = selection.nextPage() ?: break
                if (next.first == lastFirst || next.entities.isEmpty()) break
                lastFirst = next.first
                selection = next
                pages++
            }
        }
        store.putMetadata(configuration.serverId, LAST_PULL, clock().toString())
    }

    private suspend fun pushLocked() {
        val pending = store.pendingMutations(configuration.serverId)
        val blockedEntities = mutableSetOf<String>()
        for (mutation in pending) {
            val entityKey = mutation.entityKey
            if (entityKey != null && entityKey in blockedEntities) continue
            _state.value = _state.value.copy(uploading = mutation.operationId)
            store.updatesStatus(
                mutation.operationId,
                OfflineMutationStatus.UPLOADING,
                mutation.retryCount,
                null,
                mutation.serverEntity,
            )
            try {
                when (mutation.operationType) {
                    OfflineOperationType.CREATE -> pushCreate(mutation)
                    OfflineOperationType.UPDATE -> pushUpdate(mutation)
                    OfflineOperationType.DELETE -> pushDelete(mutation)
                }
            } catch (e: CancellationException) {
                // Leave the operation in UPLOADING; a restart must reconcile it explicitly.
                throw e
            } catch (e: FourDException) {
                val status = statusFor(e.error)
                if (entityKey != null) blockedEntities += entityKey
                store.updatesStatus(
                    mutation.operationId,
                    status,
                    mutation.retryCount + 1,
                    e.error.message,
                    (e.error as? FourDError.StampConflict)?.serverEntity as? JsonObject,
                )
                _state.value = _state.value.copy(lastError = e.error)
            } catch (t: Throwable) {
                val error = FourDError.Transport(t.message ?: "Offline synchronization failed", t)
                if (entityKey != null) blockedEntities += entityKey
                store.updatesStatus(
                    mutation.operationId,
                    OfflineMutationStatus.UNCERTAIN,
                    mutation.retryCount + 1,
                    error.message,
                    null,
                )
                _state.value = _state.value.copy(lastError = error)
            }
        }
        _state.value = _state.value.copy(uploading = null)
    }

    private suspend fun pushCreate(mutation: OfflineMutation) {
        val dataClass = dataStore.dataClass(mutation.dataClass)
        val entity = dataStore.newEntity(mutation.dataClass, valuesOnly(mutation.payload))
        handleSaveResult(mutation, dataClass.save(entity), entity)
    }

    private suspend fun pushUpdate(mutation: OfflineMutation) {
        val dataClass = dataStore.dataClass(mutation.dataClass)
        val key = mutation.entityKey
            ?: throw FourDException(FourDError.InvalidRequest("Queued update has no entity key"))
        val current = dataClass.get(key)
            ?: throw FourDException(FourDError.NotFound("Entity $key no longer exists"))
        if (mutation.baseStamp != null && current.stamp != null && mutation.baseStamp != current.stamp) {
            store.updatesStatus(
                mutation.operationId,
                OfflineMutationStatus.CONFLICT,
                mutation.retryCount,
                "The server entity stamp no longer matches the queued operation",
                current.toJson(),
            )
            return
        }
        for ((attribute, value) in valuesOnly(mutation.payload)) {
            current.set(attribute, value)
        }
        handleSaveResult(mutation, dataClass.save(current), current)
    }

    private suspend fun pushDelete(mutation: OfflineMutation) {
        val key = mutation.entityKey
            ?: throw FourDException(FourDError.InvalidRequest("Queued delete has no entity key"))
        val dataClass = dataStore.dataClass(mutation.dataClass)
        when (val result = dataClass.delete(key, mutation.baseStamp)) {
            is DeleteResult.Deleted -> {
                store.deleteEntity(mutation.serverId, mutation.dataClass, key)
                store.deleteMutation(mutation.operationId)
            }
            is DeleteResult.Conflict -> {
                store.updatesStatus(
                    mutation.operationId,
                    OfflineMutationStatus.CONFLICT,
                    mutation.retryCount,
                    result.error?.message ?: "Delete conflicted",
                    (result.error as? FourDError.StampConflict)?.serverEntity as? JsonObject,
                )
            }
            is DeleteResult.Rejected -> {
                val status = if (result.error is FourDError.Validation || result.error is FourDError.InvalidRequest) {
                    OfflineMutationStatus.REJECTED
                } else {
                    OfflineMutationStatus.PERMANENT_FAILURE
                }
                store.updatesStatus(
                    mutation.operationId,
                    status,
                    mutation.retryCount + 1,
                    result.error.message,
                    null,
                )
            }
        }
    }

    private suspend fun handleSaveResult(
        mutation: OfflineMutation,
        result: SaveResult,
        localEntity: FourDEntity,
    ) {
        when (result) {
            is SaveResult.Saved -> {
                result.entity.key?.let { key -> cacheEntity(mutation.dataClass, result.entity) }
                if (localEntity !== result.entity) localEntity.discardChanges()
                store.deleteMutation(mutation.operationId)
            }
            is SaveResult.Conflict -> {
                val server = result.serverEntity
                store.updatesStatus(
                    mutation.operationId,
                    OfflineMutationStatus.CONFLICT,
                    mutation.retryCount,
                    result.error?.message ?: "Stamp conflict",
                    server?.toJson(),
                )
            }
            is SaveResult.Rejected -> {
                val status = if (result.error is FourDError.Validation || result.error is FourDError.InvalidRequest) {
                    OfflineMutationStatus.REJECTED
                } else {
                    OfflineMutationStatus.PERMANENT_FAILURE
                }
                store.updatesStatus(
                    mutation.operationId,
                    status,
                    mutation.retryCount + 1,
                    result.error.message,
                    null,
                )
            }
        }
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

    private suspend fun refreshCounts() {
        val all = store.mutations(configuration.serverId)
        _state.value = _state.value.copy(
            pending = all.count { it.status == OfflineMutationStatus.PENDING },
            conflicts = all.count { it.status == OfflineMutationStatus.CONFLICT },
            uncertain = all.count { it.status == OfflineMutationStatus.UNCERTAIN },
        )
    }

    private fun statusFor(error: FourDError): OfflineMutationStatus = when (error) {
        is FourDError.StampConflict -> OfflineMutationStatus.CONFLICT
        is FourDError.Validation -> OfflineMutationStatus.REJECTED
        is FourDError.Unauthorized, is FourDError.SessionLimitReached -> OfflineMutationStatus.RETRYABLE_FAILURE
        is FourDError.PermissionDenied, is FourDError.NotFound -> OfflineMutationStatus.PERMANENT_FAILURE
        is FourDError.Transport -> OfflineMutationStatus.UNCERTAIN
        is FourDError.Server -> if (error.status >= 500) {
            OfflineMutationStatus.UNCERTAIN
        } else {
            OfflineMutationStatus.REJECTED
        }
        is FourDError.InvalidRequest, is FourDError.Unsupported, is FourDError.Serialization ->
            OfflineMutationStatus.PERMANENT_FAILURE
        is FourDError.Cancelled -> OfflineMutationStatus.UNCERTAIN
    }

    private fun valuesOnly(payload: JsonObject): JsonObject =
        JsonObject(payload.filterKeys { !it.startsWith("__") })

    private fun longOrNull(element: JsonElement?): Long? =
        (element as? JsonPrimitive)?.content?.toLongOrNull()

    private companion object {
        const val LAST_SYNC = "lastSyncAt"
        const val LAST_PULL = "lastPullAt"
        const val MAX_PULL_PAGES = 10_000
    }
}
