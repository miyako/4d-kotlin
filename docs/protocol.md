# REST protocol mapping

The SDK targets 4D REST/ORDA and keeps every request reachable through
`FourDRawRest`. The table below documents the mappings implemented in this repository.
These mappings are **implemented but unverified against a real 4D Server**; the reference
server covers the same paths for tests.

| Operation | Request shape |
| --- | --- |
| Catalog (`$catalog` or `$catalog/$all`) | `GET /rest/$catalog[/$all]` |
| Guest/force-login bootstrap | `GET /rest/$catalog` |
| Force login | `POST /rest/$catalog/authentify` with a JSON credentials object |
| Session verification | `GET /rest/$info` (or configured verification path) |
| Logout | `POST /rest/$directory/logout` |
| Data-class query | `GET /rest/{dataClass}?$filter=...&$orderby=...&$top=...` |
| Entity lookup | `GET /rest/{dataClass}({key})` |
| Attribute lookup | `GET /rest/{dataClass}:{attribute}({value})` |
| Entity create/update | `POST /rest/{dataClass}?$method=update` |
| Entity delete | `POST /rest/{dataClass}({key})?$method=delete` |
| Filtered delete | `POST /rest/{dataClass}?$filter=...&$method=delete` |
| Entity-set creation | `GET/POST /rest/{dataClass}?$method=entityset` |
| Entity-set page | `GET /rest/{dataClass}/$entityset/{id}` |
| Entity-set release | `POST /rest/$entityset/$release` with a JSON ID array |
| Lock/unlock | `POST /rest/{dataClass}({key})?$lock=true|false` |
| Data-class function | `POST /rest/{dataClass}/{function}` |
| Entity function | `POST /rest/{dataClass}({key})/{function}` |
| Upload | `POST /rest/$upload?$rawPict=true` or `$upload?$binary=true` |

## Metadata

The SDK preserves the standard keys as constants in `FourDMetadata`: `__KEY`, `__STAMP`,
`__TIMESTAMP`, `__entityModel`, `__COUNT`, `__FIRST`, `__SENT`, `__ENTITIES`,
`__ENTITYSET`, and `__STATUS`. Entity values are separated from metadata while raw JSON
remains available on responses and through `toJson()`.

## Updates and stamps

Updates send the entity's `__KEY` and `__STAMP` plus changed fields. A missing key with
no stamp creates a new entity. A mismatch can return HTTP 200 with
`__STATUS.success=false` and status `2` (stamp conflict); the response still carries the
server entity. The SDK maps this to `FourDError.StampConflict`, and `save()` returns
`SaveResult.Conflict` with `serverEntity` when it can be parsed. There is no silent
last-writer-wins behavior.

Deletes can be made stamp-aware by passing a stamp. The SDK's stamp check is a
GET-preflight followed by a delete request; it is not atomic. Applications needing a
hard guarantee must enforce locking/version rules server-side.

## Entity sets and paging

`QueryOptions.createEntitySet()` sets `$method=entityset`. The returned `__ENTITYSET`
URI is retained as `FourDEntitySetHandle`. Paging uses the set with `$skip/$top`, and
`release()` sends the documented release endpoint. Server-side entity-set lifetime and
timeout behavior must be verified against the target 4D version.

## Errors

HTTP 401/402/403/404 and operation-level `__STATUS` failures map to structured
`FourDError` values. Validation failures retain detail entries. The raw response is
always available, including for errors. `$clean`, `$compute`, and other directives can be
sent through `QueryOptions` or raw REST even if the SDK has no dedicated helper yet.

## Reference server scope

`test/reference-server` is an in-memory test double. It supports the subset listed above
with seeded `Employees`/`Departments` data. It does not implement 4D's full query
language, data types, permissions, sessions, or entity-set persistence. Results from it
are protocol-shape evidence only.
