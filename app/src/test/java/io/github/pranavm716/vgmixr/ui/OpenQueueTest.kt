package io.github.pranavm716.vgmixr.ui

import android.app.Application
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.ui.theme.VGMixrTheme
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The mini player opens the queue straight over the tabs, without now playing under it. */
// A plain Application, so the Hilt app's catalog import doesn't run.
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class OpenQueueTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var openQueue: () -> Unit
    private lateinit var closeQueue: () -> Unit
    private val nowPlayingOpen = mutableStateOf(false)
    private val nothingLoaded = mutableStateOf(false)

    @Before
    fun setUp() {
        compose.setContent {
            VGMixrTheme {
                VGMixrApp(
                    miniPlayer = { _, _, open -> openQueue = open },
                    queue = { close ->
                        closeQueue = close
                        Text("The queue")
                    },
                    nowPlayingOpen = nowPlayingOpen,
                    nothingLoaded = nothingLoaded.value
                )
            }
        }
        compose.runOnUiThread { openQueue() }
        compose.waitForIdle()
    }

    @Test
    fun `the mini player opens the queue without now playing`() {
        compose.onNodeWithText("The queue").assertIsDisplayed()
        assertFalse(nowPlayingOpen.value)
    }

    @Test
    fun `closing it returns to the tabs`() {
        compose.runOnUiThread { closeQueue() }

        compose.onNodeWithText("The queue").assertDoesNotExist()
        assertFalse(nowPlayingOpen.value)
    }

    @Test
    fun `it closes when nothing is loaded any more`() {
        compose.runOnUiThread { nothingLoaded.value = true }

        compose.onNodeWithText("The queue").assertDoesNotExist()
    }
}
