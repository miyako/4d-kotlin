# Authentication and sessions

## Force login (default)

`AuthenticationMode.FORCE_LOGIN` performs the modern flow:

1. Request `GET /rest/$catalog` as a guest if there is no active session.
2. `POST /rest/$catalog/authentify` with the supplied credentials.
3. Confirm the session through `GET /rest/$info` (configurable with
   `verificationPath`, and disableable with `verifyAfterLogin = false`).

`FourDClient.authenticateGuest()` and `FourDClient.login(username, password)` are thin
wrappers over the session layer. Credentials are never added to URLs and are not logged.

## Legacy login

`AuthenticationMode.LEGACY` is available for older deployments. Its header names are
configurable through `legacyHeaders`. It is deprecated by 4D for new applications and is
not exercised by the reference-server integration suite; treat it as unverified.

## Session state

`client.session` is a `StateFlow<SessionState>` with `Disconnected`, `Guest`,
`Authenticated`, `Expired`, and `Failed`. Compose users can use
`collectFourDSessionAsState()`.

- Guest state means the catalog/session bootstrap succeeded but no user is signed in.
- Authenticated carries optional username and verification info.
- Expired/Failed states let the UI present a deliberate next action; they never
  automatically retry credentials.

Concurrent login calls are serialized with a mutex in the session layer.

## Cookie persistence and restore

Cookie handling is centralized in the transport. When `persistCookies = true`, the
configured `FourDCookieStore` persists cookies through secure storage under
`storageNamespace`. Only cookies matching the configured server origin are sent.

`restoreSession()` validates persisted material (by default through `$info`) and returns
true only when the session is usable. Call it from application startup before issuing
authenticated requests. `storageNamespace` isolates applications sharing a device.

## Logout

`logout()` calls the directory logout endpoint, ignoring protocol errors so a best-effort
logout still clears local session material. The local cookie store is cleared either
way.

## Security notes

- Use HTTPS. `allowInsecureHttp` exists only for local development/test servers.
- `createPlatformSecureStorage()` stores JVM test data under a user-private directory and
  uses the iOS Keychain; treat storage contents as secrets.
- The SDK never emits credentials, auth headers, or cookie values through its logger.
- Session lifetime, concurrent-session limits (`HTTP 402`), permissions (`HTTP 403`), and
  CSRF/cookie policy behavior still need verification against each target 4D release.
