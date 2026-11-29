package com.example.ui.trackpad

import android.graphics.Paint
import android.graphics.PointF
import android.graphics.Typeface
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.data.TrackpadFeedback
import kotlinx.coroutines.delay

@Composable
fun TrackpadSurface(
    modifier: Modifier = Modifier,
    sensitivity: Float = 4.0f,
    scale: Float = 1.0f,
    reverseScroll: Boolean = false,
    gestures: Map<String, String>,
    onMouseMove: (x: Float, y: Float, scale: Float) -> Unit,
    onMouseClick: (x: Float, y: Float, button: String, scale: Float) -> Unit,
    onScroll: (deltaX: Int, deltaY: Int) -> Unit,
    onHotkey: (keys: List<String>) -> Unit,
    hapticsEnabled: Boolean = true,
    onActiveTouchChanged: ((Boolean) -> Unit)? = null
) {
    val context = LocalContext.current
    val hostView = LocalView.current
    val density = LocalDensity.current.density.coerceAtLeast(1f)
    val vibrator = remember(context) { context.getSystemService(Vibrator::class.java) }

    var feedback by remember { mutableStateOf<TrackpadFeedback?>(null) }
    var isActiveTouch by remember { mutableStateOf(false) }
    var activeTouchPoints by remember { mutableStateOf<List<PointF>>(emptyList()) }
    var surfaceSize by remember { mutableStateOf(IntSize.Zero) }

    val currentMouseMove by rememberUpdatedState(onMouseMove)
    val currentMouseClick by rememberUpdatedState(onMouseClick)
    val currentScroll by rememberUpdatedState(onScroll)
    val currentHotkey by rememberUpdatedState(onHotkey)
    val currentHapticsEnabled by rememberUpdatedState(hapticsEnabled)
    val currentOnActiveTouchChanged by rememberUpdatedState(onActiveTouchChanged)

    val engine = remember(density) { TrackpadGestureEngine(density) }

    engine.sensitivity = sensitivity
    engine.scale = scale
    engine.reverseScroll = reverseScroll
    engine.gestures = gestures
    engine.onMouseMove = { x, y, sc -> currentMouseMove(x, y, sc) }
    engine.onMouseClick = { x, y, btn, sc -> currentMouseClick(x, y, btn, sc) }
    engine.onScroll = { dx, dy -> currentScroll(dx, dy) }
    engine.onHotkey = { keys -> currentHotkey(keys) }
    engine.onFeedback = { fb -> feedback = fb }
    engine.onHaptic = {
        if (currentHapticsEnabled && vibrator != null) {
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
    }
    engine.onActiveTouchChanged = { active ->
        isActiveTouch = active
        hostView.parent?.requestDisallowInterceptTouchEvent(active)
        currentOnActiveTouchChanged?.invoke(active)
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val outlineColor = MaterialTheme.colorScheme.outlineVariant

    val hintPaint = remember(density, mutedColor) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 10.5f * density
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.03f
            color = mutedColor.copy(alpha = 0.72f).toArgb()
        }
    }

    LaunchedEffect(feedback) {
        if (feedback != null) {
            delay(1200L)
            feedback = null
        }
    }

    Surface(
        modifier = modifier.systemGestureExclusion(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (isActiveTouch) 1.5.dp else 0.5.dp,
            color = if (isActiveTouch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { surfaceSize = it }
                .pointerInput(engine) {
                    awaitPointerEventScope {
                        val trackedPointers = linkedMapOf<Long, TrackpadPointer>()
                        while (true) {
                            // Read in Initial pass and consume every change immediately so parent
                            // verticalScroll never steals 1/2/3/4-finger vertical or horizontal swipes.
                            val event = awaitPointerEvent(pass = PointerEventPass.Initial)
                            val changes = event.changes
                            if (changes.isEmpty()) continue

                            hostView.parent?.requestDisallowInterceptTouchEvent(true)

                            val eventTime = changes.maxOf { it.uptimeMillis }
                            val currentlyPressed = changes
                                .filter { it.pressed }
                                .map { TrackpadPointer(it.id.value, it.position.x, it.position.y) }
                            val currentPressedIds = currentlyPressed.mapTo(HashSet()) { it.id }

                            val newlyPressed = changes
                                .filter { it.pressed && it.id.value !in trackedPointers }
                                .map { TrackpadPointer(it.id.value, it.position.x, it.position.y) }

                            val releasedFromChanges = changes
                                .filter { !it.pressed && it.id.value in trackedPointers }
                                .map { TrackpadPointer(it.id.value, it.position.x, it.position.y) }

                            // Also detect pointers that disappeared from event.changes without an up frame
                            val releasedIds = releasedFromChanges.mapTo(HashSet()) { it.id }
                            val vanishedPointers = trackedPointers.values.filter {
                                it.id !in currentPressedIds && it.id !in releasedIds
                            }
                            val allReleased = releasedFromChanges + vanishedPointers

                            val moved = changes.any { it.pressed && it.position != it.previousPosition }

                            // 1. Atomic multi-pointer press batch (handles simultaneous N-finger drops)
                            if (newlyPressed.isNotEmpty()) {
                                currentlyPressed.forEach { trackedPointers[it.id] = it }
                                engine.onPointersDown(
                                    newlyDown = newlyPressed,
                                    allActive = currentlyPressed,
                                    eventTime = eventTime
                                )
                            }

                            // 2. Movement update
                            if (moved && currentlyPressed.isNotEmpty()) {
                                currentlyPressed.forEach { trackedPointers[it.id] = it }
                                engine.onPointersMove(
                                    allActive = currentlyPressed,
                                    eventTime = eventTime,
                                    surfaceWidth = surfaceSize.width.toFloat(),
                                    surfaceHeight = surfaceSize.height.toFloat()
                                )
                            }

                            // 3. Atomic multi-pointer release / cancellation batch
                            val isCancelEvent = event.type == PointerEventType.Unknown && currentlyPressed.isEmpty()
                            if (isCancelEvent && trackedPointers.isNotEmpty()) {
                                trackedPointers.clear()
                                engine.onCancel(eventTime)
                            } else if (allReleased.isNotEmpty()) {
                                allReleased.forEach { trackedPointers.remove(it.id) }
                                currentlyPressed.forEach { trackedPointers[it.id] = it }
                                engine.onPointersUp(
                                    liftedPointers = allReleased,
                                    remainingActive = currentlyPressed,
                                    eventTime = eventTime
                                )
                            } else if (currentlyPressed.isEmpty() && trackedPointers.isNotEmpty()) {
                                trackedPointers.clear()
                                engine.onCancel(eventTime)
                            }

                            changes.forEach { it.consume() }
                            activeTouchPoints = engine.activePointsSnapshot
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height

                // 1. Minimalist subtle dot matrix
                val step = 28f * density
                val dotRadius = 1.15f * density
                val dotColor = outlineColor.copy(alpha = 0.5f)
                var y = step
                while (y < h - step * 0.5f) {
                    var x = step
                    while (x < w - step * 0.5f) {
                        drawCircle(color = dotColor, radius = dotRadius, center = Offset(x, y))
                        x += step
                    }
                    y += step
                }

                // 2. Subtle center mark
                val cx = w / 2f
                val cy = h / 2f
                drawCircle(
                    color = primaryColor.copy(alpha = 0.22f),
                    radius = 14f * density,
                    center = Offset(cx, cy),
                    style = Stroke(width = 1.2f * density)
                )
                drawCircle(
                    color = primaryColor,
                    radius = 2.5f * density,
                    center = Offset(cx, cy)
                )

                // 3. Minimal gesture guide
                drawContext.canvas.nativeCanvas.drawText(
                    "1-finger move · 2-finger scroll · 3 & 4-finger swipe",
                    cx,
                    h - 14f * density,
                    hintPaint
                )

                // 4. Soft touch indicators
                val pts = activeTouchPoints
                if (pts.isNotEmpty()) {
                    if (pts.size >= 2) {
                        val lineColor = primaryColor.copy(alpha = 0.35f)
                        for (i in 0 until pts.size - 1) {
                            drawLine(
                                color = lineColor,
                                start = Offset(pts[i].x, pts[i].y),
                                end = Offset(pts[i + 1].x, pts[i + 1].y),
                                strokeWidth = 1.5f * density
                            )
                        }
                    }
                    val haloColor = primaryColor.copy(alpha = 0.14f)
                    val ringColor = primaryColor.copy(alpha = 0.45f)
                    pts.forEach { pt ->
                        val center = Offset(pt.x, pt.y)
                        drawCircle(color = haloColor, radius = 26f * density, center = center)
                        drawCircle(
                            color = ringColor,
                            radius = 22f * density,
                            center = center,
                            style = Stroke(width = 2f * density)
                        )
                        drawCircle(color = primaryColor, radius = 5f * density, center = center)
                    }
                }
            }

            AnimatedVisibility(
                visible = feedback != null,
                enter = fadeIn() + scaleIn(initialScale = 0.94f),
                exit = fadeOut() + scaleOut(targetScale = 0.96f),
                modifier = Modifier.align(Alignment.Center)
            ) {
                feedback?.let { item ->
                    Column(
                        modifier = Modifier
                            .padding(horizontal = 20.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.94f))
                            .padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = item.title,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        if (item.detail.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = item.detail,
                                color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.78f),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
            }
        }
    }
}
