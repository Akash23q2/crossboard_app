package com.example.ui.sections

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.KeyboardReturn
import androidx.compose.material.icons.automirrored.outlined.KeyboardTab
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Mouse
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.WsState
import com.example.ui.components.CyberButton
import com.example.ui.components.CyberCard
import com.example.ui.theme.CrossBoardTheme
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.trackpad.TrackpadSurface

enum class ControlMode {
    KEYBOARD,
    TRACKPAD
}

@Composable
fun RemoteControlSection(
    wsState: WsState,
    sensitivity: Float,
    scale: Float,
    reverseScroll: Boolean,
    gestures: Map<String, String>,
    onEnsureConnected: () -> Unit,
    onModeChange: (ControlMode) -> Unit,
    onSensitivityChange: (Float) -> Unit,
    onScaleChange: (Float) -> Unit,
    onReverseScrollChange: (Boolean) -> Unit,
    onGestureChange: (String, String) -> Unit,
    onSendKey: (String) -> Unit,
    onSendType: (String) -> Unit,
    onSendMouseMove: (Float, Float, Float) -> Unit,
    onSendMouseClick: (Float, Float, String, Float) -> Unit,
    onSendScroll: (Int, Int) -> Unit,
    onSendHotkey: (List<String>) -> Unit,
    onToggleImmersiveTrackpad: () -> Unit,
    onTrackpadTouchActiveChanged: (Boolean) -> Unit = {}
) {
    var mode by remember { mutableStateOf(ControlMode.TRACKPAD) }
    var keyInputText by remember { mutableStateOf("") }
    var showGestureSettings by remember { mutableStateOf(false) }
    val extended = CrossBoardTheme.extendedColors

    LaunchedEffect(Unit) {
        onEnsureConnected()
    }

    CyberCard(
        label = "Control Panel",
        trailing = {
            val (wsBg, wsContent, wsText) = when (wsState) {
                is WsState.Connected -> Triple(extended.successContainer, extended.onSuccessContainer, "Connected")
                is WsState.Connecting -> Triple(extended.warningContainer, extended.onWarningContainer, "Connecting")
                is WsState.Error -> Triple(MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer, "Retry")
                is WsState.Disconnected -> Triple(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurfaceVariant, "Connect")
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = wsBg,
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .clickable { onEnsureConnected() }
                    .testTag("remote_ws_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(wsContent, CircleShape)
                    )
                    Text(
                        text = wsText,
                        color = wsContent,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    ) {
        // Mode Selector Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val isKeyActive = mode == ControlMode.KEYBOARD
            val isTrackpadActive = mode == ControlMode.TRACKPAD

            CyberButton(
                text = "Keyboard",
                onClick = {
                    onEnsureConnected()
                    mode = ControlMode.KEYBOARD
                    onModeChange(ControlMode.KEYBOARD)
                },
                icon = Icons.Outlined.Keyboard,
                isPrimary = isKeyActive,
                modifier = Modifier.weight(1f),
                testTag = "mode_keyboard_button"
            )

            CyberButton(
                text = "Trackpad",
                onClick = {
                    onEnsureConnected()
                    mode = ControlMode.TRACKPAD
                    onModeChange(ControlMode.TRACKPAD)
                },
                icon = Icons.Outlined.TouchApp,
                isPrimary = isTrackpadActive,
                modifier = Modifier.weight(1f),
                testTag = "mode_trackpad_button"
            )
        }

        // Fullscreen Trackpad Action inside Control Panel
        CyberButton(
            text = "Fullscreen",
            onClick = {
                onEnsureConnected()
                onToggleImmersiveTrackpad()
            },
            icon = Icons.Outlined.Fullscreen,
            isPrimary = false,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            testTag = "fullscreen_trackpad_button"
        )

        // KEYBOARD PANEL
        if (mode == ControlMode.KEYBOARD) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = keyInputText,
                    onValueChange = { newText ->
                        if (newText.length > keyInputText.length) {
                            val typedChar = newText.substring(keyInputText.length)
                            onSendType(typedChar)
                        }
                        keyInputText = ""
                    },
                    placeholder = {
                        Text(
                            "Tap to open keyboard and type...",
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("keyboard_input_field"),
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    )
                )

                Text(
                    text = "Special keys",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CyberButton(text = "Enter", onClick = { onSendKey("enter") }, icon = Icons.AutoMirrored.Outlined.KeyboardReturn, isPrimary = false, modifier = Modifier.weight(1f))
                    CyberButton(text = "Back", onClick = { onSendKey("backspace") }, icon = Icons.Outlined.Backspace, isPrimary = false, modifier = Modifier.weight(1f))
                    CyberButton(text = "Tab", onClick = { onSendKey("tab") }, icon = Icons.AutoMirrored.Outlined.KeyboardTab, isPrimary = false, modifier = Modifier.weight(1f))
                    CyberButton(text = "Esc", onClick = { onSendKey("escape") }, isPrimary = false, modifier = Modifier.weight(0.8f))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    CyberButton(text = "Up", onClick = { onSendKey("up") }, icon = Icons.Outlined.ArrowUpward, isPrimary = false, modifier = Modifier.weight(1f))
                    CyberButton(text = "Down", onClick = { onSendKey("down") }, icon = Icons.Outlined.ArrowDownward, isPrimary = false, modifier = Modifier.weight(1f))
                    CyberButton(text = "Left", onClick = { onSendKey("left") }, icon = Icons.AutoMirrored.Outlined.ArrowBack, isPrimary = false, modifier = Modifier.weight(1f))
                    CyberButton(text = "Right", onClick = { onSendKey("right") }, icon = Icons.AutoMirrored.Outlined.ArrowForward, isPrimary = false, modifier = Modifier.weight(1f))
                }
            }
        }

        // TRACKPAD PANEL
        if (mode == ControlMode.TRACKPAD) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                TrackpadSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .testTag("trackpad_touch_surface"),
                    sensitivity = sensitivity,
                    scale = scale,
                    reverseScroll = reverseScroll,
                    gestures = gestures,
                    onMouseMove = onSendMouseMove,
                    onMouseClick = onSendMouseClick,
                    onScroll = onSendScroll,
                    onHotkey = onSendHotkey,
                    onActiveTouchChanged = onTrackpadTouchActiveChanged
                )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CyberButton(
                                text = "Left",
                                onClick = { onSendMouseClick(0.5f, 0.5f, "left", scale) },
                                icon = Icons.Outlined.Mouse,
                                isPrimary = false,
                                modifier = Modifier.weight(1f),
                                testTag = "left_click_button"
                            )
                            CyberButton(
                                text = "Right",
                                onClick = { onSendMouseClick(0.5f, 0.5f, "right", scale) },
                                icon = Icons.Outlined.Mouse,
                                isPrimary = false,
                                modifier = Modifier.weight(1f),
                                testTag = "right_click_button"
                            )
                            CyberButton(
                                text = "Enter",
                                onClick = { onSendKey("enter") },
                                icon = Icons.AutoMirrored.Outlined.KeyboardReturn,
                                isPrimary = false,
                                modifier = Modifier.weight(1f),
                                testTag = "trackpad_enter_button"
                            )
                        }

                        // Reverse scroll option
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onReverseScrollChange(!reverseScroll) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = reverseScroll,
                                onCheckedChange = { onReverseScrollChange(it) }
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Reverse scroll direction",
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }

                        // Sensitivity Slider
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Sensitivity",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    String.format("%.1f", sensitivity),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Slider(
                                value = sensitivity,
                                onValueChange = onSensitivityChange,
                                valueRange = 1f..10f,
                                steps = 17
                            )
                        }

                        // Scale Slider
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Scale",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    String.format("%.2f", scale),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontFamily = JetBrainsMonoFontFamily,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Slider(
                                value = scale,
                                onValueChange = onScaleChange,
                                valueRange = 0.5f..2.0f
                            )
                        }

                        // Swipe Shortcuts Accordion
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showGestureSettings = !showGestureSettings }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Customize Swipe Gestures",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Icon(
                                imageVector = if (showGestureSettings) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                                contentDescription = if (showGestureSettings) "Hide" else "Show",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (showGestureSettings) {
                            GestureConfigSubPanel(
                                gestures = gestures,
                                onGestureChange = onGestureChange
                            )
                        }
                    }
                }
            }
        }

@Composable
private fun GestureConfigSubPanel(
    gestures: Map<String, String>,
    onGestureChange: (String, String) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Separate keys with '+' (e.g. alt+tab, win+n). Type 'off' to disable.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )

            Text(
                "3-Finger Gestures",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GestureInput("3-left", "Swipe left", gestures["3-left"] ?: "alt+shift+tab", onGestureChange, Modifier.weight(1f))
                GestureInput("3-right", "Swipe right", gestures["3-right"] ?: "alt+tab", onGestureChange, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GestureInput("3-up", "Swipe up", gestures["3-up"] ?: "ctrl+up", onGestureChange, Modifier.weight(1f))
                GestureInput("3-down", "Swipe down", gestures["3-down"] ?: "ctrl+down", onGestureChange, Modifier.weight(1f))
            }
            GestureInput("3-tap", "3-finger tap", gestures["3-tap"] ?: "win+s", onGestureChange, Modifier.fillMaxWidth())

            Spacer(modifier = Modifier.height(4.dp))
            Text(
                "4-Finger Gestures",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelLarge
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GestureInput("4-left", "Swipe left", gestures["4-left"] ?: "alt+left", onGestureChange, Modifier.weight(1f))
                GestureInput("4-right", "Swipe right", gestures["4-right"] ?: "alt+right", onGestureChange, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GestureInput("4-up", "Swipe up", gestures["4-up"] ?: "ctrl+alt+up", onGestureChange, Modifier.weight(1f))
                GestureInput("4-down", "Swipe down", gestures["4-down"] ?: "ctrl+alt+down", onGestureChange, Modifier.weight(1f))
            }
            GestureInput("4-tap", "4-finger tap", gestures["4-tap"] ?: "win+a", onGestureChange, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun GestureInput(
    key: String,
    label: String,
    value: String,
    onValueChange: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall
        )
        OutlinedTextField(
            value = value,
            onValueChange = { onValueChange(key, it) },
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ),
            textStyle = TextStyle(
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 12.sp
            )
        )
    }
}
