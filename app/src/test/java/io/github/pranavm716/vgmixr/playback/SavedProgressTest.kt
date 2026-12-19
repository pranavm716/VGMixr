package io.github.pranavm716.vgmixr.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.domain.catalog.CatalogTrack
import io.github.pranavm716.vgmixr.domain.model.Source
import io.github.pranavm716.vgmixr.domain.playback.PlaybackProgress
import io.github.pranavm716.vgmixr.domain.playback.SavedQueue
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The seek bar of a track restored after a restart, which the player loads only on play. */
@RunWith(AndroidJUnit4::class)
class SavedProgressTest {
    private val item = trackMediaItem(
        CatalogTrack(
            id = "rse-route-101",
            familyId = "rse",
            games = emptyList(),
            title = "Route 101",
            order = 1,
            sources = listOf(Source.Stream("abc", 1_000, 90_000))
        ),
        familyName = "RSE"
    )

    private fun player(
        current: MediaItem,
        durationMs: Long,
        state: Int = Player.STATE_READY
    ): Player = mockk {
        every { mediaItemCount } returns 1
        every { currentMediaItemIndex } returns 0
        every { currentMediaItem } returns current
        every { getMediaItemAt(0) } returns current
        every { playbackState } returns state
        every { currentPosition } returns 42_000
        every { duration } returns durationMs
    }

    @Test
    fun `a loaded track's length is the player's, whatever was saved`() {
        val player = player(item.withKnownDuration(80_000), durationMs = 89_000)

        assertEquals(PlaybackProgress(42_000, 89_000), player.progress())
        assertEquals(SavedQueue(listOf(item.queueEntry()), 0, 42_000, 89_000), player.savedQueue())
    }

    @Test
    fun `a restored track shows its saved length until it loads, and keeps it when saved again`() {
        val player = player(item.withKnownDuration(89_000), C.TIME_UNSET, Player.STATE_IDLE)

        assertEquals(PlaybackProgress(42_000, 89_000), player.progress())
        assertEquals(89_000L, player.savedQueue().durationMs)
    }

    @Test
    fun `a track never loaded has no length`() {
        val player = player(item.withKnownDuration(null), C.TIME_UNSET, Player.STATE_IDLE)

        assertEquals(PlaybackProgress(42_000, null), player.progress())
        assertEquals(null, player.savedQueue().durationMs)
    }

    @Test
    fun `it can be seeked before it loads, when the player takes only seeks to an item`() {
        val player = player(item, C.TIME_UNSET, Player.STATE_IDLE)
        every { player.seekTo(any<Int>(), any()) } just Runs

        player.seekWithinTrack(30_000)

        verify { player.seekTo(0, 30_000) }
    }

    @Test
    fun `a queue that ended saves its last track from the start`() {
        val saved = player(item, durationMs = 89_000, Player.STATE_ENDED).savedQueue()

        assertEquals(0, saved.positionMs)
        assertEquals(89_000L, saved.durationMs)
    }

    @Test
    fun `the known length leaves the rest of the item alone`() {
        val known = item.withKnownDuration(89_000)

        assertEquals(item.queueEntry(), known.queueEntry())
        assertEquals(item.stream, known.stream)
        assertEquals(item.localConfiguration, known.localConfiguration)
        assertEquals(item.mediaMetadata.title, known.mediaMetadata.title)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `the seek bar updates every 250 ms, and at once when the track changes`() = runTest {
        val track = MutableStateFlow<String?>(null)
        val read = mutableListOf<PlaybackProgress>()
        backgroundScope.launch {
            progressTicks(track) { PlaybackProgress(testScheduler.currentTime, null) }
                .collect { read += it }
        }
        runCurrent()
        advanceTimeBy(100)
        // The queue is restored just after the app connects.
        track.value = "rse-route-101"
        runCurrent()
        advanceTimeBy(251)

        assertEquals(listOf(0L, 100L, 350L), read.map { it.positionMs })
    }
}
