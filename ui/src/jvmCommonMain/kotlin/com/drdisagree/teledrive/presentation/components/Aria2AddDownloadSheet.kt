package com.drdisagree.teledrive.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import com.drdisagree.teledrive.domain.model.Aria2DestinationMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Aria2AddDownloadSheet(
    initialSource: String = "",
    onDismiss: () -> Unit,
    onStartDownload: (
        source: String,
        destinationMode: Aria2DestinationMode,
        encryptUpload: Boolean
    ) -> Unit
) {
    var sourceInput by remember { mutableStateOf(initialSource) }
    var destinationMode by remember { mutableStateOf(Aria2DestinationMode.SAVE_LOCAL) }
    var encryptUpload by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Aria2 Download",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )

            OutlinedTextField(
                value = sourceInput,
                onValueChange = { sourceInput = it },
                label = { Text("HTTP/HTTPS URL or magnet:? link") },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 4
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = destinationMode == Aria2DestinationMode.SAVE_LOCAL,
                    onClick = { destinationMode = Aria2DestinationMode.SAVE_LOCAL },
                    label = { Text("Save to Device") }
                )
                FilterChip(
                    selected = destinationMode == Aria2DestinationMode.UPLOAD_TO_DRIVE,
                    onClick = { destinationMode = Aria2DestinationMode.UPLOAD_TO_DRIVE },
                    label = { Text("Leech & Upload to Drive") }
                )
            }

            if (destinationMode == Aria2DestinationMode.UPLOAD_TO_DRIVE) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Encrypt upload (AES-256-GCM)", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = encryptUpload, onCheckedChange = { encryptUpload = it })
                }
            }

            Button(
                onClick = {
                    val trimmed = sourceInput.trim()
                    if (trimmed.isNotBlank()) {
                        onStartDownload(trimmed, destinationMode, encryptUpload)
                        onDismiss()
                    }
                },
                enabled = sourceInput.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Start Download")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
