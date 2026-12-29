package dev.antigravity.neuroshield.app.viewmodel

import dev.antigravity.neuroshield.core.ai.domain.AcceleratorStatus
import dev.antigravity.neuroshield.core.ai.domain.AiEngine
import dev.antigravity.neuroshield.core.ai.domain.BenchmarkSuiteResult
import dev.antigravity.neuroshield.core.ai.domain.BoundingBox
import dev.antigravity.neuroshield.core.ai.domain.DetectedFace
import dev.antigravity.neuroshield.core.ai.domain.FaceDetectionResult
import dev.antigravity.neuroshield.core.ai.domain.Frame
import dev.antigravity.neuroshield.core.common.domain.Accelerator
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
import java.nio.ByteBuffer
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

    private var gpuAvailable = true

    private val fakeAiEngine = object : AiEngine {
        override val activeAccelerator = MutableStateFlow<Accelerator?>(null)
        override suspend fun initialize(requested: Accelerator): ShieldResult<AcceleratorStatus> {
            val active = if (requested == Accelerator.GPU && !gpuAvailable) Accelerator.CPU else requested
            activeAccelerator.value = active
            return ShieldResult.Success(
                AcceleratorStatus(requested, active, initMs = 12f, failoverMs = if (active != requested) 40f else null)
            )
        }
        override suspend fun detectFaces(frame: Frame): ShieldResult<FaceDetectionResult> = ShieldResult.Success(
            FaceDetectionResult(
                faces = listOf(DetectedFace(BoundingBox(0.2f, 0.3f, 0.6f, 0.8f), 0.9f)),
                preprocessMs = 1f,
                inferenceMs = 2f,
                accelerator = Accelerator.CPU
            )
        )
        override suspend fun runSiliconBenchmark(
            accelerator: Accelerator,
            iterations: Int,
            warmUp: Int
        ): ShieldResult<BenchmarkSuiteResult> = ShieldResult.Success(
            BenchmarkSuiteResult(
                status = AcceleratorStatus(accelerator, accelerator, initMs = 12f, failoverMs = null),
                firstRunMs = 20f,
                warmUpCount = warmUp,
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
        assertEquals(Accelerator.CPU, viewModel.uiState.value.activeAccelerator)

        viewModel.switchAccelerator(Accelerator.GPU)
        advanceUntilIdle()

        assertEquals(Accelerator.GPU, viewModel.uiState.value.activeAccelerator)
        assertTrue(viewModel.uiState.value.statusMessage!!.startsWith("Model loaded on GPU"))
    }

    @Test
    fun `switchAccelerator shows the accelerator that took over after a failover`() = runTest(testDispatcher) {
        gpuAvailable = false
        val viewModel = BenchmarkPlaygroundViewModel(
            aiEngine = fakeAiEngine,
            securityShield = fakeSecurityShield,
            cryptoVault = fakeCryptoVault,
            telemetryWatchdog = fakeTelemetryWatchdog,
            dispatcherProvider = testDispatcherProvider
        )
        advanceUntilIdle()

        viewModel.switchAccelerator(Accelerator.GPU)
        advanceUntilIdle()

        assertEquals(Accelerator.GPU, viewModel.uiState.value.requestedAccelerator)
        assertEquals(Accelerator.CPU, viewModel.uiState.value.activeAccelerator)
        assertEquals("GPU could not load the model. Running on CPU after 40.0ms", viewModel.uiState.value.statusMessage)

        // The benchmark asks for the accelerator the user chose, so its result can show the failover.
        viewModel.runSiliconBenchmark(10)
        advanceUntilIdle()
        assertEquals(Accelerator.GPU, viewModel.uiState.value.benchmarkResult?.status?.requested)
    }

    @Test
    fun `onLiveCameraFrame mirrors the face box for the front camera only`() = runTest(testDispatcher) {
        val viewModel = BenchmarkPlaygroundViewModel(
            aiEngine = fakeAiEngine,
            securityShield = fakeSecurityShield,
            cryptoVault = fakeCryptoVault,
            telemetryWatchdog = fakeTelemetryWatchdog,
            dispatcherProvider = testDispatcherProvider
        )
        val frame = Frame.rgba(ByteBuffer.allocateDirect(4), width = 1, height = 1)

        viewModel.onLiveCameraFrame(frame, isFront = false)
        assertEquals(BoundingBox(0.2f, 0.3f, 0.6f, 0.8f), viewModel.uiState.value.detectedFaceBounds)

        viewModel.onLiveCameraFrame(frame, isFront = true)
        val mirrored = viewModel.uiState.value.detectedFaceBounds!!
        assertEquals(0.4f, mirrored.left, 1e-6f)
        assertEquals(0.8f, mirrored.right, 1e-6f)
        assertEquals(0.3f, mirrored.top, 1e-6f)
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
