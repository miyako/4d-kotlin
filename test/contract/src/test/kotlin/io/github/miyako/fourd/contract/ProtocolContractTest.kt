package io.github.miyako.fourd.contract

import io.github.miyako.fourd.FourDClient
import io.github.miyako.fourd.core.FourDClientConfigBuilder
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.create
import io.github.miyako.fourd.orda.DeleteResult
import io.github.miyako.fourd.orda.LockResult
import io.github.miyako.fourd.orda.SaveResult
import io.github.miyako.fourd.rest.queryOptions
import io.github.miyako.fourd.session.SessionState
import io.github.miyako.fourd.transport.DelegateFourDTransport
import io.github.miyako.fourd.transport.FourDHttpRequest
import io.github.miyako.fourd.transport.FourDHttpResponse
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URI
import java.net.URLDecoder
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class ProtocolContractTest {
    private val requests = mutableListOf<FourDHttpRequest>()
    private var responder: (FourDHttpRequest) -> FourDHttpResponse? = { null }
    private lateinit var client: FourDClient

    @BeforeTest
    fun setUp() {
        val transport = DelegateFourDTransport { request ->
            requests += request
            responder(request) ?: authResponse(request)
        }
        val config = FourDClientConfigBuilder().apply {
            baseUrl = "https://example.4d.test"
            session {
                persistCookies = false
                persistSessionState = false
            }
        }.build()
        client = FourDClient.create(
            config = config,
            transport = transport,
            storage = io.github.miyako.fourd.core.InMemorySecureStorage(),
        )
    }

    @AfterTest
    fun tearDown() {
        client.close()
    }

    private fun authResponse(request: FourDHttpRequest): FourDHttpResponse = when {
        request.url.endsWith("/\$catalog") -> response(200, """{"dataClasses":{}}""", request)
        request.url.endsWith("/\$catalog/authentify") -> response(200, """{"result":true}""", request)
        request.url.endsWith("/\$info") -> response(200, """{"result":{"user":"admin"}}""", request)
        else -> response(404, """{"__STATUS":{"status":-1,"statusText":"unexpected","success":false}}""", request)
    }

    private fun response(status: Int, body: String, request: FourDHttpRequest): FourDHttpResponse =
        FourDHttpResponse(status, emptyMap(), body.encodeToByteArray(), request.url, 0)

    private suspend fun login() {
        assertTrue(client.login("admin", "secret").isSuccess)
        requests.clear()
    }

    private fun query(url: String): Map<String, String> {
        val raw = URI(url).rawQuery ?: return emptyMap()
        return raw.split('&').associate { pair ->
            val split = pair.split('=', limit = 2)
            URLDecoder.decode(split[0], Charsets.UTF_8) to URLDecoder.decode(split.getOrElse(1) { "" }, Charsets.UTF_8)
        }
    }

    @Test
    fun forceLoginUsesAuthentifyAndKeepsCredentialsOutOfTheUrl() = runTest {
        assertTrue(client.login("admin", "secret").isSuccess)
        assertIs<SessionState.Authenticated>(client.session.value)

        val catalog = requests.first { it.url.endsWith("/\$catalog") }
        assertEquals("GET", catalog.method.name)
        val authenticate = requests.first { it.url.endsWith("/\$catalog/authentify") }
        assertEquals("POST", authenticate.method.name)
        val body = io.github.miyako.fourd.core.FourDJson.parseToJsonElement(authenticate.body!!.decodeToString()) as JsonArray
        assertEquals("admin", body.first().jsonObject.get("name")?.jsonPrimitive?.content)
        assertEquals("secret", body.first().jsonObject.get("password")?.jsonPrimitive?.content)
        assertTrue(requests.none { it.url.contains("secret") })
        assertTrue(requests.any { it.url.endsWith("/\$info") })
    }

    @Test
    fun queryDirectivesAndEntitySetCreationStayOnTheWire() = runTest {
        login()
        responder = { request ->
            response(
                200,
                """{"__entityModel":"Employees","__COUNT":2,"__SENT":1,"__FIRST":0,"__ENTITIES":[],"__ENTITYSET":"/rest/Employees/${'$'}entityset/set-1"}""",
                request,
            )
        }

        val selection = client.dataClass("Employees").query(queryOptions {
            filterRaw("salary >= 60000")
            orderBy("lastName")
            top(1)
            createEntitySet(timeoutSeconds = 600)
        })

        val request = requests.single()
        assertEquals("GET", request.method.name)
        assertTrue(URI(request.url).path.endsWith("/rest/Employees"))
        val parameters = query(request.url)
        assertEquals("\"salary >= 60000\"", parameters["\$filter"])
        assertEquals("\"lastName ASC\"", parameters["\$orderby"])
        assertEquals("1", parameters["\$top"])
        assertEquals("entityset", parameters["\$method"])
        assertEquals("600", parameters["\$timeout"])
        assertEquals("set-1", selection.entitySet?.id)
    }

    @Test
    fun updateSendsKeyAndStampAndMapsStampConflict() = runTest {
        login()
        responder = { request ->
            response(
                200,
                """{"__KEY":"22","__STAMP":8,"lastName":"Alpha","__STATUS":{"status":2,"statusText":"Stamp has changed","success":false}}""",
                request,
            )
        }

        val entity = client.dataStore.entityFromJson(
            "Employees",
            JsonObject(
                mapOf(
                    "__KEY" to JsonPrimitive("22"),
                    "__STAMP" to JsonPrimitive(7),
                    "firstName" to JsonPrimitive("John"),
                    "lastName" to JsonPrimitive("Doe"),
                ),
            ),
        )
        entity.set("lastName", JsonPrimitive("Beta"))
        val result = entity.save()

        val request = requests.single()
        assertEquals("POST", request.method.name)
        assertTrue(URI(request.url).path.endsWith("/rest/Employees"))
        assertEquals("update", query(request.url)["\$method"])
        val body = io.github.miyako.fourd.core.FourDJson.parseToJsonElement(request.body!!.decodeToString()).jsonObject
        assertEquals("22", body["__KEY"]?.jsonPrimitive?.content)
        assertEquals("7", body["__STAMP"]?.jsonPrimitive?.content)
        assertEquals("Beta", body["lastName"]?.jsonPrimitive?.content)

        assertIs<SaveResult.Conflict>(result)
        val conflict = result as SaveResult.Conflict
        assertIs<FourDError.StampConflict>(result.error ?: conflict.error)
        assertTrue(conflict.serverEntity != null)
    }

    @Test
    fun deleteLockFunctionsAndUploadUseDocumentedEndpoints() = runTest {
        login()
        responder = { request ->
            when {
                request.url.contains("\$upload") -> response(200, """{"ID":"upload-1"}""", request)
                request.url.contains("Employees(") && request.method.name == "GET" ->
                    response(200, """{"__KEY":"2","__STAMP":1,"firstName":"Jane","lastName":"Doe"}""", request)
                request.url.contains("Employees(") && request.url.endsWith("/getFullName") ->
                    response(200, """{"result":"Jane Doe"}""", request)
                request.url.contains("\$lock") -> response(200, """{"__STATUS":{"status":0,"statusText":"OK","success":true}}""", request)
                request.url.contains("\$method=delete") -> response(200, """{"__STATUS":{"status":0,"statusText":"OK","success":true}}""", request)
                request.url.contains("/echo") -> response(200, """{"result":2}""", request)
                else -> null
            }
        }

        val employees = client.dataClass("Employees")
        assertIs<DeleteResult.Deleted>(employees.delete("22"))
        assertIs<LockResult>(employees.get("2").lock())
        val uploaded = client.dataStore.upload(byteArrayOf(1, 2, 3), isImage = false)
        assertEquals("upload-1", uploaded.id)
        assertEquals("Jane Doe", employees.callEntity("2", "getFullName", JsonArray(emptyList()))?.jsonPrimitive?.content)
        assertEquals(2, employees.call("echo", JsonArray(listOf(JsonPrimitive(2))))?.jsonPrimitive?.content?.toInt())

        val delete = requests.first { it.url.contains("\$method=delete") }
        assertEquals("POST", delete.method.name)
        assertTrue(URI(delete.url).path.endsWith("/rest/Employees(22)"))
        val lock = requests.first { it.url.contains("\$lock") }
        assertEquals("true", query(lock.url)["\$lock"])
        assertTrue(URI(lock.url).path.endsWith("/rest/Employees(2)"))
        assertEquals("POST", lock.method.name)
        assertEquals("{}", lock.body?.decodeToString())
        val upload = requests.first { it.url.contains("\$upload") }
        assertEquals("binary", query(upload.url).entries.firstOrNull { it.value == "true" }?.key?.removePrefix("\$"))
        assertTrue(upload.body!!.contentEquals(byteArrayOf(1, 2, 3)))
        val function = requests.first { it.url.endsWith("/getFullName") }
        assertTrue(URI(function.url).path.endsWith("/rest/Employees(2)/getFullName"))
        val entityCall = requests.first { it.url.endsWith("/echo") }
        assertTrue(URI(entityCall.url).path.endsWith("/rest/Employees/echo"))
    }

    @Test
    fun entitySetReleaseUsesRestRootInsteadOfDataClass() = runTest {
        login()
        responder = { request ->
            if (request.url.endsWith("/rest/\$entityset/\$release")) {
                response(200, """{"__STATUS":{"status":0,"statusText":"OK","success":true}}""", request)
            } else {
                null
            }
        }

        assertTrue(client.dataStore.releaseEntitySets(listOf("set-1", "set-2")))

        val release = requests.single()
        assertEquals("POST", release.method.name)
        assertEquals("/rest/\$entityset/\$release", URI(release.url).path)
        assertEquals("[\"set-1\",\"set-2\"]", release.body?.decodeToString())
    }
}
