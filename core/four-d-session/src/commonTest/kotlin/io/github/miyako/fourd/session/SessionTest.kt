package io.github.miyako.fourd.session

import io.github.miyako.fourd.core.AuthenticationConfig
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDSessionConfig
import io.github.miyako.fourd.core.InMemorySecureStorage
import io.github.miyako.fourd.rest.FourDRestUri
import io.github.miyako.fourd.rest.createFourDRawRest
import io.github.miyako.fourd.transport.DelegateFourDTransport
import io.github.miyako.fourd.transport.FourDHttpMethod
import io.github.miyako.fourd.transport.FourDHttpResponse
import io.github.miyako.fourd.transport.InMemoryCookieStore
import io.github.miyako.fourd.transport.StoredCookie
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SessionTest {
    private fun response(body: String, status: Int = 200) = FourDHttpResponse(
        status = status,
        headers = emptyMap(),
        body = body.encodeToByteArray(),
        url = "https://example.test/rest",
        elapsedMillis = 1,
    )

    private fun auth(
        config: FourDSessionConfig = FourDSessionConfig(persistCookies = false, persistSessionState = false),
        authConfig: AuthenticationConfig = AuthenticationConfig(verifyAfterLogin = false),
        handler: suspend (String, String) -> FourDHttpResponse,
    ): ForceLoginAuthentication {
        val transport = DelegateFourDTransport { request ->
            handler(request.method.name, request.url)
        }
        val raw = createFourDRawRest(FourDRestUri("https://example.test"), transport)
        return ForceLoginAuthentication(
            rest = raw,
            authConfig = authConfig,
            sessionConfig = config,
            cookieStore = InMemoryCookieStore(),
            persistence = SessionPersistence(InMemorySecureStorage(), "test", config.persistSessionState),
        )
    }

    @Test
    fun loginOpensGuestThenAuthenticates() = runTest {
        val calls = mutableListOf<String>()
        val authentication = auth { method, url ->
            calls += "$method $url"
            when {
                url.endsWith("/\$catalog") -> response("""{"dataClasses":[]}""")
                url.endsWith("/\$catalog/authentify") -> response("""{"result":true}""")
                else -> response("""{}""")
            }
        }
        val result = authentication.login("john", "secret")
        assertTrue(result.isSuccess)
        val state = authentication.state.value
        assertTrue(state is SessionState.Authenticated)
        assertEquals("john", (state as SessionState.Authenticated).username)
        assertEquals(2, calls.size)
        assertTrue(calls[0].endsWith("/\$catalog"))
        assertTrue(calls[1].endsWith("/\$catalog/authentify"))
    }

    @Test
    fun rejectedCredentialsEnterFailedState() = runTest {
        val authentication = auth { _, url ->
            when {
                url.endsWith("/\$catalog") -> response("""{"dataClasses":[]}""")
                else -> response("""{"result":false}""")
            }
        }
        val result = authentication.login("john", "wrong")
        assertFalse(result.isSuccess)
        assertTrue(result is AuthenticationResult.Failure)
        assertTrue(result.error is FourDError.Unauthorized)
        assertTrue(authentication.state.value is SessionState.Failed)
    }

    @Test
    fun markExpiredKeepsStateSeparate() = runTest {
        val authentication = auth { _, url ->
            if (url.endsWith("/\$catalog")) response("""{"dataClasses":[]}""") else response("""{"result":true}""")
        }
        authentication.login("john", "secret")
        authentication.markExpired("HTTP 401")
        val state = authentication.state.value
        assertTrue(state is SessionState.Expired)
        assertEquals("HTTP 401", (state as SessionState.Expired).reason)
    }

    @Test
    fun restoreUsesPersistedCookieAndStateWhenValidationIsDisabled() = runTest {
        val cookieStore = InMemoryCookieStore()
        val storage = InMemorySecureStorage()
        cookieStore.save(
            "https://example.test",
            listOf(StoredCookie("WASID", "session", "example.test", "/")),
        )
        val persistence = SessionPersistence(storage, "test", enabled = true)
        persistence.save(SessionState.Authenticated("john"))
        val transport = DelegateFourDTransport { _ ->
            error("restore with validation disabled must not call the server")
        }
        val raw = createFourDRawRest(FourDRestUri("https://example.test"), transport)
        val authentication = ForceLoginAuthentication(
            rest = raw,
            authConfig = AuthenticationConfig(verifyAfterLogin = false),
            sessionConfig = FourDSessionConfig(validateOnRestore = false),
            cookieStore = cookieStore,
            persistence = persistence,
        )
        assertTrue(authentication.restoreSession())
        assertTrue(authentication.state.value is SessionState.Authenticated)
    }

    @Test
    fun restoreWithoutCookiesStaysDisconnected() = runTest {
        val transport = DelegateFourDTransport { _ -> error("no request expected") }
        val raw = createFourDRawRest(FourDRestUri("https://example.test"), transport)
        val authentication = ForceLoginAuthentication(
            rest = raw,
            authConfig = AuthenticationConfig(verifyAfterLogin = false),
            sessionConfig = FourDSessionConfig(),
            cookieStore = InMemoryCookieStore(),
            persistence = SessionPersistence(InMemorySecureStorage(), "test", true),
        )
        assertFalse(authentication.restoreSession())
        assertTrue(authentication.state.value is SessionState.Disconnected)
    }
}
