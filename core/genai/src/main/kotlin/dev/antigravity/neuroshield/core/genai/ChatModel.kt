package dev.antigravity.neuroshield.core.genai

import dev.antigravity.neuroshield.core.common.domain.ShieldResult

/** A language model that can answer in text or ask for tools to be called. Backends implement it. */
interface ChatModel {
    suspend fun generate(systemPrompt: String, turns: List<Turn>, tools: List<Tool>): ShieldResult<ModelReply>
}

/** One entry of a conversation. */
sealed interface Turn {
    data class User(val text: String) : Turn

    /**
     * [providerState] is the backend's own encoding of this turn. The backend that produced it gets it
     * back unchanged, which the Gemini API needs for the thought signatures on its tool calls.
     */
    data class Model(val text: String, val toolCalls: List<ToolCall>, val providerState: String? = null) : Turn

    data class ToolResults(val results: List<ToolResult>) : Turn
}

data class ToolCall(val id: String, val name: String, val arguments: Map<String, Any?>)

data class ToolResult(val call: ToolCall, val output: Map<String, Any?>)

data class ModelReply(
    val turn: Turn.Model,
    /** The backend that produced this reply, for example "Gemini API (gemini-3.5-flash-lite)". */
    val backend: String,
    val latencyMs: Float
)

enum class ParameterType { STRING, INTEGER }

data class ToolParameter(
    val name: String,
    val type: ParameterType,
    val description: String,
    val required: Boolean = true
)

/**
 * Something the model may ask for. A tool that is not handed to [SecureAgent] cannot be called, whatever
 * the model outputs.
 */
class Tool(
    val name: String,
    val description: String,
    val parameters: List<ToolParameter> = emptyList(),
    /** The only keys of the output that are sent to the model, at any nesting depth. */
    val outputFields: Set<String>,
    /**
     * A money-moving tool runs only when every argument is quoted from the user's own message and the
     * user confirms the call.
     */
    val movesMoney: Boolean = false,
    /** Returns why the arguments are unacceptable, or null. Runs after the type checks. */
    val validate: (arguments: Map<String, Any?>) -> String? = { null },
    val execute: suspend (arguments: Map<String, Any?>) -> Map<String, Any?>
)
