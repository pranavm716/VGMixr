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

/** The timer button on now playing, inside the sheet, whose own drag closes it. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class, qualifiers = "w360dp-h780dp-xhdpi")
class TimerButtonTest {
    @get:Rule
    val compose = createComposeRule()

    private val cap = FakeLengthCapSetting(LengthCap(on = false, seconds = 180))

    // Stands still, so a running timer's time left doesn't change.
    private val timers = SleepTimers(Clock.fixed(Instant.EPOCH, ZoneOffset.UTC))
    private val haptics = mutableListOf<HapticFeedbackType>()
    private val sheet = NowPlayingSheetState(CoroutineScope(Dispatchers.Unconfined)) {}

    @Before
    fun setUp() {
        val track = CatalogTrack("a", "rse", emptyList(), "Route 101", 0, emptyList())
        val playback = FakePlaybackController()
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
                    NowPlayingSheet(sheet, collapsed = {}, header = {}) {
                        NowPlayingScreen({}, {}, {}, {}, viewModel)
                    }
                }
            }
        }
    }

    private fun touch(block: TouchInjectionScope.() -> Unit) {
        compose.onNodeWithContentDescription("Timer", substring = true).performTouchInput(block)
        compose.waitForIdle()
    }

    private fun TouchInjectionScope.by(dx: Int, dy: Int) =
        moveBy(Offset(dx.dp.toPx(), dy.dp.toPx()))

    @Test
    fun `a tap turns the cap on`() {
        touch {
            down(center)
            up()
        }
        assertEquals(LengthCap(on = true, seconds = 180), cap.cap.value)
    }

    @Test
    fun `dragging down shortens the cap, shown on the dial, and leaves the sheet open`() {
        touch {
            down(center)
            by(0, 8)
            by(0, 15)
        }
        compose.onNodeWithText("Length cap").assertExists()
        compose.onNodeWithText("2:45").assertExists()

        touch { up() }
        // Only a tap turns it on.
        assertEquals(LengthCap(on = false, seconds = 165), cap.cap.value)
        assertEquals(1f, sheet.expansion)
        compose.onNodeWithText("Length cap").assertDoesNotExist()
    }

    @Test
    fun `at its longest the cap's dial fits below the button`() {
        val button = compose.onNodeWithContentDescription("Timer", substring = true)
            .getUnclippedBoundsInRoot()
        val shortest = capTicks(LengthCap(on = true, seconds = 300)).maxOf { it.at }
        val bottom = (button.top + button.bottom).value / 2 + shortest
        assertTrue("the dial ends at $bottom of 780 dp", bottom <= 780 - 8)
    }

    @Test
    fun `the bubble follows the finger between two lengths`() {
        // Unmerged: the sheet merges its texts into one node, which never moves.
        fun top() = compose.onNodeWithText("2:45", useUnmergedTree = true)
            .getUnclippedBoundsInRoot().top.value

        touch {
            down(center)
            by(0, 8)
            by(0, 12)
        }
        val before = top()
        touch { by(0, 3) }
        assertEquals(3f, top() - before, 0.6f)
        touch { up() }
    }

    @Test
    fun `dragging left sets the sleep timer, then extends it`() {
        touch {
            down(center)
            by(-24, 0)
            by(-20, 0)
        }
        compose.onNodeWithText("Sleep timer").assertExists()
        compose.onNodeWithText("10 min").assertExists()
        touch { up() }
        assertEquals(10 * 60_000L, timers.progress()?.leftMs)

        touch {
            down(center)
            by(-24, 0)
        }
        compose.onNodeWithText("Sleep timer (+5 min)").assertExists()
        compose.onNodeWithText("15:00").assertExists()
        touch { up() }
        assertEquals(15 * 60_000L, timers.progress()?.leftMs)
    }

    @Test
    fun `the time left shows under the button while a sleep timer runs, moving nothing`() {
        fun shown(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)
        fun button() = compose.onNodeWithContentDescription("Timer", substring = true)
            .getUnclippedBoundsInRoot()
        val before = button()

        timers.start(124)
        val label = shown("124m").getUnclippedBoundsInRoot()
        assertEquals(before, button())
        assertEquals((before.left + before.right).value, (label.left + label.right).value, 1f)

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
        assertEquals(listOf(HapticFeedbackType.LongPress), haptics)
    }

    @Test
    fun `after a hold a drag across the open dial does nothing`() {
        touch {
            down(center)
            advanceEventTime(500)
            by(0, 0)
            by(-60, 0)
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
            by(0, -40)
            by(0, 38)
            by(0, 1)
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
            by(-60, 0)
            cancel()
        }
        assertEquals(null, timers.progress())
        compose.onNodeWithText("Sleep timer").assertDoesNotExist()
    }
}
