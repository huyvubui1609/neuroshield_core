package dev.antigravity.neuroshield.core.genai

import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class GeminiChatModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    private class FakeTransport(private val code: Int, body: String) : HttpTransport {
        val responseBody = body.toByteArray()
        lateinit var url: String
        lateinit var apiKey: String
        lateinit var requestBytes: ByteArray
        lateinit var request: JSONObject

        override fun post(url: String, apiKey: String, body: ByteArray): HttpResponse {
            this.url = url
            this.apiKey = apiKey
            requestBytes = body
            request = JSONObject(String(body))
            return HttpResponse(code, responseBody)
        }
    }

    private fun model(transport: HttpTransport) = GeminiChatModelImpl(
        "test-key",
        "gemini-test",
        DefaultDispatcherProvider(dispatcher, dispatcher, dispatcher, dispatcher, dispatcher),
        transport
    )

    private val transfer = Tool(
        name = "transfer_money",
        description = "Moves money",
        parameters = listOf(
            ToolParameter("recipient", ParameterType.STRING, "Who receives the money"),
            ToolParameter("amountVnd", ParameterType.INTEGER, "Amount in VND"),
            ToolParameter("memo", ParameterType.STRING, "Optional memo", required = false)
        ),
        outputFields = setOf("status"),
        execute = { emptyMap() }
    )
    private val balance = Tool("get_balance", "Reads the balance", outputFields = setOf("balanceVnd"), execute = { emptyMap() })

    private val functionCallResponse = """
        {"candidates":[{"content":{"role":"model","parts":[
            {"text":"Let me do that."},
            {"functionCall":{"id":"call-7","name":"transfer_money","args":{"recipient":"Bob","amountVnd":250000}},"thoughtSignature":"sig-abc"}
        ]},"finishReason":"STOP"}]}
    """.trimIndent()

    @Test
    fun requestCarriesTheSystemPromptTheToolsAndTheKeyInAHeaderOnly() = scope.runTest {
        val transport = FakeTransport(200, """{"candidates":[{"content":{"role":"model","parts":[{"text":"Hi"}]}}]}""")

        val result = model(transport).generate("Be brief.", listOf(Turn.User("hello")), listOf(transfer, balance))

        assertEquals("https://generativelanguage.googleapis.com/v1beta/models/gemini-test:generateContent", transport.url)
        assertEquals("test-key", transport.apiKey)
        val request = transport.request
        assertTrue(!request.toString().contains("test-key"))
        assertEquals("Be brief.", request.getJSONObject("systemInstruction").getJSONArray("parts").getJSONObject(0).getString("text"))
        assertEquals("user", request.getJSONArray("contents").getJSONObject(0).getString("role"))

        val declarations = request.getJSONArray("tools").getJSONObject(0).getJSONArray("functionDeclarations")
        val parameters = declarations.getJSONObject(0).getJSONObject("parameters")
        assertEquals("object", parameters.getString("type"))
        assertEquals("integer", parameters.getJSONObject("properties").getJSONObject("amountVnd").getString("type"))
        val required = parameters.getJSONArray("required")
        assertEquals(listOf("recipient", "amountVnd"), (0 until required.length()).map { required.getString(it) })
        assertTrue(!declarations.getJSONObject(1).has("parameters"), "a tool without parameters declares none")

        val reply = (result as ShieldResult.Success).data
        assertEquals("Hi", reply.turn.text)
        assertEquals("Gemini API (gemini-test)", reply.backend)
    }

    @Test
    fun functionCallIsParsedAndTheModelTurnIsKeptVerbatimForTheNextRequest() = scope.runTest {
        val first = FakeTransport(200, functionCallResponse)
        val reply = (model(first).generate("s", listOf(Turn.User("send 250000 to Bob")), listOf(transfer)) as ShieldResult.Success).data

        val call = reply.turn.toolCalls.single()
        assertEquals("call-7", call.id)
        assertEquals("transfer_money", call.name)
        assertEquals("Bob", call.arguments["recipient"])
        assertEquals(250000L, (call.arguments["amountVnd"] as Number).toLong())
        assertEquals("Let me do that.", reply.turn.text)

        // Next request: the model turn goes back as received, thought signature included, and the
        // result is a functionResponse in a user turn that repeats the call id.
        val second = FakeTransport(200, """{"candidates":[{"content":{"role":"model","parts":[{"text":"Sent."}]}}]}""")
        val turns = listOf(
            Turn.User("send 250000 to Bob"),
            reply.turn,
            Turn.ToolResults(listOf(ToolResult(call, mapOf("status" to "completed"))))
        )
        model(second).generate("s", turns, listOf(transfer))

        val contents = second.request.getJSONArray("contents")
        val echoed = contents.getJSONObject(1)
        assertEquals("model", echoed.getString("role"))
        assertEquals("sig-abc", echoed.getJSONArray("parts").getJSONObject(1).getString("thoughtSignature"))
        val result = contents.getJSONObject(2)
        assertEquals("user", result.getString("role"))
        val functionResponse = result.getJSONArray("parts").getJSONObject(0).getJSONObject("functionResponse")
        assertEquals("call-7", functionResponse.getString("id"))
        assertEquals("transfer_money", functionResponse.getString("name"))
        assertEquals("completed", functionResponse.getJSONObject("response").getString("status"))
    }

    @Test
    fun toolCallsFromAnotherBackendAreReplayedAsTextBecauseTheyHaveNoSignature() = scope.runTest {
        val transport = FakeTransport(200, """{"candidates":[{"content":{"role":"model","parts":[{"text":"ok"}]}}]}""")
        val call = ToolCall("", "get_balance", emptyMap())
        val turns = listOf(
            Turn.User("balance?"),
            Turn.Model("", listOf(call)), // no providerState: produced by a different backend
            Turn.ToolResults(listOf(ToolResult(call, mapOf("balanceVnd" to 1000))))
        )

        model(transport).generate("s", turns, listOf(balance))

        val contents = transport.request.getJSONArray("contents")
        assertTrue(contents.getJSONObject(1).getJSONArray("parts").getJSONObject(0).getString("text").contains("get_balance"))
        val resultPart = contents.getJSONObject(2).getJSONArray("parts").getJSONObject(0)
        assertTrue(!resultPart.has("functionResponse"))
        assertTrue(resultPart.getString("text").contains("1000"))
    }

    @Test
    fun requestAndResponseBuffersAreZeroedAfterTheCall() = scope.runTest {
        val transport = FakeTransport(200, functionCallResponse)

        model(transport).generate("s", listOf(Turn.User("my salary is 30000000")), listOf(transfer))

        assertTrue(transport.requestBytes.isNotEmpty() && transport.requestBytes.all { it == 0.toByte() })
        assertTrue(transport.responseBody.all { it == 0.toByte() })
    }

    @Test
    fun buffersAreZeroedWhenTheCallFails() = scope.runTest {
        lateinit var captured: ByteArray
        val transport = HttpTransport { _, _, body -> captured = body; throw java.io.IOException("no route to host") }

        val result = model(transport).generate("s", listOf(Turn.User("hello")), emptyList())

        val error = (result as ShieldResult.Failure).error
        assertIs<ShieldError.GenAiError.ModelRequestFailed>(error)
        assertEquals(0, error.statusCode)
        assertTrue(captured.all { it == 0.toByte() })
    }

    @Test
    fun apiErrorsBlockedPromptsAndEmptyAnswersBecomeFailures() = scope.runTest {
        suspend fun failure(code: Int, body: String): ShieldError.GenAiError.ModelRequestFailed {
            val result = model(FakeTransport(code, body)).generate("s", listOf(Turn.User("hello")), emptyList())
            return (result as ShieldResult.Failure).error as ShieldError.GenAiError.ModelRequestFailed
        }

        val quota = failure(429, """{"error":{"code":429,"message":"Quota exceeded","status":"RESOURCE_EXHAUSTED"}}""")
        assertEquals(429, quota.statusCode)
        assertTrue(quota.message.contains("RESOURCE_EXHAUSTED") && quota.message.contains("Quota exceeded"))

        assertTrue(failure(200, """{"promptFeedback":{"blockReason":"SAFETY"}}""").message.contains("SAFETY"))
        assertTrue(failure(200, """{"candidates":[{"finishReason":"MAX_TOKENS"}]}""").message.contains("MAX_TOKENS"))
        assertTrue(failure(200, """{"candidates":[]}""").message.contains("no candidate"))
        assertTrue(failure(502, "<html>Bad Gateway</html>").message.contains("502"))
    }

    /** Opt-in check against the real endpoint: an invalid key must come back as the API's own error. */
    @Test
    fun liveEndpointRejectsAnInvalidKey() = scope.runTest {
        if (System.getenv("NEUROSHIELD_LIVE_TESTS") != "1") return@runTest
        val live = GeminiChatModelImpl(
            "invalid-key-for-test",
            GeminiChatModel.DEFAULT_MODEL,
            DefaultDispatcherProvider(dispatcher, dispatcher, dispatcher, dispatcher, dispatcher),
            UrlConnectionTransport
        )

        val error = (live.generate("s", listOf(Turn.User("hello")), listOf(transfer)) as ShieldResult.Failure).error

        println("live Gemini API answer to an invalid key: ${error.message}")
        assertIs<ShieldError.GenAiError.ModelRequestFailed>(error)
        assertTrue(error.statusCode in 400..499, "expected a 4xx, got ${error.statusCode}: ${error.message}")
    }
}
