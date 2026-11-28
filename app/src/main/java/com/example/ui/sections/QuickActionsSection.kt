package com.example.ui.sections

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.BrightnessHigh
import androidx.compose.material.icons.outlined.BrightnessLow
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SkipNext
import androidx.compose.material.icons.outlined.SkipPrevious
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.VolumeDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.WsState
import com.example.ui.components.CyberButton
import com.example.ui.components.CyberCard
import com.example.ui.theme.CrossBoardTheme
import com.example.ui.theme.JetBrainsMonoFontFamily
import kotlin.math.roundToInt

@Composable
fun QuickActionsSection(
    wsState: WsState,
    onEnsureConnected: () -> Unit,
    onSendKey: (String) -> Unit,
    onSendHotkey: (List<String>) -> Unit
) {
    val extended = CrossBoardTheme.extendedColors

    var volumeLevel by remember { mutableFloatStateOf(50f) }
    var lastSentVolumeStep by remember { mutableStateOf(10) }
    var isMuted by remember { mutableStateOf(false) }

    var brightnessLevel by remember { mutableFloatStateOf(70f) }
    var lastSentBrightnessStep by remember { mutableStateOf(14) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 1. Combined Volume & Brightness Card
        CyberCard(
            label = "Volume & Brightness",
            trailing = {
                val (wsBg, wsFg, wsLabel) = when (wsState) {
                    is WsState.Connected -> Triple(extended.successContainer, extended.onSuccessContainer, "Live")
                    is WsState.Connecting -> Triple(extended.warningContainer, extended.onWarningContainer, "Linking")
                    is WsState.Error -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, "Retry")
                    is WsState.Disconnected -> Triple(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant, "Connect")
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = wsBg,
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onEnsureConnected() }
                        .testTag("quick_actions_ws_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .background(wsFg, CircleShape)
                        )
                        Text(
                            text = wsLabel,
                            color = wsFg,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        ) {
            // Volume sub-section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Volume",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (isMuted) "Muted" else "${volumeLevel.roundToInt()}%",
                    color = if (isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalIconButton(
                    onClick = {
                        onEnsureConnected()
                        isMuted = false
                        volumeLevel = (volumeLevel - 5f).coerceIn(0f, 100f)
                        lastSentVolumeStep = (volumeLevel / 5f).roundToInt()
                        onSendKey("audio_vol_down")
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("quick_vol_down"),
                    shape = RoundedCornerShape(14.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        imageVector = Icons.Outlined.VolumeDown,
                        contentDescription = "Decrease volume",
                        modifier = Modifier.size(20.dp)
                    )
                }

                Slider(
                    value = volumeLevel,
                    onValueChange = { newVal ->
                        onEnsureConnected()
                        isMuted = false
                        volumeLevel = newVal
                        val step = (newVal / 5f).roundToInt()
                        val diff = step - lastSentVolumeStep
                        if (diff != 0) {
                            val key = if (diff > 0) "audio_vol_up" else "audio_vol_down"
                            repeat(kotlin.math.abs(diff).coerceAtMost(4)) {
                                onSendKey(key)
                            }
                            lastSentVolumeStep = step
                        }
                    },
                    valueRange = 0f..100f,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_vol_slider")
                )

                FilledTonalIconButton(
                    onClick = {
                        onEnsureConnected()
                        isMuted = false
                        volumeLevel = (volumeLevel + 5f).coerceIn(0f, 100f)
                        lastSentVolumeStep = (volumeLevel / 5f).roundToInt()
                        onSendKey("audio_vol_up")
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("quick_vol_up"),
                    shape = RoundedCornerShape(14.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription = "Increase volume",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            CyberButton(
                text = if (isMuted) "Unmute Audio" else "Mute Audio",
                icon = if (isMuted) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff,
                onClick = {
                    onEnsureConnected()
                    isMuted = !isMuted
                    onSendKey("audio_mute")
                },
                isPrimary = false,
                isDanger = isMuted,
                testTag = "quick_vol_mute",
                modifier = Modifier.fillMaxWidth()
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 16.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            )

            // Brightness sub-section
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Brightness",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = "${brightnessLevel.roundToInt()}%",
                    color = MaterialTheme.colorScheme.primary,
                    fontFamily = JetBrainsMonoFontFamily,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalIconButton(
                    onClick = {
                        onEnsureConnected()
                        brightnessLevel = (brightnessLevel - 5f).coerceIn(0f, 100f)
                        lastSentBrightnessStep = (brightnessLevel / 5f).roundToInt()
                        onSendKey("brightness_down")
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("quick_bright_down"),
                    shape = RoundedCornerShape(14.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BrightnessLow,
                        contentDescription = "Decrease brightness",
                        modifier = Modifier.size(20.dp)
                    )
                }

                Slider(
                    value = brightnessLevel,
                    onValueChange = { newVal ->
                        onEnsureConnected()
                        brightnessLevel = newVal
                        val step = (newVal / 5f).roundToInt()
                        val diff = step - lastSentBrightnessStep
                        if (diff != 0) {
                            val key = if (diff > 0) "brightness_up" else "brightness_down"
                            repeat(kotlin.math.abs(diff).coerceAtMost(4)) {
                                onSendKey(key)
                            }
                            lastSentBrightnessStep = step
                        }
                    },
                    valueRange = 0f..100f,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("quick_bright_slider")
                )

                FilledTonalIconButton(
                    onClick = {
                        onEnsureConnected()
                        brightnessLevel = (brightnessLevel + 5f).coerceIn(0f, 100f)
                        lastSentBrightnessStep = (brightnessLevel / 5f).roundToInt()
                        onSendKey("brightness_up")
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("quick_bright_up"),
                    shape = RoundedCornerShape(14.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    )
                ) {
                    Icon(
                        imageVector = Icons.Outlined.BrightnessHigh,
                        contentDescription = "Increase brightness",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // 3. Media Playback Card
        CyberCard(label = "Media Controls") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        onEnsureConnected()
                        onSendKey("audio_prev")
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    elevation = null,
                    contentPadding = PaddingValues(vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("quick_media_prev")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SkipPrevious,
                        contentDescription = "Previous track",
                        modifier = Modifier.size(22.dp)
                    )
                }

                Button(
                    onClick = {
                        onEnsureConnected()
                        onSendKey("audio_play")
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    elevation = null,
                    contentPadding = PaddingValues(vertical = 12.dp, horizontal = 14.dp),
                    modifier = Modifier
                        .weight(1.5f)
                        .heightIn(min = 48.dp)
                        .testTag("quick_media_play")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PlayArrow,
                        contentDescription = "Play or pause",
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Play / Pause",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Button(
                    onClick = {
                        onEnsureConnected()
                        onSendKey("audio_next")
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    elevation = null,
                    contentPadding = PaddingValues(vertical = 12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("quick_media_next")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SkipNext,
                        contentDescription = "Next track",
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // 4. Quick Shortcuts Card
        CyberCard(label = "Quick Actions") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CyberButton(
                        text = "Paste",
                        icon = Icons.Outlined.ContentPaste,
                        onClick = {
                            onEnsureConnected()
                            onSendHotkey(listOf("ctrl", "v"))
                        },
                        isPrimary = false,
                        testTag = "quick_action_paste",
                        modifier = Modifier.weight(1f)
                    )
                    CyberButton(
                        text = "Copy",
                        icon = Icons.Outlined.ContentCopy,
                        onClick = {
                            onEnsureConnected()
                            onSendHotkey(listOf("ctrl", "c"))
                        },
                        isPrimary = false,
                        testTag = "quick_action_copy",
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CyberButton(
                        text = "Undo",
                        icon = Icons.AutoMirrored.Outlined.Undo,
                        onClick = {
                            onEnsureConnected()
                            onSendHotkey(listOf("ctrl", "z"))
                        },
                        isPrimary = false,
                        testTag = "quick_action_undo",
                        modifier = Modifier.weight(1f)
                    )
                    CyberButton(
                        text = "Switch App",
                        icon = Icons.Outlined.SwapHoriz,
                        onClick = {
                            onEnsureConnected()
                            onSendHotkey(listOf("alt", "tab"))
                        },
                        isPrimary = false,
                        testTag = "quick_action_switch",
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CyberButton(
                        text = "Desktop",
                        icon = Icons.Outlined.DesktopWindows,
                        onClick = {
                            onEnsureConnected()
                            onSendHotkey(listOf("win", "d"))
                        },
                        isPrimary = false,
                        testTag = "quick_action_desktop",
                        modifier = Modifier.weight(1f)
                    )
                    CyberButton(
                        text = "Lock PC",
                        icon = Icons.Outlined.Lock,
                        onClick = {
                            onEnsureConnected()
                            onSendHotkey(listOf("win", "l"))
                        },
                        isPrimary = false,
                        testTag = "quick_action_lock",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}
