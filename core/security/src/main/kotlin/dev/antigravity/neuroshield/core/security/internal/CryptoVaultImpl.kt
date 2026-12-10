package dev.antigravity.neuroshield.core.security.internal

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import dev.antigravity.neuroshield.core.common.domain.DispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import dev.antigravity.neuroshield.core.security.domain.CryptoVault
import dev.antigravity.neuroshield.core.security.domain.EncryptedPayload
import kotlinx.coroutines.withContext
import java.security.KeyStore
import java.security.NoSuchProviderException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal interface KeyStoreBackend {
    val isStrongBoxBacked: Boolean
    fun generateKey(alias: String, requireBiometrics: Boolean): Boolean
    fun getKey(alias: String): SecretKey?
    fun containsAlias(alias: String): Boolean
}

internal class AndroidKeyStoreBackend : KeyStoreBackend {
    private var _isStrongBoxBacked: Boolean = false
    override val isStrongBoxBacked: Boolean get() = _isStrongBoxBacked

    private val keyStore: KeyStore by lazy {
        KeyStore.getInstance("AndroidKeyStore").apply {
            load(null)
        }
    }

    override fun generateKey(alias: String, requireBiometrics: Boolean): Boolean {
        // Attempt StrongBox HSM key derivation first (NFR-02)
        return try {
            generateAesKey(alias, requireBiometrics, useStrongBox = true)
            _isStrongBoxBacked = true
            true
        } catch (t: Throwable) {
            // Gracefully fallback to standard Android TEE Keymaster without interrupting business flow
            try {
                generateAesKey(alias, requireBiometrics, useStrongBox = false)
                _isStrongBoxBacked = false
                false
            } catch (fallbackError: Throwable) {
                _isStrongBoxBacked = false
                throw fallbackError
            }
        }
    }

    private fun generateAesKey(alias: String, requireBiometrics: Boolean, useStrongBox: Boolean) {
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            "AndroidKeyStore"
        )

        val builder = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)

        if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            builder.setIsStrongBoxBacked(true)
        }

        if (requireBiometrics) {
            builder.setUserAuthenticationRequired(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            } else {
                @Suppress("DEPRECATION")
                builder.setUserAuthenticationValidityDurationSeconds(-1)
            }
        }

        keyGenerator.init(builder.build())
        keyGenerator.generateKey()
    }

    override fun getKey(alias: String): SecretKey? {
        return keyStore.getKey(alias, null) as? SecretKey
    }

    override fun containsAlias(alias: String): Boolean {
        return keyStore.containsAlias(alias)
    }
}

internal class DefaultSoftwareKeyStoreBackend(
    var simulateStrongBox: Boolean = true,
    var shouldFailStrongBox: Boolean = false
) : KeyStoreBackend {
    private val keyStoreMap = mutableMapOf<String, SecretKey>()
    private var _isStrongBoxBacked: Boolean = false
    override val isStrongBoxBacked: Boolean get() = _isStrongBoxBacked

    override fun generateKey(alias: String, requireBiometrics: Boolean): Boolean {
        if (simulateStrongBox && !shouldFailStrongBox) {
            _isStrongBoxBacked = true
        } else {
            _isStrongBoxBacked = false
        }
        val keyGen = KeyGenerator.getInstance("AES")
        keyGen.init(256)
        val key = keyGen.generateKey()
        keyStoreMap[alias] = key
        return _isStrongBoxBacked
    }

    override fun getKey(alias: String): SecretKey? = keyStoreMap[alias]

    override fun containsAlias(alias: String): Boolean = keyStoreMap.containsKey(alias)
}

internal class CryptoVaultImpl(
    private val dispatcherProvider: DispatcherProvider,
    internal val keyStoreBackend: KeyStoreBackend = createDefaultKeyStoreBackend()
) : CryptoVault {

    companion object {
        private const val TRANSFORMATION_AES_GCM = "AES/GCM/NoPadding"
        private const val AUTH_TAG_LEN_BITS = 128

        internal fun createDefaultKeyStoreBackend(): KeyStoreBackend {
            return try {
                AndroidKeyStoreBackend()
            } catch (_: NoSuchProviderException) {
                DefaultSoftwareKeyStoreBackend()
            } catch (_: Throwable) {
                DefaultSoftwareKeyStoreBackend()
            }
        }
    }

    override val isStrongBoxBacked: Boolean
        get() = keyStoreBackend.isStrongBoxBacked

    override suspend fun initializeKey(alias: String, requireBiometrics: Boolean): ShieldResult<Unit> =
        withContext(dispatcherProvider.security) {
            try {
                keyStoreBackend.generateKey(alias, requireBiometrics)
                ShieldResult.Success(Unit)
            } catch (t: Throwable) {
                ShieldResult.Failure(
                    ShieldError.SecurityError.CryptographicOperationFailed(
                        "Failed to generate KeyStore key for alias $alias: ${t.message}",
                        t
                    )
                )
            }
        }

    override suspend fun encryptData(
        alias: String,
        plainBytes: ByteArray,
        authenticatedCipher: Cipher?
    ): ShieldResult<EncryptedPayload> = withContext(dispatcherProvider.security) {
        try {
            if (authenticatedCipher != null) {
                val cipherText = authenticatedCipher.doFinal(plainBytes)
                val iv = authenticatedCipher.iv
                    ?: return@withContext ShieldResult.Failure(
                        ShieldError.SecurityError.CryptographicOperationFailed("Cipher IV is null")
                    )
                return@withContext ShieldResult.Success(
                    EncryptedPayload(
                        cipherText = cipherText,
                        initializationVector = iv,
                        authenticationTagLenBits = AUTH_TAG_LEN_BITS
                    )
                )
            }

            if (!keyStoreBackend.containsAlias(alias)) {
                keyStoreBackend.generateKey(alias, requireBiometrics = false)
            }

            val secretKey = keyStoreBackend.getKey(alias)
                ?: return@withContext ShieldResult.Failure(
                    ShieldError.SecurityError.CryptographicOperationFailed("Key alias $alias not found")
                )

            val cipher = Cipher.getInstance(TRANSFORMATION_AES_GCM)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            val cipherText = cipher.doFinal(plainBytes)
            val iv = cipher.iv

            ShieldResult.Success(
                EncryptedPayload(
                    cipherText = cipherText,
                    initializationVector = iv,
                    authenticationTagLenBits = AUTH_TAG_LEN_BITS
                )
            )
        } catch (t: Throwable) {
            ShieldResult.Failure(
                ShieldError.SecurityError.CryptographicOperationFailed(
                    "Encryption failed for alias $alias: ${t.message}",
                    t
                )
            )
        }
    }

    override suspend fun decryptData(
        alias: String,
        payload: EncryptedPayload,
        authenticatedCipher: Cipher?
    ): ShieldResult<ByteArray> = withContext(dispatcherProvider.security) {
        try {
            if (authenticatedCipher != null) {
                val plainText = authenticatedCipher.doFinal(payload.cipherText)
                return@withContext ShieldResult.Success(plainText)
            }

            val secretKey = keyStoreBackend.getKey(alias)
                ?: return@withContext ShieldResult.Failure(
                    ShieldError.SecurityError.CryptographicOperationFailed("Key alias $alias not found")
                )

            val cipher = Cipher.getInstance(TRANSFORMATION_AES_GCM)
            val spec = GCMParameterSpec(payload.authenticationTagLenBits, payload.initializationVector)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, spec)
            val plainText = cipher.doFinal(payload.cipherText)

            ShieldResult.Success(plainText)
        } catch (badTag: AEADBadTagException) {
            ShieldResult.Failure(
                ShieldError.SecurityError.CryptographicOperationFailed(
                    "AEAD Authentication Tag mismatch. Data tampered or corrupted.",
                    badTag
                )
            )
        } catch (t: Throwable) {
            ShieldResult.Failure(
                ShieldError.SecurityError.CryptographicOperationFailed(
                    "Decryption failed for alias $alias: ${t.message}",
                    t
                )
            )
        }
    }

    override fun getBiometricCipher(alias: String, mode: Int): ShieldResult<Cipher> =
        getBiometricCipher(alias, mode, null)

    fun getBiometricCipher(alias: String, mode: Int, iv: ByteArray?): ShieldResult<Cipher> {
        return try {
            if (!keyStoreBackend.containsAlias(alias)) {
                keyStoreBackend.generateKey(alias, requireBiometrics = true)
            }

            val secretKey = keyStoreBackend.getKey(alias)
                ?: return ShieldResult.Failure(
                    ShieldError.SecurityError.CryptographicOperationFailed("Key alias $alias not found")
                )

            val cipher = Cipher.getInstance(TRANSFORMATION_AES_GCM)
            if (mode == Cipher.DECRYPT_MODE && iv != null) {
                cipher.init(mode, secretKey, GCMParameterSpec(AUTH_TAG_LEN_BITS, iv))
            } else {
                cipher.init(mode, secretKey)
            }
            ShieldResult.Success(cipher)
        } catch (t: Throwable) {
            ShieldResult.Failure(
                ShieldError.SecurityError.CryptographicOperationFailed(
                    "Failed to initialize biometric cipher: ${t.message}",
                    t
                )
            )
        }
    }
}
