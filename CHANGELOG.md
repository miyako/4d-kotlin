# Changelog

All notable changes are documented here. The project follows a pre-1.0 versioning
scheme; breaking changes are called out explicitly.

## 0.8.0-SNAPSHOT (unreleased)

### Added

- Kotlin Multiplatform core: config, structured errors, JSON helpers, metadata,
  deep-link parsing, platform context.
- Ktor transport with an explicit cookie store and same-origin cookie filtering.
- Raw REST layer with URI builders, query directives, and lossless responses.
- Force-login and legacy authentication flows, guest sessions, persisted cookies, and
  session restore/logout.
- ORDA catalog discovery, data-class queries, entities, CRUD, batch saves, stamp
  conflicts, entity sets, locks, functions, and uploads.
- Compose state holders: async resources, selection paging, drafts, session state, and
  authenticated image loading.
- SQLDelight offline cache and a conservative outbox synchronizer.
- KotlinPoet model/repository code generation with Gradle plugin tasks; generated sources
  are compiled with the serialization compiler plugin in the codegen test suite.
- Push payload parser, deep-link router, notification handler, and device-registration
  contract.
- JVM/iOS platform actuals, secure storage, reference/test server, contract and
  integration tests, desktop CLI sample, and Compose Multiplatform sample.
- Maven Local publishing for JVM artifacts and KMP root metadata, plus a standalone
  fresh-consumer Gradle project that imports only the published SDK.
- Kotlin/Native iOS compilation for the SDK modules and Compose sample; Keychain
  interop fixes.
- Developer documentation and a compatibility ledger.
- Real 4D 21.3 LTS fixture under `test/fourd-server`, plus a live `:real4dCheck` pass;
  lock requests now send a JSON object because 4D rejects bodyless POST directives;
  entity-set release now uses the documented root endpoint `/rest/$entityset/$release`.

### Known limitations

- Real-server verification is recorded for 4D 21.3 LTS only; upload, legacy login,
  session expiry/limits, and other releases remain unverified.
- iOS modules and the Compose sample compile for `iosArm64`, but no iOS runtime tests were
  run. Android entry points were not compiled (no Android SDK).
- Offline sync is not a general incremental sync engine; uncertain operations require
  explicit inspection/retry.
- The code generator consumes a snapshot catalog file; it does not fetch a remote
  catalog itself.
