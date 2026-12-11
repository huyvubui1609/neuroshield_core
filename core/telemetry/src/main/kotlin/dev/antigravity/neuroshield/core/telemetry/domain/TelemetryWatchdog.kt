package dev.antigravity.neuroshield.core.telemetry.domain

import android.app.Activity
import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.DispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import dev.antigravity.neuroshield.core.telemetry.internal.TelemetryWatchdogImpl
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Public contract for Core Telemetry & Performance Watchdog.
 * Adheres strictly to SDD Section 4.4 and BRD FR-TEL-01, FR-TEL-02, FR-TEL-03.
 */
interface TelemetryWatchdog {
    /**
     * High-priority telemetry events (frame drops, allocation spikes, cold start completion).
     * Backpressure-resistant conflated SharedFlow.
     */
    val telemetryEvents: SharedFlow<TelemetryEvent>

    /**
     * Periodic snapshot of JVM heap and native memory allocation.
     */
    val latestMemorySnapshot: StateFlow<MemoryAllocationSnapshot?>

    /**
     * Real-time frame metrics report updated continuously from Window frame metrics listener.
     */
    val latestFrameReport: StateFlow<FrameMetricsReport?>

    /**
     * StateFlow exposing real-time allocation velocity and memory metrics.
     */
    val allocationMetrics: StateFlow<AllocationMetrics?> get() = latestMemorySnapshot

    /**
     * Attach frame metrics and JankStats tracking to the specified Activity window.
     * Execution occurs on an isolated HandlerThread (THREAD_PRIORITY_BACKGROUND).
     */
    fun startWindowFrameTracking(activity: Activity): ShieldResult<Unit>

    /**
     * Detach frame metrics and JankStats tracking from the specified Activity window.
     */
    fun stopWindowFrameTracking(activity: Activity): ShieldResult<Unit>

    /**
     * Manually sample current JVM and native heap allocation metrics.
     */
    suspend fun sampleCurrentMemory(): MemoryAllocationSnapshot

    /**
     * Record a completed cold start measurement.
     */
    fun recordColdStartMetrics(report: ColdStartReport)

    /**
     * Release all background threads and observers.
     */
    fun release()

    companion object Factory {
        fun create(
            dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider()
        ): TelemetryWatchdog = TelemetryWatchdogImpl(dispatcherProvider)
    }
}
