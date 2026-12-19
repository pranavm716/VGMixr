package io.github.pranavm716.vgmixr.ui.player

import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sign

/** What a drag on the timer button sets: up and down the length cap, sideways the sleep timer. */
enum class TimerAxis { CAP, SLEEP }

/**
 * The dial a drag or hold on the timer button shows, and the value picked on it: the new cap in
 * seconds, or the sleep timer's minutes (new or added; 0 cancels it). Null while letting go would
 * change nothing.
 */
data class TimerDial(val axis: TimerAxis, val picked: Int?)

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

    private var axis: TimerAxis? = null
    private var isTap = true

    /** Whether the finger has neither moved nor been held yet, so holding still opens the dial. */
    val canHold: Boolean get() = isTap

    /** The finger held still long enough: the dial opens at its current value. */
    fun hold() {
        if (!canHold) return
        isTap = false
        dial = TimerDial(if (sleepRuns) TimerAxis.SLEEP else TimerAxis.CAP, null)
    }

    /**
     * The finger is now [dx], [dy] from where it landed. Returns whether it just came back to where
     * nothing changes, which vibrates.
     */
    fun moveTo(dx: Float, dy: Float): Boolean {
        val axis = axis ?: pickAxis(dx, dy)?.also { axis = it } ?: return false
        val picked = if (axis == TimerAxis.CAP) pickCap(dy) else pickSleep(dx)
        val returned = dial?.picked != null && picked == null
        dial = TimerDial(axis, picked)
        return returned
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

    private fun pickCap(dy: Float): Int? {
        if (abs(dy) < STAY) return null
        val steps = max(1, ((abs(dy) - CAP_FIRST) / CAP_STEP).roundToInt() + 1)
        return cap.stepped(-sign(dy).toInt() * steps)
    }

    private fun pickSleep(dx: Float): Int? = when {
        dx >= AXIS_SLOP -> if (sleepRuns) 0 else null

        -dx < STAY -> null

        else -> sleepScale(sleepRuns).run {
            minutes * (((-dx - SLEEP_FIRST) / spacing).roundToInt() + 1).coerceIn(1, count)
        }
    }
}

enum class TickKind {
    PLAIN,

    /** The cap as it is now. */
    CURRENT,

    /** The value letting go sets. */
    PICKED,

    /** Cancels the running sleep timer. */
    OFF
}

/**
 * One tick of a dial, [at] dp from the button's center along the drag (down and right are positive),
 * [length] dp long.
 */
data class DialTick(val at: Float, val length: Float, val kind: TickKind, val label: String?)

/**
 * The length cap's dial: every length, longer ones above the button. With nothing [picked] the finger
 * is on the current cap, whose tick then counts as the picked one.
 */
fun capTicks(cap: LengthCap, picked: Int?): List<DialTick> = LengthCap.LENGTHS.map { seconds ->
    val steps = LengthCap.LENGTHS.indexOf(seconds) - LengthCap.LENGTHS.indexOf(cap.seconds)
    val wholeMinute = seconds % 60 == 0
    val kind = when (seconds) {
        picked ?: cap.seconds -> TickKind.PICKED
        cap.seconds -> TickKind.CURRENT
        else -> TickKind.PLAIN
    }
    DialTick(
        at = if (steps == 0) 0f else -sign(steps.toFloat()) * capDistance(abs(steps)),
        length = when {
            kind != TickKind.PLAIN -> 24f
            wholeMinute -> 14f
            else -> 8f
        },
        kind = kind,
        label = if (wholeMinute || steps == 0) formatTime(seconds * 1000L) else null
    )
}

/**
 * The sleep timer's dial, left of the button: the lengths to set, or the minutes to add to a running
 * timer, which also has Off on the right.
 */
fun sleepTicks(sleepRuns: Boolean, picked: Int?): List<DialTick> {
    val scale = sleepScale(sleepRuns)
    val off = DialTick(OFF_AT, if (picked == 0) 20f else 12f, TickKind.OFF, null)
    val ticks = (1..scale.count).map { step ->
        val minutes = step * scale.minutes
        val labelled = minutes in scale.labelled
        val isPicked = minutes == picked
        DialTick(
            at = -(SLEEP_FIRST + (step - 1) * scale.spacing),
            length = when {
                isPicked -> 20f
                labelled -> 12f
                else -> 7f
            },
            kind = if (isPicked) TickKind.PICKED else TickKind.PLAIN,
            label = if (labelled) (if (sleepRuns) "+" else "") + minutes else null
        )
    }
    return if (sleepRuns) listOf(off) + ticks else ticks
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

private fun capDistance(steps: Int) = CAP_FIRST + (steps - 1) * CAP_STEP

/** [count] steps of [minutes], [spacing] dp apart; the [labelled] minutes show their number. */
private data class SleepScale(
    val minutes: Int,
    val count: Int,
    val spacing: Float,
    val labelled: Set<Int>
)

// Both start and end at the same distances, 24 and 244 dp.
private val SetScale = SleepScale(5, 12, 20f, setOf(5, 15, 30, 45, 60))
private val ExtendScale = SleepScale(1, 30, 220f / 29, setOf(1, 5, 10, 15, 20, 25, 30))

private fun sleepScale(sleepRuns: Boolean) = if (sleepRuns) ExtendScale else SetScale

// A drag's first 10 dp pick its axis. Closer than 12 dp to the start, letting go changes nothing.
private const val AXIS_SLOP = 10f
private const val STAY = 12f

// The share of the dial's opening after which its farthest tick starts to grow.
private const val REVEAL_SPREAD = 0.6f

private const val CAP_FIRST = 20f
private const val CAP_STEP = 10f
private const val SLEEP_FIRST = 24f
private const val OFF_AT = 16f
