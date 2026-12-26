package io.github.miyako.fourd.transport

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class TransportTest {
    @Test
    fun cookiesAreCapturedAndReplayedOnTheNextRequest() = runTest {
        val seenCookies = mutableListOf<String?>()
        val engine = MockEngine { request ->
            seenCookies += request.headers[HttpHeaders.Cookie]
            respond(
                content = """{"ok":true}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.SetCookie, "WASID=SESSION123; Path=/; HttpOnly"),
            )
        }
        val transport = KtorFourDTransport(HttpClient(engine))
        val first = transport.execute(FourDHttpRequest(FourDHttpMethod.GET, "https://example.test/rest/\$catalog"))
        assertEquals(200, first.status)
        val second = transport.execute(FourDHttpRequest(FourDHttpMethod.GET, "https://example.test/rest/Employee"))
        assertEquals(2, seenCookies.size)
        assertEquals(null, seenCookies[0])
        assertNotNull(seenCookies[1])
        assertTrue(seenCookies[1]!!.contains("WASID=SESSION123"))
        transport.close()
    }

    @Test
    fun cookiesAreNeverReplayedAcrossOrigins() = runTest {
        val seenCookies = mutableListOf<String?>()
        val engine = MockEngine { request ->
            seenCookies += request.headers[HttpHeaders.Cookie]
            respond(
                content = """{}""",
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.SetCookie, "WASID=SESSION123; Path=/"),
            )
        }
        val transport = KtorFourDTransport(HttpClient(engine))
        transport.execute(FourDHttpRequest(FourDHttpMethod.GET, "https://one.example/rest/\$catalog"))
        transport.execute(FourDHttpRequest(FourDHttpMethod.GET, "https://two.example/rest/\$catalog"))
        assertEquals(null, seenCookies[1])
        transport.close()
    }

    @Test
    fun delayedSetCookieExpiresImmediately() = runTest {
        var now = 1000L
        val engine = MockEngine {
            respond(
                content = "{}",
                headers = headersOf(HttpHeaders.SetCookie, "WASID=OLD; Max-Age=0; Path=/"),
            )
        }
        val transport = KtorFourDTransport(HttpClient(engine), clock = { now })
        transport.execute(FourDHttpRequest(FourDHttpMethod.GET, "https://example.test/rest/\$catalog"))
        val second = transport.execute(FourDHttpRequest(FourDHttpMethod.GET, "https://example.test/rest/x"))
        assertEquals(200, second.status)
        transport.close()
    }
}
