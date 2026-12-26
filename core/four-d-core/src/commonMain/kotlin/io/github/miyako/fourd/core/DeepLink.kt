package io.github.miyako.fourd.core

/** Application-level route decoded from a notification payload or application URL. */
data class FourDDeepLink(
    val dataClass: String? = null,
    val entityKey: String? = null,
    val action: String? = null,
    val parameters: Map<String, String> = emptyMap(),
)

/**
 * Parser for `fourd://DataClass(KEY)?action=edit` and for https URLs carrying
 * `fourd_dataClass` / `fourd_entityKey` query parameters. No Compose types involved.
 */
object FourDDeepLinkParser {
    fun parse(uri: String): FourDDeepLink? {
        val trimmed = uri.trim()
        if (trimmed.isEmpty()) return null
        val queryStart = trimmed.indexOf('?')
        val base = if (queryStart >= 0) trimmed.substring(0, queryStart) else trimmed
        val query = if (queryStart >= 0) trimmed.substring(queryStart + 1) else ""
        val params = parseQuery(query)

        val schemeEnd = base.indexOf("://")
        if (schemeEnd < 0) return null
        val scheme = base.substring(0, schemeEnd).lowercase()
        val path = base.substring(schemeEnd + 3)
        val slash = path.indexOf('/')

        if (scheme == "fourd") {
            val route = if (slash >= 0) path.substring(0, slash) + path.substring(slash) else path
            return fromPath(route, params)
        }
        if (scheme == "http" || scheme == "https") {
            val pathOnly = if (slash >= 0) path.substring(slash) else ""
            val routeIndex = pathOnly.indexOf("/fourd/")
            if (routeIndex >= 0) {
                return fromPath(pathOnly.substring(routeIndex + "/fourd/".length), params)
            }
        }
        val dataClass = params["fourd_dataClass"] ?: params["dataClass"]
        val key = params["fourd_entityKey"] ?: params["entityKey"]
        if (dataClass != null || key != null) {
            return FourDDeepLink(dataClass, key, params["action"], params)
        }
        return null
    }

    private fun fromPath(path: String, params: Map<String, String>): FourDDeepLink? {
        val clean = path.trim('/')
        if (clean.isEmpty()) return null
        val open = clean.indexOf('(')
        val dataClass: String
        val key: String?
        if (open > 0 && clean.endsWith(")")) {
            dataClass = clean.substring(0, open)
            key = clean.substring(open + 1, clean.length - 1)
        } else {
            dataClass = clean.substringBefore('/')
            key = if (clean.contains('/')) clean.substringAfter('/').substringBefore('/') else null
        }
        return FourDDeepLink(
            dataClass = dataClass.ifEmpty { null },
            entityKey = key?.ifEmpty { null },
            action = params["action"],
            parameters = params,
        )
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isEmpty()) return emptyMap()
        return query.split('&').mapNotNull { pair ->
            if (pair.isEmpty()) return@mapNotNull null
            val index = pair.indexOf('=')
            val key = decode(if (index >= 0) pair.substring(0, index) else pair)
            val value = if (index >= 0) decode(pair.substring(index + 1)) else ""
            key to value
        }.toMap()
    }

    private fun decode(value: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < value.length) {
            val c = value[i]
            when {
                c == '+' -> { out.append(' '); i++ }
                c == '%' && i + 2 < value.length -> {
                    val code = value.substring(i + 1, i + 3).toIntOrNull(16)
                    if (code != null) { out.append(code.toChar()); i += 3 } else { out.append(c); i++ }
                }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }
}
