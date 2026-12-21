package io.github.pranavm716.vgmixr.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.center
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.pranavm716.vgmixr.R
import io.github.pranavm716.vgmixr.domain.playback.SleepProgress

/** What now playing's parts share about the timer's dial: what it shows, and the play button it is around. */
@Stable
class TimerDialState {
    /** The dial shown while the play button is dragged or held, else null. */
    var dial by mutableStateOf<TimerDial?>(null)

    /** Where that dial's bar is, in dp from [center] along its axis; after the dial, its last place. */
    var at by mutableFloatStateOf(0f)

    /** How far the dial has taken the place of the title, seek bar and controls, which hide: 0 to 1. */
    var cover by mutableFloatStateOf(0f)

    /** Where the bar of a dial let go comes to rest. */
    var restAt = 0f

    /** The play button's center in the window's root, which the dial is drawn around. */
    var center by mutableStateOf(Offset.Zero)
}

/**
 * The timer button, at the far right of the controls: it shows whether the length cap is on, and a tap
 * turns it on or off. The cap's length and the sleep timer are set on the play button ([PlayButton]).
 */
@Composable
fun TimerButton(viewModel: NowPlayingViewModel) {
    val cap by viewModel.cap.collectAsStateWithLifecycle()
    val sleep by viewModel.sleep.collectAsStateWithLifecycle()
    val label = stringResource(
        R.string.timer_button,
        if (cap.on) formatTime(cap.seconds * 1000L) else stringResource(R.string.timer_off),
        sleep?.let { stringResource(R.string.timer_minutes_left, it.minutesLeft) }
            ?: stringResource(R.string.timer_off)
    )
    IconButton(
        onClick = { viewModel.onTimer(TimerCommand.ToggleCap) },
        Modifier.requiredSize(48.dp).semantics { contentDescription = label }
    ) { TimerIcon(cap.on) }
}

private val SleepProgress.minutesLeft: Int get() = ((leftMs + 59_999) / 60_000).toInt()

/** Material Symbols' "timer", in the accent while the length cap is on. */
@Composable
fun TimerIcon(capOn: Boolean, modifier: Modifier = Modifier) {
    val color = if (capOn) MaterialTheme.colorScheme.primary else LocalContentColor.current
    Canvas(modifier.requiredSize(TIMER_ICON)) {
        scale(size.width / ICON_BOX, pivot = Offset.Zero) {
            drawPath(TimerHand, color)
            drawCircle(color, RING_RADIUS, RingCenter, style = Stroke(width = 80f))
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
