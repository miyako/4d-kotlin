package io.github.miyako.fourd.rest

import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RestTest {
    private val uri = FourDRestUri("https://example.test")

    @Test
    fun resourcePathsFollow4DDirectives() {
        assertEquals("https://example.test/rest/\$catalog", uri.catalog())
        assertEquals("https://example.test/rest/\$catalog/\$all", uri.catalogAll())
        assertEquals("https://example.test/rest/Employee(22)", uri.entity("Employee", "22"))
        assertEquals("https://example.test/rest/Employee:lastName(O%27Hara)", uri.entityByAttribute("Employee", "lastName", "O'Hara"))
        assertEquals("https://example.test/rest/Employee(42)/getName", uri.entityFunction("Employee", "42", "getName"))
        assertEquals("https://example.test/rest/\$singleton/Config/get", uri.singletonFunction("Config", "get"))
        assertEquals("https://example.test/rest/\$upload", uri.upload())
    }

    @Test
    fun queryParametersAreQuotedExpressions() {
        val options = QueryOptionsBuilder().apply {
            filterRaw("salary > 30000")
            orderBy("lastName", SortOrder.DESCENDING)
            attributes("firstName", "lastName")
            expand("employer")
            skip(10)
            top(25)
            createEntitySet(timeoutSeconds = 60)
        }.build()
        val params = options.toQueryParameters()
        assertEquals("\"salary > 30000\"", params["\$filter"])
        assertEquals("\"lastName DESC\"", params["\$orderby"])
        assertEquals("\"firstName,lastName\"", params["\$attributes"])
        assertEquals("\"employer\"", params["\$expand"])
        assertEquals("10", params["\$skip"])
        assertEquals("25", params["\$top"])
        assertEquals("60", params["\$timeout"])
        assertEquals("entityset", params["\$method"])
        val url = uri.query("Employee", options)
        assertTrue(url.contains("\$filter=%22salary%20%3E%2030000%22"))
        assertTrue(url.startsWith("https://example.test/rest/Employee?"))
    }

    @Test
    fun queryValuesAreEncoded() {
        val options = QueryOptions(params = """{"x":"a b"}""", additionalParameters = mapOf("\$atomic" to "true"))
        val params = options.toQueryParameters()
        assertEquals("""{"x":"a b"}""", params["\$params"])
        assertEquals("true", params["\$atomic"])
    }
}
