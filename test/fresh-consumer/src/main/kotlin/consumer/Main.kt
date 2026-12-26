package consumer

import io.github.miyako.fourd.FourDClient
import io.github.miyako.fourd.create
import io.github.miyako.fourd.orda.DeleteResult
import io.github.miyako.fourd.orda.SaveResult
import io.github.miyako.fourd.rest.queryOptions
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject

/**
 * Consumer-side smoke test. It imports only the published SDK artifacts from Maven Local
 * and exercises the same public API a new application would use.
 */
fun main() = runBlocking {
    val baseUrl = System.getenv("FOURD_BASE_URL") ?: "http://127.0.0.1:19712"
    val username = System.getenv("FOURD_USERNAME") ?: "admin"
    val password = System.getenv("FOURD_PASSWORD") ?: "admin"

    val client = FourDClient.create {
        this.baseUrl = baseUrl
        allowInsecureHttp = true
    }
    try {
        client.authenticateGuest()
        client.login(username, password)

        val catalog = client.catalog()
        println("Consumer catalog: ${catalog.dataClasses.keys.sorted()}")

        val employees = client.dataClass("Employees")
        val before = employees.query(queryOptions { top(3) })
        println("Consumer query: ${before.entities.size} row(s), count=${before.count}")

        val created = employees.create(
            JsonObject(
                mapOf(
                    "firstName" to kotlinx.serialization.json.JsonPrimitive("Consumer"),
                    "lastName" to kotlinx.serialization.json.JsonPrimitive("Check"),
                    "salary" to kotlinx.serialization.json.JsonPrimitive(1.0),
                ),
            ),
        )
        val saved = created.save()
        check(saved is SaveResult.Saved) { "Consumer create failed: $saved" }
        println("Consumer created key=${saved.entity.key} stamp=${saved.entity.stamp}")

        val deleted = employees.delete(saved.entity.key!!, saved.entity.stamp)
        check(deleted is DeleteResult.Deleted) { "Consumer delete failed: $deleted" }
        println("Consumer deleted key=${deleted.key}")
    } finally {
        client.close()
    }
}
