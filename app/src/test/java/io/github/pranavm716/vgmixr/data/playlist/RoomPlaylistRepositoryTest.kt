package io.github.pranavm716.vgmixr.data.playlist

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.cash.turbine.test
import io.github.pranavm716.vgmixr.data.db.FAVORITES_PLAYLIST_ID
import io.github.pranavm716.vgmixr.data.db.PlaylistEntity
import io.github.pranavm716.vgmixr.data.db.PlaylistEntryEntity
import io.github.pranavm716.vgmixr.data.db.UserTrackEntity
import io.github.pranavm716.vgmixr.data.db.inMemoryDatabase
import io.github.pranavm716.vgmixr.data.history.RoomPlayHistory
import io.github.pranavm716.vgmixr.domain.playlist.Playlist
import io.github.pranavm716.vgmixr.domain.playlist.PlaylistSummary
import io.github.pranavm716.vgmixr.domain.sort.SortDirection
import io.github.pranavm716.vgmixr.domain.sort.SortKey
import io.github.pranavm716.vgmixr.domain.sort.SortKeys
import io.github.pranavm716.vgmixr.domain.sort.SortSetting
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoomPlaylistRepositoryTest {
    private val dispatcher = StandardTestDispatcher()
    private val db = inMemoryDatabase(dispatcher)
    private val dao = db.userDataDao()
    private val clock = MutableClock(Instant.ofEpochMilli(1_000))
    private val repository = RoomPlaylistRepository(dao, clock)

    @After
    fun closeDb() = db.close()

    private val emptyFavorites = PlaylistSummary(FAVORITES_PLAYLIST_ID, "Favorites", 0, true)

    @Test
    fun `a new database has Favorites with no tracks`() = runTest(dispatcher) {
        repository.playlists.test {
            assertEquals(listOf(emptyFavorites), awaitItem())
        }
    }

    @Test
    fun `counts each playlist's entries, Favorites first`() = runTest(dispatcher) {
        // Created at the epoch too, so only the Favorites rule puts it second.
        val mix = dao.insertPlaylist(PlaylistEntity(name = "Mix", createdAt = Instant.EPOCH))
        val later = dao.insertPlaylist(
            PlaylistEntity(name = "Later", createdAt = Instant.ofEpochMilli(1_000))
        )
        entry(FAVORITES_PLAYLIST_ID, "rse-route-101")
        db.userTrackDao().insert(remix("abc"))
        entry(FAVORITES_PLAYLIST_ID, "yt:abc")
        entry(mix, "rse-route-101")

        repository.playlists.test {
            assertEquals(
                listOf(
                    emptyFavorites.copy(trackCount = 2),
                    PlaylistSummary(mix, "Mix", 1, false),
                    PlaylistSummary(later, "Later", 0, false)
                ),
                awaitItem()
            )
        }
    }

    @Test
    fun `favoriting adds the track to Favorites, unfavoriting takes it out`() =
        runTest(dispatcher) {
            repository.favorites.test {
                assertEquals(emptySet<String>(), awaitItem())

                repository.setFavorite("rse-route-101", true)
                assertEquals(setOf("rse-route-101"), awaitItem())
                assertEquals(
                    listOf(
                        PlaylistEntryEntity(
                            FAVORITES_PLAYLIST_ID,
                            "rse-route-101",
                            Instant.ofEpochMilli(1_000)
                        )
                    ),
                    dao.playlistEntries(FAVORITES_PLAYLIST_ID)
                )

                repository.setFavorite("rse-route-101", false)
                assertEquals(emptySet<String>(), awaitItem())
            }
        }

    @Test
    fun `favoriting a favorite keeps when it was first added`() = runTest(dispatcher) {
        repository.setFavorite("rse-route-101", true)
        clock.instant = Instant.ofEpochMilli(5_000)

        repository.setFavorite("rse-route-101", true)

        assertEquals(
            listOf(Instant.ofEpochMilli(1_000)),
            dao.playlistEntries(FAVORITES_PLAYLIST_ID).map { it.addedAt }
        )
    }

    @Test
    fun `unfavoriting a track that isn't a favorite does nothing`() = runTest(dispatcher) {
        repository.setFavorite("rse-route-101", false)

        assertEquals(emptyList<PlaylistEntryEntity>(), dao.playlistEntries(FAVORITES_PLAYLIST_ID))
    }

    @Test
    fun `a playlist lists its tracks newest first`() = runTest(dispatcher) {
        repository.setFavorite("rse-route-101", true)
        clock.instant = Instant.ofEpochMilli(2_000)
        repository.setFavorite("frlg-pallet-town", true)

        repository.playlist(FAVORITES_PLAYLIST_ID).test {
            assertEquals(
                Playlist(
                    FAVORITES_PLAYLIST_ID,
                    "Favorites",
                    isFavorites = true,
                    trackIds = listOf("frlg-pallet-town", "rse-route-101"),
                    addedAt = mapOf(
                        "frlg-pallet-town" to Instant.ofEpochMilli(2_000),
                        "rse-route-101" to Instant.ofEpochMilli(1_000)
                    ),
                    sort = SortKeys.playlistDefault
                ),
                awaitItem()
            )
        }
    }

    @Test
    fun `a playlist follows a favorite added while it shows`() = runTest(dispatcher) {
        repository.playlist(FAVORITES_PLAYLIST_ID).test {
            assertEquals(emptyList<String>(), awaitItem()?.trackIds)

            repository.setFavorite("rse-route-101", true)

            assertEquals(listOf("rse-route-101"), awaitItem()?.trackIds)
        }
    }

    @Test
    fun `a playlist that doesn't exist is null`() = runTest(dispatcher) {
        repository.playlist(42).test {
            assertEquals(null, awaitItem())
        }
    }

    @Test
    fun `a new playlist is listed after Favorites, empty, with its name trimmed`() =
        runTest(dispatcher) {
            val id = repository.createPlaylist("  Route themes ")

            repository.playlists.test {
                assertEquals(
                    listOf(emptyFavorites, PlaylistSummary(id, "Route themes", 0, false)),
                    awaitItem()
                )
            }
            assertEquals(
                Playlist(id, "Route themes", isFavorites = false, trackIds = emptyList()),
                repository.playlist(id).first()
            )
        }

    @Test
    fun `new playlists are listed in the order they were made`() = runTest(dispatcher) {
        val first = repository.createPlaylist("Battle!")
        clock.instant = Instant.ofEpochMilli(2_000)
        val second = repository.createPlaylist("Route themes")

        assertEquals(
            listOf(FAVORITES_PLAYLIST_ID, first, second),
            repository.playlists.first().map { it.id }
        )
    }

    @Test
    fun `a track goes into a playlist and comes out again, without touching Favorites`() =
        runTest(dispatcher) {
            val hype = repository.createPlaylist("Hype")
            repository.setFavorite("rse-route-101", true)

            repository.setInPlaylist(hype, "rse-route-101", true)
            repository.setInPlaylist(hype, "frlg-pallet-town", true)
            assertEquals(
                setOf("rse-route-101", "frlg-pallet-town"),
                repository.playlist(hype).first()?.trackIds?.toSet()
            )

            repository.setInPlaylist(hype, "rse-route-101", false)
            assertEquals(listOf("frlg-pallet-town"), repository.playlist(hype).first()?.trackIds)
            assertEquals(setOf("rse-route-101"), repository.favorites.first())
        }

    @Test
    fun `adding a track a playlist already has keeps when it was first added`() =
        runTest(dispatcher) {
            val hype = repository.createPlaylist("Hype")
            repository.setInPlaylist(hype, "rse-route-101", true)
            clock.instant = Instant.ofEpochMilli(5_000)

            repository.setInPlaylist(hype, "rse-route-101", true)

            assertEquals(
                listOf(Instant.ofEpochMilli(1_000)),
                dao.playlistEntries(hype).map { it.addedAt }
            )
        }

    @Test
    fun `renaming a playlist trims the name and shows it everywhere`() = runTest(dispatcher) {
        val hype = repository.createPlaylist("Hype")

        repository.renamePlaylist(hype, "  Hype mix ")

        assertEquals("Hype mix", repository.playlist(hype).first()?.name)
        assertEquals("Hype mix", repository.playlists.first().single { it.id == hype }.name)
    }

    @Test
    fun `deleting a playlist removes it and its tracks, and nothing else`() = runTest(dispatcher) {
        val hype = repository.createPlaylist("Hype")
        val mix = repository.createPlaylist("Mix")
        repository.setInPlaylist(hype, "rse-route-101", true)
        repository.setInPlaylist(mix, "rse-route-101", true)
        repository.setFavorite("rse-route-101", true)

        repository.deletePlaylist(hype)

        assertEquals(null, repository.playlist(hype).first())
        assertEquals(emptyList<PlaylistEntryEntity>(), dao.playlistEntries(hype))
        assertEquals(listOf("rse-route-101"), repository.playlist(mix).first()?.trackIds)
        assertEquals(setOf("rse-route-101"), repository.favorites.first())
        assertEquals(listOf(FAVORITES_PLAYLIST_ID, mix), repository.playlists.first().map { it.id })
    }

    @Test
    fun `Favorites can't be renamed or deleted`() = runTest(dispatcher) {
        repository.setFavorite("rse-route-101", true)

        repository.renamePlaylist(FAVORITES_PLAYLIST_ID, "Loved")
        repository.deletePlaylist(FAVORITES_PLAYLIST_ID)

        assertEquals(
            Playlist(
                FAVORITES_PLAYLIST_ID,
                "Favorites",
                true,
                listOf("rse-route-101"),
                addedAt = mapOf("rse-route-101" to Instant.ofEpochMilli(1_000))
            ),
            repository.playlist(FAVORITES_PLAYLIST_ID).first()
        )
    }

    @Test
    fun `the playlists holding a track follow adds and removes, Favorites included`() =
        runTest(dispatcher) {
            val hype = repository.createPlaylist("Hype")
            val mix = repository.createPlaylist("Mix")

            repository.playlistsContaining("rse-route-101").test {
                assertEquals(emptySet<Long>(), awaitItem())

                repository.setInPlaylist(hype, "rse-route-101", true)
                assertEquals(setOf(hype), awaitItem())

                repository.setFavorite("rse-route-101", true)
                assertEquals(setOf(hype, FAVORITES_PLAYLIST_ID), awaitItem())

                repository.setInPlaylist(mix, "frlg-pallet-town", true)
                repository.setInPlaylist(hype, "rse-route-101", false)
                assertEquals(setOf(FAVORITES_PLAYLIST_ID), awaitItem())
            }
        }

    @Test
    fun `the tracks in any playlist follow adds, removes and deletes, Favorites included`() =
        runTest(dispatcher) {
            val hype = repository.createPlaylist("Hype")
            val mix = repository.createPlaylist("Mix")

            repository.tracksInPlaylists.test {
                assertEquals(emptySet<String>(), awaitItem())

                repository.setFavorite("rse-route-101", true)
                assertEquals(setOf("rse-route-101"), awaitItem())

                repository.setInPlaylist(hype, "rse-route-101", true)
                repository.setInPlaylist(mix, "frlg-pallet-town", true)
                assertEquals(setOf("rse-route-101", "frlg-pallet-town"), awaitItem())

                repository.setFavorite("rse-route-101", false)
                repository.deletePlaylist(mix)
                assertEquals(setOf("rse-route-101"), awaitItem())
            }
        }

    @Test
    fun `a playlist keeps its own sort, and others keep the default`() = runTest(dispatcher) {
        val mix = repository.createPlaylist("Mix")
        val title = SortSetting(SortKey.Title, SortDirection.Descending)

        repository.setSort(mix, title)

        assertEquals(title, repository.playlist(mix).first()?.sort)
        assertEquals(
            SortKeys.playlistDefault,
            repository.playlist(FAVORITES_PLAYLIST_ID).first()?.sort
        )
    }

    @Test
    fun `a playlist has its own tracks' play counts, updated by their plays only`() =
        runTest(dispatcher) {
            val history = RoomPlayHistory(dao, clock)
            val mix = repository.createPlaylist("Mix")
            repository.setInPlaylist(mix, "rse-route-101", true)
            repository.setInPlaylist(mix, "frlg-pallet-town", true)
            history.record("rse-route-101")

            repository.playlist(mix).test {
                assertEquals(mapOf("rse-route-101" to 1), awaitItem()?.playCounts)

                history.record("rse-littleroot-town")
                history.record("rse-route-101")
                assertEquals(mapOf("rse-route-101" to 2), awaitItem()?.playCounts)
            }
        }

    @Test
    fun `a sort the app no longer knows reads as the default`() = runTest(dispatcher) {
        dao.insertPlaylist(
            PlaylistEntity(
                id = 9,
                name = "Old",
                createdAt = Instant.EPOCH,
                sortKey = "Mood",
                sortDirection = "Sideways"
            )
        )

        assertEquals(SortKeys.playlistDefault, repository.playlist(9).first()?.sort)
    }

    private fun remix(videoId: String) = UserTrackEntity(
        id = "yt:$videoId",
        videoId = videoId,
        startMs = 0,
        endMs = null,
        title = "Remix",
        channel = "Channel",
        durationMs = null,
        addedAt = Instant.EPOCH,
        remixOf = null
    )

    @Test
    fun `counts leave out deleted remixes, and keep the rest`() = runTest(dispatcher) {
        db.userTrackDao().insert(remix("kept"))
        entry(FAVORITES_PLAYLIST_ID, "yt:kept")
        // A deleted remix's entry stays, so Undo or a re-share brings it back.
        entry(FAVORITES_PLAYLIST_ID, "yt:deleted")
        // Catalog ids never leave the tracks table; a retired track is still listed.
        entry(FAVORITES_PLAYLIST_ID, "rse-route-101")

        repository.playlists.test {
            assertEquals(2, awaitItem().single().trackCount)

            db.userTrackDao().delete("yt:kept")
            assertEquals(1, awaitItem().single().trackCount)
        }
    }

    private class MutableClock(var instant: Instant) : Clock() {
        override fun instant(): Instant = instant

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = this
    }

    private suspend fun entry(playlistId: Long, trackId: String) =
        dao.insertPlaylistEntry(PlaylistEntryEntity(playlistId, trackId, Instant.EPOCH))
}
