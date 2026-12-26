package io.github.miyako.fourd.core

import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CoreTest {
    @Test
    fun configRequiresHttpsUnlessExplicitlyAllowed() {
        assertFailsWith<FourDException> {
            FourDClientConfigBuilder().apply { baseUrl = "http://localhost:8080" }.build()
        }
        val config = FourDClientConfigBuilder().apply {
            baseUrl = "http://localhost:8080"
            allowInsecureHttp = true
            authentication { forceLogin() }
        }.build()
        assertEquals("http://localhost:8080", config.baseUrl)
    }

    @Test
    fun sanitizerRedactsSecrets() {
        val redacted = FourDSanitizer.redact("password=secret Cookie: SESSION=abc Authorization: Bearer x.y.z")
        assertFalse(redacted.contains("secret"))
        assertFalse(redacted.contains("x.y.z"))
        assertFalse(redacted.contains("SESSION=abc"))
        assertTrue(redacted.contains("***"))
    }

    @Test
    fun statusHelpersUnderstand4DStatusShape() {
        val json = FourDJson.parseToJsonElement(
            """{"__STATUS":{"status":2,"statusText":"Stamp has changed","success":false},"__KEY":"1","__STAMP":12}""",
        ).let { it as kotlinx.serialization.json.JsonObject }
        assertEquals(2, json.statusCode())
        assertEquals("Stamp has changed", json.statusText())
        assertEquals(false, json.statusSuccess())
        assertEquals(12, (json["__STAMP"] as kotlinx.serialization.json.JsonPrimitive).content.toLong())
    }

    @Test
    fun datesRoundTrip4DFormat() {
        val date = LocalDate(2024, 3, 7)
        assertEquals("07!03!2024", FourDDates.formatFourDDate(date))
        assertEquals(date, FourDDates.parseFourDDate("07!03!2024"))
        assertNotNull(FourDDates.parseInstant("2024-03-07"))
        assertNotNull(FourDDates.parseInstant("2024-03-07T12:30:00Z"))
    }

    @Test
    fun deepLinksParseEntityAndAction() {
        val link = FourDDeepLinkParser.parse("fourd://Employee(22)?action=edit&tab=notes")
        assertNotNull(link)
        assertEquals("Employee", link.dataClass)
        assertEquals("22", link.entityKey)
        assertEquals("edit", link.action)
        assertEquals("notes", link.parameters["tab"])
        val https = FourDDeepLinkParser.parse(
            "https://example.com/open?fourd_dataClass=Employee&fourd_entityKey=7",
        )
        assertEquals("Employee", https?.dataClass)
        assertEquals("7", https?.entityKey)
    }

    @Test
    fun capabilityRegistryRequiresKnownCapability() {
        val registry = FourDCapabilityRegistry(
            listOf(RestCapability("\$filter"), RestCapability("\$atomic", supported = false)),
        )
        registry.require("\$filter")
        assertFailsWith<FourDException> { registry.require("\$atomic") }
        assertFailsWith<FourDException> { registry.require("\$nope") }
    }
}
