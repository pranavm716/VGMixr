package io.github.pranavm716.vgmixr.data.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrefsLengthCapSettingTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test
    fun `the cap starts off, at 3 minutes`() {
        assertEquals(LengthCap(on = false, seconds = 180), PrefsLengthCapSetting(context).cap.value)
    }

    @Test
    fun `the cap outlives its reader, as across launches, also its length while off`() {
        val setting = PrefsLengthCapSetting(context)
        setting.set(LengthCap(on = true, seconds = 270))
        assertEquals(LengthCap(on = true, seconds = 270), setting.cap.value)
        assertEquals(LengthCap(on = true, seconds = 270), PrefsLengthCapSetting(context).cap.value)

        setting.set(LengthCap(on = false, seconds = 270))
        assertEquals(LengthCap(on = false, seconds = 270), PrefsLengthCapSetting(context).cap.value)
    }

    @Test
    fun `a stored length the app doesn't offer reads as the default`() {
        PrefsLengthCapSetting(context).set(LengthCap(on = true, seconds = 77))
        assertEquals(LengthCap(on = true, seconds = 180), PrefsLengthCapSetting(context).cap.value)
    }
}
