package org.giraffemail.chatapp.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.giraffemail.chatapp.ChatApp
import org.giraffemail.chatapp.storage.DesktopSecureAppDataStore
import org.giraffemail.chatapp.ui.ChatController
import org.jetbrains.skia.Image as SkiaImage
import java.awt.Dimension

fun main() = application {
    val controller = remember {
        ChatController(dataStore = DesktopSecureAppDataStore())
    }
    val appIcon = remember {
        runCatching {
            val stream = Thread.currentThread().contextClassLoader.getResourceAsStream("icons/app-icon.png")
            stream?.use { bytes ->
                BitmapPainter(SkiaImage.makeFromEncoded(bytes.readBytes()).toComposeImageBitmap())
            }
        }.getOrNull()
    }

    DisposableEffect(controller) {
        onDispose {
            controller.close()
        }
    }

    Window(
        onCloseRequest = {
            controller.close()
            exitApplication()
        },
        title = "ChatApp — HTTPS AI Client",
        icon = appIcon,
        state = rememberWindowState(width = 1120.dp, height = 760.dp),
    ) {
        window.minimumSize = Dimension(520, 560)
        ChatApp(controller = controller)
    }
}
