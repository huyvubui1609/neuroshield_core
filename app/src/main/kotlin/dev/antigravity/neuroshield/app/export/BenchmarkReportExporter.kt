package dev.antigravity.neuroshield.app.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import dev.antigravity.neuroshield.core.ai.domain.AcceleratorType
import dev.antigravity.neuroshield.core.ai.domain.BenchmarkSuiteResult
import dev.antigravity.neuroshield.core.security.domain.TamperStatus
import dev.antigravity.neuroshield.core.telemetry.domain.AllocationMetrics
import dev.antigravity.neuroshield.core.telemetry.domain.FrameMetricsReport
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Benchmark telemetry report model encapsulating hardware identity, silicon performance,
 * memory velocity, frame jank rates, and tamper security status.
 */
data class BenchmarkSummary(
    val timestamp: Long = System.currentTimeMillis(),
    val deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}",
    val socHardware: String = Build.HARDWARE,
    val androidVersion: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
    val activeAccelerator: AcceleratorType = AcceleratorType.CPU_NEON,
    val iterationsCount: Int = 100,
    val p50LatencyMs: Float = 0f,
    val p95LatencyMs: Float = 0f,
    val p99LatencyMs: Float = 0f,
    val stdDevMs: Float = 0f,
    val jankRatePercent: Float = 0f,
    val averageFps: Float = 0f,
    val jvmHeapVelocityMbPerSec: Float = 0f,
    val nativeHeapVelocityMbPerSec: Float = 0f,
    val securityIntegrityStatus: String = "CLEAN",
    val isStrongBoxBacked: Boolean = false
)

/**
 * Zero-dependency exporter generating standardized JSON and CSV benchmark reports
 * and preparing Android Share Sheet intents.
 */
object BenchmarkReportExporter {

    private const val REPORTS_DIR = "neuroshield_reports"
    private const val FILE_PROVIDER_SUFFIX = ".fileprovider"

    fun generateJson(summary: BenchmarkSummary, suiteResult: BenchmarkSuiteResult? = null): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        val isoDate = dateFormat.format(Date(summary.timestamp))

        val iterationsJson = suiteResult?.iterations?.joinToString(separator = ",\n        ") {
            "{\"iteration\": ${it.iteration}, \"latencyMs\": ${"%.3f".format(Locale.US, it.latencyMs)}}"
        } ?: ""

        return buildString {
            append("{\n")
            append("  \"benchmarkReport\": {\n")
            append("    \"schemaVersion\": \"1.0.0\",\n")
            append("    \"timestamp\": \"$isoDate\",\n")
            append("    \"device\": {\n")
            append("      \"model\": \"${escapeJson(summary.deviceModel)}\",\n")
            append("      \"soc\": \"${escapeJson(summary.socHardware)}\",\n")
            append("      \"os\": \"${escapeJson(summary.androidVersion)}\"\n")
            append("    },\n")
            append("    \"hardwareSecurity\": {\n")
            append("      \"strongBoxBacked\": ${summary.isStrongBoxBacked},\n")
            append("      \"integrityStatus\": \"${escapeJson(summary.securityIntegrityStatus)}\"\n")
            append("    },\n")
            append("    \"siliconPerformance\": {\n")
            append("      \"accelerator\": \"${summary.activeAccelerator.name}\",\n")
            append("      \"iterations\": ${summary.iterationsCount},\n")
            append("      \"p50LatencyMs\": ${"%.3f".format(Locale.US, summary.p50LatencyMs)},\n")
            append("      \"p95LatencyMs\": ${"%.3f".format(Locale.US, summary.p95LatencyMs)},\n")
            append("      \"p99LatencyMs\": ${"%.3f".format(Locale.US, summary.p99LatencyMs)},\n")
            append("      \"stdDevMs\": ${"%.3f".format(Locale.US, summary.stdDevMs)}\n")
            append("    },\n")
            append("    \"runtimeTelemetry\": {\n")
            append("      \"averageFps\": ${"%.1f".format(Locale.US, summary.averageFps)},\n")
            append("      \"jankRatePercent\": ${"%.2f".format(Locale.US, summary.jankRatePercent)},\n")
            append("      \"jvmHeapVelocityMbPerSec\": ${"%.2f".format(Locale.US, summary.jvmHeapVelocityMbPerSec)},\n")
            append("      \"nativeHeapVelocityMbPerSec\": ${"%.2f".format(Locale.US, summary.nativeHeapVelocityMbPerSec)}\n")
            append("    },\n")
            append("    \"iterations\": [\n")
            if (iterationsJson.isNotEmpty()) {
                append("        $iterationsJson\n")
            }
            append("    ]\n")
            append("  }\n")
            append("}")
        }
    }

    fun generateCsv(summary: BenchmarkSummary, suiteResult: BenchmarkSuiteResult? = null): String {
        return buildString {
            append("NeuroShield Core Benchmark Report\n")
            append("Timestamp,${summary.timestamp}\n")
            append("Device Model,\"${summary.deviceModel}\"\n")
            append("SoC Hardware,\"${summary.socHardware}\"\n")
            append("OS Version,\"${summary.androidVersion}\"\n")
            append("Security Integrity,${summary.securityIntegrityStatus}\n")
            append("StrongBox HSM,${summary.isStrongBoxBacked}\n")
            append("Accelerator,${summary.activeAccelerator.name}\n")
            append("Iterations,${summary.iterationsCount}\n")
            append("P50 Latency (ms),${"%.3f".format(Locale.US, summary.p50LatencyMs)}\n")
            append("P95 Latency (ms),${"%.3f".format(Locale.US, summary.p95LatencyMs)}\n")
            append("P99 Latency (ms),${"%.3f".format(Locale.US, summary.p99LatencyMs)}\n")
            append("Std Dev (ms),${"%.3f".format(Locale.US, summary.stdDevMs)}\n")
            append("Average FPS,${"%.1f".format(Locale.US, summary.averageFps)}\n")
            append("Jank Rate (%),${"%.2f".format(Locale.US, summary.jankRatePercent)}\n")
            append("JVM Heap Velocity (MB/s),${"%.2f".format(Locale.US, summary.jvmHeapVelocityMbPerSec)}\n")
            append("Native Heap Velocity (MB/s),${"%.2f".format(Locale.US, summary.nativeHeapVelocityMbPerSec)}\n\n")

            append("Iteration,LatencyMs\n")
            suiteResult?.iterations?.forEach { iter ->
                append("${iter.iteration},${"%.3f".format(Locale.US, iter.latencyMs)}\n")
            }
        }
    }

    fun saveReportsToCache(
        context: Context,
        summary: BenchmarkSummary,
        suiteResult: BenchmarkSuiteResult? = null
    ): Pair<File, File> {
        val reportsDir = File(context.cacheDir, REPORTS_DIR).apply {
            if (!exists()) mkdirs()
        }

        val baseFilename = "neuroshield_benchmark_${summary.timestamp}"
        val jsonFile = File(reportsDir, "$baseFilename.json")
        val csvFile = File(reportsDir, "$baseFilename.csv")

        jsonFile.writeText(generateJson(summary, suiteResult))
        csvFile.writeText(generateCsv(summary, suiteResult))

        return Pair(jsonFile, csvFile)
    }

    fun createShareIntent(context: Context, jsonFile: File, csvFile: File): Intent {
        val authority = "${context.packageName}$FILE_PROVIDER_SUFFIX"
        val jsonUri: Uri = FileProvider.getUriForFile(context, authority, jsonFile)
        val csvUri: Uri = FileProvider.getUriForFile(context, authority, csvFile)

        val uris = arrayListOf(jsonUri, csvUri)

        return Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            putExtra(Intent.EXTRA_SUBJECT, "NeuroShield Core Benchmark Report - ${Build.MODEL}")
            putExtra(
                Intent.EXTRA_TEXT,
                "NeuroShield Core silicon benchmark report attached (JSON & CSV)."
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun escapeJson(value: String): String {
        return value.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\b", "\\b")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
    }
}
