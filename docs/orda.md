# ORDA abstractions

## Client and data store

`FourDClient` exposes `raw` (raw REST), `dataStore`, `catalog()`, `dataClass()`,
`auth`, and `session`. The data store is also available for dependency injection.
`client.dataClasses("Employees")` and `client.dataClasses.dataClass("Employees")` are
provided for discoverability.

## Catalog

`catalog()` loads `$catalog/$all` with a `$catalog` fallback and caches the parsed
`FourDCatalog`. Use `catalog(refresh = true)` to reload. Descriptors retain raw JSON for
attributes, primary keys, singletons, and functions. See [catalog.md](catalog.md).

## Data classes and queries

```kotlin
val employees = client.dataClass("Employees")
val selection = employees.query(queryOptions {
    filterRaw("salary >= 60000")
    orderBy("lastName", SortOrder.ASCENDING)
    top(25)
})
```

`FourDEntitySelection` exposes `entities`, `count`, `first`, `sent`, `entitySet`,
`nextPage()`, `previousPage()`, `refresh()`, and `release()`. Paging uses the captured
query options and, when present, the entity-set handle. Unknown directives can be added
with `QueryOptions.additionalParameters`.

## Entities

`FourDEntity` keeps metadata and user values separately. `set`/`remove` edit the local
entity; `dirtyFields()` drives update payloads; `discardChanges()` restores the last
server snapshot. `save()` returns `SaveResult.Saved`, `Conflict`, or `Rejected`.
`delete()` returns `DeleteResult`. Stamp-conflict results include the server entity when
the response contains it.

`get(key)` throws for a missing entity; `getByAttribute(attribute, value)` returns null
for a 404. Deferred attributes can be inspected with `deferred()`, fetched with
`expand()`, and blob/image bytes downloaded with `download()`.

## Batch saves, functions, and locks

- `save(list)` sends a batch update and maps each result independently.
- `call(function, args)` invokes `/rest/{dataClass}/{function}`.
- `callEntity(key, function, args)` invokes `/rest/{dataClass}({key})/{function}`.
- `lock()`/`unlock()` send `$lock=true|false`. Locks are session-scoped and advisory.

## Uploads

`dataStore.upload(bytes, isImage = false)` posts raw bytes to `$upload` with the
appropriate `$binary`/`$rawPict` directive and returns the upload ID. Assign that ID to a
blob/image attribute through a normal entity save. Upload response parsing and returned
IDs are covered by tests; real-image attribute semantics remain unverified.

## Raw escape hatch

Every high-level operation has an equivalent on `client.raw`. Use `raw.get`, `raw.post`,
`raw.postBytes`, or `raw.request` when a server adds an endpoint or an application needs
the full original response.
