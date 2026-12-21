package io.github.pranavm716.vgmixr.ui.player

import app.cash.turbine.test
import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import io.github.pranavm716.vgmixr.domain.playback.SleepProgress
import io.github.pranavm716.vgmixr.domain.playback.SleepTimers
import io.github.pranavm716.vgmixr.testing.FakeCatalogRepository
import io.github.pranavm716.vgmixr.testing.FakeLengthCapSetting
import io.github.pranavm716.vgmixr.testing.FakePlaybackController
import io.github.pranavm716.vgmixr.testing.FakePlaylistRepository
import io.github.pranavm716.vgmixr.testing.MainDispatcherRule
import io.github.pranavm716.vgmixr.testing.MutableClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The timer button's side of [NowPlayingViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class TimerViewModelTest {
    @get:Rule
    val main = MainDispatcherRule()

    private val cap = FakeLengthCapSetting(LengthCap(on = false, seconds = 240))
    private val timers = SleepTimers(MutableClock { main.dispatcher.scheduler.currentTime })
    private val viewModel by lazy {
        NowPlayingViewModel(
            FakeCatalogRepository(),
            FakePlaybackController(),
            FakePlaylistRepository(),
            lengthCap = cap,
            sleepTimers = timers
        )
    }

    @Test
    fun `a tap turns the cap on at its last length, and off again`() {
        viewModel.onTimer(TimerCommand.ToggleCap)
        assertEquals(LengthCap(on = true, seconds = 240), viewModel.cap.value)

        viewModel.onTimer(TimerCommand.ToggleCap)
        assertEquals(LengthCap(on = false, seconds = 240), viewModel.cap.value)
    }

    @Test
    fun `picking a length leaves the cap on or off, as it was`() {
        viewModel.onTimer(TimerCommand.SetCap(150))
        assertEquals(LengthCap(on = false, seconds = 150), viewModel.cap.value)

        viewModel.onTimer(TimerCommand.ToggleCap)
        viewModel.onTimer(TimerCommand.SetCap(195))
        assertEquals(LengthCap(on = true, seconds = 195), viewModel.cap.value)
    }

    @Test
    fun `the sleep timer is set, extended and cancelled`() = runTest {
        viewModel.sleep.test {
            assertEquals(null, awaitItem())
            viewModel.onTimer(TimerCommand.StartSleep(30))
            assertEquals(SleepProgress(30 * 60_000L, 0f), awaitItem())
            viewModel.onTimer(TimerCommand.ExtendSleep(10))
            assertEquals(40 * 60_000L, awaitItem()?.leftMs)
            viewModel.onTimer(TimerCommand.CancelSleep)
            assertEquals(null, awaitItem())
        }
    }

    @Test
    fun `the time left counts down each second, and a timer that ran out is gone`() = runTest {
        timers.start(1)
        viewModel.sleep.test {
            // The initial value, before the timer is read.
            var left = awaitItem()?.leftMs ?: awaitItem()?.leftMs
            assertEquals(60_000L, left)
            left = awaitItem()?.leftMs
            assertEquals(59_000L, left)
            repeat(58) { awaitItem() }
            // Nobody cleared it here; the screen still stops showing it.
            assertEquals(null, awaitItem())
        }
    }
}
