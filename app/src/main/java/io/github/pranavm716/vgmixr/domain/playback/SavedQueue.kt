package io.github.pranavm716.vgmixr.domain.playback

/**
 * The play queue as saved for after Android kills the app: its [entries], the [current] one and
 * how far into it playback was ([positionMs]).
 */
data class SavedQueue(val entries: List<QueueEntry>, val current: Int, val positionMs: Long) {
    /**
     * The queue to restore: none when it is empty. A current entry out of range (a damaged save)
     * becomes the nearest one, from its start; a negative position becomes the start.
     */
    fun restorable(): SavedQueue? {
        if (entries.isEmpty()) return null
        val index = current.coerceIn(entries.indices)
        val position = if (index == current) positionMs.coerceAtLeast(0) else 0
        return copy(current = index, positionMs = position)
    }
}

/** Where the queue is saved, so it survives the app being killed. */
interface QueueStore {
    /** The last saved queue, or null if there is none (or it can't be read). */
    fun load(): SavedQueue?

    /** Saves [queue], replacing the last one; an empty queue clears it. */
    fun save(queue: SavedQueue)
}
