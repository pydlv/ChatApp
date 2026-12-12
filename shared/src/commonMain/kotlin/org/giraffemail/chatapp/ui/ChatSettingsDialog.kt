package org.giraffemail.chatapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.giraffemail.chatapp.model.ChatSession
import org.giraffemail.chatapp.model.GenerationSettings
import kotlin.math.roundToInt

@Composable
fun ChatSettingsDialog(
    chat: ChatSession,
    defaultSettings: GenerationSettings,
    availableModels: List<String>,
    onSave: (title: String, settings: GenerationSettings, alsoSaveAsDefaults: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember(chat.id) { mutableStateOf(chat.title) }
    var model by remember(chat.id, chat.generationSettings) { mutableStateOf(chat.generationSettings.model) }
    var systemPrompt by remember(chat.id, chat.generationSettings) { mutableStateOf(chat.generationSettings.systemPrompt) }
    var temperature by remember(chat.id, chat.generationSettings) { mutableFloatStateOf(chat.generationSettings.temperature) }
    var topP by remember(chat.id, chat.generationSettings) { mutableFloatStateOf(chat.generationSettings.topP) }
    var maxTokensText by remember(chat.id, chat.generationSettings) {
        mutableStateOf(chat.generationSettings.maxTokens?.toString().orEmpty())
    }
    var alsoSaveAsDefaults by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 600.dp)
                .fillMaxWidth(0.92f)
                .padding(vertical = 24.dp),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Chat Generation Settings",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    TextButton(
                        onClick = {
                            model = defaultSettings.model
                            systemPrompt = defaultSettings.systemPrompt
                            temperature = defaultSettings.temperature
                            topP = defaultSettings.topP
                            maxTokensText = defaultSettings.maxTokens?.toString().orEmpty()
                        },
                    ) {
                        Text("Use Defaults")
                    }
                }

                Text(
                    text = "These generation settings apply only to this chat and persist across restarts.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Chat Title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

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

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Checkbox(
                        checked = alsoSaveAsDefaults,
                        onCheckedChange = { alsoSaveAsDefaults = it },
                    )
                    Text(
                        text = "Also save as defaults for new chats",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel")
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(
                                title,
                                GenerationSettings(
                                    model = model.trim(),
                                    systemPrompt = systemPrompt,
                                    temperature = (temperature * 100f).roundToInt() / 100f,
                                    topP = (topP * 100f).roundToInt() / 100f,
                                    maxTokens = maxTokensText.trim().toIntOrNull()?.takeIf { it > 0 },
                                ),
                                alsoSaveAsDefaults,
                            )
                        },
                    ) {
                        Text("Save")
                    }
                }
            }
        }
    }
}
