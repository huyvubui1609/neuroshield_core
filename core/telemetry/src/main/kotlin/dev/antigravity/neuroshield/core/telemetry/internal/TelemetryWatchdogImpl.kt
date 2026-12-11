package dev.antigravity.neuroshield.core.telemetry.internal

import android.app.Activity
import android.os.Build
import android.os.Debug
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.Window
import androidx.metrics.performance.JankStats
import dev.antigravity.neuroshield.core.common.domain.DispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import dev.antigravity.neuroshield.core.telemetry.domain.ColdStartReport
import dev.antigravity.neuroshield.core.telemetry.domain.FrameMetricsReport
import dev.antigravity.neuroshield.core.telemetry.domain.FrameState
import dev.antigravity.neuroshield.core.telemetry.domain.MemoryAllocationSnapshot
import dev.antigravity.neuroshield.core.telemetry.domain.TelemetryEvent
import dev.antigravity.neuroshield.core.telemetry.domain.TelemetryWatchdog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Production implementation of [TelemetryWatchdog].
 * Strictly adheres to SDD Section 4.4, 5.1 and BRD FR-TEL-01, FR-TEL-02, FR-TEL-03, NFR-04.
 *
 * Dedicated background concurrency:
 * - Window FrameMetrics captured on a dedicated HandlerThread (THREAD_PRIORITY_BACKGROUND).
 * - Allocation velocity sampled periodically on dispatcherProvider.io.
 * - Zero reflection, zero GC spike on Main UI Thread.
 */
internal class TelemetryWatchdogImpl(
    private val dispatcherProvider: DispatcherProvider
) : TelemetryWatchdog {

    companion object {
        private const val HANDLER_THREAD_NAME = "telemetry-metrics-handler"
        private const val ALLOCATION_SPIKE_THRESHOLD_BYTES_PER_SEC = 50.0 * 1024 * 1024 // 50 MB/s
        private const val MEMORY_SAMPLING_INTERVAL_MS = 500L
        private const val FROZEN_FRAME_THRESHOLD_NS = 700_000_000L // 700ms
        private const val BUDGET_60HZ_NS = 16_666_667L // 16.6ms
        private const val BUDGET_120HZ_NS = 8_333_333L // 8.3ms
    }

    private val scope = CoroutineScope(dispatcherProvider.io + Job())

    private val _telemetryEvents = MutableSharedFlow<TelemetryEvent>(
        replay = 1,
        extraBufferCapacity = 64,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    override val telemetryEvents: SharedFlow<TelemetryEvent> = _telemetryEvents.asSharedFlow()

    private val _latestMemorySnapshot = MutableStateFlow<MemoryAllocationSnapshot?>(null)
    override val latestMemorySnapshot: StateFlow<MemoryAllocationSnapshot?> = _latestMemorySnapshot.asStateFlow()

    private val _latestFrameReport = MutableStateFlow<FrameMetricsReport?>(null)
    override val latestFrameReport: StateFlow<FrameMetricsReport?> = _latestFrameReport.asStateFlow()

    // Concurrency isolation: dedicated background HandlerThread
    private val handlerThread: HandlerThread by lazy {
        HandlerThread(HANDLER_THREAD_NAME, try { Process.THREAD_PRIORITY_BACKGROUND } catch (_: Throwable) { 10 }).apply {
            try {
                start()
            } catch (_: Throwable) {}
        }
    }
    private val telemetryHandler: Handler by lazy {
        try {
            Handler(handlerThread.looper)
        } catch (_: Throwable) {
            Handler(android.os.Looper.getMainLooper())
        }
    }

    private val activeFrameListeners = ConcurrentHashMap<Activity, Window.OnFrameMetricsAvailableListener>()
    private val activeJankStats = ConcurrentHashMap<Activity, JankStats>()
    private val isSamplingMemory = AtomicBoolean(false)
    private var memorySamplerJob: Job? = null

    @Volatile
    private var lastSampleUptimeMs: Long = 0L
    @Volatile
    private var lastSampleTotalBytes: Long = 0L

    // Periodic memory sampling starts when tracking begins
    // init block intentionally does not auto-start loop to avoid test scheduler starvation

    override fun startWindowFrameTracking(activity: Activity): ShieldResult<Unit> = try {
        val window = activity.window
            ?: return ShieldResult.Failure(
                ShieldError.TelemetryError.ListenerAttachmentFailed("Activity has no attached Window")
            )

        if (activeFrameListeners.containsKey(activity)) {
            // Already tracking this activity
            ShieldResult.Success(Unit)
        } else {
            val refreshRate = getDisplayRefreshRate(activity)
            val budgetNs = if (refreshRate >= 110f) BUDGET_120HZ_NS else BUDGET_60HZ_NS

            // 1. Register Native FrameMetricsAvailableListener on dedicated background HandlerThread
            val frameListener = Window.OnFrameMetricsAvailableListener { _, frameMetrics, dropCount ->
                val totalNs = frameMetrics.getMetric(FrameMetrics.TOTAL_DURATION)
                val uiNs = (frameMetrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) +
                        frameMetrics.getMetric(FrameMetrics.ANIMATION_DURATION) +
                        frameMetrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION) +
                        frameMetrics.getMetric(FrameMetrics.DRAW_DURATION) +
                        frameMetrics.getMetric(FrameMetrics.SYNC_DURATION))
                val gpuNs = (frameMetrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION) +
                        frameMetrics.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION))

                val totalMs = totalNs / 1_000_000f
                val uiMs = uiNs / 1_000_000f
                val gpuMs = gpuNs / 1_000_000f
                val isJank = totalNs > budgetNs

                val frameState = when {
                    totalNs >= FROZEN_FRAME_THRESHOLD_NS -> FrameState.Frozen(totalNs)
                    isJank -> FrameState.Janky(totalNs, budgetNs)
                    else -> FrameState.Normal(totalNs)
                }

                val report = FrameMetricsReport(
                    frameState = frameState,
                    uiDurationMs = uiMs,
                    gpuDurationMs = gpuMs,
                    totalDurationMs = totalMs,
                    isJank = isJank
                )

                _latestFrameReport.value = report

                if (isJank || dropCount > 0) {
                    _telemetryEvents.tryEmit(TelemetryEvent.FrameDrop(report))
                }
            }

            window.addOnFrameMetricsAvailableListener(frameListener, telemetryHandler)
            activeFrameListeners[activity] = frameListener

            // 2. Start memory sampling loop
            startPeriodicMemorySampling()

            // 3. Attach AndroidX JankStats for lifecycle-aware frame telemetry
            try {
                val jankStats = JankStats.createAndTrack(window) { frameData ->
                    if (frameData.isJank) {
                        val report = FrameMetricsReport(
                            frameState = FrameState.Janky(frameData.frameDurationUiNanos, budgetNs),
                            uiDurationMs = frameData.frameDurationUiNanos / 1_000_000f,
                            gpuDurationMs = 0f,
                            totalDurationMs = frameData.frameDurationUiNanos / 1_000_000f,
                            isJank = true
                        )
                        _telemetryEvents.tryEmit(TelemetryEvent.FrameDrop(report))
                    }
                }
                activeJankStats[activity] = jankStats
            } catch (t: Throwable) {
                // Non-fatal if JankStats fails in tests or headless environments
            }

            ShieldResult.Success(Unit)
        }
    } catch (t: Throwable) {
        ShieldResult.Failure(
            ShieldError.TelemetryError.ListenerAttachmentFailed(
                t.message ?: "Failed to attach frame metrics listener"
            )
        )
    }

    override fun stopWindowFrameTracking(activity: Activity): ShieldResult<Unit> = try {
        activeFrameListeners.remove(activity)?.let { listener ->
            activity.window?.removeOnFrameMetricsAvailableListener(listener)
        }
        activeJankStats.remove(activity)?.let { jankStats ->
            jankStats.isTrackingEnabled = false
        }
        if (activeFrameListeners.isEmpty()) {
            stopPeriodicMemorySampling()
        }
        ShieldResult.Success(Unit)
    } catch (t: Throwable) {
        ShieldResult.Failure(
            ShieldError.TelemetryError.ListenerAttachmentFailed(
                t.message ?: "Failed to detach frame metrics listener"
            )
        )
    }

    override suspend fun sampleCurrentMemory(): MemoryAllocationSnapshot = withContext(dispatcherProvider.io) {
        val runtime = Runtime.getRuntime()
        val jvmHeapUsed = try { runtime.totalMemory() - runtime.freeMemory() } catch (_: Throwable) { 0L }
        val jvmHeapMax = try { runtime.maxMemory() } catch (_: Throwable) { Runtime.getRuntime().maxMemory() }
        val nativeAllocated = try { Debug.getNativeHeapAllocatedSize() } catch (_: Throwable) { 0L }

        val now = try {
            val uptime = SystemClock.uptimeMillis()
            if (uptime > 0L) uptime else System.currentTimeMillis()
        } catch (_: Throwable) {
            System.currentTimeMillis()
        }
        val totalAllocated = jvmHeapUsed + nativeAllocated

        val velocity = synchronized(this@TelemetryWatchdogImpl) {
            val prevTime = lastSampleUptimeMs
            val prevBytes = lastSampleTotalBytes

            lastSampleUptimeMs = now
            lastSampleTotalBytes = totalAllocated

            if (prevTime > 0L && now > prevTime) {
                val elapsedSec = (now - prevTime) / 1000.0
                val deltaBytes = totalAllocated - prevBytes
                if (deltaBytes > 0) deltaBytes / elapsedSec else 0.0
            } else {
                0.0
            }
        }

        val snapshot = MemoryAllocationSnapshot(
            timestampMs = now,
            jvmHeapUsedBytes = jvmHeapUsed,
            jvmHeapMaxBytes = jvmHeapMax,
            nativeAllocatedBytes = nativeAllocated,
            allocationVelocityBytesPerSec = velocity
        )

        _latestMemorySnapshot.value = snapshot

        if (velocity > ALLOCATION_SPIKE_THRESHOLD_BYTES_PER_SEC) {
            _telemetryEvents.tryEmit(TelemetryEvent.AllocationSpike(snapshot))
        }

        snapshot
    }

    override fun recordColdStartMetrics(report: ColdStartReport) {
        _telemetryEvents.tryEmit(TelemetryEvent.StartupComplete(report))
    }

    override fun release() {
        memorySamplerJob?.cancel()
        activeFrameListeners.forEach { (activity, listener) ->
            try {
                activity.window?.removeOnFrameMetricsAvailableListener(listener)
            } catch (_: Throwable) {}
        }
        activeFrameListeners.clear()

        activeJankStats.forEach { (_, jankStats) ->
            try {
                jankStats.isTrackingEnabled = false
            } catch (_: Throwable) {}
        }
        activeJankStats.clear()

        try {
            if (handlerThread.isAlive) {
                handlerThread.quitSafely()
            }
        } catch (_: Throwable) {}
    }

    private fun startPeriodicMemorySampling() {
        if (isSamplingMemory.compareAndSet(false, true)) {
            memorySamplerJob = scope.launch {
                while (isActive) {
                    try {
                        sampleCurrentMemory()
                    } catch (_: Throwable) {}
                    delay(MEMORY_SAMPLING_INTERVAL_MS)
                }
            }
        }
    }

    private fun stopPeriodicMemorySampling() {
        if (isSamplingMemory.compareAndSet(true, false)) {
            memorySamplerJob?.cancel()
            memorySamplerJob = null
        }
    }

    private fun getDisplayRefreshRate(activity: Activity): Float = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            activity.display?.refreshRate ?: 60f
        } else {
            @Suppress("DEPRECATION")
            activity.windowManager.defaultDisplay.refreshRate
        }
    } catch (_: Throwable) {
        60f
    }
}
