package dev.antigravity.neuroshield.app.viewmodel

import dev.antigravity.neuroshield.core.ai.domain.AcceleratorType
import dev.antigravity.neuroshield.core.ai.domain.AiEngine
import dev.antigravity.neuroshield.core.ai.domain.BenchmarkSuiteResult
import dev.antigravity.neuroshield.core.ai.domain.BoundingBox
import dev.antigravity.neuroshield.core.ai.domain.DocumentBoundaryResult
import dev.antigravity.neuroshield.core.ai.domain.InferenceConfig
import dev.antigravity.neuroshield.core.ai.domain.LivenessDetectionResult
import dev.antigravity.neuroshield.core.common.buffer.DirectBufferWrapper
import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import dev.antigravity.neuroshield.core.security.domain.CryptoVault
import dev.antigravity.neuroshield.core.security.domain.EncryptedPayload
import dev.antigravity.neuroshield.core.security.domain.SecurityShield
import dev.antigravity.neuroshield.core.security.domain.TamperStatus
import dev.antigravity.neuroshield.core.telemetry.domain.ColdStartReport
import dev.antigravity.neuroshield.core.telemetry.domain.FrameMetricsReport
import dev.antigravity.neuroshield.core.telemetry.domain.FrameState
import dev.antigravity.neuroshield.core.telemetry.domain.MemoryAllocationSnapshot
import dev.antigravity.neuroshield.core.telemetry.domain.TelemetryEvent
import dev.antigravity.neuroshield.core.telemetry.domain.TelemetryWatchdog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import javax.crypto.Cipher

@OptIn(ExperimentalCoroutinesApi::class)
class BenchmarkPlaygroundViewModelUnitTest {

    private val testDispatcher = StandardTestDispatcher()
    private val testDispatcherProvider = DefaultDispatcherProvider(
        main = testDispatcher,
        io = testDispatcher,
        default = testDispatcher,
        inference = testDispatcher,
        security = testDispatcher
    )

    private val fakeAiEngine = object : AiEngine {
        override val activeAccelerator = MutableStateFlow(AcceleratorType.CPU_NEON)
        override suspend fun initialize(config: InferenceConfig): ShieldResult<Unit> = ShieldResult.Success(Unit)
        override suspend fun switchAccelerator(newAccelerator: AcceleratorType): ShieldResult<Unit> {
            activeAccelerator.value = newAccelerator
            return ShieldResult.Success(Unit)
        }
        override suspend fun processLiveness(
            frameBuffer: DirectBufferWrapper,
            width: Int,
            height: Int,
            pixelFormat: Int
        ): ShieldResult<LivenessDetectionResult> = ShieldResult.Success(
            LivenessDetectionResult(
                isRealFace = true,
                livenessScore = 0.99f,
                faceBounds = BoundingBox(0.2f, 0.2f, 0.8f, 0.8f),
                inferenceLatencyMs = 12.0f,
                acceleratorUsed = activeAccelerator.value
            )
        )
        override suspend fun detectDocumentBoundary(
            frameBuffer: DirectBufferWrapper,
            width: Int,
            height: Int
        ): ShieldResult<DocumentBoundaryResult> = ShieldResult.Success(
            DocumentBoundaryResult(
                isDetected = true,
                confidence = 0.95f,
                corners = emptyList(),
                inferenceLatencyMs = 10.0f,
                acceleratorUsed = activeAccelerator.value
            )
        )
        override suspend fun runSiliconBenchmark(
            accelerator: AcceleratorType,
            iterations: Int
        ): ShieldResult<BenchmarkSuiteResult> = ShieldResult.Success(
            BenchmarkSuiteResult(
                accelerator = accelerator,
                iterationsCount = iterations,
                p50LatencyMs = 9.5f,
                p95LatencyMs = 14.2f,
                p99LatencyMs = 18.0f,
                stdDevMs = 1.1f,
                iterations = emptyList()
            )
        )
        override fun release() {}
    }

    private val fakeSecurityShield = object : SecurityShield {
        override suspend fun performIntegrityAudit(): ShieldResult<TamperStatus> =
            ShieldResult.Success(TamperStatus.Clean)
        override fun isDeviceTampered(): Boolean = false
        override fun zeroizeBuffer(buffer: ByteArray) {
            buffer.fill(0)
        }
    }

    private val fakeCryptoVault = object : CryptoVault {
        override val isStrongBoxBacked: Boolean = true
        override suspend fun initializeKey(alias: String, requireBiometrics: Boolean): ShieldResult<Unit> =
            ShieldResult.Success(Unit)
        override suspend fun encryptData(
            alias: String,
            plainBytes: ByteArray,
            authenticatedCipher: Cipher?
        ): ShieldResult<EncryptedPayload> =
            ShieldResult.Success(EncryptedPayload(ByteArray(16), ByteArray(12)))
        override suspend fun decryptData(
            alias: String,
            payload: EncryptedPayload,
            authenticatedCipher: Cipher?
        ): ShieldResult<ByteArray> = ShieldResult.Success(ByteArray(16))
        override fun getBiometricCipher(alias: String, mode: Int): ShieldResult<Cipher> =
            throw UnsupportedOperationException()
    }

    private val fakeTelemetryEvents = MutableSharedFlow<TelemetryEvent>()
    private val fakeMemorySnapshot = MutableStateFlow<MemoryAllocationSnapshot?>(null)
    private val fakeFrameReport = MutableStateFlow<FrameMetricsReport?>(null)

    private val fakeTelemetryWatchdog = object : TelemetryWatchdog {
        override val telemetryEvents: SharedFlow<TelemetryEvent> = fakeTelemetryEvents
        override val latestMemorySnapshot: StateFlow<MemoryAllocationSnapshot?> = fakeMemorySnapshot
        override val latestFrameReport: StateFlow<FrameMetricsReport?> = fakeFrameReport
        override fun startWindowFrameTracking(activity: android.app.Activity): ShieldResult<Unit> =
            ShieldResult.Success(Unit)
        override fun stopWindowFrameTracking(activity: android.app.Activity): ShieldResult<Unit> =
            ShieldResult.Success(Unit)
        override suspend fun sampleCurrentMemory(): MemoryAllocationSnapshot =
            MemoryAllocationSnapshot()
        override fun recordColdStartMetrics(report: ColdStartReport) {}
        override fun release() {}
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `switchAccelerator successfully updates active accelerator state`() = runTest(testDispatcher) {
        val viewModel = BenchmarkPlaygroundViewModel(
            aiEngine = fakeAiEngine,
            securityShield = fakeSecurityShield,
            cryptoVault = fakeCryptoVault,
            telemetryWatchdog = fakeTelemetryWatchdog,
            dispatcherProvider = testDispatcherProvider
        )

        advanceUntilIdle()
        assertEquals(AcceleratorType.CPU_NEON, viewModel.uiState.value.activeAccelerator)

        viewModel.switchAccelerator(AcceleratorType.NPU_NNAPI)
        advanceUntilIdle()

        assertEquals(AcceleratorType.NPU_NNAPI, viewModel.uiState.value.activeAccelerator)
    }

    @Test
    fun `runSiliconBenchmark executes benchmark and updates latency percentiles`() = runTest(testDispatcher) {
        val viewModel = BenchmarkPlaygroundViewModel(
            aiEngine = fakeAiEngine,
            securityShield = fakeSecurityShield,
            cryptoVault = fakeCryptoVault,
            telemetryWatchdog = fakeTelemetryWatchdog,
            dispatcherProvider = testDispatcherProvider
        )

        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isBenchmarking)

        viewModel.runSiliconBenchmark(100)
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isBenchmarking)
        assertNotNull(viewModel.uiState.value.benchmarkResult)
        assertEquals(9.5f, viewModel.uiState.value.benchmarkResult?.p50LatencyMs)
        assertEquals(14.2f, viewModel.uiState.value.benchmarkResult?.p95LatencyMs)
        assertEquals(18.0f, viewModel.uiState.value.benchmarkResult?.p99LatencyMs)
    }

    @Test
    fun `onFrameMetricsReceived computes jank rate and frame duration`() = runTest(testDispatcher) {
        val viewModel = BenchmarkPlaygroundViewModel(
            aiEngine = fakeAiEngine,
            securityShield = fakeSecurityShield,
            cryptoVault = fakeCryptoVault,
            telemetryWatchdog = fakeTelemetryWatchdog,
            dispatcherProvider = testDispatcherProvider
        )

        val normalReport = FrameMetricsReport(
            frameState = FrameState.Normal(16_000_000L),
            uiDurationMs = 5.0f,
            gpuDurationMs = 8.0f,
            totalDurationMs = 15.0f,
            isJank = false
        )
        viewModel.onFrameMetricsReceived(normalReport)

        val jankReport = FrameMetricsReport(
            frameState = FrameState.Janky(25_000_000L, 16_666_666L),
            uiDurationMs = 12.0f,
            gpuDurationMs = 13.0f,
            totalDurationMs = 25.0f,
            isJank = true
        )
        viewModel.onFrameMetricsReceived(jankReport)

        val state = viewModel.uiState.value
        assertEquals(50.0f, state.jankRatePercent, 0.1f)
        assertEquals(25.0f, state.latestFrameReport?.totalDurationMs)
    }

    @Test
    fun `streaming latestFrameReport updates averageFps and frame metrics dynamically`() = runTest(testDispatcher) {
        val viewModel = BenchmarkPlaygroundViewModel(
            aiEngine = fakeAiEngine,
            securityShield = fakeSecurityShield,
            cryptoVault = fakeCryptoVault,
            telemetryWatchdog = fakeTelemetryWatchdog,
            dispatcherProvider = testDispatcherProvider
        )

        // 120Hz frame (8.33ms)
        fakeFrameReport.value = FrameMetricsReport(
            frameState = FrameState.Normal(8_333_333L),
            uiDurationMs = 3.0f,
            gpuDurationMs = 5.3f,
            totalDurationMs = 8.33f,
            isJank = false
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNotNull(state.latestFrameReport)
        assertEquals(8.33f, state.latestFrameReport?.totalDurationMs)
        assertTrue("Expected > 100 FPS for 8.33ms frames, got ${state.averageFps}", state.averageFps > 100f)
    }
}
