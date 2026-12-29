package dev.antigravity.neuroshield.core.ai.internal

import dev.antigravity.neuroshield.core.ai.domain.Frame
import java.nio.ByteBuffer
import java.nio.FloatBuffer
import kotlin.math.max

/**
 * Samples a [Frame] into the face detector's input tensor: 128x128x3 float32, upright, letterboxed
 * with black, RGB in [-1, 1]. This is what MediaPipe's ImageToTensorCalculator feeds the model.
 *
 * The NEON kernel in neuroshield_ai_jni.cpp does the work on a device. [preprocessScalar] is the same
 * algorithm in Kotlin: it runs when the native library is absent (JVM unit tests) and is the reference
 * the instrumented test compares the native output against.
 */
internal object FramePreprocessor {
    const val TENSOR_SIZE: Int = 128
    const val TENSOR_FLOATS: Int = TENSOR_SIZE * TENSOR_SIZE * 3
    const val TENSOR_BYTES: Int = TENSOR_FLOATS * Float.SIZE_BYTES

    /** Fraction of the tensor width that holds the image; the rest is letterbox padding. */
    fun contentWidth(frame: Frame): Float = uprightWidth(frame).toFloat() / longestSide(frame)

    fun contentHeight(frame: Frame): Float = uprightHeight(frame).toFloat() / longestSide(frame)

    /** [dst] is a direct, native-order buffer of [TENSOR_BYTES] bytes. Returns a NativeAiBridge status. */
    fun preprocess(frame: Frame, dst: ByteBuffer): Int {
        if (NativeAiBridge.isLoaded) return preprocessNative(frame, dst)
        preprocessScalar(frame, dst.asFloatBuffer())
        return NativeAiBridge.AI_SUCCESS
    }

    fun preprocessNative(frame: Frame, dst: ByteBuffer): Int = NativeAiBridge.nativePreprocess(
        frame.plane0,
        frame.plane1,
        frame.plane2,
        frame.width,
        frame.height,
        frame.rowStride,
        frame.chromaRowStride,
        frame.chromaPixelStride,
        frame.rotationDegrees,
        dst
    )

    fun preprocessScalar(frame: Frame, dst: FloatBuffer) {
        val columns = axis(uprightWidth(frame), longestSide(frame))
        val rows = axis(uprightHeight(frame), longestSide(frame))
        val u = frame.plane1
        val v = frame.plane2
        var out = 0
        for (dy in 0 until TENSOR_SIZE) {
            for (dx in 0 until TENSOR_SIZE) {
                val ux = columns[dx]
                val uy = rows[dy]
                var r = 0f
                var g = 0f
                var b = 0f
                if (ux >= 0 && uy >= 0) {
                    val sx: Int
                    val sy: Int
                    when (frame.rotationDegrees) {
                        90 -> { sx = uy; sy = frame.height - 1 - ux }
                        180 -> { sx = frame.width - 1 - ux; sy = frame.height - 1 - uy }
                        270 -> { sx = frame.width - 1 - uy; sy = ux }
                        else -> { sx = ux; sy = uy }
                    }
                    if (u != null && v != null) {
                        // Full-range BT.601, the encoding of Camera2 YUV_420_888 streams.
                        val chroma = (sy / 2) * frame.chromaRowStride + (sx / 2) * frame.chromaPixelStride
                        val luma = byteAt(frame.plane0, sy * frame.rowStride + sx)
                        val cb = byteAt(u, chroma) - 128f
                        val cr = byteAt(v, chroma) - 128f
                        r = luma + 1.402f * cr
                        g = luma - 0.344136f * cb - 0.714136f * cr
                        b = luma + 1.772f * cb
                    } else {
                        val pixel = sy * frame.rowStride + sx * 4
                        r = byteAt(frame.plane0, pixel)
                        g = byteAt(frame.plane0, pixel + 1)
                        b = byteAt(frame.plane0, pixel + 2)
                    }
                }
                dst.put(out++, normalize(r))
                dst.put(out++, normalize(g))
                dst.put(out++, normalize(b))
            }
        }
    }

    /**
     * Source index along one upright axis for each tensor column or row; -1 is letterbox padding.
     * Integer math, identical to build_axis() in neuroshield_ai_jni.cpp.
     */
    private fun axis(uprightLength: Int, longest: Int): IntArray = IntArray(TENSOR_SIZE) { d ->
        val numerator = (2L * d + 1) * longest - TENSOR_SIZE.toLong() * (longest - uprightLength)
        val index = if (numerator >= 0) numerator / (2 * TENSOR_SIZE) else -1
        if (index in 0 until uprightLength) index.toInt() else -1
    }

    private fun swapped(frame: Frame) = frame.rotationDegrees == 90 || frame.rotationDegrees == 270
    private fun uprightWidth(frame: Frame) = if (swapped(frame)) frame.height else frame.width
    private fun uprightHeight(frame: Frame) = if (swapped(frame)) frame.width else frame.height
    private fun longestSide(frame: Frame) = max(frame.width, frame.height)

    private fun byteAt(buffer: ByteBuffer, index: Int): Float = (buffer.get(index).toInt() and 0xFF).toFloat()
    private fun normalize(channel: Float): Float = channel.coerceIn(0f, 255f) * (1f / 127.5f) - 1f
}
