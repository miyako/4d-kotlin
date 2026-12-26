# Code generation

`four-d-codegen` is a JVM Gradle plugin plus a KotlinPoet generator. It consumes a 4D
catalog JSON snapshot and emits:

- `FourDModels.kt`: `@Serializable` data classes with `@FourDDataClass`, key/stamp
  mapping, nullable attributes, and read-only annotations where metadata says so.
- `FourDRepositories.kt`: typed repository wrappers over `FourDDataClass` with query,
  get, model mapping, save, delete, and function helpers.
- `FourDCodegenInfo.kt`: a generated marker with the schema hash.

## Applying the plugin

```kotlin
plugins {
    id("io.github.miyako.fourd.codegen")
    kotlin("plugin.serialization")
}

fourDCodegen {
    catalogFile.set(layout.projectDirectory.file("catalog.json"))
    outputDirectory.set(layout.projectDirectory.dir("build/generated/fourd"))
    packageName.set("com.example.employees.generated")
    generateDataClasses.set(true)
    generateRepositories.set(true)
    generateFunctions.set(true)
    generateRelations.set(true)
    generateDocumentation.set(true)
}

tasks.named("compileKotlin") {
    dependsOn("fourDGenerate")
}
```

Fetch `catalog.json` from `/rest/$catalog/$all` of your server. **The plugin does not
fetch a remote catalog itself**; capture the snapshot with any HTTP client, review it,
and commit or regenerate it deliberately.

Run:

```bash
./gradlew fourDGenerate
./gradlew fourDCheckCatalog -PfourdBaselineCatalog=... # configure baselineFile instead
```

`fourDCheckCatalog` compares the current catalog with an optional baseline and fails on
removed data classes/attributes or changed attribute types. It reports compatible changes
without failing.

## Limitations

- Attribute mapping is metadata-driven and intentionally conservative for unknown
  types: they fall back to `JsonElement`/arrays instead of guessing.
- Generated repositories are thin wrappers; raw REST remains available.
- Naming sanitization and singularization are deterministic but not perfect for every
  server naming scheme. Override or extend generated code for unusual catalogs.
- A schema hash in the generated header lets applications detect snapshot drift.
- The consumer must apply the Kotlin serialization compiler plugin; generated models and
  repositories rely on `@Serializable` and `.serializer()`.
- The module's tests compile the generated sources with an in-process Kotlin compiler and
  the serialization plugin, in addition to checking their text. Re-run those tests when
  changing the generator.
