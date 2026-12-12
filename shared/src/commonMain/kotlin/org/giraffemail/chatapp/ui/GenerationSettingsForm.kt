package org.giraffemail.chatapp.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenerationSettingsFields(
    model: String,
    onModelChange: (String) -> Unit,
    systemPrompt: String,
    onSystemPromptChange: (String) -> Unit,
    temperature: Float,
    onTemperatureChange: (Float) -> Unit,
    topP: Float,
    onTopPChange: (Float) -> Unit,
    maxTokensText: String,
    onMaxTokensTextChange: (String) -> Unit,
    availableModels: List<String>,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (availableModels.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Available Server Models",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    availableModels.forEach { discoveredModel ->
                        FilterChip(
                            selected = model == discoveredModel,
                            onClick = { onModelChange(discoveredModel) },
                            label = { Text(discoveredModel) },
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = model,
            onValueChange = onModelChange,
            label = { Text("Model Name") },
            placeholder = { Text("default") },
            singleLine = true,
            supportingText = { Text("Leave blank to send \"default\" to the server.") },
            modifier = Modifier.fillMaxWidth(),
        )

        OutlinedTextField(
            value = systemPrompt,
            onValueChange = onSystemPromptChange,
            label = { Text("System Prompt") },
            minLines = 2,
            maxLines = 5,
            modifier = Modifier.fillMaxWidth(),
        )

        Column(modifier = Modifier.fillMaxWidth()) {
            val formattedTemp = formatTwoDecimals(temperature)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Temperature",
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = formattedTemp,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = temperature.coerceIn(0f, 2f),
                onValueChange = { onTemperatureChange((it * 20f).roundToInt() / 20f) },
                valueRange = 0f..2f,
                steps = 39,
            )
        }

        Column(modifier = Modifier.fillMaxWidth()) {
            val formattedTopP = formatTwoDecimals(topP)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Top-P (Nucleus Sampling)",
                    style = MaterialTheme.typography.labelLarge,
                )
                Text(
                    text = formattedTopP,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Slider(
                value = topP.coerceIn(0.05f, 1f),
                onValueChange = { onTopPChange((it * 20f).roundToInt() / 20f) },
                valueRange = 0.05f..1f,
                steps = 18,
            )
        }

        OutlinedTextField(
            value = maxTokensText,
            onValueChange = { value ->
                if (value.all { it.isDigit() }) {
                    onMaxTokensTextChange(value)
                }
            },
            label = { Text("Max Tokens (optional)") },
            placeholder = { Text("Server default") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

fun formatTwoDecimals(value: Float): String {
    val hundredths = (value * 100f).roundToInt()
    val whole = hundredths / 100
    val frac = kotlin.math.abs(hundredths % 100)
    return if (frac == 0) {
        "$whole.0"
    } else if (frac % 10 == 0) {
        "$whole.${frac / 10}"
    } else {
        "$whole.${frac.toString().padStart(2, '0')}"
    }
}
