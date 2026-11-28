package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

import android.app.NotificationManager
import android.widget.Toast

class ClipboardActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_DENY_CLIPBOARD = "com.example.crossboard.ACTION_DENY_CLIPBOARD"
        const val ACTION_STOP_SERVICE = "com.example.crossboard.ACTION_STOP_SERVICE"
        const val ACTION_DISMISS_POPUP = "com.example.crossboard.ACTION_DISMISS_POPUP"
        const val EXTRA_REQUEST_ID = "extra_request_id"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        Log.d("ClipboardActionReceiver", "Received action: $action")

        when (action) {
            ACTION_DENY_CLIPBOARD -> {
                val requestId = intent.getStringExtra(EXTRA_REQUEST_ID) ?: return
                CrossBoardBridgeManager.resolveRequest(requestId, "")
                CrossBoardServerService.dismissClipboardRequestNotification(context, requestId)
                OverlayNotificationManager.dismissCurrent()
            }
            ACTION_STOP_SERVICE -> {
                CrossBoardServerService.exitApp(context)
                try {
                    Toast.makeText(
                        context,
                        context.getString(com.example.R.string.toast_app_exited),
                        Toast.LENGTH_SHORT
                    ).show()
                } catch (ignored: Exception) {}
            }
            ACTION_DISMISS_POPUP -> {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.cancel(1002)
                OverlayNotificationManager.dismissCurrent()
            }
        }
    }
}
