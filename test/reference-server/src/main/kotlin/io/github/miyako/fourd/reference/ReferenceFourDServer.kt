package io.github.miyako.fourd.reference

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.miyako.fourd.core.FourDJson
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * In-memory 4D REST/ORDA test double implementing the subset exercised by this repository.
 * It is not a drop-in replacement for 4D Server. The default port is 19712.
 */
class ReferenceFourDServer(port: Int = defaultReferencePort()) : AutoCloseable {
    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", port), 0)
    private val sessions = ConcurrentHashMap.newKeySet<String>()
    private val classes = ConcurrentHashMap<String, ConcurrentHashMap<String, JsonObject>>()
    private val entitySets = ConcurrentHashMap<String, EntitySet>()
    private val locks = ConcurrentHashMap.newKeySet<String>()
    private val nextKey = ConcurrentHashMap<String, AtomicLong>()
    private val uploads = ConcurrentHashMap<String, ByteArray>()
    private val executor = Executors.newCachedThreadPool()

    val boundPort: Int get() = server.address.port

    init {
        seed()
        server.executor = executor
        server.createContext("/") { exchange -> handle(exchange) }
    }

    fun start(): ReferenceFourDServer {
        server.start()
        return this
    }

    override fun close() {
        server.stop(0)
        executor.shutdownNow()
    }

    private fun seed() {
        employees()["1"] = employee("1", "John", "Doe", 55000.0, 1, "1")
        employees()["2"] = employee("2", "Jane", "Smith", 62000.0, 1, null)
        employees()["3"] = employee("3", "Ada", "Lovelace", 90000.0, 1, null)
        departments()["1"] = JsonObject(
            mapOf(
                "__KEY" to JsonPrimitive("1"),
                "__STAMP" to JsonPrimitive(1),
                "__TIMESTAMP" to JsonPrimitive(1),
                "name" to JsonPrimitive("Engineering"),
            ),
        )
        nextKey["Employees"] = AtomicLong(4)
        nextKey["Departments"] = AtomicLong(2)
    }

    private fun employees(): ConcurrentHashMap<String, JsonObject> = classes.getOrPut("Employees") { ConcurrentHashMap() }
    private fun departments(): ConcurrentHashMap<String, JsonObject> = classes.getOrPut("Departments") { ConcurrentHashMap() }

    private fun employee(
        id: String,
        first: String,
        last: String,
        salary: Double,
        stamp: Long,
        departmentKey: String?,
    ): JsonObject = JsonObject(
        mapOf(
            "__KEY" to JsonPrimitive(id),
            "__STAMP" to JsonPrimitive(stamp),
            "__TIMESTAMP" to JsonPrimitive(System.currentTimeMillis()),
            "ID" to JsonPrimitive(id.toLongOrNull() ?: 0L),
            "firstName" to JsonPrimitive(first),
            "lastName" to JsonPrimitive(last),
            "salary" to JsonPrimitive(salary),
            "fullName" to JsonPrimitive("$first $last"),
            "department" to if (departmentKey != null) {
                JsonObject(
                    mapOf(
                        "__KEY" to JsonPrimitive(departmentKey),
                        "name" to JsonPrimitive("Engineering"),
                    ),
                )
            } else {
                JsonNull
            },
        ),
    )

    private fun catalogJson(): JsonObject = FourDJson.parseToJsonElement(CatalogFixture.CATALOG).jsonObject

    private fun handle(exchange: HttpExchange) {
        try {
            route(exchange)
        } catch (t: Throwable) {
            respond(exchange, 500, errorStatus("Internal test-server error: ${t.message}"))
        } finally {
            exchange.close()
        }
    }

    private fun route(exchange: HttpExchange) {
        val path = decodePath(exchange.requestURI.rawPath).removeSuffix("/").ifEmpty { "/" }
        val query = parseQuery(exchange.requestURI.rawQuery)

        when {
            path == "/rest/\$catalog" || path == "/rest/\$catalog/\$all" -> {
                if (exchange.requestMethod != "GET") {
                    respond(exchange, 405, errorStatus("Method not allowed"))
                } else {
                    respond(exchange, 200, catalogJson())
                }
            }
            path == "/rest/\$catalog/authentify" && exchange.requestMethod == "POST" -> authenticate(exchange)
            path == "/rest/\$info" -> {
                if (!authorised(exchange)) {
                    respond(exchange, 401, errorStatus("Not authenticated"))
                } else {
                    respond(exchange, 200, JsonObject(mapOf(
                        "result" to JsonObject(mapOf(
                            "session" to JsonPrimitive("ok"),
                            "user" to JsonPrimitive("admin"),
                            "server" to JsonPrimitive("fourd-reference"),
                        )),
                    )))
                }
            }
            path == "/rest/\$directory/logout" && exchange.requestMethod == "POST" -> logout(exchange)
            path == "/rest/\$upload" && exchange.requestMethod == "POST" -> upload(exchange)
            path == "/rest/\$entityset/\$release" && exchange.requestMethod == "POST" -> {
                if (!authorised(exchange)) {
                    respond(exchange, 401, errorStatus("Not authenticated"))
                } else {
                    releaseEntitySets(exchange)
                }
            }
            path.startsWith("/rest/") -> {
                if (!authorised(exchange)) {
                    respond(exchange, 401, errorStatus("Not authenticated"))
                } else {
                    handleRest(exchange, path, query)
                }
            }
            else -> respond(exchange, 404, errorStatus("Not found"))
        }
    }

    private fun authenticate(exchange: HttpExchange) {
        val body = parseJsonOrNull(exchange) ?: return respond(exchange, 400, errorStatus("Invalid JSON"))
        val credentials = when (body) {
            is JsonArray -> body.firstOrNull() as? JsonObject
            is JsonObject -> body
            else -> null
        }
        val username = credentials?.get("name")?.jsonPrimitive?.contentOrNull
        val password = credentials?.get("password")?.jsonPrimitive?.contentOrNull
        val expected = mapOf("admin" to "admin", "test" to "test")[username]
        if (username == null || password == null || expected != password) {
            respond(exchange, 401, errorStatus("Authentication failed"))
            return
        }
        val session = UUID.randomUUID().toString()
        sessions += session
        exchange.responseHeaders.add("Set-Cookie", "4DSID=$session; Path=/; HttpOnly; SameSite=Lax")
        respond(exchange, 200, JsonObject(mapOf(
            "result" to JsonPrimitive(true),
            "__STATUS" to JsonObject(mapOf(
                "status" to JsonPrimitive(0),
                "statusText" to JsonPrimitive("OK"),
                "success" to JsonPrimitive(true),
            )),
        )))
    }

    private fun logout(exchange: HttpExchange) {
        sessionId(exchange)?.let { sessions.remove(it) }
        exchange.responseHeaders.add("Set-Cookie", "4DSID=; Path=/; Max-Age=0; HttpOnly")
        respond(exchange, 200, successStatus())
    }

    private fun authorised(exchange: HttpExchange): Boolean = sessionId(exchange)?.let { it in sessions } == true

    private fun sessionId(exchange: HttpExchange): String? {
        val cookie = exchange.requestHeaders.getFirst("Cookie") ?: return null
        return cookie.split(';').map { it.trim() }.firstOrNull { it.startsWith("4DSID=") }?.substringAfter("4DSID=")
    }

    private fun handleRest(exchange: HttpExchange, path: String, query: Map<String, String>) {
        val rest = path.removePrefix("/rest/")
        val entitySet = Regex("^([^/]+)/\\\$entityset/([^/]+)$").find(rest)
        if (entitySet != null) {
            handleEntitySet(exchange, entitySet.groupValues[1], entitySet.groupValues[2], query)
            return
        }

        val entityPath = Regex("^([^/:]+)\\(([^)]*)\\)(?:/(.*))?$").find(rest)
        if (entityPath != null) {
            handleEntity(exchange, entityPath.groupValues[1], entityPath.groupValues[2], entityPath.groupValues[3], query)
            return
        }

        val attributeLookup = Regex("^([^/:]+):([^(]+)\\(([^)]*)\\)$").find(rest)
        if (attributeLookup != null) {
            val dataClass = attributeLookup.groupValues[1]
            val attribute = attributeLookup.groupValues[2]
            val value = attributeLookup.groupValues[3]
            val matches = store(dataClass)?.values?.filter { it[attribute]?.jsonPrimitive?.contentOrNull == value }.orEmpty()
            if (matches.isEmpty()) {
                respond(exchange, 404, errorStatus("No matching entity"))
            } else {
                respond(exchange, 200, matches.first())
            }
            return
        }

        val parts = rest.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) {
            respond(exchange, 404, errorStatus("Not found"))
            return
        }
        val dataClass = parts[0]
        val method = query["\$method"]
        val store = store(dataClass)
        if (store == null) {
            respond(exchange, 404, errorStatus("Unknown DataClass $dataClass"))
            return
        }
        if (exchange.requestMethod == "POST" && method == "update") {
            handleUpdate(exchange, dataClass, store)
            return
        }
        if (exchange.requestMethod == "POST" && method == "delete") {
            handleDeleteWhere(exchange, dataClass, store, query["\$filter"])
            return
        }
        if ((exchange.requestMethod == "POST" || exchange.requestMethod == "GET") && method == "entityset") {
            handleCreateEntitySet(exchange, dataClass, store, query)
            return
        }
        if (parts.size > 1) {
            handleFunction(exchange, dataClass, null, parts[1], store)
            return
        }
        if (exchange.requestMethod != "GET") {
            respond(exchange, 405, errorStatus("Method not allowed"))
            return
        }
        val filtered = selectAll(store, query["\$filter"], query["\$orderby"])
        val page = page(filtered, query["\$top"], query["\$skip"])
        respond(exchange, 200, selectionJson(dataClass, page, null, filtered.size, query["\$skip"]?.toIntOrNull() ?: 0))
    }

    private fun handleEntity(
        exchange: HttpExchange,
        dataClass: String,
        key: String,
        suffix: String,
        query: Map<String, String>,
    ) {
        val store = store(dataClass)
        if (store == null) {
            respond(exchange, 404, errorStatus("Unknown DataClass $dataClass"))
            return
        }
        val entity = store[key]
        if (query.containsKey("\$lock") && exchange.requestMethod == "POST") {
            if (entity == null) {
                respond(exchange, 404, errorStatus("Not found"))
                return
            }
            if (query["\$lock"].equals("true", ignoreCase = true)) {
                locks += "$dataClass:$key"
            } else {
                locks -= "$dataClass:$key"
            }
            respond(exchange, 200, successStatus())
            return
        }
        if (suffix.isNotBlank()) {
            if (suffix.startsWith("\$entityset")) {
                respond(exchange, 404, errorStatus("Not found"))
                return
            }
            val method = query["\$method"]
            if (method == "delete" && exchange.requestMethod == "POST") {
                if (entity == null) {
                    respond(exchange, 404, errorStatus("Not found"))
                } else {
                    store.remove(key)
                    respond(exchange, 200, successStatus())
                }
                return
            }
            handleFunction(exchange, dataClass, key, suffix, store)
            return
        }
        val method = query["\$method"]
        if (method == "delete" && exchange.requestMethod == "POST") {
            if (entity == null) {
                respond(exchange, 404, errorStatus("Not found"))
            } else {
                store.remove(key)
                respond(exchange, 200, successStatus())
            }
            return
        }
        if (exchange.requestMethod != "GET") {
            respond(exchange, 405, errorStatus("Method not allowed"))
            return
        }
        if (entity == null) {
            respond(exchange, 404, errorStatus("Not found"))
            return
        }
        respond(exchange, 200, entity)
    }

    private fun handleUpdate(
        exchange: HttpExchange,
        dataClass: String,
        store: ConcurrentHashMap<String, JsonObject>,
    ) {
        val body = parseJsonOrNull(exchange) ?: return respond(exchange, 400, errorStatus("Invalid JSON"))
        if (body is JsonArray) {
            val results = body.map { item ->
                if (item is JsonObject) updateOne(dataClass, store, item) else errorStatus("Entity must be an object")
            }
            respond(exchange, 200, JsonArray(results))
        } else if (body is JsonObject) {
            respond(exchange, 200, updateOne(dataClass, store, body))
        } else {
            respond(exchange, 400, errorStatus("Invalid JSON"))
        }
    }

    private fun updateOne(
        dataClass: String,
        store: ConcurrentHashMap<String, JsonObject>,
        input: JsonObject,
    ): JsonObject {
        val key = input["__KEY"]?.jsonPrimitive?.contentOrNull
        if (key == null) {
            val newKey = nextKey.getOrPut(dataClass) { AtomicLong(1) }.getAndIncrement().toString()
            val merged = mergeFields(JsonObject(emptyMap()), input, dataClass, newKey, 1L)
            store[newKey] = merged
            return merged
        }
        val current = store[key]
        if (current == null) {
            return errorStatus("Entity $dataClass($key) was not found", status = 4)
        }
        val stamp = input["__STAMP"]?.jsonPrimitive?.contentOrNull?.toLongOrNull()
        if (stamp == null) {
            return errorStatus("An update requires __STAMP", status = 1)
        }
        val currentStamp = current["__STAMP"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L
        if (stamp != currentStamp) {
            val conflict = current.toMutableMap()
            conflict["__STATUS"] = JsonObject(mapOf(
                "status" to JsonPrimitive(2),
                "statusText" to JsonPrimitive("Stamp has changed"),
                "success" to JsonPrimitive(false),
            ))
            return JsonObject(conflict)
        }
        val merged = mergeFields(current, input, dataClass, key, currentStamp + 1)
        store[key] = merged
        return merged
    }

    private fun mergeFields(
        current: JsonObject,
        input: JsonObject,
        dataClass: String,
        key: String,
        stamp: Long,
    ): JsonObject {
        val merged = current.toMutableMap()
        for ((name, value) in input) {
            if (name.startsWith("__")) continue
            if (name == "fullName") continue
            if (name == "department" && dataClass == "Departments") continue
            merged[name] = value
        }
        merged["__KEY"] = JsonPrimitive(key)
        merged["__STAMP"] = JsonPrimitive(stamp)
        merged["__TIMESTAMP"] = JsonPrimitive(System.currentTimeMillis())
        if (dataClass == "Employees") {
            merged["ID"] = JsonPrimitive(key.toLongOrNull() ?: 0L)
            val first = merged["firstName"]?.jsonPrimitive?.contentOrNull.orEmpty()
            val last = merged["lastName"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (first.isNotEmpty() || last.isNotEmpty()) merged["fullName"] = JsonPrimitive("$first $last".trim())
        }
        return JsonObject(merged)
    }

    private fun handleDeleteWhere(
        exchange: HttpExchange,
        dataClass: String,
        store: ConcurrentHashMap<String, JsonObject>,
        filter: String?,
    ) {
        val keys = store.values.filter { matches(it, filter) }.mapNotNull { it["__KEY"]?.jsonPrimitive?.contentOrNull }
        keys.forEach { store.remove(it) }
        respond(exchange, 200, JsonObject(mapOf(
            "__COUNT" to JsonPrimitive(keys.size),
            "__STATUS" to successObject(),
        )))
    }

    private fun handleCreateEntitySet(
        exchange: HttpExchange,
        dataClass: String,
        store: ConcurrentHashMap<String, JsonObject>,
        query: Map<String, String>,
    ) {
        val selected = selectAll(store, query["\$filter"], query["\$orderby"])
        val id = UUID.randomUUID().toString()
        entitySets[id] = EntitySet(dataClass, selected.mapNotNull { it["__KEY"]?.jsonPrimitive?.contentOrNull })
        val page = page(selected, query["\$top"], query["\$skip"])
        respond(
            exchange,
            200,
            selectionJson(dataClass, page, "/rest/$dataClass/\$entityset/$id", selected.size, query["\$skip"]?.toIntOrNull() ?: 0),
        )
        exchange.close()
    }

    private fun releaseEntitySets(exchange: HttpExchange) {
        val body = parseJsonOrNull(exchange) as? JsonArray
        body?.forEach { element -> entitySets.remove(element.jsonPrimitive.contentOrNull.orEmpty()) }
        respond(exchange, 200, successStatus())
    }

    private fun handleEntitySet(
        exchange: HttpExchange,
        dataClass: String,
        id: String,
        query: Map<String, String>,
    ) {
        val store = store(dataClass)
        if (store == null) {
            respond(exchange, 404, errorStatus("Unknown DataClass $dataClass"))
            return
        }
        val set = entitySets[id] ?: return respond(exchange, 404, errorStatus("Entity set not found"))
        if (exchange.requestMethod != "GET") {
            respond(exchange, 405, errorStatus("Method not allowed"))
            return
        }
        val entities = set.keys.mapNotNull { store[it] }
        val page = page(entities, query["\$top"], query["\$skip"])
        respond(
            exchange,
            200,
            selectionJson(dataClass, page, "/rest/$dataClass/\$entityset/$id", entities.size, query["\$skip"]?.toIntOrNull() ?: 0),
        )
    }

    private fun handleFunction(
        exchange: HttpExchange,
        dataClass: String,
        key: String?,
        function: String,
        store: ConcurrentHashMap<String, JsonObject>,
    ) {
        if (exchange.requestMethod != "POST" && exchange.requestMethod != "GET") {
            respond(exchange, 405, errorStatus("Method not allowed"))
            return
        }
        if (key != null && store[key] == null) {
            respond(exchange, 404, errorStatus("Not found"))
            return
        }
        val args = parseJsonOrNull(exchange) as? JsonArray ?: JsonArray(emptyList())
        val result: JsonElement = when (function) {
            "echo" -> args.firstOrNull() ?: JsonNull
            "getFullName" -> {
                val entity = key?.let { store[it] }
                JsonPrimitive(entity?.get("fullName")?.jsonPrimitive?.contentOrNull.orEmpty())
            }
            "sum" -> JsonPrimitive(args.sumOf { (it as? JsonPrimitive)?.doubleOrNull ?: 0.0 })
            else -> JsonObject(mapOf("function" to JsonPrimitive(function), "arguments" to args))
        }
        respond(exchange, 200, JsonObject(mapOf("result" to result)))
    }

    private fun upload(exchange: HttpExchange) {
        val bytes = exchange.requestBody.readBytes()
        val id = UUID.randomUUID().toString()
        uploads[id] = bytes
        respond(exchange, 200, JsonObject(mapOf("ID" to JsonPrimitive(id))))
    }

    private fun selectAll(
        store: ConcurrentHashMap<String, JsonObject>,
        filter: String?,
        orderBy: String?,
    ): List<JsonObject> {
        var list = store.values.sortedBy { it["__KEY"]?.jsonPrimitive?.contentOrNull?.toLongOrNull() ?: 0L }
        if (!filter.isNullOrBlank()) list = list.filter { matches(it, filter) }
        if (!orderBy.isNullOrBlank()) {
            val clause = orderBy.trim().trim('"').substringBefore(',')
            val parts = clause.trim().split(Regex("\\s+"))
            val field = parts[0]
            val descending = parts.getOrNull(1)?.equals("desc", ignoreCase = true) == true
            val comparator = compareBy<JsonObject> { it[field]?.jsonPrimitive?.contentOrNull ?: "" }
            list = if (descending) list.sortedWith(comparator.reversed()) else list.sortedWith(comparator)
        }
        return list
    }

    private fun page(entities: List<JsonObject>, top: String?, skip: String?): List<JsonObject> {
        val offset = skip?.toIntOrNull()?.coerceAtLeast(0) ?: 0
        val limit = top?.toIntOrNull()?.coerceAtLeast(0) ?: Int.MAX_VALUE
        return entities.drop(offset).take(limit)
    }

    private fun selectionJson(
        dataClass: String,
        entities: List<JsonObject>,
        entitySetUri: String?,
        total: Int = entities.size,
        first: Int = 0,
    ): JsonObject {
        val map = mutableMapOf<String, JsonElement>(
            "__entityModel" to JsonPrimitive(dataClass),
            "__COUNT" to JsonPrimitive(total),
            "__SENT" to JsonPrimitive(entities.size),
            "__FIRST" to JsonPrimitive(first),
            "__ENTITIES" to JsonArray(entities),
        )
        if (entitySetUri != null) {
            map["__ENTITYSET"] = JsonPrimitive(entitySetUri)
            map["__DATASET"] = JsonPrimitive("entityset")
        }
        return JsonObject(map)
    }

    private fun matches(entity: JsonObject, filter: String?): Boolean {
        if (filter.isNullOrBlank()) return true
        val expression = filter.trim().trim('"')
        val match = Regex("""^\s*([A-Za-z_][A-Za-z0-9_]*)\s*(>=|<=|=|>|<)\s*(.+?)\s*$""").find(expression) ?: return true
        val field = match.groupValues[1]
        val op = match.groupValues[2]
        val raw = match.groupValues[3].trim().trim('"').trim('\'')
        val actual = entity[field]?.jsonPrimitive?.contentOrNull ?: return false
        val left = actual.toDoubleOrNull()
        val right = raw.toDoubleOrNull()
        return if (left != null && right != null) {
            when (op) {
                ">" -> left > right
                ">=" -> left >= right
                "<" -> left < right
                "<=" -> left <= right
                else -> left == right
            }
        } else {
            when (op) {
                "=" -> actual == raw
                ">" -> actual > raw
                ">=" -> actual >= raw
                "<" -> actual < raw
                "<=" -> actual <= raw
                else -> false
            }
        }
    }

    private fun store(dataClass: String): ConcurrentHashMap<String, JsonObject>? =
        if (dataClass == "Employees" || dataClass == "Departments") classes.getOrPut(dataClass) { ConcurrentHashMap() } else null

    private fun parseJsonOrNull(exchange: HttpExchange): JsonElement? {
        val text = exchange.requestBody.readBytes().decodeToString()
        if (text.isBlank()) return null
        return runCatching { FourDJson.parseToJsonElement(text) }.getOrNull()
    }

    private fun parseQuery(raw: String?): Map<String, String> {
        if (raw.isNullOrEmpty()) return emptyMap()
        return raw.split('&').mapNotNull { pair ->
            if (pair.isEmpty()) return@mapNotNull null
            val index = pair.indexOf('=')
            val key = URLDecoder.decode(if (index >= 0) pair.substring(0, index) else pair, Charsets.UTF_8)
            val value = URLDecoder.decode(if (index >= 0) pair.substring(index + 1) else "", Charsets.UTF_8)
            key to value
        }.toMap()
    }

    private fun decodePath(raw: String): String = URLDecoder.decode(raw, Charsets.UTF_8)

    private fun successObject(): JsonObject = JsonObject(mapOf(
        "status" to JsonPrimitive(0),
        "statusText" to JsonPrimitive("OK"),
        "success" to JsonPrimitive(true),
    ))

    private fun successStatus(): JsonObject = JsonObject(mapOf("__STATUS" to successObject()))

    private fun errorStatus(message: String, status: Int = -1): JsonObject = JsonObject(mapOf(
        "__STATUS" to JsonObject(mapOf(
            "status" to JsonPrimitive(status),
            "statusText" to JsonPrimitive(message),
            "success" to JsonPrimitive(false),
        )),
    ))

    private fun respond(exchange: HttpExchange, status: Int, body: JsonElement) {
        val bytes = FourDJson.encodeToString(JsonElement.serializer(), body).encodeToByteArray()
        exchange.responseHeaders.set("Content-Type", "application/json; charset=utf-8")
        exchange.sendResponseHeaders(status, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }

    private data class EntitySet(val dataClass: String, val keys: List<String>)
}

private fun defaultReferencePort(): Int =
    System.getenv("FOURD_REFERENCE_PORT")?.toIntOrNull()
        ?: System.getProperty("fourd.reference.port")?.toIntOrNull()
        ?: 19712
