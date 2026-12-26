package io.github.miyako.fourd.rest

enum class SortOrder(val wire: String) {
    ASCENDING("ASC"),
    DESCENDING("DESC"),
}

data class OrderClause(val field: String, val order: SortOrder = SortOrder.ASCENDING) {
    fun wire(): String = "$field ${order.wire}"
}

/**
 * Query directives understood by the SDK. Raw ORDA expressions are preserved;
 * unknown/future directives remain reachable through [additionalParameters].
 */
data class QueryOptions(
    val filter: String? = null,
    val orderBy: List<OrderClause> = emptyList(),
    val attributes: List<String> = emptyList(),
    val skip: Int? = null,
    val top: Int? = null,
    val expand: List<String> = emptyList(),
    val timeoutSeconds: Int? = null,
    val compute: String? = null,
    val distinct: Boolean = false,
    val asArray: Boolean = false,
    val additionalParameters: Map<String, String> = emptyMap(),
    val params: String? = null,
    val entitySet: Boolean = false,
    val savedFilter: Boolean = false,
    val savedOrderBy: Boolean = false,
    val method: String? = null,
) {
    fun toQueryParameters(): Map<String, String> {
        val result = LinkedHashMap<String, String>()
        filter?.let { result["\$filter"] = FourDRestUri.quoteExpression(it) }
        if (orderBy.isNotEmpty()) {
            result["\$orderby"] = FourDRestUri.quoteExpression(orderBy.joinToString(",") { it.wire() })
        }
        if (attributes.isNotEmpty()) {
            result["\$attributes"] = FourDRestUri.quoteExpression(attributes.joinToString(","))
        }
        skip?.let { result["\$skip"] = it.toString() }
        top?.let { result["\$top"] = it.toString() }
        if (expand.isNotEmpty()) {
            result["\$expand"] = FourDRestUri.quoteExpression(expand.joinToString(","))
        }
        timeoutSeconds?.let { result["\$timeout"] = it.toString() }
        compute?.let { result["\$compute"] = FourDRestUri.quoteExpression(it) }
        if (distinct) result["\$distinct"] = "true"
        if (asArray) result["\$asArray"] = "true"
        if (entitySet) result["\$method"] = "entityset"
        if (savedFilter) result["\$savedfilter"] = "true"
        if (savedOrderBy) result["\$savedorderby"] = "true"
        method?.let { result["\$method"] = it }
        params?.let { result["\$params"] = it }
        result.putAll(additionalParameters)
        return result
    }
}

class QueryOptionsBuilder {
    private var options = QueryOptions()

    fun filterRaw(expression: String) { options = options.copy(filter = expression) }

    fun orderBy(field: String, order: SortOrder = SortOrder.ASCENDING) {
        options = options.copy(orderBy = options.orderBy + OrderClause(field, order))
    }

    fun attributes(vararg names: String) {
        options = options.copy(attributes = names.toList())
    }

    fun expand(vararg names: String) {
        options = options.copy(expand = names.toList())
    }

    fun skip(value: Int) { options = options.copy(skip = value) }
    fun top(value: Int) { options = options.copy(top = value) }
    fun timeout(seconds: Int) { options = options.copy(timeoutSeconds = seconds) }
    fun compute(expression: String) { options = options.copy(compute = expression) }
    fun distinct(enabled: Boolean = true) { options = options.copy(distinct = enabled) }
    fun asArray(enabled: Boolean = true) { options = options.copy(asArray = enabled) }

    /** Creates a server-side entity set. A timeout of null keeps the server default. */
    fun createEntitySet(timeoutSeconds: Int? = null) {
        options = options.copy(entitySet = true, timeoutSeconds = timeoutSeconds ?: options.timeoutSeconds)
    }

    fun saveFilter(enabled: Boolean = true) { options = options.copy(savedFilter = enabled) }
    fun saveOrderBy(enabled: Boolean = true) { options = options.copy(savedOrderBy = enabled) }

    /** Raw JSON array for `$params` (for example `[1,"Smith"]`). Not interpolated. */
    fun params(json: String) { options = options.copy(params = json) }

    fun method(name: String) { options = options.copy(method = name) }

    /** Any future or version-specific directive, passed through untouched. */
    fun parameter(name: String, value: String) {
        options = options.copy(additionalParameters = options.additionalParameters + (name to value))
    }

    fun build(): QueryOptions = options
}

fun queryOptions(block: QueryOptionsBuilder.() -> Unit): QueryOptions =
    QueryOptionsBuilder().apply(block).build()
