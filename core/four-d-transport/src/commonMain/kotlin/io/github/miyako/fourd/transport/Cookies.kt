package io.github.miyako.fourd.transport

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant

/** A cookie exactly as it will be persisted and replayed. */
@Serializable
data class StoredCookie(
    val name: String,
    val value: String,
    val domain: String,
    val path: String = "/",
    val expiresAtEpochMillis: Long? = null,
    val secure: Boolean = false,
    val httpOnly: Boolean = false,
    val sameSite: String? = null,
    val hostOnly: Boolean = true,
)

/** Cookie persistence is isolated per server origin. */
interface FourDCookieStore {
    suspend fun load(origin: String): List<StoredCookie>
    suspend fun save(origin: String, cookies: List<StoredCookie>)
    suspend fun clear(origin: String)
}

class InMemoryCookieStore : FourDCookieStore {
    private val mutex = Mutex()
    private val jars = mutableMapOf<String, MutableList<StoredCookie>>()

    override suspend fun load(origin: String): List<StoredCookie> = mutex.withLock {
        jars[origin]?.toList() ?: emptyList()
    }

    override suspend fun save(origin: String, cookies: List<StoredCookie>) = mutex.withLock {
        jars[origin] = cookies.toMutableList()
    }

    override suspend fun clear(origin: String) {
        mutex.withLock { jars.remove(origin) }
    }
}

data class ParsedUrl(
    val scheme: String,
    val host: String,
    val port: Int,
    val path: String,
) {
    val origin: String
        get() {
            val defaultPort = if (scheme == "https") 443 else if (scheme == "http") 80 else -1
            return if (port == defaultPort) "$scheme://$host" else "$scheme://$host:$port"
        }
}

fun parseUrl(url: String): ParsedUrl {
    val schemeEnd = url.indexOf("://")
    if (schemeEnd <= 0) {
        throw IllegalArgumentException("Invalid URL: $url")
    }
    val scheme = url.substring(0, schemeEnd).lowercase()
    val rest = url.substring(schemeEnd + 3)
    val slash = rest.indexOf('/')
    val authority = if (slash >= 0) rest.substring(0, slash) else rest
    val pathWithQuery = if (slash >= 0) rest.substring(slash) else "/"
    val path = pathWithQuery.substringBefore('?').substringBefore('#').ifEmpty { "/" }

    val at = authority.lastIndexOf('@')
    val hostPort = if (at >= 0) authority.substring(at + 1) else authority
    val host: String
    val port: Int
    if (hostPort.startsWith("[")) {
        val end = hostPort.indexOf(']')
        host = hostPort.substring(0, end + 1).lowercase()
        val portPart = if (end + 1 < hostPort.length && hostPort[end + 1] == ':') hostPort.substring(end + 2) else ""
        port = portPart.toIntOrNull() ?: if (scheme == "https") 443 else 80
    } else {
        val colon = hostPort.lastIndexOf(':')
        if (colon >= 0) {
            host = hostPort.substring(0, colon).lowercase()
            port = hostPort.substring(colon + 1).toIntOrNull() ?: if (scheme == "https") 443 else 80
        } else {
            host = hostPort.lowercase()
            port = if (scheme == "https") 443 else 80
        }
    }
    return ParsedUrl(scheme, host, port, path)
}

fun originOf(url: String): String = parseUrl(url).origin

object CookiePolicy {
    fun matches(cookie: StoredCookie, url: String, nowMillis: Long): Boolean {
        val parsed = parseUrl(url)
        if (cookie.expiresAtEpochMillis != null && cookie.expiresAtEpochMillis <= nowMillis) return false
        if (cookie.secure && parsed.scheme != "https") return false
        val host = parsed.host
        val domainMatches = if (cookie.hostOnly) {
            host == cookie.domain.lowercase()
        } else {
            host == cookie.domain.lowercase() || host.endsWith("." + cookie.domain.lowercase())
        }
        if (!domainMatches) return false
        val path = parsed.path.ifEmpty { "/" }
        return path == cookie.path || path.startsWith(cookie.path.trimEnd('/') + "/") || cookie.path == "/"
    }

    fun defaultPath(requestPath: String): String {
        if (requestPath.isEmpty() || requestPath == "/") return "/"
        val lastSlash = requestPath.lastIndexOf('/')
        return if (lastSlash <= 0) "/" else requestPath.substring(0, lastSlash)
    }

    fun domainMatchesHost(domain: String, host: String): Boolean {
        val d = domain.lowercase().trimStart('.')
        val h = host.lowercase()
        return h == d || h.endsWith(".$d")
    }
}

object SetCookieParser {
    /** Parses one Set-Cookie header value into a stored cookie for [requestUrl]. */
    fun parse(header: String, requestUrl: String, nowMillis: Long): StoredCookie? {
        val parsedUrl = parseUrl(requestUrl)
        val parts = header.split(';')
        if (parts.isEmpty()) return null
        val nameValue = parts[0]
        val equals = nameValue.indexOf('=')
        if (equals <= 0) return null
        val name = nameValue.substring(0, equals).trim()
        val value = nameValue.substring(equals + 1).trim()
        var domain = parsedUrl.host
        var hostOnly = true
        var path = CookiePolicy.defaultPath(parsedUrl.path)
        var expires: Long? = null
        var maxAge: Long? = null
        var secure = false
        var httpOnly = false
        var sameSite: String? = null

        for (rawAttribute in parts.drop(1)) {
            val attribute = rawAttribute.trim()
            if (attribute.isEmpty()) continue
            val attrEquals = attribute.indexOf('=')
            val key = (if (attrEquals >= 0) attribute.substring(0, attrEquals) else attribute).trim().lowercase()
            val attrValue = if (attrEquals >= 0) attribute.substring(attrEquals + 1).trim() else ""
            when (key) {
                "domain" -> {
                    val candidate = attrValue.trimStart('.').lowercase()
                    if (candidate.isNotEmpty() && CookiePolicy.domainMatchesHost(candidate, parsedUrl.host)) {
                        domain = candidate
                        hostOnly = false
                    } else if (candidate.isNotEmpty()) {
                        return null
                    }
                }
                "path" -> if (attrValue.startsWith("/")) path = attrValue
                "expires" -> expires = parseHttpDate(attrValue)
                "max-age" -> maxAge = attrValue.toLongOrNull()
                "secure" -> secure = true
                "httponly" -> httpOnly = true
                "samesite" -> sameSite = attrValue.ifEmpty { null }
            }
        }
        val effectiveExpiry = when {
            maxAge != null -> if (maxAge <= 0) nowMillis - 1 else nowMillis + maxAge * 1000
            expires != null -> expires
            else -> null
        }
        return StoredCookie(
            name = name,
            value = value,
            domain = domain,
            path = path,
            expiresAtEpochMillis = effectiveExpiry,
            secure = secure,
            httpOnly = httpOnly,
            sameSite = sameSite,
            hostOnly = hostOnly,
        )
    }

    internal fun parseHttpDate(raw: String): Long? {
        val clean = raw.trim()
        // RFC 1123: Wed, 21 Oct 2015 07:28:00 GMT
        val rfc1123 = Regex("^[A-Za-z]{3},\\s+(\\d{1,2})\\s+([A-Za-z]{3})\\s+(\\d{4})\\s+(\\d{2}):(\\d{2}):(\\d{2})\\s+GMT$")
        val match = rfc1123.matchEntire(clean)
        if (match != null) {
            val day = match.groupValues[1].toInt()
            val month = monthNumber(match.groupValues[2]) ?: return null
            val year = match.groupValues[3].toInt()
            val hour = match.groupValues[4].toInt()
            val minute = match.groupValues[5].toInt()
            val second = match.groupValues[6].toInt()
            return runCatching {
                LocalDateTime(LocalDate(year, month, day), LocalTime(hour, minute, second))
                    .toInstant(TimeZone.UTC).toEpochMilliseconds()
            }.getOrNull()
        }
        // ISO fallback, useful for server variants and tests.
        return runCatching {
            kotlinx.datetime.Instant.parse(clean).toEpochMilliseconds()
        }.getOrNull()
    }

    private fun monthNumber(month: String): Int? = when (month.lowercase()) {
        "jan" -> 1; "feb" -> 2; "mar" -> 3; "apr" -> 4; "may" -> 5; "jun" -> 6
        "jul" -> 7; "aug" -> 8; "sep" -> 9; "oct" -> 10; "nov" -> 11; "dec" -> 12
        else -> null
    }
}

/** The one cookie lifecycle used by KtorFourDTransport. */
internal class CookieJar(
    private val store: FourDCookieStore,
    private val clock: () -> Long,
) {
    private val mutex = Mutex()

    suspend fun cookieHeader(url: String): String? {
        val origin = originOf(url)
        val now = clock()
        return store.load(origin)
            .filter { CookiePolicy.matches(it, url, now) }
            .joinToString("; ") { "${it.name}=${it.value}" }
            .ifEmpty { null }
    }

    suspend fun storeFromResponse(url: String, setCookieHeaders: List<String>) {
        if (setCookieHeaders.isEmpty()) return
        val origin = originOf(url)
        mutex.withLock {
            val now = clock()
            val current = store.load(origin).toMutableList()
            for (raw in setCookieHeaders) {
                val incoming = SetCookieParser.parse(raw, url, now) ?: continue
                current.removeAll {
                    it.name == incoming.name && it.domain == incoming.domain && it.path == incoming.path
                }
                val expired = incoming.expiresAtEpochMillis != null && incoming.expiresAtEpochMillis <= now
                if (!expired) current.add(incoming)
            }
            store.save(origin, current)
        }
    }
}
