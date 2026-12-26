# Testing

## Test layers

| Layer | Location | What it covers |
| --- | --- | --- |
| Unit tests | `core/*/src/*Test`, `extensions/*/src/*Test` | Config, JSON, URI/query builders, session logic, ORDA behavior, offline store/synchronizer, codegen output and generated-source compilation, push parsing |
| Compose tests | `extensions/four-d-compose/src/commonTest` | Selection paging/error state |
| Contract tests | `test/contract` | Exact request URLs, methods, query directives, stamped update bodies, conflict mapping, upload bytes |
| Reference-server tests | `test/integration` | Force login, catalog discovery, query/filter/order/paging, entity sets, CRUD, conflict, locks, functions |
| Samples | `samples/*` | Runnable consumers; desktop sample is a smoke test |
| Fresh consumer | `test/fresh-consumer` | Separate Gradle build that resolves only published Maven Local artifacts |

## Commands

```bash
./gradlew test
./gradlew :test:contract:test :test:integration:test
./gradlew :test:reference-server:run
```

The reference server uses port **19712** by default. Run it in a separate process for
manual work; integration tests start/stop their own instance on that port.

To verify installation rather than project dependencies:

```bash
./gradlew publishJvmToMavenLocal
cd test/fresh-consumer
gradle run
```

The fresh consumer compiles against `io.github.miyako.fourd:four-d-orda:0.8.0-SNAPSHOT`
from Maven Local and performs login, catalog discovery, query, create, and delete against
the reference server (or `FOURD_BASE_URL` if set).

## Real 4D server

An actual 4D project fixture lives in `test/fourd-server`; see its README for launch
instructions and the disposable credentials. With the server listening, run:

```bash
cd test/fresh-consumer
FOURD_BASE_URL=http://127.0.0.1:19712 gradle real4dCheck
```

This task is intentionally separate from the default build because it needs an installed,
licensed 4D application. The latest recorded result is in the compatibility ledger.

## Reference server

`test/reference-server` is a JDK `HttpServer` test double. It uses in-memory data seeded
with employees and a department, an explicit session cookie, and a small subset of the
4D query language for tests. It intentionally does not impersonate a full 4D server.
Tests may mutate its state; they run against freshly seeded instances.

## Environment and residual gaps

- **JVM:** compiled and tested in this repository's build environment.
- **iOS:** Kotlin/Native 2.1.0 is now installed. Core SDK modules, secure storage, and the
  Compose sample compile for `iosArm64`; Keychain and simulator/device behavior have not
  been exercised at runtime.
- **Android:** disabled unless an Android SDK is present; Android compilation was not run.
- **Real 4D Server:** a recorded pass was run on 2026-12-26 against 4D 21.3 LTS
  (build 21.100719) using `test/fresh-consumer` task `:real4dCheck`. It covered force
  login, catalog, queries, CRUD, stamp conflicts, locks, functions, entity sets, and raw
  REST. Upload, legacy login, session expiry/limits, iOS runtime, and Android were not
  exercised. See the compatibility ledger for exact feature scope.

When adding tests, prefer a unit test for logic, a contract test for exact wire format,
and a reference-server integration test for behavior that spans modules.
