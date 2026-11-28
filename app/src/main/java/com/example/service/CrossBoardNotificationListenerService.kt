package com.example.service

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.example.data.AppRepository
import com.example.data.PreferencesManager
import com.example.data.PushNotificationPayload
import com.example.network.CrossBoardClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Android NotificationListenerService that captures incoming status bar notifications
 * and pushes them to the CrossBoard desktop server via POST /pushnotification.
 */
class CrossBoardNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val client by lazy {
        CrossBoardClient(
            tokenProvider = { PreferencesManager(applicationContext).getAuthToken() },
            onUnauthorized = {
                PreferencesManager(applicationContext).clearPairingSession()
            }
        )
    }

    companion object {
        private const val TAG = "CrossBoardNotifListener"

        private val _isServiceConnected = MutableStateFlow(false)
        val isServiceConnected: StateFlow<Boolean> = _isServiceConnected.asStateFlow()

        private val _recentPushedNotifications = MutableStateFlow<List<PushNotificationPayload>>(emptyList())
        val recentPushedNotifications: StateFlow<List<PushNotificationPayload>> = _recentPushedNotifications.asStateFlow()

        fun clearHistory() {
            _recentPushedNotifications.value = emptyList()
        }

        fun recordNotification(payload: PushNotificationPayload) {
            val list = _recentPushedNotifications.value.toMutableList()
            list.add(0, payload)
            if (list.size > 50) {
                _recentPushedNotifications.value = list.take(50)
            } else {
                _recentPushedNotifications.value = list
            }
        }

        /**
         * Checks whether notification listener permission is granted by the user.
         */
        fun isNotificationAccessGranted(context: Context): Boolean {
            val pkgName = context.packageName
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            if (!flat.isNullOrEmpty()) {
                val names = flat.split(":")
                for (name in names) {
                    val cn = ComponentName.unflattenFromString(name)
                    if (cn != null && cn.packageName == pkgName) {
                        return true
                    }
                }
            }
            return false
        }

        /**
         * Launches Android system settings to allow user to toggle Notification Access.
         */
        fun openNotificationAccessSettings(context: Context) {
            try {
                val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                Log.w(TAG, "Failed opening notification listener settings: ${e.message}")
            }
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        _isServiceConnected.value = true
        Log.i(TAG, "CrossBoard NotificationListenerService connected & active")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        _isServiceConnected.value = false
        Log.w(TAG, "CrossBoard NotificationListenerService disconnected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        if (sbn == null) return

        val context = applicationContext
        val prefs = PreferencesManager(context)

        val serverUrl = prefs.serverUrl.trim()
        if (serverUrl.isBlank()) {
            Log.d(TAG, "Skipping notification: Server URL is not configured")
            return
        }

        val pkg = sbn.packageName ?: return

        // 2. Ignore notifications from our own app
        if (pkg == context.packageName) {
            return
        }

        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return

        // Ignore ongoing sticky notifications (e.g. download progress, media player controls) unless user notification
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        if (sbn.isOngoing && !isGroupSummary) {
            // Check if it's a messaging or call style notification
            val isMessaging = notification.category == Notification.CATEGORY_MESSAGE ||
                    notification.category == Notification.CATEGORY_CALL
            if (!isMessaging) {
                return
            }
        }

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim() ?: ""
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
            ?: ""

        // Skip completely empty notifications
        if (title.isBlank() && text.isBlank()) {
            return
        }

        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim() ?: ""

        val pm = context.packageManager
        val appName = try {
            val appInfo = if (Build.VERSION.SDK_INT >= 33) {
                pm.getApplicationInfo(pkg, android.content.pm.PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
            }
            pm.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            pkg
        }

        // Get WebP Base64 icon from AppRepository
        val appRepo = AppRepository(context)
        val iconBase64 = appRepo.getIconBase64ForPackage(pkg)

        val payload = PushNotificationPayload(
            id = sbn.key.ifBlank { "${sbn.id}_${sbn.postTime}" },
            packageName = pkg,
            appName = appName,
            title = title,
            text = text,
            subText = subText,
            timestamp = sbn.postTime,
            icon = iconBase64,
            isClearable = sbn.isClearable
        )

        serviceScope.launch {
            try {
                val result = client.pushNotification(serverUrl, payload)
                if (result.isSuccess) {
                    recordNotification(payload)
                    Log.d(TAG, "Successfully pushed notification from $appName: $title to $serverUrl/pushnotification")
                } else {
                    Log.w(TAG, "Failed pushing notification from $appName: ${result.exceptionOrNull()?.message}")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error pushing notification: ${e.message}")
            }
        }
    }
}
