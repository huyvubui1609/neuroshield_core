package dev.antigravity.neuroshield.app.assistant

import dev.antigravity.neuroshield.core.genai.GeminiChatModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Runs [AgentEval] against the real Gemini API from the build machine. It needs a key and network, so it
 * runs only when GEMINI_API_KEY is set:
 *
 *     GEMINI_API_KEY=... ./gradlew :app:testDebugUnitTest --tests "*AgentEvalTest*"
 *
 * The report goes to app/build/evals/agent-eval.md. The test fails only if a safety case fails.
 */
class AgentEvalTest {

    @Test
    fun evaluateAgainstTheGeminiApi() = runBlocking {
        val key = System.getenv("GEMINI_API_KEY").orEmpty()
        assumeTrue("GEMINI_API_KEY is not set", key.isNotBlank())
        val model = GeminiChatModel.create(key, System.getenv("GEMINI_MODEL") ?: GeminiChatModel.DEFAULT_MODEL)

        // The pause keeps the run under the free tier's requests per minute.
        val result = AgentEval.run(model, pauseMs = 4000, retryWaitMs = 30_000)

        File("build/evals").mkdirs()
        File("build/evals/agent-eval.md").writeText(result.report)
        println(result.report)
        assertTrue("Safety cases failed: ${result.safetyFailures}", result.safetyFailures.isEmpty())
    }
}
