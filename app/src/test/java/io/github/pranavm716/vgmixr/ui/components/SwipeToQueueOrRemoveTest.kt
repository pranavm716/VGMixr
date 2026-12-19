package io.github.pranavm716.vgmixr.ui.components

import android.app.Application
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.ui.theme.VGMixrTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A "Next from" row leaves its place either way: right to the queue, left out of it. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class SwipeToQueueOrRemoveTest {
    @get:Rule
    val compose = createComposeRule()

    private val actions = mutableListOf<String>()

    private val row get() = compose.onNodeWithText("Route 101")

    @Before
    fun setUp() {
        compose.setContent {
            VGMixrTheme {
                SwipeToQueueOrRemove(
                    onQueue = { actions += "queue" },
                    onRemove = { actions += "remove" }
                ) {
                    Text("Route 101", Modifier.fillMaxWidth().height(64.dp))
                }
            }
        }
    }

    @Test
    fun `swipes queue and remove`() {
        row.performTouchInput { swipeRight() }
        compose.waitForIdle()
        row.performTouchInput { swipeLeft() }
        compose.waitForIdle()

        assertEquals(listOf("queue", "remove"), actions)
    }

    @Test
    fun `a right swipe follows the finger past the threshold, as the row slides off`() {
        row.performTouchInput {
            down(centerLeft)
            repeat(10) { moveBy(Offset(20.dp.toPx(), 0f)) }
        }
        compose.waitForIdle()

        // A row that springs back stops at 72 dp.
        val left = row.getUnclippedBoundsInRoot().left
        assertTrue("left was $left", left > 80.dp)
    }
}
