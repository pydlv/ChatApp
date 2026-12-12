package org.giraffemail.chatapp

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.giraffemail.chatapp.model.ChatMessage
import org.giraffemail.chatapp.model.ChatRole
import org.giraffemail.chatapp.model.GenerationSettings
import org.giraffemail.chatapp.model.ServerConfig
import org.giraffemail.chatapp.network.ChatApiClient
import org.giraffemail.chatapp.network.ChatApiException
import org.giraffemail.chatapp.network.SseLineParser
import org.giraffemail.chatapp.network.StreamEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatApiClientTest {

    @Test
    fun rejectsNonHttpsUrls() = runTest {
        val mockEngine = MockEngine { error("Should not send request for plain HTTP URL") }
        val client = ChatApiClient(httpClient = HttpClient(mockEngine))

        val result = client.checkConnection(ServerConfig(baseUrl = "http://api.example.com"))
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("https://", ignoreCase = true) == true)

        assertFailsWith<ChatApiException> {
            client.streamChatCompletion(
                config = ServerConfig(baseUrl = "http://api.example.com"),
                generationSettings = GenerationSettings(),
                conversation = listOf(ChatMessage("1", ChatRole.USER, "hi")),
            ).toList()
        }
    }

    @Test
    fun checkConnectionFetchesModelsWithBearerTokenAndPrioritizesLoaded() = runTest {
        var capturedAuthHeader: String? = null
        var capturedPath: String? = null
        val mockEngine = MockEngine { request ->
            capturedAuthHeader = request.headers[HttpHeaders.Authorization]
            capturedPath = request.url.encodedPath
            respond(
                content = """
                    {
                      "data": [
                        {"id": "model-a", "status": {"value": "unloaded"}},
                        {"id": "model-b", "status": {"value": "loaded"}}
                      ]
                    }
                """.trimIndent(),
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
            )
        }
        val client = ChatApiClient(httpClient = HttpClient(mockEngine))
        val config = ServerConfig(
            baseUrl = "https://api.example.com:8443/",
            apiKey = "test-secret-key",
        )

        val result = client.checkConnection(config)
        assertTrue(result.isSuccess)
        assertEquals("Bearer test-secret-key", capturedAuthHeader)
        assertEquals("/v1/models", capturedPath)
        assertEquals(listOf("model-b", "model-a"), result.getOrThrow())
    }

    @Test
    fun streamsSseDeltasAndCompletionFromCustomChatPath() = runTest {
        var capturedPath: String? = null
        val ssePayload = buildString {
            appendLine("""data: {"choices":[{"delta":{"role":"assistant"}}]}""")
            appendLine()
            appendLine("""data: {"choices":[{"delta":{"reasoning_content":"Thinking..."}}]}""")
            appendLine("""data: {"choices":[{"delta":{"content":"Hello "}}]}""")
            appendLine("""data: {"choices":[{"delta":{"content":"world!"}}]}""")
            appendLine("data: [DONE]")
        }
        val mockEngine = MockEngine { request ->
            capturedPath = request.url.encodedPath
            respond(
                content = ssePayload,
                status = HttpStatusCode.OK,
                headers = headersOf(HttpHeaders.ContentType, "text/event-stream"),
            )
        }
        val client = ChatApiClient(httpClient = HttpClient(mockEngine))
        val events = client.streamChatCompletion(
            config = ServerConfig(
                baseUrl = "https://api.example.com",
                chatPath = "/chat/completions",
            ),
            generationSettings = GenerationSettings(
                model = "model-a",
                systemPrompt = "Be concise.",
                temperature = 0.4f,
            ),
            conversation = listOf(
                ChatMessage("c1", ChatRole.SYSTEM, "Earlier summary", isCompactionSummary = true),
                ChatMessage("u1", ChatRole.USER, "Hi"),
            ),
        ).toList()

        assertEquals("/chat/completions", capturedPath)
        assertEquals(
            listOf(
                StreamEvent.Delta(content = "", reasoning = "Thinking..."),
                StreamEvent.Delta(content = "Hello ", reasoning = ""),
                StreamEvent.Delta(content = "world!", reasoning = ""),
                StreamEvent.Done,
            ),
            events,
        )
    }

    @Test
    fun sseParserIgnoresCommentsAndBlankLines() {
        assertNull(SseLineParser.parseLine(""))
        assertNull(SseLineParser.parseLine(": keep-alive"))
        assertNull(SseLineParser.parseLine("event: ping"))
        assertEquals(StreamEvent.Done, SseLineParser.parseLine("data: [DONE]"))
    }
}
