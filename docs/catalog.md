# Catalog discovery

Catalog access uses the 4D REST catalog endpoints:

- `$catalog` exposes names/URIs (bootstrap-friendly).
- `$catalog/$all` adds attribute metadata and is the primary source for discovery.

`FourDCatalogParser` accepts both object-shaped and array-shaped `dataClasses`/
`singletons` sections, keeps unknown fields in raw objects, and recognizes attributes,
primary keys, calculated/alias/storage kinds, and function metadata. An attribute's
`identifying` flag can supply the key list when a separate `key` array is absent.

```kotlin
val catalog = client.catalog()              // cached
val refreshed = client.catalog(refresh = true)
val employeeDescriptor = refreshed.dataClass("Employees")
println(employeeDescriptor?.attributes?.keys)
```

The catalog is descriptive metadata, not a generated type system. The SDK works with
dynamic entities; optional code generation can turn a snapshot into Kotlin data classes
and repositories. See [codegen.md](codegen.md).

Access to `$catalog` can be anonymous for guest bootstrap, while `$catalog/$all` may
require a session on some servers. The data store falls back from `$catalog/$all` to
`$catalog` when the full metadata request fails. Production applications should still
authenticate before relying on complete metadata.
