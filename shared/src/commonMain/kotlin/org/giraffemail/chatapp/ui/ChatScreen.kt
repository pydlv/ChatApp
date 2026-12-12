package org.giraffemail.chatapp.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuOpen
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ControlPointDuplicate
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.giraffemail.chatapp.model.AppScreen
import org.giraffemail.chatapp.model.ChatMessage
import org.giraffemail.chatapp.model.ChatRole
import org.giraffemail.chatapp.model.ChatUiState
import org.giraffemail.chatapp.model.GenerationSettings
import org.giraffemail.chatapp.model.ServerStatus

private const val MESSAGE_PAGE_SIZE = 40
private const val INFINITE_SCROLL_LOAD_THRESHOLD = 4

@Composable
fun ChatScreen(
    controller: ChatController,
) {
    val state by controller.uiState.collectAsState()
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var desktopSidebarExpanded by remember { mutableStateOf(true) }
    val scope = rememberCoroutineScope()

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 720.dp

        if (isWideScreen) {
            Row(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(visible = desktopSidebarExpanded) {
                    Row(modifier = Modifier.fillMaxHeight()) {
                        ChatSidebar(
                            chats = state.chats,
                            activeChatId = state.activeChat.id,
                            generatingChatId = state.generatingChatId,
                            compactingChatId = state.compactingChatId,
                            serverUrl = state.serverConfig.normalizedBaseUrl(),
                            serverStatus = state.serverStatus,
                            onCreateNewChat = controller::createNewChat,
                            onSelectChat = controller::selectChat,
                            onRenameChat = controller::renameChat,
                            onDuplicateChat = controller::duplicateChat,
                            onDeleteChat = controller::deleteChat,
                            onOpenDefaultGenerationSettings = controller::openDefaultGenerationSettingsScreen,
                            onOpenServerSettings = controller::openServerSettings,
                        )
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    MainContentArea(
                        state = state,
                        controller = controller,
                        isSidebarOpen = desktopSidebarExpanded,
                        onToggleSidebar = { desktopSidebarExpanded = !desktopSidebarExpanded },
                    )
                }
            }
        } else {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    ModalDrawerSheet(
                        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        ChatSidebar(
                            chats = state.chats,
                            activeChatId = state.activeChat.id,
                            generatingChatId = state.generatingChatId,
                            compactingChatId = state.compactingChatId,
                            serverUrl = state.serverConfig.normalizedBaseUrl(),
                            serverStatus = state.serverStatus,
                            onCreateNewChat = {
                                controller.createNewChat()
                                scope.launch { drawerState.close() }
                            },
                            onSelectChat = { chatId ->
                                controller.selectChat(chatId)
                                scope.launch { drawerState.close() }
                            },
                            onRenameChat = controller::renameChat,
                            onDuplicateChat = { chatId ->
                                controller.duplicateChat(chatId)
                                scope.launch { drawerState.close() }
                            },
                            onDeleteChat = controller::deleteChat,
                            onOpenDefaultGenerationSettings = {
                                controller.openDefaultGenerationSettingsScreen()
                                scope.launch { drawerState.close() }
                            },
                            onOpenServerSettings = {
                                controller.openServerSettings()
                                scope.launch { drawerState.close() }
                            },
                        )
                    }
                },
            ) {
                MainContentArea(
                    state = state,
                    controller = controller,
                    isSidebarOpen = drawerState.isOpen,
                    onToggleSidebar = {
                        scope.launch {
                            if (drawerState.isOpen) drawerState.close() else drawerState.open()
                        }
                    },
                )
            }
        }
    }

    if (state.showServerSettings) {
        SettingsDialog(
            initialConfig = state.serverConfig,
            serverStatus = state.serverStatus,
            availableModels = state.availableModels,
            storageDescription = state.storageDescription,
            onTestConnection = { config -> controller.testConnection(config) },
            onOpenDefaultGenerationSettings = controller::openDefaultGenerationSettingsScreen,
            onSave = { config -> controller.saveServerSettings(config) },
            onDismiss = controller::closeServerSettings,
        )
    }

    if (state.showChatSettings) {
        ChatSettingsDialog(
            chat = state.activeChat,
            defaultSettings = state.serverConfig.defaultGenerationSettings,
            availableModels = state.availableModels,
            onSave = { title, settings, alsoDefaults ->
                controller.saveActiveChatSettings(title, settings, alsoDefaults)
            },
            onDismiss = controller::closeChatSettings,
        )
    }
}

@Composable
private fun MainContentArea(
    state: ChatUiState,
    controller: ChatController,
    isSidebarOpen: Boolean,
    onToggleSidebar: () -> Unit,
) {
    when (state.activeScreen) {
        AppScreen.DEFAULT_GENERATION_SETTINGS -> {
            DefaultGenerationSettingsScreen(
                initialDefaults = state.serverConfig.defaultGenerationSettings,
                availableModels = state.availableModels,
                serverStatus = state.serverStatus,
                onRefreshModels = { controller.testConnection() },
                onSaveDefaults = { defaults, applyToActive ->
                    controller.saveDefaultGenerationSettings(defaults, applyToActive)
                },
                onBack = controller::closeDefaultGenerationSettingsScreen,
            )
        }

        AppScreen.CHAT -> {
            ActiveChatPane(
                state = state,
                controller = controller,
                isSidebarOpen = isSidebarOpen,
                onToggleSidebar = onToggleSidebar,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ActiveChatPane(
    state: ChatUiState,
    controller: ChatController,
    isSidebarOpen: Boolean,
    onToggleSidebar: () -> Unit,
) {
    val activeChat = state.activeChat
    val allMessages = activeChat.messages
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current

    var showCompactDialog by remember { mutableStateOf(false) }

    // Windowed lazy loading for infinite scroll up — keeps large chats snappy
    var visibleCount by remember(activeChat.id) { mutableIntStateOf(MESSAGE_PAGE_SIZE) }
    val totalCount = allMessages.size
    val effectiveVisibleCount = visibleCount.coerceAtMost(totalCount)
    val startIndex = (totalCount - effectiveVisibleCount).coerceAtLeast(0)
    val hasMoreOlder = startIndex > 0

    val visibleMessages = remember(allMessages, startIndex) {
        if (startIndex == 0) allMessages else allMessages.subList(startIndex, allMessages.size)
    }

    // Track whether the viewport is near the top (to trigger lazy loading older messages)
    val shouldLoadMore by remember(hasMoreOlder) {
        derivedStateOf {
            hasMoreOlder && listState.firstVisibleItemIndex <= INFINITE_SCROLL_LOAD_THRESHOLD
        }
    }

    // Latch auto-scroll to user intent: immediately disengage when user drags/scrolls upward,
    // and only re-engage when user settles back at the true bottom (or sends a new message).
    var autoScrollEnabled by remember(activeChat.id) { mutableStateOf(true) }

    val isAtBottom by remember {
        derivedStateOf {
            if (!listState.canScrollForward) return@derivedStateOf true
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull() ?: return@derivedStateOf true
            val lastIndex = info.totalItemsCount - 1
            if (lastVisible.index < lastIndex) return@derivedStateOf false
            val itemBottom = lastVisible.offset + lastVisible.size
            (itemBottom - info.viewportEndOffset) <= 48
        }
    }

    val scrollIntentConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // Positive Y delta = finger moving down / wheel scrolling up toward earlier messages
                if (source == NestedScrollSource.UserInput && available.y > 0f) {
                    autoScrollEnabled = false
                }
                return Offset.Zero
            }
        }
    }

    suspend fun scrollToTrueBottom() {
        val info = listState.layoutInfo
        val lastIndex = info.totalItemsCount - 1
        if (lastIndex < 0) return
        val lastVisible = info.visibleItemsInfo.lastOrNull()
        if (lastVisible != null && lastVisible.index == lastIndex) {
            val remainingPx = (lastVisible.offset + lastVisible.size) - info.viewportEndOffset + info.afterContentPadding
            if (remainingPx > 0) {
                listState.scrollBy(remainingPx.toFloat())
            }
        } else {
            listState.scrollToItem(index = lastIndex, scrollOffset = Int.MAX_VALUE / 2)
        }
    }

    // Re-enable auto-scroll once user scrolls all the way back to the bottom and stops dragging
    LaunchedEffect(listState.isScrollInProgress, isAtBottom) {
        if (!listState.isScrollInProgress && isAtBottom) {
            autoScrollEnabled = true
        }
    }

    // Load next page of older messages seamlessly while preserving scroll position
    LaunchedEffect(shouldLoadMore, totalCount) {
        if (shouldLoadMore) {
            val prevFirstIndex = listState.firstVisibleItemIndex
            val prevScrollOffset = listState.firstVisibleItemScrollOffset
            val newlyAdded = MESSAGE_PAGE_SIZE.coerceAtMost(startIndex)
            if (newlyAdded > 0) {
                visibleCount += newlyAdded
                listState.scrollToItem(
                    index = (prevFirstIndex + newlyAdded).coerceAtLeast(0),
                    scrollOffset = prevScrollOffset,
                )
            }
        }
    }

    // Jump to bottom when switching to a different chat
    LaunchedEffect(activeChat.id) {
        autoScrollEnabled = true
        if (visibleMessages.isNotEmpty()) {
            val targetIndex = visibleMessages.lastIndex + if (hasMoreOlder) 1 else 0
            listState.scrollToItem(index = targetIndex, scrollOffset = Int.MAX_VALUE / 2)
        }
    }

    // Scroll to bottom when a new message is appended (e.g. user submits prompt)
    val lastMessage = allMessages.lastOrNull()
    val lastMessageId = lastMessage?.id
    val lastMessageLength = lastMessage?.let { it.content.length + it.reasoningContent.length } ?: 0
    LaunchedEffect(allMessages.size, lastMessageId) {
        if (visibleMessages.isEmpty()) return@LaunchedEffect
        val isNewUserOrStartingStream = lastMessage?.role == ChatRole.USER ||
            (lastMessage?.isStreaming == true && lastMessage.content.isEmpty() && lastMessage.reasoningContent.isEmpty())
        if (isNewUserOrStartingStream) {
            autoScrollEnabled = true
        }
        if (autoScrollEnabled && !listState.isScrollInProgress) {
            scrollToTrueBottom()
        }
    }

    // Follow active streaming tokens smoothly without interrupting touch drags or flings
    LaunchedEffect(lastMessageLength, state.isActiveChatGenerating, autoScrollEnabled) {
        if (state.isActiveChatGenerating && autoScrollEnabled && !listState.isScrollInProgress && visibleMessages.isNotEmpty()) {
            scrollToTrueBottom()
        }
    }

    // Show transient status snackbars (compaction complete, settings saved, etc.)
    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        controller.clearStatusMessage()
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                navigationIcon = {
                    IconButton(onClick = onToggleSidebar) {
                        Icon(
                            imageVector = if (isSidebarOpen) Icons.AutoMirrored.Filled.MenuOpen else Icons.Default.Menu,
                            contentDescription = "Toggle chat sidebar",
                        )
                    }
                },
                title = {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = activeChat.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 260.dp),
                            )
                            ChatModelSettingsBadge(
                                generationSettings = activeChat.generationSettings,
                                serverStatus = state.serverStatus,
                                onClick = controller::openChatSettings,
                            )
                        }
                        Text(
                            text = state.serverConfig.normalizedBaseUrl(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                },
                actions = {
                    // Manual Compaction Button
                    IconButton(
                        onClick = { showCompactDialog = true },
                        enabled = allMessages.any { !it.isError && it.content.isNotBlank() } &&
                            !state.isGenerating &&
                            state.compactingChatId == null,
                    ) {
                        if (state.isActiveChatCompacting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Compress,
                                contentDescription = "Compact conversation",
                            )
                        }
                    }

                    // Duplicate Active Chat
                    IconButton(
                        onClick = { controller.duplicateChat(activeChat.id) },
                    ) {
                        Icon(
                            imageVector = Icons.Default.ControlPointDuplicate,
                            contentDescription = "Duplicate chat",
                        )
                    }

                    // Per-Chat Generation Settings Button
                    IconButton(onClick = controller::openChatSettings) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Chat generation settings",
                        )
                    }

                    // Clear Active Chat
                    IconButton(
                        onClick = controller::clearActiveChat,
                        enabled = allMessages.isNotEmpty(),
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = "Clear chat messages",
                        )
                    }

                    // Global Server Settings
                    IconButton(onClick = controller::openServerSettings) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = "Server settings",
                        )
                    }
                },
            )
        },
        bottomBar = {
            ComposerBar(
                inputText = state.inputText,
                isGenerating = state.isActiveChatGenerating,
                isBusyElsewhere = (state.isGenerating && !state.isActiveChatGenerating) || state.isActiveChatCompacting,
                onInputChange = controller::updateInput,
                onSend = { controller.sendMessage() },
                onStop = controller::stopGeneration,
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            AnimatedVisibility(visible = state.isActiveChatCompacting) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = "Compacting conversation into a condensed summary...",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = state.errorMessage != null) {
                state.errorMessage?.let { error ->
                    ErrorBanner(
                        message = error,
                        onOpenSettings = controller::openServerSettings,
                        onDismiss = controller::dismissError,
                    )
                }
            }

            if (allMessages.isEmpty()) {
                EmptyChatState(
                    serverUrl = state.serverConfig.normalizedBaseUrl(),
                    serverStatus = state.serverStatus,
                    generationSettings = activeChat.generationSettings,
                    onConfigureServer = controller::openServerSettings,
                    onConfigureChat = controller::openChatSettings,
                    onTestConnection = { controller.testConnection() },
                    onQuickPrompt = { prompt -> controller.sendMessage(prompt) },
                    modifier = Modifier.weight(1f),
                )
            } else {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .nestedScroll(scrollIntentConnection),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (hasMoreOlder) {
                            item(
                                key = "load-older-header",
                                contentType = "header",
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AssistChip(
                                        onClick = {
                                            val prevFirst = listState.firstVisibleItemIndex
                                            val prevOffset = listState.firstVisibleItemScrollOffset
                                            val added = MESSAGE_PAGE_SIZE.coerceAtMost(startIndex)
                                            visibleCount += added
                                            coroutineScope.launch {
                                                listState.scrollToItem(prevFirst + added, prevOffset)
                                            }
                                        },
                                        label = {
                                            Text(
                                                "Showing ${visibleMessages.size} of $totalCount messages • Load earlier",
                                                style = MaterialTheme.typography.labelSmall,
                                            )
                                        },
                                    )
                                }
                            }
                        }

                        items(
                            items = visibleMessages,
                            key = { it.id },
                            contentType = { msg ->
                                when {
                                    msg.isCompactionSummary -> "compaction"
                                    msg.isError -> "error"
                                    msg.role == ChatRole.USER -> "user"
                                    else -> "assistant"
                                }
                            },
                        ) { message ->
                            if (message.isCompactionSummary) {
                                CompactionSummaryCard(
                                    message = message,
                                    onCopy = { text ->
                                        clipboardManager.setText(AnnotatedString(text))
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar("Copied summary to clipboard")
                                        }
                                    },
                                )
                            } else {
                                MessageBubble(
                                    message = message,
                                    onCopy = { text ->
                                        clipboardManager.setText(AnnotatedString(text))
                                        coroutineScope.launch {
                                            snackbarHostState.showSnackbar("Copied to clipboard")
                                        }
                                    },
                                    onRetry = if (message.isError && !state.isGenerating) {
                                        { controller.retryLastMessage() }
                                    } else {
                                        null
                                    },
                                )
                            }
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = !autoScrollEnabled && listState.canScrollForward,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(16.dp),
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                autoScrollEnabled = true
                                coroutineScope.launch {
                                    scrollToTrueBottom()
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            shape = CircleShape,
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = "Scroll to bottom",
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCompactDialog) {
        val nonErrorCount = allMessages.count { !it.isError && it.content.isNotBlank() }
        CompactChatDialog(
            messageCount = nonErrorCount,
            onConfirm = { keepRecent ->
                showCompactDialog = false
                controller.compactActiveChat(keepRecentMessages = if (keepRecent) 2 else 0)
            },
            onDismiss = { showCompactDialog = false },
        )
    }
}

@Composable
private fun CompactChatDialog(
    messageCount: Int,
    onConfirm: (keepRecentTwo: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val canKeepRecent = messageCount > 2
    var keepRecent by remember(canKeepRecent) { mutableStateOf(canKeepRecent) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Default.Compress, contentDescription = null) },
        title = { Text("Compact Conversation") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Summarizes earlier messages using the selected model to free up context window space while preserving key details.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (canKeepRecent) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { keepRecent = !keepRecent },
                    ) {
                        Checkbox(
                            checked = keepRecent,
                            onCheckedChange = { keepRecent = it },
                        )
                        Text(
                            text = "Keep the last 2 messages verbatim",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(keepRecent && canKeepRecent) }) {
                Text("Compact Now")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun CompactionSummaryCard(
    message: ChatMessage,
    onCopy: (String) -> Unit,
) {
    var expanded by remember(message.id) { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Compress,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (message.compactedMessageCount > 0) {
                            "Compacted Context (${message.compactedMessageCount} messages summarized)"
                        } else {
                            "Compacted Context"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    if (!expanded) {
                        Text(
                            text = message.content.lineSequence().firstOrNull().orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                IconButton(
                    onClick = { onCopy(message.content) },
                    modifier = Modifier.size(26.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy summary",
                        modifier = Modifier.size(15.dp),
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse summary" else "Expand summary",
                    modifier = Modifier.size(20.dp),
                )
            }

            AnimatedVisibility(visible = expanded) {
                SelectionContainer {
                    MarkdownText(
                        markdown = message.content,
                        baseTextStyle = MaterialTheme.typography.bodyMedium,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        onCopyCode = onCopy,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatModelSettingsBadge(
    generationSettings: GenerationSettings,
    serverStatus: ServerStatus,
    onClick: () -> Unit,
) {
    val dotColor = when (serverStatus) {
        ServerStatus.Idle -> MaterialTheme.colorScheme.outline
        ServerStatus.Checking -> Color(0xFFF59E0B)
        is ServerStatus.Connected -> MaterialTheme.colorScheme.secondary
        is ServerStatus.Error -> MaterialTheme.colorScheme.error
    }

    val modelText = generationSettings.model.ifBlank { "default" }
    val label = "$modelText • T=${formatTwoDecimals(generationSettings.temperature)}"

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 200.dp),
            )
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Default.ErrorOutline,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenSettings) {
                Text("Settings", color = MaterialTheme.colorScheme.onErrorContainer)
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Dismiss error",
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmptyChatState(
    serverUrl: String,
    serverStatus: ServerStatus,
    generationSettings: GenerationSettings,
    onConfigureServer: () -> Unit,
    onConfigureChat: () -> Unit,
    onTestConnection: () -> Unit,
    onQuickPrompt: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val suggestions = remember {
        listOf(
            "Explain how TLS certificates work",
            "Write a Kotlin coroutine example",
            "Summarize pros and cons of local LLMs",
            "Help me brainstorm a weekend project",
        )
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(64.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(32.dp),
                    )
                }
            }

            Text(
                text = "Chat with your HTTPS AI server",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = serverUrl,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = when (serverStatus) {
                                    ServerStatus.Idle -> "Strict HTTPS • Model: ${generationSettings.model.ifBlank { "default" }} • T=${formatTwoDecimals(generationSettings.temperature)}"
                                    ServerStatus.Checking -> "Checking connection..."
                                    is ServerStatus.Connected -> "Connected • Model: ${generationSettings.model.ifBlank { serverStatus.models.firstOrNull() ?: "default" }}"
                                    is ServerStatus.Error -> "Connection failed • check Server Settings"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        TextButton(onClick = onTestConnection) {
                            Text("Test")
                        }
                        TextButton(onClick = onConfigureChat) {
                            Text("Chat Settings")
                        }
                        TextButton(onClick = onConfigureServer) {
                            Text("Server")
                        }
                    }
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                suggestions.forEach { prompt ->
                    AssistChip(
                        onClick = { onQuickPrompt(prompt) },
                        label = { Text(prompt) },
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    onCopy: (String) -> Unit,
    onRetry: (() -> Unit)?,
) {
    val isUser = message.role == ChatRole.USER
    val bubbleColor = when {
        message.isError -> MaterialTheme.colorScheme.errorContainer
        isUser -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val contentColor = when {
        message.isError -> MaterialTheme.colorScheme.onErrorContainer
        isUser -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    val bubbleShape = RoundedCornerShape(
        topStart = 18.dp,
        topEnd = 18.dp,
        bottomStart = if (isUser) 18.dp else 4.dp,
        bottomEnd = if (isUser) 4.dp else 18.dp,
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Surface(
            shape = bubbleShape,
            color = bubbleColor,
            contentColor = contentColor,
            modifier = Modifier.widthIn(max = 680.dp),
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = when {
                            isUser -> "You"
                            message.isError -> "Error"
                            else -> "Assistant"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor.copy(alpha = 0.75f),
                    )
                    if (!isUser && !message.isStreaming && message.content.isNotBlank() && !message.isError) {
                        IconButton(
                            onClick = { onCopy(message.content) },
                            modifier = Modifier.size(24.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy response",
                                modifier = Modifier.size(15.dp),
                                tint = contentColor.copy(alpha = 0.7f),
                            )
                        }
                    }
                }

                if (message.reasoningContent.isNotBlank()) {
                    ReasoningBlock(
                        reasoning = message.reasoningContent,
                        isStreaming = message.isStreaming && message.content.isBlank(),
                    )
                }

                if (message.content.isNotBlank()) {
                    SelectionContainer {
                        if (!isUser && !message.isError) {
                            MarkdownText(
                                markdown = message.content,
                                baseTextStyle = MaterialTheme.typography.bodyLarge,
                                contentColor = contentColor,
                                isStreaming = message.isStreaming,
                                onCopyCode = onCopy,
                            )
                        } else {
                            Text(
                                text = if (message.isStreaming) "${message.content} ▍" else message.content,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                } else if (message.isStreaming && message.reasoningContent.isBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Thinking...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = contentColor.copy(alpha = 0.7f),
                        )
                    }
                }

                if (onRetry != null) {
                    TextButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Retry")
                    }
                }
            }
        }
    }
}

@Composable
private fun ReasoningBlock(
    reasoning: String,
    isStreaming: Boolean,
) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Psychology,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = if (isStreaming) "Reasoning..." else "Reasoning",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse reasoning" else "Expand reasoning",
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            AnimatedVisibility(visible = expanded || isStreaming) {
                SelectionContainer {
                    Text(
                        text = reasoning,
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ComposerBar(
    inputText: String,
    isGenerating: Boolean,
    isBusyElsewhere: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = onInputChange,
                placeholder = { Text("Type a message... (Shift+Enter for new line)") },
                minLines = 1,
                maxLines = 6,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .weight(1f)
                    .onPreviewKeyEvent { keyEvent ->
                        if (
                            keyEvent.type == KeyEventType.KeyDown &&
                            (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter) &&
                            !keyEvent.isShiftPressed &&
                            !isGenerating &&
                            !isBusyElsewhere &&
                            inputText.isNotBlank()
                        ) {
                            onSend()
                            true
                        } else {
                            false
                        }
                    },
            )

            if (isGenerating) {
                FilledIconButton(
                    onClick = onStop,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError,
                    ),
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Stop,
                        contentDescription = "Stop generating",
                    )
                }
            } else {
                FilledIconButton(
                    onClick = onSend,
                    enabled = inputText.isNotBlank() && !isBusyElsewhere,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send message",
                    )
                }
            }
        }
    }
}
