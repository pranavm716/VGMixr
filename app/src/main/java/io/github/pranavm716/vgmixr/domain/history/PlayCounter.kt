package io.github.pranavm716.vgmixr.domain.history

/**
 * Decides when a visit to a track counts as a play: once it has played [thresholdMs], or when it
 * ends sooner after its audio started (a short jingle). A visit counts at most once, so a restart
 * or seek within it doesn't count again; a track skipped before its audio started never counts.
 * Leaving a visit by a press of next before it counts is a skip. The playback service feeds it and
 * records what it returns.
 */
class PlayCounter(private val thresholdMs: Long = PLAY_THRESHOLD_MS) {
    /** Why the player moved to an item, as Media3 reports it. */
    enum class Transition {
        /** The previous item ended. */
        AUTO,

        /** A seek to another item: previous, or a jump within the queue. */
        SKIP,

        /** The same item again, by repeat. */
        REPEAT,

        /** The queue was replaced or edited, which includes failover swapping an item's source. */
        QUEUE_CHANGED,

        /** A press of next (the app, the notification or a media key). */
        NEXT;

        /** [SKIP] made by a press of next ([pressed]) is [NEXT]; anything else stays as it is. */
        fun withNext(pressed: Boolean): Transition = if (pressed && this == SKIP) NEXT else this
    }

    private var trackId: String? = null
    private var started = false
    private var hasCounted = false
    private var positionMs = 0L

    /** The current track once its visit has counted, else null. */
    val counted: String? get() = trackId.takeIf { hasCounted }

    /**
     * The player moved to [trackId]'s item (null: nothing). Returns the track left, as a [Skip], if
     * a press of next left it after its audio started and before it counted. Tapping another track
     * or list, a jump in the queue, going back, a track ending or repeating, and playback stopping
     * are not skips.
     */
    fun onTransition(trackId: String?, reason: Transition): Skip? {
        // Failover replaces the current item with the same track's next source: the same visit.
        if (reason == Transition.QUEUE_CHANGED && trackId != null && trackId == this.trackId) {
            return null
        }
        val left = this.trackId
        val skip = if (left != null && started && !hasCounted && reason == Transition.NEXT) {
            Skip(left, positionMs)
        } else {
            null
        }
        this.trackId = trackId
        started = false
        hasCounted = false
        positionMs = 0L
        return skip
    }

    /** The current item plays, at [positionMs]. Returns the track to record, once per visit. */
    fun onPlaying(positionMs: Long): String? {
        if (trackId == null) return null
        started = true
        this.positionMs = positionMs
        return if (positionMs >= thresholdMs) count() else null
    }

    /** The current item played to its end. Returns the track to record, if it hadn't counted. */
    fun onEnded(): String? = if (started) count() else null

    private fun count(): String? {
        if (hasCounted) return null
        hasCounted = true
        return trackId
    }
}

/** A track left [positionMs] in, before it counted as a play (see [PlayCounter.onTransition]). */
data class Skip(val trackId: String, val positionMs: Long)

/** How long a track must play to count as a play (see docs/roadmap.md, step 11). */
const val PLAY_THRESHOLD_MS = 10_000L
