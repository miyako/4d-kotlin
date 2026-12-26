package io.github.miyako.fourd.rest

/** Percent-encoding helpers. Query names and values are encoded independently. */
object FourDUriEncoding {
    private const val HEX = "0123456789ABCDEF"

    private fun encode(value: String, keep: String): String {
        val bytes = value.encodeToByteArray()
        val out = StringBuilder(bytes.size * 3)
        for (byte in bytes) {
            val unsigned = byte.toInt() and 0xFF
            val char = unsigned.toChar()
            if (unsigned < 0x80 && (char.isLetterOrDigit() && char.code < 0x80 || char in keep)) {
                out.append(char)
            } else {
                out.append('%')
                out.append(HEX[(unsigned shr 4) and 0x0F])
                out.append(HEX[unsigned and 0x0F])
            }
        }
        return out.toString()
    }

    fun encodePathSegment(value: String): String = encode(value, "-._~")
    fun encodeQueryValue(value: String): String = encode(value, "-._~")
    fun encodeQueryName(value: String): String = encode(value, "-._~$")
}

/**
 * The one place where 4D REST resource paths are built.
 *
 * 4D-specific rules handled here: `$` directives, parentheses around entity keys,
 * DataClass and function segments, attribute paths, and deferred entity-set URIs.
 * No other module concatenates REST paths.
 */
class FourDRestUri(baseUrl: String) {
    private val normalized = baseUrl.trim().trimEnd('/')
    private val originBase = normalized.removeSuffix("/rest")
    val restRoot: String = "$originBase/rest"

    fun catalog(): String = "$restRoot/\$catalog"
    fun catalogAll(): String = "$restRoot/\$catalog/\$all"
    fun catalogDataClass(name: String): String = "$restRoot/\$catalog/${FourDUriEncoding.encodePathSegment(name)}"
    fun authenticate(): String = "$restRoot/\$catalog/authentify"
    fun dataStoreFunction(name: String): String = "$restRoot/\$catalog/${FourDUriEncoding.encodePathSegment(name)}"
    fun info(): String = "$restRoot/\$info"

    fun dataClass(name: String): String = "$restRoot/${FourDUriEncoding.encodePathSegment(name)}"

    fun entity(dataClass: String, key: String): String =
        "${dataClass(dataClass)}(${FourDUriEncoding.encodePathSegment(key)})"

    /**
     * Builds the `DataClass:attribute(value)` lookup path used to fetch one entity by a
     * unique attribute. Both segments are URI-encoded as path components.
     */
    fun entityByAttribute(dataClass: String, attribute: String, value: String): String =
        "${dataClass(dataClass)}:${FourDUriEncoding.encodePathSegment(attribute)}" +
            "(${FourDUriEncoding.encodePathSegment(value)})"

    fun entitySet(dataClass: String, entitySetId: String): String =
        "${dataClass(dataClass)}/\$entityset/${FourDUriEncoding.encodePathSegment(entitySetId)}"

    /** 4D mounts entity-set release at the REST root, not under a data class. */
    fun entitySetRelease(): String = "\$entityset/\$release"

    fun dataClassFunction(dataClass: String, function: String): String =
        "${dataClass(dataClass)}/${FourDUriEncoding.encodePathSegment(function)}"

    fun entityFunction(dataClass: String, key: String, function: String): String =
        "${entity(dataClass, key)}/${FourDUriEncoding.encodePathSegment(function)}"

    fun singletonFunction(singleton: String, function: String): String =
        "$restRoot/\$singleton/${FourDUriEncoding.encodePathSegment(singleton)}/${FourDUriEncoding.encodePathSegment(function)}"

    fun upload(parameters: Map<String, String> = emptyMap()): String =
        withQuery("$restRoot/\$upload", parameters)

    fun attribute(dataClass: String, key: String, attribute: String): String =
        "${entity(dataClass, key)}/${FourDUriEncoding.encodePathSegment(attribute)}"

    fun query(dataClass: String, options: QueryOptions): String =
        withQuery(dataClass(dataClass), options.toQueryParameters())

    fun withQuery(base: String, parameters: Map<String, String>): String {
        if (parameters.isEmpty()) return base
        val query = parameters.entries.joinToString("&") { (name, value) ->
            "${FourDUriEncoding.encodeQueryName(name)}=${FourDUriEncoding.encodeQueryValue(value)}"
        }
        val separator = if (base.contains('?')) "&" else "?"
        return "$base$separator$query"
    }

    /** Resolves an absolute or relative deferred URI (e.g. `__deferred.uri`). */
    fun resolve(uri: String): String {
        val trimmed = uri.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        if (trimmed.startsWith("/rest/") || trimmed == "/rest") return originBase + trimmed
        if (trimmed.startsWith("$")) return "$restRoot/$trimmed"
        if (trimmed.startsWith("/")) return originBase + trimmed
        return "$restRoot/${trimmed.trimStart('/')}"
    }

    /**
     * Resolves [path] as accepted by the raw REST escape hatch: absolute URLs,
     * `/rest/...` paths, or paths relative to the REST root.
     */
    fun resolveResource(path: String): String {
        val trimmed = path.trim()
        if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            return trimmed
        }
        if (trimmed.startsWith("/rest/") || trimmed == "/rest") return originBase + trimmed
        if (trimmed.startsWith("/")) {
            // Raw users sometimes pass "/$catalog" or "/Employees"; both mean the REST root.
            return "$restRoot/${trimmed.trimStart('/')}"
        }
        return "$restRoot/${trimmed.ifEmpty { "" }}"
    }

    companion object {
        /**
         * 4D expects filter/orderby/attributes/expand expressions in double quotes.
         * The raw expression is otherwise preserved exactly; already-quoted input is
         * not quoted twice.
         */
        fun quoteExpression(expression: String): String {
            val trimmed = expression.trim()
            if (trimmed.length >= 2 && trimmed.startsWith("\"") && trimmed.endsWith("\"")) return trimmed
            return "\"" + trimmed.replace("\"", "\\\"") + "\""
        }
    }
}
