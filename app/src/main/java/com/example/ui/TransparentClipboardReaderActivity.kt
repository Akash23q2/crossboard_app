package com.example.ui

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import com.example.service.CrossBoardBridgeManager

/**
 * A completely translucent activity that briefly gains window focus
 * to comply with Android 10+ clipboard access restrictions.
 * It reads the primary clip, delivers it to the pending HTTP request,
 * and immediately finishes without launching the main application UI.
 */
class TransparentClipboardReaderActivity : Activity() {

    companion object {
        const val EXTRA_REQUEST_ID = "extra_request_id"
        private const val TAG = "TransparentClipReader"
    }

    private var requestId: String? = null
    private var isProcessed = false
    private val handler = Handler(Looper.getMainLooper())
    private val timeoutRunnable = Runnable {
        if (!isProcessed) {
            Log.w(TAG, "Window focus timed out; reading clipboard fallback")
            processClipboard()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestId = intent?.getStringExtra(EXTRA_REQUEST_ID)
        Log.d(TAG, "Transparent reader created for requestId: $requestId")

        // Safety timeout in case window focus event is delayed
        handler.postDelayed(timeoutRunnable, 1000L)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !isProcessed) {
            Log.d(TAG, "Gained window focus, reading clipboard now")
            processClipboard()
        }
    }

    override fun onResume() {
        super.onResume()
        if (hasWindowFocus() && !isProcessed) {
            processClipboard()
        }
    }

    private fun processClipboard() {
        if (isProcessed) return
        isProcessed = true
        handler.removeCallbacks(timeoutRunnable)

        val reqId = requestId
        if (reqId == null) {
            finishWithNoAnimation()
            return
        }

        try {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = if (clipboard.hasPrimaryClip()) {
                val clip = clipboard.primaryClip
                if (clip != null && clip.itemCount > 0) {
                    val item = clip.getItemAt(0)
                    item.coerceToText(this)?.toString() ?: ""
                } else {
                    ""
                }
            } else {
                ""
            }

            Log.d(TAG, "Successfully read clipboard: ${text.length} chars")
            CrossBoardBridgeManager.resolveRequest(reqId, text)

            val preview = if (text.length > 40) text.take(40) + "…" else text
            val toastMsg = if (text.isNotBlank()) "CrossBoard: Sent \"$preview\" to PC" else "CrossBoard: Sent (empty) to PC"
            try {
                Toast.makeText(this, toastMsg, Toast.LENGTH_SHORT).show()
            } catch (ignored: Exception) {}

        } catch (e: Exception) {
            Log.e(TAG, "Failed to read clipboard: ${e.message}", e)
            CrossBoardBridgeManager.resolveRequest(reqId, "")
        } finally {
            finishWithNoAnimation()
        }
    }

    private fun finishWithNoAnimation() {
        finish()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION")
            overridePendingTransition(0, 0)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        handler.removeCallbacks(timeoutRunnable)
        val reqId = requestId
        if (!isProcessed && reqId != null) {
            CrossBoardBridgeManager.resolveRequest(reqId, "")
        }
    }
}
