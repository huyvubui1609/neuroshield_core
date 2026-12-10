package dev.antigravity.neuroshield.core.security.domain

import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import dev.antigravity.neuroshield.core.security.internal.CryptoVaultImpl
import dev.antigravity.neuroshield.core.security.internal.DefaultSoftwareKeyStoreBackend
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import javax.crypto.Cipher
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class CryptoVaultTest {

    private val testDispatcher = StandardTestDispatcher()
    private val dispatcherProvider = DefaultDispatcherProvider(
        security = testDispatcher,
        io = testDispatcher,
        default = testDispatcher,
        main = testDispatcher
    )

    @Test
    fun encryptAndDecryptRoundTripSucceeds() = runTest(testDispatcher) {
        val backend = DefaultSoftwareKeyStoreBackend(simulateStrongBox = true)
        val vault = CryptoVaultImpl(dispatcherProvider, backend)

        val alias = "fintech_master_key"
        val initResult = vault.initializeKey(alias, requireBiometrics = false)
        assertTrue(initResult.isSuccess())
        assertTrue(vault.isStrongBoxBacked)

        val originalData = "UltraSecretFinancialPayload_2026_NeuroShield".toByteArray(Charsets.UTF_8)
        val encryptResult = vault.encryptData(alias, originalData)

        assertTrue(encryptResult.isSuccess())
        val payload = (encryptResult as ShieldResult.Success).data
        assertNotNull(payload.cipherText)
        assertNotNull(payload.initializationVector)
        assertEquals(128, payload.authenticationTagLenBits)
        assertFalse(originalData.contentEquals(payload.cipherText))

        val decryptResult = vault.decryptData(alias, payload)
        assertTrue(decryptResult.isSuccess())
        val decryptedData = (decryptResult as ShieldResult.Success).data
        assertContentEquals(originalData, decryptedData)
    }

    @Test
    fun corruptedAuthTagOrCipherTextFailsGracefully() = runTest(testDispatcher) {
        val backend = DefaultSoftwareKeyStoreBackend()
        val vault = CryptoVaultImpl(dispatcherProvider, backend)

        val alias = "tamper_test_key"
        val originalData = "SensitivePaymentAuthToken".toByteArray(Charsets.UTF_8)
        val encryptResult = vault.encryptData(alias, originalData)
        assertTrue(encryptResult.isSuccess())
        val payload = (encryptResult as ShieldResult.Success).data

        // Flip the last byte (authentication tag or ciphertext block)
        val tamperedBytes = payload.cipherText.copyOf()
        tamperedBytes[tamperedBytes.lastIndex] = (tamperedBytes[tamperedBytes.lastIndex].toInt() xor 0xFF).toByte()

        val tamperedPayload = payload.copy(cipherText = tamperedBytes)
        val decryptResult = vault.decryptData(alias, tamperedPayload)

        assertTrue(decryptResult.isFailure())
        val error = (decryptResult as ShieldResult.Failure).error
        assertTrue(error is ShieldError.SecurityError.CryptographicOperationFailed)
    }

    @Test
    fun strongBoxFallbackToTeeGracefullyHandlesUnsupportedHsm() = runTest(testDispatcher) {
        // Simulate hardware without StrongBox HSM capability
        val backend = DefaultSoftwareKeyStoreBackend(simulateStrongBox = true, shouldFailStrongBox = true)
        val vault = CryptoVaultImpl(dispatcherProvider, backend)

        val alias = "fallback_key"
        val initResult = vault.initializeKey(alias, requireBiometrics = false)
        assertTrue(initResult.isSuccess())
        // StrongBox is not backed; standard TEE was used as graceful fallback
        assertFalse(vault.isStrongBoxBacked)

        val plain = "FallbackPlaintextVerification".toByteArray(Charsets.UTF_8)
        val enc = vault.encryptData(alias, plain)
        assertTrue(enc.isSuccess())

        val dec = vault.decryptData(alias, (enc as ShieldResult.Success).data)
        assertTrue(dec.isSuccess())
        assertContentEquals(plain, (dec as ShieldResult.Success).data)
    }

    @Test
    fun biometricCipherCanBeObtainedAndUsedForAuthenticationFlow() = runTest(testDispatcher) {
        val backend = DefaultSoftwareKeyStoreBackend()
        val vault = CryptoVaultImpl(dispatcherProvider, backend)

        val alias = "biometric_key"
        val cipherResult = vault.getBiometricCipher(alias, Cipher.ENCRYPT_MODE)
        assertTrue(cipherResult.isSuccess())
        val cipher = (cipherResult as ShieldResult.Success).data
        assertNotNull(cipher)

        val data = "BiometricProtectedTransaction".toByteArray(Charsets.UTF_8)
        val encResult = vault.encryptData(alias, data, authenticatedCipher = cipher)
        assertTrue(encResult.isSuccess())
        val payload = (encResult as ShieldResult.Success).data

        // Obtain biometric cipher for decryption using the generated IV
        val decryptCipherResult = vault.getBiometricCipher(alias, Cipher.DECRYPT_MODE, payload.initializationVector)
        assertTrue(decryptCipherResult.isSuccess())
        val decryptCipher = (decryptCipherResult as ShieldResult.Success).data

        val decResult = vault.decryptData(alias, payload, authenticatedCipher = decryptCipher)
        assertTrue(decResult.isSuccess())
        assertContentEquals(data, (decResult as ShieldResult.Success).data)
    }

    @Test
    fun autoGeneratesKeyWhenAliasNotPreInitialized() = runTest(testDispatcher) {
        val backend = DefaultSoftwareKeyStoreBackend()
        val vault = CryptoVaultImpl(dispatcherProvider, backend)

        val alias = "uninitialized_alias"
        assertFalse(backend.containsAlias(alias))

        val plain = "AutoInitData".toByteArray(Charsets.UTF_8)
        val enc = vault.encryptData(alias, plain)
        assertTrue(enc.isSuccess())
        assertTrue(backend.containsAlias(alias))

        val dec = vault.decryptData(alias, (enc as ShieldResult.Success).data)
        assertTrue(dec.isSuccess())
        assertContentEquals(plain, (dec as ShieldResult.Success).data)
    }

    @Test
    fun encryptedPayloadEqualityAndHashCode() {
        val bytes1 = byteArrayOf(1, 2, 3)
        val iv1 = byteArrayOf(4, 5, 6)
        val payload1 = EncryptedPayload(bytes1, iv1, 128)
        val payload2 = EncryptedPayload(byteArrayOf(1, 2, 3), byteArrayOf(4, 5, 6), 128)
        val payload3 = EncryptedPayload(byteArrayOf(1, 2, 4), byteArrayOf(4, 5, 6), 128)

        assertEquals(payload1, payload2)
        assertEquals(payload1.hashCode(), payload2.hashCode())
        assertNotEquals(payload1, payload3)
    }
}
