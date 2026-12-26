package io.github.miyako.fourd.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.orda.FourDDataClass
import io.github.miyako.fourd.orda.FourDEntity
import io.github.miyako.fourd.orda.FourDEntitySelection
import io.github.miyako.fourd.rest.QueryOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Paging state for a data class query. It supports both `$skip/$top` and entity-set
 * paging; the current [selection] exposes the server-side handle when one exists.
 */
class FourDSelectionState(
    private val dataClass: FourDDataClass,
    private val query: QueryOptions = QueryOptions(),
) {
    private val mutex = Mutex()
    private var current: FourDEntitySelection? = null
    private val _items = MutableStateFlow<List<FourDEntity>>(emptyList())
    private val _selection = MutableStateFlow<FourDEntitySelection?>(null)
    private val _isLoading = MutableStateFlow(false)
    private val _isLoadingMore = MutableStateFlow(false)
    private val _hasMore = MutableStateFlow(false)
    private val _error = MutableStateFlow<FourDError?>(null)

    val items: StateFlow<List<FourDEntity>> = _items.asStateFlow()
    val selection: StateFlow<FourDEntitySelection?> = _selection.asStateFlow()
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()
    val isLoadingMore: StateFlow<Boolean> = _isLoadingMore.asStateFlow()
    val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()
    val error: StateFlow<FourDError?> = _error.asStateFlow()

    suspend fun refresh(): FourDEntitySelection? = mutex.withLock {
        _isLoading.value = true
        _error.value = null
        try {
            val result = dataClass.query(query)
            current = result
            _selection.value = result
            _items.value = result.entities
            _hasMore.value = result.hasMore
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: FourDException) {
            _error.value = e.error
            null
        } catch (t: Throwable) {
            _error.value = FourDError.Transport(t.message ?: "Query failed", t)
            null
        } finally {
            _isLoading.value = false
        }
    }

    suspend fun loadNext(): Boolean = mutex.withLock {
        val selection = current ?: return@withLock false
        if (!selection.hasMore) {
            _hasMore.value = false
            return@withLock false
        }
        _isLoadingMore.value = true
        _error.value = null
        try {
            val next = selection.nextPage() ?: return@withLock false
            current = next
            _selection.value = next
            val existingKeys = _items.value.mapNotNull { it.key }.toSet()
            _items.value = _items.value + next.entities.filter { it.key == null || it.key !in existingKeys }
            _hasMore.value = next.hasMore
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: FourDException) {
            _error.value = e.error
            false
        } catch (t: Throwable) {
            _error.value = FourDError.Transport(t.message ?: "Loading the next page failed", t)
            false
        } finally {
            _isLoadingMore.value = false
        }
    }

    suspend fun retry(): FourDEntitySelection? = refresh()

    suspend fun release(): Boolean {
        val selection = current ?: return false
        val released = try {
            selection.release()
        } catch (e: FourDException) {
            _error.value = e.error
            false
        }
        current = null
        _selection.value = null
        _items.value = emptyList()
        _hasMore.value = false
        return released
    }
}

private val FourDEntitySelection.hasMore: Boolean
    get() {
        val total = count
        return if (total == null) {
            entitySet != null && (sent ?: entities.size) > 0
        } else {
            val start = first ?: 0
            val returned = sent ?: entities.size
            start + returned < total
        }
    }

@Composable
fun rememberFourDSelectionState(
    dataClass: FourDDataClass,
    query: QueryOptions = QueryOptions(),
): FourDSelectionState = remember(dataClass, query) { FourDSelectionState(dataClass, query) }
