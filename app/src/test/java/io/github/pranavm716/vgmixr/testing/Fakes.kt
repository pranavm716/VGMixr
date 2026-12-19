package io.github.pranavm716.vgmixr.testing

import io.github.pranavm716.vgmixr.domain.catalog.Catalog
import io.github.pranavm716.vgmixr.domain.catalog.CatalogImportResult
import io.github.pranavm716.vgmixr.domain.catalog.CatalogRepository
import io.github.pranavm716.vgmixr.domain.catalog.CatalogSync
import io.github.pranavm716.vgmixr.domain.history.Play
import io.github.pranavm716.vgmixr.domain.history.PlayHistory
import io.github.pranavm716.vgmixr.domain.history.Skip
import io.github.pranavm716.vgmixr.domain.history.SkipHistory
import io.github.pranavm716.vgmixr.domain.offline.OfflineEntry
import io.github.pranavm716.vgmixr.domain.offline.OfflinePlan
import io.github.pranavm716.vgmixr.domain.offline.OfflineStore
import io.github.pranavm716.vgmixr.domain.offline.OfflineUsage
import io.github.pranavm716.vgmixr.domain.offline.RecentCutoff
import io.github.pranavm716.vgmixr.domain.playback.BrokenMark
import io.github.pranavm716.vgmixr.domain.playback.BrokenReason
import io.github.pranavm716.vgmixr.domain.playback.BrokenSources
import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import io.github.pranavm716.vgmixr.domain.playback.LengthCapSetting
import io.github.pranavm716.vgmixr.domain.playback.PlaybackController
import io.github.pranavm716.vgmixr.domain.playback.PlaybackEvent
import io.github.pranavm716.vgmixr.domain.playback.PlaybackProgress
import io.github.pranavm716.vgmixr.domain.playback.PlaybackState
import io.github.pranavm716.vgmixr.domain.playback.QueueContext
import io.github.pranavm716.vgmixr.domain.playback.TryAgainResult
import io.github.pranavm716.vgmixr.domain.playlist.Playlist
import io.github.pranavm716.vgmixr.domain.playlist.PlaylistRepository
import io.github.pranavm716.vgmixr.domain.playlist.PlaylistSummary
import io.github.pranavm716.vgmixr.domain.report.WrongSourceReport
import io.github.pranavm716.vgmixr.domain.report.WrongSourceReports
import io.github.pranavm716.vgmixr.domain.settings.Accent
import io.github.pranavm716.vgmixr.domain.settings.AccentSetting
import io.github.pranavm716.vgmixr.domain.settings.Background
import io.github.pranavm716.vgmixr.domain.settings.BackgroundSetting
import io.github.pranavm716.vgmixr.domain.settings.HoldSettings
import io.github.pranavm716.vgmixr.domain.settings.SortSettings
import io.github.pranavm716.vgmixr.domain.sort.SortKeys
import io.github.pranavm716.vgmixr.domain.sort.SortSetting
import io.github.pranavm716.vgmixr.domain.usertrack.ThumbnailStore
import io.github.pranavm716.vgmixr.domain.usertrack.UserTrack
import io.github.pranavm716.vgmixr.domain.usertrack.UserTrackRepository
import io.github.pranavm716.vgmixr.domain.usertrack.VideoLookup
import io.github.pranavm716.vgmixr.domain.usertrack.VideoLookupResult
import java.io.File
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map

class FakeCatalogRepository(initial: Catalog = Catalog(emptyList(), emptyList(), emptyList())) :
    CatalogRepository {
    override val catalog = MutableStateFlow(initial)
}

class FakeCatalogSync(initial: CatalogImportResult? = null) : CatalogSync {
    override val status = MutableStateFlow(initial)
}

class FakePlaybackController : PlaybackController {
    data class PlayFrom(val trackIds: List<String>, val index: Int, val context: QueueContext)

    data class PlayAll(val trackIds: List<String>, val context: QueueContext)

    data class AddToQueue(val trackIds: List<String>)

    data class PlayNow(val trackId: String)

    data class MoveInQueue(val from: Int, val to: Int)

    data class MoveToQueue(val index: Int)

    data class Resort(val trackIds: List<String>, val context: QueueContext)

    data object TogglePlayPause

    data class SetShuffle(val on: Boolean)

    data object SkipToNext

    data object SkipToPrevious

    data object RestartOrSkipToPrevious

    data class SeekTo(val positionMs: Long)

    data class JumpTo(val index: Int)

    data class RemoveFromQueue(val index: Int)

    data class RemoveTrack(val trackId: String)

    data object ClearQueue

    data class TryAgain(val trackId: String)

    override val state = MutableStateFlow(PlaybackState())
    override val progress = MutableStateFlow(PlaybackProgress(positionMs = 0, durationMs = null))
    override val events = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 16)
    val calls = mutableListOf<Any>()

    override fun resort(trackIds: List<String>, context: QueueContext) {
        calls += Resort(trackIds, context)
    }

    override fun togglePlayPause() {
        calls += TogglePlayPause
    }

    /** Flips the state's flag too, as the player does. */
    override fun setShuffle(on: Boolean) {
        calls += SetShuffle(on)
        state.value = state.value.copy(shuffle = on)
    }

    override fun skipToNext() {
        calls += SkipToNext
    }

    override fun skipToPrevious() {
        calls += SkipToPrevious
    }

    override fun restartOrSkipToPrevious() {
        calls += RestartOrSkipToPrevious
    }

    override fun seekTo(positionMs: Long) {
        calls += SeekTo(positionMs)
    }

    override fun jumpTo(index: Int) {
        calls += JumpTo(index)
    }

    override fun removeTrack(trackId: String) {
        calls += RemoveTrack(trackId)
    }

    override fun removeFromQueue(index: Int) {
        calls += RemoveFromQueue(index)
    }

    override fun clearQueue() {
        calls += ClearQueue
    }

    var tryAgainResult: TryAgainResult = TryAgainResult.Back

    override suspend fun tryAgain(trackId: String): TryAgainResult {
        calls += TryAgain(trackId)
        return tryAgainResult
    }

    override fun playFrom(trackIds: List<String>, index: Int, context: QueueContext) {
        calls += PlayFrom(trackIds, index, context)
    }

    override fun playAll(trackIds: List<String>, context: QueueContext) {
        calls += PlayAll(trackIds, context)
    }

    override fun moveInQueue(from: Int, to: Int) {
        calls += MoveInQueue(from, to)
    }

    override fun moveToQueue(index: Int) {
        calls += MoveToQueue(index)
    }

    override fun playNow(trackId: String) {
        calls += PlayNow(trackId)
    }

    override fun addToQueue(trackIds: List<String>) {
        calls += AddToQueue(trackIds)
    }
}

class FakePlayHistory(initial: List<Play> = emptyList()) : PlayHistory {
    override val plays = MutableStateFlow(initial)
    override val playCounts = plays.map { plays -> plays.groupingBy { it.trackId }.eachCount() }

    override suspend fun record(trackId: String) {
        plays.value += Play(trackId, Instant.EPOCH)
    }
}

class FakeSkipHistory(initial: List<Play> = emptyList()) : SkipHistory {
    override val skips = MutableStateFlow(initial)

    override suspend fun record(skip: Skip, context: QueueContext?) {
        skips.value += Play(skip.trackId, Instant.EPOCH)
    }
}

class FakeBrokenSources(initial: Map<String, BrokenMark> = emptyMap()) : BrokenSources {
    override val marks = MutableStateFlow(initial)

    val marked = mutableListOf<BrokenMark>()

    override suspend fun mark(
        videoId: String,
        trackId: String,
        reason: BrokenReason,
        detail: String?
    ): Boolean {
        if (videoId in marks.value) return false
        val mark = BrokenMark(videoId, trackId, reason, detail, Instant.EPOCH, null)
        marked += mark
        marks.value += videoId to mark
        return true
    }

    override suspend fun clear(videoId: String) {
        marks.value -= videoId
    }
}

/**
 * Playlists in memory: [playlists] starts with [initialPlaylists] (null: nothing until a test
 * emits), [favorites] holds the favorited track ids, [contents] each playlist's page.
 */
class FakePlaylistRepository(
    favorites: Set<String> = emptySet(),
    initialPlaylists: List<PlaylistSummary>? = emptyList()
) : PlaylistRepository {
    override val playlists = MutableSharedFlow<List<PlaylistSummary>>(replay = 1).apply {
        initialPlaylists?.let(::tryEmit)
    }
    override val favorites = MutableStateFlow(favorites)
    val contents = MutableStateFlow<Map<Long, Playlist>>(emptyMap())

    override fun playlist(id: Long): Flow<Playlist?> = contents.map { it[id] }

    override val tracksInPlaylists: Flow<Set<String>> =
        combine(contents, this.favorites) { lists, favorites ->
            lists.values.flatMap { it.trackIds }.toSet() + favorites
        }

    /** The [contents] playlists holding [trackId], plus Favorites (id 1) if [favorites] has it. */
    override fun playlistsContaining(trackId: String): Flow<Set<Long>> =
        combine(contents, favorites) { lists, favorites ->
            lists.values.filter { trackId in it.trackIds }.map { it.id }.toSet() +
                (if (trackId in favorites) setOf(1L) else emptySet())
        }

    override suspend fun setFavorite(trackId: String, favorite: Boolean) {
        favorites.value = if (favorite) favorites.value + trackId else favorites.value - trackId
    }

    /** Adds to the front (newest first) or removes from [contents]' playlist [playlistId]. */
    override suspend fun setInPlaylist(playlistId: Long, trackId: String, inPlaylist: Boolean) {
        val playlist = contents.value[playlistId] ?: return
        val others = playlist.trackIds - trackId
        val ids = when {
            !inPlaylist -> others
            trackId in playlist.trackIds -> playlist.trackIds
            else -> listOf(trackId) + others
        }
        contents.value += playlistId to playlist.copy(trackIds = ids)
    }

    override suspend fun renamePlaylist(id: Long, name: String) {
        val playlist = contents.value[id] ?: return
        contents.value += id to playlist.copy(name = name.trim())
    }

    override suspend fun deletePlaylist(id: Long) {
        contents.value -= id
    }

    override suspend fun setSort(id: Long, sort: SortSetting) {
        val playlist = contents.value[id] ?: return
        contents.value += id to playlist.copy(sort = sort)
    }

    /** The names passed to [createPlaylist], in order; new ids count up from 100. */
    val created = mutableListOf<String>()

    override suspend fun createPlaylist(name: String): Long {
        created += name
        val id = 99L + created.size
        contents.value += id to Playlist(id, name, isFavorites = false, trackIds = emptyList())
        return id
    }
}

class FakeSortSettings(
    games: SortSetting = SortKeys.familyDefault,
    remixes: SortSetting = SortKeys.remixesDefault
) : SortSettings {
    override val games = MutableStateFlow(games)
    override val remixes = MutableStateFlow(remixes)

    override fun setGames(sort: SortSetting) {
        games.value = sort
    }

    override fun setRemixes(sort: SortSetting) {
        remixes.value = sort
    }
}

class FakeAccentSetting(initial: Accent = Accent.DEFAULT) : AccentSetting {
    override val accent = MutableStateFlow(initial)

    override fun set(accent: Accent) {
        this.accent.value = accent
    }
}

class FakeHoldSettings(excluded: Set<String> = emptySet(), playlists: Set<Long> = emptySet()) :
    HoldSettings {
    override val excludedFamilies = MutableStateFlow(excluded)
    override val playlists = MutableStateFlow(playlists)

    override fun setExcludedFamilies(ids: Set<String>) {
        excludedFamilies.value = ids
    }

    override fun setPlaylists(ids: Set<Long>) {
        playlists.value = ids
    }
}

class FakeBackgroundSetting(initial: Background = Background.DEFAULT) : BackgroundSetting {
    override val background = MutableStateFlow(initial)

    override fun set(background: Background) {
        this.background.value = background
    }
}

/** User tracks in memory, newest first as Room lists them. */
class FakeUserTrackRepository(initial: List<UserTrack> = emptyList()) : UserTrackRepository {
    private val tracks = MutableStateFlow(initial)

    override val userTracks: Flow<List<UserTrack>> =
        tracks.map { all ->
            all.sortedWith(compareByDescending<UserTrack> { it.addedAt }.thenBy { it.id })
        }

    override suspend fun add(track: UserTrack): Boolean {
        if (tracks.value.any { it.id == track.id }) return false
        tracks.value += track
        return true
    }

    override suspend fun setRemixOf(id: String, remixOf: String?) {
        tracks.value = tracks.value.map { if (it.id == id) it.copy(remixOf = remixOf) else it }
    }

    override suspend fun setCredit(id: String, credit: String?) {
        tracks.value = tracks.value.map { if (it.id == id) it.copy(credit = credit) else it }
    }

    override suspend fun delete(id: String) {
        tracks.value = tracks.value.filterNot { it.id == id }
    }
}

/** Answers each video id from [results]; an unknown one isn't on YouTube. */
class FakeVideoLookup(private val results: Map<String, VideoLookupResult> = emptyMap()) :
    VideoLookup {
    val lookedUp = mutableListOf<String>()

    override suspend fun lookUp(videoId: String): VideoLookupResult {
        lookedUp += videoId
        return results[videoId] ?: VideoLookupResult.Unavailable("Video unavailable")
    }
}

/** Downloads succeed unless [failing]; [downloaded] holds the video ids that have a thumbnail. */
class FakeThumbnailStore(private val failing: Boolean = false) : ThumbnailStore {
    val downloaded = mutableSetOf<String>()

    override val version = MutableStateFlow(0)

    override fun file(videoId: String): File? =
        if (videoId in downloaded) File("thumbnails/$videoId.jpg") else null

    override suspend fun download(videoId: String): Boolean {
        if (failing) return false
        if (downloaded.add(videoId)) version.value++
        return true
    }

    override suspend fun delete(videoId: String) {
        downloaded -= videoId
    }
}

/** An offline store holding [state]; finished entries play offline. */
class FakeOfflineStore(
    entries: Map<String, OfflineEntry> = emptyMap(),
    usage: OfflineUsage =
        OfflineUsage(0, 0)
) : OfflineStore {
    val state = MutableStateFlow(entries)
    val usageState = MutableStateFlow(usage)
    override val entries = state
    override val playableOffline = state.map { m ->
        m.values.filter { it.complete }.flatMap { it.trackIds }.toSet()
    }
    override val usage = usageState
    override val onPhone = state.map { m ->
        m.values.filter { it.complete }.map { it.videoId }.toSet()
    }

    override suspend fun apply(plan: io.github.pranavm716.vgmixr.domain.offline.OfflinePlan) = Unit

    override suspend fun setComplete(videoId: String, bytes: Long) = Unit

    override suspend fun setIncomplete(videoId: String) = Unit
}

/** A recent-plays cutoff that starts at [since] and moves to [now] on a clear. */
class FakeRecentCutoff(
    since: Instant = Instant.EPOCH,
    private val now: Instant = Instant.parse("2026-10-26T12:00:00Z")
) : RecentCutoff {
    override val since = MutableStateFlow(since)

    override fun clearNow() {
        since.value = now
    }
}

/** Reports in memory; [toggles] records each tap as (trackId, positionMs). */
class FakeWrongSourceReports(initial: List<WrongSourceReport> = emptyList()) : WrongSourceReports {
    override val reports = MutableStateFlow(initial)
    val toggles = mutableListOf<Pair<String, Long>>()

    override suspend fun toggle(trackId: String, positionMs: Long) {
        toggles += trackId to positionMs
        reports.value = if (reports.value.any { it.trackId == trackId }) {
            reports.value.filterNot { it.trackId == trackId }
        } else {
            reports.value +
                WrongSourceReport(trackId, "v", 0, null, positionMs, Instant.EPOCH, null)
        }
    }
}

class FakeLengthCapSetting(initial: LengthCap = LengthCap()) : LengthCapSetting {
    override val cap = MutableStateFlow(initial)

    override fun set(cap: LengthCap) {
        this.cap.value = cap
    }
}
