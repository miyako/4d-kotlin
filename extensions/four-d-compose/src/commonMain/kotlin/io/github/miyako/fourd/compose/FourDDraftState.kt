package io.github.miyako.fourd.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.orda.DeleteResult
import io.github.miyako.fourd.orda.FourDEntity
import io.github.miyako.fourd.orda.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonElement // ktlint-disable no-unused-imports

/**
 * Editable draft over a [FourDEntity]. The underlying entity keeps the server snapshot;
 * this class adds Compose-observable revision tracking and save/conflict state.
 */
class FourDDraftState(
    val entity: FourDEntity,
) {
    private var revision by mutableStateOf(0)

    val values: Map<String, JsonElement>
        get() {
            revision
            return entity.values
        }

    val isDirty: Boolean
        get() {
            revision
            return entity.isDirty
        }

    val isNew: Boolean get() = entity.isNew

    var isSaving by mutableStateOf(false)
        private set

    var isDeleting by mutableStateOf(false)
        private set

    var error by mutableStateOf<FourDError?>(null)
        private set

    /** Non-null when the last save ended in a stamp conflict. */
    var conflict by mutableStateOf<SaveResult.Conflict?>(null)
        private set

    var lastResult by mutableStateOf<SaveResult?>(null)
        private set

    fun get(attribute: String): JsonElement? = entity.get(attribute)

    fun set(attribute: String, value: JsonElement?) {
        entity.set(attribute, value)
        touch()
    }

    fun set(attribute: String, value: String?) {
        entity.set(attribute, value)
        touch()
    }

    fun set(attribute: String, value: Long) {
        entity.set(attribute, value)
        touch()
    }

    fun set(attribute: String, value: Int) {
        entity.set(attribute, value)
        touch()
    }

    fun set(attribute: String, value: Double) {
        entity.set(attribute, value)
        touch()
    }

    fun set(attribute: String, value: Boolean) {
        entity.set(attribute, value)
        touch()
    }

    fun setNull(attribute: String) {
        entity.setNull(attribute)
        touch()
    }

    fun remove(attribute: String) {
        entity.remove(attribute)
        touch()
    }

    /** Discards local edits and restores the last server snapshot. */
    fun discardChanges() {
        entity.discardChanges()
        conflict = null
        error = null
        lastResult = null
        touch()
    }

    suspend fun save(): SaveResult {
        if (isSaving) return lastResult ?: SaveResult.Rejected(entity, FourDError.InvalidRequest("A save is already in progress"))
        isSaving = true
        error = null
        try {
            val result = entity.save()
            lastResult = result
            when (result) {
                is SaveResult.Saved -> conflict = null
                is SaveResult.Conflict -> conflict = result
                is SaveResult.Rejected -> Unit
            }
            touch()
            return result
        } catch (e: CancellationException) {
            throw e
        } catch (e: FourDException) {
            error = e.error
            throw e
        } finally {
            isSaving = false
        }
    }

    suspend fun delete(): DeleteResult {
        isDeleting = true
        error = null
        try {
            return entity.delete()
        } catch (e: CancellationException) {
            throw e
        } catch (e: FourDException) {
            error = e.error
            throw e
        } finally {
            isDeleting = false
            touch()
        }
    }

    fun acceptServerVersion() {
        entity.discardChanges()
        conflict = null
        touch()
    }

    private fun touch() {
        revision = revision + 1
    }
}

@Composable
fun rememberFourDDraft(entity: FourDEntity): FourDDraftState =
    remember(entity) { FourDDraftState(entity) }
