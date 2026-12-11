package dev.antigravity.neuroshield.core.ai.domain

import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class BenchmarkSuiteTest {

    private lateinit var aiEngine: AiEngine

    @BeforeTest
    fun setUp() {
        aiEngine = AiEngine.create(
            context = null,
            dispatcherProvider = DefaultDispatcherProvider()
        )
    }

    @AfterTest
    fun tearDown() {
        aiEngine.release()
    }

    @Test
    fun benchmarkSuiteRuns100IterationsAndCalculatesStatsCorrectly() = runTest {
        val result = aiEngine.runSiliconBenchmark(
            accelerator = AcceleratorType.CPU_NEON,
            iterations = 100
        )

        assertTrue(result.isSuccess())
        val suite = (result as ShieldResult.Success).data
        assertEquals(AcceleratorType.CPU_NEON, suite.accelerator)
        assertEquals(100, suite.iterationsCount)
        assertEquals(100, suite.iterations.size)

        // Latency percentiles hierarchy verification: P50 <= P95 <= P99
        assertTrue(suite.p50LatencyMs > 0.0f, "P50 must be positive: ${suite.p50LatencyMs}")
        assertTrue(
            suite.p95LatencyMs >= suite.p50LatencyMs,
            "P95 (${suite.p95LatencyMs}) must be >= P50 (${suite.p50LatencyMs})"
        )
        assertTrue(
            suite.p99LatencyMs >= suite.p95LatencyMs,
            "P99 (${suite.p99LatencyMs}) must be >= P95 (${suite.p95LatencyMs})"
        )

        // Standard deviation must be non-negative
        assertTrue(suite.stdDevMs >= 0.0f, "StdDev must be non-negative: ${suite.stdDevMs}")
    }

    @Test
    fun benchmarkRejectsNonPositiveIterations() = runTest {
        val zeroResult = aiEngine.runSiliconBenchmark(
            accelerator = AcceleratorType.CPU_NEON,
            iterations = 0
        )
        assertTrue(zeroResult.isFailure())

        val negativeResult = aiEngine.runSiliconBenchmark(
            accelerator = AcceleratorType.CPU_NEON,
            iterations = -10
        )
        assertTrue(negativeResult.isFailure())
    }

    @Test
    fun benchmarkSupportsArbitraryIterationCounts() = runTest {
        val result = aiEngine.runSiliconBenchmark(
            accelerator = AcceleratorType.CPU_NEON,
            iterations = 25
        )

        assertTrue(result.isSuccess())
        val suite = (result as ShieldResult.Success).data
        assertEquals(25, suite.iterationsCount)
        assertEquals(25, suite.iterations.size)
        assertTrue(suite.p95LatencyMs >= suite.p50LatencyMs)
    }
}
