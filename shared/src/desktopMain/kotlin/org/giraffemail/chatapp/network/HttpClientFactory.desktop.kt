package org.giraffemail.chatapp.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import java.util.concurrent.TimeUnit

actual fun createPlatformHttpClient(): HttpClient = HttpClient(OkHttp) {
    expectSuccess = false
    engine {
        config {
            connectTimeout(15, TimeUnit.SECONDS)
            readTimeout(0, TimeUnit.SECONDS) // Allow long-running SSE streams & prompt eval
            writeTimeout(30, TimeUnit.SECONDS)
            retryOnConnectionFailure(true)
        }
    }
    install(ContentNegotiation) {
        json(chatApiJson)
    }
}
