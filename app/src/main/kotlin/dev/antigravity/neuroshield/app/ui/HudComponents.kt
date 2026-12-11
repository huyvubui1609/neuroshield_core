package dev.antigravity.neuroshield.app.ui

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.antigravity.neuroshield.app.theme.AccentCpu
import dev.antigravity.neuroshield.app.theme.AccentGpu
import dev.antigravity.neuroshield.app.theme.AccentNpu
import dev.antigravity.neuroshield.app.theme.BackgroundCarbon
import dev.antigravity.neuroshield.app.theme.OutlineBorder
import dev.antigravity.neuroshield.app.theme.StatusClean
import dev.antigravity.neuroshield.app.theme.StatusTampered
import dev.antigravity.neuroshield.app.theme.StatusWarning
import dev.antigravity.neuroshield.app.theme.SurfaceDark
import dev.antigravity.neuroshield.app.theme.SurfaceElevated
import dev.antigravity.neuroshield.app.theme.TextMuted
import dev.antigravity.neuroshield.app.theme.TextPrimary
import dev.antigravity.neuroshield.app.theme.TextSecondary
import android.view.TextureView
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import dev.antigravity.neuroshield.app.camera.Camera2PreviewManager
import java.nio.ByteBuffer
import dev.antigravity.neuroshield.core.ai.domain.AcceleratorType
import dev.antigravity.neuroshield.core.ai.domain.BoundingBox
import dev.antigravity.neuroshield.core.ai.domain.Point2D
import dev.antigravity.neuroshield.core.security.domain.TamperStatus
import dev.antigravity.neuroshield.core.telemetry.domain.AllocationMetrics
import java.util.Locale

/**
 * Top HUD Header with hardware specification tags, root of trust badge, and system integrity status.
 */
@Composable
fun HudHeader(
    tamperStatus: TamperStatus,
    isStrongBoxBacked: Boolean,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(SurfaceDark)
            .border(BorderStroke(1.dp, OutlineBorder))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = "NEUROSHIELD CORE",
                color = TextPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                letterSpacing = 1.sp
            )
            Text(
                text = "${Build.HARDWARE.uppercase()} // API ${Build.VERSION.SDK_INT}",
                color = TextMuted,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Hardware Security Badge
            Box(
                modifier = Modifier
                    .border(
                        1.dp,
                        if (isStrongBoxBacked) AccentNpu else StatusWarning,
                        RoundedCornerShape(2.dp)
                    )
                    .background(SurfaceElevated)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (isStrongBoxBacked) "STRONGBOX" else "TEE",
                    color = if (isStrongBoxBacked) AccentNpu else StatusWarning,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // System Integrity Badge
            val isClean = tamperStatus.isClean
            Box(
                modifier = Modifier
                    .border(
                        1.dp,
                        if (isClean) StatusClean else StatusTampered,
                        RoundedCornerShape(2.dp)
                    )
                    .background(SurfaceElevated)
                    .padding(horizontal = 6.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (isClean) "INTEGRITY: OK" else "TAMPER DETECTED",
                    color = if (isClean) StatusClean else StatusTampered,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Hardened Banner alerting when native kernel / memory integrity is compromised.
 */
@Composable
fun TamperAlertBanner(
    tamperStatus: TamperStatus,
    modifier: Modifier = Modifier
) {
    if (tamperStatus is TamperStatus.Compromised) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .background(StatusTampered.copy(alpha = 0.15f))
                .border(BorderStroke(1.dp, StatusTampered))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Column {
                Text(
                    text = "CRITICAL: SYSTEM INTEGRITY COMPROMISED",
                    color = StatusTampered,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
                tamperStatus.threats.forEach { threat ->
                    Text(
                        text = "• $threat",
                        color = TextPrimary,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

/**
 * Subtle notification when StrongBox HSM is unavailable and device uses standard TEE.
 */
@Composable
fun StrongBoxFallbackBanner(
    isStrongBoxBacked: Boolean,
    modifier: Modifier = Modifier
) {
    if (!isStrongBoxBacked) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .background(SurfaceElevated)
                .border(BorderStroke(1.dp, OutlineBorder))
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                text = "HSM: StrongBox unavailable on this silicon. Active root of trust: Standard TEE.",
                color = StatusWarning,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

/**
 * Zero-recomposition Camera Viewport with native canvas overlays for face and document detection.
 */
@Composable
fun CameraViewportSurface(
    hasCameraPermission: Boolean,
    onRequestPermission: () -> Unit,
    isFrontCamera: Boolean,
    onToggleCameraFacing: () -> Unit,
    onFrameAvailable: (ByteBuffer, Int, Int, Boolean, BoundingBox?) -> Unit,
    currentFps: Float,
    frameDurationMs: Float,
    activeAccelerator: AcceleratorType,
    faceBounds: BoundingBox?,
    documentCorners: List<Point2D>,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(250.dp)
            .clipToBounds()
            .background(BackgroundCarbon)
            .border(BorderStroke(1.dp, OutlineBorder)),
        contentAlignment = Alignment.Center
    ) {
        if (!hasCameraPermission) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(16.dp)
            ) {
                Text(
                    text = "CAMERA STREAM OFFLINE",
                    color = TextSecondary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Required for zero-copy DirectByteBuffer AI vision inference.",
                    color = TextMuted,
                    fontSize = 11.sp
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = onRequestPermission,
                    colors = ButtonDefaults.buttonColors(containerColor = AccentNpu),
                    shape = RoundedCornerShape(2.dp),
                    modifier = Modifier.defaultMinSize(minWidth = 140.dp, minHeight = 48.dp)
                ) {
                    Text(
                        text = "GRANT PERMISSION",
                        color = BackgroundCarbon,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        } else {
            val context = LocalContext.current
            val cameraManager = remember {
                Camera2PreviewManager(context) { buffer, width, height, isFront, hwFace ->
                    onFrameAvailable(buffer, width, height, isFront, hwFace)
                }
            }

            DisposableEffect(Unit) {
                onDispose {
                    cameraManager.closeCamera()
                    cameraManager.stopBackgroundThread()
                }
            }

            LaunchedEffect(isFrontCamera) {
                cameraManager.switchCamera(isFrontCamera)
            }

            // Real physical camera preview using TextureView
            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).apply {
                        cameraManager.attachTextureView(this, isFrontCamera)
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            // High-performance Canvas Overlay (Zero recomposition for bounding boxes)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val canvasWidth = size.width
                val canvasHeight = size.height

                // Draw subtle viewport grid lines
                drawLine(
                    color = OutlineBorder.copy(alpha = 0.5f),
                    start = Offset(canvasWidth * 0.33f, 0f),
                    end = Offset(canvasWidth * 0.33f, canvasHeight),
                    strokeWidth = 1f
                )
                drawLine(
                    color = OutlineBorder.copy(alpha = 0.5f),
                    start = Offset(canvasWidth * 0.66f, 0f),
                    end = Offset(canvasWidth * 0.66f, canvasHeight),
                    strokeWidth = 1f
                )

                val centerX = canvasWidth / 2f
                val centerY = canvasHeight / 2f
                // Center-crop mapping matching TextureView matrix
                val cameraAspect = 9f / 16f
                val viewAspect = canvasWidth / canvasHeight
                val scaleX = if (viewAspect > cameraAspect) 1f else cameraAspect / viewAspect
                val scaleY = if (viewAspect > cameraAspect) viewAspect / cameraAspect else 1f

                fun mapToCanvas(nx: Float, ny: Float): Offset {
                    val unscaledX = nx * canvasWidth
                    val unscaledY = ny * canvasHeight
                    val cx = centerX + (unscaledX - centerX) * scaleX
                    val cy = centerY + (unscaledY - centerY) * scaleY
                    return Offset(cx, cy)
                }

                // Face Bounding Box
                faceBounds?.let { box ->
                    val topLeft = mapToCanvas(box.left, box.top)
                    val bottomRight = mapToCanvas(box.right, box.bottom)
                    val left = topLeft.x
                    val top = topLeft.y
                    val width = (bottomRight.x - left).coerceAtLeast(0f)
                    val height = (bottomRight.y - top).coerceAtLeast(0f)

                    if (width > 0f && height > 0f) {
                        drawRect(
                            color = AccentNpu,
                            topLeft = Offset(left, top),
                            size = Size(width, height),
                            style = Stroke(width = 2.dp.toPx())
                        )

                        // Reticle brackets on 4 corners
                        val bracketLen = 24f
                        val strokeW = 4f
                        // Top-Left
                        drawLine(AccentNpu, Offset(left, top), Offset(left + bracketLen, top), strokeW)
                        drawLine(AccentNpu, Offset(left, top), Offset(left, top + bracketLen), strokeW)
                        // Top-Right
                        drawLine(AccentNpu, Offset(left + width, top), Offset(left + width - bracketLen, top), strokeW)
                        drawLine(AccentNpu, Offset(left + width, top), Offset(left + width, top + bracketLen), strokeW)
                        // Bottom-Left
                        drawLine(AccentNpu, Offset(left, top + height), Offset(left + bracketLen, top + height), strokeW)
                        drawLine(AccentNpu, Offset(left, top + height), Offset(left, top + height - bracketLen), strokeW)
                        // Bottom-Right
                        drawLine(AccentNpu, Offset(left + width, top + height), Offset(left + width - bracketLen, top + height), strokeW)
                        drawLine(AccentNpu, Offset(left + width, top + height), Offset(left + width, top + height - bracketLen), strokeW)
                    }
                }

                // Document Boundary Polygon
                if (documentCorners.size >= 4) {
                    val mappedCorners = documentCorners.map { mapToCanvas(it.x, it.y) }
                    for (i in mappedCorners.indices) {
                        val p1 = mappedCorners[i]
                        val p2 = mappedCorners[(i + 1) % mappedCorners.size]
                        drawLine(
                            color = StatusClean,
                            start = p1,
                            end = p2,
                            strokeWidth = 2.dp.toPx()
                        )
                        drawCircle(
                            color = StatusClean,
                            radius = 4.dp.toPx(),
                            center = p1
                        )
                    }
                }
            }

            // HUD Top Telemetry & Controls Row
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // FPS & Frame Duration
                Box(
                    modifier = Modifier
                        .background(BackgroundCarbon.copy(alpha = 0.85f))
                        .border(BorderStroke(1.dp, OutlineBorder))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "${"%.1f".format(Locale.US, currentFps)} FPS | ${"%.1f".format(Locale.US, frameDurationMs)}ms",
                        color = if (currentFps >= 55f) StatusClean else StatusWarning,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Camera Facing Toggle Pill
                Box(
                    modifier = Modifier
                        .background(BackgroundCarbon.copy(alpha = 0.85f))
                        .border(BorderStroke(1.dp, OutlineBorder), RoundedCornerShape(2.dp))
                        .clickable { onToggleCameraFacing() }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = if (isFrontCamera) "📷 FRONT" else "📷 BACK",
                        color = AccentNpu,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }

                // Pinned active silicon accelerator
                Box(
                    modifier = Modifier
                        .background(BackgroundCarbon.copy(alpha = 0.85f))
                        .border(
                            BorderStroke(
                                1.dp,
                                when (activeAccelerator) {
                                    AcceleratorType.NPU_NNAPI -> AccentNpu
                                    AcceleratorType.GPU_VULKAN -> AccentGpu
                                    else -> AccentCpu
                                }
                            )
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = activeAccelerator.name,
                        color = when (activeAccelerator) {
                            AcceleratorType.NPU_NNAPI -> AccentNpu
                            AcceleratorType.GPU_VULKAN -> AccentGpu
                            else -> AccentCpu
                        },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Pinned AI Vision tracking status (Bottom-Center)
            val isTargetLocked = (faceBounds != null || documentCorners.isNotEmpty())
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
                    .background(BackgroundCarbon.copy(alpha = 0.85f))
                    .border(BorderStroke(1.dp, if (isTargetLocked) StatusClean else TextSecondary))
                    .padding(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (isTargetLocked) "● LOCAL AI VISION: TARGET LOCKED" else "○ LOCAL AI VISION: SEARCHING...",
                    color = if (isTargetLocked) StatusClean else TextSecondary,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Silicon Accelerator Hardware Selector Row.
 */
@Composable
fun SiliconSelectorRow(
    selectedAccelerator: AcceleratorType,
    onSelectAccelerator: (AcceleratorType) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        listOf(
            AcceleratorType.NPU_NNAPI to "NPU (NNAPI)",
            AcceleratorType.GPU_VULKAN to "GPU (Vulkan)",
            AcceleratorType.CPU_NEON to "CPU (NEON)"
        ).forEach { (type, label) ->
            val isSelected = selectedAccelerator == type
            val accentColor = when (type) {
                AcceleratorType.NPU_NNAPI -> AccentNpu
                AcceleratorType.GPU_VULKAN -> AccentGpu
                else -> AccentCpu
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
                    .background(if (isSelected) SurfaceElevated else SurfaceDark)
                    .border(
                        BorderStroke(
                            if (isSelected) 1.5.dp else 1.dp,
                            if (isSelected) accentColor else OutlineBorder
                        ),
                        RoundedCornerShape(2.dp)
                    )
                    .clickable { onSelectAccelerator(type) }
                    .padding(horizontal = 4.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (isSelected) TextPrimary else TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

/**
 * Tabular HUD Telemetry displaying latency, jank rates, and memory allocation velocities.
 */
@Composable
fun TelemetryMetricsGrid(
    p50LatencyMs: Float,
    p95LatencyMs: Float,
    p99LatencyMs: Float,
    jankRatePercent: Float,
    allocationMetrics: AllocationMetrics,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(SurfaceDark)
            .border(BorderStroke(1.dp, OutlineBorder))
            .padding(10.dp)
    ) {
        Text(
            text = "TELEMETRY METRICS (REAL-TIME)",
            color = TextSecondary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.sp
        )
        Spacer(modifier = Modifier.height(6.dp))

        // Latency Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MetricCell(label = "P50 LATENCY", value = "${"%.2f".format(Locale.US, p50LatencyMs)}ms", modifier = Modifier.weight(1f))
            MetricCell(label = "P95 LATENCY", value = "${"%.2f".format(Locale.US, p95LatencyMs)}ms", modifier = Modifier.weight(1f))
            MetricCell(label = "P99 LATENCY", value = "${"%.2f".format(Locale.US, p99LatencyMs)}ms", modifier = Modifier.weight(1f))
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Jank & Memory Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            MetricCell(
                label = "JANK RATE",
                value = "${"%.1f".format(Locale.US, jankRatePercent)}%",
                valueColor = if (jankRatePercent < 5f) StatusClean else StatusWarning,
                modifier = Modifier.weight(1f)
            )
            MetricCell(
                label = "JVM HEAP",
                value = "${"%.1f".format(Locale.US, allocationMetrics.jvmHeapUsedMb)} MB",
                modifier = Modifier.weight(1f)
            )
            MetricCell(
                label = "ALLOC VELOCITY",
                value = "${"%.2f".format(Locale.US, allocationMetrics.velocityMbPerSec)} MB/s",
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    valueColor: Color = TextPrimary,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.padding(horizontal = 4.dp)) {
        Text(
            text = label,
            color = TextMuted,
            fontSize = 9.sp,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = value,
            color = valueColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

/**
 * Bottom HUD Action Bar for triggering benchmarks, exporting reports, and auditing security.
 */
@Composable
fun HudActionBar(
    isBenchmarking: Boolean,
    onRunBenchmark: () -> Unit,
    onTestLocalAi: () -> Unit,
    onExportReport: () -> Unit,
    onAuditSecurity: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Button(
            onClick = onRunBenchmark,
            enabled = !isBenchmarking,
            colors = ButtonDefaults.buttonColors(
                containerColor = AccentNpu,
                disabledContainerColor = AccentNpu.copy(alpha = 0.4f)
            ),
            shape = RoundedCornerShape(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
        ) {
            if (isBenchmarking) {
                CircularProgressIndicator(
                    color = BackgroundCarbon,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "EXECUTING 100 ITERATIONS...",
                    color = BackgroundCarbon,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            } else {
                Text(
                    text = "RUN SILICON BENCHMARK (100 ITERATIONS)",
                    color = BackgroundCarbon,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        // Live Local AI Vision Testing Button
        Button(
            onClick = onTestLocalAi,
            colors = ButtonDefaults.buttonColors(containerColor = AccentGpu),
            shape = RoundedCornerShape(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp)
        ) {
            Text(
                text = "⚡ TEST LOCAL AI INFERENCE (FACE & DOC)",
                color = BackgroundCarbon,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onExportReport,
                border = BorderStroke(1.dp, OutlineBorder),
                shape = RoundedCornerShape(2.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Text(
                    text = "EXPORT REPORT",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }

            OutlinedButton(
                onClick = onAuditSecurity,
                border = BorderStroke(1.dp, OutlineBorder),
                shape = RoundedCornerShape(2.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 48.dp)
            ) {
                Text(
                    text = "AUDIT SECURITY",
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}
