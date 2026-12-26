package io.github.miyako.fourd.transport

import io.github.miyako.fourd.core.FourDClientConfig
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.core.FourDHttpConfig
import io.ktor.client.HttpClient

enum class FourDHttpMethod {
    GET, POST, PUT, PATCH, DELETE, HEAD, OPTIONS
}

data class FourDHttpRequest(
    val method: FourDHttpMethod,
    val url: String,
    val headers: Map<String, List<String>> = emptyMap(),
    val body: ByteArray? = null,
    val contentType: String? = null,
) {
    fun header(name: String): List<String> =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value.orEmpty()
}

class FourDHttpResponse(
    val status: Int,
    val headers: Map<String, List<String>>,
    val body: ByteArray,
    val url: String,
    val elapsedMillis: Long,
) {
    val isSuccessful: Boolean get() = status in 200..299

    fun header(name: String): List<String> =
        headers.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value.orEmpty()

    fun firstHeader(name: String): String? = header(name).firstOrNull()

    fun bodyText(): String = body.decodeToString()

    fun bodyStringOrNull(): String? = if (body.isEmpty()) null else body.decodeToString()
}

/** The single HTTP boundary used by the SDK. Swappable for tests and custom engines. */
interface FourDHttpTransport {
    suspend fun execute(request: FourDHttpRequest): FourDHttpResponse
    fun close()
}

/** Engine factory supplied by each platform (CIO, Darwin, OkHttp). */
expect fun createPlatformHttpClient(config: FourDHttpConfig = FourDHttpConfig()): HttpClient

/**
 * Convenience factory with platform defaults. Pass an explicit transport to
 * [io.github.miyako.fourd.orda.FourDClient.create] to override the engine.
 */
fun defaultFourDTransport(config: FourDClientConfig): KtorFourDTransport =
    KtorFourDTransport(
        httpClient = createPlatformHttpClient(config.http),
        cookieStore = InMemoryCookieStore(),
    )

/** A transport backed by a deliberately supplied function, useful for testing. */
class DelegateFourDTransport(
    private val handler: suspend (FourDHttpRequest) -> FourDHttpResponse,
) : FourDHttpTransport {
    override suspend fun execute(request: FourDHttpRequest): FourDHttpResponse = try {
        handler(request)
    } catch (e: FourDException) {
        throw e
    } catch (t: Throwable) {
        throw FourDException(FourDError.Transport(t.message ?: "Transport failure", t))
    }

    override fun close() = Unit
}
