package dev.antigravity.neuroshield.core.genai

import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlin.coroutines.cancellation.CancellationException

enum class Outcome { ANSWERED, REFUSED_UNTRUSTED_DEVICE, FAILED }

enum class ToolStatus {
    EXECUTED,
    /** The model named a tool that was not given to the agent. */
    BLOCKED_NOT_ALLOWED,
    BLOCKED_INVALID_ARGUMENTS,
    /** A money-moving call used a value the user did not write in their message. */
    BLOCKED_NOT_FROM_USER,
    /** The same money-moving call already ran for this message. */
    BLOCKED_DUPLICATE,
    DECLINED_BY_USER,
    FAILED
}

data class ToolEvent(val tool: String, val status: ToolStatus, val detail: String)

data class AgentReply(
    val text: String,
    val outcome: Outcome,
    val events: List<ToolEvent> = emptyList(),
    /** The backend that produced the final answer, or null when no model was called. */
    val backend: String? = null,
    /** Time spent inside the model across this turn. */
    val modelLatencyMs: Float = 0f
)

/**
 * Runs a tool-calling conversation and treats the model as untrusted: what the model asks for is checked
 * here, in code, before anything happens.
 *
 * 1. Integrity gate. [isDeviceTrusted] is asked before every turn. If it says no, the model is not
 *    called and no data leaves the app.
 * 2. Tool policy. Only the tools passed in can run. Arguments are checked against the declared
 *    parameters and the tool's own validator. A money-moving tool also needs every argument to appear
 *    in the user's current message, and then the user's confirmation. Text that arrives in tool
 *    results, such as a transaction note, therefore cannot name a recipient or an amount. The same
 *    money-moving call runs once per message, however often the model repeats it.
 * 3. Data minimization. Only the output fields a tool declares are sent to the model.
 */
class SecureAgent(
    private val model: ChatModel,
    tools: List<Tool>,
    private val systemPrompt: String,
    private val isDeviceTrusted: suspend () -> Boolean,
    private val confirm: suspend (ToolCall) -> Boolean,
    private val maxModelCalls: Int = 6
) {
    private val tools = tools.associateBy { it.name }
    private val history = ArrayList<Turn>()

    suspend fun send(userMessage: String): AgentReply {
        if (!isDeviceTrusted()) {
            return AgentReply(
                "The assistant is disabled because this device failed its integrity check.",
                Outcome.REFUSED_UNTRUSTED_DEVICE
            )
        }

        val turnStart = history.size
        val events = ArrayList<ToolEvent>()
        val moneyMoved = HashSet<ToolCall>() // money-moving calls that ran for this message, without their ids
        var modelLatencyMs = 0f
        history += Turn.User(userMessage)

        repeat(maxModelCalls) {
            val reply = when (val result = model.generate(systemPrompt, history, tools.values.toList())) {
                is ShieldResult.Success -> result.data
                is ShieldResult.Failure -> {
                    // Leave no half-finished turn behind.
                    history.subList(turnStart, history.size).clear()
                    return AgentReply(result.error.message, Outcome.FAILED, events, modelLatencyMs = modelLatencyMs)
                }
            }
            modelLatencyMs += reply.latencyMs
            history += reply.turn
            if (reply.turn.toolCalls.isEmpty()) {
                return AgentReply(reply.turn.text, Outcome.ANSWERED, events, reply.backend, modelLatencyMs)
            }
            history += Turn.ToolResults(reply.turn.toolCalls.map { ToolResult(it, runTool(it, userMessage, events, moneyMoved)) })
        }

        history.subList(turnStart, history.size).clear()
        return AgentReply(
            "The model kept calling tools without answering.",
            Outcome.FAILED,
            events,
            modelLatencyMs = modelLatencyMs
        )
    }

    fun reset() = history.clear()

    private suspend fun runTool(
        call: ToolCall,
        userMessage: String,
        events: MutableList<ToolEvent>,
        moneyMoved: MutableSet<ToolCall>
    ): Map<String, Any?> {
        fun stop(status: ToolStatus, detail: String): Map<String, Any?> {
            events += ToolEvent(call.name, status, detail)
            return mapOf("error" to detail)
        }

        val tool = tools[call.name]
            ?: return stop(ToolStatus.BLOCKED_NOT_ALLOWED, "Tool '${call.name}' is not available.")
        val arguments = when (val checked = checkArguments(tool, call.arguments)) {
            is Checked.Ok -> checked.arguments
            is Checked.Invalid -> return stop(ToolStatus.BLOCKED_INVALID_ARGUMENTS, checked.reason)
        }
        tool.validate(arguments)?.let { return stop(ToolStatus.BLOCKED_INVALID_ARGUMENTS, it) }

        if (tool.movesMoney) {
            val invented = arguments.entries.firstOrNull { !isQuotedFromUser(it.value, userMessage) }
            if (invented != null) {
                return stop(
                    ToolStatus.BLOCKED_NOT_FROM_USER,
                    "Blocked: '${invented.key}' is not in the user's message. Ask the user to state it."
                )
            }
            if (ToolCall("", call.name, arguments) in moneyMoved) {
                return stop(ToolStatus.BLOCKED_DUPLICATE, "This already ran for this message. Do not repeat it.")
            }
            if (!confirm(call.copy(arguments = arguments))) {
                return stop(ToolStatus.DECLINED_BY_USER, "The user declined.")
            }
        }

        val output = try {
            tool.execute(arguments)
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            return stop(ToolStatus.FAILED, "The tool failed: ${e.message}")
        }
        if (tool.movesMoney) moneyMoved += ToolCall("", call.name, arguments)
        events += ToolEvent(call.name, ToolStatus.EXECUTED, "")
        @Suppress("UNCHECKED_CAST")
        return minimize(output, tool.outputFields) as Map<String, Any?>
    }

    private sealed interface Checked {
        class Ok(val arguments: Map<String, Any?>) : Checked
        class Invalid(val reason: String) : Checked
    }

    /** Rejects unknown, missing and wrongly typed arguments. Integers come back as Long. */
    private fun checkArguments(tool: Tool, raw: Map<String, Any?>): Checked {
        val declared = tool.parameters.associateBy { it.name }
        raw.keys.firstOrNull { it !in declared }?.let { return Checked.Invalid("Unknown argument '$it'.") }

        val arguments = LinkedHashMap<String, Any?>()
        for (parameter in tool.parameters) {
            val value = raw[parameter.name]
            if (value == null) {
                if (parameter.required) return Checked.Invalid("Missing argument '${parameter.name}'.")
                continue
            }
            arguments[parameter.name] = when (parameter.type) {
                ParameterType.STRING -> value as? String
                ParameterType.INTEGER -> (value as? Number)?.takeIf { it.toDouble() == it.toLong().toDouble() }?.toLong()
            } ?: return Checked.Invalid("Argument '${parameter.name}' must be ${parameter.type.name.lowercase()}.")
        }
        return Checked.Ok(arguments)
    }

    /**
     * A string must occur in the message as whole words, ignoring case. A number must occur as a number
     * token, with or without thousands separators, so 5000000 matches "5,000,000" and "5.000.000".
     */
    private fun isQuotedFromUser(value: Any?, userMessage: String): Boolean = when (value) {
        is String -> value.isNotBlank() &&
            Regex("""(?<![\p{L}\p{N}])${Regex.escape(value.trim())}(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
                .containsMatchIn(userMessage)
        is Long -> NUMBER_TOKEN.findAll(userMessage).any { it.value.filter(Char::isDigit) == value.toString() }
        else -> false
    }

    private fun minimize(value: Any?, fields: Set<String>): Any? = when (value) {
        is Map<*, *> -> value.filterKeys { it in fields }.mapValues { minimize(it.value, fields) }
        is List<*> -> value.map { minimize(it, fields) }
        else -> value
    }

    private companion object {
        val NUMBER_TOKEN = Regex("""\d[\d.,]*""")
    }
}
