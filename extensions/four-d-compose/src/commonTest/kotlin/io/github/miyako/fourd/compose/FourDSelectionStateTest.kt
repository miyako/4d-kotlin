package io.github.miyako.fourd.compose

import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.orda.DataClassDescriptor
import io.github.miyako.fourd.orda.DeleteResult
import io.github.miyako.fourd.orda.FourDDataClass
import io.github.miyako.fourd.orda.FourDEntity
import io.github.miyako.fourd.orda.FourDEntitySelection
import io.github.miyako.fourd.orda.FourDEntitySetHandle
import io.github.miyako.fourd.orda.SaveResult
import io.github.miyako.fourd.rest.QueryOptions
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FourDSelectionStateTest {
    @Test
    fun refreshAndNextPageAccumulateRows() = runTest {
        val second = FakeSelection(listOf("2"), count = 2, first = 1, sent = 1, next = null)
        val first = FakeSelection(listOf("1"), count = 2, first = 0, sent = 1, next = second)
        val state = FourDSelectionState(FakeDataClass(first), QueryOptions(top = 1))

        state.refresh()
        assertEquals(1, state.items.value.size)
        assertTrue(state.hasMore.value)

        assertTrue(state.loadNext())
        assertEquals(2, state.items.value.size)
        assertFalse(state.hasMore.value)
        assertFalse(state.loadNext())
        assertNull(state.error.value)
    }

    @Test
    fun queryFailureIsExposedWithoutClearingTheUiSilently() = runTest {
        val state = FourDSelectionState(
            FakeDataClass(error = FourDException(FourDError.Server(500, null))),
            QueryOptions(),
        )

        state.refresh()

        assertNull(state.selection.value)
        assertTrue(state.error.value is FourDError.Server)
        assertFalse(state.isLoading.value)
    }
}

private class FakeSelection(
    keys: List<String>,
    override val count: Long?,
    override val first: Int?,
    override val sent: Int?,
    private val next: FakeSelection?,
) : FourDEntitySelection {
    override val dataClassName: String = "Employees"
    override val entities: List<FourDEntity> = keys.map { FakeEntity(it) }
    override val entitySet: FourDEntitySetHandle? = null
    override val entitySetUri: String? = null

    override suspend fun nextPage(): FourDEntitySelection? = next
    override suspend fun previousPage(): FourDEntitySelection = this
    override suspend fun refresh(): FourDEntitySelection = this
    override suspend fun release(): Boolean = false
    override fun asEntities(): List<FourDEntity> = entities
}

private class FakeDataClass(
    private val selection: FakeSelection? = null,
    private val error: FourDException? = null,
) : FourDDataClass {
    override val name: String = "Employees"

    override suspend fun descriptor(): DataClassDescriptor? = null

    override suspend fun query(options: QueryOptions): FourDEntitySelection {
        error?.let { throw it }
        return selection ?: error("No selection configured")
    }

    override suspend fun get(key: String, attributes: List<String>, expand: List<String>): FourDEntity =
        error("Not used in this test")

    override suspend fun getByAttribute(attribute: String, value: String): FourDEntity? = error("Not used in this test")
    override fun create(values: JsonObject): FourDEntity = error("Not used in this test")
    override suspend fun save(entity: FourDEntity): SaveResult = error("Not used in this test")
    override suspend fun save(entities: List<FourDEntity>): List<SaveResult> = error("Not used in this test")
    override suspend fun delete(key: String, stamp: Long?): DeleteResult = error("Not used in this test")
    override suspend fun deleteWhere(filter: String): DeleteResult = error("Not used in this test")
    override suspend fun call(function: String, arguments: JsonArray): JsonElement? = error("Not used in this test")
    override suspend fun callEntity(key: String, function: String, arguments: JsonArray): JsonElement? =
        error("Not used in this test")
}

private class FakeEntity(override val key: String) : FourDEntity {
    override val dataClass: FourDDataClass = FakeDataClass()
    override val dataClassName: String = "Employees"
    override val stamp: Long? = 1
    override val timestamp: String? = null
    override val isNew: Boolean = false
    override val isDirty: Boolean = false
    override val values: Map<String, JsonElement> = emptyMap()

    override fun get(attribute: String): JsonElement? = null
    override fun getString(attribute: String): String? = null
    override fun getLong(attribute: String): Long? = null
    override fun getDouble(attribute: String): Double? = null
    override fun getBoolean(attribute: String): Boolean? = null
    override fun getObject(attribute: String): JsonObject? = null
    override fun getArray(attribute: String): JsonArray? = null
    override fun has(attribute: String): Boolean = false
    override fun set(attribute: String, value: String?) = Unit
    override fun set(attribute: String, value: Long) = Unit
    override fun set(attribute: String, value: Int) = Unit
    override fun set(attribute: String, value: Double) = Unit
    override fun set(attribute: String, value: Boolean) = Unit
    override fun set(attribute: String, value: JsonElement?) = Unit
    override fun setNull(attribute: String) = Unit
    override fun remove(attribute: String) = Unit
    override fun dirtyFields(): Map<String, JsonElement> = emptyMap()
    override fun deferred(attribute: String) = null
    override suspend fun expand(attribute: String): JsonElement? = null
    override suspend fun download(attribute: String): ByteArray = ByteArray(0)
    override suspend fun save(): SaveResult = error("Not used in this test")
    override suspend fun delete(): DeleteResult = error("Not used in this test")
    override suspend fun refresh(attributes: List<String>): FourDEntity = this
    override suspend fun call(function: String, arguments: JsonArray): JsonElement? = error("Not used in this test")
    override suspend fun lock(): io.github.miyako.fourd.orda.LockResult = error("Not used in this test")
    override suspend fun unlock(): io.github.miyako.fourd.orda.LockResult = error("Not used in this test")
    override fun toJson(): JsonObject = JsonObject(emptyMap())
    override fun discardChanges() = Unit
}
