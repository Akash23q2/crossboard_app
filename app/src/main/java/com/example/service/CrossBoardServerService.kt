package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.ui.TransparentClipboardReaderActivity

class CrossBoardServerService : Service() {

    companion object {
        private const val LEGACY_CHANNEL_SERVICE = "crossboard_service_channel"
        const val CHANNEL_SERVICE = "crossboard_bg_service_v2"
        const val CHANNEL_REQUESTS = "crossboard_requests_channel"
        const val CHANNEL_CONNECTION = "crossboard_connection_channel"
        const val NOTIFICATION_ID_SERVICE = 1001
        const val NOTIFICATION_ID_BASE_REQUEST = 2000
        const val NOTIFICATION_ID_CLIPBOARD_SYNCED = 1002
        const val NOTIFICATION_ID_SERVER_CONNECTED = 1003

        const val ACTION_EXIT_APP = "com.example.crossboard.ACTION_EXIT_APP"

        private const val TAG = "CrossBoardService"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            if (CrossBoardBridgeManager.isExitRequested) return
            try {
                val intent = Intent(context, CrossBoardServerService::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start CrossBoardServerService: ${e.message}")
            }
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context, CrossBoardServerService::class.java)
                context.stopService(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to stop CrossBoardServerService: ${e.message}")
            }
        }

        /**
         * Cleanly exits the background bridge, dismisses all notifications/overlays,
         * stops the foreground service, and signals MainActivity to finish and remove its task.
         */
        fun exitApp(context: Context) {
            val appCtx = context.applicationContext
            CrossBoardBridgeManager.requestAppExit()
            OverlayNotificationManager.dismissCurrent()
            stop(appCtx)
            cancelAllNotifications(appCtx)
        }

        /**
         * Ensures the persistent background Exit notification is posted and up-to-date.
         * Safe to call from both foreground (e.g. after POST_NOTIFICATIONS is granted)
         * and background transitions (e.g. MainActivity.onStop).
         */
        fun refreshNotification(context: Context) {
            val appCtx = context.applicationContext
            if (CrossBoardBridgeManager.isExitRequested) return
            if (!hasPostNotificationPermission(appCtx)) return
            try {
                ensureNotificationChannels(appCtx)
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.notify(NOTIFICATION_ID_SERVICE, buildForegroundNotification(appCtx))
            } catch (e: Exception) {
                Log.e(TAG, "Failed to refresh foreground notification: ${e.message}")
            }
        }

        fun cancelAllNotifications(context: Context) {
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(NOTIFICATION_ID_SERVICE)
                nm.cancel(NOTIFICATION_ID_BASE_REQUEST)
                nm.cancel(NOTIFICATION_ID_CLIPBOARD_SYNCED)
                nm.cancel(NOTIFICATION_ID_SERVER_CONNECTED)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to cancel notifications: ${e.message}")
            }
        }

        private fun hasPostNotificationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
        }

        fun ensureNotificationChannels(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

                // Remove legacy low-importance channel that hid the notification in the silent section
                try {
                    nm.deleteNotificationChannel(LEGACY_CHANNEL_SERVICE)
                } catch (ignored: Exception) {}

                // Visible, silent channel for persistent background status & Exit action
                val serviceChannel = NotificationChannel(
                    CHANNEL_SERVICE,
                    context.getString(R.string.notification_bg_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = context.getString(R.string.notification_bg_channel_desc)
                    setSound(null, null)
                    enableVibration(false)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }

                // High-priority channel for Heads-Up popup notification when PC requests clipboard
                val requestChannel = NotificationChannel(
                    CHANNEL_REQUESTS,
                    "Clipboard Sync Requests & Popups",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Popup notifications for clipboard sync and requests"
                    enableVibration(true)
                    setShowBadge(true)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }

                val connectionChannel = NotificationChannel(
                    CHANNEL_CONNECTION,
                    context.getString(R.string.notification_connection_channel_name),
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = context.getString(R.string.notification_connection_channel_desc)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }

                nm.createNotificationChannel(serviceChannel)
                nm.createNotificationChannel(requestChannel)
                nm.createNotificationChannel(connectionChannel)
            }
        }

        fun buildForegroundNotification(context: Context): Notification {
            val openAppIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val openAppPendingIntent = PendingIntent.getActivity(
                context,
                0,
                openAppIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val exitIntent = Intent(context, ClipboardActionReceiver::class.java).apply {
                action = ClipboardActionReceiver.ACTION_STOP_SERVICE
            }
            val exitPendingIntent = PendingIntent.getBroadcast(
                context,
                1,
                exitIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val isServerConnected = CrossBoardBridgeManager.isServerConnected.value
            val statusText = context.getString(
                if (isServerConnected) {
                    R.string.notification_bg_server_connected
                } else {
                    R.string.notification_bg_server_disconnected
                }
            )

            return NotificationCompat.Builder(context, CHANNEL_SERVICE)
                .setSmallIcon(R.drawable.ic_notification_bridge)
                .setContentTitle(context.getString(R.string.notification_bg_title))
                .setContentText(statusText)
                .setContentIntent(openAppPendingIntent)
                .setOngoing(true)
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .addAction(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    context.getString(R.string.notification_action_exit),
                    exitPendingIntent
                )
                .build()
        }

        fun notifyServerConnected(context: Context, serverUrl: String?) {
            val appCtx = context.applicationContext
            if (CrossBoardBridgeManager.isExitRequested) return
            if (!hasPostNotificationPermission(appCtx)) return
            try {
                ensureNotificationChannels(appCtx)
                val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

                val openAppIntent = Intent(appCtx, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
                val openAppPendingIntent = PendingIntent.getActivity(
                    appCtx,
                    2,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val displayTarget = serverUrl
                    ?.trim()
                    ?.removePrefix("https://")
                    ?.removePrefix("http://")
                    ?.substringBefore("/")
                    ?.takeIf { it.isNotBlank() }

                val bodyText = if (displayTarget != null) {
                    appCtx.getString(R.string.notification_server_connected_text, displayTarget)
                } else {
                    appCtx.getString(R.string.notification_server_connected_generic)
                }

                val notification = NotificationCompat.Builder(appCtx, CHANNEL_CONNECTION)
                    .setSmallIcon(R.drawable.ic_notification_bridge)
                    .setContentTitle(appCtx.getString(R.string.notification_server_connected_title))
                    .setContentText(bodyText)
                    .setContentIntent(openAppPendingIntent)
                    .setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS)
                    .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .build()

                nm.notify(NOTIFICATION_ID_SERVER_CONNECTED, notification)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to post server connected notification: ${e.message}")
            }
        }

        fun dismissServerConnectedNotification(context: Context) {
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(NOTIFICATION_ID_SERVER_CONNECTED)
            } catch (e: Exception) {
                Log.w(TAG, "Failed to dismiss server connected notification: ${e.message}")
            }
        }

        fun showClipboardRequestNotification(context: Context, requestId: String, clientIp: String) {
            if (!hasPostNotificationPermission(context)) return
            ensureNotificationChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            // Intent to allow: launches transparent reader activity without opening main app
            val allowIntent = Intent(context, TransparentClipboardReaderActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(TransparentClipboardReaderActivity.EXTRA_REQUEST_ID, requestId)
            }
            val allowPendingIntent = PendingIntent.getActivity(
                context,
                requestId.hashCode(),
                allowIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // Intent to deny: sends broadcast to ClipboardActionReceiver
            val denyIntent = Intent(context, ClipboardActionReceiver::class.java).apply {
                action = ClipboardActionReceiver.ACTION_DENY_CLIPBOARD
                putExtra(ClipboardActionReceiver.EXTRA_REQUEST_ID, requestId)
            }
            val denyPendingIntent = PendingIntent.getBroadcast(
                context,
                requestId.hashCode() + 1,
                denyIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_REQUESTS)
                .setSmallIcon(R.drawable.ic_notification_bridge)
                .setContentTitle("PC Requesting Phone Clipboard")
                .setContentText("CrossBoard PC ($clientIp) requested Alt+V clipboard read")
                .setStyle(NotificationCompat.BigTextStyle().bigText("CrossBoard PC ($clientIp) is requesting your phone clipboard. Tap ALLOW to send current clipboard to PC, or DENY to block."))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setCategory(NotificationCompat.CATEGORY_CALL)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .addAction(android.R.drawable.ic_menu_send, "ALLOW", allowPendingIntent)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "DENY", denyPendingIntent)
                .build()

            nm.notify(NOTIFICATION_ID_BASE_REQUEST, notification)
        }

        fun dismissClipboardRequestNotification(context: Context, requestId: String) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.cancel(NOTIFICATION_ID_BASE_REQUEST)
        }

        fun notifyClipboardUpdated(context: Context, text: String) {
            if (!hasPostNotificationPermission(context)) return
            ensureNotificationChannels(context)
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val preview = if (text.length > 60) text.take(60) + "…" else text

            val dismissIntent = Intent(context, ClipboardActionReceiver::class.java).apply {
                action = ClipboardActionReceiver.ACTION_DISMISS_POPUP
            }
            val dismissPendingIntent = PendingIntent.getBroadcast(
                context,
                999,
                dismissIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notif = NotificationCompat.Builder(context, CHANNEL_REQUESTS)
                .setSmallIcon(R.drawable.ic_notification_bridge)
                .setContentTitle("Synced from PC (Alt+C)")
                .setContentText(preview)
                .setStyle(NotificationCompat.BigTextStyle().bigText("Copied from PC: \"$preview\""))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setAutoCancel(true)
                .setTimeoutAfter(7000L)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, "OK", dismissPendingIntent)
                .build()
            nm.notify(NOTIFICATION_ID_CLIPBOARD_SYNCED, notif)
        }
    }

    private var wakeLock: android.os.PowerManager.WakeLock? = null

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "Service onCreate")
        isRunning = true
        CrossBoardBridgeManager.initialize(this)
        ensureNotificationChannels(this)

        try {
            val pm = getSystemService(Context.POWER_SERVICE) as android.os.PowerManager
            wakeLock = pm.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "CrossBoard::ServerWakeLock").apply {
                setReferenceCounted(false)
                acquire(24 * 60 * 60 * 1000L)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed acquiring WakeLock: ${e.message}")
        }

        startForegroundCompat(buildForegroundNotification(this))
        CrossBoardBridgeManager.startServer()
        refreshNotification(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.d(TAG, "Service onStartCommand action=${intent?.action}")
        if (intent?.action == ACTION_EXIT_APP || CrossBoardBridgeManager.isExitRequested) {
            exitApp(this)
            stopSelf()
            return START_NOT_STICKY
        }

        isRunning = true
        CrossBoardBridgeManager.initialize(this)
        CrossBoardBridgeManager.refreshNetworkIp()
        if (!CrossBoardBridgeManager.serverState.value.isRunning) {
            CrossBoardBridgeManager.startServer()
        }
        startForegroundCompat(buildForegroundNotification(this))
        refreshNotification(this)
        return START_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w(TAG, "Foreground service timeout reached for type $fgsType; stopping cleanly")
        exitApp(applicationContext)
        stopSelf()
    }

    override fun onDestroy() {
        Log.d(TAG, "Service onDestroy")
        isRunning = false
        try {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping foreground state: ${e.message}")
        }
        try {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Error releasing WakeLock: ${e.message}")
        }
        wakeLock = null
        OverlayNotificationManager.dismissCurrent()
        CrossBoardBridgeManager.stopServer()
        cancelAllNotifications(this)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundCompat(notification: Notification) {
        try {
            val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            } else {
                0
            }
            ServiceCompat.startForeground(this, NOTIFICATION_ID_SERVICE, notification, serviceType)
        } catch (e: Exception) {
            Log.e(TAG, "Failed startForeground with type: ${e.message}")
            try {
                startForeground(NOTIFICATION_ID_SERVICE, notification)
            } catch (e2: Exception) {
                Log.e(TAG, "Fallback startForeground failed: ${e2.message}")
            }
        }
    }
}
