# Architecture

`4d-kotlin` is split into small Kotlin Multiplatform modules. The dependency direction is
strictly downward:

```
core/four-d-core          config, errors, JSON, metadata, annotations, deep links
  -> core/four-d-transport    Ktor client, cookies, request/response
       -> core/four-d-rest         URI/query builders, raw REST, error mapping
            -> core/four-d-session       guest/force/legacy login, persistence
                 -> core/four-d-orda         catalog, entities, selections, client
                      -> extensions/four-d-compose
                      -> extensions/four-d-offline
                      -> extensions/four-d-codegen
                      -> extensions/four-d-push
platform/four-d-platform + platform/four-d-secure-storage
samples/* and test/* are consumers
```

Optional extensions never become dependencies of core modules. Compose is therefore a
first-class consumer, not a requirement for using the SDK.

## Main objects

- `FourDClient` is the application-facing root. It owns configuration, transport,
  authentication, raw REST, data store, capabilities, and context.
- `FourDHttpTransport` is the single network boundary. `KtorFourDTransport` manages
  request execution and cookie attachment. `DelegateFourDTransport` exists for tests and
  custom engines.
- `FourDRestUri` centralizes endpoint construction so every high-level operation maps to
  a predictable REST path.
- `FourDRawRest` is a permanent escape hatch. It resolves relative paths against the
  server origin and returns `FourDRestResponse` without hiding raw bytes, headers, JSON,
  or status.
- The session layer owns authentication state and cookie persistence. Guest creation is
  serialized with a mutex, and login failures do not leak credentials into diagnostics.
- The ORDA layer exposes `FourDDataClass`, `FourDEntity`, and `FourDEntitySelection`.
  These are interfaces; default implementations are internal.
- Optional `FourDDataStore` implementations (offline) preserve the same surface where
  practical while documenting cache-only and uncertain-state limitations.

## Configuration and lifetime

Create one client per server and close it when the application is finished. Session
persistence is opt-in through `FourDSessionConfig`. Applications should call
`restoreSession()` during startup and observe `client.session` to choose between login
and main UI.

## JSON and forward compatibility

JSON is handled with `kotlinx.serialization` using `FourDJson`, which ignores unknown keys
and keeps raw `JsonElement` values available. Unknown catalog attributes and unknown
query directives can be passed through raw REST or `QueryOptions.additionalParameters`,
so new 4D directives do not require an SDK release.

## Platform strategy

JVM, iOS (arm64 and simulator arm64), and conditional Android targets are configured.
JVM uses Ktor CIO. iOS uses the Darwin engine. Web/browser support is deliberately not
promised. See [platforms.md](platforms.md).
