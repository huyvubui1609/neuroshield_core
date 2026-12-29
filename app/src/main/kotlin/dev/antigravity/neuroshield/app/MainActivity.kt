package dev.antigravity.neuroshield.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.core.content.ContextCompat
import dev.antigravity.neuroshield.app.export.BenchmarkReportExporter
import dev.antigravity.neuroshield.app.theme.NeuroShieldTheme
import dev.antigravity.neuroshield.app.ui.BenchmarkPlaygroundScreen
import dev.antigravity.neuroshield.app.viewmodel.BenchmarkPlaygroundViewModel
import dev.antigravity.neuroshield.core.ai.domain.AiEngine
import dev.antigravity.neuroshield.core.ai.litert.LiteRtBackend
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
