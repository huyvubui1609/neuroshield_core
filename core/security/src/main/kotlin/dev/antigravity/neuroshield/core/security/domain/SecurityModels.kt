package dev.antigravity.neuroshield.core.security.domain

/**
 * Represents specific runtime security threats detected by NeuroShield.
 */
sealed interface TamperThreat {
    data class FridaInjected(val artifactPath: String) : TamperThreat
    data class HookDetected(val functionSymbol: String, val memoryAddress: Long) : TamperThreat
    data class ApkSignatureTampered(val expectedDigest: String, val actualDigest: String) : TamperThreat
    data class RootPrivilegeEscalated(val binaryFound: String) : TamperThreat
    data class EmulatorDetected(val indicator: String) : TamperThreat
}

/**
 * System integrity status evaluating device trustworthiness.
 */
sealed interface TamperStatus {
    data object Clean : TamperStatus
    data class Compromised(val threats: List<TamperThreat>) : TamperStatus

    val isClean: Boolean get() = this is Clean
    val isCompromised: Boolean get() = this is Compromised
}

/**
 * Cryptographic container for AES-GCM encrypted payload and integrity parameters.
 */
data class EncryptedPayload(
    val cipherText: ByteArray,
    val initializationVector: ByteArray,
    val authenticationTagLenBits: Int = 128
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false
        other as EncryptedPayload
        return cipherText.contentEquals(other.cipherText) &&
               initializationVector.contentEquals(other.initializationVector) &&
               authenticationTagLenBits == other.authenticationTagLenBits
    }

    override fun hashCode(): Int {
        var result = cipherText.contentHashCode()
        result = 31 * result + initializationVector.contentHashCode()
        result = 31 * result + authenticationTagLenBits
        return result
    }
}
