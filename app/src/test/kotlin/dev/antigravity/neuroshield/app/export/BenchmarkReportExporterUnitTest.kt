package dev.antigravity.neuroshield.app.export

import dev.antigravity.neuroshield.core.ai.domain.AcceleratorType
import dev.antigravity.neuroshield.core.ai.domain.BenchmarkIteration
import dev.antigravity.neuroshield.core.ai.domain.BenchmarkSuiteResult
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
            activeAccelerator = AcceleratorType.NPU_NNAPI,
            iterationsCount = 3,
            p50LatencyMs = 8.25f,
            p95LatencyMs = 12.10f,
            p99LatencyMs = 14.50f,
            stdDevMs = 1.20f,
            jankRatePercent = 0.5f,
            averageFps = 59.8f,
            jvmHeapVelocityMbPerSec = 2.1f,
            nativeHeapVelocityMbPerSec = 0.8f,
            securityIntegrityStatus = "CLEAN",
            isStrongBoxBacked = true
        )

        val suiteResult = BenchmarkSuiteResult(
            accelerator = AcceleratorType.NPU_NNAPI,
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

        assertTrue(json.contains("\"schemaVersion\": \"1.0.0\""))
        assertTrue(json.contains("\"model\": \"Pixel 8 Pro\""))
        assertTrue(json.contains("\"soc\": \"Tensor G3\""))
        assertTrue(json.contains("\"accelerator\": \"NPU_NNAPI\""))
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
            activeAccelerator = AcceleratorType.GPU_VULKAN,
            iterationsCount = 2,
            p50LatencyMs = 11.0f,
            p95LatencyMs = 15.0f,
            p99LatencyMs = 16.0f,
            stdDevMs = 0.5f,
            jankRatePercent = 1.0f,
            averageFps = 60.0f,
            jvmHeapVelocityMbPerSec = 1.5f,
            nativeHeapVelocityMbPerSec = 0.5f,
            securityIntegrityStatus = "CLEAN",
            isStrongBoxBacked = false
        )

        val suiteResult = BenchmarkSuiteResult(
            accelerator = AcceleratorType.GPU_VULKAN,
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
        assertTrue(csv.contains("Accelerator,GPU_VULKAN"))
        assertTrue(csv.contains("StrongBox HSM,false"))
        assertTrue(csv.contains("Iteration,LatencyMs"))
        assertTrue(csv.contains("1,10.800"))
        assertTrue(csv.contains("2,11.200"))
    }
}
