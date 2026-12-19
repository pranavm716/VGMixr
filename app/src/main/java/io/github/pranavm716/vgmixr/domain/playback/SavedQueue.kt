package io.github.pranavm716.vgmixr.domain.playback

/**
 * The play queue as saved for after Android kills the app: its [entries], the [current] one, how far
 * into it playback was ([positionMs]) and how long it is ([durationMs], null if not known), for the
 * seek bar until the track is loaded again.
 */
data class SavedQueue(
    val entries: List<QueueEntry>,
    val current: Int,
    val positionMs: Long,
    val durationMs: Long? = null
) {
    /**
     * The queue to restore: none when it is empty. A current entry out of range (a damaged save)
     * becomes the nearest one, from its start; a negative position becomes the start.
     */
    fun restorable(): SavedQueue? {
        if (entries.isEmpty()) return null
        val index = current.coerceIn(entries.indices)
        if (index != current) return copy(current = index, positionMs = 0, durationMs = null)
        return copy(positionMs = positionMs.coerceAtLeast(0))
    }
}

/** Where the queue is saved, so it survives the app being killed. */
interface QueueStore {
    /** The last saved queue, or null if there is none (or it can't be read). */
    fun load(): SavedQueue?

    /** Saves [queue], replacing the last one; an empty queue clears it. */
    fun save(queue: SavedQueue)
}
