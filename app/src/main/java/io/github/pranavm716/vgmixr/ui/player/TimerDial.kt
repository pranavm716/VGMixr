package io.github.pranavm716.vgmixr.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.pranavm716.vgmixr.R
import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import io.github.pranavm716.vgmixr.domain.playback.SleepProgress

/**
 * The timer button's dial, over the lower part of now playing while the button is dragged or held:
 * ticks along the drag around the button, and a bubble naming what is being set and its value. It
 * only shows; the touch stays with [TimerButton].
 */
@Composable
fun TimerDialOverlay(state: TimerButtonState, viewModel: NowPlayingViewModel) {
    val dial = state.dial ?: return
    val cap by viewModel.cap.collectAsStateWithLifecycle()
    val sleep by viewModel.sleep.collectAsStateWithLifecycle()
    var origin by remember { mutableStateOf(Offset.Zero) }
    val isCap = dial.axis == TimerAxis.CAP
    val ticks =
        if (isCap) capTicks(cap, dial.picked) else sleepTicks(sleep != null, dial.picked)
    val background = MaterialTheme.colorScheme.background
    val measurer = rememberTextMeasurer()
    val colors = TickColors(
        picked = MaterialTheme.colorScheme.primary,
        strong = Color.White,
        plain = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val labelStyle = MaterialTheme.typography.bodySmall
    val off = stringResource(R.string.timer_off)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .drawBehind {
                val center = state.center - origin
                drawScrim(background, center.y - SCRIM_TOP.toPx())
                ticks.forEach { tick ->
                    val isOff = tick.kind == TickKind.OFF
                    // Off lights up too while letting go would cancel the timer.
                    val lit =
                        if (isOff && dial.picked == 0) tick.copy(kind = TickKind.PICKED) else tick
                    drawTick(
                        lit,
                        if (isOff) off else tick.label,
                        isCap,
                        center,
                        colors,
                        measurer,
                        labelStyle
                    )
                }
            }
    ) {
        val density = LocalDensity.current
        val center = with(density) {
            val relative = state.center - origin
            Offset(relative.x.toDp().value, relative.y.toDp().value)
        }
        val at = ticks.firstOrNull { it.isAt(dial.picked) }?.at
            ?: if (isCap) 0f else OFF_BUBBLE_AT
        val left = if (isCap) {
            center.x - CAP_BUBBLE_LEFT
        } else {
            (center.x + at - BUBBLE_WIDTH / 2)
                .coerceIn(BUBBLE_MARGIN, maxWidth.value - BUBBLE_WIDTH - BUBBLE_MARGIN)
        }
        val top = if (isCap) {
            (center.y + at - BUBBLE_HEIGHT / 2)
                .coerceAtMost(maxHeight.value - BUBBLE_HEIGHT - BUBBLE_MARGIN)
        } else {
            center.y - SLEEP_BUBBLE_TOP
        }
        Bubble(caption(dial, sleep), value(dial, cap, sleep), left.dp, top.dp)
        // The icon again, above the scrim.
        Box(
            Modifier
                .offset {
                    val half = 24.dp.roundToPx()
                    (state.center - origin).round() - IntOffset(half, half)
                }
                .size(48.dp),
            contentAlignment = Alignment.Center
        ) { TimerIcon(state.iconCapOn(cap), sleep) }
    }
}

/** Whether this tick is the one [picked]: 0 is Off, and nothing picked is the current cap. */
private fun DialTick.isAt(picked: Int?): Boolean = when (kind) {
    TickKind.PICKED -> true
    TickKind.OFF -> picked == 0
    TickKind.CURRENT -> picked == null
    TickKind.PLAIN -> false
}

/** What is being set, with the minutes being added to a running timer. */
@Composable
private fun caption(dial: TimerDial, sleep: SleepProgress?): String {
    val added = dial.picked ?: 0
    return when {
        dial.axis == TimerAxis.CAP -> stringResource(R.string.length_cap)
        sleep != null && added > 0 -> stringResource(R.string.sleep_timer_adding, added)
        else -> stringResource(R.string.sleep_timer)
    }
}

/** The value letting go leaves: a cap, a new timer's minutes, or a running one's time left. */
@Composable
private fun value(dial: TimerDial, cap: LengthCap, sleep: SleepProgress?): String {
    val picked = dial.picked
    return when {
        dial.axis == TimerAxis.CAP -> if (picked != null || cap.on) {
            formatTime((picked ?: cap.seconds) * 1000L)
        } else {
            stringResource(R.string.timer_off)
        }

        picked == 0 -> stringResource(R.string.timer_off)

        sleep != null -> formatTimeLeft(sleep.leftMs + (picked ?: 0) * 60_000L)

        picked != null -> stringResource(R.string.timer_minutes, picked)

        else -> stringResource(R.string.timer_off)
    }
}

@Composable
private fun Bubble(caption: String, value: String, left: Dp, top: Dp) {
    val fill = lerp(MaterialTheme.colorScheme.background, Color.White, 0.09f)
    Column(
        Modifier
            .offset(left, top)
            .size(BUBBLE_WIDTH.dp, BUBBLE_HEIGHT.dp)
            .background(fill, RoundedCornerShape(12.dp)),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            caption,
            style = MaterialTheme.typography.labelMedium,
            color = LocalContentColor.current.copy(alpha = 0.8f),
            maxLines = 1
        )
        Text(
            value,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 25.sp,
                lineHeight = 32.sp,
                // Digits of one width, so a counting time doesn't shake.
                fontFeatureSettings = "tnum"
            ),
            color = Color.White,
            maxLines = 1
        )
    }
}

/** Dims the controls behind the dial, fading in from [top]. */
private fun DrawScope.drawScrim(background: Color, top: Float) {
    val dim = background.copy(alpha = 0.95f)
    val from = top.coerceAtLeast(0f)
    drawRect(
        Brush.verticalGradient(
            listOf(background.copy(alpha = 0f), dim),
            startY = from,
            endY = from + 70.dp.toPx()
        ),
        topLeft = Offset(0f, from),
        size = Size(size.width, size.height - from)
    )
}

private data class TickColors(val picked: Color, val strong: Color, val plain: Color)

/**
 * Draws [tick] with its [label] around the button's [center]: the cap's lie left of the button,
 * growing left from one edge; the sleep timer's stand above it, growing up from one line.
 */
private fun DrawScope.drawTick(
    tick: DialTick,
    label: String?,
    isCap: Boolean,
    center: Offset,
    colors: TickColors,
    measurer: TextMeasurer,
    labelStyle: TextStyle
) {
    val strong = tick.kind == TickKind.PICKED || tick.kind == TickKind.CURRENT
    val color = when (tick.kind) {
        TickKind.PICKED -> colors.picked
        TickKind.CURRENT -> colors.strong
        else -> colors.plain
    }
    val thickness = 2.dp.toPx()
    val length = tick.length.dp.toPx()
    val edge = if (isCap) {
        Offset(center.x - CAP_TICKS_RIGHT.toPx(), center.y + tick.at.dp.toPx())
    } else {
        Offset(center.x + tick.at.dp.toPx(), center.y - SLEEP_TICKS_BOTTOM.toPx())
    }
    drawRoundRect(
        color,
        topLeft = if (isCap) {
            Offset(edge.x - length, edge.y - thickness / 2)
        } else {
            Offset(edge.x - thickness / 2, edge.y - length)
        },
        size = if (isCap) Size(length, thickness) else Size(thickness, length),
        cornerRadius = CornerRadius(1.dp.toPx())
    )
    if (label == null) return
    val text = measurer.measure(
        label,
        labelStyle.copy(color = if (strong) colors.strong else colors.plain)
    )
    drawText(
        text,
        topLeft = if (isCap) {
            Offset(
                center.x - CAP_LABELS_RIGHT.toPx() - text.size.width,
                edge.y - text.size.height / 2f
            )
        } else {
            Offset(
                edge.x - text.size.width / 2f,
                center.y - SLEEP_LABELS_CENTER.toPx() - text.size.height / 2f
            )
        }
    )
}

// All measured from the button's center, as in the step 15g mockup.
private val SCRIM_TOP = 295.dp
private val CAP_TICKS_RIGHT = 36.dp
private val CAP_LABELS_RIGHT = 64.dp
private val SLEEP_TICKS_BOTTOM = 31.dp
private val SLEEP_LABELS_CENTER = 63.dp

// The bubble, in dp: beside the picked cap, or above the picked sleep tick.
private const val BUBBLE_WIDTH = 140f
private const val BUBBLE_HEIGHT = 64f
private const val BUBBLE_MARGIN = 12f
private const val CAP_BUBBLE_LEFT = 248f
private const val SLEEP_BUBBLE_TOP = 145f
private const val OFF_BUBBLE_AT = 16f
