package com.example

import android.content.Context
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.example.data.PreferencesManager
import com.example.data.TrackpadFeedback
import com.example.ui.trackpad.MultiTouchTrackpadView
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrackpadGestureTest {

    private fun createTrackpad(): Triple<MultiTouchTrackpadView, MutableList<List<String>>, MutableList<TrackpadFeedback>> {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val hotkeys = mutableListOf<List<String>>()
        val feedbacks = mutableListOf<TrackpadFeedback>()
        val view = MultiTouchTrackpadView(context).apply {
            gestures = PreferencesManager.DEFAULT_GESTURES
            hapticsEnabled = false
            onHotkey = { hotkeys.add(it) }
            onFeedback = { feedbacks.add(it) }
            layout(0, 0, 1080, 800)
        }
        return Triple(view, hotkeys, feedbacks)
    }

    private fun buildMultiTouchEvent(
        downTime: Long,
        eventTime: Long,
        action: Int,
        points: List<Pair<Float, Float>>
    ): MotionEvent {
        val props = Array(points.size) { index ->
            MotionEvent.PointerProperties().apply {
                id = index
                toolType = MotionEvent.TOOL_TYPE_FINGER
            }
        }
        val coords = Array(points.size) { index ->
            MotionEvent.PointerCoords().apply {
                x = points[index].first
                y = points[index].second
                pressure = 1f
                size = 1f
            }
        }
        return MotionEvent.obtain(
            downTime,
            eventTime,
            action,
            points.size,
            props,
            coords,
            0,
            0,
            1f,
            1f,
            0,
            0,
            0,
            0
        )
    }

    private fun performMultiFingerSwipe(
        view: MultiTouchTrackpadView,
        fingerCount: Int,
        dx: Float,
        dy: Float,
        staggeredDriftBeforeLastFinger: Float = 0f,
        cancelOnEnd: Boolean = false
    ) {
        val t0 = 1000L
        val basePoints = List(fingerCount) { i -> Pair(300f + i * 70f, 400f + i * 5f) }

        // Land fingers sequentially like a real human hand (15ms apart)
        val active = mutableListOf(basePoints[0])
        view.dispatchTouchEvent(buildMultiTouchEvent(t0, t0, MotionEvent.ACTION_DOWN, active))

        var now = t0
        for (i in 1 until fingerCount) {
            now += 18L
            // Simulate realistic drift of earlier fingers while the next finger is landing
            if (staggeredDriftBeforeLastFinger != 0f && i == fingerCount - 1) {
                val drifted = active.map { (x, y) -> Pair(x, y + staggeredDriftBeforeLastFinger) }
                view.dispatchTouchEvent(buildMultiTouchEvent(t0, now - 5L, MotionEvent.ACTION_MOVE, drifted))
                active.clear()
                active.addAll(drifted)
            }
            active.add(basePoints[i])
            val pointerDownAction = MotionEvent.ACTION_POINTER_DOWN or (i shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
            view.dispatchTouchEvent(buildMultiTouchEvent(t0, now, pointerDownAction, active))
        }

        // Swipe in 4 smooth steps across 160ms
        val steps = 4
        var current = active.toList()
        for (step in 1..steps) {
            now += 40L
            val fraction = step.toFloat() / steps
            current = active.map { (x, y) -> Pair(x + dx * fraction, y + dy * fraction) }
            view.dispatchTouchEvent(buildMultiTouchEvent(t0, now, MotionEvent.ACTION_MOVE, current))
        }

        now += 20L
        if (cancelOnEnd) {
            view.dispatchTouchEvent(buildMultiTouchEvent(t0, now, MotionEvent.ACTION_CANCEL, current))
            return
        }

        // Lift fingers sequentially
        val remaining = current.toMutableList()
        while (remaining.size > 1) {
            val idx = remaining.lastIndex
            val pointerUpAction = MotionEvent.ACTION_POINTER_UP or (idx shl MotionEvent.ACTION_POINTER_INDEX_SHIFT)
            view.dispatchTouchEvent(buildMultiTouchEvent(t0, now, pointerUpAction, remaining))
            remaining.removeAt(idx)
            now += 10L
        }
        view.dispatchTouchEvent(buildMultiTouchEvent(t0, now, MotionEvent.ACTION_UP, remaining))
    }

    @Test
    fun threeFingerSwipes_allFourDirectionsTriggerExpectedHotkeys() {
        val (view, hotkeys, _) = createTrackpad()

        performMultiFingerSwipe(view, fingerCount = 3, dx = 0f, dy = -120f)
        performMultiFingerSwipe(view, fingerCount = 3, dx = 0f, dy = 120f)
        performMultiFingerSwipe(view, fingerCount = 3, dx = -120f, dy = 0f)
        performMultiFingerSwipe(view, fingerCount = 3, dx = 120f, dy = 0f)

        assertEquals(
            listOf(
                listOf("ctrl", "up"),
                listOf("ctrl", "down"),
                listOf("alt", "shift", "tab"),
                listOf("alt", "tab")
            ),
            hotkeys
        )
    }

    @Test
    fun fourFingerSwipes_allFourDirectionsTriggerWithoutThreeFingerHijack() {
        val (view, hotkeys, _) = createTrackpad()

        // Include realistic 25px pre-landing drift on fingers 1..3 before the 4th finger lands
        performMultiFingerSwipe(view, fingerCount = 4, dx = 0f, dy = -120f, staggeredDriftBeforeLastFinger = 25f)
        performMultiFingerSwipe(view, fingerCount = 4, dx = 0f, dy = 120f, staggeredDriftBeforeLastFinger = -25f)
        performMultiFingerSwipe(view, fingerCount = 4, dx = -120f, dy = 0f, staggeredDriftBeforeLastFinger = 25f)
        performMultiFingerSwipe(view, fingerCount = 4, dx = 120f, dy = 0f, staggeredDriftBeforeLastFinger = -25f)

        assertEquals(
            listOf(
                listOf("ctrl", "alt", "up"),
                listOf("ctrl", "alt", "down"),
                listOf("alt", "left"),
                listOf("alt", "right")
            ),
            hotkeys
        )
    }

    @Test
    fun threeFingerDown_recoversWhenCancelledLateBySystemGesture() {
        val (view, hotkeys, _) = createTrackpad()

        // Short fast 3-finger down swipe that gets cancelled before pointer lift (OEM screenshot gesture)
        val t0 = 2000L
        val start = listOf(Pair(300f, 300f), Pair(370f, 305f), Pair(440f, 310f))
        view.dispatchTouchEvent(buildMultiTouchEvent(t0, t0, MotionEvent.ACTION_DOWN, start.subList(0, 1)))
        view.dispatchTouchEvent(
            buildMultiTouchEvent(t0, t0 + 10L, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), start.subList(0, 2))
        )
        view.dispatchTouchEvent(
            buildMultiTouchEvent(t0, t0 + 20L, MotionEvent.ACTION_POINTER_DOWN or (2 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), start)
        )
        // Move 32px downward within settle window, then OEM cancels touch stream
        val moved = start.map { (x, y) -> Pair(x, y + 32f) }
        view.dispatchTouchEvent(buildMultiTouchEvent(t0, t0 + 55L, MotionEvent.ACTION_MOVE, moved))
        view.dispatchTouchEvent(buildMultiTouchEvent(t0, t0 + 65L, MotionEvent.ACTION_CANCEL, moved))

        assertEquals(listOf(listOf("ctrl", "down")), hotkeys)
    }

    @Test
    fun threeAndFourFingerTaps_triggerTapShortcutsWithoutFalseSwipe() {
        val (view, hotkeys, _) = createTrackpad()

        performMultiFingerSwipe(view, fingerCount = 3, dx = 3f, dy = -4f)
        performMultiFingerSwipe(view, fingerCount = 4, dx = -2f, dy = 3f)

        assertEquals(
            listOf(
                listOf("cmd", "s"),
                listOf("cmd", "a")
            ),
            hotkeys
        )
    }
}
