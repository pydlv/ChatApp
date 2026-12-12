package org.giraffemail.chatapp.desktop

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import org.giraffemail.chatapp.ChatApp
import org.giraffemail.chatapp.storage.DesktopSecureAppDataStore
import org.giraffemail.chatapp.ui.ChatController
import java.awt.Dimension

fun main() = application {
    val controller = remember {
        ChatController(dataStore = DesktopSecureAppDataStore())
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
        state = rememberWindowState(width = 1120.dp, height = 760.dp),
    ) {
        window.minimumSize = Dimension(520, 560)
        ChatApp(controller = controller)
    }
}
