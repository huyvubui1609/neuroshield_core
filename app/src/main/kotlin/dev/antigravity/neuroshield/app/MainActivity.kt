package dev.antigravity.neuroshield.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import dev.antigravity.neuroshield.BuildConfig
import dev.antigravity.neuroshield.app.assistant.AssistantScreen
import dev.antigravity.neuroshield.app.assistant.AssistantViewModel
import dev.antigravity.neuroshield.app.export.BenchmarkReportExporter
import dev.antigravity.neuroshield.app.theme.AccentNpu
import dev.antigravity.neuroshield.app.theme.BackgroundCarbon
import dev.antigravity.neuroshield.app.theme.SurfaceDark
import dev.antigravity.neuroshield.app.theme.TextPrimary
import dev.antigravity.neuroshield.app.theme.TextSecondary
import dev.antigravity.neuroshield.app.theme.NeuroShieldTheme
import dev.antigravity.neuroshield.app.ui.BenchmarkPlaygroundScreen
import dev.antigravity.neuroshield.app.viewmodel.BenchmarkPlaygroundViewModel
import dev.antigravity.neuroshield.core.ai.domain.AiEngine
import dev.antigravity.neuroshield.core.ai.litert.LiteRtBackend
import dev.antigravity.neuroshield.core.genai.GeminiChatModel
import dev.antigravity.neuroshield.core.genai.OnDeviceChatModel
import dev.antigravity.neuroshield.core.security.domain.CryptoVault
import dev.antigravity.neuroshield.core.security.domain.SecurityShield
import dev.antigravity.neuroshield.core.telemetry.domain.ColdStartTracer
import dev.antigravity.neuroshield.core.telemetry.domain.TelemetryWatchdog

class MainActivity : ComponentActivity() {

    private lateinit var aiEngine: AiEngine
    private lateinit var securityShield: SecurityShield
    private lateinit var cryptoVault: CryptoVault
    private lateinit var telemetryWatchdog: TelemetryWatchdog
    private lateinit var viewModel: BenchmarkPlaygroundViewModel
    private lateinit var assistantViewModel: AssistantViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Initialize core engines
        aiEngine = AiEngine.create(LiteRtBackend.create(this))
        securityShield = SecurityShield.create(this)
        cryptoVault = CryptoVault.create()
        telemetryWatchdog = TelemetryWatchdog.create()

        viewModel = BenchmarkPlaygroundViewModel(
            aiEngine = aiEngine,
            securityShield = securityShield,
            cryptoVault = cryptoVault,
            telemetryWatchdog = telemetryWatchdog
        )

        // Gemini Nano on the device first; the Gemini API only when a key was built in and the device has no model.
        val cloudModel = BuildConfig.GEMINI_API_KEY.takeIf { it.isNotBlank() }?.let { GeminiChatModel.create(it) }
        assistantViewModel = AssistantViewModel(OnDeviceChatModel.create(cloudModel), securityShield)

        // Attach cold-start tracing to measure TTID and TTFD
        ColdStartTracer.attachToActivity(this) { report ->
            telemetryWatchdog.recordColdStartMetrics(report)
        }

        setContent {
            NeuroShieldTheme {
                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { isGranted ->
                    viewModel.setCameraPermission(isGranted)
                }

                LaunchedEffect(Unit) {
                    val hasCam = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    viewModel.setCameraPermission(hasCam)

                    // Signal Time to Full Display
                    reportFullyDrawn()
                    ColdStartTracer.recordFullyDrawn()
                }

                var tab by rememberSaveable { mutableIntStateOf(0) }
                Column(Modifier.fillMaxSize().background(BackgroundCarbon).statusBarsPadding()) {
                    Row(Modifier.fillMaxWidth().background(SurfaceDark)) {
                        listOf("BENCHMARK", "ASSISTANT").forEachIndexed { index, label ->
                            Box(
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 48.dp).clickable { tab = index },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    color = if (tab == index) TextPrimary else TextSecondary,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = if (tab == index) FontWeight.Bold else FontWeight.Normal,
                                    fontSize = 12.sp
                                )
                                if (tab == index) {
                                    Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).background(AccentNpu))
                                }
                            }
                        }
                    }
                    if (tab == 1) {
                        AssistantScreen(assistantViewModel, cloudConfigured = cloudModel != null)
                    } else {
                        BenchmarkPlaygroundScreen(
                            viewModel = viewModel,
                            onRequestCameraPermission = {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            onShareReport = { files ->
                                val shareIntent = BenchmarkReportExporter.createShareIntent(
                                    this@MainActivity,
                                    files.first,
                                    files.second
                                )
                                startActivity(Intent.createChooser(shareIntent, "Share NeuroShield Benchmark Report"))
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        telemetryWatchdog.startWindowFrameTracking(this)
    }

    override fun onStop() {
        super.onStop()
        telemetryWatchdog.stopWindowFrameTracking(this)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::telemetryWatchdog.isInitialized) {
            telemetryWatchdog.release()
        }
        if (::aiEngine.isInitialized) {
            aiEngine.release()
        }
    }
}
