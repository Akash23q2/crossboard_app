package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.example.service.ClipboardConsentPrompt

@Composable
fun ClipboardConsentDialog(
    prompt: ClipboardConsentPrompt,
    onResolve: (String, Boolean) -> Unit
) {
    AlertDialog(
        onDismissRequest = { onResolve(prompt.requestId, false) },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = "Clipboard Access Request",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "CrossBoard desktop at ${prompt.clientIp} triggered Alt+V to read your phone clipboard.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Do you want to send your current Android clipboard text to the PC?",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onResolve(prompt.requestId, true) },
                shape = RoundedCornerShape(12.dp)
            ) {
                Text("Allow & Send", style = MaterialTheme.typography.labelLarge)
            }
        },
        dismissButton = {
            TextButton(
                onClick = { onResolve(prompt.requestId, false) },
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Deny", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}
