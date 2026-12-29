package dev.antigravity.neuroshield.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Debug
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.antigravity.neuroshield.core.ai.domain.AiEngine
import dev.antigravity.neuroshield.core.ai.domain.BoundingBox
import dev.antigravity.neuroshield.core.ai.domain.FaceDetectionResult
import dev.antigravity.neuroshield.core.ai.domain.Frame
import dev.antigravity.neuroshield.core.ai.litert.LiteRtBackend
import dev.antigravity.neuroshield.core.common.domain.Accelerator
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import kotlin.math.max
import kotlin.math.min

/**
 * The whole pipeline on a device: real LiteRT, the bundled model, and MediaPipe's own test image
 * with the detection MediaPipe publishes for it (portrait_expected_detection.pbtxt).
 */
@RunWith(AndroidJUnit4::class)
class FaceDetectionDeviceTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private lateinit var engine: AiEngine

    // MediaPipe's box for the 820x1024 portrait.jpg: xmin 283, ymin 115, width 234, height 234.
    private val expected = BoundingBox(283f / 820, 115f / 1024, 517f / 820, 349f / 1024)

    @Before
    fun setUp() {
        engine = AiEngine.create(LiteRtBackend.create(instrumentation.targetContext))
    }

    @After
    fun tearDown() {
        engine.release()
    }

    private fun portrait(): Bitmap = instrumentation.context.assets.open("portrait.jpg").use {
        BitmapFactory.decodeStream(it).copy(Bitmap.Config.ARGB_8888, false)
    }

    /** ARGB_8888 bitmaps are stored as R, G, B, A bytes. */
    private fun rgbaFrame(bitmap: Bitmap, rotationDegrees: Int = 0): Frame {
        val pixels = ByteBuffer.allocateDirect(bitmap.rowBytes * bitmap.height)
        bitmap.copyPixelsToBuffer(pixels)
        return Frame.rgba(pixels, bitmap.width, bitmap.height, bitmap.rowBytes, rotationDegrees)
    }

    /** Planar full-range BT.601 YUV 4:2:0, chroma taken from the top-left pixel of each 2x2 block. */
    private fun yuvFrame(bitmap: Bitmap): Frame {
        val width = bitmap.width
        val height = bitmap.height
        val chromaWidth = (width + 1) / 2
        val argb = IntArray(width * height).also { bitmap.getPixels(it, 0, width, 0, 0, width, height) }
        val y = ByteBuffer.allocateDirect(width * height)
        val u = ByteBuffer.allocateDirect(chromaWidth * ((height + 1) / 2))
        val v = ByteBuffer.allocateDirect(chromaWidth * ((height + 1) / 2))
        for (row in 0 until height) for (column in 0 until width) {
            val pixel = argb[row * width + column]
            val r = pixel shr 16 and 0xFF
            val g = pixel shr 8 and 0xFF
            val b = pixel and 0xFF
            y.put(row * width + column, (0.299f * r + 0.587f * g + 0.114f * b).toInt().toByte())
            if (row % 2 == 0 && column % 2 == 0) {
                val chroma = (row / 2) * chromaWidth + column / 2
                u.put(chroma, (128f - 0.168736f * r - 0.331264f * g + 0.5f * b).toInt().coerceIn(0, 255).toByte())
                v.put(chroma, (128f + 0.5f * r - 0.418688f * g - 0.081312f * b).toInt().coerceIn(0, 255).toByte())
            }
        }
        return Frame.yuv420(y, u, v, width, height, width, chromaWidth, 1)
    }

    private fun detect(frame: Frame): FaceDetectionResult = runBlocking {
        when (val result = engine.detectFaces(frame)) {
            is ShieldResult.Success -> result.data
            is ShieldResult.Failure -> throw AssertionError("detectFaces failed: ${result.error.message}", result.error.cause)
        }
    }

    private fun load(accelerator: Accelerator) = runBlocking {
        when (val result = engine.initialize(accelerator)) {
            is ShieldResult.Success -> result.data
            is ShieldResult.Failure -> throw AssertionError("initialize failed: ${result.error.message}", result.error.cause)
        }
    }

    private fun overlap(a: BoundingBox, b: BoundingBox): Float {
        val width = min(a.right, b.right) - max(a.left, b.left)
        val height = min(a.bottom, b.bottom) - max(a.top, b.top)
        if (width <= 0f || height <= 0f) return 0f
        val union = (a.right - a.left) * (a.bottom - a.top) + (b.right - b.left) * (b.bottom - b.top) - width * height
        return width * height / union
    }

    private fun assertFindsThePortraitFace(result: FaceDetectionResult, label: String) {
        assertEquals("$label: faces ${result.faces}", 1, result.faces.size)
        val face = result.faces.single()
        val iou = overlap(expected, face.bounds)
        Log.i(TAG, "$label on ${result.accelerator}: score=${face.score} iou=$iou box=${face.bounds}")
        assertTrue("$label: IoU with MediaPipe's box is $iou, box ${face.bounds}", iou >= 0.7f)
        assertTrue("$label: score ${face.score}", face.score >= 0.8f)
    }

    @Test
    fun cpuFindsTheFaceWhereMediaPipeDoes() {
        val status = load(Accelerator.CPU)
        assertEquals(Accelerator.CPU, status.active)

        val result = detect(rgbaFrame(portrait()))

        assertEquals(Accelerator.CPU, result.accelerator)
        assertFindsThePortraitFace(result, "rgba")
    }

    @Test
    fun yuvFrameGivesTheSameFace() {
        load(Accelerator.CPU)

        assertFindsThePortraitFace(detect(yuvFrame(portrait())), "yuv")
    }

    @Test
    fun rotatedFrameIsMadeUprightBeforeDetection() {
        load(Accelerator.CPU)
        val upright = portrait()
        // Turned 270 degrees clockwise, so it needs 90 more to be upright again.
        val sideways = Bitmap.createBitmap(upright, 0, 0, upright.width, upright.height, Matrix().apply { postRotate(270f) }, false)

        assertFindsThePortraitFace(detect(rgbaFrame(sideways, rotationDegrees = 90)), "rotated")
    }

    @Test
    fun blankFrameHasNoFace() {
        load(Accelerator.CPU)
        val gray = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF808080.toInt()) }

        assertTrue(detect(rgbaFrame(gray)).faces.isEmpty())
    }

    @Test
    fun gpuRequestReportsTheAcceleratorThatActuallyRuns() {
        val status = load(Accelerator.GPU)
        Log.i(TAG, "GPU request: $status")

        assertEquals(Accelerator.GPU, status.requested)
        if (status.active == Accelerator.CPU) {
            assertNotNull("a failover must be timed", status.failoverMs)
        } else {
            assertEquals(null, status.failoverMs)
        }
        val result = detect(rgbaFrame(portrait()))
        assertEquals(status.active, result.accelerator)
        assertFindsThePortraitFace(result, "gpu request")
    }

    /** Native heap after garbage that is waiting for finalizers (bitmaps, direct buffers) has gone. */
    private fun settledNativeHeap(): Long {
        var previous = Long.MAX_VALUE
        repeat(10) {
            Runtime.getRuntime().gc()
            System.runFinalization()
            Thread.sleep(200)
            val current = Debug.getNativeHeapAllocatedSize()
            if (kotlin.math.abs(current - previous) < 64 * 1024) return current
            previous = current
        }
        return previous
    }

    @Test
    fun aThousandFramesDoNotGrowTheNativeHeap() {
        load(Accelerator.CPU)
        val frame = rgbaFrame(portrait())
        repeat(200) { detect(frame) }
        val before = settledNativeHeap()

        repeat(1000) { detect(frame) }

        val grownBytes = settledNativeHeap() - before
        Log.i(TAG, "native heap growth over 1000 frames: $grownBytes bytes")
        assertTrue("native heap grew by $grownBytes bytes over 1000 frames", grownBytes < 512 * 1024)
    }

    private companion object {
        const val TAG = "NeuroShieldE2E"
    }
}
