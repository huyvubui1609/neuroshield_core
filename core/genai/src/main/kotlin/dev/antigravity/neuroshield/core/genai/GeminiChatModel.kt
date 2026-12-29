package dev.antigravity.neuroshield.core.genai

import dev.antigravity.neuroshield.core.common.domain.DefaultDispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.DispatcherProvider
import dev.antigravity.neuroshield.core.common.domain.ShieldError
import dev.antigravity.neuroshield.core.common.domain.ShieldResult
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.coroutines.cancellation.CancellationException

/** [ChatModel] over the Gemini API's `generateContent` REST call, with function calling. */
object GeminiChatModel {
    const val DEFAULT_MODEL: String = "gemini-3.5-flash-lite"

    /**
     * [apiKey] goes out in a request header. A key that ships inside an APK can be extracted, so this is
     * for demos; a production app should call its own server, which holds the key.
     */
    fun create(
        apiKey: String,
        modelId: String = DEFAULT_MODEL,
        dispatcherProvider: DispatcherProvider = DefaultDispatcherProvider()
    ): ChatModel = GeminiChatModelImpl(apiKey, modelId, dispatcherProvider, UrlConnectionTransport)
}

internal class HttpResponse(val code: Int, val body: ByteArray)

internal fun interface HttpTransport {
    fun post(url: String, apiKey: String, body: ByteArray): HttpResponse
}

internal object UrlConnectionTransport : HttpTransport {
    override fun post(url: String, apiKey: String, body: ByteArray): HttpResponse {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 30_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.setRequestProperty("x-goog-api-key", apiKey)
            connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            return HttpResponse(code, stream?.use { it.readBytes() } ?: ByteArray(0))
        } finally {
            connection.disconnect()
        }
    }
}

internal class GeminiChatModelImpl(
    private val apiKey: String,
    private val modelId: String,
    private val dispatcherProvider: DispatcherProvider,
    private val transport: HttpTransport
) : ChatModel {

    override suspend fun generate(
        systemPrompt: String,
        turns: List<Turn>,
        tools: List<Tool>
    ): ShieldResult<ModelReply> = withContext(dispatcherProvider.io) {
        val request = requestJson(systemPrompt, turns, tools).toString().toByteArray()
        var response: HttpResponse? = null
        try {
            val start = System.nanoTime()
            response = transport.post("$BASE_URL/$modelId:generateContent", apiKey, request)
            val latencyMs = (System.nanoTime() - start) / 1_000_000f
            parse(response.code, String(response.body), latencyMs)
        } catch (c: CancellationException) {
            throw c
        } catch (e: Exception) {
            ShieldResult.Failure(
                ShieldError.GenAiError.ModelRequestFailed(0, "Could not reach the Gemini API: ${e.message}", e)
            )
        } finally {
            // The request and the response carry the user's data. The Strings built from them cannot
            // be cleared on the JVM; these buffers can.
            request.fill(0)
            response?.body?.fill(0)
        }
    }

    private fun requestJson(systemPrompt: String, turns: List<Turn>, tools: List<Tool>): JSONObject {
        val contents = JSONArray()
        // Tool calls of a turn that another backend produced have no Gemini thought signature, so that
        // turn and its results are replayed as plain text.
        var foreignCalls = false
        for (turn in turns) {
            when (turn) {
                is Turn.User -> contents.put(content("user", JSONObject().put("text", turn.text)))
                is Turn.Model -> {
                    foreignCalls = turn.providerState == null && turn.toolCalls.isNotEmpty()
                    contents.put(
                        when {
                            turn.providerState != null -> JSONObject(turn.providerState)
                            foreignCalls -> content("model", JSONObject().put("text", turn.toolCalls.joinToString("\n") {
                                "[called ${it.name} with ${JSONObject(it.arguments)}]"
                            }))
                            else -> content("model", JSONObject().put("text", turn.text))
                        }
                    )
                }
                is Turn.ToolResults -> {
                    val parts = JSONArray()
                    for (result in turn.results) {
                        val output = JSONObject(result.output)
                        if (foreignCalls) {
                            parts.put(JSONObject().put("text", "[${result.call.name} returned $output]"))
                        } else {
                            val functionResponse = JSONObject().put("name", result.call.name).put("response", output)
                            if (result.call.id.isNotEmpty()) functionResponse.put("id", result.call.id)
                            parts.put(JSONObject().put("functionResponse", functionResponse))
                        }
                    }
                    contents.put(JSONObject().put("role", "user").put("parts", parts))
                }
            }
        }

        val request = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", contents)
        if (tools.isNotEmpty()) {
            val declarations = JSONArray()
            for (tool in tools) {
                val declaration = JSONObject().put("name", tool.name).put("description", tool.description)
                if (tool.parameters.isNotEmpty()) {
                    val properties = JSONObject()
                    for (parameter in tool.parameters) {
                        properties.put(
                            parameter.name,
                            JSONObject().put("type", parameter.type.name.lowercase()).put("description", parameter.description)
                        )
                    }
                    declaration.put(
                        "parameters",
                        JSONObject().put("type", "object").put("properties", properties)
                            .put("required", JSONArray(tool.parameters.filter { it.required }.map { it.name }))
                    )
                }
                declarations.put(declaration)
            }
            request.put("tools", JSONArray().put(JSONObject().put("functionDeclarations", declarations)))
        }
        return request
    }

    private fun content(role: String, part: JSONObject) =
        JSONObject().put("role", role).put("parts", JSONArray().put(part))

    private fun parse(code: Int, body: String, latencyMs: Float): ShieldResult<ModelReply> {
        val json = try {
            JSONObject(body)
        } catch (e: Exception) {
            return failure(code, "The Gemini API returned HTTP $code with a body that is not JSON")
        }
        if (code !in 200..299) {
            val error = json.optJSONObject("error")
            return failure(code, "Gemini API error $code ${error?.optString("status").orEmpty()}: ${error?.optString("message").orEmpty()}")
        }
        json.optJSONObject("promptFeedback")?.optString("blockReason")?.takeIf { it.isNotEmpty() }?.let {
            return failure(code, "The Gemini API blocked the prompt: $it")
        }
        val candidate = json.optJSONArray("candidates")?.optJSONObject(0)
            ?: return failure(code, "The Gemini API returned no candidate")
        val content = candidate.optJSONObject("content")
        val parts = content?.optJSONArray("parts") ?: JSONArray()

        val text = StringBuilder()
        val calls = ArrayList<ToolCall>()
        for (i in 0 until parts.length()) {
            val part = parts.getJSONObject(i)
            part.optJSONObject("functionCall")?.let { call ->
                val args = call.optJSONObject("args") ?: JSONObject()
                calls += ToolCall(
                    id = call.optString("id"),
                    name = call.optString("name"),
                    arguments = args.keys().asSequence().associateWith { key -> args.opt(key).takeUnless { it == JSONObject.NULL } }
                )
            }
            if (part.has("text") && !part.optBoolean("thought")) text.append(part.optString("text"))
        }
        if (text.isEmpty() && calls.isEmpty()) {
            return failure(code, "The Gemini API returned an empty answer (${candidate.optString("finishReason")})")
        }
        return ShieldResult.Success(
            ModelReply(Turn.Model(text.toString(), calls, content?.toString()), "Gemini API ($modelId)", latencyMs)
        )
    }

    private fun failure(code: Int, message: String) =
        ShieldResult.Failure(ShieldError.GenAiError.ModelRequestFailed(code, message))

    private companion object {
        const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    }
}
