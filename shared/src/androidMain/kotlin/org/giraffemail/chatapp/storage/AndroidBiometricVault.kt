package org.giraffemail.chatapp.storage

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import org.giraffemail.chatapp.model.PersistedAppData
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

sealed interface AndroidVaultUnlockResult {
    data class Unlocked(val store: AndroidSecureAppDataStore) : AndroidVaultUnlockResult
    data class Cancelled(val reason: String) : AndroidVaultUnlockResult
    data class KeyInvalidated(val reason: String) : AndroidVaultUnlockResult
    data class Error(val reason: String) : AndroidVaultUnlockResult
}

/**
 * Android Keystore + Biometric-backed encrypted vault using a KEK/DEK architecture:
 *
 * 1. When strong biometrics are enrolled:
 *    - A non-exportable AES-256-GCM Key Encryption Key (KEK) is generated in AndroidKeyStore
 *      with userAuthenticationRequired=true and per-use CryptoObject authentication.
 *    - On app initialization, BiometricPrompt authenticates with a CryptoObject bound to the KEK
 *      to wrap (first run) or unwrap (subsequent runs) a random 256-bit Data Encryption Key (DEK).
 *    - The unwrapped DEK stays only in RAM for the current session so chats & settings can be
 *      encrypted/saved continuously without re-prompting mid-conversation.
 * 2. When only weak biometrics or device credential (PIN/pattern/password) are enrolled:
 *    - Prompts via BiometricPrompt (BIOMETRIC_WEAK | DEVICE_CREDENTIAL) with a time-bound
 *      AndroidKeyStore KEK before unwrapping/creating the DEK.
 * 3. When no screen lock or biometrics are configured on the device:
 *    - Falls back to an AndroidKeyStore AES-256-GCM key in app-private noBackupFilesDir.
 */
class AndroidBiometricVaultManager(
    private val context: Context,
) {
    private val appContext = context.applicationContext
    private val secureDir = File(appContext.noBackupFilesDir, "secure")
    private val dekFile = File(secureDir, "dek.enc")
    private val vaultFile = File(secureDir, "vault.enc")
    private val modeFile = File(secureDir, "vault.mode")
    private val secureRandom = SecureRandom()

    fun unlock(
        activity: FragmentActivity,
        onResult: (AndroidVaultUnlockResult) -> Unit,
    ) {
        secureDir.mkdirs()

        val existingMode = readSavedMode()
        val mode = existingMode ?: detectBestMode()

        when (mode) {
            VaultMode.BIOMETRIC_STRONG_CRYPTO -> unlockWithStrongBiometricCrypto(activity, onResult)
            VaultMode.DEVICE_CREDENTIAL -> unlockWithDeviceCredential(activity, onResult)
            VaultMode.KEYSTORE_ONLY -> unlockWithKeystoreOnly(onResult)
        }
    }

    /**
     * Wipes the encrypted vault, wrapped DEK, and AndroidKeyStore aliases.
     * Used only if the user explicitly resets after OS biometric enrollment invalidated the key.
     */
    fun resetVault() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            listOf(ALIAS_BIOMETRIC_STRONG, ALIAS_DEVICE_CREDENTIAL, ALIAS_KEYSTORE_ONLY).forEach { alias ->
                if (ks.containsAlias(alias)) {
                    ks.deleteEntry(alias)
                }
            }
        }
        dekFile.delete()
        vaultFile.delete()
        modeFile.delete()
    }

    private fun detectBestMode(): VaultMode {
        val biometricManager = BiometricManager.from(appContext)
        if (biometricManager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
        ) {
            return VaultMode.BIOMETRIC_STRONG_CRYPTO
        }

        val credentialAuthenticators =
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
        if (biometricManager.canAuthenticate(credentialAuthenticators) ==
            BiometricManager.BIOMETRIC_SUCCESS
        ) {
            return VaultMode.DEVICE_CREDENTIAL
        }

        return VaultMode.KEYSTORE_ONLY
    }

    private fun unlockWithStrongBiometricCrypto(
        activity: FragmentActivity,
        onResult: (AndroidVaultUnlockResult) -> Unit,
    ) {
        val isInitializing = !dekFile.exists()
        val cipher = try {
            val kek = getOrCreateStrongBiometricKek()
            Cipher.getInstance(AES_GCM_TRANSFORMATION).apply {
                if (isInitializing) {
                    init(Cipher.ENCRYPT_MODE, kek)
                } else {
                    val (iv, _) = readWrappedDek()
                    init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(GCM_TAG_BITS, iv))
                }
            }
        } catch (e: KeyPermanentlyInvalidatedException) {
            onResult(
                AndroidVaultUnlockResult.KeyInvalidated(
                    "Biometric enrollment changed on this device, which invalidated the hardware encryption key.",
                ),
            )
            return
        } catch (t: Throwable) {
            onResult(
                AndroidVaultUnlockResult.Error(
                    t.message ?: "Unable to initialize biometric encryption cipher.",
                ),
            )
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authenticatedCipher = result.cryptoObject?.cipher
                    if (authenticatedCipher == null) {
                        onResult(AndroidVaultUnlockResult.Error("Biometric CryptoObject was missing."))
                        return
                    }
                    try {
                        val dek = if (isInitializing) {
                            val rawDek = ByteArray(AES_KEY_BYTES).also { secureRandom.nextBytes(it) }
                            val wrapped = authenticatedCipher.doFinal(rawDek)
                            writeWrappedDek(authenticatedCipher.iv, wrapped)
                            saveMode(VaultMode.BIOMETRIC_STRONG_CRYPTO)
                            SecretKeySpec(rawDek, "AES")
                        } else {
                            val (_, wrapped) = readWrappedDek()
                            val rawDek = authenticatedCipher.doFinal(wrapped)
                            SecretKeySpec(rawDek, "AES")
                        }

                        onResult(
                            AndroidVaultUnlockResult.Unlocked(
                                AndroidSecureAppDataStore(
                                    appContext = appContext,
                                    secureDir = secureDir,
                                    dataKey = dek,
                                    storageDescription = "Encrypted vault (AES-256-GCM + Android Keystore Biometric CryptoObject)",
                                ),
                            ),
                        )
                    } catch (t: Throwable) {
                        onResult(
                            AndroidVaultUnlockResult.Error(
                                "Failed to unlock encrypted vault: ${t.message ?: t::class.simpleName}",
                            ),
                        )
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onResult(AndroidVaultUnlockResult.Cancelled(errString.toString()))
                }
            },
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(if (isInitializing) "Protect ChatApp Vault" else "Unlock ChatApp")
            .setSubtitle(
                if (isInitializing) {
                    "Authenticate with biometrics to create your encrypted chat vault"
                } else {
                    "Authenticate with biometrics to decrypt your chats & server settings"
                },
            )
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText("Cancel")
            .build()

        prompt.authenticate(promptInfo, BiometricPrompt.CryptoObject(cipher))
    }

    private fun unlockWithDeviceCredential(
        activity: FragmentActivity,
        onResult: (AndroidVaultUnlockResult) -> Unit,
    ) {
        val isInitializing = !dekFile.exists()
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    try {
                        val kek = getOrCreateDeviceCredentialKek()
                        val dek = if (isInitializing) {
                            val rawDek = ByteArray(AES_KEY_BYTES).also { secureRandom.nextBytes(it) }
                            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION).apply {
                                init(Cipher.ENCRYPT_MODE, kek)
                            }
                            val wrapped = cipher.doFinal(rawDek)
                            writeWrappedDek(cipher.iv, wrapped)
                            saveMode(VaultMode.DEVICE_CREDENTIAL)
                            SecretKeySpec(rawDek, "AES")
                        } else {
                            val (iv, wrapped) = readWrappedDek()
                            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION).apply {
                                init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(GCM_TAG_BITS, iv))
                            }
                            SecretKeySpec(cipher.doFinal(wrapped), "AES")
                        }

                        onResult(
                            AndroidVaultUnlockResult.Unlocked(
                                AndroidSecureAppDataStore(
                                    appContext = appContext,
                                    secureDir = secureDir,
                                    dataKey = dek,
                                    storageDescription = "Encrypted vault (AES-256-GCM + Android Keystore Device Lock)",
                                ),
                            ),
                        )
                    } catch (e: KeyPermanentlyInvalidatedException) {
                        onResult(
                            AndroidVaultUnlockResult.KeyInvalidated(
                                "Device lock credentials changed, which invalidated the Keystore key.",
                            ),
                        )
                    } catch (t: Throwable) {
                        onResult(
                            AndroidVaultUnlockResult.Error(
                                "Failed to unlock vault: ${t.message ?: t::class.simpleName}",
                            ),
                        )
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    onResult(AndroidVaultUnlockResult.Cancelled(errString.toString()))
                }
            },
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(if (isInitializing) "Protect ChatApp Vault" else "Unlock ChatApp")
            .setSubtitle("Verify your identity to decrypt chats & server settings")
            .setAllowedAuthenticators(
                BiometricManager.Authenticators.BIOMETRIC_WEAK or
                    BiometricManager.Authenticators.DEVICE_CREDENTIAL,
            )
            .build()

        prompt.authenticate(promptInfo)
    }

    private fun unlockWithKeystoreOnly(
        onResult: (AndroidVaultUnlockResult) -> Unit,
    ) {
        try {
            val kek = getOrCreatePlainKeystoreKek()
            val dek = if (!dekFile.exists()) {
                val rawDek = ByteArray(AES_KEY_BYTES).also { secureRandom.nextBytes(it) }
                val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION).apply {
                    init(Cipher.ENCRYPT_MODE, kek)
                }
                val wrapped = cipher.doFinal(rawDek)
                writeWrappedDek(cipher.iv, wrapped)
                saveMode(VaultMode.KEYSTORE_ONLY)
                SecretKeySpec(rawDek, "AES")
            } else {
                val (iv, wrapped) = readWrappedDek()
                val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION).apply {
                    init(Cipher.DECRYPT_MODE, kek, GCMParameterSpec(GCM_TAG_BITS, iv))
                }
                SecretKeySpec(cipher.doFinal(wrapped), "AES")
            }

            onResult(
                AndroidVaultUnlockResult.Unlocked(
                    AndroidSecureAppDataStore(
                        appContext = appContext,
                        secureDir = secureDir,
                        dataKey = dek,
                        storageDescription = "Encrypted vault (AES-256-GCM + Android Keystore; enroll biometrics to require unlock)",
                    ),
                ),
            )
        } catch (t: Throwable) {
            onResult(
                AndroidVaultUnlockResult.Error(
                    "Failed to open Keystore vault: ${t.message ?: t::class.simpleName}",
                ),
            )
        }
    }

    private fun getOrCreateStrongBiometricKek(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS_BIOMETRIC_STRONG, null) as? SecretKey)?.let { return it }

        val specBuilder = KeyGenParameterSpec.Builder(
            ALIAS_BIOMETRIC_STRONG,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            specBuilder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        } else {
            @Suppress("DEPRECATION")
            specBuilder.setUserAuthenticationValidityDurationSeconds(-1)
        }

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(specBuilder.build())
            generateKey()
        }
    }

    private fun getOrCreateDeviceCredentialKek(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS_DEVICE_CREDENTIAL, null) as? SecretKey)?.let { return it }

        val specBuilder = KeyGenParameterSpec.Builder(
            ALIAS_DEVICE_CREDENTIAL,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setUserAuthenticationRequired(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            specBuilder.setUserAuthenticationParameters(
                60,
                KeyProperties.AUTH_BIOMETRIC_STRONG or KeyProperties.AUTH_DEVICE_CREDENTIAL,
            )
        } else {
            @Suppress("DEPRECATION")
            specBuilder.setUserAuthenticationValidityDurationSeconds(60)
        }

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(specBuilder.build())
            generateKey()
        }
    }

    private fun getOrCreatePlainKeystoreKek(): SecretKey {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getKey(ALIAS_KEYSTORE_ONLY, null) as? SecretKey)?.let { return it }

        val spec = KeyGenParameterSpec.Builder(
            ALIAS_KEYSTORE_ONLY,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(spec)
            generateKey()
        }
    }

    private fun writeWrappedDek(iv: ByteArray, wrapped: ByteArray) {
        val out = ByteArray(1 + iv.size + wrapped.size)
        out[0] = iv.size.toByte()
        iv.copyInto(out, destinationOffset = 1)
        wrapped.copyInto(out, destinationOffset = 1 + iv.size)

        val tmp = File(secureDir, "dek.enc.tmp")
        tmp.writeBytes(out)
        if (!tmp.renameTo(dekFile)) {
            dekFile.writeBytes(out)
            tmp.delete()
        }
    }

    private fun readWrappedDek(): Pair<ByteArray, ByteArray> {
        val bytes = dekFile.readBytes()
        require(bytes.size > 2) { "Corrupt DEK file" }
        val ivLen = bytes[0].toInt() and 0xFF
        require(bytes.size > 1 + ivLen) { "Corrupt DEK IV" }
        val iv = bytes.copyOfRange(1, 1 + ivLen)
        val wrapped = bytes.copyOfRange(1 + ivLen, bytes.size)
        return iv to wrapped
    }

    private fun saveMode(mode: VaultMode) {
        modeFile.writeText(mode.name)
    }

    private fun readSavedMode(): VaultMode? {
        if (!modeFile.exists()) return null
        return runCatching { VaultMode.valueOf(modeFile.readText().trim()) }.getOrNull()
    }

    private enum class VaultMode {
        BIOMETRIC_STRONG_CRYPTO,
        DEVICE_CREDENTIAL,
        KEYSTORE_ONLY,
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val ALIAS_BIOMETRIC_STRONG = "org.giraffemail.chatapp.kek.biometric_strong"
        private const val ALIAS_DEVICE_CREDENTIAL = "org.giraffemail.chatapp.kek.device_credential"
        private const val ALIAS_KEYSTORE_ONLY = "org.giraffemail.chatapp.kek.keystore_only"
        private const val AES_KEY_BYTES = 32
        private const val GCM_TAG_BITS = 128
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    }
}

class AndroidSecureAppDataStore(
    @Suppress("UNUSED_PARAMETER")
    private val appContext: Context,
    private val secureDir: File,
    private val dataKey: SecretKey,
    override val storageDescription: String,
) : AppDataStore {

    private val lock = Any()
    private val secureRandom = SecureRandom()
    private val vaultFile = File(secureDir, "vault.enc")

    override fun load(): PersistedAppData = synchronized(lock) {
        secureDir.mkdirs()

        if (vaultFile.exists()) {
            return@synchronized runCatching {
                val plaintext = decrypt(vaultFile.readBytes())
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
        secureDir.mkdirs()
        val jsonBytes = vaultJson.encodeToString(PersistedAppData.serializer(), data).encodeToByteArray()
        val encrypted = encrypt(jsonBytes)

        val tmp = File(secureDir, "vault.enc.tmp")
        tmp.writeBytes(encrypted)
        if (!tmp.renameTo(vaultFile)) {
            vaultFile.writeBytes(encrypted)
            tmp.delete()
        }
    }

    private fun encrypt(plaintext: ByteArray): ByteArray {
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, dataKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)

        val out = ByteArray(MAGIC.size + iv.size + ciphertext.size)
        MAGIC.copyInto(out, destinationOffset = 0)
        iv.copyInto(out, destinationOffset = MAGIC.size)
        ciphertext.copyInto(out, destinationOffset = MAGIC.size + iv.size)
        return out
    }

    private fun decrypt(payload: ByteArray): ByteArray {
        require(payload.size > MAGIC.size + GCM_IV_BYTES) { "Corrupt vault payload" }
        val header = payload.copyOfRange(0, MAGIC.size)
        require(header.contentEquals(MAGIC)) { "Unsupported vault format" }

        val iv = payload.copyOfRange(MAGIC.size, MAGIC.size + GCM_IV_BYTES)
        val ciphertext = payload.copyOfRange(MAGIC.size + GCM_IV_BYTES, payload.size)

        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, dataKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    companion object {
        private val MAGIC = byteArrayOf('C'.code.toByte(), 'A'.code.toByte(), 'V'.code.toByte(), '1'.code.toByte())
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    }
}
