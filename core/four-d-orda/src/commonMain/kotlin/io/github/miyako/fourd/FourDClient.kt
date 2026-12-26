package io.github.miyako.fourd

import io.github.miyako.fourd.core.FourDCapabilityRegistry
import io.github.miyako.fourd.core.FourDClientConfig
import io.github.miyako.fourd.core.FourDClientConfigBuilder
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.core.FourDSecureStorage
import io.github.miyako.fourd.core.FourDContext
import io.github.miyako.fourd.orda.DefaultFourDDataStore
import io.github.miyako.fourd.orda.FourDDataClass
import io.github.miyako.fourd.orda.FourDDataStore
import io.github.miyako.fourd.platform.security.createPlatformSecureStorage
import io.github.miyako.fourd.rest.FourDRawRest
import io.github.miyako.fourd.rest.FourDRestCapabilities
import io.github.miyako.fourd.rest.FourDRestUri
import io.github.miyako.fourd.rest.createFourDRawRest
import io.github.miyako.fourd.session.AuthenticationResult
import io.github.miyako.fourd.session.FourDAuthentication
import io.github.miyako.fourd.session.ForceLoginAuthentication
import io.github.miyako.fourd.session.LegacyAuthentication
import io.github.miyako.fourd.session.PersistentFourDCookieStore
import io.github.miyako.fourd.session.SessionPersistence
import io.github.miyako.fourd.session.SessionState
import io.github.miyako.fourd.transport.FourDCookieStore
import io.github.miyako.fourd.transport.FourDHttpTransport
import io.github.miyako.fourd.transport.InMemoryCookieStore
import io.github.miyako.fourd.transport.KtorFourDTransport
import io.github.miyako.fourd.transport.createPlatformHttpClient
import kotlinx.coroutines.flow.StateFlow
import kotlinx.datetime.Clock

/**
 * The root object owned by an application. It composes configuration, HTTP transport,
 * cookies, authentication, raw REST, and the high-level ORDA data store.
 *
 * Create one client per 4D server. Call [close] when the client is no longer needed.
 */
class FourDClient internal constructor(
    val config: FourDClientConfig,
    val transport: FourDHttpTransport,
    val raw: FourDRawRest,
    val auth: FourDAuthentication,
    val dataStore: FourDDataStore,
    val context: FourDContext,
    private val ownedTransport: Boolean,
) {
    val capabilities: FourDCapabilityRegistry get() = dataStore.capabilities
    val session: StateFlow<SessionState> get() = auth.state

    /** Accessor so `client.dataClasses("Employees")` and `client.dataClass("Employees")` both work. */
    val dataClasses: FourDDataClassesAccessor = FourDDataClassesAccessor(dataStore)

    fun dataClass(name: String): FourDDataClass = dataStore.dataClass(name)

    suspend fun catalog(refresh: Boolean = false) = dataStore.catalog(refresh)

    suspend fun login(username: String, password: String): AuthenticationResult =
        auth.login(username, password)

    suspend fun authenticateGuest(): AuthenticationResult = auth.authenticateGuest()

    /**
     * Restores persisted session material. Call from application startup before issuing
     * authenticated requests; returns true only for a usable session.
     */
    suspend fun restoreSession(): Boolean = auth.restoreSession()

    suspend fun logout(): AuthenticationResult = auth.logout()

    suspend fun markExpired(reason: String? = null) = auth.markExpired(reason)

    fun close() {
        if (ownedTransport) transport.close()
    }

    companion object
}

class FourDDataClassesAccessor(private val store: FourDDataStore) {
    operator fun invoke(name: String): FourDDataClass = store.dataClass(name)
    fun dataClass(name: String): FourDDataClass = store.dataClass(name)
    suspend fun names(): List<String> = store.dataClassNames()
}

/**
 * Factory for platform-default clients. Explicit [transport], [storage], and [cookieStore]
 * overrides are intended for tests, Koin/DI graphs, and custom engines.
 */
fun FourDClient.Companion.create(
    config: FourDClientConfig,
    transport: FourDHttpTransport? = null,
    storage: FourDSecureStorage = createPlatformSecureStorage(config.session.storageNamespace),
    cookieStore: FourDCookieStore? = null,
    context: FourDContext = FourDContext(),
    clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
): FourDClient {
    validateConfig(config)
    val effectiveCookieStore = cookieStore ?: if (config.session.persistCookies) {
        PersistentFourDCookieStore(storage, config.session.storageNamespace)
    } else {
        InMemoryCookieStore()
    }
    val ownsTransport = transport == null
    val effectiveTransport = transport ?: KtorFourDTransport(
        httpClient = createPlatformHttpClient(config.http),
        cookieStore = effectiveCookieStore,
        clock = clock,
    )
    val raw = createFourDRawRest(
        uri = FourDRestUri(config.baseUrl),
        transport = effectiveTransport,
        defaultHeaders = mapOf(
            "Accept" to "application/json",
            "User-Agent" to config.http.userAgent,
        ),
        logger = config.logger,
    )
    val persistence = SessionPersistence(
        storage = storage,
        namespace = config.session.storageNamespace,
        enabled = config.session.persistSessionState,
    )
    val authentication: FourDAuthentication = when (config.authentication.mode) {
        io.github.miyako.fourd.core.AuthenticationMode.FORCE_LOGIN ->
            ForceLoginAuthentication(
                rest = raw,
                authConfig = config.authentication,
                sessionConfig = config.session,
                cookieStore = effectiveCookieStore,
                persistence = persistence,
            )
        io.github.miyako.fourd.core.AuthenticationMode.LEGACY ->
            LegacyAuthentication(
                rest = raw,
                authConfig = config.authentication,
                sessionConfig = config.session,
                cookieStore = effectiveCookieStore,
                persistence = persistence,
            )
    }
    val store = DefaultFourDDataStore(
        raw = raw,
        capabilities = FourDRestCapabilities.registry(),
        onUnauthorized = { reason -> authentication.markExpired(reason) },
    )
    return FourDClient(
        config = config,
        transport = effectiveTransport,
        raw = raw,
        auth = authentication,
        dataStore = store,
        context = context,
        ownedTransport = ownsTransport,
    )
}

fun FourDClient.Companion.create(
    block: FourDClientConfigBuilder.() -> Unit,
): FourDClient = create(FourDClientConfigBuilder().apply(block).build())

private fun validateConfig(config: FourDClientConfig) {
    val normalized = config.baseUrl.trim().trimEnd('/')
    if (normalized.isEmpty()) {
        throw FourDException(FourDError.InvalidRequest("baseUrl must not be empty"))
    }
    val isHttps = normalized.startsWith("https://", ignoreCase = true)
    if (!isHttps && !config.allowInsecureHttp) {
        throw FourDException(
            FourDError.InvalidRequest(
                "HTTPS is required. Set allowInsecureHttp = true explicitly for local development.",
            ),
        )
    }
}
