package com.example.ui.trackpad

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.example.data.TrackpadFeedback

class MultiTouchTrackpadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val dp = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private val vibrator = context.getSystemService(Vibrator::class.java)
    private val engine = TrackpadGestureEngine(dp)

    var sensitivity: Float
        get() = engine.sensitivity
        set(value) { engine.sensitivity = value }

    var scale: Float
        get() = engine.scale
        set(value) { engine.scale = value }

    var reverseScroll: Boolean
        get() = engine.reverseScroll
        set(value) { engine.reverseScroll = value }

    var gestures: Map<String, String>
        get() = engine.gestures
        set(value) { engine.gestures = value }

    var hapticsEnabled: Boolean = true

    var onMouseMove: ((Float, Float, Float) -> Unit)?
        get() = engine.onMouseMove
        set(value) { engine.onMouseMove = value }

    var onMouseClick: ((Float, Float, String, Float) -> Unit)?
        get() = engine.onMouseClick
        set(value) { engine.onMouseClick = value }

    var onScroll: ((Int, Int) -> Unit)?
        get() = engine.onScroll
        set(value) { engine.onScroll = value }

    var onHotkey: ((List<String>) -> Unit)?
        get() = engine.onHotkey
        set(value) { engine.onHotkey = value }

    var onFeedback: ((TrackpadFeedback) -> Unit)?
        get() = engine.onFeedback
        set(value) { engine.onFeedback = value }

    var onActiveTouchChanged: ((Boolean) -> Unit)?
        get() = engine.onActiveTouchChanged
        set(value) { engine.onActiveTouchChanged = value }

    private var accentColor: Int = 0xFF6D4433.toInt()
    private var mutedColor: Int = 0xFF74584C.toInt()
    private var outlineColor: Int = 0xFFD8C8C0.toInt()

    private val dotGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val centerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.2f * dp
        style = Paint.Style.STROKE
    }
    private val touchRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 2f * dp
        style = Paint.Style.STROKE
    }
    private val touchHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val touchDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val touchLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.5f * dp
        style = Paint.Style.STROKE
    }
    private val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 10.5f * dp
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.03f
    }

    init {
        isClickable = true
        isFocusable = true
        engine.onHaptic = { vibrate() }
        applyPaints()
    }

    fun updateThemeColors(primaryArgb: Int, mutedArgb: Int, outlineArgb: Int) {
        if (accentColor == primaryArgb && mutedColor == mutedArgb && outlineColor == outlineArgb) return
        accentColor = primaryArgb
        mutedColor = mutedArgb
        outlineColor = outlineArgb
        applyPaints()
        invalidate()
    }

    private fun withAlpha(color: Int, alphaFraction: Float): Int {
        val alpha = (alphaFraction.coerceIn(0f, 1f) * 255).toInt()
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun applyPaints() {
        dotGridPaint.color = withAlpha(outlineColor, 0.5f)
        centerRingPaint.color = withAlpha(accentColor, 0.22f)
        touchRingPaint.color = withAlpha(accentColor, 0.45f)
        touchHaloPaint.color = withAlpha(accentColor, 0.14f)
        touchDotPaint.color = accentColor
        touchLinePaint.color = withAlpha(accentColor, 0.35f)
        hintPaint.color = withAlpha(mutedColor, 0.72f)
    }

    private fun vibrate() {
        if (!hapticsEnabled || vibrator == null) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(20)
            }
        } catch (_: Exception) {
        }
    }

    private val trackedPointerIds = linkedSetOf<Long>()

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        return super.dispatchTouchEvent(event)
    }

    private fun extractPointers(event: MotionEvent, excludeIndex: Int = -1): List<TrackpadPointer> {
        val list = ArrayList<TrackpadPointer>(event.pointerCount)
        for (i in 0 until event.pointerCount) {
            if (i == excludeIndex) continue
            list.add(TrackpadPointer(event.getPointerId(i).toLong(), event.getX(i), event.getY(i)))
        }
        return list
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)

        val action = event.actionMasked
        val actionIndex = event.actionIndex
        val changed = TrackpadPointer(
            id = event.getPointerId(actionIndex).toLong(),
            x = event.getX(actionIndex),
            y = event.getY(actionIndex)
        )

        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (action == MotionEvent.ACTION_DOWN) {
                    trackedPointerIds.clear()
                    try {
                        requestUnbufferedDispatch(event)
                    } catch (_: Throwable) {
                    }
                }
                val allActive = extractPointers(event)
                // Collect ALL newly arrived pointers in this frame (supports concurrent N-finger drops)
                val newlyDown = allActive.filter { it.id !in trackedPointerIds }.ifEmpty { listOf(changed) }
                trackedPointerIds.clear()
                allActive.forEach { trackedPointerIds.add(it.id) }
                engine.onPointersDown(
                    newlyDown = newlyDown,
                    allActive = allActive,
                    eventTime = event.eventTime
                )
            }
            MotionEvent.ACTION_MOVE -> {
                val allActive = extractPointers(event)
                val newlyDown = allActive.filter { it.id !in trackedPointerIds }
                if (newlyDown.isNotEmpty()) {
                    allActive.forEach { trackedPointerIds.add(it.id) }
                    engine.onPointersDown(
                        newlyDown = newlyDown,
                        allActive = allActive,
                        eventTime = event.eventTime
                    )
                }
                engine.onPointersMove(
                    allActive = allActive,
                    eventTime = event.eventTime,
                    surfaceWidth = width.toFloat(),
                    surfaceHeight = height.toFloat()
                )
            }
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val remaining = extractPointers(event, excludeIndex = actionIndex)
                val remainingIds = remaining.mapTo(HashSet()) { it.id }
                val lifted = buildList {
                    add(changed)
                    // Include any pointer missing from remaining that was still tracked
                    if (action == MotionEvent.ACTION_UP) {
                        for (i in 0 until event.pointerCount) {
                            if (i == actionIndex) continue
                            val id = event.getPointerId(i).toLong()
                            if (id !in remainingIds) {
                                add(TrackpadPointer(id, event.getX(i), event.getY(i)))
                            }
                        }
                    }
                }
                trackedPointerIds.clear()
                remaining.forEach { trackedPointerIds.add(it.id) }
                engine.onPointersUp(
                    liftedPointers = lifted,
                    remainingActive = remaining,
                    eventTime = event.eventTime
                )
            }
            MotionEvent.ACTION_CANCEL -> {
                trackedPointerIds.clear()
                engine.onCancel(event.eventTime)
            }
        }
        invalidate()
        return true
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()

        val step = 28f * dp
        val dotRadius = 1.15f * dp
        var y = step
        while (y < h - step * 0.5f) {
            var x = step
            while (x < w - step * 0.5f) {
                canvas.drawCircle(x, y, dotRadius, dotGridPaint)
                x += step
            }
            y += step
        }

        val cx = w / 2f
        val cy = h / 2f
        canvas.drawCircle(cx, cy, 14f * dp, centerRingPaint)
        canvas.drawCircle(cx, cy, 2.5f * dp, touchDotPaint)

        canvas.drawText(
            "1-finger move · 2-finger scroll · 3 & 4-finger swipe",
            cx,
            h - 14f * dp,
            hintPaint
        )

        val pts = engine.activePointsSnapshot
        if (pts.isNotEmpty()) {
            if (pts.size >= 2) {
                for (i in 0 until pts.size - 1) {
                    canvas.drawLine(pts[i].x, pts[i].y, pts[i + 1].x, pts[i + 1].y, touchLinePaint)
                }
            }
            pts.forEach { pt ->
                canvas.drawCircle(pt.x, pt.y, 26f * dp, touchHaloPaint)
                canvas.drawCircle(pt.x, pt.y, 22f * dp, touchRingPaint)
                canvas.drawCircle(pt.x, pt.y, 5f * dp, touchDotPaint)
            }
        }
    }
}

fun parseHotkeyCombo(combo: String): List<String> {
    val aliases = mapOf(
        "win" to "cmd",
        "windows" to "cmd",
        "windowskey" to "cmd",
        "super" to "cmd",
        "meta" to "cmd",
        "control" to "ctrl",
        "esc" to "escape",
        "option" to "alt",
        "arrowleft" to "left",
        "arrowright" to "right",
        "arrowup" to "up",
        "arrowdown" to "down"
    )

    return combo.split("+").mapNotNull { part ->
        val clean = part.trim().lowercase().replace(" ", "")
        if (clean.isEmpty()) null else aliases[clean] ?: clean
    }
}
