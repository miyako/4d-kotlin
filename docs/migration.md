# Migration and versioning

The SDK is currently on an unreleased `0.8.0-SNAPSHOT`. JVM artifacts can be published to
Maven Local with `publishJvmToMavenLocal`; Maven Central publication is not yet configured.
Treat the public API as pre-1.0 and pin an exact version or commit when depending on it.

## From a hand-written REST wrapper

1. Replace ad-hoc URL strings with `FourDRestUri` helpers or keep using `client.raw` when
   you need full control.
2. Route all requests through one configured `FourDClient` so cookies and session
   restoration are shared.
3. Map existing error handling to `FourDException`/`FourDError`; raw responses remain
   reachable if you need legacy behavior.
4. Adopt ORDA entities only where you want dirty tracking and stamp-conflict handling;
   raw REST is not deprecated.

## From an earlier 0.x snapshot

There may be source-level changes between snapshots. Check these areas when updating:

- Authentication: force login uses `authenticateGuest()` followed by `login()`, or the
  session's `auth` API. Ensure guest bootstrap is not skipped.
- Deletes: stamp preflight errors other than NotFound are propagated (previously a
  broad preflight catch could hide failures).
- Codegen: generated models are `data class`es using KotlinPoet; review generated output
  for naming changes and regenerate rather than editing generated files.
- Offline: cache-first queries return the exact cached page only; uncertain outbox
  operations require explicit action.

## Deprecation policy

Deprecate public APIs in a minor snapshot with a KDoc notice and keep a source-compatible
path for at least one subsequent snapshot where possible. Because the project is
pre-1.0, breaking changes may still occur; document them in `CHANGELOG.md` and update the
migration notes.
