package io.github.miyako.fourd.platform

/** Descriptive platform information. Useful for diagnostics and device registration. */
data class FourDPlatformInfo(
    val name: String,
    val version: String? = null,
    val isJvm: Boolean = false,
    val isApple: Boolean = false,
)

expect fun fourDPlatformInfo(): FourDPlatformInfo

/** Generates a new random identifier for a device registration. Persist it in application storage. */
expect fun fourDNewDeviceId(): String
