package io.github.miyako.fourd.offline

import io.github.miyako.fourd.FourDClient
import io.github.miyako.fourd.core.FourDClientConfigBuilder
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.core.FourDSessionConfig
import io.github.miyako.fourd.core.InMemorySecureStorage
import io.github.miyako.fourd.create
import io.github.miyako.fourd.rest.queryOptions
import io.github.miyako.fourd.transport.DelegateFourDTransport
import io.github.miyako.fourd.transport.FourDHttpMethod
import io.github.miyako.fourd.transport.FourDHttpRequest
import io.github.miyako.fourd.transport.FourDHttpResponse
import io.github.miyako.fourd.transport.InMemoryCookieStore
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class OfflineTest {
    private fun response(body: String, status: Int = 200) = FourDHttpResponse(
        status = status,
        headers = emptyMap(),
        body = body.encodeToByteArray(),
        url = "https://example.test/rest",
        elapsedMillis = 1,
    )

    private fun client(handler: suspend (FourDHttpRequest) -> FourDHttpResponse): FourDClient {
        val config = FourDClientConfigBuilder().apply {
            baseUrl = "https://example.test"
            session { persistCookies = false; persistSessionState = false }
        }.build()
        return FourDClient.create(
            config = config,
            transport = DelegateFourDTransport(handler),
            storage = InMemorySecureStorage(),
            cookieStore = InMemoryCookieStore(),
        )
    }

    @Test
    fun cacheFirstQueryReturnsPreviouslyCachedResultOffline() = runTest {
        var online = true
        val client = client { request ->
            check(online) { "The transport must not be called while reading a cached query" }
            response(
                """{"__entityModel":"Person","__COUNT":2,"__FIRST":0,"__SENT":2,"__ENTITIES":[{"__KEY":"1","__STAMP":1,"lastName":"A"},{"__KEY":"2","__STAMP":1,"lastName":"B"}]}""",
            )
        }
        val store = createFourDOfflineStore()
        val repository = FourDOfflineRepository(
            dataStore = client.dataStore,
            store = store,
            configuration = OfflineConfiguration(serverId = "server", mode = DataAccessMode.CACHE_FIRST),
        )
        val remote = repository.query("Person", queryOptions { top(10) })
        assertEquals(2, remote.entities.size)
        online = false
        val cached = repository.query("Person", queryOptions { top(10) })
        assertEquals(listOf("1", "2"), cached.entities.map { it.key })
        assertEquals(null, cached.nextPage())
        client.close()
    }

    @Test
    fun offlineCreateIsQueuedThenAppliedInOrder() = runTest {
        val requests = mutableListOf<String>()
        val client = client { request ->
            requests += "${request.method} ${request.url}"
            if (request.method == FourDHttpMethod.POST) {
                response("""{"__KEY":"42","__STAMP":1,"firstName":"Ada","lastName":"Lovelace"}""")
            } else {
                response("""{"__ENTITYSET":null}""")
            }
        }
        val store = createFourDOfflineStore()
        val repository = FourDOfflineRepository(
            dataStore = client.dataStore,
            store = store,
            configuration = OfflineConfiguration(serverId = "server", mode = DataAccessMode.OFFLINE_FIRST),
        )
        val entity = client.dataStore.newEntity("Person", JsonObject(emptyMap()))
        entity.set("firstName", "Ada")
        entity.set("lastName", "Lovelace")
        val outcome = repository.save(entity)
        assertTrue(outcome is OfflineSaveOutcome.Queued)
        assertEquals(1, store.mutations("server").size)
        assertTrue(requests.isEmpty())
        repository.synchronizer.push()
        assertEquals(1, requests.size)
        assertTrue(requests[0].startsWith("POST") && requests[0].contains("method=update"))
        assertTrue(store.mutations("server").isEmpty())
        assertNotNull(store.getEntity("server", "Person", "42"))
        client.close()
    }

    @Test
    fun conflictIsManualAndClientWinsRetriesWithFreshStamp() = runTest {
        var serverStamp = 2L
        val posts = mutableListOf<String>()
        val client = client { request ->
            when {
                request.method == FourDHttpMethod.GET && request.url.contains("Person(1)") -> response(
                    """{"__KEY":"1","__STAMP":$serverStamp,"firstName":"A","lastName":"Server"}""",
                )
                request.method == FourDHttpMethod.POST -> {
                    val body = request.body!!.decodeToString()
                    posts += body
                    val stamp = serverStamp + 1
                    serverStamp = stamp
                    response("""{"__KEY":"1","__STAMP":$stamp,"firstName":"A","lastName":"Client"}""")
                }
                else -> error("Unexpected request ${request.method} ${request.url}")
            }
        }
        val entity = client.dataStore.entityFromJson(
            "Person",
            Json.parseToJsonElement("""{"__KEY":"1","__STAMP":1,"firstName":"A","lastName":"Base"}""").jsonObject,
        )
        entity.set("lastName", "Client")
        val store = createFourDOfflineStore()
        val repository = FourDOfflineRepository(
            dataStore = client.dataStore,
            store = store,
            configuration = OfflineConfiguration(serverId = "server", mode = DataAccessMode.OFFLINE_FIRST),
        )
        val queued = repository.save(entity)
        assertTrue(queued is OfflineSaveOutcome.Queued)
        repository.synchronizer.push()
        val conflict = store.mutations("server").single()
        assertEquals(OfflineMutationStatus.CONFLICT, conflict.status)
        assertEquals(2L, conflict.serverEntity?.get("__STAMP")?.jsonPrimitive?.content?.toLong())
        assertTrue(posts.isEmpty())
        repository.synchronizer.resolveConflict(conflict.operationId, ConflictResolution.CLIENT_WINS)
        repository.synchronizer.push()
        assertEquals(1, posts.size)
        val sent = Json.parseToJsonElement(posts.single()).jsonObject
        assertEquals("2", sent["__STAMP"]?.jsonPrimitive?.content)
        assertEquals("Client", sent["lastName"]?.jsonPrimitive?.content)
        assertTrue(store.mutations("server").isEmpty())
        assertEquals(3L, store.getEntity("server", "Person", "1")?.stamp)
        client.close()
    }

    @Test
    fun ambiguousTransportFailureIsNotRetriedAutomatically() = runTest {
        var posts = 0
        val client = client { request ->
            if (request.method == FourDHttpMethod.POST) {
                posts++
                throw FourDException(FourDError.Transport("connection reset after sending the body"))
            }
            error("Unexpected request")
        }
        val store = createFourDOfflineStore()
        val repository = FourDOfflineRepository(
            dataStore = client.dataStore,
            store = store,
            configuration = OfflineConfiguration(serverId = "server", mode = DataAccessMode.OFFLINE_FIRST),
        )
        val entity = client.dataStore.newEntity("Person", JsonObject(emptyMap()))
        entity.set("firstName", "Ada")
        repository.save(entity)
        repository.synchronizer.push()
        val failed = store.mutations("server").single()
        assertEquals(OfflineMutationStatus.UNCERTAIN, failed.status)
        repository.synchronizer.retryFailed()
        assertEquals(1, posts)
        assertEquals(OfflineMutationStatus.UNCERTAIN, store.mutations("server").single().status)
        client.close()
    }
}
