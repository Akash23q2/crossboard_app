package com.example.ui.sections

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ClipboardSyncLog
import com.example.data.DeviceServerState
import com.example.data.HealthStatus
import com.example.data.ServerHealth
import com.example.data.SyncDirection
import com.example.data.SyncStatus
import com.example.ui.components.CyberButton
import com.example.ui.components.CyberCard
import com.example.ui.components.SettingsHelpCard
import com.example.ui.theme.AccentColorScheme
import com.example.ui.theme.CrossBoardTheme
import com.example.ui.theme.JetBrainsMonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsSection(
    serverUrl: String,
    serverHealth: ServerHealth,
    serverState: DeviceServerState,
    syncHistory: List<ClipboardSyncLog>,
    useMonetDynamicColor: Boolean,
    selectedAccentScheme: AccentColorScheme,
    hasAllPermissions: Boolean,
    onUpdateServerUrl: (String) -> Unit,
    onRefreshHealth: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onOpenSubnetScan: () -> Unit,
    onToggleMonetDynamicColor: (Boolean) -> Unit,
    onSelectAccentScheme: (AccentColorScheme) -> Unit,
    onUpdatePort: (Int) -> Unit,
    onOpenPermissions: () -> Unit,
    onSimulateInbound: (String) -> Unit,
    onSimulateOutbound: () -> Unit,
    onTestPopup: () -> Unit,
    onTestPushNotification: () -> Unit,
    onClearHistory: () -> Unit,
    onShowToast: (String, Boolean) -> Unit
) {
    val extended = CrossBoardTheme.extendedColors
    var pcAddressInput by remember(serverUrl) {
        mutableStateOf(
            serverUrl.trim()
                .removePrefix("http://")
                .removePrefix("https://")
                .substringBefore("/")
        )
    }
    var portInput by remember(serverState.port) { mutableStateOf(serverState.port.toString()) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        // 1. Target PC Server IP (moved from homescreen)
        CyberCard(
            label = "PC Server",
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val isOnline = serverHealth.status == HealthStatus.ONLINE
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (isOnline) extended.successContainer else MaterialTheme.colorScheme.surfaceContainerHighest
                    ) {
                        Text(
                            text = if (isOnline) "Online" else "Offline",
                            color = if (isOnline) extended.onSuccessContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(
                        onClick = onRefreshHealth,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("settings_refresh_health_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Refresh PC server connection",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = pcAddressInput,
                    onValueChange = { pcAddressInput = it },
                    label = { Text("Server IP & Port", style = MaterialTheme.typography.labelSmall) },
                    placeholder = {
                        Text(
                            "192.168.1.50:8080",
                            fontFamily = JetBrainsMonoFontFamily,
                            fontSize = 13.sp
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_server_url_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 13.sp
                    ),
                    singleLine = true
                )

                CyberButton(
                    text = "Save",
                    onClick = {
                        val trimmed = pcAddressInput.trim()
                        if (trimmed.isNotEmpty()) {
                            onUpdateServerUrl(trimmed)
                        } else {
                            onShowToast("Enter a valid server address", false)
                        }
                    },
                    isPrimary = true,
                    testTag = "settings_save_server_url_button",
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CyberButton(
                    text = "Scan Devices",
                    icon = Icons.Outlined.Radar,
                    onClick = onOpenSubnetScan,
                    isPrimary = false,
                    testTag = "settings_scan_subnet_button",
                    modifier = Modifier.weight(1f)
                )

                CyberButton(
                    text = "Scan QR",
                    icon = Icons.Outlined.QrCodeScanner,
                    onClick = onOpenQrScanner,
                    isPrimary = false,
                    testTag = "settings_scan_qr_button",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 2. App Background HTTP Server (Port only — IP hidden)
        CyberCard(
            label = "App HTTP Server",
            trailing = {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (serverState.isRunning) extended.successContainer else MaterialTheme.colorScheme.surfaceContainerHighest
                ) {
                    Text(
                        text = if (serverState.isRunning) "Port ${serverState.port}" else "Starting...",
                        color = if (serverState.isRunning) extended.onSuccessContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        ) {
            Text(
                text = "Runs automatically in the background on port ${serverState.port}. Tap Exit in the persistent notification to disable.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 14.dp)
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = portInput,
                    onValueChange = { input ->
                        portInput = input.filter { it.isDigit() }.take(5)
                    },
                    label = { Text("Server Port (default 80)", style = MaterialTheme.typography.labelSmall) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("settings_port_input"),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer
                    ),
                    textStyle = TextStyle(
                        fontFamily = JetBrainsMonoFontFamily,
                        fontSize = 14.sp
                    ),
                    singleLine = true
                )

                CyberButton(
                    text = "Save",
                    onClick = {
                        val parsed = portInput.trim().toIntOrNull()
                        if (parsed != null && parsed in 1..65535) {
                            onUpdatePort(parsed)
                        } else {
                            onShowToast("Enter a valid port (1-65535)", false)
                        }
                    },
                    isPrimary = true,
                    testTag = "settings_save_port_button",
                    modifier = Modifier.padding(top = 6.dp)
                )
            }
        }

        // 3. Appearance (Android 12+ Monet & Custom Accent Schemes)
        CyberCard(
            label = "Appearance",
            trailing = {
                val monetActive = useMonetDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondary)
                    )
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiary)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (monetActive) "Monet" else selectedAccentScheme.label,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        ) {
            val monetSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
            val monetActive = useMonetDynamicColor && monetSupported
            val isDark = isSystemInDarkTheme()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Palette,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Wallpaper Accent (Monet)",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = if (monetSupported) {
                                if (monetActive) "Live wallpaper colors active" else "Using ${selectedAccentScheme.label} accent"
                            } else {
                                "Requires Android 12+ · Using ${selectedAccentScheme.label}"
                            },
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Switch(
                    checked = monetActive,
                    enabled = monetSupported,
                    onCheckedChange = onToggleMonetDynamicColor,
                    modifier = Modifier.testTag("settings_monet_switch")
                )
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 14.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )

            Text(
                text = "Custom Accent Schemes",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 10.dp)
            )

            val schemeRows = remember { AccentColorScheme.entries.chunked(3) }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                schemeRows.forEach { rowSchemes ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowSchemes.forEach { scheme ->
                            val isSelected = !monetActive && selectedAccentScheme == scheme
                            val swatchPrimary = if (isDark) scheme.previewDark else scheme.previewLight
                            val swatchContainer = if (isDark) scheme.previewContainerDark else scheme.previewContainerLight

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onSelectAccentScheme(scheme) }
                                    .testTag("accent_scheme_${scheme.key.lowercase()}"),
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainer
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 0.5.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                    }
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 8.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(28.dp)
                                            .clip(CircleShape)
                                            .background(swatchContainer),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .clip(CircleShape)
                                                .background(swatchPrimary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (isSelected) {
                                                Icon(
                                                    imageVector = Icons.Outlined.Check,
                                                    contentDescription = "${scheme.label} selected",
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = scheme.label,
                                        color = if (isSelected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 4. Permissions Management
        CyberCard(
            label = "Permissions",
            trailing = {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (hasAllPermissions) extended.successContainer else extended.warningContainer
                ) {
                    Text(
                        text = if (hasAllPermissions) "All ready" else "Action needed",
                        color = if (hasAllPermissions) extended.onSuccessContainer else extended.onWarningContainer,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }
        ) {
            Text(
                text = "Manage overlay popups, battery exemption, camera QR access, and notification sync.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            CyberButton(
                text = "Manage Permissions",
                icon = Icons.Outlined.Shield,
                onClick = onOpenPermissions,
                isPrimary = !hasAllPermissions,
                testTag = "settings_permissions_button",
                modifier = Modifier.fillMaxWidth()
            )
        }

        // 5. Help & Setup Guide
        SettingsHelpCard(onShowToast = onShowToast)

        // 6. Diagnostics & Testing
        CyberCard(label = "Diagnostics & Testing") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CyberButton(
                        text = "PC Copy (Alt+C)",
                        onClick = {
                            onSimulateInbound("CrossBoard PC Test: " + System.currentTimeMillis())
                        },
                        isPrimary = false,
                        modifier = Modifier.weight(1f)
                    )
                    CyberButton(
                        text = "PC Read (Alt+V)",
                        onClick = onSimulateOutbound,
                        isPrimary = false,
                        modifier = Modifier.weight(1f)
                    )
                }

                CyberButton(
                    text = "Test Floating Popup",
                    icon = Icons.Outlined.TouchApp,
                    onClick = onTestPopup,
                    isPrimary = false,
                    modifier = Modifier.fillMaxWidth()
                )

                CyberButton(
                    text = "Test Push Notification to PC",
                    icon = Icons.Outlined.Send,
                    onClick = onTestPushNotification,
                    isPrimary = false,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // 6. Recent Clipboard Sync Log
        if (syncHistory.isNotEmpty()) {
            CyberCard(
                label = "Recent Activity",
                trailing = {
                    IconButton(onClick = onClearHistory, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Delete,
                            contentDescription = "Clear activity log",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }
                    syncHistory.take(8).forEach { item ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        val isDown = item.direction == SyncDirection.INBOUND_FROM_PC
                                        Text(
                                            text = if (isDown) "PC → Phone" else "Phone → PC",
                                            color = if (isDown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = timeFormat.format(Date(item.timestamp)),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontFamily = JetBrainsMonoFontFamily,
                                            fontSize = 10.sp
                                        )
                                    }
                                    val preview = when {
                                        item.content.isBlank() -> "(empty)"
                                        item.content.length > 50 -> item.content.take(50) + "…"
                                        else -> item.content
                                    }
                                    Text(
                                        text = preview,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = if (item.status == SyncStatus.SUCCESS) extended.successContainer else MaterialTheme.colorScheme.errorContainer
                                ) {
                                    Text(
                                        text = item.status.name,
                                        color = if (item.status == SyncStatus.SUCCESS) extended.onSuccessContainer else MaterialTheme.colorScheme.onErrorContainer,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
