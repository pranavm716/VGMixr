package io.github.pranavm716.vgmixr.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.pranavm716.vgmixr.domain.catalog.Catalog
import io.github.pranavm716.vgmixr.domain.catalog.CatalogRepository
import io.github.pranavm716.vgmixr.domain.playback.LengthCap
import io.github.pranavm716.vgmixr.domain.playback.LengthCapSetting
import io.github.pranavm716.vgmixr.domain.playback.PlaybackController
import io.github.pranavm716.vgmixr.domain.playback.PlaybackProgress
import io.github.pranavm716.vgmixr.domain.playback.PlaybackState
import io.github.pranavm716.vgmixr.domain.playback.QueueContext
import io.github.pranavm716.vgmixr.domain.playback.SleepProgress
import io.github.pranavm716.vgmixr.domain.playback.SleepTimers
import io.github.pranavm716.vgmixr.domain.playback.homeContext
import io.github.pranavm716.vgmixr.domain.playback.mixPlaylistOf
import io.github.pranavm716.vgmixr.domain.playback.playableStreams
import io.github.pranavm716.vgmixr.domain.playback.youtubeUrl
import io.github.pranavm716.vgmixr.domain.playlist.PlaylistRepository
import io.github.pranavm716.vgmixr.domain.playlist.PlaylistSummary
import io.github.pranavm716.vgmixr.domain.report.WrongSourceReports
import io.github.pranavm716.vgmixr.domain.settings.HoldSettings
import io.github.pranavm716.vgmixr.domain.usertrack.UserTrackId
import io.github.pranavm716.vgmixr.ui.components.ChipUi
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface NowPlayingUiState {
    data object Hidden : NowPlayingUiState

    /**
     * [chips] are all of the track's games, also when it plays in every game of its family.
     * [familyId] is the track's own family, which tapping the title opens wherever it plays from
     * (none for a user track that remixes no catalog track). A user track's title opens the Remixes
     * tab instead ([opensRemixes]). [previous] and [next] are the neighbouring queue items' art,
     * which slides in while the art is swiped; null at the queue's ends.
     */
    data class Visible(
        val trackId: String,
        val title: String,
        val chips: List<ChipUi>,
        val familyId: String?,
        val playingFrom: PlayingFromUi,
        val isPlaying: Boolean,
        val isLoading: Boolean,
        val isFavorite: Boolean = false,
        val shuffle: Boolean = false,
        val thumbnail: String? = null,
        val subtitle: String? = null,
        val opensRemixes: Boolean = false,
        val previous: NowPlayingArt? = null,
        val next: NowPlayingArt? = null,
        /** The track has a wrong-source report (step 15e); the report button shows it on. */
        val reported: Boolean = false,
        /**
         * The playing video on YouTube, or the track's first one when none plays; null for a track
         * without a video.
         */
        val youtubeUrl: String? = null
    ) : NowPlayingUiState
}

/** A track's art: its [thumbnail] if it has one, else its family's tile. */
data class NowPlayingArt(val familyId: String?, val thumbnail: String?)

/** Where the current track plays from, for the header's "Playing from". */
sealed interface PlayingFromUi {
    /** Tapped in a family's list; the header opens it. */
    data class Family(val familyId: String, val name: String) : PlayingFromUi

    /** Tapped in a playlist; the header opens it. */
    data class Playlist(val playlistId: Long, val name: String) : PlayingFromUi

    /** Added with swipe to queue. */
    data object Queue : PlayingFromUi

    /** Tapped in the Remixes tab; the header opens it. */
    data object Remixes : PlayingFromUi

    /**
     * A long press on the Games tab with several families; the header opens the track's family,
     * as if it played from there.
     */
    data class Games(val familyId: String?) : PlayingFromUi

    /**
     * A long press on the Playlists tab with several playlists; the header opens the playlist the
     * track came from ([mixPlaylistOf]), else its family.
     */
    data class Playlists(val playlistId: Long?, val familyId: String?) : PlayingFromUi
}

@HiltViewModel
class NowPlayingViewModel @Inject constructor(
    repository: CatalogRepository,
    private val playback: PlaybackController,
    private val playlists: PlaylistRepository,
    private val hold: HoldSettings = HoldSettings.NONE,
    private val reports: WrongSourceReports = WrongSourceReports.NONE,
    private val lengthCap: LengthCapSetting = LengthCapSetting.NONE,
    private val sleepTimers: SleepTimers = SleepTimers(Clock.systemUTC())
) : ViewModel() {
    // The playing track's playlists, and the ones the Playlists tab's long press plays: where a
    // track from a Playlists mix opens.
    private val mixPlaylists = combine(
        playback.state.map { it.trackId }.distinctUntilChanged().flatMapLatest { id ->
            id?.let(playlists::playlistsContaining) ?: flowOf(emptySet())
        },
        hold.playlists
    ) { containing, selected -> containing to selected }

    val uiState: StateFlow<NowPlayingUiState> =
        combine(
            repository.catalog,
            playback.state,
            combine(playlists.favorites, reports.reports) { favorites, reports ->
                favorites to reports.mapTo(HashSet()) { it.trackId }
            },
            playlists.playlists,
            mixPlaylists
        ) { catalog, state, (favorites, reported), playlists, (containing, selected) ->
            catalog.nowPlaying(state, favorites, reported, playlists) {
                mixPlaylistOf(containing, selected, playlists)
            }
        }
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000),
                NowPlayingUiState.Hidden
            )

    /** The seek bar's position and length, kept apart so its ticks redraw only the seek bar. */
    val progress: StateFlow<PlaybackProgress> =
        playback.progress.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            PlaybackProgress(positionMs = 0, durationMs = null)
        )

    /** The length cap the timer button shows and sets. */
    val cap: StateFlow<LengthCap> = lengthCap.cap

    /** The running sleep timer, each second, or null; apart from [uiState], as [progress] is. */
    val sleep: StateFlow<SleepProgress?> =
        sleepTimers.timer.flatMapLatest {
            flow {
                while (true) {
                    val now = sleepTimers.progress()?.takeIf { it.leftMs > 0 }
                    emit(now)
                    // To the next full second left.
                    delay(now?.let { (it.leftMs - 1) % 1000 + 1 } ?: break)
                }
            }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** The playing track's id, which a swipe waits on to change before the art settles. */
    val trackId: StateFlow<String?> =
        playback.state.map { it.trackId }
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun onPlayPause() = playback.togglePlayPause()

    /** Restarts the track a few seconds in, else goes back one (the mini player's swipe always does). */
    fun onPrevious() = playback.restartOrSkipToPrevious()

    /** Swiping the art back always plays the previous track, however much of this one has played. */
    fun onSwipePrevious() = playback.skipToPrevious()

    fun onNext() = playback.skipToNext()

    fun onShuffle() = playback.setShuffle(!playback.state.value.shuffle)

    fun onSeek(positionMs: Long) = playback.seekTo(positionMs)

    /** Reports the playing track's stream as wrong where it is now, or takes the report back. */
    fun onReport() {
        val trackId = playback.state.value.trackId ?: return
        val positionMs = progress.value.positionMs
        viewModelScope.launch { reports.toggle(trackId, positionMs) }
    }

    /** A tap or drag on the timer button let go. */
    fun onTimer(command: TimerCommand) = when (command) {
        TimerCommand.ToggleCap -> lengthCap.set(cap.value.copy(on = !cap.value.on))
        is TimerCommand.SetCap -> lengthCap.set(cap.value.copy(seconds = command.seconds))
        is TimerCommand.StartSleep -> sleepTimers.start(command.minutes)
        is TimerCommand.ExtendSleep -> sleepTimers.extend(command.minutes)
        TimerCommand.CancelSleep -> sleepTimers.clear()
    }

    /** Favorites the playing track, or unfavorites it if the heart shows it as one. */
    fun onToggleFavorite() {
        val trackId = playback.state.value.trackId ?: return
        val isFavorite = (uiState.value as? NowPlayingUiState.Visible)?.isFavorite ?: return
        viewModelScope.launch { playlists.setFavorite(trackId, !isFavorite) }
    }
}

private fun Catalog.nowPlaying(
    state: PlaybackState,
    favorites: Set<String>,
    reported: Set<String>,
    playlists: List<PlaylistSummary>,
    mixPlaylist: () -> Long?
): NowPlayingUiState {
    val track = state.trackId?.let { trackOrRetired(it) } ?: return NowPlayingUiState.Hidden
    // No context, or a playlist deleted since: the track plays from its family, or from Remixes
    // for a user track.
    val context = state.queue.entries.getOrNull(state.queue.current)?.context
        ?.takeUnless {
            it is QueueContext.Playlist && playlists.none { p -> p.id == it.playlistId }
        }
        ?: track.homeContext()
    val playingFrom = when (context) {
        is QueueContext.Family -> PlayingFromUi.Family(
            context.familyId,
            families.firstOrNull { it.id == context.familyId }?.name.orEmpty()
        )

        is QueueContext.Playlist -> PlayingFromUi.Playlist(
            context.playlistId,
            playlists.firstOrNull { it.id == context.playlistId }?.name.orEmpty()
        )

        QueueContext.Queue -> PlayingFromUi.Queue

        QueueContext.Remixes -> PlayingFromUi.Remixes

        QueueContext.Games -> PlayingFromUi.Games(track.familyId)

        QueueContext.Playlists -> PlayingFromUi.Playlists(mixPlaylist(), track.familyId)
    }
    return NowPlayingUiState.Visible(
        trackId = track.id,
        title = track.title,
        chips = track.games.map { ChipUi(it.shortName, it.color) },
        familyId = track.familyId,
        thumbnail = track.thumbnail,
        subtitle = track.artist,
        opensRemixes = UserTrackId.isUserTrack(track.id),
        playingFrom = playingFrom,
        isPlaying = state.isPlaying,
        isLoading = state.isLoading,
        isFavorite = track.id in favorites,
        reported = track.id in reported,
        youtubeUrl = (state.stream ?: playableStreams(track.sources).firstOrNull())?.youtubeUrl(),
        shuffle = state.shuffle,
        previous = art(state.queue.entries.getOrNull(state.queue.current - 1)?.trackId),
        next = art(state.queue.entries.getOrNull(state.queue.current + 1)?.trackId)
    )
}

private fun Catalog.art(trackId: String?): NowPlayingArt? {
    val track = trackId?.let { trackOrRetired(it) } ?: return null
    return NowPlayingArt(track.familyId, track.thumbnail)
}

/** A time as `m:ss`, or `h:mm:ss` from an hour on. */
fun formatTime(ms: Long): String {
    val total = ms.coerceAtLeast(0) / 1000
    val hours = total / 3600
    val minutes = total / 60 % 60
    val seconds = total % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}
