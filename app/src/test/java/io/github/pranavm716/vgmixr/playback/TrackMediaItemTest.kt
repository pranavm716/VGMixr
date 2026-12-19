package io.github.pranavm716.vgmixr.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.domain.catalog.CatalogTrack
import io.github.pranavm716.vgmixr.domain.model.Source
import io.github.pranavm716.vgmixr.domain.playback.QueueContext
import io.github.pranavm716.vgmixr.domain.playback.QueueEntry
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TrackMediaItemTest {
    private fun track(sources: List<Source>) = CatalogTrack(
        id = "sv-across-the-skies-of-paldea",
        familyId = "sv",
        games = emptyList(),
        title = "Across the Skies of Paldea",
        order = 1,
        sources = sources
    )

    private val slice = Source.Stream("VzG7oP2oSUQ", 133_000, 209_000)
    private val whole = Source.Stream("7a_BW6_q8P0", 0, null)

    @Test
    fun `an item plays its track's first stream, clipped to its slice`() {
        val item = trackMediaItem(track(listOf(slice, whole)), familyName = "Scarlet / Violet")

        assertEquals("sv-across-the-skies-of-paldea", item.mediaId)
        assertEquals("vgmixr://stream/VzG7oP2oSUQ", item.localConfiguration?.uri.toString())
        assertEquals(133_000, item.clippingConfiguration.startPositionMs)
        assertEquals(209_000, item.clippingConfiguration.endPositionMs)
        assertEquals(0, item.sourceIndex)
    }

    @Test
    fun `the title and family show in the notification`() {
        val item = trackMediaItem(track(listOf(slice)), familyName = "Scarlet / Violet")

        assertEquals("Across the Skies of Paldea", item.mediaMetadata.title.toString())
        assertEquals("Scarlet / Violet", item.mediaMetadata.artist.toString())
    }

    @Test
    fun `a user track shows its channel in the notification`() {
        val remix = track(listOf(whole)).copy(id = "yt:7a_BW6_q8P0", channel = "GlitchxCity")

        assertEquals("GlitchxCity", trackMediaItem(remix, "Scarlet / Violet").mediaMetadata.artist)
    }

    @Test
    fun `a later source plays unclipped when it has no slice`() {
        val item = trackMediaItem(track(listOf(slice, whole)), "Scarlet / Violet", sourceIndex = 1)

        assertEquals("vgmixr://stream/7a_BW6_q8P0", item.localConfiguration?.uri.toString())
        assertEquals(0, item.clippingConfiguration.startPositionMs)
        assertEquals(C.TIME_END_OF_SOURCE, item.clippingConfiguration.endPositionMs)
        assertEquals(1, item.sourceIndex)
    }

    @Test
    fun `local files are skipped until local playback`() {
        val local = Source.Local("sv/across-the-skies.flac", null)
        val item = trackMediaItem(track(listOf(local, whole)), "Scarlet / Violet")

        assertEquals("vgmixr://stream/7a_BW6_q8P0", item.localConfiguration?.uri.toString())
    }

    @Test
    fun `a track with nothing playable gets an item that fails, so it is skipped`() {
        val item = trackMediaItem(track(emptyList()), "Scarlet / Violet")

        assertEquals(NO_SOURCE_URI, item.localConfiguration?.uri.toString())
    }

    @Test
    fun `a queue entry crosses to the service and back with where it plays from`() {
        listOf(QueueContext.Queue, QueueContext.Family("rse")).forEach { context ->
            val request = queueRequest(QueueEntry("rse-route-101", context))
            val crossed = MediaItem.fromBundle(request.toBundle())

            assertEquals(QueueEntry("rse-route-101", context), crossed.queueEntry())
        }
    }

    @Test
    fun `a list entry crosses to the service and back with its place in the list`() {
        val entry = QueueEntry("rse-route-101", QueueContext.Playlist(3), listIndex = 12)
        val crossed = MediaItem.fromBundle(queueRequest(entry).toBundle())

        assertEquals(entry, crossed.queueEntry())
    }

    @Test
    fun `the playable item keeps its place in the list, also on a later source`() {
        val item = trackMediaItem(
            track(listOf(slice, whole)),
            "Scarlet / Violet",
            1,
            QueueContext.Family("sv"),
            listIndex = 4
        )

        assertEquals(4, item.queueEntry().listIndex)
        assertEquals(null, trackMediaItem(track(listOf(slice)), "S/V").queueEntry().listIndex)
    }

    @Test
    fun `the playable item keeps the queued flag, also on a later source`() {
        val item =
            trackMediaItem(track(listOf(slice, whole)), "Scarlet / Violet", 1, QueueContext.Queue)

        assertEquals(true, item.isQueued)
        assertEquals(false, trackMediaItem(track(listOf(slice)), "Scarlet / Violet").isQueued)
    }

    @Test
    fun `an item knows whether it is the retry of its source`() {
        assertEquals(false, trackMediaItem(track(listOf(slice)), "Scarlet / Violet").retried)
        assertEquals(
            true,
            trackMediaItem(track(listOf(slice)), "Scarlet / Violet", retried = true).retried
        )
    }

    @Test
    fun `the item carries its notification artwork`() {
        val art = Uri.parse("file:///cache/artwork/v1-ff42171c.png")

        val item = trackMediaItem(track(listOf(slice)), "Scarlet / Violet", artworkUri = art)

        assertEquals(art, item.mediaMetadata.artworkUri)
    }

    @Test
    fun `the app's side of the session knows the stream an item plays`() {
        val both = track(listOf(slice, whole))
        listOf(0 to slice, 1 to whole).forEach { (index, stream) ->
            val item = trackMediaItem(both, "Scarlet / Violet", sourceIndex = index)
            val crossed = MediaItem.fromBundle(item.toBundle())

            assertEquals(stream, crossed.stream)
        }
    }

    @Test
    fun `an item with no source, or not built yet, plays no stream`() {
        assertEquals(null, trackMediaItem(track(emptyList()), "Scarlet / Violet").stream)
        assertEquals(null, queueRequest(QueueEntry("rse-a", QueueContext.Queue)).stream)
    }
}
