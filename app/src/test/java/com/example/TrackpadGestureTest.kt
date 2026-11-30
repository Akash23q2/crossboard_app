package com.example

import android.content.Context
import android.view.MotionEvent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.data.PreferencesManager
import com.example.data.TrackpadFeedback
import com.example.ui.trackpad.MultiTouchTrackpadView
import com.example.ui.trackpad.TrackpadGestureEngine
import com.example.ui.trackpad.TrackpadPointer
import com.example.ui.trackpad.TrackpadSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class TrackpadGestureTest {

    @get:Rule
    val composeRule = createComposeRule()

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

    @Test
    fun compactShortSwipes_threeAndFourFingersTriggerReliably() {
        val (view, hotkeys, _) = createTrackpad()

        // Short 26px swipe (compact inline trackpad travel on mdpi/1.0 density)
        performMultiFingerSwipe(view, fingerCount = 3, dx = 0f, dy = -26f)
        performMultiFingerSwipe(view, fingerCount = 4, dx = 26f, dy = 0f)

        assertEquals(
            listOf(
                listOf("ctrl", "up"),
                listOf("alt", "right")
            ),
            hotkeys
        )
    }

    @Test
    fun threeFingerPinchSpread_doesNotTriggerSwipeHotkey() {
        val (view, hotkeys, _) = createTrackpad()
        val t0 = 5000L
        val start = listOf(Pair(300f, 400f), Pair(400f, 400f), Pair(500f, 400f))
        view.dispatchTouchEvent(buildMultiTouchEvent(t0, t0, MotionEvent.ACTION_DOWN, start.subList(0, 1)))
        view.dispatchTouchEvent(
            buildMultiTouchEvent(t0, t0 + 10L, MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), start.subList(0, 2))
        )
        view.dispatchTouchEvent(
            buildMultiTouchEvent(t0, t0 + 20L, MotionEvent.ACTION_POINTER_DOWN or (2 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), start)
        )

        // Outer fingers spread strongly in opposite directions; centroid stays near zero
        val spread = listOf(Pair(180f, 400f), Pair(400f, 400f), Pair(620f, 400f))
        view.dispatchTouchEvent(buildMultiTouchEvent(t0, t0 + 130L, MotionEvent.ACTION_MOVE, spread))
        view.dispatchTouchEvent(
            buildMultiTouchEvent(t0, t0 + 150L, MotionEvent.ACTION_POINTER_UP or (2 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), spread)
        )
        view.dispatchTouchEvent(
            buildMultiTouchEvent(t0, t0 + 160L, MotionEvent.ACTION_POINTER_UP or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), spread.subList(0, 2))
        )
        view.dispatchTouchEvent(buildMultiTouchEvent(t0, t0 + 170L, MotionEvent.ACTION_UP, spread.subList(0, 1)))

        assertEquals(emptyList<List<String>>(), hotkeys)
    }

    @Test
    fun simultaneousBatchDownAndUp_registersInputAndSwipeWithoutStaggeredDelay() {
        val hotkeys = mutableListOf<List<String>>()
        val feedbacks = mutableListOf<TrackpadFeedback>()
        val engine = TrackpadGestureEngine(density = 1f).apply {
            gestures = PreferencesManager.DEFAULT_GESTURES
            onHotkey = { hotkeys.add(it) }
            onFeedback = { feedbacks.add(it) }
        }

        // All 3 fingers arrive in a single simultaneous batch frame at t = 1000
        val start = listOf(
            TrackpadPointer(0L, 100f, 200f),
            TrackpadPointer(1L, 160f, 200f),
            TrackpadPointer(2L, 220f, 200f)
        )
        engine.onPointersDown(newlyDown = start, allActive = start, eventTime = 1000L)
        assertTrue(
            "Expected immediate 3-Finger Input badge on simultaneous drop, got: $feedbacks",
            feedbacks.any { it.title == "3-Finger Input" }
        )

        // All 3 fingers swipe up together and lift in a single simultaneous release frame
        val moved = start.map { it.copy(y = it.y - 24f) }
        engine.onPointersMove(allActive = moved, eventTime = 1040L, surfaceWidth = 400f, surfaceHeight = 300f)
        engine.onPointersUp(liftedPointers = moved, remainingActive = emptyList(), eventTime = 1055L)

        assertEquals(listOf(listOf("ctrl", "up")), hotkeys)
    }

    @Test
    fun simultaneousDropWithLateFourthFingerMidSwipe_stillTriggersFourFingerSwipe() {
        val hotkeys = mutableListOf<List<String>>()
        val engine = TrackpadGestureEngine(density = 1f).apply {
            gestures = PreferencesManager.DEFAULT_GESTURES
            onHotkey = { hotkeys.add(it) }
        }

        // 3 fingers drop together and immediately begin swiping left while 4th finger lands 20ms later
        val p0 = TrackpadPointer(0L, 200f, 200f)
        val p1 = TrackpadPointer(1L, 250f, 200f)
        val p2 = TrackpadPointer(2L, 300f, 200f)
        engine.onPointersDown(listOf(p0, p1, p2), listOf(p0, p1, p2), eventTime = 2000L)

        val moved3 = listOf(
            p0.copy(x = p0.x - 20f),
            p1.copy(x = p1.x - 20f),
            p2.copy(x = p2.x - 20f)
        )
        engine.onPointersMove(moved3, eventTime = 2015L, surfaceWidth = 500f, surfaceHeight = 300f)

        val p3 = TrackpadPointer(3L, 350f, 200f)
        engine.onPointersDown(listOf(p3), moved3 + p3, eventTime = 2020L)

        // Only 8px additional travel after 4th finger landed before simultaneous lift
        val final4 = (moved3 + p3).map { it.copy(x = it.x - 8f) }
        engine.onPointersMove(final4, eventTime = 2040L, surfaceWidth = 500f, surfaceHeight = 300f)
        engine.onPointersUp(final4, emptyList(), eventTime = 2050L)

        assertEquals(listOf(listOf("alt", "left")), hotkeys)
    }

    @Test
    fun composeTrackpadSurface_insideVerticalScroll_handlesSimultaneousThreeAndFourFingerSwipes() {
        val hotkeys = mutableListOf<List<String>>()

        composeRule.setContent {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                TrackpadSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp)
                        .testTag("test_compose_trackpad"),
                    gestures = PreferencesManager.DEFAULT_GESTURES,
                    hapticsEnabled = false,
                    onMouseMove = { _, _, _ -> },
                    onMouseClick = { _, _, _, _ -> },
                    onScroll = { _, _ -> },
                    onHotkey = { hotkeys.add(it) }
                )
            }
        }

        val node = composeRule.onNodeWithTag("test_compose_trackpad")

        // Simultaneous 3-finger touchdown (0ms between downs) + swipe UP + simultaneous lift
        node.performTouchInput {
            down(pointerId = 0, position = Offset(centerX - 60f, centerY + 40f))
            down(pointerId = 1, position = Offset(centerX, centerY + 40f))
            down(pointerId = 2, position = Offset(centerX + 60f, centerY + 40f))
            advanceEventTime(20L)
            updatePointerTo(pointerId = 0, position = Offset(centerX - 60f, centerY - 30f))
            updatePointerTo(pointerId = 1, position = Offset(centerX, centerY - 30f))
            updatePointerTo(pointerId = 2, position = Offset(centerX + 60f, centerY - 30f))
            move()
            advanceEventTime(20L)
            up(pointerId = 0)
            up(pointerId = 1)
            up(pointerId = 2)
        }

        // Simultaneous 4-finger touchdown (0ms between downs) + swipe RIGHT + simultaneous lift
        node.performTouchInput {
            down(pointerId = 0, position = Offset(centerX - 90f, centerY))
            down(pointerId = 1, position = Offset(centerX - 30f, centerY))
            down(pointerId = 2, position = Offset(centerX + 30f, centerY))
            down(pointerId = 3, position = Offset(centerX + 90f, centerY))
            advanceEventTime(20L)
            updatePointerTo(pointerId = 0, position = Offset(centerX - 20f, centerY))
            updatePointerTo(pointerId = 1, position = Offset(centerX + 40f, centerY))
            updatePointerTo(pointerId = 2, position = Offset(centerX + 100f, centerY))
            updatePointerTo(pointerId = 3, position = Offset(centerX + 160f, centerY))
            move()
            advanceEventTime(20L)
            up(pointerId = 0)
            up(pointerId = 1)
            up(pointerId = 2)
            up(pointerId = 3)
        }

        assertEquals(
            listOf(
                listOf("ctrl", "up"),
                listOf("alt", "right")
            ),
            hotkeys
        )
    }

    @Test
    fun motionEventView_concurrentAllFingersInInitialActionDown_registersAndSwipes() {
        val (view, hotkeys, feedbacks) = createTrackpad()
        val t0 = 9000L
        val start = listOf(Pair(200f, 350f), Pair(270f, 350f), Pair(340f, 350f), Pair(410f, 350f))

        // All 4 pointers arrive simultaneously in the initial ACTION_DOWN MotionEvent
        view.dispatchTouchEvent(buildMultiTouchEvent(t0, t0, MotionEvent.ACTION_DOWN, start))
        assertTrue(
            "Expected immediate 4-Finger Input feedback on concurrent drop, got: $feedbacks",
            feedbacks.any { it.title == "4-Finger Input" }
        )

        val moved = start.map { (x, y) -> Pair(x, y - 40f) }
        view.dispatchTouchEvent(buildMultiTouchEvent(t0, t0 + 30L, MotionEvent.ACTION_MOVE, moved))
        view.dispatchTouchEvent(buildMultiTouchEvent(t0, t0 + 50L, MotionEvent.ACTION_UP, moved))

        assertEquals(listOf(listOf("ctrl", "alt", "up")), hotkeys)
    }
}
