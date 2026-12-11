package dev.antigravity.neuroshield.core.ai.domain

/**
 * Silicon accelerator execution providers supported by NeuroShield Core.
 * Native ID corresponds to C++ JNI bridge enum.
 */
enum class AcceleratorType(val nativeId: Int) {
    CPU_NEON(0),
    GPU_VULKAN(1),
    NPU_NNAPI(2),
    AUTO(3)
}

/**
 * Runtime configuration for on-device inference execution.
 */
data class InferenceConfig(
    val accelerator: AcceleratorType = AcceleratorType.AUTO,
    val threadCount: Int = 2,
    val enableFp16RelaxedComputation: Boolean = true,
    val warmUpIterations: Int = 3
)

/**
 * Normalized 2D bounding box coordinates.
 */
data class BoundingBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

/**
 * 2D coordinate representation for localized points.
 */
data class Point2D(val x: Float, val y: Float)

/**
 * Result data monad for Face Anti-Spoofing & Liveness detection.
 */
data class LivenessDetectionResult(
    val isRealFace: Boolean,
    val livenessScore: Float,
    val faceBounds: BoundingBox?,
    val inferenceLatencyMs: Float,
    val acceleratorUsed: AcceleratorType
)

/**
 * Result data monad for Financial / ID Document Boundary Localization.
 */
data class DocumentBoundaryResult(
    val isDetected: Boolean,
    val confidence: Float,
    val corners: List<Point2D>,
    val inferenceLatencyMs: Float,
    val acceleratorUsed: AcceleratorType
)

/**
 * Execution latency record for a single benchmark iteration.
 */
data class BenchmarkIteration(
    val iteration: Int,
    val latencyMs: Float
)

/**
 * Comprehensive benchmark analysis suite result across multiple iterations.
 */
data class BenchmarkSuiteResult(
    val accelerator: AcceleratorType,
    val iterationsCount: Int,
    val p50LatencyMs: Float,
    val p95LatencyMs: Float,
    val p99LatencyMs: Float,
    val stdDevMs: Float,
    val iterations: List<BenchmarkIteration>
)
