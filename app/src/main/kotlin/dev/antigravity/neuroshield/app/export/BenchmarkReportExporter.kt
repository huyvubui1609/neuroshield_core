package dev.antigravity.neuroshield.app.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.core.content.FileProvider
import dev.antigravity.neuroshield.core.ai.domain.BenchmarkSuiteResult
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Device identity, frame telemetry and security status that accompany a benchmark in a report.
 * The latency figures come from the [BenchmarkSuiteResult] passed alongside.
 */
data class BenchmarkSummary(
    val timestamp: Long = System.currentTimeMillis(),
    val deviceModel: String = "${Build.MANUFACTURER} ${Build.MODEL}",
    val socHardware: String = Build.HARDWARE,
    val androidVersion: String = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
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

    /** Logcat tag of [benchmarkLogLine]; tooling/benchmark/collect-benchmark.ps1 looks for it. */
    const val BENCHMARK_LOG_TAG = "NeuroShieldBench"

    /**
     * One benchmark as a single JSON line, with the device it ran on. The collector script turns these
     * lines into the files under docs/benchmarks and refuses the ones marked as coming from an emulator.
     */
    fun benchmarkLogLine(context: Context, result: BenchmarkSuiteResult): String {
        fun text(value: String) = "\"" + escapeJson(value) + "\""
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) "${Build.SOC_MANUFACTURER} ${Build.SOC_MODEL}" else Build.HARDWARE
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            (context.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus
        } else {
            -1
        }
        val isEmulator = Build.HARDWARE in setOf("ranchu", "goldfish") ||
            Build.FINGERPRINT.contains("generic") || Build.PRODUCT.startsWith("sdk")
        val latencies = result.iterations.map { it.latencyMs }
        return buildString {
            append("{\"schema\":\"neuroshield-bench/1\"")
            append(",\"manufacturer\":").append(text(Build.MANUFACTURER))
            append(",\"model\":").append(text(Build.MODEL))
            append(",\"soc\":").append(text(soc))
            append(",\"android\":").append(text(Build.VERSION.RELEASE))
            append(",\"sdk\":").append(Build.VERSION.SDK_INT)
            append(",\"emulator\":").append(isEmulator)
            append(",\"thermalStatus\":").append(thermal)
            append(",\"requested\":").append(text(result.status.requested.name))
            append(",\"accelerator\":").append(text(result.status.active.name))
            append(",\"initMs\":").append(ms(result.status.initMs))
            append(",\"failoverMs\":").append(result.status.failoverMs?.let(::ms))
            append(",\"firstRunMs\":").append(ms(result.firstRunMs))
            append(",\"warmUpRuns\":").append(result.warmUpCount)
            append(",\"iterations\":").append(result.iterationsCount)
            append(",\"p50Ms\":").append(ms(result.p50LatencyMs))
            append(",\"p95Ms\":").append(ms(result.p95LatencyMs))
            append(",\"p99Ms\":").append(ms(result.p99LatencyMs))
            append(",\"minMs\":").append(ms(latencies.minOrNull() ?: 0f))
            append(",\"maxMs\":").append(ms(latencies.maxOrNull() ?: 0f))
            append(",\"stdDevMs\":").append(ms(result.stdDevMs))
            append(",\"latenciesMs\":[").append(latencies.joinToString(",", transform = ::ms)).append("]}")
        }
    }

    fun generateJson(summary: BenchmarkSummary, suiteResult: BenchmarkSuiteResult? = null): String {
        val dateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        val isoDate = dateFormat.format(Date(summary.timestamp))

        val iterationsJson = suiteResult?.iterations?.joinToString(separator = ",\n        ") {
            "{\"iteration\": ${it.iteration}, \"latencyMs\": ${ms(it.latencyMs)}}"
        } ?: ""

        return buildString {
            append("{\n")
            append("  \"benchmarkReport\": {\n")
            append("    \"schemaVersion\": \"2.0.0\",\n")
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
            if (suiteResult != null) {
                append("    \"siliconPerformance\": {\n")
                append("      \"requestedAccelerator\": \"${suiteResult.status.requested.name}\",\n")
                append("      \"accelerator\": \"${suiteResult.status.active.name}\",\n")
                append("      \"initMs\": ${ms(suiteResult.status.initMs)},\n")
                append("      \"failoverMs\": ${suiteResult.status.failoverMs?.let(::ms)},\n")
                append("      \"firstRunMs\": ${ms(suiteResult.firstRunMs)},\n")
                append("      \"warmUpRuns\": ${suiteResult.warmUpCount},\n")
                append("      \"iterations\": ${suiteResult.iterationsCount},\n")
                append("      \"p50LatencyMs\": ${ms(suiteResult.p50LatencyMs)},\n")
                append("      \"p95LatencyMs\": ${ms(suiteResult.p95LatencyMs)},\n")
                append("      \"p99LatencyMs\": ${ms(suiteResult.p99LatencyMs)},\n")
                append("      \"stdDevMs\": ${ms(suiteResult.stdDevMs)}\n")
                append("    },\n")
            }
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
            if (suiteResult != null) {
                append("Requested Accelerator,${suiteResult.status.requested.name}\n")
                append("Accelerator,${suiteResult.status.active.name}\n")
                append("Init (ms),${ms(suiteResult.status.initMs)}\n")
                append("Failover (ms),${suiteResult.status.failoverMs?.let(::ms) ?: ""}\n")
                append("First Run (ms),${ms(suiteResult.firstRunMs)}\n")
                append("Warm-up Runs,${suiteResult.warmUpCount}\n")
                append("Iterations,${suiteResult.iterationsCount}\n")
                append("P50 Latency (ms),${ms(suiteResult.p50LatencyMs)}\n")
                append("P95 Latency (ms),${ms(suiteResult.p95LatencyMs)}\n")
                append("P99 Latency (ms),${ms(suiteResult.p99LatencyMs)}\n")
                append("Std Dev (ms),${ms(suiteResult.stdDevMs)}\n")
            }
            append("Average FPS,${"%.1f".format(Locale.US, summary.averageFps)}\n")
            append("Jank Rate (%),${"%.2f".format(Locale.US, summary.jankRatePercent)}\n")
            append("JVM Heap Velocity (MB/s),${"%.2f".format(Locale.US, summary.jvmHeapVelocityMbPerSec)}\n")
            append("Native Heap Velocity (MB/s),${"%.2f".format(Locale.US, summary.nativeHeapVelocityMbPerSec)}\n\n")

            append("Iteration,LatencyMs\n")
            suiteResult?.iterations?.forEach { iter ->
                append("${iter.iteration},${ms(iter.latencyMs)}\n")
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
                "NeuroShield Core benchmark report attached (JSON & CSV)."
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun ms(value: Float): String = "%.3f".format(Locale.US, value)

    private fun escapeJson(value: String): String {
        return value.replace("\\", "\\\\")
            .replace("\"", "\\\"")
            .replace("\b", "\\b")
            .replace("\n", "\\n")
            .replace("\r", "\\r")
            .replace("\t", "\\t")
    }
}
