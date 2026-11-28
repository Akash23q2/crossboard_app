package com.example.ui.sections

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.CyberButton
import com.example.ui.components.CyberCard
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun ClipboardSection(
    fetchedClipboard: String,
    isLoadingFetched: Boolean,
    isSending: Boolean,
    onFetchClipboard: () -> Unit,
    onSendClipboard: (String) -> Unit,
    onShowToast: (String, Boolean) -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = remember {
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }

    var sendContent by remember { mutableStateOf("") }
    var isExpanded by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // Pull from desktop clipboard
        CyberCard(label = "Pull from Device") {
            Text(
                text = "Fetch what is currently on the server clipboard.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 14.dp)
            )

            CyberButton(
                text = if (isLoadingFetched) "Fetching..." else "Get Clipboard",
                icon = Icons.Outlined.Download,
                onClick = { onFetchClipboard() },
                enabled = !isLoadingFetched,
                testTag = "get_clipboard_button",
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(14.dp))

            val displayText = when {
                fetchedClipboard.isBlank() -> "Nothing fetched yet"
                !isExpanded && fetchedClipboard.length > 300 -> fetchedClipboard.take(300) + "…"
                else -> fetchedClipboard
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("fetched_content_box"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
            ) {
                Text(
                    text = displayText,
                    color = if (fetchedClipboard.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    fontStyle = if (fetchedClipboard.isBlank()) FontStyle.Italic else FontStyle.Normal,
                    fontFamily = if (fetchedClipboard.isBlank()) MaterialTheme.typography.bodyMedium.fontFamily else JetBrainsMonoFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier.padding(16.dp)
                )
            }

            if (fetchedClipboard.length > 300 && !isExpanded) {
                Spacer(modifier = Modifier.height(10.dp))
                CyberButton(
                    text = "Show Full Content",
                    onClick = { isExpanded = true },
                    isPrimary = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (fetchedClipboard.isNotBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CyberButton(
                        text = "Copy",
                        icon = Icons.Outlined.ContentCopy,
                        onClick = {
                            val clip = ClipData.newPlainText("CrossBoard", fetchedClipboard)
                            clipboardManager.setPrimaryClip(clip)
                            onShowToast("Copied to Android clipboard", true)
                        },
                        isPrimary = false,
                        testTag = "copy_fetched_button",
                        modifier = Modifier.weight(1f)
                    )

                    CyberButton(
                        text = "Edit & Resend",
                        onClick = {
                            sendContent = fetchedClipboard
                            onShowToast("Loaded into editor", true)
                        },
                        isPrimary = false,
                        testTag = "edit_resend_button",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Push to desktop clipboard
        CyberCard(label = "Push to Device") {
            Text(
                text = "Write or paste text to send to the desktop clipboard.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 14.dp)
            )

            OutlinedTextField(
                value = sendContent,
                onValueChange = { sendContent = it },
                placeholder = {
                    Text(
                        "Paste or type content here...",
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(124.dp)
                    .testTag("send_content_input"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                    focusedTextColor = MaterialTheme.colorScheme.onSurface,
                    unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    cursorColor = MaterialTheme.colorScheme.primary,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                ),
                textStyle = TextStyle(
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 13.sp,
                    lineHeight = 19.sp
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CyberButton(
                    text = if (isSending) "Sending..." else "Send to Clipboard",
                    icon = Icons.Outlined.Send,
                    onClick = {
                        val trimmed = sendContent.trim()
                        if (trimmed.isEmpty()) {
                            onShowToast("Nothing to send", false)
                        } else {
                            onSendClipboard(trimmed)
                        }
                    },
                    enabled = !isSending,
                    isPrimary = true,
                    testTag = "send_clipboard_button",
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CyberButton(
                        text = "Paste Clipboard",
                        icon = Icons.Outlined.ContentPaste,
                        onClick = {
                            val clip = clipboardManager.primaryClip
                            if (clip != null && clip.itemCount > 0) {
                                val text = clip.getItemAt(0).text?.toString() ?: ""
                                if (text.isNotBlank()) {
                                    sendContent = text
                                    onShowToast("Pasted from Android clipboard", true)
                                } else {
                                    onShowToast("Android clipboard is empty", false)
                                }
                            } else {
                                onShowToast("Android clipboard is empty", false)
                            }
                        },
                        isPrimary = false,
                        testTag = "paste_from_android_button",
                        modifier = Modifier.weight(1f)
                    )

                    CyberButton(
                        text = "Clear",
                        onClick = {
                            sendContent = ""
                            onShowToast("Cleared", true)
                        },
                        isPrimary = false,
                        isDanger = true,
                        testTag = "clear_send_button",
                        modifier = Modifier.weight(0.55f)
                    )
                }
            }
        }
    }
}
