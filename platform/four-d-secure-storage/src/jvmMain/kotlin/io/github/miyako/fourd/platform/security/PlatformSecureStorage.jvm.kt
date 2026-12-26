package io.github.miyako.fourd.platform.security

import io.github.miyako.fourd.core.FourDJson
import io.github.miyako.fourd.core.FourDSecureStorage
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermission

/**
 * Per-user JVM storage. It is private to the OS account but **not encrypted**; on desktops
 * that offer a keychain/credential vault, inject an adapter backed by that vault instead.
 */
class JvmFileSecureStorage(
    private val directory: File = defaultDirectory(),
) : FourDSecureStorage {
    private val mutex = Mutex()
    private val values = LinkedHashMap<String, String>()
    private var loaded = false
    private val file: File get() = File(directory, "secure-storage.json")

    private suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            if (loaded) return@withLock
            runCatching {
                if (file.exists()) {
                    val decoded = FourDJson.decodeFromString(
                        MapSerializer(String.serializer(), String.serializer()),
                        file.readText(),
                    )
                    values.putAll(decoded)
                }
            }
            loaded = true
        }
    }

    override suspend fun read(key: String): String? {
        ensureLoaded()
        return mutex.withLock { values[key] }
    }

    override suspend fun write(key: String, value: String) {
        ensureLoaded()
        mutex.withLock {
            values[key] = value
            persist()
        }
    }

    override suspend fun delete(key: String) {
        ensureLoaded()
        mutex.withLock {
            if (values.remove(key) != null) persist()
        }
    }

    override suspend fun clear() {
        ensureLoaded()
        mutex.withLock {
            values.clear()
            persist()
        }
    }

    private fun persist() {
        directory.mkdirs()
        val temp = File(directory, "secure-storage.json.tmp")
        temp.writeText(FourDJson.encodeToString(
            MapSerializer(String.serializer(), String.serializer()),
            values.toMap(),
        ))
        restrictPermissions(temp)
        runCatching {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        }.onFailure {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
        restrictPermissions(file)
    }

    private fun restrictPermissions(target: File) {
        runCatching {
            val view = Files.getFileAttributeView(target.toPath(), java.nio.file.attribute.PosixFileAttributeView::class.java)
            view?.setPermissions(
                setOf(PosixFilePermission.OWNER_READ, PosixFilePermission.OWNER_WRITE),
            )
        }
    }

    companion object {
        fun defaultDirectory(): File =
            File(System.getProperty("user.home") ?: ".", ".fourd/secure")
    }
}

actual fun createPlatformSecureStorage(namespace: String): FourDSecureStorage =
    JvmFileSecureStorage(File(JvmFileSecureStorage.defaultDirectory(), sanitizeNamespace(namespace)))
