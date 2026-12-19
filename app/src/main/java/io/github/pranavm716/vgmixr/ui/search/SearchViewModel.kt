package io.github.pranavm716.vgmixr.ui.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.pranavm716.vgmixr.di.DefaultDispatcher
import io.github.pranavm716.vgmixr.domain.catalog.CatalogRepository
import io.github.pranavm716.vgmixr.domain.catalog.CatalogTrack
import io.github.pranavm716.vgmixr.domain.catalog.dimmed
import io.github.pranavm716.vgmixr.domain.history.PlayHistory
import io.github.pranavm716.vgmixr.domain.playback.PlaybackController
import io.github.pranavm716.vgmixr.domain.playback.QueueContext
import io.github.pranavm716.vgmixr.domain.search.SearchIndex
import io.github.pranavm716.vgmixr.domain.search.SearchRanking
import io.github.pranavm716.vgmixr.domain.search.frecencyWeight
import io.github.pranavm716.vgmixr.domain.search.search
import io.github.pranavm716.vgmixr.domain.settings.SortSettings
import io.github.pranavm716.vgmixr.domain.sort.playableFamilyTrackIds
import io.github.pranavm716.vgmixr.domain.sort.playableUserTrackIds
import io.github.pranavm716.vgmixr.domain.usertrack.UserTrackId
import io.github.pranavm716.vgmixr.ui.components.ChipUi
import io.github.pranavm716.vgmixr.ui.messages.UserMessage
import io.github.pranavm716.vgmixr.ui.messages.UserMessages
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * [results] are the matches, best first; [noResults] is set when a typed query matches nothing.
 * An empty field shows neither.
 */
data class SearchUiState(
    val results: List<SearchRowUi> = emptyList(),
    val noResults: Boolean = false
)

/**
 * A result as the queue shows a track: title over all of its game chips. [unplayable] greys a
 * track whose sources are all broken; [playing] marks the current track. A user track has its
 * [thumbnail]'s path and its channel as [subtitle].
 */
data class SearchRowUi(
    val id: String,
    val title: String,
    val chips: List<ChipUi>,
    val unplayable: Boolean = false,
    val playing: Boolean = false,
    val familyId: String? = null,
    val thumbnail: String? = null,
    val subtitle: String? = null
)

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
@HiltViewModel
class SearchViewModel @Inject constructor(
    private val repository: CatalogRepository,
    private val ranking: SearchRanking,
    private val playback: PlaybackController,
    private val messages: UserMessages,
    private val clock: Clock,
    private val sortSettings: SortSettings,
    private val history: PlayHistory,
    @DefaultDispatcher dispatcher: CoroutineDispatcher
) : ViewModel() {
    private val query = MutableStateFlow("")

    // Searched once typing pauses, as Spotify does, so fast typing doesn't flash a list per
    // letter; an emptied field clears at once. A newer query cancels a search still running.
    // The ranking is read per search, so a play or a tap doesn't reorder the list on screen.
    private val matches = combine(
        query.debounce { if (it.isBlank()) 0L else SEARCH_DELAY_MS },
        repository.catalog.map(::SearchIndex)
    ) { query, index -> query to index }
        .mapLatest { (query, index) ->
            val weight = frecencyWeight(ranking.signals.first(), clock.instant())
            Matches(query, search(query, index, weight))
        }
        .flowOn(dispatcher)

    val uiState: StateFlow<SearchUiState> =
        combine(
            matches,
            playback.state.map {
                it.trackId
            }.distinctUntilChanged()
        ) { matches, playing ->
            SearchUiState(
                results = matches.tracks.map { it.toRow(playing) },
                noResults = matches.query.isNotBlank() && matches.tracks.isEmpty()
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState())

    fun onQueryChange(query: String) {
        this.query.value = query
    }

    /** The search starts empty each time the tab is opened. */
    fun onLeave() = onQueryChange("")

    /**
     * Plays the track's family from it, as a tap in the family list does (in its saved sort); a
     * user track plays Remixes from it, as a tap in the Remixes tab does. A track whose sources are all broken says
     * so instead, on every tap.
     */
    fun onTrackClick(trackId: String) {
        viewModelScope.launch {
            val catalog = repository.catalog.first()
            val track = catalog.track(trackId) ?: return@launch
            if (track.offline == true) {
                messages.post(UserMessage.TrackOffline(track.title))
                return@launch
            }
            val unplayable = track.unplayable
            if (unplayable != null) {
                messages.post(UserMessage.TrackUnplayable(track.id, track.title, unplayable))
                return@launch
            }
            val familyId = track.familyId
            val (ids, context) = when {
                UserTrackId.isUserTrack(trackId) ->
                    catalog.playableUserTrackIds(
                        sortSettings.remixes.value,
                        history.playCounts.first()
                    ) to QueueContext.Remixes

                familyId != null ->
                    catalog.playableFamilyTrackIds(familyId, sortSettings.games.value) to
                        QueueContext.Family(familyId)

                else -> return@launch
            }
            val index = ids.indexOf(trackId)
            if (index >= 0) playback.playFrom(ids, index, context)
        }
    }

    /** Adds one track to "Next in queue"; a greyed track can't be queued. */
    fun onQueueTrack(trackId: String) {
        viewModelScope.launch {
            val track = repository.catalog.first().track(trackId)
            if (track == null || track.dimmed) return@launch
            playback.addToQueue(listOf(trackId))
            messages.post(UserMessage.AddedToQueue(1))
        }
    }

    /** Plays one track now, keeping the queue and what plays next (a left swipe). */
    fun onPlayNow(trackId: String) {
        viewModelScope.launch {
            val track = repository.catalog.first().track(trackId)
            if (track == null || track.dimmed) return@launch
            playback.playNow(trackId)
            messages.post(UserMessage.PlayingNow)
        }
    }
}

/** How long typing must pause before the field is searched. */
const val SEARCH_DELAY_MS = 150L

/** A search's [tracks] together with the [query] they answer, so the two never disagree. */
private class Matches(val query: String, val tracks: List<CatalogTrack>)

private fun CatalogTrack.toRow(playingId: String?) = SearchRowUi(
    id = id,
    title = title,
    chips = games.map { ChipUi(it.shortName, it.color) },
    unplayable = dimmed,
    playing = id == playingId,
    familyId = familyId,
    thumbnail = thumbnail,
    subtitle = artist
)
