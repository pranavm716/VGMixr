package io.github.pranavm716.vgmixr.ui.player

import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt

/** What a drag on the timer button sets: up and down the length cap, sideways the sleep timer. */
enum class TimerAxis { CAP, SLEEP }

/**
 * The dial a drag or hold on the timer button shows, and the value picked on it: the new cap in
 * seconds, or the sleep timer's minutes (new or added; 0 cancels it). Null while letting go would
 * change nothing.
 */
data class TimerDial(val axis: TimerAxis, val picked: Int?)

/** A vibration during a drag. */
enum class TimerPulse {
    /** The finger was held still until the dial opened. */
    HOLD,

    /** The drag reached another value. */
    TICK,

    /** It came back to where letting go changes nothing. */
    START
}

/** What letting go of the timer button does. */
sealed interface TimerCommand {
    data object ToggleCap : TimerCommand

    /** Changes the length only: the cap stays on or off. */
    data class SetCap(val seconds: Int) : TimerCommand

    data class StartSleep(val minutes: Int) : TimerCommand

    data class ExtendSleep(val minutes: Int) : TimerCommand

    data object CancelSleep : TimerCommand
}

/**
 * One touch of the timer button, from the finger landing to letting go, with the [cap] and whether a
 * sleep timer runs as they were then. All distances are in dp.
 */
class TimerDrag(private val cap: LengthCap, private val sleepRuns: Boolean) {
    /** The dial to show; null before a drag has a direction and without a hold. */
    var dial: TimerDial? = null
        private set

    /**
     * Where the dial's bar is: along its axis it follows the finger, between the ticks too. The
     * sleep timer's jumps between the start and the first tick (or Off): nothing lies between.
     */
    var at = 0f
        private set

    /** Where the bar comes to rest when let go now: on the picked tick, else back at the start. */
    val restAt: Float
        get() {
            val dial = dial ?: return 0f
            val picked = dial.picked ?: return 0f
            return if (dial.axis ==
                TimerAxis.CAP
            ) {
                capAt(cap, picked)
            } else {
                sleepAt(picked)
            }
        }

    private var axis: TimerAxis? = null
    private var isTap = true

    /**
     * How far around the start the cap stays as it is. A drag is told from a tap only after
     * [AXIS_SLOP], nearly a step of the cap, so it counts from there: the dial opens at the current
     * cap and moves from it. A hold opened it already.
     */
    private var capSlack = AXIS_SLOP

    /** Whether the finger has neither moved nor been held yet, so holding still opens the dial. */
    val canHold: Boolean get() = isTap

    /**
     * The finger held still long enough: the dial opens at its current value, the sleep timer's if
     * one runs, else the cap's, and only a drag along it counts from here on. Returns the vibration
     * this calls for.
     */
    fun hold(): TimerPulse? {
        if (!canHold) return null
        isTap = false
        capSlack = 0f
        val held = if (sleepRuns) TimerAxis.SLEEP else TimerAxis.CAP
        axis = held
        dial = TimerDial(held, null)
        return TimerPulse.HOLD
    }

    /** The finger is now [dx], [dy] from where it landed. Returns the vibration this calls for. */
    fun moveTo(dx: Float, dy: Float): TimerPulse? {
        val axis = axis ?: pickAxis(dx, dy)?.also { axis = it } ?: return null
        val before = dial
        val capDy = dy - dy.coerceIn(-capSlack, capSlack)
        val picked = pick(axis, dx, capDy, before)
        at = barAt(axis, dx, capDy, picked)
        dial = TimerDial(axis, picked)
        return when (picked) {
            before?.picked -> null
            null -> TimerPulse.START
            else -> TimerPulse.TICK
        }
    }

    /** What letting go now does; null: nothing. */
    fun release(): TimerCommand? {
        if (isTap) return TimerCommand.ToggleCap
        val picked = dial?.picked ?: return null
        return when {
            axis == TimerAxis.CAP -> TimerCommand.SetCap(picked)
            picked == 0 -> TimerCommand.CancelSleep
            sleepRuns -> TimerCommand.ExtendSleep(picked)
            else -> TimerCommand.StartSleep(picked)
        }
    }

    private fun pickAxis(dx: Float, dy: Float): TimerAxis? {
        if (max(abs(dx), abs(dy)) < AXIS_SLOP) return null
        isTap = false
        return when {
            abs(dy) >= abs(dx) -> TimerAxis.CAP

            // To the right there is only a running timer to cancel.
            dx > 0 && !sleepRuns -> null

            else -> TimerAxis.SLEEP
        }
    }

    private fun barAt(axis: TimerAxis, dx: Float, dy: Float, picked: Int?): Float = when (axis) {
        TimerAxis.CAP ->
            dy.coerceIn(capAt(cap, LengthCap.LENGTHS.last()), capAt(cap, LengthCap.LENGTHS.first()))

        TimerAxis.SLEEP -> when (picked) {
            null -> 0f
            0 -> OFF_AT
            else -> dx.coerceIn(-SLEEP_LAST, -SLEEP_FIRST)
        }
    }

    /**
     * The value under the finger. The one picked [before] stays until the finger is [TREMBLE] past
     * the point between the two, or one resting there would flip and vibrate back and forth.
     */
    private fun pick(axis: TimerAxis, dx: Float, dy: Float, before: TimerDial?): Int? {
        fun at(off: Float) = if (axis == TimerAxis.CAP) pickCap(dy + off) else pickSleep(dx + off)
        val stays = before != null &&
            (at(-TREMBLE) == before.picked || at(TREMBLE) == before.picked)
        return if (stays) before.picked else at(0f)
    }

    private fun pickCap(dy: Float): Int? {
        val steps = (-dy / CAP_STEP).roundToInt()
        // Past the dial's end from its last length there is nothing to pick.
        return cap.stepped(steps).takeIf { it != cap.seconds }
    }

    private fun pickSleep(dx: Float): Int? = when {
        dx >= AXIS_SLOP -> if (sleepRuns) 0 else null

        -dx < STAY -> null

        else ->
            (SLEEP_STEP * (((-dx - SLEEP_FIRST) / SLEEP_SPACING).roundToInt() + 1))
                .coerceIn(SLEEP_STEP, SLEEP_MAX)
    }
}

enum class TickKind {
    PLAIN,

    /** The cap as it is now. */
    CURRENT,

    /** Cancels the running sleep timer. */
    OFF,

    /** A dot where the sleep timer's bar starts: nothing is picked there. */
    NEUTRAL
}

/**
 * One tick of a dial, [at] dp from the button's center along the drag (down and right are positive),
 * [length] dp long.
 */
data class DialTick(val at: Float, val length: Float, val kind: TickKind, val label: String?)

/**
 * The length cap's dial: every length, longer ones above the button, with the current one level with
 * it. Whole minutes have the longest ticks, half ones shorter, quarter ones the shortest.
 */
fun capTicks(cap: LengthCap): List<DialTick> = LengthCap.LENGTHS.map { seconds ->
    val isCurrent = seconds == cap.seconds
    DialTick(
        at = capAt(cap, seconds),
        length = when {
            isCurrent -> CAP_TICK_MAX
            seconds % 60 == 0 -> 14f
            seconds % 30 == 0 -> 10f
            else -> 6f
        },
        kind = if (isCurrent) TickKind.CURRENT else TickKind.PLAIN,
        label = if (seconds % 60 == 0) formatTime(seconds * 1000L) else null
    )
}

/**
 * The sleep timer's dial, left of the button: the lengths to set, or the minutes to add to a running
 * timer, which also has Off on the right. A dot marks the start between them.
 */
fun sleepTicks(sleepRuns: Boolean): List<DialTick> {
    val ticks = (SLEEP_STEP..SLEEP_MAX step SLEEP_STEP).map { minutes ->
        val labelled = minutes in SleepLabelled
        DialTick(
            at = sleepAt(minutes),
            length = if (labelled) SLEEP_TICK_LONG else 7f,
            kind = TickKind.PLAIN,
            label = if (labelled) (if (sleepRuns) "+" else "") + minutes else null
        )
    }
    val start = DialTick(0f, NEUTRAL_DOT, TickKind.NEUTRAL, null)
    val off = DialTick(OFF_AT, SLEEP_TICK_LONG, TickKind.OFF, null)
    return (if (sleepRuns) listOf(off, start) else listOf(start)) + ticks
}

/** How much of the accent the tick [at] takes from the [bar] near it: 1 right under it, 0 far off. */
fun tickGlow(at: Float, bar: Float): Float {
    val distance = abs(at - bar)
    return if (distance >= GLOW_REACH) 0f else (1 + cos(PI.toFloat() * distance / GLOW_REACH)) / 2
}

/**
 * How much of the tick [at] shows, from 0 to 1, when the opening dial is at [progress]: the ticks
 * grow in one after the other, from the button to the [farthest].
 */
fun tickReveal(progress: Float, at: Float, farthest: Float): Float {
    val delay = REVEAL_SPREAD * abs(at) / farthest
    return ((progress - delay) / (1 - REVEAL_SPREAD)).coerceIn(0f, 1f)
}

/** The time left on a sleep timer, as `mm:ss`, or `hh:mm:ss` from an hour up; a begun second counts. */
fun formatTimeLeft(ms: Long): String {
    val total = ceil(ms / 1000.0).toLong()
    val hours = total / 3600
    val rest = "%02d:%02d".format(total / 60 % 60, total % 60)
    return if (hours > 0) "%02d:%s".format(hours, rest) else rest
}

/** The time left on a sleep timer in whole minutes, or in seconds in the last one; a begun one counts. */
fun shortTimeLeft(ms: Long): String {
    val seconds = ceil(ms / 1000.0).toLong()
    return if (seconds > 60) "${ceil(seconds / 60.0).toLong()}m" else "${seconds}s"
}

/** Where the cap of [seconds] sits on the dial of [cap]. */
private fun capAt(cap: LengthCap, seconds: Int): Float {
    val steps = LengthCap.LENGTHS.indexOf(seconds) - LengthCap.LENGTHS.indexOf(cap.seconds)
    return -steps * CAP_STEP
}

/** Where [minutes] sit on the sleep timer's dial; 0 is Off. */
private fun sleepAt(minutes: Int): Float =
    if (minutes == 0) OFF_AT else -(SLEEP_FIRST + (minutes / SLEEP_STEP - 1) * SLEEP_SPACING)

// A drag's first 10 dp pick its axis, unless a hold did, and change no cap. Closer than 12 dp to the start, a
// drag left changes nothing.
private const val AXIS_SLOP = 10f
private const val STAY = 12f

// How far past the middle between two values the finger must be to leave one.
private const val TREMBLE = 1f

// The share of the dial's opening after which its farthest tick starts to grow.
private const val REVEAL_SPREAD = 0.6f

// How close the bar must be for a tick to take its color.
private const val GLOW_REACH = 14f

/** How far right of the screen's middle the timer button's center is. */
const val TIMER_FROM_MIDDLE = 144f

/** How long the bar is; the current cap's tick is as long. */
const val CAP_TICK_MAX = 24f
const val SLEEP_TICK_MAX = 20f

/** How long the sleep timer's longer ticks are, the ones with a label. */
const val SLEEP_TICK_LONG = 12f

// The whole dial is 140 dp, whatever the current cap.
private val CAP_STEP = 140f / (LengthCap.LENGTHS.size - 1)

// The sleep timer's minutes, to set or to add: 5 to 60, every 5, centered on the screen.
private const val SLEEP_STEP = 5
private const val SLEEP_MAX = 60
private val SleepLabelled = setOf(5, 15, 30, 45, 60)
private const val SLEEP_FIRST = 24f
private const val SLEEP_LAST = 2 * TIMER_FROM_MIDDLE - SLEEP_FIRST
private const val SLEEP_SPACING = (SLEEP_LAST - SLEEP_FIRST) / (SLEEP_MAX / SLEEP_STEP - 1)
private const val OFF_AT = SLEEP_FIRST

// As wide as the bar, which hides it while at the start.
private const val NEUTRAL_DOT = 3f
