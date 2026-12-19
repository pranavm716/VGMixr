package io.github.pranavm716.vgmixr.ui.player

import android.app.Application
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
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

    private companion object {
        const val OLD = 100_000L
        const val LENGTH = 200_000L
    }
}
