package com.example.ui.trackpad

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Typeface
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import com.example.data.TrackpadFeedback
import kotlin.math.abs
import kotlin.math.hypot

class MultiTouchTrackpadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var sensitivity: Float = 4.0f
    var scale: Float = 1.0f
    var reverseScroll: Boolean = false
    var gestures: Map<String, String> = emptyMap()
    var hapticsEnabled: Boolean = true

    var onMouseMove: ((Float, Float, Float) -> Unit)? = null
    var onMouseClick: ((Float, Float, String, Float) -> Unit)? = null
    var onScroll: ((Int, Int) -> Unit)? = null
    var onHotkey: ((List<String>) -> Unit)? = null
    var onFeedback: ((TrackpadFeedback) -> Unit)? = null
    var onActiveTouchChanged: ((Boolean) -> Unit)? = null

    private val vibrator = context.getSystemService(Vibrator::class.java)

    private val startPointers = mutableMapOf<Int, PointF>()
    private val lastPointers = mutableMapOf<Int, PointF>()
    private var maxFingersSeen = 0
    private var gestureStartTime = 0L
    private var shortcutFired = false

    private var lastNormX = 0.5f
    private var lastNormY = 0.5f
    private var lastOneFingerPos = PointF(0f, 0f)
    private var lastThrottleTime = 0L

    private var scrollAccumulatorX = 0f
    private var scrollAccumulatorY = 0f
    private var prevScrollCentroid: PointF? = null
    private var scrollFeedbackShown = false

    private val dp = context.resources.displayMetrics.density

    private var accentColor: Int = 0xFF6D4433.toInt()
    private var mutedColor: Int = 0xFF74584C.toInt()
    private var outlineColor: Int = 0xFFD8C8C0.toInt()

    private val dotGridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val centerRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 1.2f * dp
        style = Paint.Style.STROKE
    }

    private val touchRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 2f * dp
        style = Paint.Style.STROKE
    }

    private val touchHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val touchDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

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
        applyPaints()
    }

    fun updateThemeColors(primaryArgb: Int, mutedArgb: Int, outlineArgb: Int) {
        if (accentColor == primaryArgb && mutedColor == mutedArgb && outlineColor == outlineArgb) {
            return
        }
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
        } catch (ignored: Exception) {}
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)

        val action = event.actionMasked
        val actionIndex = event.actionIndex
        val pointerId = event.getPointerId(actionIndex)

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                onActiveTouchChanged?.invoke(true)
                startPointers.clear()
                lastPointers.clear()
                maxFingersSeen = 1
                gestureStartTime = System.currentTimeMillis()
                shortcutFired = false
                scrollAccumulatorX = 0f
                scrollAccumulatorY = 0f
                prevScrollCentroid = null
                scrollFeedbackShown = false

                val pt = PointF(event.x, event.y)
                startPointers[pointerId] = pt
                lastPointers[pointerId] = pt
                lastOneFingerPos = pt
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val currentCount = event.pointerCount
                if (currentCount > maxFingersSeen) {
                    maxFingersSeen = currentCount
                }

                val pt = PointF(event.getX(actionIndex), event.getY(actionIndex))
                startPointers[pointerId] = pt
                lastPointers[pointerId] = pt
                prevScrollCentroid = null

                if (maxFingersSeen == 2) {
                    onFeedback?.invoke(TrackpadFeedback("2-Finger Input", "Scroll or tap for right click"))
                } else if (maxFingersSeen >= 3) {
                    onFeedback?.invoke(TrackpadFeedback("$maxFingersSeen-Finger Input", "Swipe to trigger shortcut"))
                }
            }

            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until event.pointerCount) {
                    val id = event.getPointerId(i)
                    lastPointers[id] = PointF(event.getX(i), event.getY(i))
                }

                when (maxFingersSeen) {
                    1 -> {
                        val now = System.currentTimeMillis()
                        val currX = event.x
                        val currY = event.y
                        val dx = currX - lastOneFingerPos.x
                        val dy = currY - lastOneFingerPos.y
                        lastOneFingerPos = PointF(currX, currY)

                        val w = width.toFloat().coerceAtLeast(100f)
                        val h = height.toFloat().coerceAtLeast(100f)

                        lastNormX = (lastNormX + (dx / w) * sensitivity * scale).coerceIn(0f, 1f)
                        lastNormY = (lastNormY + (dy / h) * sensitivity * scale).coerceIn(0f, 1f)

                        if (now - lastThrottleTime >= 16L) {
                            lastThrottleTime = now
                            onMouseMove?.invoke(lastNormX, lastNormY, scale)
                        }
                    }
                    2 -> {
                        var sumX = 0f
                        var sumY = 0f
                        val count = event.pointerCount
                        for (i in 0 until count) {
                            sumX += event.getX(i)
                            sumY += event.getY(i)
                        }
                        val currCentroidX = sumX / count
                        val currCentroidY = sumY / count

                        if (prevScrollCentroid != null) {
                            val dx = currCentroidX - prevScrollCentroid!!.x
                            val dy = currCentroidY - prevScrollCentroid!!.y

                            val mult = if (reverseScroll) 1f else -1f
                            scrollAccumulatorX += (dx * mult)
                            scrollAccumulatorY += (dy * mult)

                            if (!scrollFeedbackShown && (abs(scrollAccumulatorX) > 10f || abs(scrollAccumulatorY) > 10f)) {
                                val isHorizontal = abs(scrollAccumulatorX) > abs(scrollAccumulatorY)
                                val dir = if (isHorizontal) {
                                    if (scrollAccumulatorX < 0) "Left" else "Right"
                                } else {
                                    if (scrollAccumulatorY < 0) "Up" else "Down"
                                }
                                onFeedback?.invoke(TrackpadFeedback("Scroll $dir", "Two fingers"))
                                scrollFeedbackShown = true
                            }

                            val stepX = (scrollAccumulatorX / 8f).toInt()
                            val stepY = (scrollAccumulatorY / 8f).toInt()

                            if (stepX != 0 || stepY != 0) {
                                scrollAccumulatorX -= (stepX * 8f)
                                scrollAccumulatorY -= (stepY * 8f)
                                onScroll?.invoke(stepX, stepY)
                            }
                        }
                        prevScrollCentroid = PointF(currCentroidX, currCentroidY)
                    }
                    3, 4 -> {
                        if (!shortcutFired) {
                            checkAndTriggerSwipe(maxFingersSeen)
                        }
                    }
                }
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val pt = PointF(event.getX(actionIndex), event.getY(actionIndex))
                lastPointers[pointerId] = pt
                prevScrollCentroid = null

                if (maxFingersSeen >= 3 && !shortcutFired) {
                    checkAndTriggerSwipe(maxFingersSeen)
                }
            }

            MotionEvent.ACTION_UP -> {
                val gestureDuration = System.currentTimeMillis() - gestureStartTime
                val finalPt = PointF(event.x, event.y)
                lastPointers[pointerId] = finalPt

                when (maxFingersSeen) {
                    1 -> {
                        val start = startPointers[pointerId]
                        val disp = if (start != null) hypot(finalPt.x - start.x, finalPt.y - start.y) else 0f
                        if (gestureDuration < 280L && disp < 20f) {
                            vibrate()
                            onMouseClick?.invoke(lastNormX, lastNormY, "left", scale)
                        }
                    }
                    2 -> {
                        var maxDisp = 0f
                        lastPointers.forEach { (id, last) ->
                            val start = startPointers[id]
                            if (start != null) {
                                val d = hypot(last.x - start.x, last.y - start.y)
                                if (d > maxDisp) maxDisp = d
                            }
                        }
                        if (gestureDuration < 380L && maxDisp < 30f) {
                            vibrate()
                            onMouseClick?.invoke(lastNormX, lastNormY, "right", scale)
                            onFeedback?.invoke(TrackpadFeedback("Right Click", "Two-finger tap"))
                        }
                    }
                    3 -> {
                        var maxDisp = 0f
                        lastPointers.forEach { (id, last) ->
                            val start = startPointers[id]
                            if (start != null) {
                                val d = hypot(last.x - start.x, last.y - start.y)
                                if (d > maxDisp) maxDisp = d
                            }
                        }
                        if (gestureDuration < 380L && maxDisp < 30f && !shortcutFired) {
                            val configured = gestures["3-tap"] ?: "win+s"
                            if (configured.isNotBlank() && !configured.equals("off", ignoreCase = true)) {
                                val keys = parseHotkeyCombo(configured)
                                if (keys.isNotEmpty()) {
                                    shortcutFired = true
                                    vibrate()
                                    onHotkey?.invoke(keys)
                                    onFeedback?.invoke(
                                        TrackpadFeedback("3-Finger Tap", keys.joinToString(" + ") { k -> k.uppercase() })
                                    )
                                }
                            }
                        } else if (!shortcutFired) {
                            checkAndTriggerSwipe(3)
                        }
                    }
                    4 -> {
                        var maxDisp = 0f
                        lastPointers.forEach { (id, last) ->
                            val start = startPointers[id]
                            if (start != null) {
                                val d = hypot(last.x - start.x, last.y - start.y)
                                if (d > maxDisp) maxDisp = d
                            }
                        }
                        if (gestureDuration < 380L && maxDisp < 30f && !shortcutFired) {
                            val configured = gestures["4-tap"] ?: "win+a"
                            if (configured.isNotBlank() && !configured.equals("off", ignoreCase = true)) {
                                val keys = parseHotkeyCombo(configured)
                                if (keys.isNotEmpty()) {
                                    shortcutFired = true
                                    vibrate()
                                    onHotkey?.invoke(keys)
                                    onFeedback?.invoke(
                                        TrackpadFeedback("4-Finger Tap", keys.joinToString(" + ") { k -> k.uppercase() })
                                    )
                                }
                            }
                        } else if (!shortcutFired) {
                            checkAndTriggerSwipe(4)
                        }
                    }
                }

                onActiveTouchChanged?.invoke(false)
                startPointers.clear()
                lastPointers.clear()
            }

            MotionEvent.ACTION_CANCEL -> {
                onActiveTouchChanged?.invoke(false)
                startPointers.clear()
                lastPointers.clear()
            }
        }
        invalidate()
        return true
    }

    private fun checkAndTriggerSwipe(fingerCount: Int) {
        if (shortcutFired) return

        val dxList = mutableListOf<Float>()
        val dyList = mutableListOf<Float>()

        lastPointers.forEach { (id, last) ->
            val start = startPointers[id]
            if (start != null) {
                val dx = last.x - start.x
                val dy = last.y - start.y
                if (hypot(dx, dy) >= 12f) {
                    dxList.add(dx)
                    dyList.add(dy)
                }
            }
        }

        if (dxList.size >= 2) {
            dxList.sort()
            dyList.sort()
            val medianDx = dxList[dxList.size / 2]
            val medianDy = dyList[dyList.size / 2]

            if (maxOf(abs(medianDx), abs(medianDy)) >= 30f) {
                val direction = if (abs(medianDx) > abs(medianDy)) {
                    if (medianDx < 0) "left" else "right"
                } else {
                    if (medianDy < 0) "up" else "down"
                }

                val gestureKey = "$fingerCount-$direction"
                val configured = gestures[gestureKey] ?: ""

                if (configured.isNotBlank() && !configured.equals("off", ignoreCase = true)) {
                    val keys = parseHotkeyCombo(configured)
                    if (keys.isNotEmpty()) {
                        shortcutFired = true
                        vibrate()
                        onHotkey?.invoke(keys)
                        onFeedback?.invoke(
                            TrackpadFeedback(
                                "$fingerCount-Finger Swipe ${direction.replaceFirstChar { it.uppercase() }}",
                                keys.joinToString(" + ") { k -> k.uppercase() }
                            )
                        )
                    }
                } else {
                    shortcutFired = true
                    onFeedback?.invoke(
                        TrackpadFeedback(
                            "$fingerCount-Finger Swipe ${direction.replaceFirstChar { it.uppercase() }}",
                            "Disabled"
                        )
                    )
                }
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()

        // 1. Minimalist subtle dot matrix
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

        // 2. Subtle center mark
        val cx = w / 2f
        val cy = h / 2f
        canvas.drawCircle(cx, cy, 14f * dp, centerRingPaint)
        canvas.drawCircle(cx, cy, 2.5f * dp, touchDotPaint)

        // 3. Minimal gesture guide
        canvas.drawText(
            "1-finger move · 2-finger scroll & right click · 3-finger gesture",
            cx,
            h - 14f * dp,
            hintPaint
        )

        // 4. Soft touch indicators
        if (lastPointers.isNotEmpty()) {
            val pts = lastPointers.values.toList()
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
