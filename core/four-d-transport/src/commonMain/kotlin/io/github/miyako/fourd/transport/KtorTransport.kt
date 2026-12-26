package io.github.miyako.fourd.transport

import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.Clock

/**
 * The default Ktor-backed transport. It owns the cookie lifecycle explicitly:
 * cookies are filtered by origin, path, domain, expiry and security attributes and
 * are replayed per request. It deliberately does not also install Ktor's separate
 * HttpCookies plugin, which would create a second conflicting lifecycle.
 */
class KtorFourDTransport(
    private val httpClient: HttpClient,
    private val cookieStore: FourDCookieStore = InMemoryCookieStore(),
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) : FourDHttpTransport {
    private val cookieJar = CookieJar(cookieStore, clock)

    override suspend fun execute(request: FourDHttpRequest): FourDHttpResponse {
        val started = clock()
        return try {
            val cookie = cookieJar.cookieHeader(request.url)
            val response = httpClient.request(request.url) {
                method = HttpMethod.parse(request.method.name)
                request.headers.forEach { (name, values) ->
                    values.forEach { value -> header(name, value) }
                }
                request.contentType?.let { header(HttpHeaders.ContentType, it) }
                if (cookie != null) header(HttpHeaders.Cookie, cookie)
                if (request.body != null) setBody(request.body)
            }
            val bytes = response.body<ByteArray>()
            val headers = response.headers.entries().associate { it.key to it.value.toList() }
            cookieJar.storeFromResponse(
                request.url,
                headers.entries
                    .filter { it.key.equals(HttpHeaders.SetCookie, ignoreCase = true) }
                    .flatMap { it.value },
            )
            FourDHttpResponse(
                status = response.status.value,
                headers = headers,
                body = bytes,
                url = request.url,
                elapsedMillis = (clock() - started).coerceAtLeast(0),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: FourDException) {
            throw e
        } catch (t: Throwable) {
            throw FourDException(FourDError.Transport(t.message ?: "Network request failed", t))
        }
    }

    override fun close() {
        httpClient.close()
    }
}
