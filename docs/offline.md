# Offline cache and outbox

`four-d-offline` is optional. It provides a SQLDelight-backed cache for catalog entries,
entities, query results, outbox operations, and sync metadata, plus a repository and
synchronizer. The JVM and iOS drivers are wired; additional platform drivers can be
added without changing the core client.

## What is guaranteed

- Cache-first queries return **only the exact cached query page**. They do not silently
  merge local edits or claim a complete offline dataset.
- Offline writes are queued in the outbox in insertion order.
- The synchronizer has an explicit state flow (`Idle`, running, and error/conflict
  outcomes) and serializes operations.
- A save conflict can use a documented policy such as `CLIENT_WINS`; delete/update
  request shapes follow the REST mapping.
- Transport/server failures produce an `UNCERTAIN` state. An uncertain operation is not
  blindly retried, because the server may already have applied it.

## What is not guaranteed

- There is no general-purpose incremental sync engine or conflict-free replicated data.
- Locks are not emulated locally.
- Cached query pages are not a complete replication of server data.
- An application must decide when to pull, when to push, and how to handle uncertain
  operations or unresolved conflicts.
- Cache schema migration and eviction policies are intentionally minimal.

## Configuration sketch

```kotlin
val store = createFourDOfflineStore(
    path = "/path/to/app-cache.db", // platform-specific location
)
val repository = FourDOfflineRepository(
    dataStore = client.dataStore,
    store = store,
    configuration = OfflineConfiguration(
        serverId = "my-server",
        mode = DataAccessMode.OFFLINE_FIRST,
    ),
)
```

Database paths must be chosen by the application (for example `context.filesDir` on
Android or Application Support on iOS). Modes are `REMOTE_ONLY`, `CACHE_FIRST`,
`NETWORK_FIRST`, and `OFFLINE_FIRST`; conflict policies are `MANUAL`, `SERVER_WINS`,
`CLIENT_WINS`, and `FIELD_MERGE`. The repository exposes catalog/query/get/save/delete
helpers, an outbox, and a synchronizer. See the source in `extensions/four-d-offline`
for the exact constructor parameters in this snapshot.

## Recommended usage

1. Load UI from a cache-first query when connectivity is uncertain.
2. Queue writes while offline.
3. On reconnection, run `synchronizer.synchronize()` and surface conflicts.
4. Show uncertain operations explicitly and require an application decision before
   retrying.
5. Periodically refresh catalog metadata and use codegen to detect breaking schema
   changes.

This is a deliberately conservative contract. It is better to show an `UNCERTAIN`
operation than to duplicate a create or overwrite a server change.
