package dev.antigravity.neuroshield.core.security.internal

import java.nio.ByteBuffer

// shortcut: Phase 1 stub native methods for threat scanning, implement full POSIX /proc scanner in Phase 2 (Tasks 2.1-2.3)
internal object NativeSecurityBridge {
    val isLoaded: Boolean = try {
        System.loadLibrary("neuroshield_security")
        true
    } catch (_: Throwable) {
        false
    }

    external fun nativeScanMemoryMaps(): Int
    external fun nativeDetectInlineHooks(libraryName: String, symbolName: String): Boolean
    external fun nativeZeroizeDirectBuffer(directBuffer: ByteBuffer, sizeBytes: Long)
}
