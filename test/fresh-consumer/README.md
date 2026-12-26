# Fresh consumer

This is a standalone Gradle project, deliberately outside the repository's
`settings.gradle.kts`. It resolves the SDK only from Maven Local and is used to verify the
installation/import path as well as basic runtime behavior.

Publish the JVM artifacts from the repository root first (see the root README), then:

```bash
cd test/fresh-consumer
gradle run
```

Start `test/reference-server` or point `FOURD_BASE_URL` at a real 4D REST endpoint. The
default credentials are `admin`/`admin` for the reference server; set `FOURD_USERNAME` and
`FOURD_PASSWORD` for a real server. The consumer creates and deletes one employee when it
runs, so only use a disposable test database against a real server.
