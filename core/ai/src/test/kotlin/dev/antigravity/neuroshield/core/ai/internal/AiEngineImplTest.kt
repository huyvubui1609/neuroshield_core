package dev.antigravity.neuroshield.core.ai.internal

import dev.antigravity.neuroshield.core.ai.domain.AiEngine
import dev.antigravity.neuroshield.core.ai.domain.Frame
import dev.antigravity.neuroshield.core.common.domain.Accelerator
import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import java.nio.ByteBuffer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AiEngineImplTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val tolerance = 1e-4f

    private fun engine(backend: FakeBackend): AiEngine = AiEngine.create(
        backend,
        DefaultDispatcherProvider(dispatcher, dispatcher, dispatcher, dispatcher, dispatcher)
    )

    /** A wide 2:1 frame, so the centred box of the fake model maps to y 0.0..1.0 of the frame. */
    private fun frame() = Frame.rgba(ByteBuffer.allocateDirect(8), width = 2, height = 1)

    @Test
    fun detectFacesFailsBeforeAModelIsLoaded() = scope.runTest {
        val engine = engine(FakeBackend())

        assertIs<ShieldError.AiError.InferenceExecutionFailed>((engine.detectFaces(frame()) as ShieldResult.Failure).error)
        assertNull(engine.activeAccelerator.value)
    }

    @Test
    fun detectFacesReturnsBoxesInFrameCoordinatesAndTheAcceleratorThatRan() = scope.runTest {
        val engine = engine(FakeBackend())
        engine.initialize(Accelerator.GPU)

        val result = (engine.detectFaces(frame()) as ShieldResult.Success).data

        assertEquals(Accelerator.GPU, result.accelerator)
        assertEquals(2f, result.inferenceMs, tolerance)
        val face = result.faces.single()
        assertEquals(0.952574f, face.score, tolerance)
        assertEquals(0.25f, face.bounds.left, tolerance)
        assertEquals(0.75f, face.bounds.right, tolerance)
        // The 2:1 frame occupies input rows 0.25..0.75, exactly the height of the box.
        assertEquals(0f, face.bounds.top, tolerance)
        assertEquals(1f, face.bounds.bottom, tolerance)
    }

    @Test
    fun initializeReportsTheCpuWhenTheRequestedAcceleratorCannotLoad() = scope.runTest {
        val engine = engine(FakeBackend(unavailable = setOf(Accelerator.GPU)))

        val status = (engine.initialize(Accelerator.GPU) as ShieldResult.Success).data

        assertEquals(Accelerator.GPU, status.requested)
        assertEquals(Accelerator.CPU, status.active)
        assertTrue(status.failoverMs != null)
        assertEquals(Accelerator.CPU, engine.activeAccelerator.value)
    }

    @Test
    fun initializeFailsWhenNothingLoads() = scope.runTest {
        val engine = engine(FakeBackend(unavailable = setOf(Accelerator.CPU)))

        assertTrue(engine.initialize().isFailure())
        assertNull(engine.activeAccelerator.value)
    }

    @Test
    fun initializeRejectsAModelWithOtherOutputsAndClosesIt() = scope.runTest {
        val backend = FakeBackend(outputSizes = listOf(1000))
        val engine = engine(backend)

        assertIs<ShieldError.AiError.ModelLoadFailed>((engine.initialize() as ShieldResult.Failure).error)
        assertTrue(backend.sessions.single().closed)
        assertNull(engine.activeAccelerator.value)
    }

    @Test
    fun reinitializingClosesThePreviousSession() = scope.runTest {
        val backend = FakeBackend()
        val engine = engine(backend)

        engine.initialize(Accelerator.GPU)
        engine.initialize(Accelerator.CPU)

        assertTrue(backend.sessions[0].closed)
        assertEquals(Accelerator.CPU, engine.activeAccelerator.value)
    }

    @Test
    fun aGpuFailureDuringAFrameReloadsOnTheCpuAndRetries() = scope.runTest {
        val backend = FakeBackend(failingRuns = setOf(Accelerator.GPU))
        val engine = engine(backend)
        engine.initialize(Accelerator.GPU)

        val result = (engine.detectFaces(frame()) as ShieldResult.Success).data

        assertEquals(Accelerator.CPU, result.accelerator)
        assertEquals(1, result.faces.size)
        assertEquals(Accelerator.CPU, engine.activeAccelerator.value)
        assertTrue(backend.sessions[0].closed)
    }

    @Test
    fun aCpuFailureDuringAFrameIsReported() = scope.runTest {
        val engine = engine(FakeBackend(failingRuns = setOf(Accelerator.CPU)))
        engine.initialize(Accelerator.CPU)

        assertIs<ShieldError.AiError.InferenceExecutionFailed>((engine.detectFaces(frame()) as ShieldResult.Failure).error)
    }

    @Test
    fun benchmarkTimesOnlyTheRunsAfterWarmUp() = scope.runTest {
        val backend = FakeBackend(runNs = 1_000_000) // run n takes n ms
        val engine = engine(backend)

        val result = (engine.runSiliconBenchmark(Accelerator.CPU, iterations = 100, warmUp = 10) as ShieldResult.Success).data

        assertEquals(110, backend.sessions.single().runs)
        assertEquals(Accelerator.CPU, result.status.active)
        assertEquals(1f, result.firstRunMs, tolerance)
        assertEquals(10, result.warmUpCount)
        assertEquals(100, result.iterationsCount)
        // Timed runs take 11..110 ms.
        assertEquals(11f, result.iterations.first().latencyMs, tolerance)
        assertEquals(60f, result.p50LatencyMs, tolerance)
        assertEquals(105f, result.p95LatencyMs, tolerance)
        assertEquals(109f, result.p99LatencyMs, tolerance)
        assertEquals(28.866f, result.stdDevMs, 1e-2f)
    }

    @Test
    fun benchmarkReportsTheAcceleratorThatRanAfterAFailover() = scope.runTest {
        val engine = engine(FakeBackend(unavailable = setOf(Accelerator.GPU)))

        val result = (engine.runSiliconBenchmark(Accelerator.GPU, iterations = 5, warmUp = 0) as ShieldResult.Success).data

        assertEquals(Accelerator.GPU, result.status.requested)
        assertEquals(Accelerator.CPU, result.status.active)
        assertTrue(result.status.failoverMs != null)
    }

    @Test
    fun benchmarkRejectsInvalidCountsAndReportsRunFailures() = scope.runTest {
        assertTrue(engine(FakeBackend()).runSiliconBenchmark(Accelerator.CPU, iterations = 0).isFailure())
        assertTrue(engine(FakeBackend()).runSiliconBenchmark(Accelerator.CPU, warmUp = -1).isFailure())
        assertTrue(engine(FakeBackend(unavailable = setOf(Accelerator.CPU))).runSiliconBenchmark(Accelerator.CPU).isFailure())
        assertTrue(engine(FakeBackend(failingRuns = setOf(Accelerator.CPU))).runSiliconBenchmark(Accelerator.CPU).isFailure())
    }

    @Test
    fun releaseClosesTheSessionAndLaterFramesFail() = scope.runTest {
        val backend = FakeBackend()
        val engine = engine(backend)
        engine.initialize()

        engine.release()

        assertTrue(backend.sessions.single().closed)
        assertNull(engine.activeAccelerator.value)
        assertTrue(engine.detectFaces(frame()).isFailure())
    }

    @Test
    fun percentileIsNearestRank() {
        val sorted = floatArrayOf(1f, 2f, 3f, 4f)

        assertEquals(2f, percentile(sorted, 0.50))
        assertEquals(4f, percentile(sorted, 0.95))
        assertEquals(1f, percentile(sorted, 0.0))
        assertEquals(7f, percentile(floatArrayOf(7f), 0.99))
    }
}
