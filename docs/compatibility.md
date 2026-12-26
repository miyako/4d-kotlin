# Server compatibility

The compatibility ledger is [compatibility/4d-rest.yaml](../compatibility/4d-rest.yaml).
It is intentionally conservative: every feature starts as `unverified` until a recorded
run against a specific real 4D Server version exists.

## Statuses

| Status | Meaning |
| --- | --- |
| `planned` | Designed but not implemented |
| `implemented` | Shipped in the SDK |
| `unverified` | Implemented and possibly locally tested, not verified on a real 4D release |
| `verified` | Recorded test against a named real server version/date |
| `unsupported` | Deliberately not supported |
| `deprecated` | Kept for compatibility with a documented deprecation path |

## What this repository currently proves

The reference/test server exercises the implementation's request shapes and
end-to-end flows: catalog, force login, session-required requests, query directives,
CRUD, stamp conflicts, paging/entity sets, locks, functions, uploads, delete, and
error mapping. Contract tests assert wire-level request shapes. These are **not**
evidence that a particular 4D release behaves identically.

A recorded run on 2026-12-26 against 4D 21.3 LTS (build 21.100719) with
`test/fresh-consumer` task `:real4dCheck` verified force login, catalog discovery,
queries, stamped create/update/delete, stamp conflicts, locks, dataclass and entity
functions, entity-set creation/paging/release, and raw REST. That run found two
protocol fixes: locks must send an empty JSON object rather than a bodyless POST, and
entity-set release uses the REST-root endpoint `POST /rest/$entityset/$release` rather
than a data-class path.

## What is still unverified

- Other 4D releases and exact catalog schema variants.
- Cookie/session limits, CSRF behavior, and session expiry edge cases.
- Full query-language and `$params` semantics beyond the exercised filters.
- Server entity-set timeout/lifetime behavior.
- Image/blob upload and download behavior against real 4D storage.
- iOS/Android runtime behavior and keychain/keystore integration.
- Legacy authentication behavior.

## Recording verification

Add a dated entry under the feature with `status: verified`, `verified_against` entries
containing the server version, date, and test-suite name. Update server-level status
only when broad coverage exists. Do not change a feature to `verified` based on the
reference server.
