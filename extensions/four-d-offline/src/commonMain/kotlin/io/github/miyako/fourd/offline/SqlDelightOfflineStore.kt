package io.github.miyako.fourd.offline

import app.cash.sqldelight.db.SqlDriver
import io.github.miyako.fourd.core.FourDJson
import io.github.miyako.fourd.offline.db.FourDOfflineDatabase
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** SQLDelight-backed local cache and mutation outbox. */
class SqlDelightFourDOfflineStore(
    driver: SqlDriver,
) : FourDOfflineStore {
    private val database = FourDOfflineDatabase(driver)
    private val queries = database.offlineQueries

    override suspend fun saveCatalog(catalog: CachedCatalog) {
        queries.upsertCatalog(
            server_id = catalog.serverId,
            schema_json = catalog.schemaJson.toString(),
            schema_version = catalog.schemaVersion,
            updated_at = catalog.updatedAt,
        )
    }

    override suspend fun loadCatalog(serverId: String): CachedCatalog? =
        queries.selectCatalog(serverId) { _, schemaJson, schemaVersion, updatedAt ->
            CachedCatalog(
                serverId = serverId,
                schemaJson = FourDJson.parseToJsonElement(schemaJson).jsonObject,
                schemaVersion = schemaVersion,
                updatedAt = updatedAt,
            )
        }.executeAsOneOrNull()

    override suspend fun clearCatalog(serverId: String) {
        queries.deleteCatalog(serverId)
    }

    override suspend fun putEntity(entity: CachedEntity) {
        queries.upsertEntity(
            server_id = entity.serverId,
            data_class = entity.dataClass,
            entity_key = entity.key,
            stamp = entity.stamp,
            timestamp = entity.timestamp,
            entity_json = entity.entityJson.toString(),
            cached_at = entity.cachedAt,
        )
    }

    override suspend fun getEntity(serverId: String, dataClass: String, key: String): CachedEntity? =
        queries.selectEntity(serverId, dataClass, key) { _, dataClassValue, keyValue, stamp, timestamp, json, cachedAt ->
            CachedEntity(
                serverId = serverId,
                dataClass = dataClassValue,
                key = keyValue,
                stamp = stamp,
                timestamp = timestamp,
                entityJson = FourDJson.parseToJsonElement(json).jsonObject,
                cachedAt = cachedAt,
            )
        }.executeAsOneOrNull()

    override suspend fun entities(serverId: String, dataClass: String): List<CachedEntity> =
        queries.selectEntities(serverId, dataClass) { _, dataClassValue, key, stamp, timestamp, json, cachedAt ->
            CachedEntity(
                serverId = serverId,
                dataClass = dataClassValue,
                key = key,
                stamp = stamp,
                timestamp = timestamp,
                entityJson = FourDJson.parseToJsonElement(json).jsonObject,
                cachedAt = cachedAt,
            )
        }.executeAsList()

    override suspend fun deleteEntity(serverId: String, dataClass: String, key: String) {
        queries.deleteEntity(serverId, dataClass, key)
    }

    override suspend fun saveQuery(query: CachedQuery) {
        queries.upsertQuery(
            server_id = query.serverId,
            query_id = query.queryId,
            data_class = query.dataClass,
            query_json = query.queryJson.toString(),
            result_keys = JsonArray(query.resultKeys.map(::JsonPrimitive)).toString(),
            cached_at = query.cachedAt,
        )
    }

    override suspend fun loadQuery(serverId: String, queryId: String): CachedQuery? =
        queries.selectQuery(serverId, queryId) { _, _, dataClass, queryJson, resultKeys, cachedAt ->
            CachedQuery(
                serverId = serverId,
                queryId = queryId,
                dataClass = dataClass,
                queryJson = FourDJson.parseToJsonElement(queryJson).jsonObject,
                resultKeys = FourDJson.parseToJsonElement(resultKeys).jsonArray.map { it.jsonPrimitive.content },
                cachedAt = cachedAt,
            )
        }.executeAsOneOrNull()

    override suspend fun deleteQuery(serverId: String, queryId: String) {
        queries.deleteQuery(serverId, queryId)
    }

    override suspend fun enqueue(mutation: OfflineMutation) {
        queries.insertOutbox(
            mutation.operationId,
            mutation.serverId,
            mutation.dataClass,
            mutation.entityKey,
            mutation.operationType.name,
            mutation.baseStamp,
            mutation.payload.toString(),
            mutation.sequence,
            mutation.createdAt,
            mutation.status.name,
            mutation.retryCount.toLong(),
            mutation.errorMessage,
            mutation.serverEntity?.toString(),
        )
    }

    override suspend fun mutation(operationId: String): OfflineMutation? =
        queries.selectOutbox(operationId) { _, serverId, dataClass, entityKey, operationType, baseStamp, payloadJson, sequence, createdAt, status, retryCount, errorMessage, serverJson ->
            decode(serverId, dataClass, entityKey, operationType, baseStamp, payloadJson, sequence, createdAt, status, retryCount, errorMessage, serverJson, operationId)
        }.executeAsOneOrNull()

    override suspend fun mutations(serverId: String): List<OfflineMutation> =
        queries.selectOutboxOrdered(serverId) { operationId, serverIdValue, dataClass, entityKey, operationType, baseStamp, payloadJson, sequence, createdAt, status, retryCount, errorMessage, serverJson ->
            decode(serverIdValue, dataClass, entityKey, operationType, baseStamp, payloadJson, sequence, createdAt, status, retryCount, errorMessage, serverJson, operationId)
        }.executeAsList()

    override suspend fun pendingMutations(serverId: String): List<OfflineMutation> =
        queries.selectOutboxPending(serverId) { operationId, serverIdValue, dataClass, entityKey, operationType, baseStamp, payloadJson, sequence, createdAt, status, retryCount, errorMessage, serverJson ->
            decode(serverIdValue, dataClass, entityKey, operationType, baseStamp, payloadJson, sequence, createdAt, status, retryCount, errorMessage, serverJson, operationId)
        }.executeAsList()

    override suspend fun updatesStatus(
        operationId: String,
        status: OfflineMutationStatus,
        retryCount: Int,
        errorMessage: String?,
        serverEntity: JsonObject?,
    ) {
        queries.updateOutboxStatus(
            status = status.name,
            retry_count = retryCount.toLong(),
            error_message = errorMessage,
            server_json = serverEntity?.toString(),
            operation_id = operationId,
        )
    }

    override suspend fun updatePayload(
        operationId: String,
        payload: JsonObject,
        baseStamp: Long?,
        status: OfflineMutationStatus,
        errorMessage: String?,
    ) {
        queries.updateOutboxPayload(
            payload_json = payload.toString(),
            base_stamp = baseStamp,
            status = status.name,
            error_message = errorMessage,
            server_json = null,
            operation_id = operationId,
        )
    }

    override suspend fun deleteMutation(operationId: String) {
        queries.deleteOutbox(operationId)
    }

    override suspend fun nextSequence(serverId: String): Long =
        queries.nextOutboxSequence(serverId).executeAsOne()

    override suspend fun getMetadata(serverId: String, key: String): String? =
        queries.getMetadata(serverId, key).executeAsOneOrNull()

    override suspend fun putMetadata(serverId: String, key: String, value: String) {
        queries.putMetadata(serverId, key, value)
    }

    private fun decode(
        serverId: String,
        dataClass: String,
        entityKey: String?,
        operationType: String,
        baseStamp: Long?,
        payloadJson: String,
        sequence: Long,
        createdAt: Long,
        status: String,
        retryCount: Long,
        errorMessage: String?,
        serverJson: String?,
        operationId: String,
    ): OfflineMutation = OfflineMutation(
        operationId = operationId,
        serverId = serverId,
        dataClass = dataClass,
        entityKey = entityKey,
        operationType = OfflineOperationType.valueOf(operationType),
        baseStamp = baseStamp,
        payload = FourDJson.parseToJsonElement(payloadJson).jsonObject,
        sequence = sequence,
        createdAt = createdAt,
        status = OfflineMutationStatus.valueOf(status),
        retryCount = retryCount.toInt(),
        errorMessage = errorMessage,
        serverEntity = serverJson?.let { FourDJson.parseToJsonElement(it).jsonObject },
    )
}
