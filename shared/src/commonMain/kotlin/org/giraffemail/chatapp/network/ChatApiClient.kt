package org.giraffemail.chatapp.network

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.serialization.json.Json
import org.giraffemail.chatapp.model.ChatMessage
import org.giraffemail.chatapp.model.ChatRole
import org.giraffemail.chatapp.model.GenerationSettings
import org.giraffemail.chatapp.model.ServerConfig

class ChatApiException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

interface ChatApiService {
    suspend fun checkConnection(config: ServerConfig): Result<List<String>>
    fun streamChatCompletion(
        config: ServerConfig,
        generationSettings: GenerationSettings,
        conversation: List<ChatMessage>,
    ): Flow<StreamEvent>

    fun close()
}

class ChatApiClient(
    private val httpClient: HttpClient = createPlatformHttpClient(),
    private val json: Json = chatApiJson,
) : ChatApiService {

    override suspend fun checkConnection(config: ServerConfig): Result<List<String>> {
        val validationError = config.validateHttps()
        if (validationError != null) {
            return Result.failure(ChatApiException(validationError))
        }

        val baseUrl = config.normalizedBaseUrl()
        return try {
            for (modelsPath in listOf("/v1/models", "/models")) {
                val response = httpClient.get("$baseUrl$modelsPath") {
                    applyAuth(config)
                    header(HttpHeaders.Accept, ContentType.Application.Json.toString())
                }
                when {
                    response.status.isSuccess() -> {
                        val bodyText = response.bodyAsText()
                        val models = runCatching {
                            json.decodeFromString(ModelsResponse.serializer(), bodyText)
                                .data
                                .filter { it.id.isNotBlank() }
                                .sortedByDescending { it.status?.value.equals("loaded", ignoreCase = true) }
                                .map { it.id }
                        }.getOrDefault(emptyList())
                        return Result.success(models)
                    }

                    response.status == HttpStatusCode.NotFound -> continue
                    else -> return Result.failure(ChatApiException(formatHttpError(response)))
                }
            }

            // Fallback to /health when neither /v1/models nor /models is exposed
            val healthResponse = httpClient.get("$baseUrl/health") {
                applyAuth(config)
            }
            when {
                healthResponse.status.isSuccess() -> Result.success(emptyList())
                // If TLS & HTTPS succeeded but reverse proxy only exposes chatPath, allow connecting
                healthResponse.status == HttpStatusCode.NotFound -> Result.success(emptyList())
                else -> Result.failure(ChatApiException(formatHttpError(healthResponse)))
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(ChatApiException(formatNetworkError(t), t))
        }
    }

    override fun streamChatCompletion(
        config: ServerConfig,
        generationSettings: GenerationSettings,
        conversation: List<ChatMessage>,
    ): Flow<StreamEvent> = flow {
        val validationError = config.validateHttps()
        if (validationError != null) {
            throw ChatApiException(validationError)
        }

        val baseUrl = config.normalizedBaseUrl()
        val chatEndpoint = "$baseUrl${config.normalizedChatPath()}"
        val validMessages = conversation.filter { !it.isError && it.content.isNotBlank() }
        val compactionSummaries = validMessages.filter { it.isCompactionSummary }
        val regularMessages = validMessages.filterNot { it.isCompactionSummary }

        val combinedSystemPrompt = buildString {
            if (generationSettings.systemPrompt.isNotBlank()) {
                append(generationSettings.systemPrompt.trim())
            }
            if (compactionSummaries.isNotEmpty()) {
                if (isNotEmpty()) append("\n\n")
                append("Summary of earlier conversation:\n")
                append(compactionSummaries.joinToString("\n\n") { it.content.trim() })
            }
        }

        val requestMessages = buildList {
            if (combinedSystemPrompt.isNotBlank()) {
                add(ChatMessageDto(role = ChatRole.SYSTEM.apiValue, content = combinedSystemPrompt))
            }
            regularMessages.forEach { msg ->
                add(ChatMessageDto(role = msg.role.apiValue, content = msg.content))
            }
        }

        val requestPayload = ChatCompletionRequest(
            model = generationSettings.model.trim().ifBlank { "default" },
            messages = requestMessages,
            stream = true,
            temperature = generationSettings.temperature,
            topP = generationSettings.topP,
            maxTokens = generationSettings.maxTokens?.takeIf { it > 0 },
        )
        val encodedBody = json.encodeToString(ChatCompletionRequest.serializer(), requestPayload)

        try {
            httpClient.preparePost(chatEndpoint) {
                applyAuth(config)
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Accept, "text/event-stream")
                header(HttpHeaders.CacheControl, "no-cache")
                setBody(encodedBody)
            }.execute { response ->
                if (!response.status.isSuccess()) {
                    throw ChatApiException(formatHttpError(response))
                }

                val channel = response.bodyAsChannel()
                while (currentCoroutineContext().isActive) {
                    val line = channel.readLine() ?: break
                    when (val event = SseLineParser.parseLine(line, json)) {
                        is StreamEvent.Delta -> emit(event)
                        StreamEvent.Done -> {
                            emit(StreamEvent.Done)
                            break
                        }
                        null -> Unit
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: ChatApiException) {
            throw e
        } catch (t: Throwable) {
            throw ChatApiException(formatNetworkError(t), t)
        }
    }

    override fun close() {
        httpClient.close()
    }

    private fun io.ktor.client.request.HttpRequestBuilder.applyAuth(config: ServerConfig) {
        val key = config.apiKey.trim()
        if (key.isNotEmpty()) {
            header(HttpHeaders.Authorization, "Bearer $key")
        }
    }

    private suspend fun formatHttpError(response: HttpResponse): String {
        val statusCode = response.status.value
        val statusDesc = response.status.description.trim()
        val statusLabel = if (statusDesc.isNotEmpty()) "HTTP $statusCode $statusDesc" else "HTTP $statusCode"
        val rawBody = runCatching { response.bodyAsText() }.getOrDefault("").trim()
        val parsedMessage = runCatching {
            json.decodeFromString(ApiErrorEnvelope.serializer(), rawBody).error?.message
        }.getOrNull()?.takeIf { it.isNotBlank() }

        val detail = parsedMessage ?: rawBody.take(240).takeIf { it.isNotBlank() }
        return when (statusCode) {
            401, 403 -> "Authentication failed ($statusLabel). Check your API key." +
                if (detail != null) " ($detail)" else ""
            503 -> "Server is busy or still loading the model ($statusLabel)." +
                if (detail != null) " ($detail)" else ""
            else -> if (detail != null) {
                "Server error ($statusLabel): $detail"
            } else {
                "Server error ($statusLabel)."
            }
        }
    }

    private fun formatNetworkError(t: Throwable): String {
        val name = t::class.simpleName.orEmpty()
        val msg = t.message.orEmpty()
        return when {
            name.contains("SSL", ignoreCase = true) ||
                name.contains("Certificate", ignoreCase = true) ||
                msg.contains("PKIX", ignoreCase = true) ||
                msg.contains("CertPath", ignoreCase = true) ||
                msg.contains("handshake", ignoreCase = true) ->
                "TLS certificate verification failed: ${msg.ifBlank { name }}. Ensure the server hostname matches its trusted TLS certificate."

            name.contains("UnknownHost", ignoreCase = true) ->
                "Could not resolve server hostname: ${msg.ifBlank { name }}."

            name.contains("Connect", ignoreCase = true) || msg.contains("refused", ignoreCase = true) ->
                "Could not connect to server: ${msg.ifBlank { name }}."

            name.contains("Timeout", ignoreCase = true) ->
                "Connection timed out: ${msg.ifBlank { name }}."

            else -> msg.ifBlank { "Network error ($name)" }
        }
    }
}
