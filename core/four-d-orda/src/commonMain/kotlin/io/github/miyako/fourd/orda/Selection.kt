package io.github.miyako.fourd.orda

import io.github.miyako.fourd.rest.QueryOptions

/** A page of ORDA entities, optionally backed by a server-side entity set. */
interface FourDEntitySelection {
    val dataClassName: String
    val entities: List<FourDEntity>
    val count: Long?
    val first: Int?
    val sent: Int?

    /** Non-null when this selection was created as a server-side entity set. */
    val entitySet: FourDEntitySetHandle?
    val entitySetUri: String? get() = entitySet?.uri

    /** Returns the next page, or null when the selection is exhausted. */
    suspend fun nextPage(): FourDEntitySelection?

    /** Returns the previous page; at the first page returns the current selection. */
    suspend fun previousPage(): FourDEntitySelection

    /** Re-fetches the current page from the server. */
    suspend fun refresh(): FourDEntitySelection

    /** Releases the server-side entity set; false when there is none. */
    suspend fun release(): Boolean

    fun asEntities(): List<FourDEntity> = entities
}

internal class DefaultFourDEntitySelection(
    override val dataClassName: String,
    override val entities: List<FourDEntity>,
    override val count: Long?,
    override val first: Int?,
    override val sent: Int?,
    override val entitySet: FourDEntitySetHandle?,
    private val options: QueryOptionsSnapshot,
    private val requery: suspend (QueryOptionsSnapshot) -> DefaultFourDEntitySelection,
    private val releaseAction: suspend (FourDEntitySetHandle) -> Boolean,
) : FourDEntitySelection {

    private val pageSize: Int get() = sent ?: options.value.top ?: entities.size.coerceAtLeast(1)
    private val currentFirst: Int get() = first ?: options.value.skip ?: 0

    override suspend fun nextPage(): FourDEntitySelection? {
        if (sent == 0) return null
        val nextSkip = currentFirst + (sent ?: pageSize)
        if (count != null && nextSkip >= count) return null
        if (nextSkip <= currentFirst) return null
        val nextOptions = options.copyWith(
            skip = nextSkip,
            top = options.value.top ?: pageSize,
        )
        return requery(nextOptions)
    }

    override suspend fun previousPage(): FourDEntitySelection {
        if (currentFirst <= 0) return this
        val previousSkip = (currentFirst - pageSize).coerceAtLeast(0)
        val previousOptions = options.copyWith(
            skip = previousSkip,
            top = options.value.top ?: pageSize,
        )
        return requery(previousOptions)
    }

    override suspend fun refresh(): FourDEntitySelection {
        val refreshedOptions = options.copyWith(
            skip = currentFirst,
            top = options.value.top ?: pageSize,
        )
        return requery(refreshedOptions)
    }

    override suspend fun release(): Boolean {
        val set = entitySet ?: return false
        return releaseAction(set)
    }
}

/** Immutable wrapper so page movement never mutates the original query options. */
internal data class QueryOptionsSnapshot(val value: QueryOptions) {
    fun copyWith(
        skip: Int? = value.skip,
        top: Int? = value.top,
    ): QueryOptionsSnapshot = QueryOptionsSnapshot(
        value.copy(
            skip = skip,
            top = top,
            // Entity-set creation is never repeated for page movement.
            entitySet = false,
            timeoutSeconds = if (value.entitySet) null else value.timeoutSeconds,
            method = null,
        ),
    )
}
