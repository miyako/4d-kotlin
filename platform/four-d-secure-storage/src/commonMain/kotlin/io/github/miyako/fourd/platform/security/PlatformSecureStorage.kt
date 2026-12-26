package io.github.miyako.fourd.platform.security

import io.github.miyako.fourd.core.FourDSecureStorage

/**
 * Creates the platform's default secure storage for a namespace.
 *
 * - JVM: a per-user file with owner-only permissions (override with [JvmFileSecureStorage]
 *   or inject your own OS credential-store backed implementation).
 * - iOS: Keychain generic passwords keyed by service and namespace.
 *
 * Applications that need hardware-backed or enterprise-managed secrets should inject their
 * own [FourDSecureStorage] into `FourDClient.create`; the SDK never requires the default.
 */
expect fun createPlatformSecureStorage(namespace: String = "default"): FourDSecureStorage

internal fun sanitizeNamespace(namespace: String): String {
    val safe = namespace.trim().map { ch ->
        if (ch.isLetterOrDigit() || ch == '-' || ch == '_' || ch == '.') ch else '_'
    }.joinToString("")
    return safe.ifEmpty { "default" }
}
