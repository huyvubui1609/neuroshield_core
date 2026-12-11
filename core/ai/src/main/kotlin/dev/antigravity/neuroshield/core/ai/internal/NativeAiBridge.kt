package dev.antigravity.neuroshield.core.ai.internal

import java.nio.Buffer

/**
 * JNI Bridge to libneuroshield_ai.so native C++20 routines.
 */
internal object NativeAiBridge {
    const val AI_SUCCESS: Int = 0
    const val AI_ERR_NULL_BUFFER: Int = -1
    const val AI_ERR_INVALID_CAPACITY: Int = -2
    const val AI_ERR_ACCELERATOR_INIT_FAILED: Int = -3
    const val AI_ERR_EXECUTION_FAILURE: Int = -4
    const val AI_ERR_MODEL_NOT_READY: Int = -5

    val isLoaded: Boolean = try {
        System.loadLibrary("neuroshield_ai")
        true
    } catch (_: Throwable) {
        false
    }

    external fun nativeInit(acceleratorId: Int, numThreads: Int, enableFp16: Boolean): Int

    external fun nativeExecuteLiveness(
        directBuffer: Buffer,
        width: Int,
        height: Int,
        pixelFormat: Int,
        outScoresAndBbox: FloatArray
    ): Int

    external fun nativeExecuteDocBoundary(
        directBuffer: Buffer,
        width: Int,
        height: Int,
        outCorners: FloatArray
    ): Int

    external fun nativeRelease(): Int
}
