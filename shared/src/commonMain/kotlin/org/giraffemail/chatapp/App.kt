package org.giraffemail.chatapp

import androidx.compose.runtime.Composable
import org.giraffemail.chatapp.ui.ChatAppTheme
import org.giraffemail.chatapp.ui.ChatController
import org.giraffemail.chatapp.ui.ChatScreen

@Composable
fun ChatApp(
    controller: ChatController,
) {
    ChatAppTheme {
        ChatScreen(controller = controller)
    }
}
