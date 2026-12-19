package io.github.pranavm716.vgmixr.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.domain.playback.PlayQueue
import io.github.pranavm716.vgmixr.domain.playback.QueueContext
import io.github.pranavm716.vgmixr.domain.playback.QueueEntry
import kotlin.random.Random
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The queue's edits on a real player, whose items must end up as the domain's queue says. */
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class PlayerQueueTest {
    private val player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext<Context>())
        .build()

    @After
    fun release() = player.release()

    private val queue = PlayQueue(
        listOf(5, 2, 0, 3).map { QueueEntry("t$it", QueueContext.Remixes, listIndex = it) } +
            QueueEntry("q", QueueContext.Queue) +
            listOf(4, 1).map { QueueEntry("t$it", QueueContext.Remixes, listIndex = it) },
        current = 3
    )

    @Test
    fun `shuffle off and on rearrange the player as the queue, and leave the playing track`() {
        // With a URI, as the service builds them; nothing loads, since the player isn't prepared.
        val items = queue.entries.map {
            queueRequest(it).buildUpon().setUri(STREAM_URI_PREFIX + it.trackId).build()
        }
        player.setMediaItems(items, queue.current, 1_234)
        shadowOf(player.applicationLooper).idle()
        val transitions = mutableListOf<MediaItem?>()
        player.addListener(
            object : Player.Listener {
                override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                    transitions += mediaItem
                }
            }
        )
        val playing = player.currentMediaItem

        val off = queue.applying(queue.unshuffle())
        player.apply(queue.unshuffle())
        assertEquals(off, player.queue())
        assertEquals(
            listOf("t0", "t1", "t2", "t3", "q", "t4", "t5"),
            off.entries.map {
                it.trackId
            }
        )

        val on = off.applying(off.shuffle(Random(1)))
        player.apply(off.shuffle(Random(1)))
        assertEquals(on, player.queue())

        shadowOf(player.applicationLooper).idle()
        assertSame(playing, player.currentMediaItem)
        assertEquals(1_234, player.currentPosition)
        assertEquals(emptyList<MediaItem?>(), transitions)
    }
}
