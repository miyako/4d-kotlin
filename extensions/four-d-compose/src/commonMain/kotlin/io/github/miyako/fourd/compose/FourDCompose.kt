package io.github.miyako.fourd.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import io.github.miyako.fourd.FourDClient
import io.github.miyako.fourd.create
import io.github.miyako.fourd.core.FourDClientConfig
import io.github.miyako.fourd.core.FourDClientConfigBuilder
import io.github.miyako.fourd.core.FourDError
import io.github.miyako.fourd.core.FourDException
import io.github.miyako.fourd.session.SessionState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Provides a [FourDClient] to the Compose subtree. No global singleton is required. */
val LocalFourDClient = compositionLocalOf<FourDClient> {
    error("No FourDClient provided. Wrap the UI in FourDProvider(client).")
}

@Composable
fun FourDProvider(
    client: FourDClient,
    content: @Composable () -> Unit,
) {
    CompositionLocalProvider(LocalFourDClient provides client, content = content)
}

/** Creates and remembers a client; it is closed when the composable leaves the composition. */
@Composable
fun rememberFourDClient(
    config: FourDClientConfig,
    autoClose: Boolean = true,
): FourDClient {
    val client = remember(config) { FourDClient.create(config) }
    DisposableEffect(client) {
        onDispose { if (autoClose) client.close() }
    }
    return client
}

@Composable
fun rememberFourDClient(
    autoClose: Boolean = true,
    block: FourDClientConfigBuilder.() -> Unit,
): FourDClient {
    val builder = remember(block) { FourDClientConfigBuilder().apply(block) }
    val config = remember(builder) { builder.build() }
    return rememberFourDClient(config, autoClose)
}

@Composable
fun collectFourDSessionAsState(
    client: FourDClient = LocalFourDClient.current,
): State<SessionState> = client.session.collectAsState()

/** Immutable UI-facing async state. */
data class FourDQueryState<T>(
    val data: T? = null,
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: FourDError? = null,
)

typealias FourDResource<T> = FourDQueryState<T>

/** A resource state plus a way to reload it. */
class FourDAsyncResource<T> internal constructor(
    val state: State<FourDQueryState<T>>,
    private val reload: () -> Unit,
) {
    val value: FourDQueryState<T> get() = state.value
    fun refresh() = reload()
}

/**
 * Loads [loader] on first composition and whenever [key] changes. Refreshing keeps the
 * previous value visible and sets [FourDQueryState.isRefreshing]. Cancellation is never
 * reported as an error.
 */
@Composable
fun <T> rememberFourDResource(
    key: Any?,
    loader: suspend () -> T,
): FourDAsyncResource<T> {
    var revision by remember(key) { mutableIntStateOf(0) }
    val state = remember(key) { mutableStateOf(FourDQueryState<T>()) }
    val latestLoader by rememberUpdatedState(loader)
    val scope = rememberCoroutineScope()
    var job by remember(key) { mutableStateOf<Job?>(null) }

    fun load() {
        job?.cancel()
        val hasData = state.value.data != null
        state.value = state.value.copy(
            isLoading = !hasData,
            isRefreshing = hasData,
            error = null,
        )
        job = scope.launch {
            try {
                val result = latestLoader()
                state.value = FourDQueryState(data = result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: FourDException) {
                state.value = state.value.copy(isLoading = false, isRefreshing = false, error = e.error)
            } catch (t: Throwable) {
                state.value = state.value.copy(
                    isLoading = false,
                    isRefreshing = false,
                    error = FourDError.Transport(t.message ?: "Request failed", t),
                )
            }
        }
    }

    LaunchedEffect(key, revision) { load() }
    return remember(key, state) { FourDAsyncResource(state) { revision++ } }
}

/** Convenience wrapper for a query that returns an entity selection. */
@Composable
fun <T> rememberFourDQueryAsState(
    key: Any?,
    query: suspend () -> T,
): FourDQueryState<T> = rememberFourDResource(key, query).state.value

@Composable
fun <T> collectFourDQueryAsState(
    key: Any?,
    query: suspend () -> T,
): FourDQueryState<T> = rememberFourDQueryAsState(key, query)

@Composable
fun <T> rememberFourDQuery(
    key: Any?,
    query: suspend () -> T,
): FourDAsyncResource<T> = rememberFourDResource(key, query)
