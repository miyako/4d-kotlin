package io.github.miyako.fourd.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive

/**
 * Application-level request context. This is deliberately *not* injected as arbitrary
 * HTTP headers: 4D only understands context through its session model or explicit
 * application functions.
 */
class FourDContext {
    private val _values = MutableStateFlow<Map<String, JsonElement>>(emptyMap())
    val values: StateFlow<Map<String, JsonElement>> = _values.asStateFlow()

    fun set(key: String, value: String) = set(key, JsonPrimitive(value))
    fun set(key: String, value: Number) = set(key, JsonPrimitive(value))
    fun set(key: String, value: Boolean) = set(key, JsonPrimitive(value))

    fun set(key: String, value: JsonElement) {
        _values.value = _values.value + (key to value)
    }

    fun get(key: String): JsonElement? = _values.value[key]

    fun remove(key: String) {
        _values.value = _values.value - key
    }

    fun clear() {
        _values.value = emptyMap()
    }

    fun snapshot(): Map<String, JsonElement> = _values.value
}

/** Minimal secure key/value storage abstraction used by session persistence. */
interface FourDSecureStorage {
    suspend fun read(key: String): String?
    suspend fun write(key: String, value: String)
    suspend fun delete(key: String)
    suspend fun clear()
}

class InMemorySecureStorage : FourDSecureStorage {
    private val values = mutableMapOf<String, String>()
    override suspend fun read(key: String): String? = values[key]
    override suspend fun write(key: String, value: String) { values[key] = value }
    override suspend fun delete(key: String) { values.remove(key) }
    override suspend fun clear() { values.clear() }
}
