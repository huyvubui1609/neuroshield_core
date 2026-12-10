package dev.antigravity.neuroshield.core.security.domain

import android.content.Context
import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import dev.antigravity.neuroshield.core.security.internal.SecurityShieldImpl
import dev.antigravity.neuroshield.core.security.internal.ThreatScanner
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SecurityShieldTest {

    private val testDispatcher = StandardTestDispatcher()
    private val dispatcherProvider = DefaultDispatcherProvider(
        security = testDispatcher,
        io = testDispatcher,
        default = testDispatcher,
        main = testDispatcher
    )

    private class MockThreatScanner(
        var memoryMapsMask: Int = 0,
        var hookedSymbols: Set<String> = emptySet(),
        var rootBinaries: List<String> = emptyList(),
        var emulatorIndicator: String? = null,
        var apkSignatureThreat: TamperThreat.ApkSignatureTampered? = null
    ) : ThreatScanner {
        override fun scanMemoryMaps(): Int = memoryMapsMask

        override fun detectInlineHooks(libraryName: String, symbolName: String): Boolean =
            hookedSymbols.contains(symbolName)

        override fun checkRootBinaries(): List<String> = rootBinaries

        override fun checkEmulator(): String? = emulatorIndicator

        override fun verifyApkSignature(context: Context?, expectedDigest: String?): TamperThreat.ApkSignatureTampered? =
            apkSignatureThreat
    }

    @Test
    fun cleanEnvironmentReportsTamperStatusClean() = runTest(testDispatcher) {
        val scanner = MockThreatScanner()
        val shield = SecurityShieldImpl(
            dispatcherProvider = dispatcherProvider,
            threatScanner = scanner
        )

        val result = shield.performIntegrityAudit()
        assertTrue(result.isSuccess())

        val status = (result as ShieldResult.Success).data
        assertTrue(status is TamperStatus.Clean)
        assertTrue(status.isClean)
        assertFalse(status.isCompromised)
        assertFalse(shield.isDeviceTampered())
    }

    @Test
    fun fridaMapsAndPortThreatMaskMappedCorrectly() = runTest(testDispatcher) {
        val scanner = MockThreatScanner(
            memoryMapsMask = SecurityShieldImpl.THREAT_FRIDA_MAPS or SecurityShieldImpl.THREAT_FRIDA_PORT
        )
        val shield = SecurityShieldImpl(
            dispatcherProvider = dispatcherProvider,
            threatScanner = scanner
        )

        val result = shield.performIntegrityAudit()
        assertTrue(result.isSuccess())

        val status = (result as ShieldResult.Success).data
        assertTrue(status is TamperStatus.Compromised)
        assertTrue(shield.isDeviceTampered())

        val threats = status.threats
        assertEquals(2, threats.size)
        assertTrue(threats.all { it is TamperThreat.FridaInjected })
    }

    @Test
    fun xposedMagiskAndTracerThreatMaskMappedCorrectly() = runTest(testDispatcher) {
        val scanner = MockThreatScanner(
            memoryMapsMask = SecurityShieldImpl.THREAT_XPOSED_INJECTED or
                             SecurityShieldImpl.THREAT_MAGISK_MOUNT or
                             SecurityShieldImpl.THREAT_MEMORY_HOOKED
        )
        val shield = SecurityShieldImpl(
            dispatcherProvider = dispatcherProvider,
            threatScanner = scanner
        )

        val result = shield.performIntegrityAudit()
        assertTrue(result.isSuccess())

        val status = (result as ShieldResult.Success).data
        assertTrue(status is TamperStatus.Compromised)

        val threats = status.threats
        assertEquals(3, threats.size)
        assertTrue(threats.any { it is TamperThreat.HookDetected && it.functionSymbol.contains("Xposed") })
        assertTrue(threats.any { it is TamperThreat.RootPrivilegeEscalated && it.binaryFound.contains("Magisk") })
        assertTrue(threats.any { it is TamperThreat.HookDetected && it.functionSymbol.contains("Debugger") })
    }

    @Test
    fun inlineHookOnLibcFunctionDetected() = runTest(testDispatcher) {
        val scanner = MockThreatScanner(
            hookedSymbols = setOf("openat", "mprotect")
        )
        val shield = SecurityShieldImpl(
            dispatcherProvider = dispatcherProvider,
            threatScanner = scanner
        )

        val result = shield.performIntegrityAudit()
        assertTrue(result.isSuccess())

        val status = (result as ShieldResult.Success).data
        assertTrue(status is TamperStatus.Compromised)

        val threats = status.threats
        assertEquals(2, threats.size)
        assertTrue(threats.any { it is TamperThreat.HookDetected && it.functionSymbol.contains("openat") })
        assertTrue(threats.any { it is TamperThreat.HookDetected && it.functionSymbol.contains("mprotect") })
    }

    @Test
    fun rootBinariesDetected() = runTest(testDispatcher) {
        val scanner = MockThreatScanner(
            rootBinaries = listOf("/system/xbin/su", "/sbin/.magisk")
        )
        val shield = SecurityShieldImpl(
            dispatcherProvider = dispatcherProvider,
            threatScanner = scanner
        )

        val result = shield.performIntegrityAudit()
        assertTrue(result.isSuccess())

        val status = (result as ShieldResult.Success).data
        assertTrue(status is TamperStatus.Compromised)

        val threats = status.threats
        assertEquals(2, threats.size)
        assertTrue(threats.all { it is TamperThreat.RootPrivilegeEscalated })
    }

    @Test
    fun emulatorDetected() = runTest(testDispatcher) {
        val scanner = MockThreatScanner(
            emulatorIndicator = "Goldfish virtual hardware detected"
        )
        val shield = SecurityShieldImpl(
            dispatcherProvider = dispatcherProvider,
            threatScanner = scanner
        )

        val result = shield.performIntegrityAudit()
        assertTrue(result.isSuccess())

        val status = (result as ShieldResult.Success).data
        assertTrue(status is TamperStatus.Compromised)

        val threat = status.threats.single()
        assertTrue(threat is TamperThreat.EmulatorDetected)
        assertEquals("Goldfish virtual hardware detected", threat.indicator)
    }

    @Test
    fun apkSignatureTamperingDetected() = runTest(testDispatcher) {
        val scanner = MockThreatScanner(
            apkSignatureThreat = TamperThreat.ApkSignatureTampered(
                expectedDigest = "expected_sha256_hash",
                actualDigest = "repackaged_sha256_hash"
            )
        )
        val shield = SecurityShieldImpl(
            dispatcherProvider = dispatcherProvider,
            threatScanner = scanner
        )

        val result = shield.performIntegrityAudit()
        assertTrue(result.isSuccess())

        val status = (result as ShieldResult.Success).data
        assertTrue(status is TamperStatus.Compromised)

        val threat = status.threats.single()
        assertTrue(threat is TamperThreat.ApkSignatureTampered)
        assertEquals("expected_sha256_hash", threat.expectedDigest)
        assertEquals("repackaged_sha256_hash", threat.actualDigest)
    }

    @Test
    fun zeroizeBufferOverwritesMemoryToZero() {
        val shield = SecurityShieldImpl(dispatcherProvider = dispatcherProvider)
        val sensitiveData = byteArrayOf(0xDE.toByte(), 0xAD.toByte(), 0xBE.toByte(), 0xEF.toByte(), 0x42)

        shield.zeroizeBuffer(sensitiveData)

        assertTrue(sensitiveData.all { it == 0.toByte() })
    }
}
