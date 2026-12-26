# AGENTS.md

This file gives coding agents the non-negotiable rules for changing this repository.

## Ground rules

1. Read `DESIGN.md` before changing public behavior. It is the product/architecture brief.
2. Never claim that behavior is verified against a real 4D Server unless a recorded test
   run against that server version exists. Update `compatibility/4d-rest.yaml` with dates
   and test-suite names only when that is true.
3. Keep the dependency layering: `core` modules must not depend on Compose or optional
   extensions. A core module may depend only on lower core modules.
4. All network access goes through `FourDHttpTransport`. Do not add a second HTTP stack,
   and do not bypass cookie/session handling in ORDA or Compose code.
5. Never log passwords, cookies, `Authorization` headers, or secure-storage contents.
6. `FourDRestResponse` is lossless. New helpers must not discard raw JSON, status codes,
   or headers needed by callers using the raw REST escape hatch.
7. Prefer structured `FourDError` values. Map HTTP and `__STATUS` failures consistently.
8. Do not invent optimistic-sync guarantees. The outbox is conservative: uncertain
   operations are not automatically retried, and locking is advisory and session-scoped.

## Build commands

Set `JAVA_HOME` and `GRADLE_USER_HOME` for the local toolchain, then:

```bash
./gradlew test
./gradlew :test:contract:test :test:integration:test
./gradlew :test:reference-server:run
```

Android targets are conditional on an Android SDK. The default reference-server port
is **19712**; tests and docs must use that unless an environment override is documented.

## Source conventions

- Base package: `io.github.miyako.fourd`.
- Public API is explicit; prefer small interfaces for data classes, entities, selections,
  and stores over leaking implementation types.
- Suspend functions perform I/O. Pure transformations and builders stay non-suspend.
- Preserve unknown JSON keys and forward-compatible REST directives through raw access
  and `additionalParameters`.
- Add a test for every protocol-shape change and a reference-server integration test for
  every end-to-end behavior change.

## Generated code

The codegen tests verify generated source text and compile the generated models and
repositories with the Kotlin compiler plus serialization plugin. When changing the
generator, keep that compile test passing and consider a real consumer project check.

## Documentation and compatibility

A feature can be `planned`, `implemented`, `unverified`, `verified`, `unsupported`, or
`deprecated`. When in doubt, use `unverified`. The reference server is a test double, not
a 4D certification target.
