package org.giraffemail.chatapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import org.giraffemail.chatapp.model.GenerationSettings
import org.giraffemail.chatapp.model.ServerStatus
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DefaultGenerationSettingsScreen(
    initialDefaults: GenerationSettings,
    availableModels: List<String>,
    serverStatus: ServerStatus,
    onRefreshModels: () -> Unit,
    onSaveDefaults: (GenerationSettings, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    var model by remember(initialDefaults) { mutableStateOf(initialDefaults.model) }
    var systemPrompt by remember(initialDefaults) { mutableStateOf(initialDefaults.systemPrompt) }
    var temperature by remember(initialDefaults) { mutableFloatStateOf(initialDefaults.temperature) }
    var topP by remember(initialDefaults) { mutableFloatStateOf(initialDefaults.topP) }
    var maxTokensText by remember(initialDefaults) {
        mutableStateOf(initialDefaults.maxTokens?.toString().orEmpty())
    }

    fun buildSettings(): GenerationSettings = GenerationSettings(
        model = model.trim(),
        systemPrompt = systemPrompt,
        temperature = (temperature * 100f).roundToInt() / 100f,
        topP = (topP * 100f).roundToInt() / 100f,
        maxTokens = maxTokensText.trim().toIntOrNull()?.takeIf { it > 0 },
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to chat",
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = "Default Generation Settings",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = "Applied automatically when creating new chats",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    TextButton(
                        onClick = {
                            val factory = GenerationSettings()
                            model = factory.model
                            systemPrompt = factory.systemPrompt
                            temperature = factory.temperature
                            topP = factory.topP
                            maxTokensText = ""
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Reset")
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "New Chat Defaults",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            OutlinedButton(
                                onClick = onRefreshModels,
                                enabled = serverStatus !is ServerStatus.Checking,
                            ) {
                                if (serverStatus is ServerStatus.Checking) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Fetching...")
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Fetch Models")
                                }
                            }
                        }

                        GenerationSettingsFields(
                            model = model,
                            onModelChange = { model = it },
                            systemPrompt = systemPrompt,
                            onSystemPromptChange = { systemPrompt = it },
                            temperature = temperature,
                            onTemperatureChange = { temperature = it },
                            topP = topP,
                            onTopPChange = { topP = it },
                            maxTokensText = maxTokensText,
                            onMaxTokensTextChange = { maxTokensText = it },
                            availableModels = availableModels,
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = { onSaveDefaults(buildSettings(), true) },
                    ) {
                        Text("Save & Apply to Current Chat")
                    }
                    Button(
                        onClick = { onSaveDefaults(buildSettings(), false) },
                    ) {
                        Icon(
                            imageVector = Icons.Default.Save,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Save Defaults")
                    }
                }

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}
