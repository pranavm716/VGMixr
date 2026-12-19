package io.github.pranavm716.vgmixr.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.pranavm716.vgmixr.R
import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import io.github.pranavm716.vgmixr.domain.playback.SleepProgress
import kotlin.math.abs

/**
 * The timer button's dial, over the lower part of now playing while the button is dragged or held:
 * ticks along the drag around the button, and a bubble naming what is being set and its value. It
 * only shows; the touch stays with [TimerButton]. An accent bar and the bubble glide with the finger
 * (from the start to the sleep timer's first tick they jump) while the value moves in steps, and the
 * ticks near the bar take its color. It opens with the ticks growing in from the button outward,
 * each in its place, so the finger's aim never moves; let go, the bar slides onto the picked tick as
 * the dial fades.
 */
@Composable
fun TimerDialOverlay(state: TimerButtonState, viewModel: NowPlayingViewModel) {
    val cap by viewModel.cap.collectAsStateWithLifecycle()
    val sleep by viewModel.sleep.collectAsStateWithLifecycle()
    val dial = state.dial
    val alpha = animateFloatAsState(
        if (dial != null) 1f else 0f,
        tween(if (dial != null) FADE_IN_MS else FADE_OUT_MS),
        label = "timer dial"
    )
    LaunchedEffect(dial == null) {
        if (dial != null) return@LaunchedEffect
        animate(state.at, state.restAt, animationSpec = tween(SETTLE_MS)) { at, _ ->
            // A new touch has the bar.
            if (state.dial == null) state.at = at
        }
    }
    // What the dial last showed, kept while it fades: letting go already changed the cap or timer.
    val last = remember { mutableStateOf<ShownDial?>(null) }
    if (dial != null) last.value = ShownDial(dial, cap, sleep)
    val visible by remember { derivedStateOf { state.dial != null || alpha.value > 0f } }
    val shown = last.value
    if (!visible || shown == null) return
    DialContent(state, shown, { alpha.value }) { TimerIcon(cap.on, sleep) }
}

/** A dial with the cap and sleep timer it was drawn for. */
private data class ShownDial(val dial: TimerDial, val cap: LengthCap, val sleep: SleepProgress?)

@Composable
private fun DialContent(
    state: TimerButtonState,
    shown: ShownDial,
    alpha: () -> Float,
    icon: @Composable () -> Unit
) {
    val (dial, cap, sleep) = shown
    // Per axis: a new drag along the other one, while the last dial fades, opens anew.
    val reveal = remember(dial.axis) { Animatable(0f) }
    LaunchedEffect(reveal) {
        reveal.animateTo(1f, tween(REVEAL_MS, easing = LinearOutSlowInEasing))
    }
    var origin by remember { mutableStateOf(Offset.Zero) }
    val isCap = dial.axis == TimerAxis.CAP
    val sleepRuns = sleep != null
    val ticks = remember(isCap, cap.seconds, sleepRuns) {
        if (isCap) capTicks(cap) else sleepTicks(sleepRuns)
    }
    val background = MaterialTheme.colorScheme.background
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val colors = TickColors(
        accent = MaterialTheme.colorScheme.primary,
        strong = Color.White,
        plain = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val labelStyle = MaterialTheme.typography.bodySmall
    val off = stringResource(R.string.timer_off)
    val farthest = ticks.maxOf { abs(it.at) }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .graphicsLayer { this.alpha = alpha() }
            .onGloballyPositioned { origin = it.positionInRoot() }
            .drawBehind {
                val center = state.center - origin
                drawScrim(background, center.y - SCRIM_TOP.toPx())
                // Read while drawing, so a moving finger only redraws.
                val bar = state.at
                ticks.forEach { tick ->
                    drawTick(
                        tick,
                        tickReveal(reveal.value, tick.at, farthest),
                        tickGlow(tick.at, bar),
                        if (tick.kind == TickKind.OFF) off else tick.label,
                        isCap,
                        center,
                        colors,
                        measurer,
                        labelStyle
                    )
                }
                val grown = tickReveal(reveal.value, bar, farthest)
                val longest = if (isCap) CAP_TICK_MAX else SLEEP_TICK_MAX
                drawBar(colors.accent, bar, longest * grown, isCap, center, BAR_WIDTH, grown)
            }
    ) {
        val bubbleAt: Density.() -> IntOffset = {
            val center = state.center - origin
            val at = state.at.dp.toPx()
            val bubble = Size(BUBBLE_WIDTH.toPx(), BUBBLE_HEIGHT.toPx())
            val margin = BUBBLE_MARGIN.toPx()
            if (isCap) {
                Offset(
                    center.x - CAP_BUBBLE_LEFT.toPx(),
                    (center.y + at - bubble.height / 2)
                        .coerceAtMost(constraints.maxHeight - bubble.height - margin)
                )
            } else {
                Offset(
                    (center.x + at - bubble.width / 2)
                        .coerceIn(margin, constraints.maxWidth - bubble.width - margin),
                    center.y - SLEEP_BUBBLE_TOP.toPx()
                )
            }.round()
        }
        Bubble(caption(dial, sleep), value(dial, cap, sleep), bubbleAt) {
            // Grows out of the dial's side, from just short of full size.
            val size = BUBBLE_FROM + (1 - BUBBLE_FROM) * reveal.value
            scaleX = size
            scaleY = size
            this.alpha = reveal.value
            transformOrigin = if (isCap) TransformOrigin(1f, 0.5f) else TransformOrigin(0.5f, 1f)
        }
        // The icon again, above the scrim.
        Box(
            Modifier
                .offset {
                    val half = 24.dp.roundToPx()
                    (state.center - origin).round() - IntOffset(half, half)
                }
                .size(48.dp),
            contentAlignment = Alignment.Center
        ) { icon() }
    }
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
        // Also while the cap is off: the icon shows that.
        dial.axis == TimerAxis.CAP -> formatTime((picked ?: cap.seconds) * 1000L)

        picked == 0 -> stringResource(R.string.timer_off)

        sleep != null -> formatTimeLeft(sleep.leftMs + (picked ?: 0) * 60_000L)

        picked != null -> stringResource(R.string.timer_minutes, picked)

        else -> stringResource(R.string.timer_off)
    }
}

@Composable
private fun Bubble(
    caption: String,
    value: String,
    position: Density.() -> IntOffset,
    layer: GraphicsLayerScope.() -> Unit
) {
    val fill = lerp(MaterialTheme.colorScheme.background, Color.White, 0.09f)
    Column(
        Modifier
            .offset(position)
            .graphicsLayer(layer)
            .size(BUBBLE_WIDTH, BUBBLE_HEIGHT)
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

private data class TickColors(val accent: Color, val strong: Color, val plain: Color)

/**
 * Draws [tick], [grown] so far (0 to 1) and with the [glow] of the bar near it (0 to 1), with its [label]
 * around the button's [center]. See [drawBar] for where it lies.
 */
private fun DrawScope.drawTick(
    tick: DialTick,
    grown: Float,
    glow: Float,
    label: String?,
    isCap: Boolean,
    center: Offset,
    colors: TickColors,
    measurer: TextMeasurer,
    labelStyle: TextStyle
) {
    val isCurrent = tick.kind == TickKind.CURRENT
    val color = lerp(if (isCurrent) colors.strong else colors.plain, colors.accent, glow)
    if (tick.kind == TickKind.NEUTRAL) {
        // Level with the middle of the longer ticks.
        val up = SLEEP_TICKS_BOTTOM + (SLEEP_TICK_LONG / 2).dp
        drawCircle(
            color,
            radius = tick.length.dp.toPx() / 2 * grown,
            center = center + Offset(tick.at.dp.toPx(), -up.toPx()),
            alpha = grown
        )
        return
    }
    drawBar(color, tick.at, tick.length * grown, isCap, center, TICK_WIDTH, grown)
    if (label == null) return
    val text = measurer.measure(label, labelStyle)
    drawText(
        text,
        color = if (isCurrent) colors.strong else lerp(colors.plain, colors.strong, glow),
        topLeft = if (isCap) {
            Offset(
                center.x - CAP_LABELS_RIGHT.toPx() - text.size.width,
                center.y + tick.at.dp.toPx() - text.size.height / 2f
            )
        } else {
            Offset(
                center.x + tick.at.dp.toPx() - text.size.width / 2f,
                center.y - SLEEP_LABELS_CENTER.toPx() - text.size.height / 2f
            )
        },
        alpha = grown
    )
}

/**
 * A line of the dial, [at] dp along its axis and [length] dp long: the cap's lie left of the button's
 * [center], growing left from one edge; the sleep timer's stand above it, growing up from one line.
 */
private fun DrawScope.drawBar(
    color: Color,
    at: Float,
    length: Float,
    isCap: Boolean,
    center: Offset,
    width: Dp,
    alpha: Float
) {
    val along = at.dp.toPx()
    val long = length.dp.toPx()
    val thick = width.toPx()
    drawRoundRect(
        color,
        topLeft = if (isCap) {
            Offset(center.x - CAP_TICKS_RIGHT.toPx() - long, center.y + along - thick / 2)
        } else {
            Offset(center.x + along - thick / 2, center.y - SLEEP_TICKS_BOTTOM.toPx() - long)
        },
        size = if (isCap) Size(long, thick) else Size(thick, long),
        cornerRadius = CornerRadius(thick / 2),
        alpha = alpha
    )
}

// Quick: the finger is already moving when the dial opens.
private const val FADE_IN_MS = 150
private const val FADE_OUT_MS = 200
private const val REVEAL_MS = 350
private const val BUBBLE_FROM = 0.85f

private const val SETTLE_MS = 100

private val TICK_WIDTH = 2.dp
private val BAR_WIDTH = 3.dp

// All measured from the button's center, 32 dp further out than in the step 15g mockup, so a thumb on
// the button leaves the dial in view.
private val SCRIM_TOP = 327.dp
private val CAP_TICKS_RIGHT = 68.dp
private val CAP_LABELS_RIGHT = 96.dp
private val SLEEP_TICKS_BOTTOM = 63.dp
private val SLEEP_LABELS_CENTER = 95.dp

// The bubble: beside the cap's bar, or above the sleep timer's.
private val BUBBLE_WIDTH = 140.dp
private val BUBBLE_HEIGHT = 64.dp
private val BUBBLE_MARGIN = 12.dp
private val CAP_BUBBLE_LEFT = 280.dp
private val SLEEP_BUBBLE_TOP = 177.dp
