package io.github.pranavm716.vgmixr.domain.playback

import java.time.Clock
import java.time.Duration
import java.time.Instant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A running sleep timer: playback fades and pauses at [endsAt]. */
data class SleepTimer(val startedAt: Instant, val endsAt: Instant)

/** A sleep timer now: the time left (0 once it ran out) and the [fraction] of it spent. */
data class SleepProgress(val leftMs: Long, val fraction: Float)

/**
 * The one sleep timer, if it runs. Only in memory: it runs once and is forgotten when the app
 * restarts. It counts on while playback is paused. The playback service pauses when it runs out and
 * clears it.
 */
@Singleton
class SleepTimers @Inject constructor(private val clock: Clock) {
    private val state = MutableStateFlow<SleepTimer?>(null)
    val timer: StateFlow<SleepTimer?> = state.asStateFlow()

    /** The timer now, or null if none runs. */
    fun progress(): SleepProgress? {
        val timer = state.value ?: return null
        val leftMs = Duration.between(clock.instant(), timer.endsAt).toMillis().coerceAtLeast(0)
        val totalMs = Duration.between(timer.startedAt, timer.endsAt).toMillis()
        return SleepProgress(leftMs, ((totalMs - leftMs).toFloat() / totalMs).coerceIn(0f, 1f))
    }

    fun start(minutes: Int) {
        val now = clock.instant()
        state.value = SleepTimer(now, now.plus(Duration.ofMinutes(minutes.toLong())))
    }

    /** Adds [minutes] to the running timer; nothing if none runs or it just ran out. */
    fun extend(minutes: Int) {
        val timer = state.value ?: return
        if (!clock.instant().isBefore(timer.endsAt)) return
        state.value = timer.copy(endsAt = timer.endsAt.plus(Duration.ofMinutes(minutes.toLong())))
    }

    /** Cancels the timer, or removes one that ran out. */
    fun clear() {
        state.value = null
    }
}
