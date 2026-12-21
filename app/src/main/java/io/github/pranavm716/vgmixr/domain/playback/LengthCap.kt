package io.github.pranavm716.vgmixr.domain.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * How long a track may play before it fades out and the next one starts, for listening hands-free.
 * Off, it keeps its last length.
 */
data class LengthCap(val on: Boolean = false, val seconds: Int = DEFAULT_SECONDS) {
    private val ms get() = seconds * 1000L

    /**
     * Where a track of [durationMs] (null: unknown) ends when it plays on from [fromMs], the start
     * or where it was last seeked to. Null if it plays to its own end: the cap is off, the track is
     * hardly longer than it, or playback starts past it.
     */
    fun endMs(fromMs: Long, durationMs: Long?): Long? =
        ms.takeIf { shortens(durationMs) && fromMs < it }

    /** Where the seek bar marks the cap, from 0 to 1; null for a track it doesn't shorten. */
    fun markAt(durationMs: Long?): Float? =
        if (durationMs != null && shortens(durationMs)) ms.toFloat() / durationMs else null

    /** The length [steps] longer (or shorter, below 0) than this one. */
    fun stepped(steps: Int): Int =
        LENGTHS[(LENGTHS.indexOf(seconds) + steps).coerceIn(LENGTHS.indices)]

    private fun shortens(durationMs: Long?): Boolean =
        on && durationMs != null && durationMs > ms + PLAY_OUT_MS

    companion object {
        const val DEFAULT_SECONDS = 180

        /** The lengths on offer, in seconds: 1:00 to 5:00, every 30 s. */
        val LENGTHS: List<Int> = (60..300 step 30).toList()

        // A track with no more than this left at the cap plays to its end.
        private const val PLAY_OUT_MS = 20_000L
    }
}

/** The length cap, one for the whole app, kept across launches. */
interface LengthCapSetting {
    val cap: StateFlow<LengthCap>

    fun set(cap: LengthCap)

    companion object {
        /** Always off: for tests that don't care. */
        val NONE: LengthCapSetting = object : LengthCapSetting {
            override val cap: StateFlow<LengthCap> = MutableStateFlow(LengthCap())

            override fun set(cap: LengthCap) = Unit
        }
    }
}

/** How long the fade before a capped track's end, or the sleep timer's, takes. */
const val FADE_MS = 10_000L

/**
 * The player's volume with [msLeft] to play: full until the fade, then down to silent. Squared, as
 * an even fade sounds loud for most of its length and then drops off.
 */
fun fadeVolume(msLeft: Long): Float {
    val left = (msLeft.toFloat() / FADE_MS).coerceIn(0f, 1f)
    return left * left
}
