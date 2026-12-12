package org.giraffemail.chatapp

import org.giraffemail.chatapp.model.ChatMessage
import org.giraffemail.chatapp.model.ChatRole
import org.giraffemail.chatapp.model.ChatSession
import org.giraffemail.chatapp.model.GenerationSettings
import org.giraffemail.chatapp.model.PersistedAppData
import org.giraffemail.chatapp.model.ServerConfig
import org.giraffemail.chatapp.storage.DesktopSecureAppDataStore
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopSecureAppDataStoreTest {

    @Test
    fun encryptsAtRestAndRestoresAcrossRestart() {
        val tempDir = Files.createTempDirectory("chatapp-vault-test").toFile()
        try {
            val store1 = DesktopSecureAppDataStore(secureDir = tempDir)
            val testApiKey = "test-api-key-fixture-987654"
            val testPrompt = "Private conversation fixture content"
            val sample = PersistedAppData(
                serverConfig = ServerConfig(
                    baseUrl = "https://api.example.com",
                    chatPath = "/v1/chat/completions",
                    apiKey = testApiKey,
                    defaultGenerationSettings = GenerationSettings(
                        model = "example-model-7b",
                        temperature = 0.55f,
                        topP = 0.9f,
                        maxTokens = 1024,
                    ),
                ),
                chats = listOf(
                    ChatSession(
                        id = "chat-1",
                        title = "Private Chat",
                        messages = listOf(
                            ChatMessage("m1", ChatRole.USER, testPrompt),
                            ChatMessage("m2", ChatRole.ASSISTANT, "Acknowledged."),
                        ),
                        generationSettings = GenerationSettings(
                            model = "example-model-12b",
                            temperature = 0.3f,
                        ),
                        createdAtMillis = 100L,
                        updatedAtMillis = 200L,
                    ),
                ),
                activeChatId = "chat-1",
            )

            store1.save(sample)

            // Verify vault file exists and does NOT contain plaintext secrets
            val vaultFile = File(tempDir, "vault.enc")
            assertTrue(vaultFile.exists())
            val rawBytesAsText = vaultFile.readBytes().decodeToString()
            assertFalse(rawBytesAsText.contains(testApiKey), "API key must not appear in plaintext on disk")
            assertFalse(rawBytesAsText.contains(testPrompt), "Chat message must not appear in plaintext on disk")

            // Verify a fresh instance (simulating app restart) decrypts and restores identically
            val store2 = DesktopSecureAppDataStore(secureDir = tempDir)
            val restored = store2.load()
            assertEquals(sample, restored)
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
