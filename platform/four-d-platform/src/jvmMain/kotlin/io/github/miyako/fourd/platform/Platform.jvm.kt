package io.github.miyako.fourd.platform

import java.util.UUID

actual fun fourDPlatformInfo(): FourDPlatformInfo = FourDPlatformInfo(
    name = System.getProperty("os.name") ?: "JVM",
    version = System.getProperty("os.version"),
    isJvm = true,
    isApple = (System.getProperty("os.name") ?: "").contains("Mac", ignoreCase = true),
)

actual fun fourDNewDeviceId(): String = UUID.randomUUID().toString()
