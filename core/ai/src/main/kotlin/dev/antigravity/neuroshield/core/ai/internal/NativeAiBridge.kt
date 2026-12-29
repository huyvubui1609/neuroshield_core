package dev.antigravity.neuroshield.core.ai.internal

import java.nio.ByteBuffer

/** JNI bridge to libneuroshield_ai.so. */
internal object NativeAiBridge {
    const val AI_SUCCESS: Int = 0
    const val AI_ERR_NULL_BUFFER: Int = -1
    const val AI_ERR_INVALID_CAPACITY: Int = -2
    const val AI_ERR_INVALID_ARGUMENT: Int = -3

    val isLoaded: Boolean = try {
        System.loadLibrary("neuroshield_ai")
        true
    } catch (_: Throwable) {
        false
    }

    /** [plane1] and [plane2] are the U and V planes, or both null for an RGBA frame. */
    external fun nativePreprocess(
        plane0: ByteBuffer,
        plane1: ByteBuffer?,
        plane2: ByteBuffer?,
        width: Int,
        height: Int,
        rowStride: Int,
        chromaRowStride: Int,
        chromaPixelStride: Int,
        rotationDegrees: Int,
        dstTensor: ByteBuffer
    ): Int
}
