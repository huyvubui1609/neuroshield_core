package dev.antigravity.neuroshield.core.ai.internal

import java.nio.ByteBuffer

// shortcut: Phase 1 stub native methods return success/dummy values, implement LiteRT/NNAPI/NEON engine in Phase 3 (Tasks 3.1-3.5)
internal object NativeAiBridge {
    val isLoaded: Boolean = try {
        System.loadLibrary("neuroshield_ai")
        true
    } catch (_: Throwable) {
        false
    }

    external fun nativeInit(acceleratorId: Int, numThreads: Int, enableFp16: Boolean): Int
    external fun nativeExecuteLiveness(
        directBuffer: ByteBuffer,
        width: Int,
        height: Int,
        pixelFormat: Int,
        outScoresAndBbox: FloatArray
    ): Int
    external fun nativeExecuteDocBoundary(
        directBuffer: ByteBuffer,
        width: Int,
        height: Int,
        outCorners: FloatArray
    ): Int
    external fun nativeRelease(): Int
}
