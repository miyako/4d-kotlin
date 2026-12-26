# Platforms

| Target | Status |
| --- | --- |
| JVM (desktop/server) | Compiled and tested |
| iOS arm64 / simulator arm64 | Compiles; runtime tests not yet run |
| Android | Conditional target; requires Android SDK |
| Browser/JS | Not supported or promised |

## JVM

Ktor CIO is used for JVM HTTP. The desktop sample and all tests use the JVM target.
Secure storage uses a private file store under a user directory; it is suitable for
desktop development but applications should review the storage location and permissions
for their threat model.

## iOS

Ktor Darwin is used. The secure-storage module uses the Keychain through
CoreFoundation/Security and the platform module uses Foundation. `iosMain` sources are in
common code plus platform actuals. The `iosArm64` SDK and Compose sample compile with the
Kotlin/Native 2.1.0 toolchain; the Keychain implementation compiles, but device/simulator
runtime behavior has not been exercised. No Swift package or Xcode project is checked in.

## Android

Android targets are included only when either the `fourd.android` Gradle property is
true or `ANDROID_HOME` is set. The transport targets Ktor OkHttp and the samples include
an Android activity entry point. Android secure-storage actuals use the standard
Android Keystore/shared-preferences path where configured; the Android build was not
exercised without an SDK.

## Configuration notes

- Android emulator to host: use `http://10.0.2.2:<port>` (the sample does this).
- iOS simulator to host: use the host's LAN/loopback address that is reachable from the
  simulator; `127.0.0.1` is not always the host.
- Production endpoints should use HTTPS. `allowInsecureHttp` is for local tests only.
- Reference-server default port is 19712; override with `FOURD_REFERENCE_PORT`.

## Kotlin and library versions

The build uses Kotlin 2.1.0, Ktor 3.0.2, kotlinx.serialization 1.7.3, coroutines 1.9.0,
SQLDelight 2.0.2, Compose Multiplatform 1.7.3, and KotlinPoet 1.18.1. Keep core API
binary compatibility in mind when changing shared interfaces.
