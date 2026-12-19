package io.github.pranavm716.vgmixr.ui.player

import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import org.junit.Assert.assertEquals
import org.junit.Test

/** Distances are in dp from where the finger landed: right and down are positive. */
class TimerDragTest {
    private val cap = LengthCap(on = true, seconds = 180)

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
    fun `up makes the cap longer and down shorter, first at 20 dp, then every 10 dp`() {
        assertEquals(TimerCommand.SetCap(210), released(0f, -20f))
        assertEquals(TimerCommand.SetCap(240), released(0f, -30f))
        assertEquals(TimerCommand.SetCap(150), released(0f, 20f))
        assertEquals(TimerCommand.SetCap(60), released(0f, 50f))
    }

    @Test
    fun `the cap stays within 1 to 7 minutes`() {
        assertEquals(TimerCommand.SetCap(420), released(0f, -400f))
        assertEquals(TimerCommand.SetCap(60), released(0f, 400f))
    }

    @Test
    fun `left sets the sleep timer, 5 min at 24 dp to 60 min at 244 dp`() {
        assertEquals(TimerCommand.StartSleep(5), released(-24f, 0f))
        assertEquals(TimerCommand.StartSleep(10), released(-44f, 0f))
        assertEquals(TimerCommand.StartSleep(60), released(-244f, 0f))
        assertEquals(TimerCommand.StartSleep(60), released(-320f, 0f))
    }

    @Test
    fun `left adds 1 to 30 min to a running timer, over the same distance`() {
        assertEquals(TimerCommand.ExtendSleep(1), released(-24f, 0f, sleepRuns = true))
        assertEquals(TimerCommand.ExtendSleep(2), released(-31.6f, 0f, sleepRuns = true))
        assertEquals(TimerCommand.ExtendSleep(30), released(-244f, 0f, sleepRuns = true))
        assertEquals(TimerCommand.ExtendSleep(30), released(-320f, 0f, sleepRuns = true))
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
        drag.moveTo(15f, -30f)
        assertEquals(TimerCommand.SetCap(240), drag.release())
    }

    @Test
    fun `the first 10 dp pick the axis, which then stays`() {
        val drag = drag()
        drag.moveTo(-2f, -10f)
        drag.moveTo(-200f, -30f)
        assertEquals(TimerDial(TimerAxis.CAP, 240), drag.dial)
    }

    @Test
    fun `within 12 dp of the start nothing changes, and it isn't a tap`() {
        assertEquals(null, released(0f, -11f))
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
        noTimer.moveTo(-60f, 30f)
        assertEquals(TimerCommand.SetCap(120), noTimer.release())

        val running = drag(sleepRuns = true).apply { hold() }
        assertEquals(null, running.moveTo(0f, 60f))
        assertEquals(TimerDial(TimerAxis.SLEEP, null), running.dial)
        assertEquals(null, running.release())
        running.moveTo(-24f, 60f)
        assertEquals(TimerCommand.ExtendSleep(1), running.release())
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
        assertEquals(null, drag.moveTo(0f, -11f))
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, -20f))
        assertEquals(null, drag.moveTo(0f, -22f))
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, -30f))
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, -20f))
        assertEquals(TimerPulse.START, drag.moveTo(0f, -5f))
        assertEquals(null, drag.moveTo(0f, 0f))
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, 25f))
    }

    @Test
    fun `it pulses sideways too, on every minute and on Off`() {
        val drag = drag(sleepRuns = true)
        assertEquals(TimerPulse.TICK, drag.moveTo(-24f, 0f))
        assertEquals(TimerPulse.TICK, drag.moveTo(-31.6f, 0f))
        assertEquals(TimerPulse.START, drag.moveTo(-5f, 0f))
        assertEquals(TimerPulse.TICK, drag.moveTo(15f, 0f))
        assertEquals(TimerPulse.START, drag.moveTo(0f, 0f))
    }

    @Test
    fun `past a dial's end nothing pulses`() {
        val drag = drag()
        drag.moveTo(0f, 50f)
        assertEquals(null, drag.moveTo(0f, 90f))

        val longest = TimerDrag(LengthCap(on = true, seconds = 420), sleepRuns = false)
        assertEquals(null, longest.moveTo(0f, -60f))
        assertEquals(null, longest.release())
    }

    @Test
    fun `a tremble halfway between two ticks doesn't flip the value`() {
        val drag = drag()
        drag.moveTo(0f, -24.5f)
        assertEquals(null, drag.moveTo(0f, -25.5f))
        assertEquals(TimerDial(TimerAxis.CAP, 210), drag.dial)
        assertEquals(TimerPulse.TICK, drag.moveTo(0f, -26.5f))
        assertEquals(null, drag.moveTo(0f, -24.5f))
        assertEquals(TimerDial(TimerAxis.CAP, 240), drag.dial)
    }

    @Test
    fun `the bar follows the finger between the ticks, up to the dial's ends`() {
        val drag = drag()
        drag.moveTo(3f, -23f)
        assertEquals(-23f, drag.at)
        drag.moveTo(3f, 400f)
        assertEquals(50f, drag.at)
        drag.moveTo(3f, -400f)
        assertEquals(-90f, drag.at)

        val extending = drag(sleepRuns = true)
        extending.moveTo(-400f, 0f)
        assertEquals(-244f, extending.at, 0.01f)
        extending.moveTo(100f, 0f)
        assertEquals(16f, extending.at)
    }

    @Test
    fun `a held dial's bar follows from the first move`() {
        val drag = drag().apply { hold() }
        drag.moveTo(0f, -6f)
        assertEquals(-6f, drag.at)
        assertEquals(TimerDial(TimerAxis.CAP, null), drag.dial)
    }

    @Test
    fun `let go, the bar rests on the picked tick, or the start`() {
        assertEquals(-20f, drag().apply { moveTo(0f, -23f) }.restAt)
        assertEquals(0f, drag().apply { moveTo(0f, -11f) }.restAt)
        assertEquals(-44f, drag().apply { moveTo(-50f, 0f) }.restAt)
        assertEquals(16f, drag(sleepRuns = true).apply { moveTo(11f, 0f) }.restAt)
    }

    @Test
    fun `the cap's ticks sit where the drag picks them, with a gap around the current one`() {
        val ticks = capTicks(cap)
        assertEquals(LengthCap.LENGTHS.size, ticks.size)
        assertEquals(DialTick(0f, 24f, TickKind.CURRENT, "3:00"), ticks.single { it.at == 0f })
        // 3:30 is 20 dp up, unlabelled.
        assertEquals(DialTick(-20f, 8f, TickKind.PLAIN, null), ticks.single { it.at == -20f })
        assertEquals(DialTick(-30f, 14f, TickKind.PLAIN, "4:00"), ticks.single { it.at == -30f })
        assertEquals(DialTick(50f, 14f, TickKind.PLAIN, "1:00"), ticks.last { it.at == 50f })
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
    fun `the sleep ticks run left from 24 to 244 dp, with Off on the right while a timer runs`() {
        val setting = sleepTicks(sleepRuns = false)
        assertEquals(12, setting.size)
        assertEquals(DialTick(-24f, 12f, TickKind.PLAIN, "5"), setting.first())
        assertEquals(DialTick(-124f, 12f, TickKind.PLAIN, "30"), setting[5])
        assertEquals(DialTick(-244f, 12f, TickKind.PLAIN, "60"), setting.last())

        val extending = sleepTicks(sleepRuns = true)
        assertEquals(31, extending.size)
        assertEquals(DialTick(16f, 12f, TickKind.OFF, null), extending.first())
        assertEquals(DialTick(-24f, 12f, TickKind.PLAIN, "+1"), extending[1])
        assertEquals(null, extending[2].label)
        assertEquals("+30", extending.last().label)
        assertEquals(-244f, extending.last().at, 0.01f)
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
