package com.example.service

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.example.data.PreferencesManager

object OverlayNotificationManager {

    private const val TAG = "OverlayNotifManager"
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var currentOverlayView: View? = null
    private var autoDismissRunnable: Runnable? = null

    private data class OverlayPalette(
        val surface: Int,
        val border: Int,
        val primary: Int,
        val onPrimary: Int,
        val onSurface: Int,
        val onSurfaceVariant: Int,
        val error: Int
    )

    private fun resolveOverlayPalette(context: Context): OverlayPalette {
        val isDark = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val useMonet = PreferencesManager(context).useMonetDynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        return if (useMonet) {
            if (isDark) {
                OverlayPalette(
                    surface = ContextCompat.getColor(context, android.R.color.system_neutral1_900),
                    border = ContextCompat.getColor(context, android.R.color.system_neutral2_700),
                    primary = ContextCompat.getColor(context, android.R.color.system_accent1_200),
                    onPrimary = ContextCompat.getColor(context, android.R.color.system_accent1_800),
                    onSurface = ContextCompat.getColor(context, android.R.color.system_neutral1_100),
                    onSurfaceVariant = ContextCompat.getColor(context, android.R.color.system_neutral2_300),
                    error = Color.parseColor("#F2B8B5")
                )
            } else {
                OverlayPalette(
                    surface = ContextCompat.getColor(context, android.R.color.system_neutral1_50),
                    border = ContextCompat.getColor(context, android.R.color.system_neutral2_200),
                    primary = ContextCompat.getColor(context, android.R.color.system_accent1_600),
                    onPrimary = Color.WHITE,
                    onSurface = ContextCompat.getColor(context, android.R.color.system_neutral1_900),
                    onSurfaceVariant = ContextCompat.getColor(context, android.R.color.system_neutral2_600),
                    error = Color.parseColor("#B3261E")
                )
            }
        } else {
            // Chocolate Brown default minimalist palette
            if (isDark) {
                OverlayPalette(
                    surface = Color.parseColor("#231D1A"),
                    border = Color.parseColor("#4A3D37"),
                    primary = Color.parseColor("#E4BFA9"),
                    onPrimary = Color.parseColor("#422114"),
                    onSurface = Color.parseColor("#EFE6E1"),
                    onSurfaceVariant = Color.parseColor("#C8B7AF"),
                    error = Color.parseColor("#F2B8B5")
                )
            } else {
                OverlayPalette(
                    surface = Color.parseColor("#FBF8F6"),
                    border = Color.parseColor("#D8C8C0"),
                    primary = Color.parseColor("#6D4433"),
                    onPrimary = Color.WHITE,
                    onSurface = Color.parseColor("#201A17"),
                    onSurfaceVariant = Color.parseColor("#53443E"),
                    error = Color.parseColor("#B3261E")
                )
            }
        }
    }

    fun canDrawOverlays(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Settings.canDrawOverlays(context)
        } else {
            true
        }
    }

    private fun dismissCurrentInternal() {
        autoDismissRunnable?.let {
            mainHandler.removeCallbacks(it)
            autoDismissRunnable = null
        }
        val view = currentOverlayView
        if (view != null) {
            try {
                val wm = view.context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                wm.removeView(view)
            } catch (e: Exception) {
                Log.w(TAG, "Error removing overlay view: ${e.message}")
            }
            currentOverlayView = null
        }
    }

    /**
     * Shows a compact floating popup notification directly on screen (over any application)
     * when clipboard text is received from the PC (Alt+C).
     */
    fun showClipboardReceivedPopup(
        context: Context,
        clipboardContent: String,
        clientIp: String = "PC",
        autoDismissMs: Long = 7000L
    ) {
        val appContext = context.applicationContext

        mainHandler.post {
            if (!canDrawOverlays(appContext)) {
                Log.d(TAG, "Overlay permission not granted; skipping on-screen popup")
                Toast.makeText(
                    appContext,
                    "Clipboard synced from PC",
                    Toast.LENGTH_SHORT
                ).show()
                return@post
            }

            dismissCurrentInternal()

            try {
                val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                val dp = appContext.resources.displayMetrics.density
                val palette = resolveOverlayPalette(appContext)

                fun toPx(dpVal: Int): Int = (dpVal * dp).toInt()

                val rootLayout = FrameLayout(appContext).apply {
                    setPadding(toPx(20), 0, toPx(20), 0)
                }

                val cardShape = GradientDrawable().apply {
                    setColor(palette.surface)
                    setStroke(toPx(1), palette.border)
                    cornerRadius = dp * 20f
                }

                val cardLayout = LinearLayout(appContext).apply {
                    orientation = LinearLayout.VERTICAL
                    background = cardShape
                    elevation = dp * 10f
                    setPadding(toPx(16), toPx(12), toPx(16), toPx(12))
                }

                // Header Row
                val headerRow = LinearLayout(appContext).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }

                val titleView = TextView(appContext).apply {
                    text = "Clipboard Synced"
                    setTextColor(palette.primary)
                    textSize = 13f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }

                val closeBtn = TextView(appContext).apply {
                    text = "✕"
                    setTextColor(palette.onSurfaceVariant)
                    textSize = 14f
                    setPadding(toPx(8), 0, toPx(4), 0)
                    setOnClickListener { dismissCurrent() }
                }

                headerRow.addView(titleView)
                headerRow.addView(closeBtn)
                cardLayout.addView(headerRow)

                // Body Preview
                val previewSnippet = if (clipboardContent.length > 90) clipboardContent.take(90) + "…" else clipboardContent
                val bodyView = TextView(appContext).apply {
                    text = previewSnippet
                    setTextColor(palette.onSurface)
                    textSize = 12.5f
                    typeface = Typeface.SANS_SERIF
                    setPadding(0, toPx(6), 0, toPx(8))
                    maxLines = 2
                }
                cardLayout.addView(bodyView)

                // Compact footer row with metadata & OK button
                val footerRow = LinearLayout(appContext).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }

                val metaView = TextView(appContext).apply {
                    text = "${clipboardContent.length} chars · $clientIp"
                    setTextColor(palette.onSurfaceVariant)
                    textSize = 11f
                    typeface = Typeface.SANS_SERIF
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                footerRow.addView(metaView)

                val okBtnDrawable = GradientDrawable().apply {
                    setColor(palette.primary)
                    cornerRadius = dp * 12f
                }
                val okButton = Button(appContext).apply {
                    text = "OK"
                    isAllCaps = false
                    setTextColor(palette.onPrimary)
                    textSize = 12f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    background = RippleDrawable(ColorStateList.valueOf(Color.WHITE), okBtnDrawable, null)
                    minHeight = 0
                    minimumHeight = 0
                    setPadding(toPx(16), toPx(6), toPx(16), toPx(6))
                    setOnClickListener { dismissCurrentInternal() }
                }
                footerRow.addView(okButton)
                cardLayout.addView(footerRow)

                val cardParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
                rootLayout.addView(cardLayout, cardParams)

                val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }

                val layoutParams = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    windowType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = toPx(42)
                }

                wm.addView(rootLayout, layoutParams)
                currentOverlayView = rootLayout

                val runnable = Runnable { dismissCurrentInternal() }
                autoDismissRunnable = runnable
                mainHandler.postDelayed(runnable, autoDismissMs)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to display overlay popup: ${e.message}", e)
            }
        }
    }

    /**
     * Shows a popup prompt directly on any screen when PC requests the phone clipboard (Alt+V).
     */
    fun showClipboardConsentPopup(
        context: Context,
        requestId: String,
        clientIp: String,
        onAllow: (String) -> Unit,
        onDeny: (String) -> Unit,
        timeoutMs: Long = 25000L
    ) {
        val appContext = context.applicationContext

        mainHandler.post {
            if (!canDrawOverlays(appContext)) {
                Log.d(TAG, "Overlay permission not granted; skipping consent popup")
                Toast.makeText(
                    appContext,
                    "PC requesting clipboard — open CrossBoard to approve",
                    Toast.LENGTH_LONG
                ).show()
                return@post
            }

            dismissCurrentInternal()

            try {
                val wm = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                val dp = appContext.resources.displayMetrics.density
                val palette = resolveOverlayPalette(appContext)
                fun toPx(dpVal: Int): Int = (dpVal * dp).toInt()

                val rootLayout = FrameLayout(appContext).apply {
                    setPadding(toPx(18), 0, toPx(18), 0)
                }

                val cardShape = GradientDrawable().apply {
                    setColor(palette.surface)
                    setStroke(toPx(1), palette.border)
                    cornerRadius = dp * 22f
                }

                val cardLayout = LinearLayout(appContext).apply {
                    orientation = LinearLayout.VERTICAL
                    background = cardShape
                    elevation = dp * 12f
                    setPadding(toPx(18), toPx(16), toPx(18), toPx(16))
                }

                val titleView = TextView(appContext).apply {
                    text = "Clipboard Request"
                    setTextColor(palette.primary)
                    textSize = 14f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    setPadding(0, 0, 0, toPx(6))
                }
                cardLayout.addView(titleView)

                val bodyView = TextView(appContext).apply {
                    text = "Desktop ($clientIp) pressed Alt+V. Send your phone clipboard to PC?"
                    setTextColor(palette.onSurface)
                    textSize = 13f
                    typeface = Typeface.SANS_SERIF
                    setPadding(0, 0, 0, toPx(14))
                }
                cardLayout.addView(bodyView)

                val buttonRow = LinearLayout(appContext).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.END
                }

                val denyBtnDrawable = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    setStroke(toPx(1), palette.error)
                    cornerRadius = dp * 12f
                }
                val denyButton = Button(appContext).apply {
                    text = "Deny"
                    isAllCaps = false
                    setTextColor(palette.error)
                    textSize = 12f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    background = RippleDrawable(ColorStateList.valueOf(palette.border), denyBtnDrawable, null)
                    setPadding(toPx(16), toPx(6), toPx(16), toPx(6))
                    setOnClickListener {
                        dismissCurrentInternal()
                        onDeny(requestId)
                    }
                }

                val allowBtnDrawable = GradientDrawable().apply {
                    setColor(palette.primary)
                    cornerRadius = dp * 12f
                }
                val allowButton = Button(appContext).apply {
                    text = "Allow"
                    isAllCaps = false
                    setTextColor(palette.onPrimary)
                    textSize = 12f
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    background = RippleDrawable(ColorStateList.valueOf(Color.WHITE), allowBtnDrawable, null)
                    setPadding(toPx(18), toPx(6), toPx(18), toPx(6))
                    setOnClickListener {
                        dismissCurrentInternal()
                        onAllow(requestId)
                    }
                }

                val marginParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginEnd = toPx(8)
                }

                buttonRow.addView(denyButton, marginParams)
                buttonRow.addView(allowButton)
                cardLayout.addView(buttonRow)

                val cardParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    gravity = Gravity.CENTER_HORIZONTAL
                }
                rootLayout.addView(cardLayout, cardParams)

                val windowType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                } else {
                    @Suppress("DEPRECATION")
                    WindowManager.LayoutParams.TYPE_PHONE
                }

                val layoutParams = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.WRAP_CONTENT,
                    windowType,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    y = toPx(42)
                }

                wm.addView(rootLayout, layoutParams)
                currentOverlayView = rootLayout

                val runnable = Runnable {
                    dismissCurrentInternal()
                    onDeny(requestId)
                }
                autoDismissRunnable = runnable
                mainHandler.postDelayed(runnable, timeoutMs)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to display consent overlay popup: ${e.message}", e)
            }
        }
    }

    fun dismissCurrent() {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            dismissCurrentInternal()
        } else {
            mainHandler.post { dismissCurrentInternal() }
        }
    }
}
