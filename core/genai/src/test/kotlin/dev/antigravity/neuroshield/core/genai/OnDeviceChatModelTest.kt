package dev.antigravity.neuroshield.core.genai

import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class OnDeviceChatModelTest {

    private class FakeLlm(private val ready: Boolean = true, private val answer: String = "") : OnDeviceLlm {
        val prompts = ArrayList<String>()
        var failure: Exception? = null
        override suspend fun isReady() = ready
        override suspend fun generate(prompt: String): String {
            prompts += prompt
            failure?.let { throw it }
            return answer
        }
    }

    private class FixedModel(private val result: ShieldResult<ModelReply>) : ChatModel {
        var calls = 0
        override suspend fun generate(systemPrompt: String, turns: List<Turn>, tools: List<Tool>): ShieldResult<ModelReply> {
            calls++
            return result
        }
    }

    private fun reply(backend: String) = ShieldResult.Success(ModelReply(Turn.Model("hi", emptyList()), backend, 1f))
    private val unavailable = ShieldResult.Failure(ShieldError.GenAiError.ModelUnavailable("no model"))

    private val transfer = Tool(
        name = "transfer_money",
        description = "Moves money",
        parameters = listOf(
            ToolParameter("recipient", ParameterType.STRING, "Who receives the money"),
            ToolParameter("memo", ParameterType.STRING, "Note", required = false)
        ),
        outputFields = setOf("status"),
        execute = { emptyMap() }
    )

    // --- Prompt protocol ---

    @Test
    fun promptListsTheToolsTheProtocolAndTheWholeConversation() {
        val call = ToolCall("", "transfer_money", mapOf("recipient" to "Bob"))
        val prompt = NanoPrompt.render(
            "You are a finance assistant.",
            listOf(
                Turn.User("send money to Bob"),
                Turn.Model("", listOf(call)),
                Turn.ToolResults(listOf(ToolResult(call, mapOf("status" to "completed")))),
                Turn.Model("Done.", emptyList()),
                Turn.User("thanks")
            ),
            listOf(transfer)
        )

        assertTrue(prompt.startsWith("You are a finance assistant."))
        assertTrue(prompt.contains("- transfer_money(recipient: string (Who receives the money), memo: string, optional (Note)): Moves money"))
        assertTrue(prompt.contains("{\"tool\": \"<name>\", \"args\": {}}"))
        val conversation = prompt.substringAfter("plain text.").trim().lines()
        assertEquals(
            listOf(
                "User: send money to Bob",
                "Assistant called transfer_money {\"recipient\":\"Bob\"}",
                "Tool transfer_money returned: {\"status\":\"completed\"}",
                "Assistant: Done.",
                "User: thanks",
                "Assistant:"
            ),
            conversation
        )
    }

    @Test
    fun aJsonObjectWithAToolNameIsAToolCall() {
        val turn = NanoPrompt.parse("```json\n{\"tool\": \"transfer_money\", \"args\": {\"recipient\": \"Bob\", \"amountVnd\": 5000}}\n```")

        val call = turn.toolCalls.single()
        assertEquals("transfer_money", call.name)
        assertEquals("Bob", call.arguments["recipient"])
        assertEquals(5000L, (call.arguments["amountVnd"] as Number).toLong())
        assertEquals("", turn.text)
    }

    @Test
    fun anythingElseIsTheAnswer() {
        assertEquals("You spent 45,000 VND.", NanoPrompt.parse("  You spent 45,000 VND.\n").text)
        assertTrue(NanoPrompt.parse("{\"note\": \"not a tool call\"}").toolCalls.isEmpty())
        assertTrue(NanoPrompt.parse("{broken json").toolCalls.isEmpty())
        assertTrue(NanoPrompt.parse("{\"tool\": \"get_balance\"}").toolCalls.single().arguments.isEmpty())
    }

    // --- Nano backend ---

    @Test
    fun nanoAnswersOnDeviceAndSaysSo() = runTest {
        val llm = FakeLlm(answer = "Hello.")

        val reply = (NanoChatModel(llm).generate("s", listOf(Turn.User("hi")), emptyList()) as ShieldResult.Success).data

        assertEquals("Hello.", reply.turn.text)
        assertEquals(OnDeviceChatModel.BACKEND_NAME, reply.backend)
        assertTrue(llm.prompts.single().endsWith("User: hi\nAssistant:"))
    }

    @Test
    fun nanoReportsUnavailableWithoutPromptingAndFailuresAsFailures() = runTest {
        val missing = FakeLlm(ready = false)
        val error = (NanoChatModel(missing).generate("s", emptyList(), emptyList()) as ShieldResult.Failure).error
        assertIs<ShieldError.GenAiError.ModelUnavailable>(error)
        assertTrue(missing.prompts.isEmpty())

        val busy = FakeLlm().apply { failure = IllegalStateException("BUSY") }
        val failed = (NanoChatModel(busy).generate("s", emptyList(), emptyList()) as ShieldResult.Failure).error
        assertIs<ShieldError.GenAiError.ModelRequestFailed>(failed)
    }

    // --- Fallback ---

    @Test
    fun cloudIsNotCalledWhenTheDeviceModelAnswers() = runTest {
        val cloud = FixedModel(reply("cloud"))

        val result = FallbackChatModel(FixedModel(reply("device")), cloud).generate("s", emptyList(), emptyList())

        assertEquals("device", (result as ShieldResult.Success).data.backend)
        assertEquals(0, cloud.calls)
    }

    @Test
    fun cloudAnswersWhenTheDeviceHasNoModelAndTheReplyNamesIt() = runTest {
        val result = FallbackChatModel(FixedModel(unavailable), FixedModel(reply("cloud"))).generate("s", emptyList(), emptyList())

        assertEquals("cloud", (result as ShieldResult.Success).data.backend)
    }

    @Test
    fun aFailedDeviceAnswerIsNotSilentlySentToTheCloud() = runTest {
        val cloud = FixedModel(reply("cloud"))
        val failing = FixedModel(ShieldResult.Failure(ShieldError.GenAiError.ModelRequestFailed(0, "BUSY")))

        val result = FallbackChatModel(failing, cloud).generate("s", emptyList(), emptyList())

        assertTrue(result.isFailure())
        assertEquals(0, cloud.calls)
    }

    @Test
    fun withoutAFallbackTheUnavailableErrorIsReturned() = runTest {
        val result = FallbackChatModel(FixedModel(unavailable), null).generate("s", emptyList(), emptyList())

        assertIs<ShieldError.GenAiError.ModelUnavailable>((result as ShieldResult.Failure).error)
    }
}
