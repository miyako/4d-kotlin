# 4d-kotlin

A Kotlin Multiplatform SDK for 4D REST/ORDA. It provides typed-by-convention access,
complete raw REST escape hatches, session handling, catalog discovery, CRUD with
`__STAMP` conflict detection, built-in reference tests, and optional Compose, offline,
code-generation, and push extensions.

> **Verification status:** protocol behavior is covered by the repository's in-memory
> reference/test server and by a recorded 2026-12-26 compatibility pass against a real
> 4D 21.3 LTS server. The pass covered force login, catalog, queries, CRUD, stamp
> conflicts, locks, functions, and raw REST; uploads, legacy login, and session expiry
> remain unverified. See [docs/compatibility.md](docs/compatibility.md).

## Modules

| Module | Artifact | Purpose |
| --- | --- | --- |
| `core/four-d-core` | `four-d-core` | Config, errors, JSON, metadata, platform context |
| `core/four-d-transport` | `four-d-transport` | Ktor transport, cookie store, request/response model |
| `core/four-d-rest` | `four-d-rest` | URI, query options, raw REST, response error mapping |
| `core/four-d-session` | `four-d-session` | Force/legacy login, guest session, persistence |
| `core/four-d-orda` | `four-d-orda` | Catalog, data classes, entities, entity sets, client |
| `extensions/four-d-compose` | `four-d-compose` | Compose state holders, resources, drafts, images |
| `extensions/four-d-offline` | `four-d-offline` | SQLDelight cache and outbox synchronizer |
| `extensions/four-d-codegen` | `four-d-codegen` | Gradle plugin and KotlinPoet model/repository generation |
| `extensions/four-d-push` | `four-d-push` | Push payload parsing, routing, device registration contract |
| `platform/four-d-secure-storage` | `four-d-secure-storage` | Secure storage expect/actuals |
| `platform/four-d-platform` | `four-d-platform` | Platform info and device IDs |
| `test/reference-server` | — | In-memory 4D REST test double (port 19712) |
| `test/contract` | — | Wire-shape contract tests |
| `test/integration` | — | End-to-end tests against the reference server |
| `samples/desktop` | — | Terminal sample |
| `samples/compose-multiplatform` | — | Shared Compose UI sample (desktop/iOS/Android entry points) |

## Requirements

- JDK 17+ (the repository was built with JDK 21).
- A local Gradle 8.10.2 installation, or the generated wrapper.
- For iOS compilation: a Kotlin/Native toolchain and Xcode.
- For Android targets: an Android SDK and `ANDROID_HOME` (or `-Pfourd.android=true`).

Android targets are omitted unless an Android SDK is available; the rest of the
project still builds on JVM and iOS targets.

## Install from Maven Local

The root build can publish the JVM artifacts and Kotlin Multiplatform root metadata to
Maven Local:

```bash
./gradlew publishJvmToMavenLocal
```

A separate Gradle project can then depend on the SDK without including this repository:

```kotlin
repositories {
    mavenLocal()
    mavenCentral()
}

dependencies {
    implementation("io.github.miyako.fourd:four-d-orda:0.8.0-SNAPSHOT")
}
```

The codegen Gradle plugin is published by the same task (plugin id
`io.github.miyako.fourd.codegen`). A standalone verification consumer lives in
[`test/fresh-consumer`](test/fresh-consumer/README.md); it resolves the SDK only from
Maven Local. Maven Central publication is not configured yet.

## Quick start

```kotlin
import io.github.miyako.fourd.FourDClient
import io.github.miyako.fourd.create
import io.github.miyako.fourd.orda.SaveResult
import io.github.miyako.fourd.rest.queryOptions

val client = FourDClient.create {
    baseUrl = "https://my-server.example.com"
    authentication { forceLogin() }
    session {
        persistCookies = true
        persistSessionState = true
        storageNamespace = "my-app"
    }
}

val guest = client.authenticateGuest() // GET /rest/$catalog
client.login("john", "secret")          // POST /rest/$catalog/authentify

val catalog = client.catalog()
val employees = client.dataClass("Employees")
val page = employees.query(queryOptions {
    filterRaw("lastName == :1")
    params("""["Doe"]""")
    top(25)
})

val employee = employees.get("42")
employee.set("salary", 65000.0)
when (val result = employee.save()) {
    is SaveResult.Saved -> println("stamp=${result.entity.stamp}")
    is SaveResult.Conflict -> println("server stamp: ${result.serverEntity?.stamp}")
    is SaveResult.Rejected -> println(result.error.message)
}
```

Call `client.restoreSession()` during startup and check `client.session.value` before
showing authenticated UI. Never log credentials, cookies, or authorization headers.
HTTPS is required unless `allowInsecureHttp = true` is explicitly set for local
development.

## Reference server

```bash
./gradlew :test:reference-server:run
# Listening on http://127.0.0.1:19712
```

The test double seeds `Employees` and `Departments`. Sign in as `admin`/`admin` or
`test`/`test`. Override the port with `FOURD_REFERENCE_PORT`. It implements the subset
used by the tests (catalog, authentify, `$info`, queries, CRUD, stamped updates,
locks, functions, uploads, and entity sets) and is **not** a 4D Server replacement.

## Samples

```bash
# Terminal flow against the reference server
./gradlew :test:reference-server:run
./gradlew :samples:desktop:run

# Compose Multiplatform desktop window
./gradlew :samples:compose-multiplatform:run
```

The Compose sample has shared UI and desktop/iOS entry points. Its Android entry point
is included but only configured when Android is enabled. Set `FOURD_BASE_URL` and
`FOURD_USERNAME`/`FOURD_PASSWORD` for the terminal sample. The Compose login defaults
to the local reference-server endpoint.

## Tests

```bash
./gradlew test
./gradlew :test:integration:test
./gradlew :test:contract:test
```

See [docs/testing.md](docs/testing.md) for target-by-target coverage and the honest
list of unverified platforms.

## Documentation

- [Architecture](docs/architecture.md)
- [REST protocol mapping](docs/protocol.md)
- [Authentication and sessions](docs/authentication.md)
- [ORDA abstractions](docs/orda.md)
- [Catalog discovery](docs/catalog.md)
- [Offline](docs/offline.md)
- [Compose](docs/compose.md)
- [Swift interoperability](docs/swift.md)
- [Code generation](docs/codegen.md)
- [Platforms](docs/platforms.md)
- [Security](docs/security.md)
- [Compatibility](docs/compatibility.md)
- [Testing](docs/testing.md)
- [Migration](docs/migration.md)
- [Compatibility ledger](compatibility/4d-rest.yaml)

## License

MIT. See [LICENSE](LICENSE).
