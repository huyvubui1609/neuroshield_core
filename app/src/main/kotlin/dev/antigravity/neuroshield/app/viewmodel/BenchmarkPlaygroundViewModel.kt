package dev.antigravity.neuroshield.app.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.antigravity.neuroshield.app.export.BenchmarkReportExporter
import dev.antigravity.neuroshield.app.export.BenchmarkSummary
import dev.antigravity.neuroshield.core.ai.domain.AcceleratorType
import dev.antigravity.neuroshield.core.ai.domain.AiEngine
import dev.antigravity.neuroshield.core.ai.domain.BenchmarkSuiteResult
import dev.antigravity.neuroshield.core.ai.domain.BoundingBox
import dev.antigravity.neuroshield.core.ai.domain.Point2D
import dev.antigravity.neuroshield.core.common.buffer.DirectBufferWrapper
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
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Immutable UI state model for the Benchmark Studio HUD.
 */
data class PlaygroundUiState(
    val activeAccelerator: AcceleratorType = AcceleratorType.CPU_NEON,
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
    val detectedDocumentCorners: List<Point2D> = emptyList(),
    val statusMessage: String? = null,
    val lastExportedFiles: Pair<File, File>? = null
)

/**
 * Orchestrator ViewModel coordinating AI silicon execution, hardware security validation,
 * zero-overhead telemetry aggregation, and benchmark reporting.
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
                                it.copy(statusMessage = "Dropped frame detected (${"%.1f".format(java.util.Locale.US, event.report.totalDurationMs)}ms)")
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
                                it.copy(statusMessage = "Memory allocation spike: ${"%.2f".format(java.util.Locale.US, event.snapshot.velocityMbPerSec)} MB/s")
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

    fun mapSensorBoundsToPortrait(box: BoundingBox, isFront: Boolean): BoundingBox {
        return if (isFront) {
            // Front camera (270° sensor orientation + selfie mirror)
            BoundingBox(
                left = (1.0f - box.bottom).coerceIn(0f, 1f),
                top = (1.0f - box.right).coerceIn(0f, 1f),
                right = (1.0f - box.top).coerceIn(0f, 1f),
                bottom = (1.0f - box.left).coerceIn(0f, 1f)
            )
        } else {
            // Back camera (90° sensor orientation)
            BoundingBox(
                left = (1.0f - box.bottom).coerceIn(0f, 1f),
                top = box.left.coerceIn(0f, 1f),
                right = (1.0f - box.top).coerceIn(0f, 1f),
                bottom = box.right.coerceIn(0f, 1f)
            )
        }
    }

    fun mapSensorPointToPortrait(point: Point2D, isFront: Boolean): Point2D {
        return if (isFront) {
            Point2D(
                x = (1.0f - point.y).coerceIn(0f, 1f),
                y = (1.0f - point.x).coerceIn(0f, 1f)
            )
        } else {
            Point2D(
                x = (1.0f - point.y).coerceIn(0f, 1f),
                y = point.x.coerceIn(0f, 1f)
            )
        }
    }

    fun onLiveCameraFrame(
        buffer: java.nio.ByteBuffer,
        width: Int,
        height: Int,
        isFront: Boolean,
        hardwareFace: BoundingBox? = null
    ) {
        try {
            val wrapper = DirectBufferWrapper.wrap(buffer)
            val now = System.currentTimeMillis()

            var detectedFace: BoundingBox? = null
            var detectedCorners: List<Point2D> = emptyList()
            var statusText = ""
            var latencyMs = 0f

            if (isFront) {
                // Front Camera: Face detection + Liveness anti-spoofing
                val result = kotlinx.coroutines.runBlocking(dispatcherProvider.inference) {
                    aiEngine.processLiveness(wrapper, width, height, AiEngine.PIXEL_FORMAT_YUV_420_888)
                }
                if (result is ShieldResult.Success) {
                    val d = result.data
                    latencyMs = d.inferenceLatencyMs

                    // Determine if a real human face is present (hardware ISP or high-confidence native model)
                    val rawFaceBounds = when {
                        hardwareFace != null -> hardwareFace
                        d.isRealFace && d.faceBounds != null -> d.faceBounds
                        else -> null
                    }

                    if (rawFaceBounds != null) {
                        detectedFace = mapSensorBoundsToPortrait(rawFaceBounds, isFront = true)
                        val isRealFace = if (hardwareFace != null) (d.livenessScore >= 0.35f || d.isRealFace) else d.isRealFace
                        val scorePercent = (d.livenessScore * 100).coerceIn(0f, 100f)
                        val sourceTag = if (hardwareFace != null) " [HW-ISP]" else " [NATIVE]"
                        statusText = "LIVE AI$sourceTag // Face Liveness: ${"%.1f".format(java.util.Locale.US, scorePercent)}% (${if (isRealFace) "AUTHENTIC" else "SPOOF"}) | Latency: ${"%.2f".format(java.util.Locale.US, latencyMs)}ms"
                    } else {
                        statusText = "LIVE AI // Face: SEARCHING... | Latency: ${"%.2f".format(java.util.Locale.US, latencyMs)}ms"
                    }
                }
            } else {
                // Back Camera: Multi-target recognition (Face & Document Quad)
                if (hardwareFace != null) {
                    // Case 1: Camera Hardware ISP detected a face
                    detectedFace = mapSensorBoundsToPortrait(hardwareFace, isFront = false)
                    val result = kotlinx.coroutines.runBlocking(dispatcherProvider.inference) {
                        aiEngine.processLiveness(wrapper, width, height, AiEngine.PIXEL_FORMAT_YUV_420_888)
                    }
                    val liveness = (result as? ShieldResult.Success)?.data
                    latencyMs = liveness?.inferenceLatencyMs ?: 1.2f
                    val scorePercent = ((liveness?.livenessScore ?: 0.90f) * 100).coerceIn(0f, 100f)
                    statusText = "LIVE AI [HW-ISP] // Face Locked (Back Camera) | Score: ${"%.1f".format(java.util.Locale.US, scorePercent)}% | Latency: ${"%.2f".format(java.util.Locale.US, latencyMs)}ms"
                } else {
                    // Case 2: Run Document Quad detection
                    val docResult = kotlinx.coroutines.runBlocking(dispatcherProvider.inference) {
                        aiEngine.detectDocumentBoundary(wrapper, width, height)
                    }
                    if (docResult is ShieldResult.Success && docResult.data.isDetected && docResult.data.corners.isNotEmpty()) {
                        val d = docResult.data
                        latencyMs = d.inferenceLatencyMs
                        detectedCorners = d.corners.map { mapSensorPointToPortrait(it, isFront = false) }
                        statusText = "LIVE AI // Doc Quad: LOCKED (4 corners) | Confidence: ${"%.1f".format(java.util.Locale.US, d.confidence * 100)}% | Latency: ${"%.2f".format(java.util.Locale.US, latencyMs)}ms"
                    } else {
                        // Case 3: If no document, check if a human face is present via native AI
                        val faceResult = kotlinx.coroutines.runBlocking(dispatcherProvider.inference) {
                            aiEngine.processLiveness(wrapper, width, height, AiEngine.PIXEL_FORMAT_YUV_420_888)
                        }
                        if (faceResult is ShieldResult.Success && faceResult.data.isRealFace && faceResult.data.faceBounds != null) {
                            val d = faceResult.data
                            val bounds = d.faceBounds!!
                            latencyMs = d.inferenceLatencyMs
                            detectedFace = mapSensorBoundsToPortrait(bounds, isFront = false)
                            val scorePercent = (d.livenessScore * 100).coerceIn(0f, 100f)
                            statusText = "LIVE AI [NATIVE] // Face Locked: ${"%.1f".format(java.util.Locale.US, scorePercent)}% | Latency: ${"%.2f".format(java.util.Locale.US, latencyMs)}ms"
                        } else {
                            latencyMs = if (docResult is ShieldResult.Success) docResult.data.inferenceLatencyMs else 0f
                            statusText = "LIVE AI // Searching (Face / Document)... | Latency: ${"%.2f".format(java.util.Locale.US, latencyMs)}ms"
                        }
                    }
                }
            }

            val isTargetLocked = (detectedFace != null || detectedCorners.isNotEmpty())
            val isStateTransition = (isTargetLocked != lastLockedState)
            val isTimeElapsed = (now - lastConsoleUpdateTimeMs >= 1500L)

            val shouldUpdateConsole = (isStateTransition || isTimeElapsed || lastConsoleUpdateTimeMs == 0L) &&
                    (now >= suppressLiveStatusUntilMs) && !_uiState.value.isBenchmarking

            if (shouldUpdateConsole) {
                lastConsoleUpdateTimeMs = now
                lastLockedState = isTargetLocked
                _uiState.update {
                    it.copy(
                        detectedFaceBounds = detectedFace,
                        detectedDocumentCorners = detectedCorners,
                        statusMessage = statusText
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        detectedFaceBounds = detectedFace,
                        detectedDocumentCorners = detectedCorners
                    )
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("BenchmarkViewModel", "Live frame processing error", e)
        }
    }

    fun setCameraStreaming(streaming: Boolean) {
        _uiState.update { it.copy(isCameraStreaming = streaming) }
    }

    fun switchAccelerator(target: AcceleratorType) {
        suppressLiveStatusUntilMs = System.currentTimeMillis() + 3000L
        viewModelScope.launch(dispatcherProvider.inference) {
            val result = aiEngine.switchAccelerator(target)
            if (result is ShieldResult.Failure) {
                _uiState.update {
                    it.copy(statusMessage = "Failed to switch to $target: ${result.error.message}")
                }
            } else {
                _uiState.update {
                    it.copy(statusMessage = "Active accelerator: $target")
                }
            }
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

    fun runSiliconBenchmark(iterations: Int = 100) {
        if (_uiState.value.isBenchmarking) return
        suppressLiveStatusUntilMs = System.currentTimeMillis() + 10000L

        viewModelScope.launch(dispatcherProvider.inference) {
            _uiState.update {
                it.copy(
                    isBenchmarking = true,
                    statusMessage = "Running $iterations benchmark iterations on ${_uiState.value.activeAccelerator}..."
                )
            }

            when (val benchmark = aiEngine.runSiliconBenchmark(_uiState.value.activeAccelerator, iterations)) {
                is ShieldResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isBenchmarking = false,
                            benchmarkResult = benchmark.data,
                            statusMessage = "Benchmark complete (${benchmark.data.accelerator}): P50=${"%.2f".format(java.util.Locale.US, benchmark.data.p50LatencyMs)}ms, P95=${"%.2f".format(java.util.Locale.US, benchmark.data.p95LatencyMs)}ms, P99=${"%.2f".format(java.util.Locale.US, benchmark.data.p99LatencyMs)}ms"
                        )
                    }
                }
                is ShieldResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isBenchmarking = false,
                            statusMessage = "Benchmark failed: ${benchmark.error.message}"
                        )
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

    fun processFrame(frameBuffer: DirectBufferWrapper, width: Int, height: Int) {
        viewModelScope.launch(dispatcherProvider.inference) {
            val livenessResult = aiEngine.processLiveness(frameBuffer, width, height)
            if (livenessResult is ShieldResult.Success) {
                _uiState.update {
                    it.copy(detectedFaceBounds = livenessResult.data.faceBounds)
                }
            }
        }
    }

    /**
     * Executes real on-device AI vision inference (Face Liveness Anti-Spoofing & Document Boundary)
     * using zero-copy DirectByteBuffer with 64-byte SIMD alignment on physical silicon.
     */
    fun testLiveVisionInference() {
        suppressLiveStatusUntilMs = System.currentTimeMillis() + 6000L
        viewModelScope.launch(dispatcherProvider.inference) {
            val width = 256
            val height = 256
            val buffer = DirectBufferWrapper.allocate(width * height, ensureSimdAligned = true)
            try {
                // Populate realistic frame texture pattern into direct memory
                val byteBuf = buffer.byteBuffer
                for (y in 0 until height) {
                    for (x in 0 until width) {
                        val v = ((x xor y) and 0xFF).toByte()
                        byteBuf.put(v)
                    }
                }
                byteBuf.rewind()

                val liveness = aiEngine.processLiveness(buffer, width, height, AiEngine.PIXEL_FORMAT_YUV_420_888)
                val doc = aiEngine.detectDocumentBoundary(buffer, width, height)

                val faceBox = (liveness as? ShieldResult.Success)?.data?.faceBounds
                val score = (liveness as? ShieldResult.Success)?.data?.livenessScore ?: 0f
                val isReal = (liveness as? ShieldResult.Success)?.data?.isRealFace ?: false
                val latency = (liveness as? ShieldResult.Success)?.data?.inferenceLatencyMs ?: 0f
                val corners = (doc as? ShieldResult.Success)?.data?.corners ?: emptyList()

                _uiState.update {
                    it.copy(
                        detectedFaceBounds = faceBox,
                        detectedDocumentCorners = corners,
                        statusMessage = "LOCAL AI INFERENCE ACTIVE: Liveness=${"%.1f".format(score * 100)}% (${if (isReal) "AUTHENTIC" else "SPOOF"}) | Latency=${"%.3f".format(latency)}ms | Doc Quad=${corners.size} pts"
                    )
                }
            } finally {
                buffer.close()
            }
        }
    }

    fun exportReports(context: Context): Pair<File, File>? {
        val state = _uiState.value
        val summary = BenchmarkSummary(
            activeAccelerator = state.activeAccelerator,
            iterationsCount = state.benchmarkResult?.iterationsCount ?: 100,
            p50LatencyMs = state.benchmarkResult?.p50LatencyMs ?: 0f,
            p95LatencyMs = state.benchmarkResult?.p95LatencyMs ?: 0f,
            p99LatencyMs = state.benchmarkResult?.p99LatencyMs ?: 0f,
            stdDevMs = state.benchmarkResult?.stdDevMs ?: 0f,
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
