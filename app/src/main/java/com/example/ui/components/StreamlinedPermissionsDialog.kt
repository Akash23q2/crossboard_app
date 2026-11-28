package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.service.CrossBoardServerService
import com.example.service.OverlayNotificationManager
import com.example.ui.theme.CrossBoardTheme

@Composable
fun StreamlinedPermissionsDialog(
    isOpen: Boolean,
    onDismiss: () -> Unit,
    onShowToast: (String, Boolean) -> Unit,
    onTestPushNotification: (() -> Unit)? = null
) {
    if (!isOpen) return

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val extended = CrossBoardTheme.extendedColors

    var hasOverlay by remember {
        mutableStateOf(OverlayNotificationManager.canDrawOverlays(context))
    }
    var isBatteryExempt by remember {
        mutableStateOf(checkBatteryExempt(context))
    }
    var hasNotif by remember {
        mutableStateOf(checkNotificationPermission(context))
    }
    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasNotifListener by remember {
        mutableStateOf(com.example.service.CrossBoardNotificationListenerService.isNotificationAccessGranted(context))
    }

    var notifPromptAttempted by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasOverlay = OverlayNotificationManager.canDrawOverlays(context)
                isBatteryExempt = checkBatteryExempt(context)
                val nowHasNotif = checkNotificationPermission(context)
                if (nowHasNotif && !hasNotif) {
                    CrossBoardServerService.start(context)
                    CrossBoardServerService.refreshNotification(context)
                }
                hasNotif = nowHasNotif
                hasCamera = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                hasNotifListener = com.example.service.CrossBoardNotificationListenerService.isNotificationAccessGranted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        notifPromptAttempted = true
        hasNotif = granted
        if (granted) {
            CrossBoardServerService.start(context)
            CrossBoardServerService.refreshNotification(context)
        }
        onShowToast(if (granted) "Notification permission granted" else "Notification permission denied", granted)
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCamera = granted
        onShowToast(if (granted) "Camera permission granted" else "Camera permission denied", granted)
    }

    val allEssentialReady = hasOverlay && isBatteryExempt && hasNotif && hasCamera && hasNotifListener

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .testTag("streamlined_permissions_dialog"),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = if (allEssentialReady) extended.success else extended.warning,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            text = "Permissions",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleLarge
                        )
                    }

                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("close_permissions_dialog")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Summary Banner
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = if (allEssentialReady) extended.successContainer else extended.warningContainer
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (allEssentialReady) Icons.Outlined.CheckCircle else Icons.Outlined.Warning,
                            contentDescription = null,
                            tint = if (allEssentialReady) extended.onSuccessContainer else extended.onWarningContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (allEssentialReady) {
                                "Background & overlay permissions are ready. Popups will appear seamlessly over any app."
                            } else {
                                "Enable Display Over Other Apps to allow instant floating clipboard popups."
                            },
                            color = if (allEssentialReady) extended.onSuccessContainer else extended.onWarningContainer,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                PermissionCardItem(
                    title = "Display Over Other Apps",
                    detail = "Shows compact floating popups over any app so you can approve or dismiss clipboard sync instantly.",
                    isGranted = hasOverlay,
                    icon = Icons.Outlined.TouchApp,
                    actionText = if (hasOverlay) "Settings" else "Enable",
                    onAction = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            try {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:${context.packageName}")
                                )
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION))
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                PermissionCardItem(
                    title = "Battery Exemption",
                    detail = "Keeps the local CrossBoard bridge running reliably in the background.",
                    isGranted = isBatteryExempt,
                    icon = Icons.Outlined.BatteryChargingFull,
                    actionText = if (isBatteryExempt) "Exempt" else "Allow",
                    onAction = {
                        if (!isBatteryExempt && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            try {
                                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                context.startActivity(intent)
                            } catch (e: Exception) {
                                context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                PermissionCardItem(
                    title = "Notifications",
                    detail = "Displays the persistent background notification with a quick Exit button while running in the background.",
                    isGranted = hasNotif,
                    icon = Icons.Outlined.Notifications,
                    actionText = if (hasNotif) "Settings" else "Enable",
                    onAction = {
                        if (!hasNotif && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notifPromptAttempted) {
                            notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            openAppNotificationSettings(context)
                        }
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                PermissionCardItem(
                    title = "Camera (QR Scanner)",
                    detail = "Scans desktop CrossBoard QR codes to connect without typing an address.",
                    isGranted = hasCamera,
                    icon = Icons.Outlined.PhotoCamera,
                    actionText = if (hasCamera) "Granted" else "Enable",
                    onAction = {
                        if (!hasCamera) {
                            cameraLauncher.launch(Manifest.permission.CAMERA)
                        }
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

                PermissionCardItem(
                    title = "Notification Sync",
                    detail = "Forwards phone notifications with app icons to your paired PC via /pushnotification.",
                    isGranted = hasNotifListener,
                    icon = Icons.Outlined.Sync,
                    actionText = if (hasNotifListener) "Active" else "Enable",
                    onAction = {
                        com.example.service.CrossBoardNotificationListenerService.openNotificationAccessSettings(context)
                    }
                )

                Spacer(modifier = Modifier.height(18.dp))

                Text(
                    text = "Test Overlay & Push",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleSmall
                )

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    CyberButton(
                        text = "Test Now",
                        onClick = {
                            if (hasOverlay) {
                                OverlayNotificationManager.showClipboardReceivedPopup(
                                    context = context,
                                    clipboardContent = "Test clipboard sync from CrossBoard PC (Alt+C)",
                                    clientIp = "192.168.1.50"
                                )
                                onShowToast("Triggered overlay popup", true)
                            } else {
                                onShowToast("Enable Display Over Other Apps first", false)
                            }
                        },
                        icon = Icons.Outlined.TouchApp,
                        isPrimary = false,
                        modifier = Modifier.weight(1f),
                        testTag = "test_popup_now_button"
                    )

                    CyberButton(
                        text = "Test in 3s",
                        onClick = {
                            if (hasOverlay) {
                                onShowToast("Switch apps now — popup in 3s", true)
                                Handler(Looper.getMainLooper()).postDelayed({
                                    OverlayNotificationManager.showClipboardReceivedPopup(
                                        context = context,
                                        clipboardContent = "Hello from PC! [Delayed overlay test]",
                                        clientIp = "192.168.1.50"
                                    )
                                }, 3000L)
                            } else {
                                onShowToast("Enable Display Over Other Apps first", false)
                            }
                        },
                        icon = Icons.Outlined.PlayArrow,
                        isPrimary = false,
                        modifier = Modifier.weight(1f),
                        testTag = "test_popup_delayed_button"
                    )
                }

                if (onTestPushNotification != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    CyberButton(
                        text = "Test Push Notification to PC",
                        onClick = onTestPushNotification,
                        icon = Icons.Outlined.Send,
                        isPrimary = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionCardItem(
    title: String,
    detail: String,
    isGranted: Boolean,
    icon: ImageVector,
    actionText: String,
    onAction: () -> Unit
) {
    val extended = CrossBoardTheme.extendedColors
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            0.5.dp,
            if (isGranted) extended.success.copy(alpha = 0.35f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        )
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (isGranted) extended.success else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = title,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall
                    )
                }

                Surface(
                    color = if (isGranted) extended.successContainer else extended.warningContainer,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = if (isGranted) "Ready" else "Required",
                        color = if (isGranted) extended.onSuccessContainer else extended.onWarningContainer,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = detail,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onAction() },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isGranted) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = actionText,
                        color = if (isGranted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onPrimaryContainer,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}

private fun checkBatteryExempt(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    } else true
}

private fun checkNotificationPermission(context: Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    } else true
}

private fun openAppNotificationSettings(context: Context) {
    try {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        }
        context.startActivity(intent)
    } catch (e: Exception) {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.parse("package:${context.packageName}")
            }
        )
    }
}
