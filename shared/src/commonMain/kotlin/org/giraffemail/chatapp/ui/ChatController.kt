package org.giraffemail.chatapp.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.giraffemail.chatapp.model.AppScreen
import org.giraffemail.chatapp.model.ChatMessage
import org.giraffemail.chatapp.model.ChatRole
import org.giraffemail.chatapp.model.ChatSession
import org.giraffemail.chatapp.model.ChatUiState
import org.giraffemail.chatapp.model.GenerationSettings
import org.giraffemail.chatapp.model.PersistedAppData
import org.giraffemail.chatapp.model.ServerConfig
import org.giraffemail.chatapp.model.ServerStatus
import org.giraffemail.chatapp.network.ChatApiClient
import org.giraffemail.chatapp.network.ChatApiService
import org.giraffemail.chatapp.network.StreamEvent
import org.giraffemail.chatapp.platform.currentTimeMillis
import org.giraffemail.chatapp.platform.generateUniqueId
import org.giraffemail.chatapp.storage.AppDataStore
import org.giraffemail.chatapp.storage.InMemoryAppDataStore

class ChatController(
    private val service: ChatApiService = ChatApiClient(),
    private val dataStore: AppDataStore = InMemoryAppDataStore(),
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val clock: () -> Long = ::currentTimeMillis,
    private val idGenerator: () -> String = ::generateUniqueId,
) {
    private val _uiState: MutableStateFlow<ChatUiState>
    val uiState: StateFlow<ChatUiState>

    private var generationJob: Job? = null
    private var compactionJob: Job? = null
    private var connectionJob: Job? = null

    init {
        val loaded = dataStore.load()
        val now = clock()
        val sanitizedChats = loaded.chats
            .map { session ->
                session.copy(
                    messages = session.messages.map { msg ->
                        if (msg.isStreaming) msg.copy(isStreaming = false) else msg
                    },
                )
            }
            .sortedByDescending { it.updatedAtMillis }
            .ifEmpty {
                listOf(
                    ChatSession(
                        id = idGenerator(),
                        title = ChatSession.DEFAULT_CHAT_TITLE,
                        generationSettings = loaded.serverConfig.defaultGenerationSettings,
                        createdAtMillis = now,
                        updatedAtMillis = now,
                    ),
                )
            }

        val resolvedActiveId = loaded.activeChatId
            ?.takeIf { id -> sanitizedChats.any { it.id == id } }
            ?: sanitizedChats.first().id

        _uiState = MutableStateFlow(
            ChatUiState(
                chats = sanitizedChats,
                activeChatId = resolvedActiveId,
                serverConfig = loaded.serverConfig,
                storageDescription = dataStore.storageDescription,
            ),
        )
        uiState = _uiState.asStateFlow()
    }

    fun updateInput(text: String) {
        _uiState.update { it.copy(inputText = text) }
    }

    fun createNewChat() {
        val now = clock()
        val defaults = _uiState.value.serverConfig.defaultGenerationSettings
        val fallbackModel = defaults.model.ifBlank {
            _uiState.value.availableModels.firstOrNull().orEmpty()
        }
        val newChat = ChatSession(
            id = idGenerator(),
            title = ChatSession.DEFAULT_CHAT_TITLE,
            generationSettings = defaults.copy(model = fallbackModel),
            createdAtMillis = now,
            updatedAtMillis = now,
        )
        _uiState.update { state ->
            state.copy(
                chats = listOf(newChat) + state.chats,
                activeChatId = newChat.id,
                activeScreen = AppScreen.CHAT,
                inputText = "",
                errorMessage = null,
            )
        }
        persistCurrentState()
    }

    fun selectChat(chatId: String) {
        if (_uiState.value.chats.none { it.id == chatId }) return
        _uiState.update {
            it.copy(
                activeChatId = chatId,
                activeScreen = AppScreen.CHAT,
                errorMessage = null,
            )
        }
        persistCurrentState()
    }

    fun renameChat(chatId: String, newTitle: String) {
        val trimmed = newTitle.trim()
        if (trimmed.isEmpty()) return
        val now = clock()
        _uiState.update { state ->
            state.copy(
                chats = state.chats.map { chat ->
                    if (chat.id == chatId) {
                        chat.copy(title = trimmed, updatedAtMillis = now)
                    } else {
                        chat
                    }
                },
            )
        }
        persistCurrentState()
    }

    fun duplicateChat(chatId: String) {
        val state = _uiState.value
        val source = state.chats.firstOrNull { it.id == chatId } ?: return
        val now = clock()
        val existingTitles = state.chats.map { it.title }.toSet()
        val copyTitle = nextDuplicateTitle(source.title, existingTitles)

        val duplicatedMessages = source.messages.map { msg ->
            val prefix = when {
                msg.isCompactionSummary -> "compacted"
                msg.role == ChatRole.USER -> "user"
                else -> "assistant"
            }
            msg.copy(
                id = "$prefix-${idGenerator()}",
                isStreaming = false,
            )
        }

        val duplicated = ChatSession(
            id = idGenerator(),
            title = copyTitle,
            messages = duplicatedMessages,
            generationSettings = source.generationSettings.copy(),
            createdAtMillis = now,
            updatedAtMillis = now,
        )

        _uiState.update { current ->
            current.copy(
                chats = listOf(duplicated) + current.chats,
                activeChatId = duplicated.id,
                activeScreen = AppScreen.CHAT,
                errorMessage = null,
                statusMessage = "Duplicated \"${source.title}\"",
            )
        }
        persistCurrentState()
    }

    private fun nextDuplicateTitle(sourceTitle: String, existingTitles: Set<String>): String {
        val base = sourceTitle.replace(Regex("""\s+\(Copy(?:\s+\d+)?\)$"""), "").trim()
            .ifBlank { ChatSession.DEFAULT_CHAT_TITLE }
        val firstCandidate = "$base (Copy)"
        if (firstCandidate !in existingTitles) return firstCandidate
        var n = 2
        while ("$base (Copy $n)" in existingTitles) {
            n += 1
        }
        return "$base (Copy $n)"
    }

    fun deleteChat(chatId: String) {
        if (_uiState.value.generatingChatId == chatId) {
            generationJob?.cancel()
            generationJob = null
        }
        if (_uiState.value.compactingChatId == chatId) {
            compactionJob?.cancel()
            compactionJob = null
        }

        val now = clock()
        _uiState.update { state ->
            val remaining = state.chats.filterNot { it.id == chatId }
            val nextChats = remaining.ifEmpty {
                listOf(
                    ChatSession(
                        id = idGenerator(),
                        title = ChatSession.DEFAULT_CHAT_TITLE,
                        generationSettings = state.serverConfig.defaultGenerationSettings,
                        createdAtMillis = now,
                        updatedAtMillis = now,
                    ),
                )
            }
            val nextActiveId = if (state.activeChatId == chatId) {
                nextChats.first().id
            } else {
                state.activeChatId
            }
            state.copy(
                chats = nextChats,
                activeChatId = nextActiveId,
                generatingChatId = if (state.generatingChatId == chatId) null else state.generatingChatId,
                compactingChatId = if (state.compactingChatId == chatId) null else state.compactingChatId,
                errorMessage = null,
            )
        }
        persistCurrentState()
    }

    fun clearActiveChat() {
        val activeId = _uiState.value.activeChat.id
        if (_uiState.value.generatingChatId == activeId) {
            generationJob?.cancel()
            generationJob = null
        }
        if (_uiState.value.compactingChatId == activeId) {
            compactionJob?.cancel()
            compactionJob = null
        }
        val now = clock()
        _uiState.update { state ->
            state.copy(
                chats = state.chats.map { chat ->
                    if (chat.id == activeId) {
                        chat.copy(
                            title = ChatSession.DEFAULT_CHAT_TITLE,
                            messages = emptyList(),
                            updatedAtMillis = now,
                        )
                    } else {
                        chat
                    }
                },
                generatingChatId = if (state.generatingChatId == activeId) null else state.generatingChatId,
                compactingChatId = if (state.compactingChatId == activeId) null else state.compactingChatId,
                errorMessage = null,
            )
        }
        persistCurrentState()
    }

    fun sendMessage(overrideText: String? = null) {
        val state = _uiState.value
        val activeChat = state.activeChat
        if (state.isGenerating || state.compactingChatId == activeChat.id) return

        val prompt = (overrideText ?: state.inputText).trim()
        if (prompt.isEmpty()) return

        val validationError = state.serverConfig.validateHttps()
        if (validationError != null) {
            _uiState.update {
                it.copy(
                    errorMessage = validationError,
                    showServerSettings = true,
                )
            }
            return
        }

        val now = clock()
        val userMessage = ChatMessage(
            id = "user-${idGenerator()}",
            role = ChatRole.USER,
            content = prompt,
        )
        val assistantId = "assistant-${idGenerator()}"
        val assistantPlaceholder = ChatMessage(
            id = assistantId,
            role = ChatRole.ASSISTANT,
            content = "",
            isStreaming = true,
        )

        val historyForRequest = activeChat.messages + userMessage
        val derivedTitle = if (activeChat.title == ChatSession.DEFAULT_CHAT_TITLE && activeChat.messages.isEmpty()) {
            deriveChatTitle(prompt)
        } else {
            activeChat.title
        }

        _uiState.update { current ->
            val updatedChat = current.activeChat.copy(
                title = derivedTitle,
                messages = current.activeChat.messages + userMessage + assistantPlaceholder,
                updatedAtMillis = now,
            )
            current.copy(
                chats = replaceAndSortChats(current.chats, updatedChat),
                inputText = if (overrideText == null) "" else current.inputText,
                generatingChatId = activeChat.id,
                errorMessage = null,
            )
        }
        persistCurrentState()

        startStreaming(
            chatId = activeChat.id,
            serverConfig = state.serverConfig,
            generationSettings = activeChat.generationSettings,
            conversation = historyForRequest,
            assistantId = assistantId,
        )
    }

    fun retryLastMessage() {
        val state = _uiState.value
        val activeChat = state.activeChat
        if (state.isGenerating || state.compactingChatId == activeChat.id) return

        val lastUserIndex = activeChat.messages.indexOfLast { it.role == ChatRole.USER }
        if (lastUserIndex < 0) return

        val now = clock()
        val trimmedHistory = activeChat.messages.subList(0, lastUserIndex + 1)
        val assistantId = "assistant-${idGenerator()}"
        val assistantPlaceholder = ChatMessage(
            id = assistantId,
            role = ChatRole.ASSISTANT,
            content = "",
            isStreaming = true,
        )

        _uiState.update { current ->
            val updatedChat = current.activeChat.copy(
                messages = trimmedHistory + assistantPlaceholder,
                updatedAtMillis = now,
            )
            current.copy(
                chats = replaceAndSortChats(current.chats, updatedChat),
                generatingChatId = activeChat.id,
                errorMessage = null,
            )
        }
        persistCurrentState()

        startStreaming(
            chatId = activeChat.id,
            serverConfig = state.serverConfig,
            generationSettings = activeChat.generationSettings,
            conversation = trimmedHistory,
            assistantId = assistantId,
        )
    }

    private fun startStreaming(
        chatId: String,
        serverConfig: ServerConfig,
        generationSettings: GenerationSettings,
        conversation: List<ChatMessage>,
        assistantId: String,
    ) {
        generationJob?.cancel()
        generationJob = scope.launch {
            try {
                service.streamChatCompletion(serverConfig, generationSettings, conversation).collect { event ->
                    when (event) {
                        is StreamEvent.Delta -> {
                            _uiState.update { current ->
                                current.copy(
                                    chats = current.chats.map { chat ->
                                        if (chat.id != chatId) {
                                            chat
                                        } else {
                                            chat.copy(
                                                messages = chat.messages.map { msg ->
                                                    if (msg.id == assistantId) {
                                                        msg.copy(
                                                            content = msg.content + event.content,
                                                            reasoningContent = msg.reasoningContent + event.reasoning,
                                                        )
                                                    } else {
                                                        msg
                                                    }
                                                },
                                            )
                                        }
                                    },
                                )
                            }
                        }

                        StreamEvent.Done -> Unit
                    }
                }

                val finishedAt = clock()
                _uiState.update { current ->
                    current.copy(
                        generatingChatId = if (current.generatingChatId == chatId) null else current.generatingChatId,
                        serverStatus = if (current.serverStatus is ServerStatus.Idle || current.serverStatus is ServerStatus.Error) {
                            ServerStatus.Connected(current.availableModels)
                        } else {
                            current.serverStatus
                        },
                        chats = current.chats.map { chat ->
                            if (chat.id != chatId) {
                                chat
                            } else {
                                chat.copy(
                                    updatedAtMillis = finishedAt,
                                    messages = chat.messages.map { msg ->
                                        if (msg.id == assistantId) msg.copy(isStreaming = false) else msg
                                    },
                                )
                            }
                        },
                    )
                }
                persistCurrentState()
            } catch (ce: CancellationException) {
                finalizeCancelledStream(chatId, assistantId)
                throw ce
            } catch (t: Throwable) {
                val message = t.message?.takeIf { it.isNotBlank() } ?: "Failed to receive response from server."
                _uiState.update { current ->
                    current.copy(
                        generatingChatId = if (current.generatingChatId == chatId) null else current.generatingChatId,
                        serverStatus = ServerStatus.Error(message),
                        errorMessage = message,
                        chats = current.chats.map { chat ->
                            if (chat.id != chatId) {
                                chat
                            } else {
                                chat.copy(
                                    messages = chat.messages.map { msg ->
                                        if (msg.id == assistantId) {
                                            if (msg.content.isBlank() && msg.reasoningContent.isBlank()) {
                                                msg.copy(
                                                    content = message,
                                                    isStreaming = false,
                                                    isError = true,
                                                )
                                            } else {
                                                msg.copy(isStreaming = false)
                                            }
                                        } else {
                                            msg
                                        }
                                    },
                                )
                            }
                        },
                    )
                }
                persistCurrentState()
            }
        }
    }

    private fun finalizeCancelledStream(chatId: String, assistantId: String) {
        _uiState.update { current ->
            current.copy(
                generatingChatId = if (current.generatingChatId == chatId) null else current.generatingChatId,
                chats = current.chats.map { chat ->
                    if (chat.id != chatId) {
                        chat
                    } else {
                        chat.copy(
                            messages = chat.messages.mapNotNull { msg ->
                                if (msg.id == assistantId) {
                                    if (msg.content.isBlank() && msg.reasoningContent.isBlank()) {
                                        null
                                    } else {
                                        msg.copy(isStreaming = false)
                                    }
                                } else {
                                    msg
                                }
                            },
                        )
                    }
                },
            )
        }
        persistCurrentState()
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
    }

    /**
     * Manually compacts the active chat's conversation history by asking the LLM to summarize
     * older messages into a single compact context block, optionally keeping [keepRecentMessages]
     * of the latest turns verbatim.
     */
    fun compactActiveChat(keepRecentMessages: Int = 2) {
        val state = _uiState.value
        val activeChat = state.activeChat
        if (state.isGenerating || state.compactingChatId != null) return

        val nonErrorMessages = activeChat.messages.filter { !it.isError && it.content.isNotBlank() }
        if (nonErrorMessages.isEmpty()) return

        val validationError = state.serverConfig.validateHttps()
        if (validationError != null) {
            _uiState.update {
                it.copy(
                    errorMessage = validationError,
                    showServerSettings = true,
                )
            }
            return
        }

        val effectiveKeep = if (nonErrorMessages.size > keepRecentMessages && keepRecentMessages > 0) {
            keepRecentMessages
        } else {
            0
        }
        val toSummarize = nonErrorMessages.dropLast(effectiveKeep)
        val retainedTail = nonErrorMessages.takeLast(effectiveKeep)
        val totalCompactedCount = toSummarize.sumOf { msg ->
            if (msg.isCompactionSummary && msg.compactedMessageCount > 0) msg.compactedMessageCount else 1
        }

        val transcript = buildString {
            toSummarize.forEach { msg ->
                val label = when {
                    msg.isCompactionSummary -> "Previous Summary"
                    msg.role == ChatRole.USER -> "User"
                    msg.role == ChatRole.ASSISTANT -> "Assistant"
                    else -> "System"
                }
                append(label)
                append(": ")
                appendLine(msg.content.trim())
                appendLine()
            }
        }

        val compactionSettings = activeChat.generationSettings.copy(
            systemPrompt = COMPACTION_SYSTEM_PROMPT,
            temperature = 0.2f,
            maxTokens = activeChat.generationSettings.maxTokens?.coerceAtMost(1024),
        )
        val compactionPrompt = listOf(
            ChatMessage(
                id = "compact-req-${idGenerator()}",
                role = ChatRole.USER,
                content = "Summarize the following conversation for future context:\n\n$transcript",
            ),
        )

        val targetChatId = activeChat.id
        _uiState.update {
            it.copy(
                compactingChatId = targetChatId,
                errorMessage = null,
                statusMessage = null,
            )
        }

        compactionJob?.cancel()
        compactionJob = scope.launch {
            try {
                val summaryBuilder = StringBuilder()
                service.streamChatCompletion(
                    config = state.serverConfig,
                    generationSettings = compactionSettings,
                    conversation = compactionPrompt,
                ).collect { event ->
                    if (event is StreamEvent.Delta) {
                        summaryBuilder.append(event.content)
                    }
                }

                val summaryText = summaryBuilder.toString().trim()
                if (summaryText.isEmpty()) {
                    throw IllegalStateException("Server returned an empty compaction summary.")
                }

                val summaryMessage = ChatMessage(
                    id = "compacted-${idGenerator()}",
                    role = ChatRole.SYSTEM,
                    content = summaryText,
                    isCompactionSummary = true,
                    compactedMessageCount = totalCompactedCount,
                )
                val now = clock()

                _uiState.update { current ->
                    current.copy(
                        compactingChatId = null,
                        statusMessage = "Compacted $totalCompactedCount message${if (totalCompactedCount == 1) "" else "s"} into summary",
                        chats = current.chats.map { chat ->
                            if (chat.id != targetChatId) {
                                chat
                            } else {
                                chat.copy(
                                    messages = listOf(summaryMessage) + retainedTail,
                                    updatedAtMillis = now,
                                )
                            }
                        },
                    )
                }
                persistCurrentState()
            } catch (ce: CancellationException) {
                _uiState.update { it.copy(compactingChatId = null) }
                throw ce
            } catch (t: Throwable) {
                val msg = t.message?.takeIf { it.isNotBlank() } ?: "Failed to compact conversation."
                _uiState.update {
                    it.copy(
                        compactingChatId = null,
                        errorMessage = "Compaction failed: $msg",
                    )
                }
            }
        }
    }

    fun openServerSettings() {
        _uiState.update { it.copy(showServerSettings = true) }
    }

    fun closeServerSettings() {
        _uiState.update { it.copy(showServerSettings = false) }
    }

    fun openChatSettings() {
        _uiState.update { it.copy(showChatSettings = true) }
    }

    fun closeChatSettings() {
        _uiState.update { it.copy(showChatSettings = false) }
    }

    fun openDefaultGenerationSettingsScreen() {
        _uiState.update {
            it.copy(
                activeScreen = AppScreen.DEFAULT_GENERATION_SETTINGS,
                showServerSettings = false,
                showChatSettings = false,
            )
        }
    }

    fun closeDefaultGenerationSettingsScreen() {
        _uiState.update { it.copy(activeScreen = AppScreen.CHAT) }
    }

    fun saveServerSettings(newConfig: ServerConfig, closeAfterSave: Boolean = true) {
        val cleaned = newConfig.copy(
            baseUrl = newConfig.baseUrl.trim(),
            chatPath = newConfig.chatPath.trim().ifBlank { "/v1/chat/completions" },
            apiKey = newConfig.apiKey.trim(),
        )
        _uiState.update {
            it.copy(
                serverConfig = cleaned,
                showServerSettings = if (closeAfterSave) false else it.showServerSettings,
                errorMessage = null,
            )
        }
        persistCurrentState()
    }

    fun saveDefaultGenerationSettings(
        defaults: GenerationSettings,
        applyToActiveChat: Boolean = false,
    ) {
        val cleaned = defaults.copy(
            model = defaults.model.trim(),
            maxTokens = defaults.maxTokens?.takeIf { it > 0 },
        )
        val now = clock()
        _uiState.update { state ->
            val updatedChats = if (applyToActiveChat) {
                state.chats.map { chat ->
                    if (chat.id == state.activeChat.id) {
                        chat.copy(generationSettings = cleaned, updatedAtMillis = now)
                    } else {
                        chat
                    }
                }
            } else {
                state.chats
            }
            state.copy(
                serverConfig = state.serverConfig.copy(defaultGenerationSettings = cleaned),
                chats = updatedChats,
                activeScreen = AppScreen.CHAT,
                statusMessage = if (applyToActiveChat) {
                    "Saved defaults & applied to current chat"
                } else {
                    "Saved default generation settings for new chats"
                },
            )
        }
        persistCurrentState()
    }

    fun saveActiveChatSettings(
        title: String,
        settings: GenerationSettings,
        alsoSaveAsDefaults: Boolean = false,
    ) {
        val cleanedSettings = settings.copy(
            model = settings.model.trim(),
            maxTokens = settings.maxTokens?.takeIf { it > 0 },
        )
        val cleanedTitle = title.trim().ifBlank { _uiState.value.activeChat.title }
        val activeId = _uiState.value.activeChat.id
        val now = clock()

        _uiState.update { state ->
            val updatedServerConfig = if (alsoSaveAsDefaults) {
                state.serverConfig.copy(defaultGenerationSettings = cleanedSettings)
            } else {
                state.serverConfig
            }
            state.copy(
                serverConfig = updatedServerConfig,
                showChatSettings = false,
                statusMessage = if (alsoSaveAsDefaults) {
                    "Updated chat settings & defaults"
                } else {
                    "Updated chat generation settings"
                },
                chats = state.chats.map { chat ->
                    if (chat.id == activeId) {
                        chat.copy(
                            title = cleanedTitle,
                            generationSettings = cleanedSettings,
                            updatedAtMillis = now,
                        )
                    } else {
                        chat
                    }
                },
            )
        }
        persistCurrentState()
    }

    fun testConnection(configOverride: ServerConfig? = null) {
        val targetConfig = (configOverride ?: _uiState.value.serverConfig).let {
            it.copy(
                baseUrl = it.baseUrl.trim(),
                chatPath = it.chatPath.trim().ifBlank { "/v1/chat/completions" },
                apiKey = it.apiKey.trim(),
            )
        }

        connectionJob?.cancel()
        _uiState.update {
            it.copy(
                serverStatus = ServerStatus.Checking,
                errorMessage = null,
            )
        }

        connectionJob = scope.launch {
            val result = service.checkConnection(targetConfig)
            result.fold(
                onSuccess = { models ->
                    val firstModel = models.firstOrNull().orEmpty()
                    _uiState.update { state ->
                        val updatedDefaults = if (targetConfig.defaultGenerationSettings.model.isBlank() && firstModel.isNotBlank()) {
                            targetConfig.defaultGenerationSettings.copy(model = firstModel)
                        } else {
                            targetConfig.defaultGenerationSettings
                        }
                        val updatedServerConfig = targetConfig.copy(defaultGenerationSettings = updatedDefaults)
                        val activeId = state.activeChat.id
                        val updatedChats = state.chats.map { chat ->
                            if (chat.id == activeId && chat.generationSettings.model.isBlank() && firstModel.isNotBlank()) {
                                chat.copy(generationSettings = chat.generationSettings.copy(model = firstModel))
                            } else {
                                chat
                            }
                        }
                        state.copy(
                            serverConfig = updatedServerConfig,
                            chats = updatedChats,
                            availableModels = models,
                            serverStatus = ServerStatus.Connected(models),
                            errorMessage = null,
                        )
                    }
                    persistCurrentState()
                },
                onFailure = { err ->
                    val message = err.message ?: "Unable to connect to server."
                    _uiState.update {
                        it.copy(
                            serverStatus = ServerStatus.Error(message),
                            errorMessage = message,
                        )
                    }
                },
            )
        }
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun close() {
        generationJob?.cancel()
        compactionJob?.cancel()
        connectionJob?.cancel()
        persistCurrentState()
        service.close()
        scope.cancel()
    }

    private fun persistCurrentState() {
        val state = _uiState.value
        val snapshot = PersistedAppData(
            serverConfig = state.serverConfig,
            chats = state.chats.map { chat ->
                chat.copy(
                    messages = chat.messages.map { msg ->
                        if (msg.isStreaming) msg.copy(isStreaming = false) else msg
                    },
                )
            },
            activeChatId = state.activeChat.id,
        )
        dataStore.save(snapshot)
    }

    private fun replaceAndSortChats(
        chats: List<ChatSession>,
        updated: ChatSession,
    ): List<ChatSession> = chats
        .map { if (it.id == updated.id) updated else it }
        .sortedByDescending { it.updatedAtMillis }

    private fun deriveChatTitle(firstPrompt: String): String {
        val singleLine = firstPrompt.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return ChatSession.DEFAULT_CHAT_TITLE
        return if (singleLine.length <= 42) singleLine else "${singleLine.take(39).trimEnd()}..."
    }

    companion object {
        private const val COMPACTION_SYSTEM_PROMPT =
            "You are a precise conversation summarizer. Produce a concise, structured summary " +
                "of the conversation that preserves all key facts, user preferences, decisions, " +
                "constraints, identifiers, and code snippets needed to seamlessly continue the conversation. " +
                "Do not include meta-commentary."
    }
}
