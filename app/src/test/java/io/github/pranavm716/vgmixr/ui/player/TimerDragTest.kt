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
    fun `after a hold the direction still picks the dial`() {
        val drag = drag(sleepRuns = true).apply { hold() }
        drag.moveTo(0f, 30f)
        assertEquals(TimerCommand.SetCap(120), drag.release())
    }

    @Test
    fun `only a return to the start pulses, each time`() {
        val drag = drag()
        assertEquals(false, drag.moveTo(0f, -11f))
        assertEquals(false, drag.moveTo(0f, -20f))
        assertEquals(false, drag.moveTo(0f, -40f))
        assertEquals(true, drag.moveTo(0f, -5f))
        assertEquals(false, drag.moveTo(0f, 0f))
        assertEquals(false, drag.moveTo(0f, 25f))
        assertEquals(true, drag.moveTo(0f, 3f))
    }

    @Test
    fun `it pulses sideways too, from either side`() {
        val drag = drag(sleepRuns = true)
        drag.moveTo(-60f, 0f)
        assertEquals(true, drag.moveTo(-5f, 0f))
        drag.moveTo(15f, 0f)
        assertEquals(true, drag.moveTo(0f, 0f))
    }

    @Test
    fun `the cap's ticks sit where the drag picks them, with a gap around the current one`() {
        val ticks = capTicks(cap, picked = 240)
        assertEquals(LengthCap.LENGTHS.size, ticks.size)
        assertEquals(DialTick(0f, 24f, TickKind.CURRENT, "3:00"), ticks.single { it.at == 0f })
        // 3:30 is 20 dp up, unlabelled; 4:00 is picked.
        assertEquals(DialTick(-20f, 8f, TickKind.PLAIN, null), ticks.single { it.at == -20f })
        assertEquals(DialTick(-30f, 24f, TickKind.PICKED, "4:00"), ticks.single { it.at == -30f })
        assertEquals(DialTick(50f, 14f, TickKind.PLAIN, "1:00"), ticks.last { it.at == 50f })
    }

    @Test
    fun `while the finger is on the current cap, its tick is the picked one`() {
        val ticks = capTicks(cap, picked = null)
        assertEquals(DialTick(0f, 24f, TickKind.PICKED, "3:00"), ticks.single { it.at == 0f })
        assertEquals(1, ticks.count { it.kind != TickKind.PLAIN })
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
        val setting = sleepTicks(sleepRuns = false, picked = 30)
        assertEquals(12, setting.size)
        assertEquals(DialTick(-24f, 12f, TickKind.PLAIN, "5"), setting.first())
        assertEquals(DialTick(-124f, 20f, TickKind.PICKED, "30"), setting[5])
        assertEquals(DialTick(-244f, 12f, TickKind.PLAIN, "60"), setting.last())

        val extending = sleepTicks(sleepRuns = true, picked = null)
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
}
