package io.github.pranavm716.vgmixr.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toOffset
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.pranavm716.vgmixr.R
import io.github.pranavm716.vgmixr.domain.playback.SleepProgress

/** What now playing's parts share about the timer button: its open dial, and where it sits. */
@Stable
class TimerButtonState {
    /** The dial shown while the button is dragged or held, else null. */
    var dial by mutableStateOf<TimerDial?>(null)

    /** Where that dial's bar is, in dp from [center] along its axis; after the dial, its last place. */
    var at by mutableFloatStateOf(0f)

    /** Where the bar of a dial let go comes to rest. */
    var restAt = 0f

    /** The button's center in the window's root, which the dial is drawn around. */
    var center by mutableStateOf(Offset.Zero)
}

/**
 * The timer button, at the far right of the controls: a tap turns the length cap on or off, a drag
 * up or down changes its length only, and a drag left or right sets, extends or cancels the sleep
 * timer (see [TimerDrag]). Each new value vibrates. Holding it still vibrates and opens the dial
 * ([TimerDialOverlay]) at its current value, for a drag along it only.
 */
@Composable
fun TimerButton(state: TimerButtonState, viewModel: NowPlayingViewModel) {
    val cap by viewModel.cap.collectAsStateWithLifecycle()
    val sleep by viewModel.sleep.collectAsStateWithLifecycle()
    val haptics by rememberUpdatedState(LocalHapticFeedback.current)
    val label = stringResource(
        R.string.timer_button,
        if (cap.on) formatTime(cap.seconds * 1000L) else stringResource(R.string.timer_off),
        sleep?.let { stringResource(R.string.timer_minutes_left, it.minutesLeft) }
            ?: stringResource(R.string.timer_off)
    )
    Box(
        Modifier
            .requiredSize(48.dp)
            .onGloballyPositioned { state.center = it.positionInRoot() + it.size.center.toOffset() }
            // The right 18 dp lie in Android's back swipe, which would take a drag left.
            .systemGestureExclusion()
            // Its own node, or it would merge into the sheet's.
            .semantics(mergeDescendants = true) {
                role = Role.Button
                contentDescription = label
                onClick {
                    viewModel.onTimer(TimerCommand.ToggleCap)
                    true
                }
            }
            .pointerInput(state, viewModel) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val drag = TimerDrag(viewModel.cap.value, viewModel.sleep.value != null)
                    try {
                        val letGo = follow(down, drag) { pulse ->
                            state.at = drag.at
                            state.dial = drag.dial
                            pulse?.let { haptics.performHapticFeedback(it.feedback) }
                        }
                        state.restAt = if (letGo) drag.restAt else 0f
                        if (letGo) drag.release()?.let(viewModel::onTimer)
                    } finally {
                        state.dial = null
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        TimerIcon(cap.on, sleep)
        sleep?.let { TimeLeft(it, Modifier.align(Alignment.TopCenter)) }
    }
}

/** The sleep timer's time left, just under the icon; drawn past the button, so it moves nothing. */
@Composable
private fun TimeLeft(sleep: SleepProgress, modifier: Modifier) {
    Text(
        shortTimeLeft(sleep.leftMs),
        modifier.offset(y = 41.dp).wrapContentWidth(unbounded = true),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        style = MaterialTheme.typography.bodySmall
    )
}

private val TimerPulse.feedback: HapticFeedbackType
    get() = when (this) {
        TimerPulse.TICK -> HapticFeedbackType.SegmentTick
        TimerPulse.HOLD, TimerPulse.START -> HapticFeedbackType.LongPress
    }

private val SleepProgress.minutesLeft: Int get() = ((leftMs + 59_999) / 60_000).toInt()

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
        val change = if (drag.canHold && holdLeft > 0) {
            withTimeoutOrNull(holdLeft) { awaitChange(down.id) }
        } else {
            if (drag.canHold) {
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

/**
 * Material Symbols' "timer", drawn in parts: the ring starts full of the accent with the sleep timer
 * and drains counterclockwise, down to the top, as it runs; the hand (and without a sleep timer the
 * ring too) is the accent while the cap is on.
 */
@Composable
fun TimerIcon(capOn: Boolean, sleep: SleepProgress?, modifier: Modifier = Modifier) {
    val accent = MaterialTheme.colorScheme.primary
    val content = LocalContentColor.current
    val capColor = if (capOn) accent else content
    Canvas(modifier.requiredSize(TIMER_ICON)) {
        scale(size.width / ICON_BOX, pivot = Offset.Zero) {
            drawPath(TimerHand, capColor)
            val ring = Stroke(width = 80f)
            drawCircle(
                if (sleep == null) capColor else content.copy(alpha = RING_REST_ALPHA),
                RING_RADIUS,
                RingCenter,
                style = ring
            )
            if (sleep != null && sleep.fraction < 1f) {
                drawArc(
                    accent,
                    startAngle = -90f,
                    sweepAngle = 360f * (1 - sleep.fraction),
                    useCenter = false,
                    topLeft = RingCenter - Offset(RING_RADIUS, RING_RADIUS),
                    size = Size(RING_RADIUS * 2, RING_RADIUS * 2),
                    style = ring
                )
            }
        }
    }
}

/** The crown, the hand and the side button, in the symbol's 960 box. */
private val TimerHand = Path().apply {
    moveTo(360f, 40f)
    lineTo(600f, 40f)
    lineTo(600f, 120f)
    lineTo(360f, 120f)
    close()
    moveTo(440f, 320f)
    lineTo(520f, 320f)
    lineTo(520f, 560f)
    lineTo(440f, 560f)
    close()
    moveTo(706f, 238f)
    lineTo(762f, 182f)
    lineTo(818f, 238f)
    lineTo(762f, 294f)
    close()
}

private val TIMER_ICON = 33.dp
private const val ICON_BOX = 960f
private val RingCenter = Offset(480f, 520f)
private const val RING_RADIUS = 320f

// The set timer's ring where it has drained: grey on every background.
private const val RING_REST_ALPHA = 0.27f

private const val HOLD_MS = 400L
