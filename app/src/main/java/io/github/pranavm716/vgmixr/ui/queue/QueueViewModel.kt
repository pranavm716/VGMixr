package io.github.pranavm716.vgmixr.ui.queue

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.pranavm716.vgmixr.domain.catalog.Catalog
import io.github.pranavm716.vgmixr.domain.catalog.CatalogRepository
import io.github.pranavm716.vgmixr.domain.catalog.CatalogTrack
import io.github.pranavm716.vgmixr.domain.catalog.dimmed
import io.github.pranavm716.vgmixr.domain.playback.PlaybackController
import io.github.pranavm716.vgmixr.domain.playback.PlaybackState
import io.github.pranavm716.vgmixr.domain.playback.QueueContext
import io.github.pranavm716.vgmixr.domain.playback.homeContext
import io.github.pranavm716.vgmixr.domain.playlist.PlaylistRepository
import io.github.pranavm716.vgmixr.domain.playlist.PlaylistSummary
import io.github.pranavm716.vgmixr.ui.components.ChipUi
import io.github.pranavm716.vgmixr.ui.messages.UserMessage
import io.github.pranavm716.vgmixr.ui.messages.UserMessages
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The queue screen: the current track, "Next in queue" (what the user added) and "Next from"
 * [nextFromName]. Played tracks aren't listed.
 */
data class QueueUiState(
    val nowPlaying: QueueRowUi?,
    val upNext: List<QueueRowUi>,
    val nextFromName: String?,
    val nextFrom: List<QueueRowUi>
) {
    companion object {
        val EMPTY = QueueUiState(null, emptyList(), null, emptyList())
    }
}

/**
 * A track in the queue; [index] is its place in the player's queue, for jumping and removing.
 * [unplayable] greys a track whose sources are all broken.
 */
data class QueueRowUi(
    val index: Int,
    val trackId: String,
    val title: String,
    val chips: List<ChipUi>,
    val unplayable: Boolean = false,
    val thumbnail: String? = null,
    val subtitle: String? = null,
    val familyId: String? = null
)

@HiltViewModel
class QueueViewModel @Inject constructor(
    private val repository: CatalogRepository,
    private val playback: PlaybackController,
    private val messages: UserMessages,
    playlists: PlaylistRepository
) : ViewModel() {
    val uiState: StateFlow<QueueUiState> =
        combine(repository.catalog, playback.state, playlists.playlists) { catalog, state, lists ->
            catalog.queue(state, lists)
        }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), QueueUiState.EMPTY)

    /**
     * Plays entry [index] now, the rest keeping its order; a track whose sources are all broken
     * says so instead.
     */
    fun onJump(index: Int) {
        viewModelScope.launch {
            val trackId = playback.state.value.queue.entries.getOrNull(index)?.trackId
            val track = trackId?.let { repository.catalog.first().trackOrRetired(it) }
            if (track?.retired == true && index != playback.state.value.queue.current) {
                messages.post(UserMessage.TrackRetired(track.title))
                return@launch
            }
            if (track?.offline == true) {
                messages.post(UserMessage.TrackOffline(track.title))
                return@launch
            }
            val unplayable = track?.unplayable
            if (unplayable != null) {
                messages.post(UserMessage.TrackUnplayable(track.id, track.title, unplayable))
            } else {
                playback.jumpTo(index)
            }
        }
    }

    fun onRemove(index: Int) = playback.removeFromQueue(index)

    /** Moves queued entry [from] to [to], dragged by its handle within "Next in queue". */
    fun onMove(from: Int, to: Int) = playback.moveInQueue(from, to)

    /** Moves the track at [index] (from "Next from") to the end of "Next in queue". */
    fun onQueue(index: Int) {
        val trackId = playback.state.value.queue.entries.getOrNull(index)?.trackId ?: return
        viewModelScope.launch {
            val track = repository.catalog.first().track(trackId)
            // A greyed row can't be swiped to the queue; this keeps any other path from it.
            if (track == null || track.dimmed) return@launch
            playback.moveToQueue(index)
            messages.post(UserMessage.AddedToQueue(1))
        }
    }

    fun onClear() = playback.clearQueue()
}

private fun Catalog.queue(state: PlaybackState, playlists: List<PlaylistSummary>): QueueUiState {
    val queue = state.queue
    if (queue.current !in queue.entries.indices) return QueueUiState.EMPTY
    fun row(index: Int): QueueRowUi? {
        val track = trackOrRetired(queue.entries[index].trackId) ?: return null
        return QueueRowUi(
            index = index,
            trackId = track.id,
            title = track.title,
            chips = track.games.map { ChipUi(it.shortName, it.color) },
            // A retired track that is playing plays to its end; queued, it is skipped.
            unplayable = track.dimmed && !(track.retired && index == queue.current),
            thumbnail = track.thumbnail,
            subtitle = track.artist,
            familyId = track.familyId
        )
    }
    val queueStart = queue.current + 1
    val queueEnd = queueStart + queue.upNext.size
    val nextFromName = when (val context = queue.nextFromContext.firstOrNull()?.context) {
        is QueueContext.Family -> families.firstOrNull { it.id == context.familyId }?.name

        // A playlist deleted since: its tracks came from their family, or Remixes for user tracks.
        is QueueContext.Playlist -> playlists.firstOrNull { it.id == context.playlistId }?.name
            ?: track(queue.nextFromContext.first().trackId)?.let { homeName(it) }

        QueueContext.Remixes -> REMIXES

        QueueContext.Games -> "Games"

        QueueContext.Playlists -> "Playlists"

        QueueContext.Queue, null -> null
    }
    return QueueUiState(
        nowPlaying = row(queue.current),
        upNext = (queueStart until queueEnd).mapNotNull(::row),
        nextFromName = nextFromName,
        nextFrom = (queueEnd until queue.entries.size).mapNotNull(::row)
    )
}

private const val REMIXES = "Remixes"

/** The name of [track]'s home: its family's, or Remixes for a user track. */
private fun Catalog.homeName(track: CatalogTrack): String? = when (val home = track.homeContext()) {
    is QueueContext.Family -> families.firstOrNull { it.id == home.familyId }?.name
    else -> REMIXES
}
