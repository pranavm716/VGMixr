package io.github.pranavm716.vgmixr.domain.playback

import io.github.pranavm716.vgmixr.testing.MutableClock
import org.junit.Assert.assertEquals
import org.junit.Test

class SleepTimersTest {
    private var now = 1_000_000L
    private val timers = SleepTimers(MutableClock { now })

    private fun pass(minutes: Int) {
        now += minutes * 60_000L
    }

    @Test
    fun `none runs at first`() {
        assertEquals(null, timers.timer.value)
        assertEquals(null, timers.progress())
    }

    @Test
    fun `a timer counts down`() {
        timers.start(30)
        assertEquals(SleepProgress(leftMs = 30 * 60_000L, fraction = 0f), timers.progress())

        pass(minutes = 12)
        assertEquals(SleepProgress(leftMs = 18 * 60_000L, fraction = 0.4f), timers.progress())
    }

    @Test
    fun `extending adds to the time left, and the time spent stays`() {
        timers.start(30)
        pass(minutes = 10)
        timers.extend(10)

        assertEquals(SleepProgress(leftMs = 30 * 60_000L, fraction = 0.25f), timers.progress())
    }

    @Test
    fun `a timer that ran out stays at zero until cleared, and can't be extended`() {
        timers.start(5)
        pass(minutes = 6)
        assertEquals(SleepProgress(leftMs = 0, fraction = 1f), timers.progress())

        timers.extend(10)
        assertEquals(0L, timers.progress()?.leftMs)

        timers.clear()
        assertEquals(null, timers.progress())
    }

    @Test
    fun `extending with none running does nothing`() {
        timers.extend(10)
        assertEquals(null, timers.timer.value)
    }
}
