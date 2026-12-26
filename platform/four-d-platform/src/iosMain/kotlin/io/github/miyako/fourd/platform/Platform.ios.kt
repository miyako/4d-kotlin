package io.github.miyako.fourd.platform

import platform.Foundation.NSUUID
import platform.Foundation.NSProcessInfo

actual fun fourDPlatformInfo(): FourDPlatformInfo = FourDPlatformInfo(
    name = "iOS",
    version = NSProcessInfo.processInfo.operatingSystemVersionString,
    isJvm = false,
    isApple = true,
)

actual fun fourDNewDeviceId(): String = NSUUID().UUIDString
