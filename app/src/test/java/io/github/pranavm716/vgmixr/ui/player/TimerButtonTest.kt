package io.github.pranavm716.vgmixr.ui.player

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.domain.catalog.Catalog
import io.github.pranavm716.vgmixr.domain.catalog.CatalogTrack
import io.github.pranavm716.vgmixr.domain.catalog.Family
import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import io.github.pranavm716.vgmixr.domain.playback.PlaybackState
import io.github.pranavm716.vgmixr.domain.playback.SleepTimers
import io.github.pranavm716.vgmixr.testing.FakeCatalogRepository
import io.github.pranavm716.vgmixr.testing.FakeLengthCapSetting
import io.github.pranavm716.vgmixr.testing.FakePlaybackController
import io.github.pranavm716.vgmixr.testing.FakePlaylistRepository
import io.github.pranavm716.vgmixr.ui.theme.VGMixrTheme
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The timer button and the play button's timer gestures on now playing, inside the sheet, whose own
 * drag closes it.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xhdpi")
class TimerButtonTest {
    @get:Rule
    val compose = createComposeRule()

    private val cap = FakeLengthCapSetting(LengthCap(on = false, seconds = 180))

    // Stands still, so a running timer's time left doesn't change.
    private val timers = SleepTimers(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
    private val haptics = mutableListOf<HapticFeedbackType>()
    private val playback = FakePlaybackController()
    private val dial = TimerDialState()
    private val sheet = NowPlayingSheetState(CoroutineScope(Dispatchers.Unconfined)) {}

    @Before
    fun setUp() {
        val track = CatalogTrack("a", "rse", emptyList(), "Route 101", 0, emptyList())
        playback.state.value = PlaybackState(trackId = "a", isPlaying = true)
        val viewModel = NowPlayingViewModel(
            FakeCatalogRepository(
                Catalog(emptyList(), listOf(Family("rse", "RSE", "RSE")), listOf(track))
            ),
            playback,
            FakePlaylistRepository(),
            lengthCap = cap,
            sleepTimers = timers
        )
        sheet.collapsedBounds = Rect(0f, 1400f, 720f, 1500f)
        sheet.dragBy(-1400f)
        compose.setContent {
            VGMixrTheme {
                CompositionLocalProvider(
                    LocalHapticFeedback provides object : HapticFeedback {
                        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                            haptics += hapticFeedbackType
                        }
                    }
                ) {
                    NowPlayingSheet(sheet, collapsed = {
                    }, header = { NowPlayingHeader({}, viewModel) }) {
                        NowPlayingScreen({}, {}, {}, {}, viewModel, dial)
                    }
                }
            }
        }
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        compose.onNodeWithContentDescription("Pause").performTouchInput(block)
        compose.waitForIdle()
    }

    private val toggles get() = playback.calls.count {
        it == FakePlaybackController.TogglePlayPause
    }

    private fun TouchInjectionScope.by(dx: Int, dy: Int) =
        moveBy(Offset(dx.dp.toPx(), dy.dp.toPx()))

    @Test
    fun `a tap on the timer button turns the cap on`() {
        compose.onNodeWithContentDescription("Timer", substring = true).performClick()
        assertEquals(LengthCap(on = true, seconds = 180), cap.cap.value)
        assertEquals(0, toggles)
    }

    @Test
    fun `a tap on the play button only plays or pauses, also with a slight tremble`() {
        touch {
            down(center)
            by(3, 4)
            up()
        }
        assertEquals(1, toggles)
        assertEquals(LengthCap(on = false, seconds = 180), cap.cap.value)
    }

    @Test
    fun `what is between the art and the bottom row hides while a dial shows, and not on a tap`() {
        touch { down(center) }
        assertEquals(0f, dial.cover)
        touch { by(-40, 0) }
        assertEquals(1f, dial.cover)
        touch { up() }
        assertEquals(0f, dial.cover)

        touch {
            down(center)
            up()
        }
        assertEquals(0f, dial.cover)
    }

    @Test
    fun `the sleep timer's bubble is on the screen, right of its dial`() {
        touch {
            down(center)
            by(0, -40)
        }
        val caption = compose.onNodeWithText("Sleep timer", useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
        assertTrue("it starts at ${caption.left}", caption.left > 180.dp - 60.dp)
        assertTrue("it ends at ${caption.right}", caption.right < 360.dp)
        touch { up() }
    }

    @Test
    fun `a drag down without a sleep timer does nothing, and leaves the sheet open`() {
        touch {
            down(center)
            by(0, 60)
            up()
        }
        assertEquals(1f, sheet.expansion)
        assertEquals(0, toggles)
        assertEquals(null, timers.progress())
    }

    @Test
    fun `dragging left shortens the cap, shown on the dial`() {
        touch {
            down(center)
            by(-8, 0)
            by(-15, 0)
        }
        compose.onNodeWithText("Length cap").assertExists()
        compose.onNodeWithText("2:45").assertExists()

        touch { up() }
        // Only a tap turns it on.
        assertEquals(LengthCap(on = false, seconds = 165), cap.cap.value)
        assertEquals(0, toggles)
        compose.onNodeWithText("Length cap").assertDoesNotExist()
    }

    @Test
    fun `at its shortest and longest the cap's dial fits beside the button`() {
        val button = compose.onNodeWithContentDescription("Pause")
            .getUnclippedBoundsInRoot()
        val center = (button.left + button.right).value / 2
        for (seconds in listOf(60, 300)) {
            capTicks(LengthCap(on = true, seconds = seconds)).forEach {
                assertTrue("${it.at} from $center", center + it.at in 16f..344f)
            }
        }
    }

    @Test
    fun `the bubble follows the finger between two lengths`() {
        // Unmerged: the sheet merges its texts into one node, which never moves.
        fun left() = compose.onNodeWithText("2:45", useUnmergedTree = true)
            .getUnclippedBoundsInRoot().left.value

        touch {
            down(center)
            by(-8, 0)
            by(-12, 0)
        }
        val before = left()
        touch { by(-3, 0) }
        assertEquals(-3f, left() - before, 0.6f)
        touch { up() }
    }

    @Test
    fun `dragging up sets the sleep timer, then extends it`() {
        touch {
            down(center)
            by(0, -36)
            by(0, -20)
        }
        compose.onNodeWithText("Sleep timer").assertExists()
        compose.onNodeWithText("10 min").assertExists()
        touch { up() }
        assertEquals(10 * 60_000L, timers.progress()?.leftMs)

        touch {
            down(center)
            by(0, -36)
        }
        compose.onNodeWithText("Sleep timer (+5 min)").assertExists()
        compose.onNodeWithText("15:00").assertExists()
        touch { up() }
        assertEquals(15 * 60_000L, timers.progress()?.leftMs)
    }

    @Test
    fun `the time left shows under the play button while a sleep timer runs, moving nothing`() {
        fun shown(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)
        fun button() = compose.onNodeWithContentDescription("Pause")
            .getUnclippedBoundsInRoot()
        val before = button()

        timers.start(124)
        val label = shown("124m").getUnclippedBoundsInRoot()
        assertEquals(before, button())
        assertEquals((before.left + before.right).value, (label.left + label.right).value, 1f)
        assertTrue(label.top > before.bottom)

        timers.start(1)
        shown("60s").assertExists()

        timers.clear()
        shown("60s").assertDoesNotExist()
    }

    @Test
    fun `holding still vibrates and opens the dial, and letting go changes nothing`() {
        touch {
            down(center)
            advanceEventTime(500)
            by(0, 0)
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithText("Length cap").assertExists()
        // The length it has, also while it is off.
        compose.onNodeWithText("3:00").assertExists()
        compose.onNodeWithText("Off").assertDoesNotExist()

        touch { up() }
        assertEquals(LengthCap(on = false, seconds = 180), cap.cap.value)
        assertEquals(0, toggles)
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics)
    }

    @Test
    fun `after a hold a drag across the open dial does nothing`() {
        touch {
            down(center)
            advanceEventTime(500)
            by(0, 0)
            by(0, -60)
        }
        compose.onNodeWithText("Length cap").assertExists()
        compose.onNodeWithText("Sleep timer").assertDoesNotExist()

        touch { up() }
        assertEquals(null, timers.progress())
        assertEquals(LengthCap(on = false, seconds = 180), cap.cap.value)
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics)
    }

    @Test
    fun `each new value vibrates, and coming back to the start differently, changing nothing`() {
        touch {
            down(center)
            by(40, 0)
            by(-38, 0)
            by(-1, 0)
            up()
        }
        assertEquals(
            listOf(HapticFeedbackType.SegmentTick, HapticFeedbackType.LongPress),
            haptics
        )
        assertEquals(LengthCap(on = false, seconds = 180), cap.cap.value)
    }

    @Test
    fun `a drag the system takes over changes nothing`() {
        touch {
            down(center)
            by(0, -60)
            cancel()
        }
        assertEquals(null, timers.progress())
        compose.onNodeWithText("Sleep timer").assertDoesNotExist()
    }
}
