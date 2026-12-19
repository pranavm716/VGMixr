package io.github.pranavm716.vgmixr.domain.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class LengthCapTest {
    private val cap = LengthCap(on = true, seconds = 180)

    @Test
    fun `the lengths run from 1 to 7 minutes, every 30 seconds`() {
        assertEquals(13, LengthCap.LENGTHS.size)
        assertEquals(listOf(60, 90, 120), LengthCap.LENGTHS.take(3))
        assertEquals(420, LengthCap.LENGTHS.last())
    }

    @Test
    fun `it starts off, at 3 minutes`() {
        assertEquals(LengthCap(on = false, seconds = 180), LengthCap())
    }

    @Test
    fun `a longer track ends at the cap`() {
        assertEquals(180_000L, cap.endMs(fromMs = 0, durationMs = 300_000))
    }

    @Test
    fun `a track ending within 30 s of the cap plays out`() {
        assertEquals(null, cap.endMs(0, 120_000))
        assertEquals(null, cap.endMs(0, 210_000))
        assertEquals(180_000L, cap.endMs(0, 210_001))
    }

    @Test
    fun `playing on from the cap or past it, the track plays out`() {
        assertEquals(180_000L, cap.endMs(179_999, 300_000))
        assertEquals(null, cap.endMs(180_000, 300_000))
        assertEquals(null, cap.endMs(240_000, 300_000))
    }

    @Test
    fun `nothing is capped with the cap off or the length unknown`() {
        assertEquals(null, cap.copy(on = false).endMs(0, 300_000))
        assertEquals(null, cap.endMs(0, null))
    }

    @Test
    fun `the seek bar's mark is where a capped track fades`() {
        assertEquals(0.6f, cap.markAt(300_000))
        assertEquals(null, cap.markAt(190_000))
        assertEquals(null, cap.copy(on = false).markAt(300_000))
        assertEquals(null, cap.markAt(null))
    }

    @Test
    fun `steps make it longer or shorter, within the lengths`() {
        assertEquals(210, cap.stepped(1))
        assertEquals(120, cap.stepped(-2))
        assertEquals(420, cap.stepped(50))
        assertEquals(60, cap.stepped(-50))
    }

    @Test
    fun `the fade goes evenly from full to silent over its last 4 s`() {
        assertEquals(1f, fadeVolume(10_000))
        assertEquals(1f, fadeVolume(4_000))
        assertEquals(0.5f, fadeVolume(2_000))
        assertEquals(0f, fadeVolume(0))
        assertEquals(0f, fadeVolume(-50))
    }
}
