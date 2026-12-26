package io.github.pranavm716.vgmixr.ui.player

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.ui.theme.VGMixrTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A long press anywhere on the mini player but play/pause opens the queue. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class MiniPlayerLongPressTest {
    @get:Rule
    val compose = createComposeRule()

    private val events = mutableListOf<String>()

    @Before
    fun setUp() {
        compose.setContent {
            VGMixrTheme {
                Box(Modifier.testTag("mini")) {
                    MiniPlayer(
                        MiniPlayerUiState.Visible(
                            track = MiniTrackUi("rse-a", "rse", "Route 101", emptyList()),
                            previous = null,
                            next = null,
                            isPlaying = true,
                            isLoading = false
                        ),
                        progress = { 0f },
                        onPlayPause = { events += "play/pause" },
                        onNext = {},
                        onPrevious = {},
                        onOpen = { events += "now playing" },
                        onOpenQueue = { events += "queue" },
                        onLift = { events += "lift" },
                        onLiftStopped = { events += "lift stopped" }
                    )
                }
            }
        }
    }

    private fun touch(gesture: TouchInjectionScope.() -> Unit) {
        compose.onNodeWithTag("mini").performTouchInput(gesture)
        compose.waitForIdle()
    }

    @Test
    fun `a long press opens the queue`() {
        touch { longClick() }

        assertEquals(listOf("queue"), events)
    }

    @Test
    fun `a tap still opens now playing`() {
        touch { click() }

        assertEquals(listOf("now playing"), events)
    }

    @Test
    fun `a long press on play or pause doesn't open the queue`() {
        touch { longClick(Offset(right - 28.dp.toPx(), centerY)) }

        assertEquals(emptyList<String>(), events - "play/pause")
    }

    @Test
    fun `a finger that moves up after the long press doesn't lift now playing`() {
        touch {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 100)
            repeat(10) { moveBy(Offset(0f, -20f)) }
            up()
        }

        assertEquals(listOf("queue"), events)
    }

    @Test
    fun `a swipe up still lifts now playing`() {
        touch {
            down(center)
            repeat(10) { moveBy(Offset(0f, -20f)) }
            up()
        }

        assertEquals(setOf("lift", "lift stopped"), events.toSet())
    }
}
