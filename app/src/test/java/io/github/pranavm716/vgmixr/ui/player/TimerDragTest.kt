package io.github.pranavm716.vgmixr.ui.player

import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import org.junit.Assert.assertEquals
import org.junit.Test

/** Distances are in dp from where the finger landed: right and down are positive. */
class TimerDragTest {
    private val cap = LengthCap(on = true, seconds = 180)

    /** The cap's 12 steps share 140 dp. */
    private val step = 140f / 12

    /** Where a drag up reaches the cap [steps] longer: past the 10 dp that start it. */
    private fun up(steps: Int) = -(10f + steps * step)

    private fun down(steps: Int) = -up(steps)

    private fun drag(sleepRuns: Boolean = false) = TimerDrag(cap, sleepRuns)

    /** What letting go [dx], [dy] away does. */
    private fun released(dx: Float, dy: Float, sleepRuns: Boolean = false): TimerCommand? =
        drag(sleepRuns).apply { moveTo(dx, dy) }.release()

    @Test
    fun `a tap turns the cap on or off, also with a slight tremble`() {
        assertEquals(TimerCommand.ToggleCap, drag().release())
        assertEquals(TimerCommand.ToggleCap, released(dx = 4f, dy = -9f))
    }

    @Test
    fun `up makes the cap longer and down shorter, in even steps`() {
        assertEquals(TimerCommand.SetCap(195), released(0f, up(1)))
        assertEquals(TimerCommand.SetCap(210), released(0f, up(2)))
        assertEquals(TimerCommand.SetCap(165), released(0f, down(1)))
        assertEquals(TimerCommand.SetCap(60), released(0f, down(8)))
    }

    @Test
    fun `a drag opens the cap's dial at its current value, and silently`() {
        for (dy in listOf(-10f, 10f, -15f, 15f)) {
            val drag = drag()
            assertEquals(null, drag.moveTo(0f, dy))
            assertEquals(TimerDial(TimerAxis.CAP, null), drag.dial)
        }
    }

    @Test
    fun `the cap stays within 1 to 4 minutes`() {
        assertEquals(TimerCommand.SetCap(240), released(0f, -400f))
        assertEquals(TimerCommand.SetCap(60), released(0f, 400f))
    }

    @Test
    fun `left sets the sleep timer, 5 min at 24 dp to 60 min at 264 dp`() {
        assertEquals(TimerCommand.StartSleep(5), released(-24f, 0f))
        assertEquals(TimerCommand.StartSleep(10), released(-45.8f, 0f))
        assertEquals(TimerCommand.StartSleep(60), released(-264f, 0f))
        assertEquals(TimerCommand.StartSleep(60), released(-320f, 0f))
    }

    @Test
    fun `left adds 5 to 60 min to a running timer, over the same distances`() {
        assertEquals(TimerCommand.ExtendSleep(5), released(-24f, 0f, sleepRuns = true))
        assertEquals(TimerCommand.ExtendSleep(10), released(-45.8f, 0f, sleepRuns = true))
        assertEquals(TimerCommand.ExtendSleep(60), released(-264f, 0f, sleepRuns = true))
        assertEquals(TimerCommand.ExtendSleep(60), released(-320f, 0f, sleepRuns = true))
    }

    @Test
    fun `right cancels a running timer, and does nothing without one`() {
        assertEquals(TimerCommand.CancelSleep, released(10f, 0f, sleepRuns = true))
        assertEquals(null, released(40f, 0f))
    }

    @Test
    fun `without a timer, a drag right can still turn into another one`() {
        val drag = drag()
        drag.moveTo(15f, 0f)
        assertEquals(null, drag.dial)
        drag.moveTo(15f, up(2))
        assertEquals(TimerCommand.SetCap(210), drag.release())
    }

    @Test
    fun `the first 10 dp pick the axis, which then stays`() {
        val drag = drag()
        drag.moveTo(-2f, -10f)
        drag.moveTo(-200f, up(2))
        assertEquals(TimerDial(TimerAxis.CAP, 210), drag.dial)
    }

    @Test
    fun `back near the start nothing changes, and it isn't a tap`() {
        // The sleep timer's first 12 dp.
        assertEquals(null, released(-11f, 0f))

        val back = drag()
        back.moveTo(0f, -60f)
        back.moveTo(0f, -2f)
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
        assertEquals(null, noTimer.moveTo(-60f, 0f))
        assertEquals(TimerDial(TimerAxis.CAP, null), noTimer.dial)
        assertEquals(0f, noTimer.at)
        assertEquals(null, noTimer.release())
        noTimer.moveTo(-60f, 2 * step)
        assertEquals(TimerCommand.SetCap(150), noTimer.release())

        val running = drag(sleepRuns = true).apply { hold() }
        assertEquals(null, running.moveTo(0f, 60f))
        assertEquals(TimerDial(TimerAxis.SLEEP, null), running.dial)
        assertEquals(null, running.release())
        running.moveTo(-24f, 60f)
        assertEquals(TimerCommand.ExtendSleep(5), running.release())
    }

    @Test
    fun `a hold pulses once, and not after a drag`() {
        val held = drag()
        assertEquals(TimerPulse.HOLD, held.hold())
        assertEquals(null, held.hold())

        val dragged = drag().apply { moveTo(0f, -20f) }
        assertEquals(null, dragged.hold())
    }

    @Test
    fun `every new value pulses, and a return to the start pulses differently`() {
        val drag = drag()
        assertEquals(null, drag.moveTo(0f, -9f))
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, up(1)))
        assertEquals(null, drag.moveTo(0f, up(1) - 2))
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, up(2)))
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, up(1)))
        assertEquals(TimerPulse.START, drag.moveTo(0f, -2f))
        assertEquals(null, drag.moveTo(0f, 0f))
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, down(2)))
    }

    @Test
    fun `it pulses sideways too, on every tick and on Off`() {
        val drag = drag(sleepRuns = true)
        assertEquals(TimerPulse.TICK, drag.moveTo(-24f, 0f))
        assertEquals(TimerPulse.TICK, drag.moveTo(-45.8f, 0f))
        assertEquals(TimerPulse.START, drag.moveTo(-5f, 0f))
        assertEquals(TimerPulse.TICK, drag.moveTo(15f, 0f))
        assertEquals(TimerPulse.START, drag.moveTo(0f, 0f))
    }

    @Test
    fun `past a dial's end nothing pulses`() {
        val drag = drag()
        drag.moveTo(0f, 110f)
        assertEquals(null, drag.moveTo(0f, 130f))

        val longest = TimerDrag(LengthCap(on = true, seconds = 240), sleepRuns = false)
        assertEquals(null, longest.moveTo(0f, -60f))
        assertEquals(null, longest.release())
    }

    @Test
    fun `a tremble halfway between two ticks doesn't flip the value`() {
        val drag = drag()
        // The middle between 3:15 and 3:30 is at 27.5 dp.
        drag.moveTo(0f, -27f)
        assertEquals(null, drag.moveTo(0f, -28f))
        assertEquals(TimerDial(TimerAxis.CAP, 195), drag.dial)
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, -29f))
        assertEquals(null, drag.moveTo(0f, -27f))
        assertEquals(TimerDial(TimerAxis.CAP, 210), drag.dial)
    }

    @Test
    fun `the cap's bar follows the finger once a drag started, up to the dial's ends`() {
        val drag = drag()
        drag.moveTo(3f, -10f)
        assertEquals(0f, drag.at)
        drag.moveTo(3f, -23f)
        assertEquals(-13f, drag.at)
        drag.moveTo(3f, 400f)
        assertEquals(8 * step, drag.at, 0.01f)
        drag.moveTo(3f, -400f)
        assertEquals(-4 * step, drag.at, 0.01f)
    }

    @Test
    fun `the sleep timer's bar jumps from the start to the first tick, then follows the finger`() {
        for (sleepRuns in listOf(false, true)) {
            val drag = drag(sleepRuns)
            fun barAt(dx: Float) = drag.run {
                moveTo(dx, 0f)
                at
            }
            assertEquals(0f, barAt(-11f))
            // 12 dp, and 1 more to leave the start.
            assertEquals(-24f, barAt(-13f))
            assertEquals(-24f, barAt(-23f))
            assertEquals(-25f, barAt(-25f))
            assertEquals(-57f, barAt(-57f))
            assertEquals(-264f, barAt(-400f))
            // Back the same way.
            assertEquals(-24f, barAt(-13f))
            assertEquals(0f, barAt(-8f))
        }
    }

    @Test
    fun `the bar jumps between the start and Off`() {
        val drag = drag(sleepRuns = true).apply { hold() }
        drag.moveTo(6f, 0f)
        assertEquals(0f, drag.at)
        drag.moveTo(11f, 0f)
        assertEquals(24f, drag.at)
        drag.moveTo(100f, 0f)
        assertEquals(24f, drag.at)
        drag.moveTo(3f, 0f)
        assertEquals(0f, drag.at)
    }

    @Test
    fun `a held dial's bar follows from the first move`() {
        val drag = drag().apply { hold() }
        drag.moveTo(0f, -4f)
        assertEquals(-4f, drag.at)
        assertEquals(TimerDial(TimerAxis.CAP, null), drag.dial)
    }

    @Test
    fun `let go, the bar rests on the picked tick, or the start`() {
        assertEquals(-step, drag().apply { moveTo(0f, -24f) }.restAt, 0.01f)
        assertEquals(0f, drag().apply { moveTo(-11f, 0f) }.restAt)
        assertEquals(-45.8f, drag().apply { moveTo(-50f, 0f) }.restAt, 0.1f)
        assertEquals(24f, drag(sleepRuns = true).apply { moveTo(11f, 0f) }.restAt)
    }

    @Test
    fun `the cap's ticks sit evenly where the drag picks them, 140 dp in all`() {
        val ticks = capTicks(cap)
        assertEquals(LengthCap.LENGTHS.size, ticks.size)
        assertEquals(DialTick(0f, 24f, TickKind.CURRENT, "3:00"), ticks.single { it.at == 0f })
        ticks.zipWithNext { below, above -> assertEquals(step, below.at - above.at, 0.01f) }
        assertEquals("1:00", ticks.first().label)
        assertEquals("4:00", ticks.last().label)

        // So is a current cap between two minutes: its label would crowd theirs.
        val between = capTicks(LengthCap(on = true, seconds = 225))
        assertEquals(DialTick(0f, 24f, TickKind.CURRENT, null), between.single { it.at == 0f })

        val longest = capTicks(LengthCap(on = true, seconds = 240))
        assertEquals(140f, longest.first().at, 0.01f)
    }

    @Test
    fun `the cap's ticks are long at whole minutes, shorter at half ones, shortest between`() {
        // From 3:00, the current cap, up to 4:00.
        val ticks = capTicks(cap).drop(9)
        assertEquals(listOf(6f, 10f, 6f, 14f), ticks.map { it.length })
        assertEquals(listOf(null, null, null, "4:00"), ticks.map { it.label })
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
    fun `the sleep ticks run left from a dot at the start, with Off as far to its right`() {
        val setting = sleepTicks(sleepRuns = false)
        assertEquals(13, setting.size)
        assertEquals(DialTick(0f, 3f, TickKind.NEUTRAL, null), setting[0])
        assertEquals(DialTick(-24f, 12f, TickKind.PLAIN, "5"), setting[1])
        assertEquals("30", setting[6].label)
        assertEquals(DialTick(-264f, 12f, TickKind.PLAIN, "60"), setting.last())

        val extending = sleepTicks(sleepRuns = true)
        assertEquals(14, extending.size)
        assertEquals(DialTick(24f, 12f, TickKind.OFF, null), extending.first())
        assertEquals(DialTick(-24f, 12f, TickKind.PLAIN, "+5"), extending[2])
        assertEquals(null, extending[3].label)
        assertEquals("+60", extending.last().label)
        assertEquals(setting.map { it.at }, extending.drop(1).map { it.at })
    }

    @Test
    fun `the sleep dials' minutes are centered on the screen, 144 dp left of the button`() {
        for (sleepRuns in listOf(false, true)) {
            val ats = sleepTicks(sleepRuns).filter { it.kind == TickKind.PLAIN }.map { it.at }
            assertEquals(-144f, (ats.min() + ats.max()) / 2, 0.01f)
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
