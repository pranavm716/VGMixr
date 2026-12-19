package io.github.pranavm716.vgmixr.ui.player

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.domain.catalog.Catalog
import io.github.pranavm716.vgmixr.domain.catalog.CatalogTrack
import io.github.pranavm716.vgmixr.domain.catalog.Family
import io.github.pranavm716.vgmixr.domain.playback.PlaybackProgress
import io.github.pranavm716.vgmixr.domain.playback.PlaybackState
import io.github.pranavm716.vgmixr.domain.playback.SleepTimers
import io.github.pranavm716.vgmixr.testing.FakeCatalogRepository
import io.github.pranavm716.vgmixr.testing.FakeLengthCapSetting
import io.github.pranavm716.vgmixr.testing.FakePlaybackController
import io.github.pranavm716.vgmixr.testing.FakePlaylistRepository
import io.github.pranavm716.vgmixr.ui.theme.VGMixrTheme
import java.time.Clock
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Now playing's seek bar, whose player reports its position only a few times a second. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xhdpi")
class SeekBarTest {
    @get:Rule
    val compose = createComposeRule()

    private val playback = FakePlaybackController()

    @Before
    fun setUp() {
        val track = CatalogTrack("a", "rse", emptyList(), "Route 101", 0, emptyList())
        playback.state.value = PlaybackState(trackId = "a", isPlaying = true)
        playback.progress.value = PlaybackProgress(OLD, LENGTH)
        val viewModel = NowPlayingViewModel(
            FakeCatalogRepository(
                Catalog(emptyList(), listOf(Family("rse", "RSE", "RSE")), listOf(track))
            ),
            playback,
            FakePlaylistRepository(),
            lengthCap = FakeLengthCapSetting(),
            sleepTimers = SleepTimers(Clock.systemUTC())
        )
        compose.setContent { VGMixrTheme { NowPlayingScreen({}, {}, {}, {}, viewModel) } }
        compose.onNodeWithText("1:40").assertExists()
    }

    /** Drags the knob from the middle to a quarter and lets go; where that seeks to. */
    private fun seekBack(): Long {
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performTouchInput { swipe(center, center.copy(x = width / 4f)) }
        compose.waitForIdle()
        return (playback.calls.single() as FakePlaybackController.SeekTo).positionMs
    }

    private fun report(progress: PlaybackProgress) {
        playback.progress.value = progress
        compose.waitForIdle()
    }

    @Test
    fun `let go, the bar stays put until the player has caught up, then follows it`() {
        val target = seekBack()
        compose.onNodeWithText(formatTime(target)).assertExists()
        compose.onNodeWithText("1:40").assertDoesNotExist()

        // A position read just before the seek.
        report(PlaybackProgress(OLD + 250, LENGTH))
        compose.onNodeWithText(formatTime(target)).assertExists()

        report(PlaybackProgress(target, LENGTH))
        report(PlaybackProgress(target + 10_000, LENGTH))
        compose.onNodeWithText(formatTime(target + 10_000)).assertExists()
    }

    @Test
    fun `a seek that never lands gives the bar back to the player`() {
        val target = seekBack()

        compose.mainClock.advanceTimeBy(1_500)
        compose.waitForIdle()

        compose.onNodeWithText("1:40").assertExists()
        compose.onNodeWithText(formatTime(target)).assertDoesNotExist()
    }

    @Test
    fun `the next track shows its own position at once`() {
        seekBack()

        report(PlaybackProgress(0, LENGTH + 5_000))

        compose.onNodeWithText("0:00").assertExists()
        assertEquals(1, playback.calls.size)
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
            .performTouchInput(block)
        compose.waitForIdle()
    }

    /** Where the line starts: the dot's box overhangs it by 8 dp, and Material's semantics by 10 more. */
    private val TouchInjectionScope.lineStart get() = 18.dp.toPx()

    private val TouchInjectionScope.line get() = width - 2 * lineStart

    private fun assertDot(size: Dp) =
        compose.onNodeWithTag(SEEK_DOT, useUnmergedTree = true).assertWidthIsEqualTo(size)

    @Test
    fun `a drag from anywhere moves the dot from where it is, without a jump`() {
        touch {
            down(Offset(width * 0.1f, centerY))
            moveBy(Offset(20.dp.toPx(), 0f))
        }
        compose.onNodeWithText("1:40").assertExists()

        touch { moveBy(Offset(line / 4, 0f)) }
        compose.onNodeWithText("2:30").assertExists()
        assertEquals(emptyList<Any>(), playback.calls)

        touch { up() }
        val target = (playback.calls.single() as FakePlaybackController.SeekTo).positionMs
        assertEquals(150_000f, target.toFloat(), 500f)
    }

    /** Where a drag from [grab] (a share of the line) seeks, once begun and moved by [moves] lines. */
    private fun dragged(grab: Float, vararg moves: Float): Float {
        touch {
            down(Offset(lineStart + line * grab, centerY))
            moveBy(Offset(-20.dp.toPx(), 0f))
        }
        // In small steps, as a finger's.
        moves.forEach { move -> repeat(10) { touch { moveBy(Offset(line * move / 10, 0f)) } } }
        touch { up() }
        val target = (playback.calls.single() as FakePlaybackController.SeekTo).positionMs
        return target.toFloat() / LENGTH
    }

    @Test
    fun `back and then forward, the dot keeps the finger's speed past the line's end`() {
        assertEquals(0.75f, dragged(grab = 0.9f, -0.25f, 0.5f), 0.005f)
    }

    @Test
    fun `at an end the dot waits, and turning around moves it at once`() {
        assertEquals(0.25f, dragged(grab = 0.9f, -0.7f, 0.25f), 0.005f)
    }

    @Test
    fun `a drag that only just starts seeks nowhere`() {
        touch {
            down(Offset(width * 0.1f, centerY))
            moveBy(Offset(20.dp.toPx(), 0f))
            up()
        }
        assertEquals(emptyList<Any>(), playback.calls)
    }

    @Test
    fun `a tap seeks to its spot`() {
        touch { click(Offset(lineStart + line / 4, centerY)) }

        val target = (playback.calls.single() as FakePlaybackController.SeekTo).positionMs
        assertEquals(50_000f, target.toFloat(), 500f)
    }

    @Test
    fun `the dot is larger while dragged`() {
        assertDot(10.dp)

        touch {
            down(center)
            moveBy(Offset(40.dp.toPx(), 0f))
            moveBy(Offset(10.dp.toPx(), 0f))
        }
        assertDot(16.dp)

        touch { up() }
        assertDot(10.dp)
    }

    private companion object {
        const val OLD = 100_000L
        const val LENGTH = 200_000L
    }
}
