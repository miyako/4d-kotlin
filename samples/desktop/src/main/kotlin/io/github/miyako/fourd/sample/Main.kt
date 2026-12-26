package io.github.miyako.fourd.sample

import io.github.miyako.fourd.FourDClient
import io.github.miyako.fourd.core.FourDClientConfigBuilder
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.core.InMemorySecureStorage
import io.github.miyako.fourd.create
import io.github.miyako.fourd.orda.SaveResult
import io.github.miyako.fourd.rest.QueryOptions
import io.github.miyako.fourd.rest.SortOrder
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Non-interactive desktop/terminal sample. It demonstrates connecting, force login,
 * querying, creating, updating, resolving a stamp conflict, and deleting.
 *
 * Environment:
 * - FOURD_BASE_URL (default http://127.0.0.1:19712)
 * - FOURD_USERNAME / FOURD_PASSWORD (default admin/admin)
 */
fun main() = runBlocking {
    val baseUrl = System.getenv("FOURD_BASE_URL") ?: "http://127.0.0.1:19712"
    val username = System.getenv("FOURD_USERNAME") ?: "admin"
    val password = System.getenv("FOURD_PASSWORD") ?: "admin"

    val config = FourDClientConfigBuilder().apply {
        this.baseUrl = baseUrl
        allowInsecureHttp = baseUrl.startsWith("http://")
        session {
            persistCookies = false
            persistSessionState = false
        }
    }.build()
    val client = FourDClient.create(config = config, storage = InMemorySecureStorage())

    try {
        // Force-login flow: the guest request creates the session before authentify.
        val guest = client.authenticateGuest()
        check(guest.isSuccess) { "Guest session request failed" }
        val login = client.login(username, password)
        check(login.isSuccess) { "Login failed: ${login}" }

        val employees = client.dataClass("Employees")
        println("Connected to $baseUrl as $username")
        println("Catalog data classes: ${client.catalog().dataClassNames()}")
        println("Catalog key attribute: ${employees.descriptor()?.primaryKey}")

        val page = employees.query(
            QueryOptions(
                orderBy = listOf(io.github.miyako.fourd.rest.OrderClause("lastName", SortOrder.ASCENDING)),
                top = 5,
            ),
        )
        println("First ${page.entities.size} of ${page.count} employees:")
        page.entities.forEach { entity ->
            println("  ${entity.key}: ${entity.get("fullName")?.jsonPrimitive?.contentOrNull}")
        }

        val created = employees.create(
            JsonObject(
                mapOf(
                    "firstName" to JsonPrimitive("Terminal"),
                    "lastName" to JsonPrimitive("Sample"),
                    "salary" to JsonPrimitive(64000),
                ),
            ),
        )
        val createResult = created.save()
        val saved = createResult as? SaveResult.Saved
            ?: error("Create was not accepted: $createResult")
        println("Created ${saved.entity.key} with stamp ${saved.entity.stamp}")

        val staleCopy = employees.get(saved.entity.key!!)
        saved.entity.set("salary", JsonPrimitive(65000))
        val updated = saved.entity.save() as? SaveResult.Saved ?: error("Update failed")
        println("Updated to stamp ${updated.entity.stamp}")

        staleCopy.set("firstName", JsonPrimitive("Stale"))
        val conflict = staleCopy.save()
        val conflictLabel = if (conflict is SaveResult.Conflict) "conflict detected" else conflict::class.simpleName
        println("Stale copy save: $conflictLabel")

        updated.entity.delete()
        println("Deleted ${updated.entity.key}")
    } catch (e: FourDException) {
        System.err.println("4D request failed: ${e.error.message}")
        kotlin.system.exitProcess(1)
    } finally {
        client.close()
    }
}
