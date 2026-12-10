package dev.antigravity.neuroshield.core.security.domain

import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.DispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import dev.antigravity.neuroshield.core.security.internal.CryptoVaultImpl
import javax.crypto.Cipher

/**
 * Hardware-backed cryptographic vault utilizing Android KeyStore (StrongBox HSM / TEE).
 */
interface CryptoVault {
    val isStrongBoxBacked: Boolean

    suspend fun initializeKey(alias: String, requireBiometrics: Boolean = false): ShieldResult<Unit>

    suspend fun encryptData(
        alias: String,
        plainBytes: ByteArray,
        authenticatedCipher: Cipher? = null
    ): ShieldResult<EncryptedPayload>

    suspend fun decryptData(
        alias: String,
        payload: EncryptedPayload,
        authenticatedCipher: Cipher? = null
    ): ShieldResult<ByteArray>

    fun getBiometricCipher(alias: String, mode: Int): ShieldResult<Cipher>

    companion object Factory {
        fun create(
            dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider()
        ): CryptoVault = CryptoVaultImpl(dispatcherProvider)
    }
}
