package com.example.ui.trackpad

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
    var feedback by remember { mutableStateOf<TrackpadFeedback?>(null) }
    var isActiveTouch by remember { mutableStateOf(false) }

    val primaryArgb = MaterialTheme.colorScheme.primary.toArgb()
    val mutedArgb = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val outlineArgb = MaterialTheme.colorScheme.outlineVariant.toArgb()

    LaunchedEffect(feedback) {
        if (feedback != null) {
            delay(1200L)
            feedback = null
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = if (isActiveTouch) 1.5.dp else 0.5.dp,
            color = if (isActiveTouch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        )
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { context ->
                    MultiTouchTrackpadView(context).apply {
                        this.sensitivity = sensitivity
                        this.scale = scale
                        this.reverseScroll = reverseScroll
                        this.gestures = gestures
                        this.hapticsEnabled = hapticsEnabled
                        this.onMouseMove = onMouseMove
                        this.onMouseClick = onMouseClick
                        this.onScroll = onScroll
                        this.onHotkey = onHotkey
                        this.onFeedback = { fb -> feedback = fb }
                        this.onActiveTouchChanged = { active ->
                            isActiveTouch = active
                            onActiveTouchChanged?.invoke(active)
                        }
                        updateThemeColors(primaryArgb, mutedArgb, outlineArgb)
                    }
                },
                update = { view ->
                    view.sensitivity = sensitivity
                    view.scale = scale
                    view.reverseScroll = reverseScroll
                    view.gestures = gestures
                    view.hapticsEnabled = hapticsEnabled
                    view.onMouseMove = onMouseMove
                    view.onMouseClick = onMouseClick
                    view.onScroll = onScroll
                    view.onHotkey = onHotkey
                    view.onFeedback = { fb -> feedback = fb }
                    view.onActiveTouchChanged = { active ->
                        isActiveTouch = active
                        onActiveTouchChanged?.invoke(active)
                    }
                    view.updateThemeColors(primaryArgb, mutedArgb, outlineArgb)
                },
                modifier = Modifier.fillMaxSize()
            )

            AnimatedVisibility(
                visible = feedback != null,
                enter = fadeIn() + scaleIn(initialScale = 0.94f),
                exit = fadeOut() + scaleOut(targetScale = 0.96f),
                modifier = Modifier.align(Alignment.Center)
            ) {
                feedback?.let { item ->
                    Surface(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.inverseSurface.copy(alpha = 0.94f),
                        shadowElevation = 4.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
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
}
