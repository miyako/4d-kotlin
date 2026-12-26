package consumer

import io.github.miyako.fourd.FourDClient
import io.github.miyako.fourd.create
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.orda.DeleteResult
import io.github.miyako.fourd.orda.LockResult
import io.github.miyako.fourd.orda.SaveResult
import io.github.miyako.fourd.rest.SortOrder
import io.github.miyako.fourd.rest.queryOptions
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive

/**
 * Runs a compact compatibility pass against an actual 4D REST server. This is not the
 * reference test double: set FOURD_BASE_URL and the test credentials for the fixture in
 * test/fourd-server (or another disposable project with the same schema).
 */
fun main() = runBlocking {
    val baseUrl = System.getenv("FOURD_BASE_URL") ?: "http://127.0.0.1:19712"
    val username = System.getenv("FOURD_USERNAME") ?: "admin"
    val password = System.getenv("FOURD_PASSWORD") ?: "admin"

    val client = FourDClient.create {
        this.baseUrl = baseUrl
        allowInsecureHttp = true
        session {
            persistCookies = false
            persistSessionState = false
        }
    }
    var createdKey: String? = null
    try {
        val probe = FourDClient.create {
            this.baseUrl = baseUrl
            allowInsecureHttp = true
            session {
                persistCookies = false
                persistSessionState = false
            }
        }
        try {
            val rejected = runCatching { probe.dataClass("Employees").query() }.exceptionOrNull()
            check(rejected is FourDException) { "force login did not reject an unauthenticated query" }
        } finally {
            probe.close()
        }
        println("Live 4D: force login rejected guest data access")

        check(client.authenticateGuest().isSuccess)
        check(client.login(username, password).isSuccess)
        println("Live 4D: authenticateGuest + authentify succeeded")

        val catalog = client.catalog(refresh = true)
        check(catalog.dataClassNames().toSet().containsAll(setOf("Employees", "Departments"))) {
            "catalog was ${catalog.dataClassNames()}"
        }
        check(catalog.dataClass("Employees")?.attribute("fullName") != null) {
            "computed fullName attribute missing from catalog"
        }
        println("Live 4D: catalog discovery and computed attribute descriptor succeeded")

        val employees = client.dataClass("Employees")
        val filtered = employees.query(queryOptions {
            filterRaw("salary>=60000")
            orderBy("lastName", SortOrder.DESCENDING)
            top(1)
        })
        check(filtered.count == 2L) { "filtered count was ${filtered.count}" }
        check(filtered.entities.single().get("lastName")?.jsonPrimitive?.content == "Smith")
        println("Live 4D: filter + order + top succeeded")

        val lookup = employees.getByAttribute("lastName", "Doe")
        check(lookup?.key == "1") { "getByAttribute returned ${lookup?.key}" }
        check(lookup.get("fullName")?.jsonPrimitive?.content == "John Doe")
        println("Live 4D: attribute lookup and computed attribute value succeeded")

        val created = employees.create(
            JsonObject(
                mapOf(
                    "firstName" to JsonPrimitive("Live"),
                    "lastName" to JsonPrimitive("Check"),
                    "salary" to JsonPrimitive(1.0),
                ),
            ),
        )
        val createdSaved = created.save()
        check(createdSaved is SaveResult.Saved) { "create failed: $createdSaved" }
        createdKey = createdSaved.entity.key
        val originalStamp = createdSaved.entity.stamp
        check(originalStamp != null) { "create returned no stamp" }

        createdSaved.entity.set("salary", JsonPrimitive(2.0))
        val updated = createdSaved.entity.save()
        check(updated is SaveResult.Saved) { "update failed: $updated" }
        check(updated.entity.stamp != originalStamp) { "stamp did not change after update" }
        println("Live 4D: stamped create/update succeeded")

        val first = employees.get(createdKey!!)
        val second = employees.get(createdKey)
        first.set("firstName", JsonPrimitive("First"))
        check(first.save() is SaveResult.Saved)
        second.set("firstName", JsonPrimitive("Second"))
        val conflict = second.save()
        check(conflict is SaveResult.Conflict) { "stale write was not a conflict: $conflict" }
        println("Live 4D: stale __STAMP write produced SaveResult.Conflict")

        val locked = employees.get(createdKey).lock()
        check(locked == LockResult.Locked(true)) { "lock failed: $locked" }
        val unlocked = employees.get(createdKey).unlock()
        check(unlocked == LockResult.Locked(true)) { "unlock failed: $unlocked" }
        println("Live 4D: entity lock/unlock succeeded")

        val sum = employees.call("sum", JsonArray(listOf(JsonPrimitive(2), JsonPrimitive(3))))
        check(sum?.jsonPrimitive?.double == 5.0) { "dataclass function returned $sum" }
        val fullName = employees.callEntity("1", "getFullName", JsonArray(emptyList()))
        check(fullName?.jsonPrimitive?.content == "John Doe") { "entity function returned $fullName" }
        println("Live 4D: dataclass and entity functions succeeded")

        val page = employees.query(queryOptions {
            createEntitySet(timeoutSeconds = 600)
            top(2)
        })
        check(page.entitySet != null) { "entity set was not created" }
        val next = page.nextPage()
        check(next != null && next.entities.size == 2) {
            "entity set paging returned ${next?.entities?.size} rows"
        }
        check(page.release()) { "entity set release failed" }
        println("Live 4D: entity set paging and root-level release succeeded")

        val deleted = employees.delete(createdKey, employees.get(createdKey).stamp)
        check(deleted is DeleteResult.Deleted) { "delete failed: $deleted" }
        createdKey = null
        println("Live 4D: stamped delete succeeded")

        val rawResponse = client.raw.get("Employees", mapOf("\$top" to "1"))
        check(rawResponse.status == 200 && rawResponse.json != null)
        println("Live 4D: raw REST escape hatch succeeded")

        println("Live 4D compatibility pass: OK")
    } finally {
        if (createdKey != null) {
            runCatching { client.dataClass("Employees").delete(createdKey) }
        }
        client.close()
    }
}
