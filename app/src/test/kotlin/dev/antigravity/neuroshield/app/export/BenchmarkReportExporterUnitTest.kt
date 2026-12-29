package dev.antigravity.neuroshield.app.export

import dev.antigravity.neuroshield.core.ai.domain.AcceleratorStatus
import dev.antigravity.neuroshield.core.ai.domain.BenchmarkIteration
import dev.antigravity.neuroshield.core.ai.domain.BenchmarkSuiteResult
import dev.antigravity.neuroshield.core.common.domain.Accelerator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BenchmarkReportExporterUnitTest {

    @Test
    fun `generateJson produces valid schema with metrics and iterations`() {
        val summary = BenchmarkSummary(
            timestamp = 1700000000000L,
            deviceModel = "Pixel 8 Pro",
            socHardware = "Tensor G3",
            androidVersion = "Android 14 (API 34)",
            jankRatePercent = 0.5f,
            averageFps = 59.8f,
            jvmHeapVelocityMbPerSec = 2.1f,
            nativeHeapVelocityMbPerSec = 0.8f,
            securityIntegrityStatus = "CLEAN",
            isStrongBoxBacked = true
        )

        val suiteResult = BenchmarkSuiteResult(
            status = AcceleratorStatus(Accelerator.GPU, Accelerator.CPU, initMs = 31.5f, failoverMs = 120.25f),
            firstRunMs = 9.0f,
            warmUpCount = 10,
            iterationsCount = 3,
            p50LatencyMs = 8.25f,
            p95LatencyMs = 12.10f,
            p99LatencyMs = 14.50f,
            stdDevMs = 1.20f,
            iterations = listOf(
                BenchmarkIteration(1, 8.1f),
                BenchmarkIteration(2, 8.3f),
                BenchmarkIteration(3, 14.5f)
            )
        )

        val json = BenchmarkReportExporter.generateJson(summary, suiteResult)

        assertTrue(json.contains("\"schemaVersion\": \"2.0.0\""))
        assertTrue(json.contains("\"model\": \"Pixel 8 Pro\""))
        assertTrue(json.contains("\"soc\": \"Tensor G3\""))
        assertTrue(json.contains("\"requestedAccelerator\": \"GPU\""))
        assertTrue(json.contains("\"accelerator\": \"CPU\""))
        assertTrue(json.contains("\"initMs\": 31.500"))
        assertTrue(json.contains("\"failoverMs\": 120.250"))
        assertTrue(json.contains("\"firstRunMs\": 9.000"))
        assertTrue(json.contains("\"warmUpRuns\": 10"))
        assertTrue(json.contains("\"strongBoxBacked\": true"))
        assertTrue(json.contains("\"integrityStatus\": \"CLEAN\""))
        assertTrue(json.contains("\"p50LatencyMs\": 8.250"))
        assertTrue(json.contains("\"iteration\": 1"))
        assertTrue(json.contains("\"iteration\": 2"))
        assertTrue(json.contains("\"iteration\": 3"))
    }

    @Test
    fun `generateCsv produces correct header rows and iteration records`() {
        val summary = BenchmarkSummary(
            timestamp = 1700000000000L,
            deviceModel = "Galaxy S24",
            socHardware = "Snapdragon 8 Gen 3",
            androidVersion = "Android 14 (API 34)",
            jankRatePercent = 1.0f,
            averageFps = 60.0f,
            jvmHeapVelocityMbPerSec = 1.5f,
            nativeHeapVelocityMbPerSec = 0.5f,
            securityIntegrityStatus = "CLEAN",
            isStrongBoxBacked = false
        )

        val suiteResult = BenchmarkSuiteResult(
            status = AcceleratorStatus(Accelerator.GPU, Accelerator.GPU, initMs = 250f, failoverMs = null),
            firstRunMs = 40f,
            warmUpCount = 10,
            iterationsCount = 2,
            p50LatencyMs = 11.0f,
            p95LatencyMs = 15.0f,
            p99LatencyMs = 16.0f,
            stdDevMs = 0.5f,
            iterations = listOf(
                BenchmarkIteration(1, 10.8f),
                BenchmarkIteration(2, 11.2f)
            )
        )

        val csv = BenchmarkReportExporter.generateCsv(summary, suiteResult)

        assertTrue(csv.contains("NeuroShield Core Benchmark Report"))
        assertTrue(csv.contains("Device Model,\"Galaxy S24\""))
        assertTrue(csv.contains("Requested Accelerator,GPU\n"))
        assertTrue(csv.contains("\nAccelerator,GPU\n"))
        assertTrue(csv.contains("Init (ms),250.000"))
        assertTrue(csv.contains("Failover (ms),\n"))
        assertTrue(csv.contains("StrongBox HSM,false"))
        assertTrue(csv.contains("Iteration,LatencyMs"))
        assertTrue(csv.contains("1,10.800"))
        assertTrue(csv.contains("2,11.200"))
    }

    @Test
    fun `reports without a benchmark omit the performance block and write a null failover as JSON null`() {
        val summary = BenchmarkSummary(
            timestamp = 1700000000000L,
            deviceModel = "Pixel 8 Pro",
            socHardware = "Tensor G3",
            androidVersion = "Android 14 (API 34)"
        )

        assertTrue(!BenchmarkReportExporter.generateJson(summary).contains("siliconPerformance"))
        assertTrue(!BenchmarkReportExporter.generateCsv(summary).contains("P50 Latency"))

        val noFailover = BenchmarkSuiteResult(
            status = AcceleratorStatus(Accelerator.CPU, Accelerator.CPU, initMs = 5f, failoverMs = null),
            firstRunMs = 3f,
            warmUpCount = 10,
            iterationsCount = 1,
            p50LatencyMs = 2f,
            p95LatencyMs = 2f,
            p99LatencyMs = 2f,
            stdDevMs = 0f,
            iterations = listOf(BenchmarkIteration(1, 2f))
        )
        assertTrue(BenchmarkReportExporter.generateJson(summary, noFailover).contains("\"failoverMs\": null"))
    }
}