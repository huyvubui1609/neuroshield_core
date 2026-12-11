package dev.antigravity.neuroshield.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.neuroshield.app.theme.BackgroundCarbon
import dev.antigravity.neuroshield.app.theme.OutlineBorder
import dev.antigravity.neuroshield.app.theme.SurfaceDark
import dev.antigravity.neuroshield.app.theme.TextMuted
import dev.antigravity.neuroshield.app.theme.TextPrimary
import dev.antigravity.neuroshield.app.viewmodel.BenchmarkPlaygroundViewModel
import java.io.File
import kotlinx.coroutines.launch

/**
 * Main Benchmark Studio Playground Screen conforming to High-Integrity Cyber / FinTech HUD specs.
 */
@Composable
fun BenchmarkPlaygroundScreen(
    viewModel: BenchmarkPlaygroundViewModel,
    onRequestCameraPermission: () -> Unit,
    onShareReport: (Pair<File, File>) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = BackgroundCarbon,
        snackbarHost = { SnackbarHost(snackbarHostState) }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(12.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Top HUD Header
            HudHeader(
                tamperStatus = state.tamperStatus,
                isStrongBoxBacked = state.isStrongBoxBacked
            )

            // Critical Tamper Alert Banner (if compromised)
            TamperAlertBanner(tamperStatus = state.tamperStatus)

            // Hardware Root-of-Trust Fallback Notification (if not StrongBox)
            StrongBoxFallbackBanner(isStrongBoxBacked = state.isStrongBoxBacked)

            // Real-Time Camera Viewport with zero-recomposition Canvas Reticles
            CameraViewportSurface(
                hasCameraPermission = state.hasCameraPermission,
                onRequestPermission = onRequestCameraPermission,
                isFrontCamera = state.isFrontCamera,
                onToggleCameraFacing = { viewModel.toggleCameraFacing() },
                onFrameAvailable = { buffer, width, height, isFront, hwFace ->
                    viewModel.onLiveCameraFrame(buffer, width, height, isFront, hwFace)
                },
                currentFps = state.averageFps,
                frameDurationMs = state.latestFrameReport?.totalDurationMs ?: 16.6f,
                activeAccelerator = state.activeAccelerator,
                faceBounds = state.detectedFaceBounds,
                documentCorners = state.detectedDocumentCorners
            )

            // Silicon Execution Provider Selector
            SiliconSelectorRow(
                selectedAccelerator = state.activeAccelerator,
                onSelectAccelerator = { viewModel.switchAccelerator(it) }
            )

            // Telemetry Metrics Grid (P50/P95/P99, Jank Rate, Allocation Velocity)
            TelemetryMetricsGrid(
                p50LatencyMs = state.benchmarkResult?.p50LatencyMs ?: 0f,
                p95LatencyMs = state.benchmarkResult?.p95LatencyMs ?: 0f,
                p99LatencyMs = state.benchmarkResult?.p99LatencyMs ?: 0f,
                jankRatePercent = state.jankRatePercent,
                allocationMetrics = state.allocationMetrics
            )

            // Terminal Telemetry Console Log (Fixed 60dp height to eliminate HUD button jumping)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .background(SurfaceDark)
                    .border(BorderStroke(1.dp, OutlineBorder))
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            ) {
                Column {
                    Text(
                        text = "CONSOLE // DIAGNOSTICS",
                        color = TextMuted,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = state.statusMessage ?: "Awaiting silicon benchmark trigger...",
                        color = TextPrimary,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Bottom Action Bar (48dp touch targets)
            HudActionBar(
                isBenchmarking = state.isBenchmarking,
                onRunBenchmark = { viewModel.runSiliconBenchmark(iterations = 100) },
                onTestLocalAi = { viewModel.testLiveVisionInference() },
                onExportReport = {
                    val files = viewModel.exportReports(context)
                    if (files != null) {
                        onShareReport(files)
                    } else {
                        scope.launch {
                            snackbarHostState.showSnackbar("Failed to export benchmark report.")
                        }
                    }
                },
                onAuditSecurity = { viewModel.performSecurityAudit() }
            )
        }
    }
}
