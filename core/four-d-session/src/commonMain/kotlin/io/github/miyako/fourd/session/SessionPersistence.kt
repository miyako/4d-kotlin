package io.github.miyako.fourd.session

import io.github.miyako.fourd.core.FourDSecureStorage
import io.github.miyako.fourd.core.FourDJson
import io.github.miyako.fourd.transport.FourDCookieStore
import io.github.miyako.fourd.transport.StoredCookie
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
private data class PersistedSessionState(
    val username: String? = null,
    val info: JsonElement? = null,
    val state: String,
)

class SessionPersistence(
    private val storage: FourDSecureStorage,
    private val namespace: String,
    private val enabled: Boolean,
) {
    private val key = "fourd.session.$namespace.state"

    suspend fun save(state: SessionState) {
        if (!enabled) return
        val persisted = when (state) {
            is SessionState.Authenticated -> PersistedSessionState(state.username, state.info, "authenticated")
            SessionState.Guest -> PersistedSessionState(null, null, "guest")
            else -> return clear()
        }
        storage.write(key, FourDJson.encodeToString(PersistedSessionState.serializer(), persisted))
    }

    suspend fun load(): SessionState? {
        if (!enabled) return null
        val raw = storage.read(key) ?: return null
        return runCatching {
            val persisted = FourDJson.decodeFromString(PersistedSessionState.serializer(), raw)
            when (persisted.state) {
                "authenticated" -> SessionState.Authenticated(
                    username = persisted.username,
                    info = persisted.info as? JsonObject,
                )
                "guest" -> SessionState.Guest
                else -> null
            }
        }.getOrNull()
    }

    suspend fun clear() {
        storage.delete(key)
    }
}

/**
 * Persistent cookie store backed by [FourDSecureStorage]. Wire the same instance into
 * the transport and authentication so there is only one cookie lifecycle.
 */
class PersistentFourDCookieStore(
    private val storage: FourDSecureStorage,
    private val namespace: String = "default",
) : FourDCookieStore {
    @Serializable
    private data class Snapshot(
        val origin: String,
        val cookies: List<StoredCookie>,
    )

    private fun key(origin: String): String {
        val hex = origin.encodeToByteArray().joinToString("") { byte ->
            val value = byte.toInt() and 0xFF
            "0123456789abcdef"[(value shr 4) and 0x0F].toString() + "0123456789abcdef"[value and 0x0F]
        }
        return "fourd.session.$namespace.cookies.$hex"
    }

    override suspend fun load(origin: String): List<StoredCookie> {
        val raw = storage.read(key(origin)) ?: return emptyList()
        return runCatching {
            FourDJson.decodeFromString(Snapshot.serializer(), raw).cookies
        }.getOrDefault(emptyList())
    }

    override suspend fun save(origin: String, cookies: List<StoredCookie>) {
        if (cookies.isEmpty()) {
            storage.delete(key(origin))
            return
        }
        val snapshot = Snapshot(origin, cookies)
        storage.write(key(origin), FourDJson.encodeToString(Snapshot.serializer(), snapshot))
    }

    override suspend fun clear(origin: String) {
        storage.delete(key(origin))
    }

    /** Removes every persisted cookie jar for this namespace. */
    suspend fun clearAll() {
        storage.clear()
    }
}
