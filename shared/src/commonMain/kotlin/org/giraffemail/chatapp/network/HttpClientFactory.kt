package org.giraffemail.chatapp.network

import io.ktor.client.HttpClient

/**
 * Creates a platform-specific Ktor [HttpClient] configured with strict system TLS validation
 * (which trusts Let's Encrypt and other system root CAs out of the box).
 */
expect fun createPlatformHttpClient(): HttpClient
