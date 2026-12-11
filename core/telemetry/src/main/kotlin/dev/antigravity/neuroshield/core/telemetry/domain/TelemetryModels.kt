package dev.antigravity.neuroshield.core.telemetry.domain

/**
 * State classification of a rendered window frame.
 * Adheres strictly to SDD Section 4.4 and BRD FR-PERF-01.
 */
sealed interface FrameState {
    val durationNs: Long

    data class Normal(override val durationNs: Long) : FrameState
    data class Janky(override val durationNs: Long, val budgetNs: Long) : FrameState
    data class Frozen(override val durationNs: Long) : FrameState
}

/**
 * Telemetry report for an individual rendered frame.
 */
data class FrameMetricsReport(
    val frameState: FrameState,
    val uiDurationMs: Float,
    val gpuDurationMs: Float,
    val totalDurationMs: Float,
    val isJank: Boolean
)

/**
 * Snapshot of JVM heap and native memory allocation at a specific point in time.
 */
data class MemoryAllocationSnapshot(
    val timestampMs: Long = System.currentTimeMillis(),
    val jvmHeapUsedBytes: Long = 0L,
    val jvmHeapMaxBytes: Long = 0L,
    val nativeAllocatedBytes: Long = 0L,
    val allocationVelocityBytesPerSec: Double = 0.0
) {
    val jvmHeapUsedMb: Float get() = (jvmHeapUsedBytes.toDouble() / (1024 * 1024)).toFloat()
    val nativeAllocatedMb: Float get() = (nativeAllocatedBytes.toDouble() / (1024 * 1024)).toFloat()
    val velocityMbPerSec: Float get() = (allocationVelocityBytesPerSec / (1024 * 1024)).toFloat()
}

/**
 * Alias matching requirement naming for real-time memory metrics.
 */
typealias AllocationMetrics = MemoryAllocationSnapshot

/**
 * Report measuring app startup milestones (TTID & TTFD).
 */
data class ColdStartReport(
    val processForkToApplicationCreateMs: Long,
    val applicationCreateToFirstDrawMs: Long,
    val totalColdStartDurationMs: Long,
    val fullyDrawnDurationMs: Long = 0L
)

/**
 * Telemetry events emitted on high-frequency / anomaly conditions.
 */
sealed interface TelemetryEvent {
    data class FrameDrop(val report: FrameMetricsReport) : TelemetryEvent
    data class AllocationSpike(val snapshot: MemoryAllocationSnapshot) : TelemetryEvent
    data class StartupComplete(val report: ColdStartReport) : TelemetryEvent
}
