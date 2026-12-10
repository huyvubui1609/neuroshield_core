package dev.antigravity.neuroshield.core.security.internal

import java.nio.Buffer

internal object NativeSecurityBridge {
    val isLoaded: Boolean = try {
        System.loadLibrary("neuroshield_security")
        true
    } catch (_: Throwable) {
        false
    }

    external fun nativeScanMemoryMaps(): Int
    external fun nativeDetectInlineHooks(libraryName: String, symbolName: String): Boolean
    external fun nativeZeroizeDirectBuffer(directBuffer: Buffer, sizeBytes: Long)
}
