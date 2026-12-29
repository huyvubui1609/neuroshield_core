package dev.antigravity.neuroshield.core.ai.internal

import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.neuroshield.core.ai.domain.Frame
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.random.Random

/** Runs the C++ preprocessor (NEON on ARM, scalar on x86) against the Kotlin reference. */
@RunWith(AndroidJUnit4::class)
class FramePreprocessorNativeTest {

    private val random = Random(42)

    private fun randomPlane(bytes: Int): ByteBuffer =
        ByteBuffer.allocateDirect(bytes).apply { put(random.nextBytes(bytes)) }

    private fun tensor(): ByteBuffer =
        ByteBuffer.allocateDirect(FramePreprocessor.TENSOR_BYTES).order(ByteOrder.nativeOrder())

    private fun assertNativeMatchesReference(frame: Frame, label: String) {
        val native = tensor()
        val reference = tensor()
        assertEquals(label, NativeAiBridge.AI_SUCCESS, FramePreprocessor.preprocessNative(frame, native))
        FramePreprocessor.preprocessScalar(frame, reference.asFloatBuffer())

        val nativeFloats = native.asFloatBuffer()
        val referenceFloats = reference.asFloatBuffer()
        var worst = 0f
        for (i in 0 until FramePreprocessor.TENSOR_FLOATS) {
            worst = maxOf(worst, abs(nativeFloats.get(i) - referenceFloats.get(i)))
        }
        assertTrue("$label: native differs from the reference by $worst", worst < 1e-4f)
    }

    @Test
    fun nativeLibraryLoads() {
        assertTrue(NativeAiBridge.isLoaded)
    }

    @Test
    fun yuvMatchesTheReferenceAtEveryRotationAndWithPaddedStrides() {
        for ((width, height) in listOf(640 to 480, 37 to 53)) {
            val chromaWidth = (width + 1) / 2
            val chromaHeight = (height + 1) / 2
            val yStride = width + 3
            val uvStride = chromaWidth * 2 + 1 // semi-planar layout with row padding
            val y = randomPlane(height * yStride)
            val u = randomPlane(chromaHeight * uvStride)
            val v = randomPlane(chromaHeight * uvStride)
            for (rotation in intArrayOf(0, 90, 180, 270)) {
                assertNativeMatchesReference(
                    Frame.yuv420(y, u, v, width, height, yStride, uvStride, 2, rotation),
                    "yuv ${width}x$height rotation $rotation"
                )
            }
        }
    }

    @Test
    fun rgbaMatchesTheReferenceAtEveryRotation() {
        for ((width, height) in listOf(320 to 240, 37 to 53)) {
            val stride = width * 4 + 4
            val pixels = randomPlane(height * stride)
            for (rotation in intArrayOf(0, 90, 180, 270)) {
                assertNativeMatchesReference(
                    Frame.rgba(pixels, width, height, stride, rotation),
                    "rgba ${width}x$height rotation $rotation"
                )
            }
        }
    }

    @Test
    fun nativeValidatesItsArgumentsItself() {
        val pixel = randomPlane(4)
        fun call(
            plane0: ByteBuffer = pixel,
            plane1: ByteBuffer? = null,
            plane2: ByteBuffer? = null,
            width: Int = 1,
            height: Int = 1,
            rowStride: Int = 4,
            rotation: Int = 0,
            dst: ByteBuffer = tensor()
        ) = NativeAiBridge.nativePreprocess(plane0, plane1, plane2, width, height, rowStride, 1, 1, rotation, dst)

        assertEquals(NativeAiBridge.AI_SUCCESS, call())
        assertEquals(NativeAiBridge.AI_ERR_NULL_BUFFER, call(plane0 = ByteBuffer.allocate(4)))
        assertEquals(NativeAiBridge.AI_ERR_NULL_BUFFER, call(plane1 = pixel)) // U without V
        assertEquals(NativeAiBridge.AI_ERR_INVALID_CAPACITY, call(width = 2, rowStride = 8))
        assertEquals(NativeAiBridge.AI_ERR_INVALID_CAPACITY, call(dst = ByteBuffer.allocateDirect(16)))
        assertEquals(NativeAiBridge.AI_ERR_INVALID_CAPACITY, call(plane1 = pixel, plane2 = pixel, width = 2, height = 4, rowStride = 2))
        assertEquals(NativeAiBridge.AI_ERR_INVALID_ARGUMENT, call(rotation = 45))
        assertEquals(NativeAiBridge.AI_ERR_INVALID_ARGUMENT, call(width = 0))
        assertEquals(NativeAiBridge.AI_ERR_INVALID_ARGUMENT, call(width = 2, rowStride = 4))
        assertEquals(NativeAiBridge.AI_ERR_INVALID_ARGUMENT, call(height = 100_000))
    }
}
