package org.giraffemail.chatapp.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Serializable
enum class ChatRole(val apiValue: String) {
    SYSTEM("system"),
    USER("user"),
    ASSISTANT("assistant"),
}

@Immutable
@Serializable
data class ChatMessage(
    val id: String,
    val role: ChatRole,
    val content: String,
    val reasoningContent: String = "",
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
    val isCompactionSummary: Boolean = false,
    val compactedMessageCount: Int = 0,
)

@Immutable
@Serializable
data class GenerationSettings(
    val model: String = "",
    val systemPrompt: String = "You are a helpful AI assistant.",
    val temperature: Float = 0.7f,
    val topP: Float = 0.95f,
    val maxTokens: Int? = null,
)

@Immutable
@Serializable
data class ChatSession(
    val id: String,
    val title: String = DEFAULT_CHAT_TITLE,
    val messages: List<ChatMessage> = emptyList(),
    val generationSettings: GenerationSettings = GenerationSettings(),
    val createdAtMillis: Long = 0L,
    val updatedAtMillis: Long = 0L,
) {
    companion object {
        const val DEFAULT_CHAT_TITLE: String = "New Chat"
    }
}

@Immutable
@Serializable
data class ServerConfig(
    val baseUrl: String = "https://localhost:8443",
    val chatPath: String = "/v1/chat/completions",
    val apiKey: String = "",
    val defaultGenerationSettings: GenerationSettings = GenerationSettings(),
) {
    fun normalizedBaseUrl(): String = baseUrl.trim().trimEnd('/')

    fun normalizedChatPath(): String {
        val cleaned = chatPath.trim()
        if (cleaned.isEmpty()) return "/v1/chat/completions"
        return if (cleaned.startsWith("/")) cleaned else "/$cleaned"
    }

    fun validateHttps(): String? {
        val trimmed = normalizedBaseUrl()
        if (trimmed.isBlank()) {
            return "Server URL cannot be empty."
        }
        if (!trimmed.startsWith("https://", ignoreCase = true)) {
            return "Server URL must start with https:// (TLS is required)."
        }
        val afterScheme = trimmed.substringAfter("://")
        if (afterScheme.isBlank() || afterScheme.startsWith("/")) {
            return "Server URL must include a valid host name."
        }
        if (afterScheme.any { it.isWhitespace() }) {
            return "Server URL cannot contain whitespace."
        }
        return null
    }
}

@Serializable
data class PersistedAppData(
    val version: Int = 1,
    val serverConfig: ServerConfig = ServerConfig(),
    val chats: List<ChatSession> = emptyList(),
    val activeChatId: String? = null,
)

sealed interface ServerStatus {
    data object Idle : ServerStatus
    data object Checking : ServerStatus
    data class Connected(val models: List<String>) : ServerStatus
    data class Error(val message: String) : ServerStatus
}

enum class AppScreen {
    CHAT,
    DEFAULT_GENERATION_SETTINGS,
}

@Immutable
data class ChatUiState(
    val chats: List<ChatSession> = listOf(ChatSession(id = "default")),
    val activeChatId: String = "default",
    val activeScreen: AppScreen = AppScreen.CHAT,
    val inputText: String = "",
    val generatingChatId: String? = null,
    val compactingChatId: String? = null,
    val serverConfig: ServerConfig = ServerConfig(),
    val serverStatus: ServerStatus = ServerStatus.Idle,
    val availableModels: List<String> = emptyList(),
    val errorMessage: String? = null,
    val statusMessage: String? = null,
    val showServerSettings: Boolean = false,
    val showChatSettings: Boolean = false,
    val storageDescription: String = "",
) {
    val activeChat: ChatSession
        get() = chats.firstOrNull { it.id == activeChatId } ?: chats.first()

    val messages: List<ChatMessage>
        get() = activeChat.messages

    val isGenerating: Boolean
        get() = generatingChatId != null

    val isActiveChatGenerating: Boolean
        get() = generatingChatId == activeChat.id

    val isActiveChatCompacting: Boolean
        get() = compactingChatId == activeChat.id
}
