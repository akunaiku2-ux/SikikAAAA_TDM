package com.drdisagree.teledrive.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.drdisagree.teledrive.domain.model.BotPoolSettings
import com.drdisagree.teledrive.domain.model.BotWorkerConfig
import com.drdisagree.teledrive.domain.model.BotWorkerStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BotPoolSettingsSheet(
    bots: List<BotWorkerConfig>,
    settings: BotPoolSettings,
    onDismiss: () -> Unit,
    onAddTokens: (List<String>) -> Unit,
    onVerifyBot: (BotWorkerConfig) -> Unit,
    onToggleBot: (BotWorkerConfig, Boolean) -> Unit,
    onRemoveBot: (BotWorkerConfig) -> Unit,
    onUpdateSettings: (BotPoolSettings) -> Unit
) {
    var tokensInput by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Channel Admin Bot Pool",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            OutlinedTextField(
                value = tokensInput,
                onValueChange = { tokensInput = it },
                label = { Text("Paste bot token(s), one per line") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4
            )

            Button(
                onClick = {
                    val tokens = tokensInput.lines().map { it.trim() }.filter { it.isNotBlank() }
                    if (tokens.isNotEmpty()) {
                        onAddTokens(tokens)
                        tokensInput = ""
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Add Bot Token(s)")
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Max active bots: ${settings.boundedMaxActiveBots}",
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            Slider(
                value = settings.boundedMaxActiveBots.toFloat(),
                onValueChange = {
                    onUpdateSettings(settings.copy(maxActiveBots = it.toInt().coerceIn(1, 4)))
                },
                valueRange = 1f..4f,
                steps = 2
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Strict Bot-Only Mode", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Never fall back to main user session when bots are cooling down",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.strictBotOnlyMode,
                    onCheckedChange = {
                        onUpdateSettings(settings.copy(strictBotOnlyMode = it))
                    }
                )
            }

            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(bots, key = { it.botId }) { bot ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(bot.label, style = MaterialTheme.typography.titleSmall)
                                val statusText = when (bot.status) {
                                    BotWorkerStatus.ADMIN_READY -> "Admin Ready"
                                    BotWorkerStatus.NOT_IN_CHANNEL -> "Not in Channel"
                                    BotWorkerStatus.MISSING_ADMIN_RIGHTS -> "Missing Admin Rights"
                                    BotWorkerStatus.INVALID_TOKEN -> "Invalid Token"
                                    BotWorkerStatus.COOLDOWN -> "Cooldown"
                                    BotWorkerStatus.UNVERIFIED -> "Unverified"
                                }
                                AssistChip(
                                    onClick = { onVerifyBot(bot) },
                                    label = { Text(statusText, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                            IconButton(onClick = { onVerifyBot(bot) }) {
                                Icon(Icons.Rounded.VerifiedUser, contentDescription = "Verify & Check Admin")
                            }
                            Switch(
                                checked = bot.enabled,
                                onCheckedChange = { onToggleBot(bot, it) }
                            )
                            IconButton(onClick = { onRemoveBot(bot) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove bot")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
