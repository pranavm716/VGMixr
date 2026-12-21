package io.github.pranavm716.vgmixr.ui.player

import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import org.junit.Assert.assertEquals
import org.junit.Test

/** Distances are in dp from where the finger landed: right and down are positive. */
class TimerDragTest {
    private val cap = LengthCap(on = true, seconds = 180)

    /** The cap's 16 steps share 156 dp. */
    private val step = 156f / 16

    /** Where a drag right reaches the cap [steps] longer: past the 10 dp that start it. */
    private fun longer(steps: Int) = 10f + steps * step

    private fun shorter(steps: Int) = -longer(steps)

    private fun drag(sleepRuns: Boolean = false) = TimerDrag(cap, sleepRuns)

    /** What letting go [dx], [dy] away does. */
    private fun released(dx: Float, dy: Float, sleepRuns: Boolean = false): TimerCommand? =
        drag(sleepRuns).apply { moveTo(dx, dy) }.release()

    @Test
    fun `a tap stays one with a slight tremble, and sets nothing`() {
        val tap = drag()
        tap.moveTo(9f, 4f)
        assertEquals(true, tap.isTap)
        assertEquals(null, tap.release())

        assertEquals(false, drag().apply { moveTo(10f, 0f) }.isTap)
        assertEquals(false, drag().apply { hold() }.isTap)
    }

    @Test
    fun `right makes the cap longer and left shorter, in even steps`() {
        assertEquals(TimerCommand.SetCap(195), released(longer(1), 0f))
        assertEquals(TimerCommand.SetCap(210), released(longer(2), 0f))
        assertEquals(TimerCommand.SetCap(165), released(shorter(1), 0f))
        assertEquals(TimerCommand.SetCap(60), released(shorter(8), 0f))
    }

    @Test
    fun `a drag opens the cap's dial at its current value, and silently`() {
        for (dx in listOf(-10f, 10f, -14f, 14f)) {
            val drag = drag()
            assertEquals(null, drag.moveTo(dx, 0f))
            assertEquals(TimerDial(TimerAxis.CAP, null), drag.dial)
        }
    }

    @Test
    fun `the cap stays within 1 to 5 minutes`() {
        assertEquals(TimerCommand.SetCap(300), released(400f, 0f))
        assertEquals(TimerCommand.SetCap(60), released(-400f, 0f))
    }

    @Test
    fun `up sets the sleep timer, 5 min at 36 dp to 60 min at 234 dp`() {
        assertEquals(TimerCommand.StartSleep(5), released(0f, -36f))
        assertEquals(TimerCommand.StartSleep(10), released(0f, -54f))
        assertEquals(TimerCommand.StartSleep(60), released(0f, -234f))
        assertEquals(TimerCommand.StartSleep(60), released(0f, -320f))
    }

    @Test
    fun `up adds 5 to 60 min to a running timer, over the same distances`() {
        assertEquals(TimerCommand.ExtendSleep(5), released(0f, -36f, sleepRuns = true))
        assertEquals(TimerCommand.ExtendSleep(10), released(0f, -54f, sleepRuns = true))
        assertEquals(TimerCommand.ExtendSleep(60), released(0f, -234f, sleepRuns = true))
        assertEquals(TimerCommand.ExtendSleep(60), released(0f, -320f, sleepRuns = true))
    }

    @Test
    fun `down cancels a running timer, and does nothing without one`() {
        assertEquals(TimerCommand.CancelSleep, released(0f, 18f, sleepRuns = true))
        assertEquals(null, released(0f, 40f))
    }

    @Test
    fun `without a timer, a drag down can still turn into another one`() {
        val drag = drag()
        drag.moveTo(0f, 15f)
        assertEquals(null, drag.dial)
        drag.moveTo(longer(2), 15f)
        assertEquals(TimerCommand.SetCap(210), drag.release())
    }

    @Test
    fun `the first 10 dp pick the axis, which then stays`() {
        val drag = drag()
        drag.moveTo(10f, -2f)
        drag.moveTo(longer(2), -200f)
        assertEquals(TimerDial(TimerAxis.CAP, 210), drag.dial)
    }

    @Test
    fun `back near the start nothing changes, and it isn't a tap`() {
        // The sleep timer's first 18 dp, also down to Off.
        assertEquals(null, released(0f, -17f))
        assertEquals(null, released(0f, 17f, sleepRuns = true))

        val back = drag()
        back.moveTo(60f, 0f)
        back.moveTo(2f, 0f)
        assertEquals(TimerDial(TimerAxis.CAP, null), back.dial)
        assertEquals(null, back.release())
    }

    @Test
    fun `holding still opens the dial at its current value, and letting go changes nothing`() {
        val noTimer = drag().apply { hold() }
        assertEquals(TimerDial(TimerAxis.CAP, null), noTimer.dial)
        assertEquals(null, noTimer.release())

        val running = drag(sleepRuns = true).apply { hold() }
        assertEquals(TimerDial(TimerAxis.SLEEP, null), running.dial)
        assertEquals(null, running.release())
    }

    @Test
    fun `a hold locks the axis of the dial it opens, so a drag across it does nothing`() {
        val noTimer = drag().apply { hold() }
        assertEquals(null, noTimer.moveTo(0f, -60f))
        assertEquals(TimerDial(TimerAxis.CAP, null), noTimer.dial)
        assertEquals(0f, noTimer.at)
        assertEquals(null, noTimer.release())
        noTimer.moveTo(-2 * step, -60f)
        assertEquals(TimerCommand.SetCap(150), noTimer.release())

        val running = drag(sleepRuns = true).apply { hold() }
        assertEquals(null, running.moveTo(-60f, 0f))
        assertEquals(TimerDial(TimerAxis.SLEEP, null), running.dial)
        assertEquals(null, running.release())
        running.moveTo(-60f, -36f)
        assertEquals(TimerCommand.ExtendSleep(5), running.release())
    }

    @Test
    fun `a hold pulses once, and not after a drag`() {
        val held = drag()
        assertEquals(TimerPulse.HOLD, held.hold())
        assertEquals(null, held.hold())

        val dragged = drag().apply { moveTo(20f, 0f) }
        assertEquals(null, dragged.hold())
    }

    @Test
    fun `every new value pulses, and a return to the start pulses differently`() {
        val drag = drag()
        assertEquals(null, drag.moveTo(9f, 0f))
        assertEquals(TimerPulse.TICK, drag.moveTo(longer(1), 0f))
        assertEquals(null, drag.moveTo(longer(1) - 2, 0f))
        assertEquals(TimerPulse.TICK, drag.moveTo(longer(2), 0f))
        assertEquals(TimerPulse.TICK, drag.moveTo(longer(1), 0f))
        assertEquals(TimerPulse.START, drag.moveTo(2f, 0f))
        assertEquals(null, drag.moveTo(0f, 0f))
        assertEquals(TimerPulse.TICK, drag.moveTo(shorter(2), 0f))
    }

    @Test
    fun `it pulses up and down too, on every tick and on Off`() {
        val drag = drag(sleepRuns = true)
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, -36f))
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, -54f))
        assertEquals(TimerPulse.START, drag.moveTo(0f, -5f))
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, 20f))
        assertEquals(TimerPulse.START, drag.moveTo(0f, 0f))
    }

    @Test
    fun `past a dial's end nothing pulses`() {
        val drag = drag()
        drag.moveTo(-90f, 0f)
        assertEquals(null, drag.moveTo(-120f, 0f))

        val longest = TimerDrag(LengthCap(on = true, seconds = 300), sleepRuns = false)
        assertEquals(null, longest.moveTo(60f, 0f))
        assertEquals(null, longest.release())
    }

    @Test
    fun `a tremble halfway between two ticks doesn't flip the value`() {
        val drag = drag()
        // The middle between 3:15 and 3:30 is at 24.6 dp.
        drag.moveTo(24f, 0f)
        assertEquals(null, drag.moveTo(25f, 0f))
        assertEquals(TimerDial(TimerAxis.CAP, 195), drag.dial)
        assertEquals(TimerPulse.TICK, drag.moveTo(26f, 0f))
        assertEquals(null, drag.moveTo(24f, 0f))
        assertEquals(TimerDial(TimerAxis.CAP, 210), drag.dial)
    }

    @Test
    fun `the cap's bar follows the finger once a drag started, up to the dial's ends`() {
        val drag = drag()
        drag.moveTo(10f, 3f)
        assertEquals(0f, drag.at)
        drag.moveTo(23f, 3f)
        assertEquals(13f, drag.at)
        drag.moveTo(-400f, 3f)
        assertEquals(-(8 * step), drag.at, 0.01f)
        drag.moveTo(400f, 3f)
        assertEquals(8 * step, drag.at, 0.01f)
    }

    @Test
    fun `the sleep timer's bar jumps from the start to the first tick, then follows the finger`() {
        for (sleepRuns in listOf(false, true)) {
            val drag = drag(sleepRuns)
            fun barAt(dy: Float) = drag.run {
                moveTo(0f, dy)
                at
            }
            assertEquals(0f, barAt(-17f))
            // 18 dp, and 1 more to leave the start.
            assertEquals(-36f, barAt(-19f))
            assertEquals(-36f, barAt(-35f))
            assertEquals(-37f, barAt(-37f))
            assertEquals(-57f, barAt(-57f))
            assertEquals(-234f, barAt(-400f))
            // Back the same way.
            assertEquals(-36f, barAt(-19f))
            assertEquals(0f, barAt(-8f))
        }
    }

    @Test
    fun `the bar jumps between the start and Off`() {
        val drag = drag(sleepRuns = true).apply { hold() }
        drag.moveTo(0f, 6f)
        assertEquals(0f, drag.at)
        drag.moveTo(0f, 19f)
        assertEquals(36f, drag.at)
        drag.moveTo(0f, 100f)
        assertEquals(36f, drag.at)
        drag.moveTo(0f, 3f)
        assertEquals(0f, drag.at)
    }

    @Test
    fun `a held dial's bar follows from the first move`() {
        val drag = drag().apply { hold() }
        drag.moveTo(4f, 0f)
        assertEquals(4f, drag.at)
        assertEquals(TimerDial(TimerAxis.CAP, null), drag.dial)
    }

    @Test
    fun `let go, the bar rests on the picked tick, or the start`() {
        assertEquals(step, drag().apply { moveTo(20f, 0f) }.restAt, 0.01f)
        assertEquals(0f, drag().apply { moveTo(0f, -17f) }.restAt)
        assertEquals(-54f, drag().apply { moveTo(0f, -57f) }.restAt, 0.1f)
        assertEquals(36f, drag(sleepRuns = true).apply { moveTo(0f, 19f) }.restAt)
    }

    @Test
    fun `the cap's ticks sit evenly where the drag picks them, 156 dp in all`() {
        val ticks = capTicks(cap)
        assertEquals(LengthCap.LENGTHS.size, ticks.size)
        assertEquals(DialTick(0f, 24f, TickKind.CURRENT, "3:00"), ticks.single { it.at == 0f })
        ticks.zipWithNext { shorter, longer -> assertEquals(step, longer.at - shorter.at, 0.01f) }
        // Only whole minutes are labelled; the half ones are longer than the quarters.
        assertEquals(DialTick(step, 8f, TickKind.PLAIN, null), ticks[9])
        assertEquals(DialTick(2 * step, 11f, TickKind.PLAIN, null), ticks[10])
        assertEquals(DialTick(4 * step, 14f, TickKind.PLAIN, "4:00"), ticks[12])
        assertEquals(DialTick(-8 * step, 14f, TickKind.PLAIN, "1:00"), ticks.first())

        // So is a current cap between two minutes: its label would crowd theirs.
        val between = capTicks(LengthCap(on = true, seconds = 270))
        assertEquals(DialTick(0f, 24f, TickKind.CURRENT, null), between.single { it.at == 0f })

        val longest = capTicks(LengthCap(on = true, seconds = 300))
        assertEquals(-156f, longest.first().at, 0.01f)
    }

    @Test
    fun `ticks take the accent as the bar passes, most right under it`() {
        assertEquals(1f, tickGlow(at = -30f, bar = -30f))
        assertEquals(true, tickGlow(-30f, -33f) > tickGlow(-30f, -37f))
        assertEquals(tickGlow(-30f, -25f), tickGlow(-30f, -35f))
        assertEquals(0f, tickGlow(at = -30f, bar = -60f))
    }

    @Test
    fun `the ticks grow in from the button outward, and all end full`() {
        val ats = listOf(0f, -70f, 140f)
        fun shown(progress: Float) = ats.map { tickReveal(progress, it, farthest = 140f) }

        assertEquals(listOf(0f, 0f, 0f), shown(0f))
        val (near, middle, far) = shown(0.5f)
        assertEquals(true, near > middle && middle > far)
        assertEquals(listOf(1f, 1f, 1f), shown(1f))
    }

    @Test
    fun `the sleep ticks run up from a dot at the start, with Off as far below it`() {
        val setting = sleepTicks(sleepRuns = false)
        assertEquals(13, setting.size)
        assertEquals(DialTick(0f, 3f, TickKind.NEUTRAL, null), setting[0])
        assertEquals(DialTick(-36f, 12f, TickKind.PLAIN, "5"), setting[1])
        assertEquals("30", setting[6].label)
        assertEquals(DialTick(-234f, 12f, TickKind.PLAIN, "60"), setting.last())

        val extending = sleepTicks(sleepRuns = true)
        assertEquals(14, extending.size)
        assertEquals(DialTick(36f, 12f, TickKind.OFF, null), extending.first())
        assertEquals(DialTick(-36f, 12f, TickKind.PLAIN, "+5"), extending[2])
        assertEquals(null, extending[3].label)
        assertEquals("+60", extending.last().label)
        assertEquals(setting.map { it.at }, extending.drop(1).map { it.at })
    }

    @Test
    fun `the sleep dials end 33 dp under the art, 267 dp above the button on the phone`() {
        for (sleepRuns in listOf(false, true)) {
            val ats = sleepTicks(sleepRuns).filter { it.kind == TickKind.PLAIN }.map { it.at }
            assertEquals(33f - 267f, ats.min(), 0.01f)
        }
    }

    @Test
    fun `the time left reads as minutes and seconds, with hours from an hour up`() {
        assertEquals("18:24", formatTimeLeft(1_104_000))
        assertEquals("05:00", formatTimeLeft(299_001))
        assertEquals("59:59", formatTimeLeft(3_599_000))
        assertEquals("01:00:00", formatTimeLeft(3_600_000))
        assertEquals("01:28:24", formatTimeLeft(5_304_000))
        assertEquals("00:00", formatTimeLeft(0))
    }

    @Test
    fun `in short the time left is whole minutes, and seconds in the last one`() {
        assertEquals("124m", shortTimeLeft(7_435_000))
        assertEquals("24m", shortTimeLeft(1_440_000))
        assertEquals("24m", shortTimeLeft(1_380_001))
        assertEquals("2m", shortTimeLeft(60_001))
        assertEquals("60s", shortTimeLeft(60_000))
        assertEquals("42s", shortTimeLeft(41_001))
        assertEquals("1s", shortTimeLeft(1))
    }
}
