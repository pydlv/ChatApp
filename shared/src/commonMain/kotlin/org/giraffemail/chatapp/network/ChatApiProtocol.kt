package org.giraffemail.chatapp.network

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@OptIn(ExperimentalSerializationApi::class)
val chatApiJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

@Serializable
data class ChatMessageDto(
    val role: String,
    val content: String,
)

@Serializable
data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessageDto>,
    val stream: Boolean = true,
    val temperature: Float? = null,
    @SerialName("top_p")
    val topP: Float? = null,
    @SerialName("max_tokens")
    val maxTokens: Int? = null,
)

@Serializable
data class ChatCompletionChunk(
    val id: String? = null,
    val model: String? = null,
    val choices: List<ChunkChoice> = emptyList(),
)

@Serializable
data class ChunkChoice(
    val index: Int = 0,
    val delta: ChunkDelta? = null,
    @SerialName("finish_reason")
    val finishReason: String? = null,
)

@Serializable
data class ChunkDelta(
    val role: String? = null,
    val content: String? = null,
    @SerialName("reasoning_content")
    val reasoningContent: String? = null,
)

@Serializable
data class ModelsResponse(
    val data: List<ModelInfo> = emptyList(),
)

@Serializable
data class ModelInfo(
    val id: String,
    @SerialName("owned_by")
    val ownedBy: String? = null,
    val status: ModelStatus? = null,
)

@Serializable
data class ModelStatus(
    val value: String? = null,
)

@Serializable
data class HealthResponse(
    val status: String = "ok",
)

@Serializable
data class ApiErrorEnvelope(
    val error: ApiErrorBody? = null,
)

@Serializable
data class ApiErrorBody(
    val message: String? = null,
    val type: String? = null,
)

sealed interface StreamEvent {
    data class Delta(
        val content: String = "",
        val reasoning: String = "",
    ) : StreamEvent

    data object Done : StreamEvent
}

object SseLineParser {
    fun parseLine(line: String, json: Json = chatApiJson): StreamEvent? {
        val trimmed = line.trim()
        if (trimmed.isEmpty() || trimmed.startsWith(":")) {
            return null
        }
        if (!trimmed.startsWith("data:")) {
            return null
        }

        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty()) {
            return null
        }
        if (payload == "[DONE]") {
            return StreamEvent.Done
        }

        val chunk = runCatching {
            json.decodeFromString(ChatCompletionChunk.serializer(), payload)
        }.getOrNull() ?: return null

        val choice = chunk.choices.firstOrNull() ?: return null
        val content = choice.delta?.content.orEmpty()
        val reasoning = choice.delta?.reasoningContent.orEmpty()

        if (content.isEmpty() && reasoning.isEmpty()) {
            return null
        }

        return StreamEvent.Delta(content = content, reasoning = reasoning)
    }
}
