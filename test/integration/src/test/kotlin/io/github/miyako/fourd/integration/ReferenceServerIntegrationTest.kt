package io.github.miyako.fourd.integration

import io.github.miyako.fourd.FourDClient
import io.github.miyako.fourd.core.FourDClientConfigBuilder
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.create
import io.github.miyako.fourd.orda.DeleteResult
import io.github.miyako.fourd.orda.LockResult
import io.github.miyako.fourd.orda.SaveResult
import io.github.miyako.fourd.rest.SortOrder
import io.github.miyako.fourd.rest.queryOptions
import io.github.miyako.fourd.session.AuthenticationResult
import io.github.miyako.fourd.core.InMemorySecureStorage
import io.github.miyako.fourd.session.SessionState
import io.github.miyako.fourd.transport.InMemoryCookieStore
import io.github.miyako.fourd.reference.ReferenceFourDServer
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReferenceServerIntegrationTest {
    private lateinit var server: ReferenceFourDServer
    private lateinit var client: FourDClient

    @BeforeTest
    fun setUp() {
        server = ReferenceFourDServer(19712).start()
        client = newClient()
    }

    @AfterTest
    fun tearDown() {
        client.close()
        server.close()
    }

    private fun newClient(): FourDClient {
        val config = FourDClientConfigBuilder().apply {
            baseUrl = "http://127.0.0.1:${server.boundPort}"
            allowInsecureHttp = true
            session {
                persistCookies = false
                persistSessionState = false
            }
        }.build()
        return FourDClient.create(
            config = config,
            storage = InMemorySecureStorage(),
            cookieStore = InMemoryCookieStore(),
        )
    }

    @Test
    fun forceLoginDiscoversCatalogAndRequiresAuthentication() = runTest {
        assertFailsWith<io.github.miyako.fourd.core.FourDException> { client.dataClass("Employees").query() }

        assertTrue(client.authenticateGuest().isSuccess)
        assertIs<SessionState.Guest>(client.session.value)
        val login = client.login("admin", "admin")
        assertTrue(login.isSuccess)
        assertIs<SessionState.Authenticated>(client.session.value)

        val catalog = client.catalog(refresh = true)
        assertEquals(setOf("Employees", "Departments"), catalog.dataClassNames().toSet())
        assertEquals("storage", catalog.dataClass("Employees")?.attribute("firstName")?.kind?.name?.lowercase())
        assertEquals("calculated", catalog.dataClass("Employees")?.attribute("fullName")?.kind?.name?.lowercase())

        val unauthenticated = newClient()
        assertTrue(unauthenticated.authenticateGuest().isSuccess)
        val failure = unauthenticated.login("admin", "wrong")
        assertTrue(!failure.isSuccess)
        assertIs<FourDError.Unauthorized>((failure as AuthenticationResult.Failure).error)
        unauthenticated.close()
    }

    @Test
    fun queriesFilterSortAndPage() = runTest {
        client.authenticateGuest()
        assertTrue(client.login("admin", "admin").isSuccess)
        val employees = client.dataClass("Employees")

        val filtered = employees.query(queryOptions {
            filterRaw("salary >= 60000")
            orderBy("lastName", SortOrder.DESCENDING)
            top(1)
        })
        assertEquals(2, filtered.count)
        assertEquals(1, filtered.entities.size)
        assertEquals("Smith", filtered.entities.single().get("lastName")?.jsonPrimitive?.content)

        val entitySetFirst = employees.query(queryOptions {
            createEntitySet(timeoutSeconds = 600)
            top(2)
        })
        assertNotNull(entitySetFirst.entitySet)
        assertEquals(3, entitySetFirst.count)
        assertEquals(2, entitySetFirst.entities.size)
        val secondPage = assertNotNull(entitySetFirst.nextPage())
        assertEquals(1, secondPage.entities.size)
        assertEquals("3", secondPage.entities.single().key)
        assertTrue(entitySetFirst.release())
    }

    @Test
    fun crudStampConflictLockAndFunctions() = runTest {
        client.authenticateGuest()
        assertTrue(client.login("admin", "admin").isSuccess)
        val employees = client.dataClass("Employees")

        val created = employees.create(JsonObject(mapOf(
            "firstName" to JsonPrimitive("Grace"),
            "lastName" to JsonPrimitive("Hopper"),
            "salary" to JsonPrimitive(120000),
        )))
        val saved = assertIs<SaveResult.Saved>(created.save())
        assertEquals("4", saved.entity.key)
        assertEquals(1L, saved.entity.stamp)
        assertEquals("Grace Hopper", saved.entity.get("fullName")?.jsonPrimitive?.content)

        saved.entity.set("salary", JsonPrimitive(125000))
        val updated = assertIs<SaveResult.Saved>(saved.entity.save())
        assertEquals(2L, updated.entity.stamp)

        val a = employees.get("1")
        val b = employees.get("1")
        a.set("lastName", JsonPrimitive("Alpha"))
        assertIs<SaveResult.Saved>(a.save())
        b.set("lastName", JsonPrimitive("Beta"))
        val conflict = assertIs<SaveResult.Conflict>(b.save())
        assertEquals("Alpha", conflict.serverEntity?.get("lastName")?.jsonPrimitive?.content)

        assertEquals(
            "Grace",
            employees.getByAttribute("lastName", "Hopper")?.get("firstName")?.jsonPrimitive?.content,
        )
        assertNull(employees.getByAttribute("lastName", "Nobody"))

        assertEquals(LockResult.Locked(true), employees.get("2").lock())
        assertEquals(LockResult.Locked(true), employees.get("2").unlock())

        val sum = employees.call("sum", JsonArray(listOf(JsonPrimitive(2), JsonPrimitive(3))))
        assertEquals(5.0, (sum as JsonPrimitive).double)
        val fullName = employees.callEntity("1", "getFullName", JsonArray(emptyList()))
        assertEquals("John Alpha", fullName?.jsonPrimitive?.content)

        val deleted = employees.delete("4")
        assertIs<DeleteResult.Deleted>(deleted)
        assertFailsWith<io.github.miyako.fourd.core.FourDException> { employees.get("4") }
    }
}
