package io.github.pranavm716.vgmixr.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.pranavm716.vgmixr.domain.playback.SleepProgress
import io.github.pranavm716.vgmixr.ui.components.PlayPauseIcon

/**
 * Play/pause, in the middle of the controls, which also sets the timers, being the easiest button to
 * grab: a drag left or right changes the length cap's length, and a drag up or down sets, extends or
 * cancels the sleep timer (see [TimerDrag]). Each new value vibrates. Holding it still vibrates and
 * opens the dial ([TimerDialOverlay]) at its current value, for a drag along it only. Only a tap plays
 * or pauses. While a sleep timer runs, a ring around the button drains with it, over the time left.
 */
@Composable
fun PlayButton(
    isPlaying: Boolean,
    isLoading: Boolean,
    state: TimerDialState,
    viewModel: NowPlayingViewModel
) {
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    val sleep by viewModel.sleep.collectAsStateWithLifecycle()
    val presses = remember { MutableInteractionSource() }
    // The ring and the time left are drawn past the button's edge, so they move nothing.
    Box(Modifier.size(PLAY_SIZE).sleepRing(sleep), contentAlignment = Alignment.Center) {
        Box(
            Modifier
                .size(PLAY_SIZE)
                .onGloballyPositioned {
                    state.center =
                        it.positionInRoot() + it.size.center.toOffset()
                }
                // Its own node, or it would merge into the sheet's.
                .semantics(mergeDescendants = true) {
                    role = Role.Button
                    onClick {
                        viewModel.onPlayPause()
                        true
                    }
                }
                // Clipped first, so the ripple stays inside the circle.
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary)
                .indication(presses, ripple())
                .pointerInput(state, viewModel) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val drag = TimerDrag(viewModel.cap.value, viewModel.sleep.value != null)
                        val press = PressInteraction.Press(down.position)
                        presses.tryEmit(press)
                        var tapped = false
                        try {
                            val letGo = follow(down, drag) { pulse ->
                                // The dial takes over from the ripple.
                                if (state.dial == null && drag.dial != null) {
                                    presses.tryEmit(PressInteraction.Cancel(press))
                                }
                                state.at = drag.at
                                state.dial = drag.dial
                                pulse?.let { haptics.performHapticFeedback(it.feedback) }
                            }
                            state.restAt = if (letGo) drag.restAt else 0f
                            tapped = letGo && drag.isTap
                            if (tapped) viewModel.onPlayPause()
                            if (letGo) drag.release()?.let(viewModel::onTimer)
                        } finally {
                            presses.tryEmit(
                                if (tapped) {
                                    PressInteraction.Release(press)
                                } else {
                                    PressInteraction.Cancel(press)
                                }
                            )
                            state.dial = null
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) { PlayIcon(isPlaying, isLoading) }
        sleep?.let { TimeLeft(it, Modifier.align(Alignment.TopCenter)) }
    }
}

/** The sleep timer's time left, under the ring. */
@Composable
private fun TimeLeft(sleep: SleepProgress, modifier: Modifier) {
    Text(
        shortTimeLeft(sleep.leftMs),
        modifier.offset(y = PLAY_SIZE + 13.dp).wrapContentWidth(unbounded = true),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        style = MaterialTheme.typography.bodySmall
    )
}

/**
 * While [sleep] runs, a ring around the button, apart from it as both are the accent: it starts full
 * and drains counterclockwise, down to the top, to grey.
 */
@Composable
private fun Modifier.sleepRing(sleep: SleepProgress?): Modifier {
    if (sleep == null) return this
    val accent = MaterialTheme.colorScheme.primary
    val rest = LocalContentColor.current.copy(alpha = RING_REST_ALPHA)
    return drawBehind {
        val stroke = Stroke(RING_WIDTH.toPx())
        val radius = size.minDimension / 2 + RING_GAP.toPx() + stroke.width / 2
        drawCircle(rest, radius, style = stroke)
        drawArc(
            accent,
            startAngle = -90f,
            sweepAngle = 360f * (1 - sleep.fraction),
            useCenter = false,
            topLeft = center - Offset(radius, radius),
            size = Size(radius * 2, radius * 2),
            style = stroke
        )
    }
}

/** The play button's look alone, with its ring, for the dial to draw while the controls hide. */
@Composable
fun PlayFace(isPlaying: Boolean, isLoading: Boolean, sleep: SleepProgress?) {
    Box(
        Modifier
            .size(PLAY_SIZE)
            .sleepRing(sleep)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            // The button under it is the one to press.
            .clearAndSetSemantics {},
        contentAlignment = Alignment.Center
    ) { PlayIcon(isPlaying, isLoading) }
}

@Composable
private fun PlayIcon(isPlaying: Boolean, isLoading: Boolean) {
    if (isLoading) {
        CircularProgressIndicator(
            modifier = Modifier.size(LOADING_SIZE),
            color = Color.White,
            strokeWidth = 3.dp
        )
    } else {
        PlayPauseIcon(isPlaying, Modifier.size(PLAY_ICON), tint = Color.White)
    }
}

private val TimerPulse.feedback: HapticFeedbackType
    get() = when (this) {
        TimerPulse.TICK -> HapticFeedbackType.SegmentTick
        TimerPulse.HOLD, TimerPulse.START -> HapticFeedbackType.LongPress
    }

/**
 * Feeds [drag] one touch, from the finger landing ([down]), calling [onMove] after each step with the
 * vibration it calls for. Returns true when the finger lets go, false when the touch is taken away
 * (a system gesture). Every move is consumed, so the sheet under the button never drags along.
 */
private suspend fun AwaitPointerEventScope.follow(
    down: PointerInputChange,
    drag: TimerDrag,
    onMove: (TimerPulse?) -> Unit
): Boolean {
    down.consume()
    var now = down.uptimeMillis
    while (true) {
        val holdLeft = down.uptimeMillis + HOLD_MS - now
        val change = if (drag.isTap && holdLeft > 0) {
            withTimeoutOrNull(holdLeft) { awaitChange(down.id) }
        } else {
            if (drag.isTap) {
                onMove(drag.hold())
            }
            awaitChange(down.id)
        }
        if (change == null) {
            now = down.uptimeMillis + HOLD_MS
            continue
        }
        now = change.uptimeMillis
        // A touch taken away arrives as a finger lifted by an event already consumed.
        if (!change.pressed) return !change.isConsumed.also { change.consume() }
        change.consume()
        val moved = change.position - down.position
        onMove(drag.moveTo(moved.x.toDp().value, moved.y.toDp().value))
    }
}

/** The next event of the finger [id]. */
private suspend fun AwaitPointerEventScope.awaitChange(id: PointerId): PointerInputChange {
    while (true) awaitPointerEvent().changes.firstOrNull { it.id == id }?.let { return it }
}

// The circle is Spotify's; its triangle 15.6 x 19.8 (Spotify's 17.2 x 19.5).
val PLAY_SIZE = 64.dp
private val PLAY_ICON = 34.dp
private val LOADING_SIZE = 27.dp

private const val HOLD_MS = 400L

private val RING_GAP = 4.dp
private val RING_WIDTH = 3.dp

// Where the ring has drained: grey on every background.
private const val RING_REST_ALPHA = 0.27f
