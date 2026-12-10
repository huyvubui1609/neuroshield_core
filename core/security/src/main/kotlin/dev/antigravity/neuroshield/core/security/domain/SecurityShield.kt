package dev.antigravity.neuroshield.core.security.domain

import android.content.Context
import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.DispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import dev.antigravity.neuroshield.core.security.internal.SecurityShieldImpl

/**
 * Mobile security sentinel performing kernel memory inspection, APK digest attestation,
 * and memory zeroization.
 */
interface SecurityShield {
    suspend fun performIntegrityAudit(): ShieldResult<TamperStatus>
    fun isDeviceTampered(): Boolean
    fun zeroizeBuffer(buffer: ByteArray)

    companion object Factory {
        fun create(
            context: Context? = null,
            expectedApkDigestSha256: String? = null,
            dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider()
        ): SecurityShield = SecurityShieldImpl(context, expectedApkDigestSha256, dispatcherProvider)
    }
}
