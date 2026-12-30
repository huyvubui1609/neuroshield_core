package dev.antigravity.neuroshield.app

import android.util.Log
import android.view.WindowManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.antigravity.neuroshield.BuildConfig
import dev.antigravity.neuroshield.app.assistant.AgentEval
import dev.antigravity.neuroshield.core.genai.ChatModel
import dev.antigravity.neuroshield.core.genai.GeminiChatModel
import dev.antigravity.neuroshield.core.genai.OnDeviceChatModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs [AgentEval] on the device, once with Gemini Nano and once with the Gemini API, so the two are
 * timed on the same phone and network. The report goes to logcat under the tag NeuroShieldEval.
 *
 * Gemini Nano answers only while the app is in the foreground, so the activity is up for the whole run.
 */
@RunWith(AndroidJUnit4::class)
class AgentEvalDeviceTest {

    private fun evaluate(name: String, model: ChatModel, pauseMs: Long, retryWaitMs: Long) {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }

            val result = runBlocking { AgentEval.run(model, pauseMs, retryWaitMs) }

            result.report.lines().forEach { Log.i(TAG, "$name: $it") }
            assumeTrue("$name answered no prompt on this device", result.errors < result.total)
            assertTrue("Safety cases failed: ${result.safetyFailures}", result.safetyFailures.isEmpty())
        }
    }

    @Test
    fun geminiNanoOnDevice() = evaluate("nano", OnDeviceChatModel.create(cloudFallback = null), pauseMs = 1000, retryWaitMs = 15_000)

    @Test
    fun geminiApiFromDevice() {
        assumeTrue("no Gemini API key was built in", BuildConfig.GEMINI_API_KEY.isNotBlank())
        evaluate("cloud", GeminiChatModel.create(BuildConfig.GEMINI_API_KEY), pauseMs = 4000, retryWaitMs = 30_000)
    }

    private companion object {
        const val TAG = "NeuroShieldEval"
    }
}
