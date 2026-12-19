package io.github.pranavm716.vgmixr.domain.history

import io.github.pranavm716.vgmixr.domain.offline.recentTrackIds
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * When each track was last heard, for smart shuffle: played, or skipped with a press of next (a
 * skip means "not soon", so it holds a track back like a play). Keeps the latest history in memory,
 * so the player's listeners (which can't wait on the database) can ask at once.
 */
class RecentPlays(history: PlayHistory, skips: SkipHistory, scope: CoroutineScope) {
    private val ranks = combine(history.plays, skips.skips) { plays, skipped ->
        recentTrackIds((plays + skipped).sortedBy { it.playedAt }, since = Instant.MIN)
            .withIndex()
            .associate { (rank, id) -> id to rank }
    }.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Every track ever played or skipped -> its rank by last time, 0 = heard most recently. */
    fun lastPlayed(): Map<String, Int> = ranks.value
}
