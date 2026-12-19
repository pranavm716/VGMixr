package io.github.pranavm716.vgmixr.playback

import android.content.Context
import androidx.media3.session.CommandButton
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.R
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MediaButtonsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `shuffle sits at the far left and the length cap at the far right`() {
        val (shuffle, cap) = mediaButtons(context, shuffle = false, capOn = false)

        assertEquals(CommandButton.SLOT_BACK_SECONDARY, shuffle.slots[0])
        assertEquals(TOGGLE_SHUFFLE, shuffle.sessionCommand?.customAction)
        assertEquals(CommandButton.SLOT_FORWARD_SECONDARY, cap.slots[0])
        assertEquals(TOGGLE_CAP, cap.sessionCommand?.customAction)
    }

    @Test
    fun `both fall back to custom actions, which Android's own media controls show`() {
        // Media3 hands the platform session only buttons that can go in the overflow slot.
        mediaButtons(context, shuffle = false, capOn = false).forEach {
            assertEquals(true, it.slots.contains(CommandButton.SLOT_OVERFLOW))
        }
    }

    @Test
    fun `each button shows its state`() {
        val (shuffleOff, capOff) = mediaButtons(context, shuffle = false, capOn = false)
        val (shuffleOn, capOn) = mediaButtons(context, shuffle = true, capOn = true)

        assertEquals(CommandButton.ICON_SHUFFLE_OFF, shuffleOff.icon)
        assertEquals(CommandButton.ICON_SHUFFLE_ON, shuffleOn.icon)
        assertEquals(R.drawable.ic_timer_off, capOff.iconResId)
        assertEquals(R.drawable.ic_timer, capOn.iconResId)
        assertEquals("Shuffle on", shuffleOn.displayName)
        assertEquals("Length cap off", capOff.displayName)
        assertEquals("Length cap on", capOn.displayName)
    }
}
