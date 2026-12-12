package org.giraffemail.chatapp

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.giraffemail.chatapp.model.ChatMessage
import org.giraffemail.chatapp.model.ChatRole
import org.giraffemail.chatapp.model.GenerationSettings
import org.giraffemail.chatapp.model.PersistedAppData
import org.giraffemail.chatapp.model.ServerConfig
import org.giraffemail.chatapp.model.ServerStatus
import org.giraffemail.chatapp.network.ChatApiException
import org.giraffemail.chatapp.network.ChatApiService
import org.giraffemail.chatapp.network.StreamEvent
import org.giraffemail.chatapp.storage.InMemoryAppDataStore
import org.giraffemail.chatapp.ui.ChatController
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ChatControllerTest {

    private class FakeChatApiService(
        private val modelsResult: Result<List<String>> = Result.success(listOf("model-a")),
        private val streamBlock: (GenerationSettings, List<ChatMessage>) -> Flow<StreamEvent> = { _, _ ->
            flow {
                emit(StreamEvent.Delta(content = "Hi "))
                emit(StreamEvent.Delta(content = "there!"))
                emit(StreamEvent.Done)
            }
        },
    ) : ChatApiService {
        val capturedSettings = mutableListOf<GenerationSettings>()

        override suspend fun checkConnection(config: ServerConfig): Result<List<String>> = modelsResult

        override fun streamChatCompletion(
            config: ServerConfig,
            generationSettings: GenerationSettings,
            conversation: List<ChatMessage>,
        ): Flow<StreamEvent> {
            capturedSettings.add(generationSettings)
            return streamBlock(generationSettings, conversation)
        }

        override fun close() = Unit
    }

    @Test
    fun sendsPromptAndAccumulatesStreamingResponse() = runTest {
        val store = InMemoryAppDataStore(
            PersistedAppData(serverConfig = ServerConfig(baseUrl = "https://api.example.com")),
        )
        val controller = ChatController(
            service = FakeChatApiService(),
            dataStore = store,
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        )

        controller.updateInput("Hello world!")
        controller.sendMessage()

        val state = controller.uiState.value
        assertEquals("", state.inputText)
        assertFalse(state.isGenerating)
        assertEquals(2, state.messages.size)
        assertEquals("Hello world!", state.activeChat.title)
        assertEquals(ChatRole.USER, state.messages[0].role)
        assertEquals("Hello world!", state.messages[0].content)
        assertEquals(ChatRole.ASSISTANT, state.messages[1].role)
        assertEquals("Hi there!", state.messages[1].content)
        assertFalse(state.messages[1].isStreaming)
    }

    @Test
    fun switchesBetweenChatsWithIndependentGenerationSettingsAndPersistsRestart() = runTest {
        var now = 1000L
        var seq = 0
        val store = InMemoryAppDataStore(
            PersistedAppData(serverConfig = ServerConfig(baseUrl = "https://api.example.com")),
        )
        val service = FakeChatApiService()

        val controller1 = ChatController(
            service = service,
            dataStore = store,
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
            clock = { now += 10; now },
            idGenerator = { "id-${++seq}" },
        )

        // Configure chat 1 with model A and temperature 0.2
        val chat1Id = controller1.uiState.value.activeChat.id
        controller1.saveActiveChatSettings(
            title = "Coding Chat",
            settings = GenerationSettings(model = "coder-model", temperature = 0.2f, topP = 0.85f),
        )
        controller1.sendMessage("Write a sort function")

        // Configure defaults for new chats
        controller1.saveDefaultGenerationSettings(
            defaults = GenerationSettings(model = "creative-model", temperature = 1.1f, topP = 0.98f),
        )

        // Create chat 2 — should inherit new defaults without altering chat 1
        controller1.createNewChat()
        val chat2Id = controller1.uiState.value.activeChat.id
        assertEquals("creative-model", controller1.uiState.value.activeChat.generationSettings.model)
        assertEquals(1.1f, controller1.uiState.value.activeChat.generationSettings.temperature)
        controller1.sendMessage("Tell me a story")

        // Verify distinct settings were actually sent per chat
        assertEquals("coder-model", service.capturedSettings[0].model)
        assertEquals(0.2f, service.capturedSettings[0].temperature)
        assertEquals("creative-model", service.capturedSettings[1].model)
        assertEquals(1.1f, service.capturedSettings[1].temperature)

        // Simulate full app restart by creating a brand-new controller backed by the same store
        val controller2 = ChatController(
            service = service,
            dataStore = store,
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        )
        assertEquals(2, controller2.uiState.value.chats.size)
        assertEquals(chat2Id, controller2.uiState.value.activeChat.id)
        assertEquals(2, controller2.uiState.value.messages.size)

        // Switch back to chat 1 after restart
        controller2.selectChat(chat1Id)
        assertEquals("Coding Chat", controller2.uiState.value.activeChat.title)
        assertEquals("coder-model", controller2.uiState.value.activeChat.generationSettings.model)
        assertEquals(0.2f, controller2.uiState.value.activeChat.generationSettings.temperature)
        assertEquals("Write a sort function", controller2.uiState.value.messages[0].content)
    }

    @Test
    fun duplicatesChatWithIndependentMessagesAndSettingsAndPersistsRestart() = runTest {
        var now = 2000L
        var seq = 0
        val store = InMemoryAppDataStore(
            PersistedAppData(serverConfig = ServerConfig(baseUrl = "https://api.example.com")),
        )
        val service = FakeChatApiService()

        val controller1 = ChatController(
            service = service,
            dataStore = store,
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
            clock = { now += 10; now },
            idGenerator = { "id-${++seq}" },
        )

        val originalId = controller1.uiState.value.activeChat.id
        val originalSettings = GenerationSettings(
            model = "custom-model",
            systemPrompt = "Act as a compiler.",
            temperature = 0.25f,
            topP = 0.8f,
            maxTokens = 512,
        )
        controller1.saveActiveChatSettings(title = "Architecture", settings = originalSettings)
        controller1.sendMessage("Explain AST lowering")

        val originalMessages = controller1.uiState.value.messages
        assertEquals(2, originalMessages.size)

        // First duplicate -> "Architecture (Copy)"
        controller1.duplicateChat(originalId)
        val firstCopy = controller1.uiState.value.activeChat
        assertNotEquals(originalId, firstCopy.id)
        assertEquals("Architecture (Copy)", firstCopy.title)
        assertEquals(originalSettings, firstCopy.generationSettings)
        assertEquals(originalMessages.map { it.content }, firstCopy.messages.map { it.content })
        assertEquals(originalMessages.map { it.role }, firstCopy.messages.map { it.role })
        assertTrue(firstCopy.messages.none { it.isStreaming })
        // Message IDs must be freshly generated and distinct from the original
        assertTrue(firstCopy.messages.map { it.id }.none { it in originalMessages.map { m -> m.id }.toSet() })

        // Second duplicate (from copy or original) -> "Architecture (Copy 2)"
        controller1.duplicateChat(firstCopy.id)
        val secondCopy = controller1.uiState.value.activeChat
        assertEquals("Architecture (Copy 2)", secondCopy.title)
        assertEquals(3, controller1.uiState.value.chats.size)

        // Mutating the duplicate must not affect the original chat
        controller1.saveActiveChatSettings(
            title = "Architecture (Copy 2)",
            settings = originalSettings.copy(temperature = 1.4f),
        )
        controller1.sendMessage("Follow up in duplicate")
        assertEquals(4, controller1.uiState.value.messages.size)

        // Simulate restart and verify original and duplicates are preserved independently
        val controller2 = ChatController(
            service = service,
            dataStore = store,
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        )
        assertEquals(3, controller2.uiState.value.chats.size)

        controller2.selectChat(originalId)
        assertEquals("Architecture", controller2.uiState.value.activeChat.title)
        assertEquals(0.25f, controller2.uiState.value.activeChat.generationSettings.temperature)
        assertEquals(2, controller2.uiState.value.messages.size)

        controller2.selectChat(secondCopy.id)
        assertEquals("Architecture (Copy 2)", controller2.uiState.value.activeChat.title)
        assertEquals(1.4f, controller2.uiState.value.activeChat.generationSettings.temperature)
        assertEquals(4, controller2.uiState.value.messages.size)
    }

    @Test
    fun manualCompactionSummarizesOlderMessagesAndRetainsRecentTail() = runTest {
        val store = InMemoryAppDataStore(
            PersistedAppData(serverConfig = ServerConfig(baseUrl = "https://api.example.com")),
        )
        var callCount = 0
        val service = FakeChatApiService(
            streamBlock = { _, _ ->
                callCount += 1
                flow {
                    if (callCount <= 2) {
                        emit(StreamEvent.Delta(content = "Reply $callCount"))
                    } else {
                        emit(StreamEvent.Delta(content = "- User asked two questions and received replies."))
                    }
                    emit(StreamEvent.Done)
                }
            },
        )

        val controller = ChatController(
            service = service,
            dataStore = store,
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        )

        controller.sendMessage("First question")
        controller.sendMessage("Second question")
        assertEquals(4, controller.uiState.value.messages.size)

        // Compact while keeping the last 2 messages verbatim
        controller.compactActiveChat(keepRecentMessages = 2)

        val compactedMessages = controller.uiState.value.messages
        assertEquals(3, compactedMessages.size)
        assertTrue(compactedMessages[0].isCompactionSummary)
        assertEquals(2, compactedMessages[0].compactedMessageCount)
        assertEquals("- User asked two questions and received replies.", compactedMessages[0].content)
        assertEquals("Second question", compactedMessages[1].content)
        assertEquals("Reply 2", compactedMessages[2].content)
        assertFalse(controller.uiState.value.isActiveChatCompacting)
    }

    @Test
    fun testConnectionUpdatesStatusAndAutoSelectsModel() = runTest {
        val store = InMemoryAppDataStore(
            PersistedAppData(serverConfig = ServerConfig(baseUrl = "https://api.example.com")),
        )
        val controller = ChatController(
            service = FakeChatApiService(modelsResult = Result.success(listOf("model-a", "model-b"))),
            dataStore = store,
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        )

        controller.testConnection()

        val state = controller.uiState.value
        assertTrue(state.serverStatus is ServerStatus.Connected)
        assertEquals(listOf("model-a", "model-b"), state.availableModels)
        assertEquals("model-a", state.activeChat.generationSettings.model)
        assertEquals("model-a", state.serverConfig.defaultGenerationSettings.model)
        assertEquals("model-a", store.load().serverConfig.defaultGenerationSettings.model)
    }

    @Test
    fun marksAssistantMessageAsErrorOnFailure() = runTest {
        val controller = ChatController(
            service = FakeChatApiService(
                streamBlock = { _, _ -> flow { throw ChatApiException("TLS handshake failed") } },
            ),
            dataStore = InMemoryAppDataStore(
                PersistedAppData(serverConfig = ServerConfig(baseUrl = "https://api.example.com")),
            ),
            scope = TestScope(UnconfinedTestDispatcher(testScheduler)),
        )

        controller.sendMessage("Ping")

        val state = controller.uiState.value
        assertFalse(state.isGenerating)
        assertEquals(2, state.messages.size)
        assertTrue(state.messages[1].isError)
        assertEquals("TLS handshake failed", state.messages[1].content)
        assertEquals("TLS handshake failed", state.errorMessage)
    }
}
