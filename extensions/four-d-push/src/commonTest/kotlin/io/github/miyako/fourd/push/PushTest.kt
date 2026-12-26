package io.github.miyako.fourd.push

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PushTest {
    @Test
    fun parsesFcmPayloadAndResolvesEntityRoute() {
        val json = Json.parseToJsonElement(
            """
            {"notification":{"title":"Order","body":"Ready"},
             "data":{"fourd":"fourd://Orders(42)?action=edit","sync":"true"}}
            """.trimIndent(),
        ).jsonObject
        val notification = FourDPushPayloadParser.parse(json)
        assertEquals("Order", notification.title)
        assertEquals("Ready", notification.body)
        val route = FourDPushRouter.route(notification)
        assertEquals("Orders", route.deepLink?.dataClass)
        assertEquals("42", route.deepLink?.entityKey)
        assertEquals("edit", route.deepLink?.action)
        assertTrue(route.shouldSynchronize)
    }

    @Test
    fun parsesApsPayloadWithCustomRouteKeys() {
        val json = Json.parseToJsonElement(
            """
            {"aps":{"alert":{"title":"New","body":"Assigned"}},
             "fourd_dataClass":"Orders","fourd_entityKey":"7","action":"view"}
            """.trimIndent(),
        ).jsonObject
        val notification = FourDPushPayloadParser.parse(json)
        assertEquals("New", notification.title)
        assertEquals("Assigned", notification.body)
        val route = FourDPushRouter.route(notification)
        assertEquals("Orders", route.deepLink?.dataClass)
        assertEquals("7", route.deepLink?.entityKey)
        assertFalse(route.shouldSynchronize)
        assertNull(FourDPushRouter.route(notification).deepLink?.parameters?.get("sync"))
    }

    @Test
    fun handlerSynchronizesBeforeDeliveringRoute() = runTest {
        val calls = mutableListOf<String>()
        val handler = FourDPushNotificationHandler(
            onRoute = { calls += "route" },
            onSynchronize = { calls += "sync" },
        )
        val notification = FourDPushNotification(
            data = mapOf("fourd_dataClass" to "Orders", "fourd_entityKey" to "1", "sync" to "true"),
        )
        handler.handle(notification)
        assertEquals(listOf("sync", "route"), calls)
    }
}
