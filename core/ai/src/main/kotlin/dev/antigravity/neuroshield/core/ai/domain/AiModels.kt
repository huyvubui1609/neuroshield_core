package dev.antigravity.neuroshield.core.ai.domain

import dev.antigravity.neuroshield.core.common.domain.Accelerator
import java.nio.ByteBuffer

/**
 * A camera frame. The planes are direct buffers that the engine reads in place, from index 0 and
 * regardless of their position; nothing is copied before the frame is sampled into the model input.
 *
 * [rotationDegrees] is the clockwise rotation that makes the frame upright, which for a Camera2 stream
 * on a portrait screen is `SENSOR_ORIENTATION`.
 */
class Frame private constructor(
    internal val plane0: ByteBuffer,
    internal val plane1: ByteBuffer?,
    internal val plane2: ByteBuffer?,
    val width: Int,
    val height: Int,
    internal val rowStride: Int,
    internal val chromaRowStride: Int,
    internal val chromaPixelStride: Int,
    val rotationDegrees: Int
) {
    companion object {
        private const val MAX_DIMENSION = 16384

        /** A `YUV_420_888` frame as `android.media.Image` exposes it: three planes and their strides. */
        fun yuv420(
            y: ByteBuffer,
            u: ByteBuffer,
            v: ByteBuffer,
            width: Int,
            height: Int,
            yRowStride: Int,
            uvRowStride: Int,
            uvPixelStride: Int,
            rotationDegrees: Int = 0
        ): Frame {
            requireGeometry(width, height, rotationDegrees)
            val chromaWidth = (width + 1) / 2
            val chromaHeight = (height + 1) / 2
            require(yRowStride >= width && uvPixelStride >= 1 && uvRowStride >= (chromaWidth - 1) * uvPixelStride + 1) {
                "Strides do not fit a ${width}x$height frame: y=$yRowStride uv=$uvRowStride/$uvPixelStride"
            }
            val chromaBytes = (chromaHeight - 1).toLong() * uvRowStride + (chromaWidth - 1).toLong() * uvPixelStride + 1
            requirePlane("y", y, (height - 1).toLong() * yRowStride + width)
            requirePlane("u", u, chromaBytes)
            requirePlane("v", v, chromaBytes)
            return Frame(y, u, v, width, height, yRowStride, uvRowStride, uvPixelStride, rotationDegrees)
        }

        /** An `RGBA_8888` frame; alpha is ignored. */
        fun rgba(
            pixels: ByteBuffer,
            width: Int,
            height: Int,
            rowStride: Int = width * 4,
            rotationDegrees: Int = 0
        ): Frame {
            requireGeometry(width, height, rotationDegrees)
            require(rowStride >= width * 4) { "Row stride $rowStride is shorter than $width RGBA pixels" }
            requirePlane("rgba", pixels, (height - 1).toLong() * rowStride + width * 4L)
            return Frame(pixels, null, null, width, height, rowStride, 0, 0, rotationDegrees)
        }

        private fun requireGeometry(width: Int, height: Int, rotationDegrees: Int) {
            require(width in 1..MAX_DIMENSION && height in 1..MAX_DIMENSION) { "Unsupported frame size ${width}x$height" }
            require(rotationDegrees == 0 || rotationDegrees == 90 || rotationDegrees == 180 || rotationDegrees == 270) {
                "Rotation must be 0, 90, 180 or 270: $rotationDegrees"
            }
        }

        private fun requirePlane(name: String, buffer: ByteBuffer, minBytes: Long) {
            require(buffer.isDirect) { "Plane $name must be a direct ByteBuffer" }
            require(buffer.capacity() >= minBytes) { "Plane $name holds ${buffer.capacity()} bytes, needs $minBytes" }
        }
    }
}

/** Box edges as fractions of the upright frame, 0 at the left or top edge and 1 at the right or bottom. */
data class BoundingBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

data class DetectedFace(val bounds: BoundingBox, val score: Float)

data class FaceDetectionResult(
    /** Highest score first. */
    val faces: List<DetectedFace>,
    val preprocessMs: Float,
    /** Input write, model run and output readback, as measured by the backend. */
    val inferenceMs: Float,
    /** The accelerator that ran this frame. */
    val accelerator: Accelerator
)

/** Outcome of loading the model. */
data class AcceleratorStatus(
    val requested: Accelerator,
    /** The accelerator the model was loaded on. Differs from [requested] after a failover. */
    val active: Accelerator,
    /** Time to load the model on [active]. */
    val initMs: Float,
    /** When [requested] could not run the model: time from the request until the CPU session was ready. */
    val failoverMs: Float?
)

data class BenchmarkIteration(
    val iteration: Int,
    val latencyMs: Float
)

/** Latency of the model alone (input write, run, output readback) on a fixed synthetic input. */
data class BenchmarkSuiteResult(
    val status: AcceleratorStatus,
    /** The first run after loading, which on a GPU includes shader compilation. */
    val firstRunMs: Float,
    val warmUpCount: Int,
    val iterationsCount: Int,
    val p50LatencyMs: Float,
    val p95LatencyMs: Float,
    val p99LatencyMs: Float,
    val stdDevMs: Float,
    val iterations: List<BenchmarkIteration>
)
