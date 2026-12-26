# Compose integration

`four-d-compose` is an optional module. It depends on Compose runtime/foundation/ui but
core and ORDA modules never depend on Compose.

## Entry points

- `LocalFourDClient` + `FourDProvider(client)` make a client available to a subtree.
- `rememberFourDClient { ... }` creates and closes a client with the composition.
- `collectFourDSessionAsState()` observes the session for login/main-screen switching.
- `rememberFourDResource(key) { ... }` loads any suspend value with loading/refreshing
  and structured-error state. Cancellation is not surfaced as an error.
- `rememberFourDSelectionState(dataClass, QueryOptions(...))` exposes items, selection,
  loading, has-more, errors, refresh, load-next, and release.
- `rememberFourDDraft(entity)` wraps `FourDEntity` with Compose-observable dirty/saving/
  deleting state, conflicts, and save/delete helpers.
- `FourDAsyncImage` loads authenticated image/blob attributes using the entity's
  `download()` and the Compose/Skia image decoder. It is not a replacement for a general
  image loader and currently depends on Compose/Skia availability.

## Typical screen

```kotlin
@Composable
fun EmployeesScreen() {
    val client = LocalFourDClient.current
    val employees = remember(client) { client.dataClass("Employees") }
    val state = rememberFourDSelectionState(employees, QueryOptions(top = 25))
    val items by state.items.collectAsState()
    val loading by state.isLoading.collectAsState()

    LaunchedEffect(Unit) { state.refresh() }

    if (loading) Text("Loading…")
    LazyColumn {
        items(items, key = { it.key ?: it.hashCode().toString() }) { entity ->
            Text(entity.get("fullName")?.jsonPrimitive?.contentOrNull.orEmpty())
        }
    }
    if (state.hasMore.collectAsState().value) {
        Button(onClick = { /* coroutine: state.loadNext() */ }) { Text("Load more") }
    }
}
```

The repository's `samples/compose-multiplatform` module is a complete employee-directory
sample with login, session restore, catalog query, paging, draft editing, stamp-conflict
presentation, and desktop/iOS/Android entry points. The Android target is conditional on
an Android SDK. UI/tests compile on JVM, and the Compose sample compiles for `iosArm64`;
Android was not compiled and no iOS runtime test was run in this environment.

## State ownership

Keep long-lived network clients at the application level when your host permits it.
`rememberFourDClient` is convenient for samples and screens that own a client for the
composition's lifetime. Do not create a new client inside each list row.

## Truthfulness of UI states

A failed query is shown as `FourDError`; it is not silently converted to an empty list.
A stamp conflict is shown to the user with the server's value when available; the SDK
does not auto-merge. Paging only appends rows not already present by key.
