package io.github.miyako.fourd.orda

import io.github.miyako.fourd.core.FourDError

/** Result of a create/update operation. Stamps and server values stay on the entity. */
sealed interface SaveResult {
    val entity: FourDEntity

    data class Saved(override val entity: FourDEntity) : SaveResult

    data class Conflict(
        override val entity: FourDEntity,
        val serverEntity: FourDEntity? = null,
        val error: FourDError? = null,
    ) : SaveResult

    data class Rejected(
        override val entity: FourDEntity,
        val error: FourDError,
        val serverEntity: FourDEntity? = null,
    ) : SaveResult
}

sealed interface DeleteResult {
    data class Deleted(val key: String, val count: Int = 1) : DeleteResult
    data class Conflict(val error: FourDError? = null) : DeleteResult
    data class Rejected(val error: FourDError) : DeleteResult
}

sealed interface LockResult {
    data class Locked(val success: Boolean) : LockResult
    data class Failed(val error: FourDError) : LockResult
}

/** Parsed `__deferred` relation reference. */
data class DeferredReference(
    val uri: String,
    val isImage: Boolean = false,
    val key: String? = null,
    val raw: kotlinx.serialization.json.JsonObject? = null,
)

/** Opaque handle to a server-side entity set. */
data class FourDEntitySetHandle(
    val dataClass: String,
    val id: String,
    val uri: String,
)

/** Multipart-free upload result: a 4D upload ID for a blob/image attribute. */
data class FourDUpload(
    val id: String,
    val isImage: Boolean,
) {
    fun toAttributeValue(): kotlinx.serialization.json.JsonObject =
        kotlinx.serialization.json.JsonObject(
            mapOf("ID" to kotlinx.serialization.json.JsonPrimitive(id)),
        )
}
