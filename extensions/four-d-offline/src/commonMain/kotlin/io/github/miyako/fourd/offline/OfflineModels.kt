package io.github.miyako.fourd.offline

import io.github.miyako.fourd.core.FourDError
import kotlinx.serialization.json.JsonObject

/** How a repository chooses between the 4D server and its local cache. */
enum class DataAccessMode {
    REMOTE_ONLY,
    CACHE_FIRST,
    NETWORK_FIRST,
    OFFLINE_FIRST,
}

enum class ConflictPolicy {
    MANUAL,
    SERVER_WINS,
    CLIENT_WINS,
    FIELD_MERGE,
}

enum class OfflineOperationType { CREATE, UPDATE, DELETE }

enum class OfflineMutationStatus {
    PENDING,
    UPLOADING,
    SUBMITTED,
    CONFIRMED,
    CONFLICT,
    REJECTED,
    RETRYABLE_FAILURE,

    /** The request may or may not have been committed; do not replay blindly. */
    UNCERTAIN,
    PERMANENT_FAILURE,
}

data class CachedCatalog(
    val serverId: String,
    val schemaJson: JsonObject,
    val schemaVersion: String?,
    val updatedAt: Long,
)

data class CachedEntity(
    val serverId: String,
    val dataClass: String,
    val key: String,
    val stamp: Long?,
    val timestamp: String?,
    val entityJson: JsonObject,
    val cachedAt: Long,
)

data class CachedQuery(
    val serverId: String,
    val queryId: String,
    val dataClass: String,
    val queryJson: JsonObject,
    val resultKeys: List<String>,
    val cachedAt: Long,
)

data class OfflineMutation(
    val operationId: String,
    val serverId: String,
    val dataClass: String,
    val entityKey: String?,
    val operationType: OfflineOperationType,
    val baseStamp: Long?,
    val payload: JsonObject,
    val sequence: Long,
    val createdAt: Long,
    val status: OfflineMutationStatus = OfflineMutationStatus.PENDING,
    val retryCount: Int = 0,
    val errorMessage: String? = null,
    val serverEntity: JsonObject? = null,
)

/** Per-data-class initial download configuration. */
data class CacheSpec(
    val dataClass: String,
    val attributes: List<String> = emptyList(),
    val filter: String? = null,
    val expand: List<String> = emptyList(),
    val top: Int? = 1000,
)

data class OfflineConfiguration(
    val serverId: String,
    val mode: DataAccessMode = DataAccessMode.NETWORK_FIRST,
    val conflictPolicy: ConflictPolicy = ConflictPolicy.MANUAL,
    val cacheQueries: Boolean = true,
    val bootstrap: List<CacheSpec> = emptyList(),
)

data class SyncState(
    val isSyncing: Boolean = false,
    val pending: Int = 0,
    val uploading: String? = null,
    val lastError: FourDError? = null,
    val lastSyncAt: Long? = null,
    val conflicts: Int = 0,
    val uncertain: Int = 0,
)

data class BootstrapResult(
    val dataClasses: List<String>,
    val entities: Int,
    val failures: Map<String, FourDError> = emptyMap(),
)

enum class ConflictResolution {
    SERVER_WINS,
    CLIENT_WINS,
    RETRY,
}

sealed interface OfflineSaveOutcome {
    data class Applied(val result: io.github.miyako.fourd.orda.SaveResult) : OfflineSaveOutcome
    data class Queued(val mutation: OfflineMutation) : OfflineSaveOutcome
}

sealed interface OfflineDeleteOutcome {
    data class Applied(val result: io.github.miyako.fourd.orda.DeleteResult) : OfflineDeleteOutcome
    data class Queued(val mutation: OfflineMutation) : OfflineDeleteOutcome
}

/** Local persistence contract. SQLDelight is the default implementation. */
interface FourDOfflineStore {
    suspend fun saveCatalog(catalog: CachedCatalog)
    suspend fun loadCatalog(serverId: String): CachedCatalog?
    suspend fun clearCatalog(serverId: String)

    suspend fun putEntity(entity: CachedEntity)
    suspend fun getEntity(serverId: String, dataClass: String, key: String): CachedEntity?
    suspend fun entities(serverId: String, dataClass: String): List<CachedEntity>
    suspend fun deleteEntity(serverId: String, dataClass: String, key: String)

    suspend fun saveQuery(query: CachedQuery)
    suspend fun loadQuery(serverId: String, queryId: String): CachedQuery?
    suspend fun deleteQuery(serverId: String, queryId: String)

    suspend fun enqueue(mutation: OfflineMutation)
    suspend fun mutation(operationId: String): OfflineMutation?
    suspend fun mutations(serverId: String): List<OfflineMutation>
    suspend fun pendingMutations(serverId: String): List<OfflineMutation>
    suspend fun updatesStatus(
        operationId: String,
        status: OfflineMutationStatus,
        retryCount: Int,
        errorMessage: String?,
        serverEntity: JsonObject?,
    )
    suspend fun updatePayload(
        operationId: String,
        payload: JsonObject,
        baseStamp: Long?,
        status: OfflineMutationStatus,
        errorMessage: String?,
    )
    suspend fun deleteMutation(operationId: String)
    suspend fun nextSequence(serverId: String): Long

    suspend fun getMetadata(serverId: String, key: String): String?
    suspend fun putMetadata(serverId: String, key: String, value: String)
}
