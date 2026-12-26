package io.github.miyako.fourd.push

import io.github.miyako.fourd.core.FourDDeepLink
import io.github.miyako.fourd.core.FourDDeepLinkParser
import io.github.miyako.fourd.core.FourDSecureStorage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

enum class FourDPushProvider { APNS, FCM }

/** Device identity and application metadata sent to an application-defined registration endpoint. */
data class FourDDevice(
    val deviceId: String,
    val platform: String,
    val pushToken: String? = null,
    val appVersion: String? = null,
    val locale: String? = null,
    val model: String? = null,
    val attributes: Map<String, String> = emptyMap(),
)

/** Application-defined registration contract. 4D REST has no verified standard push endpoint. */
interface FourDDeviceRegistration {
    suspend fun register(device: FourDDevice)
    suspend fun unregister()
    suspend fun updatePushToken(token: String)
}

/** Callback implementation for applications that already own their backend registration calls. */
class CallbackFourDDeviceRegistration(
    private val onRegister: suspend (FourDDevice) -> Unit,
    private val onUnregister: suspend () -> Unit,
    private val onUpdatePushToken: suspend (String) -> Unit,
) : FourDDeviceRegistration {
    override suspend fun register(device: FourDDevice) = onRegister(device)
    override suspend fun unregister() = onUnregister()
    override suspend fun updatePushToken(token: String) = onUpdatePushToken(token)
}

/** Parsed notification, independent of APNs/FCM SDK types. */
data class FourDPushNotification(
    val title: String? = null,
    val body: String? = null,
    val deepLink: String? = null,
    val data: Map<String, String> = emptyMap(),
    val raw: JsonObject = JsonObject(emptyMap()),
)

data class FourDPushRoute(
    val deepLink: FourDDeepLink? = null,
    val shouldSynchronize: Boolean = false,
    val notification: FourDPushNotification,
)

/**
 * Decodes the common FCM (`notification`/`data`) and APNs (`aps.alert`, custom keys) shapes.
 * Server-side payload conventions vary; unrecognised keys remain available in [FourDPushNotification.data].
 */
object FourDPushPayloadParser {
    fun parse(json: JsonObject): FourDPushNotification {
        val aps = json["aps"] as? JsonObject
        val alert = aps?.get("alert")
        val alertObject = alert as? JsonObject
        val fcm = json["notification"] as? JsonObject
        val dataObject = json["data"] as? JsonObject

        val title = fcm?.string("title") ?: alertObject?.string("title") ?: (alert as? JsonPrimitive)?.contentOrNull?.let { null }
        val body = fcm?.string("body") ?: alertObject?.string("body") ?: (alert as? JsonPrimitive)?.contentOrNull
        val data = LinkedHashMap<String, String>()
        dataObject?.forEach { (key, value) -> data[key] = value.asString() }
        json.forEach { (key, value) ->
            if (key != "aps" && key != "notification" && key != "data") data[key] = value.asString()
        }
        val deepLink = data["fourd"] ?: data["deepLink"] ?: data["fourd_url"] ?: json.string("fourd_url")
        return FourDPushNotification(
            title = title,
            body = body,
            deepLink = deepLink,
            data = data,
            raw = json,
        )
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.contentOrNull

    private fun JsonElement.asString(): String = when (this) {
        is JsonPrimitive -> contentOrNull ?: toString()
        is JsonObject -> toString()
        is JsonArray -> toString()
    }
}

/** Converts a notification into an application route without requiring Compose. */
object FourDPushRouter {
    fun route(notification: FourDPushNotification): FourDPushRoute {
        val fromUrl = notification.deepLink?.let { FourDDeepLinkParser.parse(it) }
        val dataClass = notification.data["fourd_dataClass"] ?: notification.data["dataClass"]
        val entityKey = notification.data["fourd_entityKey"] ?: notification.data["entityKey"]
        val action = notification.data["action"] ?: notification.data["fourd_action"]
        val link = fromUrl ?: if (dataClass != null || entityKey != null) {
            FourDDeepLink(dataClass, entityKey, action, notification.data)
        } else {
            null
        }
        val sync = notification.data["sync"] ?: notification.data["fourd_sync"]
        return FourDPushRoute(
            deepLink = link,
            shouldSynchronize = sync == "true" || sync == "1",
            notification = notification,
        )
    }
}

/** Handles a notification: optionally synchronizes first, then delivers the route. */
class FourDPushNotificationHandler(
    private val onRoute: suspend (FourDPushRoute) -> Unit,
    private val onSynchronize: (suspend () -> Unit)? = null,
) {
    suspend fun handle(notification: FourDPushNotification) {
        val route = FourDPushRouter.route(notification)
        if (route.shouldSynchronize) onSynchronize?.invoke()
        onRoute(route)
    }
}

/**
 * Persists the last device token securely and forwards registration changes. Token
 * registration with APNs/FCM themselves stays in platform code because it requires OS APIs.
 */
class FourDPushTokenManager(
    private val storage: FourDSecureStorage,
    private val registration: FourDDeviceRegistration,
    private val namespace: String = "push",
) {
    private fun tokenKey(deviceId: String): String = "$namespace.token.$deviceId"

    suspend fun currentToken(deviceId: String): String? = storage.read(tokenKey(deviceId))

    suspend fun setToken(deviceId: String, token: String) {
        storage.write(tokenKey(deviceId), token)
        registration.updatePushToken(token)
    }

    suspend fun register(device: FourDDevice, token: String? = null) {
        val resolved = if (token != null) device.copy(pushToken = token) else device
        if (token != null) storage.write(tokenKey(device.deviceId), token)
        registration.register(resolved)
    }

    suspend fun unregister(deviceId: String) {
        storage.delete(tokenKey(deviceId))
        registration.unregister()
    }
}
