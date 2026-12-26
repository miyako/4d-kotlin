package io.github.miyako.fourd.session

import io.github.miyako.fourd.core.AuthenticationConfig
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDErrorDetail
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.core.FourDSessionConfig
import io.github.miyako.fourd.core.FourDMetadata
import io.github.miyako.fourd.core.FourDJson
import io.github.miyako.fourd.rest.FourDRawRest
import io.github.miyako.fourd.rest.FourDRestResponse
import io.github.miyako.fourd.transport.FourDCookieStore
import io.github.miyako.fourd.transport.originOf
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Shared session state machine. Guest creation, login, restore, expiry and logout are
 * single-flight through one mutex, so concurrent requests never create racing guest
 * sessions.
 */
abstract class BaseFourDAuthentication(
    protected val rest: FourDRawRest,
    protected val authConfig: AuthenticationConfig,
    protected val sessionConfig: FourDSessionConfig,
    protected val cookieStore: FourDCookieStore,
    protected val persistence: SessionPersistence,
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : FourDAuthentication {
    private val mutex = Mutex()
    private val _state = MutableStateFlow<SessionState>(
        if (sessionConfig.restoreSessionOnStart) SessionState.Disconnected else SessionState.Disconnected,
    )
    override val state: StateFlow<SessionState> = _state.asStateFlow()

    protected val origin: String get() = originOf(rest.uri.restRoot)

    override suspend fun authenticateGuest(): AuthenticationResult = mutex.withLock {
        ensureGuestLocked()
    }

    override suspend fun login(username: String, password: String): AuthenticationResult {
        if (username.isBlank()) {
            return AuthenticationResult.Failure(FourDError.Validation(
                listOf(FourDErrorDetail(message = "Username must not be blank")),
            ))
        }
        return mutex.withLock {
            val current = _state.value
            if (current is SessionState.Authenticated) {
                return@withLock AuthenticationResult.Success(current)
            }
            val guest = ensureGuestLocked()
            if (guest is AuthenticationResult.Failure) return@withLock guest

            val outcome = try {
                performLogin(username, password)
            } catch (e: FourDException) {
                return@withLock fail(e.error)
            } catch (t: Throwable) {
                return@withLock fail(FourDError.Transport(t.message ?: "Login failed", t))
            }
            if (!outcome.success) {
                return@withLock fail(outcome.error ?: FourDError.Unauthorized("4D rejected the credentials"))
            }

            val info: Any? = if (authConfig.verifyAfterLogin) {
                try {
                    verifySessionLocked(outcome.info)
                } catch (e: FourDException) {
                    return@withLock fail(e.error)
                } catch (t: Throwable) {
                    return@withLock fail(FourDError.Transport(t.message ?: "Session verification failed", t))
                }
            } else {
                outcome.info
            }

            if (info === VERIFICATION_FAILED) {
                return@withLock fail(FourDError.Unauthorized("The restored session is not authenticated"))
            }
            val authenticated = SessionState.Authenticated(username = username, info = info as? JsonObject)
            _state.value = authenticated
            persistence.save(authenticated)
            AuthenticationResult.Success(authenticated)
        }
    }

    override suspend fun restoreSession(): Boolean = mutex.withLock {
        val current = _state.value
        if (current is SessionState.Authenticated) return@withLock true
        if (!sessionConfig.restoreSessionOnStart) return@withLock false
        val cookies = try {
            cookieStore.load(origin)
        } catch (_: Throwable) {
            emptyList()
        }
        if (cookies.isEmpty()) {
            _state.value = SessionState.Disconnected
            return@withLock false
        }
        val persisted = try {
            persistence.load()
        } catch (_: Throwable) {
            null
        }
        if (sessionConfig.validateOnRestore) {
            val info = try {
                verifySessionLocked(persisted?.takeIf { it is SessionState.Authenticated }?.let { (it as SessionState.Authenticated).info })
            } catch (_: Throwable) {
                VERIFICATION_FAILED
            }
            if (info === VERIFICATION_FAILED) {
                cookieStore.clear(origin)
                persistence.clear()
                _state.value = SessionState.Disconnected
                return@withLock false
            }
            val restored = when (persisted) {
                is SessionState.Authenticated -> persisted.copy(info = (info as? JsonObject) ?: persisted.info)
                else -> SessionState.Authenticated(info = info as? JsonObject)
            }
            _state.value = restored
            persistence.save(restored)
            return@withLock true
        }
        if (persisted == null) {
            _state.value = SessionState.Guest
            return@withLock true
        }
        _state.value = persisted
        true
    }

    override suspend fun logout(): AuthenticationResult = mutex.withLock {
        try {
            rest.post("\$directory/logout").requireSuccess()
        } catch (_: Throwable) {
            // The server session may already be gone; local logout is unconditional.
        }
        cookieStore.clear(origin)
        persistence.clear()
        _state.value = SessionState.Disconnected
        AuthenticationResult.Success(SessionState.Disconnected)
    }

    override suspend fun markExpired(reason: String?) {
        mutex.withLock {
            if (_state.value is SessionState.Authenticated || _state.value is SessionState.Guest) {
                // Auth material is intentionally retained so the application can decide
                // whether to retry, re-login, or clear it.
                persistence.clear()
                _state.value = SessionState.Expired(reason)
            }
        }
    }

    private suspend fun ensureGuestLocked(): AuthenticationResult {
        when (val current = _state.value) {
            is SessionState.Authenticated -> return AuthenticationResult.Success(current)
            SessionState.Guest -> return AuthenticationResult.Success(SessionState.Guest)
            else -> Unit
        }
        return try {
            var response = rest.get("\$catalog")
            if (response.status == 401) {
                // An expired cookie can block the creation of a guest session.
                cookieStore.clear(origin)
                response = rest.get("\$catalog")
            }
            response.requireSuccess()
            _state.value = SessionState.Guest
            persistence.save(SessionState.Guest)
            AuthenticationResult.Success(SessionState.Guest)
        } catch (e: FourDException) {
            fail(e.error)
        } catch (t: Throwable) {
            fail(FourDError.Transport(t.message ?: "Unable to open a guest session", t))
        }
    }

    private suspend fun fail(error: FourDError): AuthenticationResult {
        persistence.clear()
        _state.value = SessionState.Failed(error.message)
        return AuthenticationResult.Failure(error)
    }

    /** Runs a verification request. Returns parsed result or [VERIFICATION_FAILED]. */
    private suspend fun verifySessionLocked(hint: JsonElement?): Any? {
        val path = authConfig.verificationPath ?: "\$info"
        val response = rest.get(path)
        if (!response.isSuccessful) return VERIFICATION_FAILED
        val obj = response.jsonObject ?: return null
        val result = obj["result"]
        if (result is JsonPrimitive && result.booleanOrNull == false) return VERIFICATION_FAILED
        if (result == JsonNull) return VERIFICATION_FAILED
        return result ?: obj
    }

    protected abstract suspend fun performLogin(
        username: String,
        password: String,
    ): LoginOutcome

    protected data class LoginOutcome(
        val success: Boolean,
        val info: JsonElement? = null,
        val error: FourDError? = null,
    )

    protected companion object {
        val VERIFICATION_FAILED: Any = object {
            override fun toString(): String = "VERIFICATION_FAILED"
        }
    }
}

/** 4D force-login: guest session, then `ds.authentify()` through `$catalog/authentify`. */
class ForceLoginAuthentication(
    rest: FourDRawRest,
    authConfig: AuthenticationConfig,
    sessionConfig: FourDSessionConfig,
    cookieStore: FourDCookieStore,
    persistence: SessionPersistence,
    private val payloadBuilder: (String, String) -> JsonElement = ::defaultForceLoginPayload,
) : BaseFourDAuthentication(rest, authConfig, sessionConfig, cookieStore, persistence) {

    override suspend fun performLogin(username: String, password: String): LoginOutcome {
        val response = rest.post(
            path = "\$catalog/authentify",
            body = payloadBuilder(username, password),
        )
        if (!response.isSuccessful) {
            return LoginOutcome(false, error = response.error ?: FourDError.Unauthorized())
        }
        val obj = response.json as? JsonObject
        val result: JsonElement? = obj?.get("result")
        val failed = when (result) {
            null -> false
            JsonNull -> true
            is JsonPrimitive -> result.booleanOrNull == false || result.content.isBlank()
            else -> false
        }
        val successFlag = obj?.get(FourDMetadata.STATUS)?.let { status ->
            (status as? JsonObject)?.get("success")?.let { (it as? JsonPrimitive)?.booleanOrNull }
        }
        if (failed || successFlag == false) {
            return LoginOutcome(false, error = response.error ?: FourDError.Unauthorized("4D rejected the credentials"))
        }
        return LoginOutcome(true, info = result)
    }
}

fun defaultForceLoginPayload(username: String, password: String): JsonElement = JsonArray(
    listOf(
        JsonObject(
            mapOf(
                "name" to JsonPrimitive(username),
                "password" to JsonPrimitive(password),
            ),
        ),
    ),
)

/**
 * Legacy `$directory/login` flow. Credentials go in configurable headers, matching
 * the deprecated On REST Authentication contract. This mode is not verified on
 * every server version; see compatibility/4d-rest.yaml.
 */
class LegacyAuthentication(
    rest: FourDRawRest,
    authConfig: AuthenticationConfig,
    sessionConfig: FourDSessionConfig,
    cookieStore: FourDCookieStore,
    persistence: SessionPersistence,
) : BaseFourDAuthentication(rest, authConfig, sessionConfig, cookieStore, persistence) {

    override suspend fun performLogin(username: String, password: String): LoginOutcome {
        val headers = mapOf(
            authConfig.legacyHeaderNames.username to username,
            authConfig.legacyHeaderNames.password to password,
        )
        val response = rest.post(
            path = "\$directory/login",
            body = null,
            headers = headers,
        )
        if (!response.isSuccessful) {
            return LoginOutcome(false, error = response.error ?: FourDError.Unauthorized())
        }
        return LoginOutcome(true)
    }
}
