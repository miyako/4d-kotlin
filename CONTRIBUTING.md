# Contributing

Thanks for helping improve 4d-kotlin.

## Development setup

1. Install JDK 17+ (JDK 21 is used by CI).
2. Provide Gradle 8.10.2, or use the wrapper once generated.
3. Run the test suite:

   ```bash
   ./gradlew test
   ./gradlew :test:contract:test :test:integration:test
   ```

4. iOS work needs Xcode and the Kotlin/Native toolchain. Android work needs an Android
   SDK and `ANDROID_HOME`; Android targets are skipped otherwise.

## Pull requests

- Keep changes focused. Update the compatibility ledger when protocol behavior changes.
- Add a unit test for pure logic, a contract test for wire shape, and an integration test
  against `test/reference-server` for end-to-end behavior.
- Update the relevant document in `docs/` and `CHANGELOG.md`.
- Do not commit credentials, server data dumps, or generated build output.
- Never describe reference-server behavior as verified 4D behavior. Real-server
  verification needs a recorded test run and a ledger entry.

## Reporting protocol issues

Include the 4D version/build number, whether the REST server is exposed, the request
shape (with cookies and credentials removed), the raw response, and the compatibility
ledger status. Do not upload customer data.

## Code style

Match the surrounding Kotlin style: explicit types on public APIs, small functions,
structured errors, and no hidden global mutable state. Libraries must remain
Compose-optional and keep raw REST available.
