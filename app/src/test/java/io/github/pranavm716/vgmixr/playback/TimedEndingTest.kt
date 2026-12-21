package io.github.pranavm716.vgmixr.playback

import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import io.github.pranavm716.vgmixr.domain.playback.PlaybackDiagnostics
import io.github.pranavm716.vgmixr.domain.playback.SleepTimers
import io.github.pranavm716.vgmixr.testing.FakeLengthCapSetting
import io.github.pranavm716.vgmixr.testing.MutableClock
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The fade and what follows it, on a player whose position moves with virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class TimedEndingTest {
    private val cap = FakeLengthCapSetting(LengthCap(on = true, seconds = 180))
    private val log = mutableListOf<String>()

    /** Plays a queue of [tracks] 5-minute tracks; records what is done to it. */
    private inner class TestPlayer(private val scope: TestScope, private val tracks: Int = 2) {
        val sleep = SleepTimers(MutableClock { scope.currentTime })
        val calls = mutableListOf<String>()
        var volume = 1f
        private var playing = true
        private var from = 0L
        private var since = 0L
        private var track = 0
        private lateinit var listener: TimedEnding

        /** Where the session says the player is. */
        val shownPosition: Long get() = CappedEnd(player, listener::restsAtMs).currentPosition

        private val position: Long get() = from + if (playing) scope.currentTime - since else 0

        private val player: Player = mockk {
            every { currentPosition } answers { position }
            every { duration } answers { DURATION }
            every { currentMediaItem } returns null
            every { playWhenReady } answers { playing }
            every { hasNextMediaItem() } answers { track < tracks - 1 }
            every { volume = any() } answers { this@TestPlayer.volume = firstArg() }
            every { seekToNextMediaItem() } answers {
                calls += "next"
                track++
                moveTo(0)
                event(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_POSITION_DISCONTINUITY)
            }
            every { seekTo(any<Long>()) } answers {
                calls += "seek ${firstArg<Long>()}"
                moveTo(firstArg())
                event(Player.EVENT_POSITION_DISCONTINUITY)
            }
            every { pause() } answers {
                calls += "pause"
                setPlaying(false)
            }
        }

        fun start() {
            listener = TimedEnding(
                player,
                cap,
                sleep,
                CoroutineScope(
                    scope.backgroundScope.coroutineContext +
                        UnconfinedTestDispatcher(scope.testScheduler)
                ),
                PlaybackDiagnostics { log += it }
            )
        }

        fun setPlaying(on: Boolean) {
            from = position
            since = scope.currentTime
            playing = on
            event(Player.EVENT_PLAY_WHEN_READY_CHANGED, Player.EVENT_IS_PLAYING_CHANGED)
        }

        /** The user seeks. */
        fun seek(positionMs: Long) {
            moveTo(positionMs)
            event(Player.EVENT_POSITION_DISCONTINUITY)
        }

        private fun moveTo(positionMs: Long) {
            from = positionMs
            since = scope.currentTime
        }

        private fun event(vararg events: Int): Unit = listener.onEvents(
            player,
            Player.Events(FlagSet.Builder().addAll(*events).build())
        )
    }

    private fun playing(tracks: Int = 2, test: TestScope.(TestPlayer) -> Unit) = runTest {
        test(TestPlayer(this, tracks).apply { start() })
    }

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun `a long track fades over its last 10 s before the cap, then the next one plays in full`() =
        playing { player ->
            pass(170_000)
            assertEquals(1f, player.volume)
            pass(5_000)
            assertEquals(0.25f, player.volume, 0.02f)
            assertEquals(emptyList<String>(), player.calls)

            pass(5_000)
            assertEquals(listOf("next"), player.calls)
            assertEquals(1f, player.volume)
            assertEquals(1, log.size)
        }

    @Test
    fun `the next track is capped too`() = playing(tracks = 3) { player ->
        pass(360_000)
        assertEquals(listOf("next", "next"), player.calls)
    }

    @Test
    fun `the queue's last track ends at the cap`() = playing(tracks = 1) { player ->
        pass(180_000)
        assertEquals(listOf("seek $DURATION"), player.calls)
        assertEquals(1f, player.volume)
    }

    @Test
    fun `a queue ended by the cap shows its last track at the cap, not at its end`() =
        playing(tracks = 1) { player ->
            pass(100_000)
            assertEquals(100_000, player.shownPosition)
            pass(80_000)
            assertEquals(180_000, player.shownPosition)
            // The cap changed since: the track still ended where it did.
            cap.set(LengthCap(on = false, seconds = 60))
            runCurrent()
            assertEquals(180_000, player.shownPosition)
        }

    @Test
    fun `played again past the cap, it ends at its own end`() = playing(tracks = 1) { player ->
        pass(180_000)
        player.seek(200_000)
        assertEquals(200_000, player.shownPosition)
        pass(100_000)
        assertEquals(DURATION, player.shownPosition)
    }

    @Test
    fun `with the cap off, nothing ends`() {
        cap.set(LengthCap(on = false, seconds = 180))
        playing { player ->
            pass(290_000)
            assertEquals(emptyList<String>(), player.calls)
            assertEquals(1f, player.volume)
        }
    }

    @Test
    fun `seeking past the cap lets the track play on, and seeking back caps it again`() =
        playing { player ->
            player.seek(200_000)
            pass(60_000)
            assertEquals(emptyList<String>(), player.calls)

            player.seek(170_000)
            pass(10_000)
            assertEquals(listOf("next"), player.calls)
        }

    @Test
    fun `a cap shortened to less than what has played leaves the track alone`() =
        playing { player ->
            pass(150_000)
            cap.set(LengthCap(on = true, seconds = 60))
            pass(100_000)
            assertEquals(emptyList<String>(), player.calls)
            assertEquals(1f, player.volume)
        }

    @Test
    fun `turning the cap off during the fade brings the volume back`() = playing { player ->
        pass(178_000)
        cap.set(LengthCap(on = false, seconds = 180))
        runCurrent()
        assertEquals(1f, player.volume)
        pass(10_000)
        assertEquals(emptyList<String>(), player.calls)
    }

    @Test
    fun `paused, a track doesn't get closer to the cap`() = playing { player ->
        pass(100_000)
        player.setPlaying(false)
        pass(200_000)
        player.setPlaying(true)
        pass(79_000)
        assertEquals(emptyList<String>(), player.calls)
        pass(1_000)
        assertEquals(listOf("next"), player.calls)
    }

    @Test
    fun `the sleep timer fades and pauses, once, and the next play is at full volume`() =
        playing { player ->
            cap.set(LengthCap())
            player.sleep.start(1)
            pass(55_000)
            assertEquals(0.25f, player.volume, 0.02f)
            pass(5_000)
            assertEquals(listOf("pause"), player.calls)
            assertEquals(null, player.sleep.timer.value)
            // Still silent: raising it now could be heard as the last audio drains.
            assertEquals(0f, player.volume, 0.02f)

            player.setPlaying(true)
            assertEquals(1f, player.volume)
            pass(100_000)
            assertEquals(listOf("pause"), player.calls)
        }

    @Test
    fun `extending during the fade brings the volume back`() = playing { player ->
        player.sleep.start(1)
        pass(58_000)
        player.sleep.extend(1)
        runCurrent()
        assertEquals(1f, player.volume)
        pass(59_000)
        assertEquals(emptyList<String>(), player.calls)
        pass(3_000)
        assertEquals(listOf("pause"), player.calls)
    }

    @Test
    fun `run out while paused, the timer goes away and the next play goes on`() =
        playing { player ->
            player.sleep.start(1)
            player.setPlaying(false)
            pass(61_000)
            assertEquals(null, player.sleep.timer.value)
            player.setPlaying(true)
            pass(10_000)
            assertEquals(emptyList<String>(), player.calls)
        }

    @Test
    fun `a track of unknown length isn't capped`() = runTest {
        val player = mockk<Player>(relaxed = true) {
            every { playWhenReady } returns true
            every { duration } returns C.TIME_UNSET
            every { currentPosition } returns 179_000
        }
        TimedEnding(
            player,
            cap,
            SleepTimers(MutableClock { currentTime }),
            CoroutineScope(
                backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)
            ),
            PlaybackDiagnostics { log += it }
        )
        pass(10_000)
        assertEquals(emptyList<String>(), log)
    }
}

private const val DURATION = 300_000L
