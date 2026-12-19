package io.github.pranavm716.vgmixr.domain.history

import io.github.pranavm716.vgmixr.domain.playback.QueueContext
import kotlinx.coroutines.flow.Flow

/**
 * Tracks left by a press of next before they counted as a play ([PlayCounter]), written by the
 * playback service. Smart shuffle holds them back like plays ([RecentPlays]); kept with how far
 * in and where from for discovery later (roadmap step 22).
 */
interface SkipHistory {
    /** Each skip as the track and when, oldest first, re-emitted after each new one. */
    val skips: Flow<List<Play>>

    /** Records [skip], now, played from [context] (null when unknown). */
    suspend fun record(skip: Skip, context: QueueContext?)
}
