package org.giraffemail.chatapp.storage

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import org.giraffemail.chatapp.model.PersistedAppData

@OptIn(ExperimentalSerializationApi::class)
val vaultJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
}

interface AppDataStore {
    val storageDescription: String
    fun load(): PersistedAppData
    fun save(data: PersistedAppData)
}

class InMemoryAppDataStore(
    private var data: PersistedAppData = PersistedAppData(),
    override val storageDescription: String = "In-memory storage",
) : AppDataStore {
    override fun load(): PersistedAppData = data

    override fun save(data: PersistedAppData) {
        this.data = data
    }
}
