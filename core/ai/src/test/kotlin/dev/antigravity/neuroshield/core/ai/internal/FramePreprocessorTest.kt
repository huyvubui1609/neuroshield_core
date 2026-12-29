package dev.antigravity.neuroshield.core.ai.internal

import dev.antigravity.neuroshield.core.ai.domain.Frame
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class FramePreprocessorTest {

    private val size = FramePreprocessor.TENSOR_SIZE
    private val tolerance = 1e-4f

    private fun direct(vararg bytes: Int): ByteBuffer =
        ByteBuffer.allocateDirect(bytes.size).apply { bytes.forEach { put(it.toByte()) } }

    private fun run(frame: Frame): FloatBuffer {
        val tensor = ByteBuffer.allocateDirect(FramePreprocessor.TENSOR_BYTES).order(ByteOrder.nativeOrder())
        assertEquals(NativeAiBridge.AI_SUCCESS, FramePreprocessor.preprocess(frame, tensor))
        return tensor.asFloatBuffer()
    }

    private fun FloatBuffer.pixel(x: Int, y: Int) = FloatArray(3) { get((y * size + x) * 3 + it) }

    private fun assertPixel(expected: FloatArray, actual: FloatArray) {
        for (c in 0..2) assertEquals(expected[c], actual[c], tolerance, "channel $c")
    }

    @Test
    fun rgbaIsScaledToMinusOneToOneAndAlphaIsDropped() {
        val tensor = run(Frame.rgba(direct(255, 0, 51, 200), width = 1, height = 1))

        // 255 -> 1, 0 -> -1, 51 -> 51 / 127.5 - 1 = -0.6
        assertPixel(floatArrayOf(1f, -1f, -0.6f), tensor.pixel(0, 0))
        assertPixel(floatArrayOf(1f, -1f, -0.6f), tensor.pixel(127, 127))
    }

    @Test
    fun yuvIsConvertedWithFullRangeBt601() {
        // Y=81, Cb=90, Cr=240: r = 81 + 1.402 * 112 = 238.024, g = 81 + 0.344136 * 38 - 0.714136 * 112 = 14.094,
        // b = 81 - 1.772 * 38 = 13.664
        val tensor = run(Frame.yuv420(direct(81), direct(90), direct(240), 1, 1, 1, 1, 1))

        assertPixel(floatArrayOf(238.024f / 127.5f - 1f, 14.094f / 127.5f - 1f, 13.664f / 127.5f - 1f), tensor.pixel(64, 64))
    }

    @Test
    fun yuvOutOfGamutIsClamped() {
        // Y=255 with maximum Cr pushes red above 255 and green below 0.
        val tensor = run(Frame.yuv420(direct(255), direct(128), direct(255), 1, 1, 1, 1, 1))

        assertEquals(1f, tensor.pixel(0, 0)[0], tolerance)
        assertEquals((255f - 0.714136f * 127f) / 127.5f - 1f, tensor.pixel(0, 0)[1], tolerance)
    }

    @Test
    fun yuvReadsChromaThroughRowAndPixelStrides() {
        // 4x2 frame with a padded luma row (stride 5) and semi-planar chroma (pixel stride 2).
        val y = direct(10, 20, 30, 40, 99, 50, 60, 70, 80)
        val u = direct(128, 77, 128) // index 1 is the interleaved other channel and must be skipped
        val v = direct(128, 77, 128)
        val tensor = run(Frame.yuv420(y, u, v, 4, 2, yRowStride = 5, uvRowStride = 3, uvPixelStride = 2))

        // The image fills rows 32..95. Neutral chroma: every channel equals the luma sample.
        fun gray(luma: Int) = FloatArray(3) { luma / 127.5f - 1f }
        assertPixel(gray(10), tensor.pixel(0, 32))
        assertPixel(gray(30), tensor.pixel(64, 40))
        assertPixel(gray(40), tensor.pixel(127, 32))
        assertPixel(gray(50), tensor.pixel(0, 95))
        assertPixel(gray(80), tensor.pixel(127, 95))
    }

    @Test
    fun wideFrameIsLetterboxedWithBlackAboveAndBelow() {
        // 2x1 white frame: the image fills rows 32..95, the rest is padding.
        val tensor = run(Frame.rgba(direct(255, 255, 255, 0, 255, 255, 255, 0), width = 2, height = 1))

        assertPixel(floatArrayOf(-1f, -1f, -1f), tensor.pixel(64, 31))
        assertPixel(floatArrayOf(1f, 1f, 1f), tensor.pixel(64, 32))
        assertPixel(floatArrayOf(1f, 1f, 1f), tensor.pixel(64, 95))
        assertPixel(floatArrayOf(-1f, -1f, -1f), tensor.pixel(64, 96))
        assertEquals(1f, FramePreprocessor.contentWidth(Frame.rgba(direct(0, 0, 0, 0, 0, 0, 0, 0), 2, 1)))
        assertEquals(0.5f, FramePreprocessor.contentHeight(Frame.rgba(direct(0, 0, 0, 0, 0, 0, 0, 0), 2, 1)))
    }

    @Test
    fun rotationMakesTheFrameUpright() {
        // Left pixel red, right pixel blue.
        fun frame(rotation: Int) =
            Frame.rgba(direct(255, 0, 0, 0, 0, 0, 255, 0), width = 2, height = 1, rotationDegrees = rotation)
        val red = floatArrayOf(1f, -1f, -1f)
        val blue = floatArrayOf(-1f, -1f, 1f)

        run(frame(0)).let { assertPixel(red, it.pixel(10, 64)); assertPixel(blue, it.pixel(117, 64)) }
        // 90 clockwise: the left edge becomes the top edge.
        run(frame(90)).let { assertPixel(red, it.pixel(64, 10)); assertPixel(blue, it.pixel(64, 117)) }
        run(frame(180)).let { assertPixel(blue, it.pixel(10, 64)); assertPixel(red, it.pixel(117, 64)) }
        // 270 clockwise: the right edge becomes the top edge.
        run(frame(270)).let { assertPixel(blue, it.pixel(64, 10)); assertPixel(red, it.pixel(64, 117)) }
    }

    @Test
    fun frameRejectsBuffersThatCannotHoldTheImage() {
        assertFailsWith<IllegalArgumentException> { Frame.rgba(direct(1, 2, 3), width = 1, height = 1) }
        assertFailsWith<IllegalArgumentException> { Frame.rgba(ByteBuffer.allocate(4), width = 1, height = 1) }
        assertFailsWith<IllegalArgumentException> { Frame.rgba(direct(1, 2, 3, 4), width = 1, height = 1, rotationDegrees = 45) }
        assertFailsWith<IllegalArgumentException> { Frame.rgba(direct(1, 2, 3, 4), width = 0, height = 1) }
        assertFailsWith<IllegalArgumentException> { Frame.rgba(direct(1, 2, 3, 4, 5, 6, 7, 8), 2, 1, rowStride = 4) }
        // 2x2 YUV needs 4 luma bytes; chroma planes of a 3x1 frame need 2 samples.
        assertFailsWith<IllegalArgumentException> { Frame.yuv420(direct(1, 2, 3), direct(0), direct(0), 2, 2, 2, 1, 1) }
        assertFailsWith<IllegalArgumentException> { Frame.yuv420(direct(1, 2, 3), direct(0), direct(0, 0), 3, 1, 3, 2, 1) }
        assertFailsWith<IllegalArgumentException> { Frame.yuv420(direct(1, 2), direct(0), direct(0), 2, 1, 2, 1, 0) }
    }
}
