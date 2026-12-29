package dev.antigravity.neuroshield.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.antigravity.neuroshield.app.export.BenchmarkReportExporter
import dev.antigravity.neuroshield.app.export.BenchmarkSummary
import dev.antigravity.neuroshield.core.ai.domain.AiEngine
import dev.antigravity.neuroshield.core.ai.domain.BenchmarkSuiteResult
import dev.antigravity.neuroshield.core.ai.domain.BoundingBox
import dev.antigravity.neuroshield.core.ai.domain.Frame
import dev.antigravity.neuroshield.core.common.domain.Accelerator
import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.DispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import dev.antigravity.neuroshield.core.security.domain.CryptoVault
import dev.antigravity.neuroshield.core.security.domain.SecurityShield
import dev.antigravity.neuroshield.core.security.domain.TamperStatus
import dev.antigravity.neuroshield.core.telemetry.domain.AllocationMetrics
import dev.antigravity.neuroshield.core.telemetry.domain.FrameMetricsReport
import dev.antigravity.neuroshield.core.telemetry.domain.FrameState
import dev.antigravity.neuroshield.core.telemetry.domain.TelemetryEvent
import dev.antigravity.neuroshield.core.telemetry.domain.TelemetryWatchdog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.Locale

/**
 * Immutable UI state model for the Benchmark Studio HUD.
 */
data class PlaygroundUiState(
    /** The accelerator the user asked for. */
    val requestedAccelerator: Accelerator = Accelerator.CPU,
    /** The accelerator the model runs on, or null until it is loaded. It differs from the requested one after a failover. */
    val activeAccelerator: Accelerator? = null,
    val isBenchmarking: Boolean = false,
    val benchmarkResult: BenchmarkSuiteResult? = null,
    val tamperStatus: TamperStatus = TamperStatus.Clean,
    val isStrongBoxBacked: Boolean = false,
    val allocationMetrics: AllocationMetrics = AllocationMetrics(),
    val latestFrameReport: FrameMetricsReport? = null,
    val averageFps: Float = 60.0f,
    val jankRatePercent: Float = 0.0f,
    val hasCameraPermission: Boolean = false,
    val isCameraStreaming: Boolean = false,
    val isFrontCamera: Boolean = true,
    val detectedFaceBounds: BoundingBox? = null,
    val statusMessage: String? = null,
    val lastExportedFiles: Pair<File, File>? = null
)

/**
 * Coordinates face detection, the security audit, frame telemetry and benchmark reporting.
 */
class BenchmarkPlaygroundViewModel(
    private val aiEngine: AiEngine,
    private val securityShield: SecurityShield,
    private val cryptoVault: CryptoVault,
    val telemetryWatchdog: TelemetryWatchdog,
    private val dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider()
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        PlaygroundUiState(
            isStrongBoxBacked = cryptoVault.isStrongBoxBacked
        )
    )
    val uiState: StateFlow<PlaygroundUiState> = _uiState.asStateFlow()

    private val recentFrameDurations = ArrayDeque<Float>(60)
    private var totalFramesObserved = 0L
    private var jankyFramesObserved = 0L
    private var lastFpsPublishTimeMs = 0L
    private var lastConsoleUpdateTimeMs = 0L
    private var lastLockedState = false
    private var suppressLiveStatusUntilMs: Long = 0L

    init {
        // Collect telemetry events and memory allocations
        viewModelScope.launch(dispatcherProvider.default) {
            telemetryWatchdog.allocationMetrics.collect { metrics ->
                metrics?.let { m ->
                    _uiState.update { it.copy(allocationMetrics = m) }
                }
            }
        }

        // Collect continuous frame metrics and compute live rolling FPS
        viewModelScope.launch(dispatcherProvider.default) {
            telemetryWatchdog.latestFrameReport.collect { report ->
                report?.let { onFrameMetricsReceived(it) }
            }
        }

        viewModelScope.launch(dispatcherProvider.default) {
            telemetryWatchdog.telemetryEvents.collect { event ->
                when (event) {
                    is TelemetryEvent.FrameDrop -> {
                        val now = System.currentTimeMillis()
                        val currentMsg = _uiState.value.statusMessage
                        if ((currentMsg == null || !currentMsg.startsWith("LIVE AI")) &&
                            !_uiState.value.isBenchmarking &&
                            (now - lastConsoleUpdateTimeMs >= 1500L)
                        ) {
                            lastConsoleUpdateTimeMs = now
                            _uiState.update {
                                it.copy(statusMessage = "Dropped frame detected (${"%.1f".format(Locale.US, event.report.totalDurationMs)}ms)")
                            }
                        }
                    }
                    is TelemetryEvent.AllocationSpike -> {
                        val now = System.currentTimeMillis()
                        val currentMsg = _uiState.value.statusMessage
                        if ((currentMsg == null || !currentMsg.startsWith("LIVE AI")) &&
                            !_uiState.value.isBenchmarking &&
                            (now - lastConsoleUpdateTimeMs >= 1500L)
                        ) {
                            lastConsoleUpdateTimeMs = now
                            _uiState.update {
                                it.copy(statusMessage = "Memory allocation spike: ${"%.2f".format(Locale.US, event.snapshot.velocityMbPerSec)} MB/s")
                            }
                        }
                    }
                    is TelemetryEvent.StartupComplete -> {
                        _uiState.update {
                            it.copy(
                                statusMessage = "Cold start complete (${event.report.totalColdStartDurationMs}ms)"
                            )
                        }
                    }
                }
            }
        }

        // Collect active accelerator
        viewModelScope.launch(dispatcherProvider.default) {
            aiEngine.activeAccelerator.collect { accelerator ->
                _uiState.update { it.copy(activeAccelerator = accelerator) }
            }
        }

        // Initialize AI engine & initial security audit
        initializePlatform()
    }

    private fun initializePlatform() {
        viewModelScope.launch(dispatcherProvider.io) {
            aiEngine.initialize()
            performSecurityAudit()
        }
    }

    fun setCameraPermission(granted: Boolean) {
        _uiState.update {
            it.copy(
                hasCameraPermission = granted,
                isCameraStreaming = granted
            )
        }
    }

    fun toggleCameraFacing() {
        _uiState.update { it.copy(isFrontCamera = !it.isFrontCamera) }
    }

    /**
     * Runs face detection on a camera frame. Called on the camera thread and blocks it until the frame
     * is done, because the frame's buffers belong to an Image that is closed when this returns.
     */
    fun onLiveCameraFrame(frame: Frame, isFront: Boolean) {
        val result = runBlocking { aiEngine.detectFaces(frame) }
        val now = System.currentTimeMillis()
        val detection = (result as? ShieldResult.Success)?.data
        val face = detection?.faces?.firstOrNull()

        // Boxes are relative to the upright frame; the front camera preview is mirrored.
        val bounds = face?.bounds?.let {
            if (isFront) it.copy(left = 1f - it.right, right = 1f - it.left) else it
        }
        val statusText = when {
            result is ShieldResult.Failure -> "LIVE AI // Detection failed: ${result.error.message}"
            detection == null -> return
            else -> {
                val target = if (face != null) "Face ${"%.0f".format(Locale.US, face.score * 100)}%" else "No face"
                "LIVE AI // $target | prep ${"%.2f".format(Locale.US, detection.preprocessMs)}ms" +
                    " | infer ${"%.2f".format(Locale.US, detection.inferenceMs)}ms (${detection.accelerator})"
            }
        }

        val isFaceFound = bounds != null
        val shouldUpdateConsole = (isFaceFound != lastLockedState || now - lastConsoleUpdateTimeMs >= 1500L) &&
            now >= suppressLiveStatusUntilMs && !_uiState.value.isBenchmarking
        if (shouldUpdateConsole) {
            lastConsoleUpdateTimeMs = now
            lastLockedState = isFaceFound
            _uiState.update { it.copy(detectedFaceBounds = bounds, statusMessage = statusText) }
        } else {
            _uiState.update { it.copy(detectedFaceBounds = bounds) }
        }
    }

    fun setCameraStreaming(streaming: Boolean) {
        _uiState.update { it.copy(isCameraStreaming = streaming) }
    }

    fun switchAccelerator(target: Accelerator) {
        suppressLiveStatusUntilMs = System.currentTimeMillis() + 3000L
        _uiState.update { it.copy(requestedAccelerator = target) }
        viewModelScope.launch(dispatcherProvider.inference) {
            val message = when (val result = aiEngine.initialize(target)) {
                is ShieldResult.Failure -> "Failed to load the model on $target: ${result.error.message}"
                is ShieldResult.Success -> {
                    val status = result.data
                    val failoverMs = status.failoverMs
                    if (failoverMs != null) {
                        "$target could not load the model. Running on ${status.active} after ${"%.1f".format(Locale.US, failoverMs)}ms"
                    } else {
                        "Model loaded on ${status.active} in ${"%.1f".format(Locale.US, status.initMs)}ms"
                    }
                }
            }
            _uiState.update { it.copy(statusMessage = message) }
        }
    }

    fun performSecurityAudit() {
        suppressLiveStatusUntilMs = System.currentTimeMillis() + 5000L
        viewModelScope.launch(dispatcherProvider.security) {
            when (val audit = securityShield.performIntegrityAudit()) {
                is ShieldResult.Success -> {
                    _uiState.update {
                        it.copy(
                            tamperStatus = audit.data,
                            statusMessage = if (audit.data.isClean) "System integrity: CLEAN" else "TAMPER THREAT DETECTED!"
                        )
                    }
                }
                is ShieldResult.Failure -> {
                    _uiState.update {
                        it.copy(statusMessage = "Security audit failed: ${audit.error.message}")
                    }
                }
            }
        }
    }

    /** With a [context], the result is also logged as a line the benchmark collector can read. */
    fun runSiliconBenchmark(iterations: Int = 100, context: Context? = null) {
        if (_uiState.value.isBenchmarking) return
        suppressLiveStatusUntilMs = System.currentTimeMillis() + 10000L
        val requested = _uiState.value.requestedAccelerator

        viewModelScope.launch(dispatcherProvider.inference) {
            _uiState.update {
                it.copy(isBenchmarking = true, statusMessage = "Running $iterations benchmark iterations on $requested...")
            }

            when (val benchmark = aiEngine.runSiliconBenchmark(requested, iterations)) {
                is ShieldResult.Success -> {
                    val data = benchmark.data
                    context?.let {
                        android.util.Log.i(BenchmarkReportExporter.BENCHMARK_LOG_TAG, BenchmarkReportExporter.benchmarkLogLine(it, data))
                    }
                    _uiState.update {
                        it.copy(
                            isBenchmarking = false,
                            benchmarkResult = data,
                            statusMessage = "Benchmark on ${data.status.active}: P50=${"%.2f".format(Locale.US, data.p50LatencyMs)}ms, P95=${"%.2f".format(Locale.US, data.p95LatencyMs)}ms, init=${"%.1f".format(Locale.US, data.status.initMs)}ms"
                        )
                    }
                }
                is ShieldResult.Failure -> {
                    _uiState.update {
                        it.copy(isBenchmarking = false, statusMessage = "Benchmark failed: ${benchmark.error.message}")
                    }
                }
            }
        }
    }

    fun onFrameMetricsReceived(report: FrameMetricsReport) {
        totalFramesObserved++
        if (report.isJank) {
            jankyFramesObserved++
        }

        if (recentFrameDurations.size >= 60) {
            recentFrameDurations.removeFirst()
        }
        recentFrameDurations.addLast(report.totalDurationMs)

        val now = System.currentTimeMillis()
        val shouldPublishMetrics = (lastFpsPublishTimeMs == 0L) ||
                (now - lastFpsPublishTimeMs >= 1000L) ||
                (totalFramesObserved <= 2L)

        if (shouldPublishMetrics) {
            lastFpsPublishTimeMs = now
            val avgDuration = if (recentFrameDurations.isNotEmpty()) {
                recentFrameDurations.average().toFloat()
            } else {
                16.6f
            }
            val computedFps = if (avgDuration > 0f) (1000f / avgDuration).coerceIn(0f, 144f) else 60f
            val jankRate = if (totalFramesObserved > 0L) {
                (jankyFramesObserved.toFloat() / totalFramesObserved) * 100f
            } else 0f

            _uiState.update {
                it.copy(
                    latestFrameReport = report,
                    averageFps = computedFps,
                    jankRatePercent = jankRate
                )
            }
        } else {
            // Keep latest report recorded without churning recomposition every single frame
            _uiState.update {
                it.copy(latestFrameReport = report)
            }
        }
    }

    fun exportReports(context: Context): Pair<File, File>? {
        val state = _uiState.value
        val summary = BenchmarkSummary(
            jankRatePercent = state.jankRatePercent,
            averageFps = state.averageFps,
            jvmHeapVelocityMbPerSec = state.allocationMetrics.velocityMbPerSec,
            nativeHeapVelocityMbPerSec = state.allocationMetrics.velocityMbPerSec,
            securityIntegrityStatus = if (state.tamperStatus.isClean) "CLEAN" else "COMPROMISED",
            isStrongBoxBacked = state.isStrongBoxBacked
        )

        return try {
            val files = BenchmarkReportExporter.saveReportsToCache(context, summary, state.benchmarkResult)
            _uiState.update {
                it.copy(
                    lastExportedFiles = files,
                    statusMessage = "Report exported: ${files.first.name} & ${files.second.name}"
                )
            }
            files
        } catch (e: Exception) {
            _uiState.update {
                it.copy(statusMessage = "Failed to export report: ${e.message}")
            }
            null
        }
    }

    override fun onCleared() {
        super.onCleared()
        aiEngine.release()
        telemetryWatchdog.release()
    }
}
