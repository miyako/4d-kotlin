# Security policy and guidance

## Credentials and sensitive material

- Never log passwords, cookies, `Authorization` headers, or secure-storage values.
- Passwords are sent only in the JSON body of `$catalog/authentify` (force login) or
  configured legacy headers; request URLs contain no credentials.
- Session cookies are filtered to the configured origin. Persistent cookies and session
  material are stored only when the application enables persistence.
- `FourDLogger` receives request method/path and structured failures. Do not add logging
  of request/response bodies containing application secrets.

## Transport security

Use HTTPS for every production server. The SDK rejects non-HTTPS base URLs unless the
application explicitly sets `allowInsecureHttp = true`. That flag is intended for local
development and the in-memory reference server; never ship it enabled for a production
endpoint.

## Session persistence

When persist flags are enabled, use a platform secure storage implementation. The JVM
implementation stores a private file under the user directory with restrictive
permissions; the iOS implementation uses Keychain APIs. The Android target is
conditional and should be reviewed before production use. Choose an application-specific
`storageNamespace` so applications do not share session material.

## Data and locks

- `__STAMP` conflicts are surfaced; they are not auto-overwritten.
- Lock/unlock is advisory and session-scoped. Do not treat it as a distributed mutex.
- Stamp-aware deletes use a non-atomic GET preflight; critical invariants belong on the
  server.
- Offline uncertain operations are not blindly retried. Applications must make an
  explicit reconciliation decision.
- Uploads accept raw bytes. Validate file type, size, and destination server-side.

## Reporting

Report vulnerabilities privately to the maintainers where possible. Include affected
module/version, reproduction steps, and whether real server data could be exposed. Do not
include credentials, cookies, or customer data in reports.

## Non-goals

The SDK does not provide server-side authorization, end-to-end encryption, credential
storage beyond platform secure storage, or protection from malicious server responses.
Use 4D's REST authentication, TLS, and server-side access controls as the authority.
