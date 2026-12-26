package io.github.miyako.fourd.session

import io.github.miyako.fourd.core.FourDError
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonObject

/** Explicit session states. `Expired` is kept separate from `Disconnected`. */
sealed interface SessionState {
    data object Disconnected : SessionState
    data object Guest : SessionState
    data class Authenticated(
        val username: String? = null,
        val info: JsonObject? = null,
    ) : SessionState

    data class Expired(val reason: String? = null) : SessionState
    data class Failed(val message: String? = null) : SessionState
}

sealed interface AuthenticationResult {
    data class Success(val state: SessionState) : AuthenticationResult
    data class Failure(val error: FourDError) : AuthenticationResult

    val isSuccess: Boolean get() = this is Success
}

interface FourDAuthentication {
    val state: StateFlow<SessionState>

    /** Opens/keeps a guest session. */
    suspend fun authenticateGuest(): AuthenticationResult

    /** Logs in (force-login or legacy, as configured). Credentials are never logged. */
    suspend fun login(username: String, password: String): AuthenticationResult

    /**
     * Restores persisted cookies/state where available. Returns true only when the
     * restored session is usable (validated if configured).
     */
    suspend fun restoreSession(): Boolean

    /** Ends the server session where possible, always clearing local auth state. */
    suspend fun logout(): AuthenticationResult

    /** Marks the current session expired after a 401, without discarding auth material. */
    suspend fun markExpired(reason: String? = null)
}
