package io.github.miyako.fourd.platform.security

import io.github.miyako.fourd.core.FourDSecureStorage
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.set
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDataCreate
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreate
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringCreateWithCString
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFStringEncodingUTF8
import platform.Foundation.NSArray
import platform.Foundation.NSDictionary
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitAll
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnAttributes
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Keychain-backed storage. Items are device-only and not synchronized to iCloud, and are
 * readable after the first unlock so background synchronization can restore a session.
 *
 * The implementation uses CoreFoundation dictionaries directly instead of relying on
 * Objective-C bridging of Swift collections, which is not available in Kotlin/Native.
 */
@OptIn(ExperimentalForeignApi::class)
class IosKeychainSecureStorage(
    private val service: String = "io.github.miyako.fourd.secure",
    private val namespace: String = "default",
) : FourDSecureStorage {
    private fun account(key: String): String = "$namespace.$key"

    private fun stringRef(value: String): CFStringRef? =
        CFStringCreateWithCString(kCFAllocatorDefault, value, kCFStringEncodingUTF8)

    private fun dataRef(value: ByteArray): CFDataRef? = if (value.isEmpty()) {
        CFDataCreate(kCFAllocatorDefault, null, 0)
    } else {
        value.usePinned { pinned ->
            CFDataCreate(kCFAllocatorDefault, pinned.addressOf(0).reinterpret<UByteVar>(), value.size.toLong())
        }
    }

    private fun dictionary(items: Map<CFTypeRef?, CFTypeRef?>): CFDictionaryRef? = memScoped {
        val keys = allocArray<CFTypeRefVar>(items.size)
        val values = allocArray<CFTypeRefVar>(items.size)
        var index = 0
        for ((key, value) in items) {
            keys[index] = key
            values[index] = value
            index++
        }
        CFDictionaryCreate(
            kCFAllocatorDefault,
            keys.reinterpret(),
            values.reinterpret(),
            items.size.toLong(),
            null,
            null,
        )
    }

    private fun baseItems(key: String, serviceRef: CFStringRef?, accountRef: CFStringRef?): MutableMap<CFTypeRef?, CFTypeRef?> =
        mutableMapOf(
            kSecClass to kSecClassGenericPassword,
            kSecAttrService to serviceRef,
            kSecAttrAccount to accountRef,
        )

    override suspend fun read(key: String): String? {
        val serviceRef = stringRef(service) ?: return null
        val accountRef = stringRef(account(key)) ?: return null
        val items = baseItems(key, serviceRef, accountRef).apply {
            put(kSecReturnData, kCFBooleanTrue)
            put(kSecMatchLimit, kSecMatchLimitOne)
        }
        val query = dictionary(items) ?: return null
        return try {
            memScoped {
                val result = alloc<CFTypeRefVar>()
                val status = SecItemCopyMatching(query, result.ptr)
                if (status == errSecItemNotFound || status != errSecSuccess) return@memScoped null
                val data = result.value?.asDataRef() ?: return@memScoped null
                val length = CFDataGetLength(data).toInt()
                val bytes = CFDataGetBytePtr(data)
                if (length == 0) ByteArray(0).decodeToString() else bytes?.readBytes(length)?.decodeToString()
            }
        } finally {
            CFRelease(query)
            serviceRef?.let { CFRelease(it) }
            accountRef?.let { CFRelease(it) }
        }
    }

    override suspend fun write(key: String, value: String) {
        val serviceRef = stringRef(service) ?: return
        val accountRef = stringRef(account(key)) ?: return
        val dataRef = dataRef(value.encodeToByteArray()) ?: return
        val items = baseItems(key, serviceRef, accountRef).apply {
            put(kSecValueData, dataRef)
            put(kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
        }
        val query = dictionary(items) ?: return
        try {
            SecItemDelete(query)
            SecItemAdd(query, null)
        } finally {
            CFRelease(query)
            CFRelease(dataRef)
            serviceRef?.let { CFRelease(it) }
            accountRef?.let { CFRelease(it) }
        }
    }

    override suspend fun delete(key: String) {
        val serviceRef = stringRef(service) ?: return
        val accountRef = stringRef(account(key)) ?: return
        val query = dictionary(baseItems(key, serviceRef, accountRef)) ?: return
        try {
            SecItemDelete(query)
        } finally {
            CFRelease(query)
            serviceRef?.let { CFRelease(it) }
            accountRef?.let { CFRelease(it) }
        }
    }

    override suspend fun clear() {
        val serviceRef = stringRef(service) ?: return
        val items = mutableMapOf<CFTypeRef?, CFTypeRef?>(
            kSecClass to kSecClassGenericPassword,
            kSecAttrService to serviceRef,
            kSecReturnAttributes to kCFBooleanTrue,
            kSecMatchLimit to kSecMatchLimitAll,
        )
        val query = dictionary(items) ?: return
        val accounts = mutableListOf<String>()
        try {
            memScoped {
                val result = alloc<CFTypeRefVar>()
                val status = SecItemCopyMatching(query, result.ptr)
                if (status == errSecSuccess) {
                    val array = result.value?.asNSArray()
                    if (array != null) {
                        val count = array.count.toInt()
                        for (index in 0 until count) {
                            val dictionary = array.objectAtIndex(index.toULong()) as? NSDictionary ?: continue
                            val account = dictionary.objectForKey(kSecAttrAccount) as? NSString
                            val text = account?.toString() ?: continue
                            val prefix = "$namespace."
                            if (text.startsWith(prefix)) accounts += text.removePrefix(prefix)
                        }
                    }
                }
            }
        } finally {
            CFRelease(query)
            serviceRef?.let { CFRelease(it) }
        }
        for (account in accounts) delete(account)
    }

    private fun CFTypeRef.asDataRef(): CFDataRef? {
        // CFData and NSData are toll-free bridged; going through NSData avoids raw-pointer casts.
        return (this as? NSData)?.let { data ->
            dataRef(data.toByteArray() ?: return null)
        }
    }

    private fun CFTypeRef.asNSArray(): NSArray? = this as? NSArray

    private fun NSData.toByteArray(): ByteArray? {
        val length = this.length.toInt()
        if (length == 0) return ByteArray(0)
        val pointer = this.bytes ?: return null
        return pointer.readBytes(length)
    }
}

actual fun createPlatformSecureStorage(namespace: String): FourDSecureStorage =
    IosKeychainSecureStorage(namespace = sanitizeNamespace(namespace))
