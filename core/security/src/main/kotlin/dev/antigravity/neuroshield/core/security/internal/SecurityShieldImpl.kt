package dev.antigravity.neuroshield.core.security.internal

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.DispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import dev.antigravity.neuroshield.core.security.domain.SecurityShield
import dev.antigravity.neuroshield.core.security.domain.TamperStatus
import dev.antigravity.neuroshield.core.security.domain.TamperThreat
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Arrays

internal interface ThreatScanner {
    fun scanMemoryMaps(): Int
    fun detectInlineHooks(libraryName: String, symbolName: String): Boolean
    fun checkRootBinaries(): List<String>
    fun checkEmulator(): String?
    fun verifyApkSignature(context: Context?, expectedDigest: String?): TamperThreat.ApkSignatureTampered?
}

internal class DefaultThreatScanner : ThreatScanner {
    private val rootPaths = listOf(
        "/system/app/Superuser.apk",
        "/sbin/su",
        "/system/bin/su",
        "/system/xbin/su",
        "/data/local/xbin/su",
        "/data/local/bin/su",
        "/system/sd/xbin/su",
        "/system/bin/failsafe/su",
        "/data/local/su",
        "/sbin/.magisk"
    )

    override fun scanMemoryMaps(): Int {
        return if (NativeSecurityBridge.isLoaded) {
            NativeSecurityBridge.nativeScanMemoryMaps()
        } else {
            0
        }
    }

    override fun detectInlineHooks(libraryName: String, symbolName: String): Boolean {
        return if (NativeSecurityBridge.isLoaded) {
            NativeSecurityBridge.nativeDetectInlineHooks(libraryName, symbolName)
        } else {
            false
        }
    }

    override fun checkRootBinaries(): List<String> {
        val found = mutableListOf<String>()
        for (path in rootPaths) {
            try {
                if (File(path).exists()) {
                    found.add(path)
                }
            } catch (_: Throwable) {
                // Ignore permission or security exception on read
            }
        }
        return found
    }

    override fun checkEmulator(): String? {
        val fingerprint = Build.FINGERPRINT.orEmpty()
        val model = Build.MODEL.orEmpty()
        val manufacturer = Build.MANUFACTURER.orEmpty()
        val hardware = Build.HARDWARE.orEmpty()
        val product = Build.PRODUCT.orEmpty()
        val board = Build.BOARD.orEmpty()

        return when {
            fingerprint.startsWith("generic") || fingerprint.startsWith("unknown") ->
                "Fingerprint indicates generic/unknown target: $fingerprint"
            model.contains("google_sdk", ignoreCase = true) ||
            model.contains("Emulator", ignoreCase = true) ||
            model.contains("Android SDK built for x86", ignoreCase = true) ->
                "Model indicates emulator device: $model"
            manufacturer.contains("Genymotion", ignoreCase = true) ->
                "Genymotion virtualization detected: $manufacturer"
            hardware.contains("goldfish", ignoreCase = true) || hardware.contains("ranchu", ignoreCase = true) ->
                "Goldfish/Ranchu QEMU virtual hardware detected: $hardware"
            product.contains("sdk_gphone", ignoreCase = true) ||
            product.contains("vbox86p", ignoreCase = true) ||
            product.contains("emulator", ignoreCase = true) ->
                "Product indicates SDK virtual target: $product"
            board.contains("goldfish", ignoreCase = true) ->
                "Board indicates Goldfish emulator: $board"
            else -> null
        }
    }

    override fun verifyApkSignature(context: Context?, expectedDigest: String?): TamperThreat.ApkSignatureTampered? {
        if (context == null || expectedDigest == null) {
            return null
        }

        return try {
            val pm = context.packageManager
            val actualDigest = computeApkSigningDigest(pm, context.packageName)
            if (!actualDigest.equals(expectedDigest, ignoreCase = true)) {
                TamperThreat.ApkSignatureTampered(
                    expectedDigest = expectedDigest,
                    actualDigest = actualDigest
                )
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun computeApkSigningDigest(pm: PackageManager, packageName: String): String {
        val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val packageInfo = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            val signingInfo = packageInfo.signingInfo ?: return ""
            val signatures = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
            signatures?.firstOrNull()?.toByteArray() ?: return ""
        } else {
            @Suppress("DEPRECATION")
            val packageInfo = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            packageInfo.signatures?.firstOrNull()?.toByteArray() ?: return ""
        }

        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest(certBytes)
        return digest.joinToString("") { "%02x".format(it) }
    }
}

internal class SecurityShieldImpl(
    private val context: Context? = null,
    private val expectedApkDigestSha256: String? = null,
    private val dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider(),
    internal val threatScanner: ThreatScanner = DefaultThreatScanner()
) : SecurityShield {

    companion object {
        const val THREAT_FRIDA_MAPS: Int = 1 shl 0
        const val THREAT_FRIDA_PORT: Int = 1 shl 1
        const val THREAT_XPOSED_INJECTED: Int = 1 shl 2
        const val THREAT_MAGISK_MOUNT: Int = 1 shl 3
        const val THREAT_MEMORY_HOOKED: Int = 1 shl 4
    }

    @Volatile
    private var isTamperedCache: Boolean = false

    override suspend fun performIntegrityAudit(): ShieldResult<TamperStatus> =
        withContext(dispatcherProvider.security) {
            try {
                val threats = mutableListOf<TamperThreat>()

                // 1. Scan memory maps and process status via low-level native POSIX calls
                // shortcut: Dynamic TCP port 27042 scanning deferred, upgraded when network telemetry watchdog is activated in Phase 4
                val mask = threatScanner.scanMemoryMaps()
                if ((mask and THREAT_FRIDA_MAPS) != 0) {
                    threats.add(TamperThreat.FridaInjected("/proc/self/maps: Dynamic library signature detected"))
                }
                if ((mask and THREAT_FRIDA_PORT) != 0) {
                    threats.add(TamperThreat.FridaInjected("Frida communication sentinel port active"))
                }
                if ((mask and THREAT_XPOSED_INJECTED) != 0) {
                    threats.add(TamperThreat.HookDetected("Xposed/Substrate memory injection detected", 0L))
                }
                if ((mask and THREAT_MAGISK_MOUNT) != 0) {
                    threats.add(TamperThreat.RootPrivilegeEscalated("/proc/self/maps: Magisk mount detected"))
                }
                if ((mask and THREAT_MEMORY_HOOKED) != 0) {
                    threats.add(TamperThreat.HookDetected("Debugger tracer attached or memory hooked", 0L))
                }

                // 2. Check for inline hook trampolines in sensitive libc functions
                val sensitiveSymbols = listOf("openat", "read", "mprotect")
                for (symbol in sensitiveSymbols) {
                    if (threatScanner.detectInlineHooks("libc.so", symbol)) {
                        threats.add(TamperThreat.HookDetected("libc.so:$symbol inline hook detected", 0L))
                    }
                }

                // 3. Scan for root binaries and escalated privileges
                val rootBinaries = threatScanner.checkRootBinaries()
                for (binary in rootBinaries) {
                    threats.add(TamperThreat.RootPrivilegeEscalated(binary))
                }

                // 4. Verify emulator indicators
                threatScanner.checkEmulator()?.let { indicator ->
                    threats.add(TamperThreat.EmulatorDetected(indicator))
                }

                // 5. Verify APK signing certificate digest against binary repackaging
                threatScanner.verifyApkSignature(context, expectedApkDigestSha256)?.let { signatureThreat ->
                    threats.add(signatureThreat)
                }

                val status = if (threats.isEmpty()) {
                    isTamperedCache = false
                    TamperStatus.Clean
                } else {
                    isTamperedCache = true
                    TamperStatus.Compromised(threats)
                }

                ShieldResult.Success(status)
            } catch (t: Throwable) {
                ShieldResult.Failure(
                    dev.antigravity.neuroshield.core.common.domain.ShieldError.UnknownSystemError(
                        "Integrity audit execution failed: ${t.message}",
                        t
                    )
                )
            }
        }

    override fun isDeviceTampered(): Boolean = isTamperedCache

    override fun zeroizeBuffer(buffer: ByteArray) {
        Arrays.fill(buffer, 0.toByte())
    }
}
