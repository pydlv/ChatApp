package org.giraffemail.chatapp.platform

import java.util.UUID

actual fun currentTimeMillis(): Long = System.currentTimeMillis()
actual fun generateUniqueId(): String = UUID.randomUUID().toString()
