package dev.antigravity.neuroshield.app

import android.content.Context
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import dev.antigravity.neuroshield.app.export.BenchmarkReportExporter
import dev.antigravity.neuroshield.core.ai.domain.AiEngine
import dev.antigravity.neuroshield.core.ai.litert.LiteRtBackend
import dev.antigravity.neuroshield.core.common.domain.Accelerator
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Times the model on each accelerator: 10 warm-up runs, then 100 timed ones. Each result goes to
 * logcat as one JSON line, where tooling/benchmark/collect-benchmark.ps1 picks it up. Results from an
 * emulator are marked and the collector refuses them.
 */
@RunWith(AndroidJUnit4::class)
class InferenceBenchmarkDeviceTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun benchmarkEachAccelerator() {
        val engine = AiEngine.create(LiteRtBackend.create(context))
        try {
            // CPU first, so each accelerator's init is the first load of that accelerator in the process.
            for (accelerator in listOf(Accelerator.CPU, Accelerator.GPU)) {
                val result = runBlocking { engine.runSiliconBenchmark(accelerator, iterations = 100, warmUp = 10) }
                assertTrue("benchmark on $accelerator failed: $result", result is ShieldResult.Success)
                val data = (result as ShieldResult.Success).data

                Log.i(BenchmarkReportExporter.BENCHMARK_LOG_TAG, BenchmarkReportExporter.benchmarkLogLine(context, data))

                assertEquals(accelerator, data.status.requested)
                assertEquals(100, data.iterations.size)
                assertTrue(data.p50LatencyMs > 0f && data.p50LatencyMs <= data.p95LatencyMs)
                if (data.status.active != accelerator) assertTrue(data.status.failoverMs != null)
            }
        } finally {
            engine.release()
        }
    }
}
