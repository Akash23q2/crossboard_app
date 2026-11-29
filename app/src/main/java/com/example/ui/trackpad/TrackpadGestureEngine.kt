package com.example.ui.trackpad

import android.graphics.PointF
import com.example.data.PreferencesManager
import com.example.data.TrackpadFeedback
import kotlin.math.abs
import kotlin.math.hypot

data class TrackpadPointer(
    val id: Long,
    val x: Float,
    val y: Float
)

/**
 * Shared multi-touch gesture recognizer used by both native Compose pointerInput
 * (TrackpadSurface) and MultiTouchTrackpadView.
 *
 * Handles both sequential (staggered) and simultaneous multi-finger drops,
 * atomic multi-pointer press/release frames, centroid displacement with
 * directional coherence, and fallback start-anchor evaluation when a 3rd or 4th
 * finger touches down mid-swipe.
 */
class TrackpadGestureEngine(
    density: Float
) {
    private val dp = density.coerceAtLeast(1f)

    var sensitivity: Float = 4.0f
    var scale: Float = 1.0f
    var reverseScroll: Boolean = false
    var gestures: Map<String, String> = PreferencesManager.DEFAULT_GESTURES

    var onMouseMove: ((Float, Float, Float) -> Unit)? = null
    var onMouseClick: ((Float, Float, String, Float) -> Unit)? = null
    var onScroll: ((Int, Int) -> Unit)? = null
    var onHotkey: ((List<String>) -> Unit)? = null
    var onFeedback: ((TrackpadFeedback) -> Unit)? = null
    var onHaptic: (() -> Unit)? = null
    var onActiveTouchChanged: ((Boolean) -> Unit)? = null

    private val startPointers = mutableMapOf<Long, PointF>()
    private val multiFingerAnchors = mutableMapOf<Long, PointF>()
    private val lastPointers = mutableMapOf<Long, PointF>()
    private val activePointerIds = linkedSetOf<Long>()

    private var maxFingersSeen = 0
    private var gestureStartTime = 0L
    private var multiFingerAnchorTime = 0L
    private var shortcutFired = false

    private var lastNormX = 0.5f
    private var lastNormY = 0.5f
    private var lastOneFingerPos = PointF(0f, 0f)
    private var lastThrottleTime = 0L

    private var scrollAccumulatorX = 0f
    private var scrollAccumulatorY = 0f
    private var prevScrollCentroid: PointF? = null
    private var scrollFeedbackShown = false

    val activePointsSnapshot: List<PointF>
        get() = activePointerIds.mapNotNull { id -> lastPointers[id]?.let { PointF(it.x, it.y) } }

    companion object {
        // Short window after the 3rd finger touches down so a 4th finger landing right after
        // upgrades cleanly to a 4-finger gesture instead of firing a 3-finger swipe early.
        private const val FOUR_FINGER_SETTLE_MS = 55L
        private const val TAP_MAX_DURATION_MS = 380L
        private const val SINGLE_TAP_MAX_DURATION_MS = 280L
    }

    private fun effectiveMultiFingerCount(): Int = maxFingersSeen.coerceAtMost(4)

    private fun reanchorMultiFinger(allActive: List<TrackpadPointer>, eventTime: Long) {
        multiFingerAnchors.clear()
        allActive.forEach { p ->
            val pt = PointF(p.x, p.y)
            multiFingerAnchors[p.id] = pt
            lastPointers[p.id] = pt
        }
        multiFingerAnchorTime = eventTime
    }

    fun onPointerDown(
        changedPointer: TrackpadPointer,
        allActive: List<TrackpadPointer>,
        eventTime: Long
    ) {
        onPointersDown(listOf(changedPointer), allActive, eventTime)
    }

    fun onPointersDown(
        newlyDown: List<TrackpadPointer>,
        allActive: List<TrackpadPointer>,
        eventTime: Long
    ) {
        if (allActive.isEmpty()) return

        val isFirstFinger = activePointerIds.isEmpty()
        if (isFirstFinger) {
            onActiveTouchChanged?.invoke(true)
            startPointers.clear()
            multiFingerAnchors.clear()
            lastPointers.clear()
            maxFingersSeen = 0
            gestureStartTime = eventTime
            multiFingerAnchorTime = eventTime
            shortcutFired = false
            scrollAccumulatorX = 0f
            scrollAccumulatorY = 0f
            prevScrollCentroid = null
            scrollFeedbackShown = false
            val first = newlyDown.firstOrNull() ?: allActive.first()
            lastOneFingerPos = PointF(first.x, first.y)
        }

        val previousMax = maxFingersSeen
        activePointerIds.clear()
        allActive.forEach { p ->
            activePointerIds.add(p.id)
            val pt = PointF(p.x, p.y)
            if (p.id !in startPointers) {
                startPointers[p.id] = pt
            }
            lastPointers[p.id] = pt
        }

        if (allActive.size > maxFingersSeen) {
            maxFingersSeen = allActive.size
        }
        prevScrollCentroid = null

        if (maxFingersSeen >= 3 && maxFingersSeen != previousMax && maxFingersSeen <= 4) {
            reanchorMultiFinger(allActive, eventTime)
        } else if (maxFingersSeen >= 3) {
            // Keep existing anchors intact during transient bounce/re-contact; only register new IDs
            newlyDown.forEach { p ->
                if (p.id !in multiFingerAnchors) {
                    multiFingerAnchors[p.id] = PointF(p.x, p.y)
                }
            }
            if (multiFingerAnchors.isEmpty()) {
                reanchorMultiFinger(allActive, eventTime)
            }
        }

        // Show multi-finger badge even when 2/3/4 fingers land simultaneously in the very first frame
        if (maxFingersSeen >= 2 && (maxFingersSeen != previousMax || !isFirstFinger)) {
            if (maxFingersSeen == 2) {
                onFeedback?.invoke(TrackpadFeedback("2-Finger Input", "Scroll or tap for right click"))
            } else if (maxFingersSeen >= 3) {
                val labelCount = effectiveMultiFingerCount()
                onFeedback?.invoke(TrackpadFeedback("$labelCount-Finger Input", "Swipe up, down, left, or right"))
            }
        }
    }

    fun onPointersMove(
        allActive: List<TrackpadPointer>,
        eventTime: Long,
        surfaceWidth: Float,
        surfaceHeight: Float
    ) {
        if (allActive.isEmpty()) return

        // Recover gracefully if a move arrives before down was recorded
        if (activePointerIds.isEmpty()) {
            onPointersDown(allActive, allActive, eventTime)
        }

        activePointerIds.clear()
        allActive.forEach { p ->
            activePointerIds.add(p.id)
            val pt = PointF(p.x, p.y)
            if (p.id !in startPointers) {
                startPointers[p.id] = pt
            }
            lastPointers[p.id] = pt
        }

        val previousMax = maxFingersSeen
        if (allActive.size > maxFingersSeen) {
            maxFingersSeen = allActive.size
            if (maxFingersSeen >= 3 && maxFingersSeen != previousMax && maxFingersSeen <= 4) {
                reanchorMultiFinger(allActive, eventTime)
            }
            if (maxFingersSeen == 2) {
                onFeedback?.invoke(TrackpadFeedback("2-Finger Input", "Scroll or tap for right click"))
            } else if (maxFingersSeen >= 3) {
                val labelCount = effectiveMultiFingerCount()
                onFeedback?.invoke(TrackpadFeedback("$labelCount-Finger Input", "Swipe up, down, left, or right"))
            }
        }

        when {
            maxFingersSeen == 1 -> {
                val p = allActive[0]
                val dx = p.x - lastOneFingerPos.x
                val dy = p.y - lastOneFingerPos.y
                lastOneFingerPos = PointF(p.x, p.y)

                val w = surfaceWidth.coerceAtLeast(100f)
                val h = surfaceHeight.coerceAtLeast(100f)

                lastNormX = (lastNormX + (dx / w) * sensitivity * scale).coerceIn(0f, 1f)
                lastNormY = (lastNormY + (dy / h) * sensitivity * scale).coerceIn(0f, 1f)

                if (eventTime - lastThrottleTime >= 16L) {
                    lastThrottleTime = eventTime
                    onMouseMove?.invoke(lastNormX, lastNormY, scale)
                }
            }

            maxFingersSeen == 2 -> {
                var sumX = 0f
                var sumY = 0f
                allActive.forEach {
                    sumX += it.x
                    sumY += it.y
                }
                val currCentroidX = sumX / allActive.size
                val currCentroidY = sumY / allActive.size

                val prev = prevScrollCentroid
                if (prev != null) {
                    val dx = currCentroidX - prev.x
                    val dy = currCentroidY - prev.y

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

            maxFingersSeen >= 3 -> {
                if (!shortcutFired) {
                    checkAndTriggerSwipe(
                        fingerCount = effectiveMultiFingerCount(),
                        eventTime = eventTime,
                        isRelease = false
                    )
                }
            }
        }
    }

    fun onPointerUp(
        liftedPointer: TrackpadPointer,
        remainingActive: List<TrackpadPointer>,
        eventTime: Long
    ) {
        onPointersUp(listOf(liftedPointer), remainingActive, eventTime)
    }

    fun onPointersUp(
        liftedPointers: List<TrackpadPointer>,
        remainingActive: List<TrackpadPointer>,
        eventTime: Long
    ) {
        if (activePointerIds.isEmpty() && maxFingersSeen == 0) return

        // Record final positions for ALL lifted and remaining pointers before evaluating
        liftedPointers.forEach { p ->
            lastPointers[p.id] = PointF(p.x, p.y)
        }
        activePointerIds.clear()
        remainingActive.forEach { p ->
            activePointerIds.add(p.id)
            lastPointers[p.id] = PointF(p.x, p.y)
        }
        prevScrollCentroid = null

        if (remainingActive.isNotEmpty()) {
            if (maxFingersSeen >= 3 && !shortcutFired) {
                checkAndTriggerSwipe(
                    fingerCount = effectiveMultiFingerCount(),
                    eventTime = eventTime,
                    isRelease = true
                )
            }
            return
        }

        // All fingers lifted — evaluate swipe first (for 3/4 fingers), then tap
        val gestureDuration = eventTime - gestureStartTime
        when {
            maxFingersSeen == 1 -> {
                val lifted = liftedPointers.firstOrNull()
                if (lifted != null) {
                    val start = startPointers[lifted.id]
                    val disp = if (start != null) hypot(lifted.x - start.x, lifted.y - start.y) else 0f
                    if (gestureDuration < SINGLE_TAP_MAX_DURATION_MS && disp < 12f * dp) {
                        onHaptic?.invoke()
                        onMouseClick?.invoke(lastNormX, lastNormY, "left", scale)
                    }
                }
            }

            maxFingersSeen == 2 -> {
                val maxDisp = computeMaxDisplacement(startPointers)
                if (gestureDuration < TAP_MAX_DURATION_MS && maxDisp < 16f * dp) {
                    onHaptic?.invoke()
                    onMouseClick?.invoke(lastNormX, lastNormY, "right", scale)
                    onFeedback?.invoke(TrackpadFeedback("Right Click", "Two-finger tap"))
                }
            }

            maxFingersSeen >= 3 -> {
                val effectiveFingers = effectiveMultiFingerCount()
                val anchorMap = if (multiFingerAnchors.isNotEmpty()) multiFingerAnchors else startPointers
                val maxDisp = computeMaxDisplacement(anchorMap)

                if (!shortcutFired) {
                    checkAndTriggerSwipe(
                        fingerCount = effectiveFingers,
                        eventTime = eventTime,
                        isRelease = true
                    )
                }

                if (!shortcutFired && gestureDuration < TAP_MAX_DURATION_MS && maxDisp < 13f * dp) {
                    val tapKey = "$effectiveFingers-tap"
                    val configured = resolveGestureConfig(tapKey)
                    if (configured.isNotBlank() && !configured.equals("off", ignoreCase = true)) {
                        val keys = parseHotkeyCombo(configured)
                        if (keys.isNotEmpty()) {
                            shortcutFired = true
                            onHaptic?.invoke()
                            onHotkey?.invoke(keys)
                            onFeedback?.invoke(
                                TrackpadFeedback(
                                    "$effectiveFingers-Finger Tap",
                                    keys.joinToString(" + ") { k -> k.uppercase() }
                                )
                            )
                        }
                    }
                }
            }
        }

        resetGestureState()
    }

    fun onCancel(eventTime: Long) {
        if (maxFingersSeen >= 3 && !shortcutFired) {
            checkAndTriggerSwipe(
                fingerCount = effectiveMultiFingerCount(),
                eventTime = eventTime,
                isRelease = true
            )
        }
        resetGestureState()
    }

    private fun resetGestureState() {
        onActiveTouchChanged?.invoke(false)
        activePointerIds.clear()
        startPointers.clear()
        multiFingerAnchors.clear()
        lastPointers.clear()
        prevScrollCentroid = null
        maxFingersSeen = 0
        shortcutFired = false
        scrollAccumulatorX = 0f
        scrollAccumulatorY = 0f
        scrollFeedbackShown = false
    }

    private fun computeMaxDisplacement(anchors: Map<Long, PointF>): Float {
        var maxDisp = 0f
        lastPointers.forEach { (id, last) ->
            val start = anchors[id] ?: startPointers[id]
            if (start != null) {
                val d = hypot(last.x - start.x, last.y - start.y)
                if (d > maxDisp) maxDisp = d
            }
        }
        return maxDisp
    }

    private fun resolveGestureConfig(gestureKey: String): String {
        return if (gestures.containsKey(gestureKey)) {
            gestures[gestureKey].orEmpty()
        } else {
            PreferencesManager.DEFAULT_GESTURES[gestureKey].orEmpty()
        }
    }

    private data class SwipeVector(
        val avgDx: Float,
        val avgDy: Float,
        val primaryTravel: Float,
        val coherence: Float,
        val trackedCount: Int
    )

    private fun computeSwipeVector(anchors: Map<Long, PointF>): SwipeVector? {
        if (anchors.isEmpty()) return null

        var sumDx = 0f
        var sumDy = 0f
        var sumDist = 0f
        var trackedCount = 0

        anchors.forEach { (id, start) ->
            val last = lastPointers[id] ?: return@forEach
            val dx = last.x - start.x
            val dy = last.y - start.y
            sumDx += dx
            sumDy += dy
            sumDist += hypot(dx, dy)
            trackedCount++
        }

        if (trackedCount < 2) return null

        val avgDx = sumDx / trackedCount
        val avgDy = sumDy / trackedCount
        val avgVecMag = hypot(avgDx, avgDy)
        val avgIndivDist = sumDist / trackedCount
        if (avgIndivDist <= 0.01f) return null

        return SwipeVector(
            avgDx = avgDx,
            avgDy = avgDy,
            primaryTravel = maxOf(abs(avgDx), abs(avgDy)),
            coherence = avgVecMag / avgIndivDist,
            trackedCount = trackedCount
        )
    }

    private fun checkAndTriggerSwipe(
        fingerCount: Int,
        eventTime: Long,
        isRelease: Boolean
    ) {
        if (shortcutFired || fingerCount < 3) return

        val primaryAnchors = if (multiFingerAnchors.isNotEmpty()) multiFingerAnchors else startPointers
        val primaryVec = computeSwipeVector(primaryAnchors)

        val thresholdPx = when {
            isRelease -> 12f * dp
            fingerCount >= 4 -> 18f * dp
            else -> {
                val elapsedSinceAnchor = eventTime - multiFingerAnchorTime
                if (elapsedSinceAnchor < FOUR_FINGER_SETTLE_MS) 30f * dp else 20f * dp
            }
        }

        var chosenVec: SwipeVector? = if (primaryVec != null && primaryVec.coherence >= 0.55f && primaryVec.primaryTravel >= thresholdPx) {
            primaryVec
        } else {
            null
        }

        // Fallback when all N fingers were dropped together while already moving:
        // if a late-landing 3rd/4th finger re-anchored partway through a fast flick,
        // evaluate coherent displacement from the original touchdown anchors.
        if (chosenVec == null && isRelease && multiFingerAnchors.isNotEmpty()) {
            val startVec = computeSwipeVector(startPointers)
            if (startVec != null && startVec.coherence >= 0.65f && startVec.primaryTravel >= 16f * dp) {
                chosenVec = startVec
            }
        }

        val vec = chosenVec ?: return

        val direction = if (abs(vec.avgDx) > abs(vec.avgDy)) {
            if (vec.avgDx < 0f) "left" else "right"
        } else {
            if (vec.avgDy < 0f) "up" else "down"
        }

        val gestureKey = "$fingerCount-$direction"
        val configured = resolveGestureConfig(gestureKey)

        if (configured.isNotBlank() && !configured.equals("off", ignoreCase = true)) {
            val keys = parseHotkeyCombo(configured)
            if (keys.isNotEmpty()) {
                shortcutFired = true
                onHaptic?.invoke()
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
