package io.github.miyako.fourd.core

import kotlinx.serialization.json.JsonElement

/** A single structured error entry returned by 4D (generally from `__ERROR`). */
data class FourDErrorDetail(
    val message: String? = null,
    val componentSignature: String? = null,
    val errCode: Int? = null,
    val raw: JsonElement? = null,
)

/**
 * Structured 4D error model. No failure is reduced to a bare HTTP status:
 * the raw response stays available to the application.
 */
sealed interface FourDError {
    val message: String?

    data class Unauthorized(override val message: String? = null) : FourDError

    data class SessionLimitReached(override val message: String? = null) : FourDError

    data class PermissionDenied(override val message: String? = null) : FourDError

    data class NotFound(override val message: String? = null) : FourDError

    data class StampConflict(
        val serverEntity: JsonElement? = null,
        val details: List<FourDErrorDetail> = emptyList(),
    ) : FourDError {
        override val message: String
            get() = details.firstOrNull()?.message ?: "The entity stamp is no longer current"
    }

    data class Validation(
        val details: List<FourDErrorDetail>,
    ) : FourDError {
        override val message: String
            get() = details.firstOrNull()?.message ?: "The server rejected the values"
    }

    data class Server(
        val status: Int,
        val body: JsonElement? = null,
    ) : FourDError {
        override val message: String
            get() = "4D server error (HTTP $status)"
    }

    data class Transport(
        override val message: String,
        val cause: Throwable? = null,
    ) : FourDError

    data class Serialization(
        override val message: String,
        val cause: Throwable? = null,
    ) : FourDError

    data class Cancelled(override val message: String? = null) : FourDError

    data class InvalidRequest(override val message: String) : FourDError

    data class Unsupported(override val message: String) : FourDError
}

/** Thrown by SDK APIs that cannot express a failure as a result value. */
class FourDException(val error: FourDError) :
    Exception(error.message ?: error::class.simpleName, (error as? FourDError.Transport)?.cause) {
    fun toError(): FourDError = error
}

/** Converts any exception into the structured error model. */
fun Throwable.toFourDError(): FourDError = when (this) {
    is FourDException -> error
    else -> FourDError.Transport(message ?: this::class.simpleName ?: "Unknown error", this)
}

internal fun fourDRequire(condition: Boolean, message: () -> String) {
    if (!condition) throw FourDException(FourDError.InvalidRequest(message()))
}
