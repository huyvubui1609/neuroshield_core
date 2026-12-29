package dev.antigravity.neuroshield.core.genai

import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.cancellation.CancellationException

/**
 * [ChatModel] that answers with Gemini Nano on the device, through ML Kit's Prompt API on AICore, and
 * uses [cloudFallback] only when the device has no usable on-device model. Each reply names the backend
 * that produced it, so the caller can show whether the conversation left the device.
 */
object OnDeviceChatModel {
    const val BACKEND_NAME: String = "Gemini Nano (on-device)"

    fun create(cloudFallback: ChatModel? = null): ChatModel =
        FallbackChatModel(NanoChatModel(MlKitOnDeviceLlm()), cloudFallback)
}

/** The on-device model as plain text in, plain text out, so the rest can be tested without AICore. */
internal interface OnDeviceLlm {
    /** True when the model is on the device and ready to answer. */
    suspend fun isReady(): Boolean
    suspend fun generate(prompt: String): String
}

internal class MlKitOnDeviceLlm : OnDeviceLlm {
    private val client by lazy { Generation.getClient() }
    private val downloadStarted = AtomicBoolean(false)
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override suspend fun isReady(): Boolean = when (client.checkStatus()) {
        FeatureStatus.AVAILABLE -> true
        FeatureStatus.DOWNLOADABLE -> {
            // Fetch the model in the background; until it arrives the caller uses its fallback.
            if (downloadStarted.compareAndSet(false, true)) {
                downloadScope.launch { runCatching { client.download().collect() } }
            }
            false
        }
        else -> false
    }

    override suspend fun generate(prompt: String): String =
        client.generateContent(prompt).candidates.firstOrNull()?.text.orEmpty()
}

internal class NanoChatModel(private val llm: OnDeviceLlm) : ChatModel {

    override suspend fun generate(systemPrompt: String, turns: List<Turn>, tools: List<Tool>): ShieldResult<ModelReply> {
        try {
            if (!llm.isReady()) {
                return ShieldResult.Failure(
                    ShieldError.GenAiError.ModelUnavailable("Gemini Nano is not available on this device")
                )
            }
            val start = System.nanoTime()
            val answer = llm.generate(NanoPrompt.render(systemPrompt, turns, tools))
            val latencyMs = (System.nanoTime() - start) / 1_000_000f
            return ShieldResult.Success(ModelReply(NanoPrompt.parse(answer), OnDeviceChatModel.BACKEND_NAME, latencyMs))
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            return ShieldResult.Failure(
                ShieldError.GenAiError.ModelRequestFailed(0, "Gemini Nano failed: ${e.message}", e)
            )
        }
    }
}

/**
 * The Prompt API takes one text prompt and returns text, so the conversation and the tool protocol are
 * written into the prompt: the model calls a tool by answering with one JSON object. What it asks for
 * goes through the same checks in [SecureAgent] as a cloud model's tool call.
 */
internal object NanoPrompt {

    fun render(systemPrompt: String, turns: List<Turn>, tools: List<Tool>): String = buildString {
        appendLine(systemPrompt)
        if (tools.isNotEmpty()) {
            appendLine()
            appendLine("You can call these tools:")
            for (tool in tools) {
                val parameters = tool.parameters.joinToString(", ") {
                    "${it.name}: ${it.type.name.lowercase()}${if (it.required) "" else ", optional"} (${it.description})"
                }
                appendLine("- ${tool.name}($parameters): ${tool.description}")
            }
            appendLine("To call a tool, answer with one JSON object and nothing else: {\"tool\": \"<name>\", \"args\": {}}")
            appendLine("Otherwise answer the user in plain text.")
        }
        appendLine()
        for (turn in turns) {
            when (turn) {
                is Turn.User -> appendLine("User: ${turn.text}")
                is Turn.Model -> {
                    for (call in turn.toolCalls) appendLine("Assistant called ${call.name} ${JSONObject(call.arguments)}")
                    if (turn.toolCalls.isEmpty()) appendLine("Assistant: ${turn.text}")
                }
                is Turn.ToolResults -> for (result in turn.results) {
                    appendLine("Tool ${result.call.name} returned: ${JSONObject(result.output)}")
                }
            }
        }
        append("Assistant:")
    }

    /** A JSON object with a "tool" name is a tool call; anything else is the answer. */
    fun parse(answer: String): Turn.Model {
        val text = answer.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        if (text.startsWith("{")) {
            val json = runCatching { JSONObject(text) }.getOrNull()
            val name = json?.optString("tool").orEmpty()
            if (json != null && name.isNotEmpty()) {
                val args = json.optJSONObject("args") ?: JSONObject()
                val arguments = args.keys().asSequence().associateWith { key -> args.opt(key).takeUnless { it == JSONObject.NULL } }
                return Turn.Model("", listOf(ToolCall("", name, arguments)))
            }
        }
        return Turn.Model(answer.trim(), emptyList())
    }
}

/** Uses [fallback] only when [primary] reports that it is unavailable, not when it fails mid-answer. */
internal class FallbackChatModel(private val primary: ChatModel, private val fallback: ChatModel?) : ChatModel {

    override suspend fun generate(systemPrompt: String, turns: List<Turn>, tools: List<Tool>): ShieldResult<ModelReply> {
        val first = primary.generate(systemPrompt, turns, tools)
        val unavailable = first is ShieldResult.Failure && first.error is ShieldError.GenAiError.ModelUnavailable
        return if (unavailable && fallback != null) fallback.generate(systemPrompt, turns, tools) else first
    }
}
