package io.github.pranavm716.vgmixr.data.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.domain.playback.QueueContext
import io.github.pranavm716.vgmixr.domain.playback.QueueEntry
import io.github.pranavm716.vgmixr.domain.playback.SavedQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrefsQueueStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val queue = SavedQueue(
        listOf(
            QueueEntry("rse-route-101", QueueContext.Family("rse"), listIndex = 3),
            QueueEntry("dppt-jubilife-city", QueueContext.Playlist(2), listIndex = 0),
            QueueEntry("yt:abc", QueueContext.Queue),
            QueueEntry("yt:def", QueueContext.Remixes, listIndex = 5),
            QueueEntry("bw-castelia-city", QueueContext.Games, listIndex = 1),
            QueueEntry("gsc-route-30", QueueContext.Playlists, listIndex = 2)
        ),
        current = 2,
        positionMs = 61_500,
        durationMs = 184_000
    )

    @Test
    fun `nothing is saved at first`() {
        assertNull(PrefsQueueStore(context).load())
    }

    @Test
    fun `the saved queue outlives its reader, as across a kill`() {
        PrefsQueueStore(context).save(queue)

        assertEquals(queue, PrefsQueueStore(context).load())
    }

    @Test
    fun `saving an empty queue clears it`() {
        PrefsQueueStore(context).save(queue)

        PrefsQueueStore(context).save(SavedQueue(emptyList(), current = -1, positionMs = 0))

        assertNull(PrefsQueueStore(context).load())
    }

    @Test
    fun `an unknown context loads as added to the queue`() {
        prefs().edit().putString(
            "queue",
            """{"entries":[{"track":"a","context":"someday:1","listIndex":0}],"current":0,""" +
                """"positionMs":0}"""
        ).commit()

        assertEquals(
            SavedQueue(listOf(QueueEntry("a", QueueContext.Queue, listIndex = 0)), 0, 0),
            PrefsQueueStore(context).load()
        )
    }

    @Test
    fun `a corrupt save loads as nothing`() {
        prefs().edit().putString("queue", "{not json").commit()

        assertNull(PrefsQueueStore(context).load())
    }

    private fun prefs() = context.getSharedPreferences("playback", Context.MODE_PRIVATE)
}
