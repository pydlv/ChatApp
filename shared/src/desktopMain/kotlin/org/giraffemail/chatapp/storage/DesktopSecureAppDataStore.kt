package org.giraffemail.chatapp.storage

import com.sun.jna.platform.win32.Crypt32Util
import org.giraffemail.chatapp.model.PersistedAppData
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.AclEntry
import java.nio.file.attribute.AclEntryPermission
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.FileOwnerAttributeView
import java.nio.file.attribute.PosixFilePermissions
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Encrypted, owner-restricted Desktop persistence store.
 *
 * - Stores data in OS-appropriate private app data directory:
 *   Windows: %LOCALAPPDATA%\ChatApp\secure
 *   macOS:   ~/Library/Application Support/ChatApp/secure
 *   Linux:   $XDG_DATA_HOME/ChatApp/secure (or ~/.local/share/ChatApp/secure)
 * - Encrypts vault payload with AES-256-GCM (random 96-bit IV per write, atomic file swap).
 * - On Windows, protects the AES-256 master key using Windows DPAPI (CryptProtectData),
 *   bound to the current OS user credentials, and restricts NTFS ACLs to the file owner.
 * - On POSIX (macOS/Linux), restricts directory to 0700 and files to 0600.
 */
class DesktopSecureAppDataStore(
    private val secureDir: File = defaultSecureDirectory(),
) : AppDataStore {

    private val lock = Any()
    private val secureRandom = SecureRandom()
    private val isWindows = System.getProperty("os.name").orEmpty().contains("win", ignoreCase = true)

    private val vaultFile: File get() = File(secureDir, "vault.enc")
    private val dpapiKeyFile: File get() = File(secureDir, "master.key.dpapi")
    private val rawKeyFile: File get() = File(secureDir, "master.key")

    @Volatile
    private var cachedKey: SecretKey? = null

    @Volatile
    private var usingDpapi: Boolean = isWindows

    override val storageDescription: String
        get() {
            val protection = if (usingDpapi) {
                "AES-256-GCM + Windows DPAPI"
            } else {
                "AES-256-GCM (owner-only permissions)"
            }
            return "Encrypted vault ($protection) at ${secureDir.absolutePath}"
        }

    override fun load(): PersistedAppData = synchronized(lock) {
        ensureSecureDirectory()

        if (vaultFile.exists()) {
            return@synchronized runCatching {
                val key = getOrCreateMasterKey()
                val plaintext = decrypt(vaultFile.readBytes(), key)
                vaultJson.decodeFromString(PersistedAppData.serializer(), plaintext.decodeToString())
            }.getOrElse {
                PersistedAppData()
            }
        }

        PersistedAppData()
    }

    override fun save(data: PersistedAppData) = synchronized(lock) {
        saveLocked(data)
    }

    private fun saveLocked(data: PersistedAppData) {
        ensureSecureDirectory()
        val key = getOrCreateMasterKey()
        val jsonBytes = vaultJson.encodeToString(PersistedAppData.serializer(), data).encodeToByteArray()
        val encrypted = encrypt(jsonBytes, key)

        val tmpFile = File(secureDir, "vault.enc.tmp")
        tmpFile.writeBytes(encrypted)
        applyOwnerOnlyFilePermissions(tmpFile.toPath())

        try {
            Files.move(
                tmpFile.toPath(),
                vaultFile.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: Throwable) {
            Files.move(
                tmpFile.toPath(),
                vaultFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
            )
        }
        applyOwnerOnlyFilePermissions(vaultFile.toPath())
    }

    private fun getOrCreateMasterKey(): SecretKey {
        cachedKey?.let { return it }

        val keyBytes = if (isWindows) {
            loadOrCreateDpapiKey() ?: loadOrCreateFileKey()
        } else {
            usingDpapi = false
            loadOrCreateFileKey()
        }

        val secretKey = SecretKeySpec(keyBytes, "AES")
        cachedKey = secretKey
        return secretKey
    }

    private fun loadOrCreateDpapiKey(): ByteArray? = runCatching {
        if (dpapiKeyFile.exists()) {
            val protectedBlob = dpapiKeyFile.readBytes()
            val unprotected = Crypt32Util.cryptUnprotectData(protectedBlob)
            require(unprotected.size == AES_KEY_BYTES) { "Invalid DPAPI master key length" }
            usingDpapi = true
            return@runCatching unprotected
        }

        val freshKey = ByteArray(AES_KEY_BYTES).also { secureRandom.nextBytes(it) }
        val protectedBlob = Crypt32Util.cryptProtectData(freshKey)
        dpapiKeyFile.writeBytes(protectedBlob)
        applyOwnerOnlyFilePermissions(dpapiKeyFile.toPath())
        usingDpapi = true
        freshKey
    }.getOrNull()

    private fun loadOrCreateFileKey(): ByteArray {
        usingDpapi = false
        if (rawKeyFile.exists()) {
            val existing = rawKeyFile.readBytes()
            if (existing.size == AES_KEY_BYTES) {
                return existing
            }
        }
        val freshKey = ByteArray(AES_KEY_BYTES).also { secureRandom.nextBytes(it) }
        rawKeyFile.writeBytes(freshKey)
        applyOwnerOnlyFilePermissions(rawKeyFile.toPath())
        return freshKey
    }

    private fun encrypt(plaintext: ByteArray, key: SecretKey): ByteArray {
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)

        val out = ByteArray(MAGIC.size + iv.size + ciphertext.size)
        MAGIC.copyInto(out, destinationOffset = 0)
        iv.copyInto(out, destinationOffset = MAGIC.size)
        ciphertext.copyInto(out, destinationOffset = MAGIC.size + iv.size)
        return out
    }

    private fun decrypt(payload: ByteArray, key: SecretKey): ByteArray {
        require(payload.size > MAGIC.size + GCM_IV_BYTES) { "Corrupt vault payload" }
        val header = payload.copyOfRange(0, MAGIC.size)
        require(header.contentEquals(MAGIC)) { "Unsupported vault format" }

        val iv = payload.copyOfRange(MAGIC.size, MAGIC.size + GCM_IV_BYTES)
        val ciphertext = payload.copyOfRange(MAGIC.size + GCM_IV_BYTES, payload.size)

        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun ensureSecureDirectory() {
        if (!secureDir.exists()) {
            secureDir.mkdirs()
        }
        applyOwnerOnlyDirPermissions(secureDir.toPath())
    }

    private fun applyOwnerOnlyDirPermissions(path: Path) {
        runCatching {
            if (isWindows) {
                setWindowsOwnerOnlyAcl(path)
            } else {
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rwx------"))
            }
        }
    }

    private fun applyOwnerOnlyFilePermissions(path: Path) {
        runCatching {
            if (isWindows) {
                setWindowsOwnerOnlyAcl(path)
            } else {
                Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"))
            }
        }
    }

    private fun setWindowsOwnerOnlyAcl(path: Path) {
        val ownerView = Files.getFileAttributeView(path, FileOwnerAttributeView::class.java) ?: return
        val aclView = Files.getFileAttributeView(path, AclFileAttributeView::class.java) ?: return
        val owner = ownerView.owner ?: return
        val entry = AclEntry.newBuilder()
            .setType(AclEntryType.ALLOW)
            .setPrincipal(owner)
            .setPermissions(AclEntryPermission.values().toSet())
            .build()
        aclView.acl = listOf(entry)
    }

    companion object {
        private val MAGIC = byteArrayOf('C'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())
        private const val AES_KEY_BYTES = 32
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"

        fun defaultSecureDirectory(): File {
            val os = System.getProperty("os.name").orEmpty().lowercase()
            val home = System.getProperty("user.home").orEmpty()
            val baseDir = when {
                os.contains("win") -> {
                    val localAppData = System.getenv("LOCALAPPDATA")
                    if (!localAppData.isNullOrBlank()) {
                        File(localAppData, "ChatApp")
                    } else {
                        File(home, "AppData/Local/ChatApp")
                    }
                }

                os.contains("mac") -> File(home, "Library/Application Support/ChatApp")
                else -> {
                    val xdgDataHome = System.getenv("XDG_DATA_HOME")
                    if (!xdgDataHome.isNullOrBlank()) {
                        File(xdgDataHome, "ChatApp")
                    } else {
                        File(home, ".local/share/ChatApp")
                    }
                }
            }
            return File(baseDir, "secure")
        }
    }
}
