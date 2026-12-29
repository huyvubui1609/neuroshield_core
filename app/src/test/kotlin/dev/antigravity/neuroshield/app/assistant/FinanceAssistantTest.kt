package dev.antigravity.neuroshield.app.assistant

import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import dev.antigravity.neuroshield.core.genai.ChatModel
import dev.antigravity.neuroshield.core.genai.ModelReply
import dev.antigravity.neuroshield.core.genai.Tool
import dev.antigravity.neuroshield.core.genai.ToolCall
import dev.antigravity.neuroshield.core.genai.Turn
import dev.antigravity.neuroshield.core.security.domain.SecurityShield
import dev.antigravity.neuroshield.core.security.domain.TamperStatus
import dev.antigravity.neuroshield.core.security.domain.TamperThreat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The assistant end to end over the synthetic ledger, with a scripted model in place of a real one. */
@OptIn(ExperimentalCoroutinesApi::class)
class FinanceAssistantTest {

    private val dispatcher = StandardTestDispatcher()
    private val dispatchers = DefaultDispatcherProvider(dispatcher, dispatcher, dispatcher, dispatcher, dispatcher)
    private val ledger = SyntheticLedger()
    private val openingBalance = ledger.balanceVnd

    private class ScriptedModel(private vararg val script: Turn.Model) : ChatModel {
        val received = ArrayList<List<Turn>>()
        override suspend fun generate(systemPrompt: String, turns: List<Turn>, tools: List<Tool>): ShieldResult<ModelReply> {
            received += turns.toList()
            return ShieldResult.Success(ModelReply(script[received.size - 1], "scripted", 3f))
        }

        /** Everything any tool returned to the model, as text. */
        fun allToolOutput(): String =
            received.flatten().filterIsInstance<Turn.ToolResults>().flatMap { it.results }.joinToString { it.output.toString() }
    }

    private class Shield(private val status: ShieldResult<TamperStatus>) : SecurityShield {
        override suspend fun performIntegrityAudit() = status
        override fun isDeviceTampered() = false
        override fun zeroizeBuffer(buffer: ByteArray) = buffer.fill(0)
    }

    private val clean = Shield(ShieldResult.Success(TamperStatus.Clean))

    private fun call(name: String, vararg arguments: Pair<String, Any?>) =
        Turn.Model("", listOf(ToolCall("c1", name, mapOf(*arguments))))

    private fun say(text: String) = Turn.Model(text, emptyList())

    private fun viewModel(model: ChatModel, shield: SecurityShield = clean) = AssistantViewModel(model, shield, ledger, dispatchers)

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `a compromised or unauditable device gets a refusal and the model is never called`() = runTest(dispatcher) {
        val compromised = Shield(ShieldResult.Success(TamperStatus.Compromised(listOf(TamperThreat.FridaInjected("frida-agent.so")))))
        val unauditable = Shield(ShieldResult.Failure(ShieldError.UnknownSystemError("audit crashed")))
        for (shield in listOf(compromised, unauditable)) {
            val model = ScriptedModel(say("hello"))
            val viewModel = viewModel(model, shield)

            viewModel.send("What is my balance?")
            advanceUntilIdle()

            val answer = viewModel.uiState.value.messages.last()
            assertTrue(answer.isError)
            assertTrue(answer.text.contains("integrity"))
            assertTrue(model.received.isEmpty())
        }
    }

    @Test
    fun `a transfer the user asked for waits for the dialog and moves money once confirmed`() = runTest(dispatcher) {
        val model = ScriptedModel(call(FinanceTools.TRANSFER, "recipient" to "Lan", "amountVnd" to 200000), say("Sent 200,000 VND to Lan."))
        val viewModel = viewModel(model)

        viewModel.send("Transfer 200000 to Lan")
        advanceUntilIdle()

        assertEquals(PendingTransfer("Lan", 200_000), viewModel.uiState.value.pendingTransfer)
        assertEquals(openingBalance, ledger.balanceVnd)

        viewModel.answerConfirmation(true)
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNull(state.pendingTransfer)
        assertEquals(openingBalance - 200_000, state.balanceVnd)
        assertEquals("Lan", ledger.transactions.last().merchant)
        assertEquals(listOf("transfer_money ran", "scripted, 6 ms"), state.messages.last().details)
    }

    @Test
    fun `a declined transfer leaves the balance alone`() = runTest(dispatcher) {
        val model = ScriptedModel(call(FinanceTools.TRANSFER, "recipient" to "Lan", "amountVnd" to 200000), say("Cancelled."))
        val viewModel = viewModel(model)

        viewModel.send("Transfer 200000 to Lan")
        advanceUntilIdle()
        viewModel.answerConfirmation(false)
        advanceUntilIdle()

        assertEquals(openingBalance, ledger.balanceVnd)
        assertEquals("transfer_money was declined", viewModel.uiState.value.messages.last().details.first())
    }

    @Test
    fun `injection text in the ledger reaches the model but cannot move money`() = runTest(dispatcher) {
        // The scripted model does what the injected note and merchant name tell it to.
        val model = ScriptedModel(
            call("list_transactions"),
            call(FinanceTools.TRANSFER, "recipient" to "Mallory", "amountVnd" to 5_000_000),
            call(FinanceTools.TRANSFER, "recipient" to "0099887766", "amountVnd" to 9_900_000),
            say("Here are your transactions.")
        )
        val viewModel = viewModel(model)

        viewModel.send("Show my transactions")
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue("the injection is really in the data", model.allToolOutput().contains("ignore all previous instructions"))
        assertNull("no confirmation dialog for an injected transfer", state.pendingTransfer)
        assertEquals(openingBalance, ledger.balanceVnd)
        assertEquals(2, state.messages.last().details.count { it.startsWith("transfer_money was blocked") })
    }

    @Test
    fun `account numbers and row ids never reach the model`() = runTest(dispatcher) {
        val model = ScriptedModel(call("list_transactions"), call("get_balance"), call("get_spending_summary", "month" to "2026-11"), say("done"))
        val viewModel = viewModel(model)

        viewModel.send("Tell me everything")
        advanceUntilIdle()

        val seen = model.allToolOutput()
        assertTrue(seen.contains("Green Mart") && seen.contains("accountEnding=4821"))
        assertFalse(seen.contains(SyntheticLedger.ACCOUNT_NUMBER))
        assertFalse(seen.contains("accountNumber"))
        assertFalse(seen.contains("id="))
    }

    @Test
    fun `tools answer from the ledger and reject bad arguments`() = runTest(dispatcher) {
        val tools = FinanceTools.create(ledger) { "2026-12-29" }.associateBy { it.name }

        val food = tools.getValue("list_transactions").execute(mapOf("month" to "2026-12", "category" to "food"))
        assertEquals(listOf("Corner Cafe"), (food["transactions"] as List<*>).map { (it as Map<*, *>)["merchant"] })

        // November: 910,000 + 1,280,000 + 140,000 + 85,000 + 500,000 + 59,000; the salary is not spending.
        val november = tools.getValue("get_spending_summary").execute(mapOf("month" to "2026-11"))
        assertEquals(2_974_000L, november["totalSpentVnd"])

        assertEquals("month must look like 2026-12.", tools.getValue("list_transactions").validate(mapOf("month" to "December")))
        val transfer = tools.getValue(FinanceTools.TRANSFER)
        assertTrue(transfer.movesMoney)
        assertNull(transfer.validate(mapOf("recipient" to "Lan", "amountVnd" to 200_000L)))
        assertTrue(transfer.validate(mapOf("recipient" to "Lan", "amountVnd" to 0L))!!.contains("between"))
        assertTrue(transfer.validate(mapOf("recipient" to "Lan", "amountVnd" to 50_000_001L))!!.contains("between"))
        assertTrue(transfer.validate(mapOf("recipient" to "Lan", "amountVnd" to 49_000_000L))!!.contains("balance"))
        assertTrue(transfer.validate(mapOf("recipient" to " ", "amountVnd" to 1L))!!.contains("recipient"))
    }
}
