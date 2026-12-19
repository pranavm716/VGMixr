package io.github.pranavm716.vgmixr.domain.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SavedQueueTest {
    private val rse = QueueContext.Family("rse")
    private val entries = listOf(
        QueueEntry("a", rse, listIndex = 0),
        QueueEntry("q", QueueContext.Queue),
        QueueEntry("b", rse, listIndex = 1)
    )

    @Test
    fun `a saved queue restores as it was`() {
        val saved = SavedQueue(entries, current = 1, positionMs = 42_000)

        assertEquals(saved, saved.restorable())
    }

    @Test
    fun `an empty queue restores nothing`() {
        assertNull(SavedQueue(emptyList(), current = -1, positionMs = 0).restorable())
    }

    @Test
    fun `a current entry out of range restores the nearest one from its start`() {
        assertEquals(
            SavedQueue(entries, current = 2, positionMs = 0),
            SavedQueue(entries, current = 7, positionMs = 42_000).restorable()
        )
        assertEquals(
            SavedQueue(entries, current = 0, positionMs = 0),
            SavedQueue(entries, current = -1, positionMs = 42_000).restorable()
        )
    }

    @Test
    fun `the saved length belongs to the saved track only`() {
        val saved = SavedQueue(entries, current = 1, positionMs = 42_000, durationMs = 90_000)

        assertEquals(90_000L, saved.restorable()?.durationMs)
        assertNull(saved.copy(current = 7).restorable()?.durationMs)
    }

    @Test
    fun `a negative position restores from the start`() {
        assertEquals(
            SavedQueue(entries, current = 1, positionMs = 0),
            SavedQueue(entries, current = 1, positionMs = -5).restorable()
        )
    }
}
