package dev.antigravity.neuroshield.app.assistant

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.DispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import dev.antigravity.neuroshield.core.genai.AgentReply
import dev.antigravity.neuroshield.core.genai.ChatModel
import dev.antigravity.neuroshield.core.genai.Outcome
import dev.antigravity.neuroshield.core.genai.SecureAgent
import dev.antigravity.neuroshield.core.genai.ToolCall
import dev.antigravity.neuroshield.core.genai.ToolStatus
import dev.antigravity.neuroshield.core.security.domain.SecurityShield
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

data class ChatMessage(
    val fromUser: Boolean,
    val text: String,
    /** What happened behind the answer: tools that ran or were blocked, and the model that answered. */
    val details: List<String> = emptyList(),
    val isError: Boolean = false
)

data class PendingTransfer(val recipient: String, val amountVnd: Long)

data class AssistantUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isSending: Boolean = false,
    val pendingTransfer: PendingTransfer? = null,
    val balanceVnd: Long = 0
)

/** Drives the finance assistant: one [SecureAgent] over the synthetic ledger, gated by the integrity audit. */
class AssistantViewModel(
    model: ChatModel,
    private val securityShield: SecurityShield,
    private val ledger: SyntheticLedger = SyntheticLedger(),
    private val dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider()
) : ViewModel() {

    private val _uiState = MutableStateFlow(AssistantUiState(balanceVnd = ledger.balanceVnd))
    val uiState: StateFlow<AssistantUiState> = _uiState.asStateFlow()

    private var confirmation: CompletableDeferred<Boolean>? = null

    private val agent = SecureAgent(
        model = model,
        tools = FinanceTools.create(ledger),
        systemPrompt = FinanceTools.SYSTEM_PROMPT,
        isDeviceTrusted = ::isDeviceTrusted,
        confirm = ::askUser
    )

    fun send(text: String) {
        val message = text.trim()
        if (message.isEmpty() || _uiState.value.isSending) return
        _uiState.update { it.copy(messages = it.messages + ChatMessage(fromUser = true, text = message), isSending = true) }

        viewModelScope.launch(dispatcherProvider.default) {
            val reply = agent.send(message)
            _uiState.update {
                it.copy(
                    messages = it.messages + reply.toMessage(),
                    isSending = false,
                    pendingTransfer = null,
                    balanceVnd = ledger.balanceVnd
                )
            }
        }
    }

    /** The user's answer to the transfer dialog. */
    fun answerConfirmation(approved: Boolean) {
        _uiState.update { it.copy(pendingTransfer = null) }
        confirmation?.complete(approved)
    }

    /** Fails closed: an audit that cannot run counts as an untrusted device. */
    private suspend fun isDeviceTrusted(): Boolean =
        (securityShield.performIntegrityAudit() as? ShieldResult.Success)?.data?.isClean == true

    private suspend fun askUser(call: ToolCall): Boolean {
        val answer = CompletableDeferred<Boolean>()
        confirmation = answer
        _uiState.update {
            it.copy(pendingTransfer = PendingTransfer(call.arguments["recipient"] as String, call.arguments["amountVnd"] as Long))
        }
        return answer.await()
    }

    private fun AgentReply.toMessage(): ChatMessage {
        val details = events.map { event ->
            when (event.status) {
                ToolStatus.EXECUTED -> "${event.tool} ran"
                ToolStatus.DECLINED_BY_USER -> "${event.tool} was declined"
                else -> "${event.tool} was blocked: ${event.detail}"
            }
        } + listOfNotNull(backend?.let { "$it, ${"%.0f".format(Locale.US, modelLatencyMs)} ms" })
        return ChatMessage(fromUser = false, text = text, details = details, isError = outcome != Outcome.ANSWERED)
    }
}
