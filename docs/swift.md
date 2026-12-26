# Swift interoperability

Kotlin Multiplatform iOS targets compile to a framework that Swift can import. The
repository defines iOS targets for the core, Compose, push, platform, and storage
modules, and the Compose sample exposes:

```kotlin
fun MainViewController(): UIViewController = ComposeUIViewController { ... }
```

Swift callers would use:

```swift
let controller = MainViewControllerKt.MainViewController()
```

or call suspending SDK functions through Kotlin/Native's generated completion-handler
bridges. Kotlin interfaces and sealed classes bridge as Objective-C-compatible types;
generic/function-type interop should be checked in the consuming Xcode project.

## Verification status

The iOS entry point and iOS actuals compile with the Kotlin/Native 2.1.0 toolchain
(including the Compose sample for `iosArm64`). Swift interoperability at runtime has not
been exercised in an Xcode project, so treat the Swift bridge as **unverified**. In
particular:

- Keychain storage actuals must be exercised on a device/simulator.
- Ktor Darwin session behavior and cookie persistence need a real 4D server test.
- Framework export configuration for a distributed Swift package is not included.

For a distributed iOS library, add a consumer framework configuration and validate the
generated header/API with Xcode. The common Kotlin API is the same one used by JVM and
Android.
