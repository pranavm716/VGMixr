package io.github.pranavm716.vgmixr.ui.queue

/** A queued row as laid out: its queue entry [index] and where it spans on screen. */
data class RowSpan(val index: Int, val top: Float, val bottom: Float)

/**
 * The queued row the dragged one ([dragged]) should take the place of: the other row its center
 * ([centerY]) is over, or null over its own place or past the queued rows (so it stays inside
 * "Next in queue").
 */
fun hoveredRow(centerY: Float, rows: List<RowSpan>, dragged: Int): Int? =
    rows.firstOrNull { it.index != dragged && centerY >= it.top && centerY < it.bottom }?.index

/**
 * How far to scroll per frame while a finger at [fingerY] drags a row: toward the top within
 * [edge] of [top], toward the bottom within [edge] of [bottom], up to [max] at (or past) the edge.
 */
fun autoScrollSpeed(fingerY: Float, top: Float, bottom: Float, edge: Float, max: Float): Float =
    when {
        fingerY < top + edge -> -max * ((top + edge - fingerY) / edge).coerceAtMost(1f)
        fingerY > bottom - edge -> max * ((fingerY - (bottom - edge)) / edge).coerceAtMost(1f)
        else -> 0f
    }

/**
 * Whether to keep scrolling by [speed]: only while the queue's row at that end ([edgeRow], its last
 * row going down, its first going up; null when off screen) is still partly out of the viewport
 * ([top] to [bottom]). Past it the dragged row, held inside the queue, would scroll out of view.
 */
fun canAutoScroll(speed: Float, edgeRow: RowSpan?, top: Float, bottom: Float): Boolean = when {
    edgeRow == null -> true
    speed > 0f -> edgeRow.bottom > bottom
    speed < 0f -> edgeRow.top < top
    else -> false
}

/**
 * The list keys of the queued rows, playing [newTracks] in order, carried over from the rows
 * before ([old], track to key) so a row that stays keeps its key: a removal or a move must not
 * re-key the rows it passes, or the list animates them again (and a row slid aside to be removed
 * would hand its state to another copy of its track). Rows kept in place are matched by a longest
 * common run of tracks; a row that moved takes an unmatched key of its track; new rows get [fresh].
 */
fun carryKeys(
    old: List<Pair<String, String>>,
    newTracks: List<String>,
    fresh: () -> String
): List<String> {
    val oldTracks = old.map { it.first }
    // lcs[i][j]: the longest common run of oldTracks from i and newTracks from j.
    val lcs = Array(oldTracks.size + 1) { IntArray(newTracks.size + 1) }
    for (i in oldTracks.indices.reversed()) {
        for (j in newTracks.indices.reversed()) {
            lcs[i][j] = if (oldTracks[i] == newTracks[j]) {
                lcs[i + 1][j + 1] + 1
            } else {
                maxOf(lcs[i + 1][j], lcs[i][j + 1])
            }
        }
    }
    val keys = arrayOfNulls<String>(newTracks.size)
    val used = BooleanArray(old.size)
    var i = 0
    var j = 0
    while (i < oldTracks.size && j < newTracks.size) {
        when {
            oldTracks[i] == newTracks[j] -> {
                keys[j] = old[i].second
                used[i] = true
                i++
                j++
            }

            lcs[i + 1][j] >= lcs[i][j + 1] -> i++

            else -> j++
        }
    }
    return newTracks.mapIndexed { at, track ->
        keys[at] ?: old.indices.firstOrNull { !used[it] && oldTracks[it] == track }
            ?.let {
                used[it] = true
                old[it].second
            }
            ?: fresh()
    }
}

/**
 * Keeps the queued rows' keys from one queue to the next. A removal or a move made on this screen
 * is told first ([removed], [moved]): the keys then follow it exactly, which a comparison can't
 * when the rows are copies of one track. Other changes (a queued track starting to play, tracks
 * added) are matched by [carryKeys].
 */
class QueueKeys {
    private var last: List<Pair<String, String>> = emptyList()
    private var lastEntries: List<Int> = emptyList()
    private var lastQueue: Any? = null
    private var count = 0
    private var edit: ((List<Pair<String, String>>) -> List<Pair<String, String>>)? = null
    private var editedSize = -1

    /** Entry [index] is being removed from the queue. */
    fun removed(index: Int) {
        val at = lastEntries.indexOf(index).takeIf { it >= 0 } ?: return
        edit = { rows -> rows.filterIndexed { i, _ -> i != at } }
        editedSize = last.size - 1
    }

    /** Entry [from] is being moved to entry [to]. */
    fun moved(from: Int, to: Int) {
        val at = lastEntries.indexOf(from).takeIf { it >= 0 } ?: return
        val target = lastEntries.indexOf(to).takeIf { it >= 0 } ?: return
        edit = { rows -> rows.toMutableList().apply { add(target, removeAt(at)) } }
        editedSize = last.size
    }

    /** The key of each row of [queue] (entry index and track id), by entry index. */
    fun keysFor(queue: Any, rows: List<Pair<Int, String>>): Map<Int, String> {
        if (queue !== lastQueue) {
            val tracks = rows.map { it.second }
            // The told edit, if the new queue is what it makes; else a comparison.
            val edited = edit?.takeIf { editedSize == rows.size }?.invoke(last)
            last = if (edited != null && edited.map { it.first } == tracks) {
                edited
            } else {
                tracks.zip(carryKeys(last, tracks) { "upnext-${count++}" })
            }
            edit = null
            lastEntries = rows.map { it.first }
            lastQueue = queue
        }
        return rows.map { it.first }.zip(last.map { it.second }).toMap()
    }
}

/**
 * The list keys of the "Next from" rows, playing [tracks] in order: each by its track, and by its
 * copy counted from the end, so a row leaving from in front of another copy doesn't hand it its key.
 * Not by queue position, which a track moving to the queue shifts: the list would lose its place.
 * (The list can hold thousands of tracks, too many for [carryKeys].)
 */
fun nextFromKeys(tracks: List<String>): List<String> {
    val copies = mutableMapOf<String, Int>()
    return tracks.asReversed().map { id ->
        val copy = copies.merge(id, 1, Int::plus)
        "nextfrom-$id-$copy"
    }.asReversed()
}

/** How far to scroll so [row] is wholly inside the viewport ([top] to [bottom]); 0 if it is. */
fun scrollIntoView(row: RowSpan, top: Float, bottom: Float): Float = when {
    row.top < top -> row.top - top
    row.bottom > bottom -> row.bottom - bottom
    else -> 0f
}

/**
 * Where to draw a dragged row laid out at [top], [size] tall, that the finger has moved by
 * [offset]: following it, but held wholly inside the viewport ([viewTop] to [viewBottom]), since
 * the list cuts off anything past its edges.
 */
fun drawnOffset(offset: Float, top: Float, size: Float, viewTop: Float, viewBottom: Float): Float =
    offset.coerceIn(viewTop - top, viewBottom - size - top)
