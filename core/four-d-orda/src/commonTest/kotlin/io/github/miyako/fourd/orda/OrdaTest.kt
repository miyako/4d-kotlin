package io.github.miyako.fourd.orda

import io.github.miyako.fourd.core.FourDCapabilityRegistry
import io.github.miyako.fourd.rest.FourDRestUri
import io.github.miyako.fourd.rest.createFourDRawRest
import io.github.miyako.fourd.transport.DelegateFourDTransport
import io.github.miyako.fourd.transport.FourDHttpMethod
import io.github.miyako.fourd.transport.FourDHttpRequest
import io.github.miyako.fourd.transport.FourDHttpResponse
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class OrdaTest {
    private fun response(body: String, status: Int = 200) = FourDHttpResponse(
        status = status,
        headers = emptyMap(),
        body = body.encodeToByteArray(),
        url = "https://example.test/rest",
        elapsedMillis = 1,
    )

    private fun store(handler: suspend (FourDHttpRequest) -> FourDHttpResponse): DefaultFourDDataStore {
        val transport = DelegateFourDTransport(handler)
        val raw = createFourDRawRest(FourDRestUri("https://example.test"), transport)
        return DefaultFourDDataStore(raw, FourDCapabilityRegistry(), onUnauthorized = {})
    }

    @Test
    fun queryParsesMetadataAndPaginates() = runTest {
        val urls = mutableListOf<String>()
        val dataStore = store { request ->
            urls += request.url
            if (request.url.contains("skip=2")) {
                response(
                    """{"__entityModel":"Employee","__COUNT":5,"__FIRST":2,"__SENT":1,"__ENTITIES":[{"__KEY":"3","__STAMP":1,"lastName":"Lee"}]}""",
                )
            } else {
                response(
                    """{"__entityModel":"Employee","__COUNT":5,"__FIRST":0,"__SENT":2,"__ENTITIES":[{"__KEY":"1","__STAMP":1,"lastName":"Smith"},{"__KEY":"2","__STAMP":1,"lastName":"Jones"}]}""",
                )
            }
        }
        val dataClass = dataStore.dataClass("Employee")
        val first = dataClass.query { top(2) }
        assertEquals(5, first.count)
        assertEquals(0, first.first)
        assertEquals(2, first.sent)
        assertEquals(2, first.entities.size)
        assertEquals("Smith", first.entities[0].getString("lastName"))
        assertEquals("1", first.entities[0].key)
        val second = first.nextPage()
        assertNotNull(second)
        assertEquals(1, second.entities.size)
        assertEquals(2, second.first)
        assertTrue(urls.size == 2)
        assertTrue(urls[1].contains("skip=2"))
        assertFalse(second.entities[0].isDirty)
    }

    @Test
    fun newEntityIsCreatedWithServerValues() = runTest {
        var captured: String? = null
        val dataStore = store { request ->
            captured = request.body?.decodeToString()
            response(
                """{"__KEY":"42","__STAMP":1,"__TIMESTAMP":"!!2024-01-01!!","firstName":"Ada","lastName":"Lovelace"}""",
            )
        }
        val dataClass = dataStore.dataClass("Person")
        val entity = dataClass.create()
        entity.set("firstName", "Ada")
        entity.set("lastName", "Lovelace")
        assertTrue(entity.isNew)
        assertTrue(entity.isDirty)
        val result = entity.save()
        assertTrue(result is SaveResult.Saved)
        assertEquals("42", entity.key)
        assertEquals(1L, entity.stamp)
        assertFalse(entity.isNew)
        assertFalse(entity.isDirty)
        val sent = kotlinx.serialization.json.Json.parseToJsonElement(captured!!).jsonObject
        assertFalse(sent.containsKey("__KEY"))
        assertEquals("Ada", sent["firstName"]?.jsonPrimitive?.content)
    }

    @Test
    fun updateSendsOnlyDirtyFieldsWithIdentityAndStamp() = runTest {
        var captured: JsonObject? = null
        val dataStore = store { request ->
            captured = kotlinx.serialization.json.Json.parseToJsonElement(request.body!!.decodeToString()).jsonObject
            response(
                """{"__KEY":"7","__STAMP":2,"firstName":"Grace","lastName":"Hopper","title":"Admiral"}""",
            )
        }
        val dataClass = dataStore.dataClass("Person")
        val entity = dataStore.entityFromJson(
            "Person",
            kotlinx.serialization.json.Json.parseToJsonElement(
                """{"__KEY":"7","__STAMP":1,"firstName":"Grace","lastName":"Hopper","title":"Captain"}""",
            ).jsonObject,
        )
        entity.set("title", "Admiral")
        val result = dataClass.save(entity)
        assertTrue(result is SaveResult.Saved)
        val payload = assertNotNull(captured)
        assertEquals("7", payload["__KEY"]?.jsonPrimitive?.content)
        assertEquals("1", payload["__STAMP"]?.jsonPrimitive?.content)
        assertEquals("Admiral", payload["title"]?.jsonPrimitive?.content)
        assertFalse(payload.containsKey("firstName"))
        assertEquals(2L, entity.stamp)
        assertEquals("Admiral", entity.getString("title"))
    }

    @Test
    fun stampConflictIsReturnedWithServerEntity() = runTest {
        val dataStore = store {
            response(
                """{"__STATUS":{"status":2,"statusText":"Stamp has changed","success":false},"__KEY":"1","__STAMP":12,"firstName":"Denise","__ERROR":[{"message":"Given stamp does not match current stamp"}]}""",
            )
        }
        val entity = dataStore.entityFromJson(
            "Person",
            kotlinx.serialization.json.Json.parseToJsonElement(
                """{"__KEY":"1","__STAMP":4,"firstName":"Old"}""",
            ).jsonObject,
        )
        entity.set("firstName", "New")
        val result = dataStore.dataClass("Person").save(entity)
        assertTrue(result is SaveResult.Conflict)
        assertEquals(12L, result.serverEntity?.stamp)
        assertEquals("Denise", result.serverEntity?.getString("firstName"))
        assertEquals("New", entity.getString("firstName"))
        assertTrue(entity.isDirty)
    }

    @Test
    fun catalogParserKeepsUnknownDataAndPrimaryKey() {
        val catalog = FourDCatalogParser.parse(
            kotlinx.serialization.json.Json.parseToJsonElement(
                """{"dataClasses":[{"name":"Employee","uri":"/rest/Employee","dataURI":"/rest/Employee","key":{"name":"ID"},"attributes":{"ID":{"type":"number","kind":"storage","identifying":true,"future":true},"name":{"type":"string","kind":"storage"},"manager":{"type":"Manager","kind":"relatedEntity"}}}],"other":[1,2]}""",
            ),
        )
        val employee = catalog.dataClass("Employee")
        assertNotNull(employee)
        assertEquals(listOf("ID"), employee.primaryKey)
        assertEquals(AttributeKind.STORAGE, employee.attributes["name"]?.kind)
        assertEquals(AttributeKind.RELATED_ENTITY, employee.attributes["manager"]?.kind)
        assertNotNull(employee.attributes["ID"]?.raw?.get("future"))
    }

    @Test
    fun entitySetSelectionUsesServerHandleForNextPage() = runTest {
        val urls = mutableListOf<String>()
        val dataStore = store { request ->
            urls += request.url
            if (request.url.contains("\$entityset/")) {
                response("""{"__entityModel":"Employee","__COUNT":3,"__FIRST":1,"__SENT":1,"__ENTITIES":[{"__KEY":"2","__STAMP":1}]}""")
            } else {
                response("""{"__ENTITYSET":"https://example.test/rest/Employee/${'$'}entityset/ABC","__entityModel":"Employee","__COUNT":3,"__FIRST":0,"__SENT":1,"__ENTITIES":[{"__KEY":"1","__STAMP":1}]}""")
            }
        }
        val selection = dataStore.dataClass("Employee").query { top(1); createEntitySet() }
        assertNotNull(selection.entitySet)
        assertEquals("ABC", selection.entitySet?.id)
        assertNotNull(selection.entitySetUri)
        val next = selection.nextPage()
        assertNotNull(next)
        assertTrue(urls[0].contains("entityset") || urls[0].contains("method=entityset"))
        assertTrue(urls[1].contains("\$entityset/ABC"))
        assertFalse(urls[1].contains("method=entityset"))
        assertEquals("2", next.entities[0].key)
    }

    @Test
    fun entityAttributeAccessAndDirtyTracking() {
        val dataStore = store { error("no network") }
        val entity = dataStore.newEntity("Person")
        assertNull(entity.getString("missing"))
        assertTrue(entity.isDirty)
        entity.set("age", 30)
        entity.set("active", true)
        entity.set("nickname", "x")
        entity.remove("nickname")
        assertEquals("30", entity.getString("age"))
        assertEquals(30L, entity.getLong("age"))
        assertEquals(true, entity.getBoolean("active"))
        assertNull(entity.getString("nickname"))
        assertTrue(entity.isDirty)
        val asArray = JsonArray(listOf(JsonPrimitive(1), JsonPrimitive(2)))
        entity.set("list", asArray)
        assertNotNull(entity.getArray("list"))
    }
}
