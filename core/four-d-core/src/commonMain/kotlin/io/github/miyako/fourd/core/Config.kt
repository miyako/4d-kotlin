package io.github.miyako.fourd.core

import io.github.miyako.fourd.core.AuthenticationMode.FORCE_LOGIN

enum class AuthenticationMode {
    /** Modern 4D force-login: `ds.authentify()` and a guest session. */
    FORCE_LOGIN,

    /** Deprecated `On REST Authentication` / `$directory/login` flow. */
    LEGACY,
}

data class LegacyHeaderNames(
    val username: String = "username",
    val password: String = "password",
)

data class AuthenticationConfig(
    val mode: AuthenticationMode = FORCE_LOGIN,
    val legacyHeaderNames: LegacyHeaderNames = LegacyHeaderNames(),
    /** Confirm an authenticated session with `$info` after a successful authentify call. */
    val verifyAfterLogin: Boolean = true,
    /** Optional application-defined verification path, relative to the REST root. */
    val verificationPath: String? = null,
)

data class FourDHttpConfig(
    val connectTimeoutMillis: Long = 15_000,
    val requestTimeoutMillis: Long = 60_000,
    val userAgent: String = "4d-kotlin/0.8.0",
    val followRedirects: Boolean = true,
)

data class FourDSessionConfig(
    val persistCookies: Boolean = true,
    val persistSessionState: Boolean = true,
    /** Namespace used to isolate persisted session material between applications. */
    val storageNamespace: String = "default",
    /** Validate a restored cookie through `$info` before reporting it as authenticated. */
    val validateOnRestore: Boolean = true,
    /** Allow restoring a session at all. Disable for applications requiring a fresh login. */
    val restoreSessionOnStart: Boolean = true,
)

data class FourDClientConfig(
    val baseUrl: String,
    val authentication: AuthenticationConfig = AuthenticationConfig(),
    val http: FourDHttpConfig = FourDHttpConfig(),
    val session: FourDSessionConfig = FourDSessionConfig(),
    val logLevel: FourDLogLevel = FourDLogLevel.NONE,
    val logger: FourDLogger = NoOpFourDLogger,
    val enableDiagnostics: Boolean = false,
    val allowInsecureHttp: Boolean = false,
)

class LegacyHeaderNamesBuilder {
    var username: String = "username"
    var password: String = "password"
    internal fun build() = LegacyHeaderNames(username, password)
}

class AuthenticationConfigBuilder {
    var mode: AuthenticationMode = FORCE_LOGIN
    var verifyAfterLogin: Boolean = true
    var verificationPath: String? = null
    private var legacy = LegacyHeaderNamesBuilder()

    fun forceLogin() { mode = FORCE_LOGIN }
    fun legacy() { mode = AuthenticationMode.LEGACY }
    fun legacyHeaders(block: LegacyHeaderNamesBuilder.() -> Unit) {
        legacy = LegacyHeaderNamesBuilder().apply(block)
    }
    fun verifyAfterLogin(enabled: Boolean) { verifyAfterLogin = enabled }
    fun verificationPath(path: String?) { verificationPath = path }
    internal fun build() = AuthenticationConfig(mode, legacy.build(), verifyAfterLogin, verificationPath)
}

class FourDHttpConfigBuilder {
    var connectTimeoutMillis: Long = 15_000
    var requestTimeoutMillis: Long = 60_000
    var userAgent: String = "4d-kotlin/0.8.0"
    var followRedirects: Boolean = true
    internal fun build() = FourDHttpConfig(connectTimeoutMillis, requestTimeoutMillis, userAgent, followRedirects)
}

class FourDSessionConfigBuilder {
    var persistCookies: Boolean = true
    var persistSessionState: Boolean = true
    var storageNamespace: String = "default"
    var validateOnRestore: Boolean = true
    var restoreSessionOnStart: Boolean = true
    internal fun build() = FourDSessionConfig(
        persistCookies, persistSessionState, storageNamespace, validateOnRestore, restoreSessionOnStart,
    )
}

/** DSL used as `FourDClient.create { baseUrl = "..." ; authentication { forceLogin() } }`. */
class FourDClientConfigBuilder {
    var baseUrl: String = ""
    var logLevel: FourDLogLevel = FourDLogLevel.NONE
    var logger: FourDLogger = NoOpFourDLogger
    var enableDiagnostics: Boolean = false
    var allowInsecureHttp: Boolean = false
    private var authentication = AuthenticationConfigBuilder()
    private var http = FourDHttpConfigBuilder()
    private var session = FourDSessionConfigBuilder()

    fun authentication(block: AuthenticationConfigBuilder.() -> Unit) {
        authentication = AuthenticationConfigBuilder().apply(block)
    }

    fun http(block: FourDHttpConfigBuilder.() -> Unit) {
        http = FourDHttpConfigBuilder().apply(block)
    }

    fun session(block: FourDSessionConfigBuilder.() -> Unit) {
        session = FourDSessionConfigBuilder().apply(block)
    }

    fun build(): FourDClientConfig {
        val normalized = baseUrl.trim().trimEnd('/')
        fourDRequire(normalized.isNotEmpty()) { "baseUrl must not be empty" }
        val isHttps = normalized.startsWith("https://", ignoreCase = true)
        fourDRequire(isHttps || allowInsecureHttp) {
            "HTTPS is required. Set allowInsecureHttp = true explicitly for local development."
        }
        return FourDClientConfig(
            baseUrl = normalized,
            authentication = authentication.build(),
            http = http.build(),
            session = session.build(),
            logLevel = logLevel,
            logger = logger,
            enableDiagnostics = enableDiagnostics,
            allowInsecureHttp = allowInsecureHttp,
        )
    }
}
