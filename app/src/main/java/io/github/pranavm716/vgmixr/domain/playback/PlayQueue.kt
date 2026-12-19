package io.github.pranavm716.vgmixr.domain.playback

import io.github.pranavm716.vgmixr.domain.catalog.CatalogTrack
import io.github.pranavm716.vgmixr.domain.usertrack.UserTrackId
import kotlin.random.Random

/**
 * A track in the play queue and where it plays from. [queued] is true for one the user added
 * ("Next in queue"). [listIndex] is a tapped track's place in the list it was tapped in, so turning
 * shuffle off can put the list back in order; null for a queued one, and for one played out of turn
 * from the queue screen (see [PlayQueue.jumpTo]).
 */
data class QueueEntry(val trackId: String, val context: QueueContext, val listIndex: Int? = null) {
    val queued: Boolean get() = context == QueueContext.Queue
}

/** Where a queued track plays from, as now playing's "Playing from" says. */
sealed interface QueueContext {
    /** Tapped in a family's track list. */
    data class Family(val familyId: String) : QueueContext

    /** Tapped in a playlist. */
    data class Playlist(val playlistId: Long) : QueueContext

    /** Added with swipe to queue. */
    data object Queue : QueueContext

    /** Tapped in the Remixes tab, or a user track tapped anywhere but a playlist. */
    data object Remixes : QueueContext

    /** A long press on the Games tab, with more than one family chosen in Settings. */
    data object Games : QueueContext

    /** A long press on the Playlists tab, with more than one playlist chosen in Settings. */
    data object Playlists : QueueContext

    /** The context as a short string, to carry it with a player item. */
    val key: String
        get() = when (this) {
            is Family -> "$FAMILY_PREFIX$familyId"
            is Playlist -> "$PLAYLIST_PREFIX$playlistId"
            Queue -> QUEUE_KEY
            Remixes -> REMIXES_KEY
            Games -> GAMES_KEY
            Playlists -> PLAYLISTS_KEY
        }

    companion object {
        private const val FAMILY_PREFIX = "family:"
        private const val PLAYLIST_PREFIX = "playlist:"
        private const val QUEUE_KEY = "queue"
        private const val REMIXES_KEY = "remixes"
        private const val GAMES_KEY = "games"
        private const val PLAYLISTS_KEY = "playlists"

        fun fromKey(key: String): QueueContext? = when {
            key == QUEUE_KEY -> Queue

            key == REMIXES_KEY -> Remixes

            key == GAMES_KEY -> Games

            key == PLAYLISTS_KEY -> Playlists

            key.startsWith(FAMILY_PREFIX) -> Family(key.removePrefix(FAMILY_PREFIX))

            key.startsWith(PLAYLIST_PREFIX) ->
                key.removePrefix(PLAYLIST_PREFIX).toLongOrNull()?.let(::Playlist)

            else -> null
        }
    }
}

/**
 * Where a track plays from when nothing else says: Remixes for a user track (a remix too, though
 * it has its original's family), else its family.
 */
fun CatalogTrack.homeContext(): QueueContext {
    val familyId = familyId
    return if (familyId == null || UserTrackId.isUserTrack(id)) {
        QueueContext.Remixes
    } else {
        QueueContext.Family(familyId)
    }
}

/**
 * The player's queue, Spotify-style: `[earlier tracks…, current, Next in queue…, Next from the
 * family…]`. Tracks the user adds play right after the current one, ahead of the rest of what was
 * tapped. [current] is -1 when the queue is empty. The rules only compute edits; the player applies
 * them.
 */
data class PlayQueue(val entries: List<QueueEntry>, val current: Int) {
    /** "Next in queue": the added tracks waiting after the current one. */
    val upNext: List<QueueEntry> get() = entries.drop(current + 1).takeWhile { it.queued }

    /** "Next from": the rest of the tapped list, after the queue. */
    val nextFromContext: List<QueueEntry> get() = entries.drop(current + 1 + upNext.size)

    /**
     * Tapping track [index] of [trackIds], tapped in [context]: it plays now, the queue still waits
     * right after it, and the rest of [trackIds] follows. The tracks before it stay, so "previous"
     * walks back through them. With [shuffle] on, the rest of [trackIds] follows shuffled instead,
     * all of it, so nothing waits behind for "previous". The tracks heard most recently
     * ([lastPlayed]) come last in it (see [smartShuffled]); the tapped one plays first anyway.
     */
    fun playFrom(
        trackIds: List<String>,
        context: QueueContext,
        index: Int,
        shuffle: Boolean = false,
        random: Random = Random.Default,
        lastPlayed: Map<String, Int> = emptyMap()
    ): QueueEdit.Replace {
        val tapped = trackIds.mapIndexed { i, id -> QueueEntry(id, context, listIndex = i) }
        if (shuffle) {
            val rest = smartShuffled(
                tapped.take(index) + tapped.drop(index + 1),
                QueueEntry::trackId,
                lastPlayed,
                random
            )
            return QueueEdit.Replace(listOf(tapped[index]) + upNext + rest, startIndex = 0)
        }
        return QueueEdit.Replace(
            tapped.take(index + 1) + upNext + tapped.drop(index + 1),
            startIndex = index
        )
    }

    /**
     * Playing all of [trackIds] (a long-pressed family or playlist). With [shuffle] off it carries
     * on where listening left off: from the track after the list's most recently heard one
     * ([lastPlayed]; its last copy if listed twice), through the end and round from the first, so
     * the whole list plays; with none heard, or the last track heard last, from the first. Queued
     * tracks still wait right after the first one. With [shuffle] on it starts at a random track and
     * the rest follows shuffled: the first of the smart shuffle, so not one heard lately when there
     * is a choice.
     */
    fun playAll(
        trackIds: List<String>,
        context: QueueContext,
        shuffle: Boolean,
        random: Random = Random.Default,
        lastPlayed: Map<String, Int> = emptyMap()
    ): QueueEdit.Replace {
        if (shuffle) {
            val first =
                smartShuffled(trackIds.indices.toList(), {
                    trackIds[it]
                }, lastPlayed, random).first()
            return playFrom(trackIds, context, first, shuffle = true, random, lastPlayed)
        }
        val lastHeard = trackIds.indices
            .filter { trackIds[it] in lastPlayed }
            .minByOrNull { lastPlayed.getValue(trackIds[it]) }
            ?.let { heard -> trackIds.lastIndexOf(trackIds[heard]) }
        val start = lastHeard?.let { (it + 1) % trackIds.size } ?: 0
        if (start == 0) return playFrom(trackIds, context, 0)
        val listed = trackIds.mapIndexed { i, id -> QueueEntry(id, context, listIndex = i) }
        val rotated = listed.drop(start) + listed.take(start)
        return QueueEdit.Replace(listOf(rotated.first()) + upNext + rotated.drop(1), startIndex = 0)
    }

    /**
     * Adding [trackIds] puts them at the end of "Next in queue". With nothing to play (an empty
     * queue, or playback that ended) they start playing instead, since nothing would show they were
     * added.
     */
    fun add(trackIds: List<String>, hasEnded: Boolean): QueueEdit {
        val added = trackIds.map { QueueEntry(it, QueueContext.Queue) }
        return if (entries.isEmpty() || hasEnded) {
            QueueEdit.Replace(added, startIndex = 0)
        } else {
            QueueEdit.Insert(current + 1 + upNext.size, added)
        }
    }

    /**
     * Playing [trackId] now (a left swipe on a track row): it plays at once, right after the
     * current track, which stays behind it for "previous"; "Next in queue" and "Next from" carry on
     * after it untouched. With nothing to play it just plays, as [add] does.
     */
    fun playNow(trackId: String, hasEnded: Boolean): List<QueueEdit> {
        val entry = QueueEntry(trackId, QueueContext.Queue)
        if (entries.isEmpty() || hasEnded) return listOf(QueueEdit.Replace(listOf(entry), 0))
        return listOf(QueueEdit.Insert(current + 1, listOf(entry)), QueueEdit.Seek(current + 1))
    }

    /**
     * Tapping entry [index] on the queue screen: it plays now, leaving its place, and everything
     * else still to come keeps its order. The current track stays behind it for "previous". A
     * "Next from" track keeps its context but gives up its [QueueEntry.listIndex], so the list goes
     * on from where it was ([unshuffle], [resort]) and doesn't play it again.
     */
    fun jumpTo(index: Int): List<QueueEdit> {
        if (index == current || index !in entries.indices) return emptyList()
        val next = current + 1
        // Back to a played track, or on to the next one as it would play anyway.
        if (index <= next) return listOf(QueueEdit.Seek(index))
        val entry = entries[index]
        val lifted = if (entry.listIndex == null) {
            listOf(QueueEdit.Move(index, index + 1, next))
        } else {
            listOf(
                QueueEdit.Remove(index, index + 1),
                QueueEdit.Insert(next, listOf(entry.copy(listIndex = null)))
            )
        }
        return lifted + QueueEdit.Seek(next)
    }

    /**
     * Swiping entry [index] of "Next from" to the queue: it leaves its place for the end of "Next
     * in queue", so it plays once.
     */
    fun moveToQueue(index: Int): List<QueueEdit> = if (index in nextFromStart until entries.size) {
        listOf(
            QueueEdit.Remove(index, index + 1),
            QueueEdit.Insert(
                nextFromStart,
                listOf(QueueEntry(entries[index].trackId, QueueContext.Queue))
            )
        )
    } else {
        emptyList()
    }

    /** Removes upcoming entry [index], in "Next in queue" or "Next from"; played ones stay. */
    fun remove(index: Int): List<QueueEdit> = if (index in current + 1 until entries.size) {
        listOf(QueueEdit.Remove(index, index + 1))
    } else {
        emptyList()
    }

    /**
     * Moves queued entry [from] to [to] (a drag on the queue screen): both must be in "Next in
     * queue", so a track never moves into the one playing or into "Next from".
     */
    fun move(from: Int, to: Int): List<QueueEdit> {
        val queued = current + 1 until nextFromStart
        if (from == to || from !in queued || to !in queued) return emptyList()
        return listOf(QueueEdit.Move(from, from + 1, to))
    }

    /**
     * Takes every entry of [trackId] out, the playing one too (a deleted remix): the player then
     * plays the entry after it, keeping play or pause. Last first, so earlier indices hold.
     */
    fun removeTrack(trackId: String): List<QueueEdit> = entries.indices
        .filter { entries[it].trackId == trackId }
        .sortedDescending()
        .map { QueueEdit.Remove(it, it + 1) }

    /** Empties "Next in queue"; the current track keeps playing. */
    fun clearQueue(): List<QueueEdit> = if (upNext.isEmpty()) {
        emptyList()
    } else {
        listOf(QueueEdit.Remove(current + 1, current + 1 + upNext.size))
    }

    /** Where "Next from" starts: after the current track and "Next in queue". */
    private val nextFromStart: Int get() = current + 1 + upNext.size

    /**
     * Turning shuffle on shuffles "Next from" only; "Next in queue" and the tracks played stay as
     * they are. The tracks heard most recently ([lastPlayed]) come last (see [smartShuffled]).
     */
    fun shuffle(random: Random, lastPlayed: Map<String, Int> = emptyMap()): List<QueueEdit> {
        if (nextFromContext.size < 2) return emptyList()
        val order = smartShuffled(
            (nextFromStart until entries.size).toList(),
            { entries[it].trackId },
            lastPlayed,
            random
        )
        return listOf(QueueEdit.Rearrange(nextFromStart, entries.size, order))
    }

    /**
     * Turning shuffle off makes "Next from" the whole list after the current track, in list order,
     * tracks that played while shuffled included. If a queued track plays, the list goes on after
     * the last list track that played. Tracks removed from the list stay removed; tracks outside the
     * list (queued, or played out of turn) left in "Next from" by going back past them come first.
     */
    fun unshuffle(): List<QueueEdit> {
        val anchor = entries.take(current + 1).lastOrNull { it.listIndex != null }?.listIndex
            ?: return emptyList()
        // Each list position once, at its last place in the queue (the upcoming copy if any).
        val placeOf = entries.withIndex()
            .mapNotNull { (i, entry) -> entry.listIndex?.let { it to i } }
            .toMap()
        // Tracks outside the list left in "Next from" (by going back past them) stay, ahead of it.
        val stranded = (nextFromStart until entries.size).filter { entries[it].listIndex == null }
        val order = stranded + placeOf.filterKeys { it > anchor }.toSortedMap().values
        val unchanged = order == (nextFromStart until entries.size).toList()
        return if (unchanged) {
            emptyList()
        } else {
            listOf(QueueEdit.Rearrange(nextFromStart, entries.size, order))
        }
    }

    /** The collection playing: the context of the last list track played, if any. */
    val playingContext: QueueContext?
        get() = entries.take(current + 1).lastOrNull { it.listIndex != null }?.context

    /**
     * The collection tapped in [context] was sorted anew into [trackIds]. If it is the one playing
     * (the context of the last list track played), its entries take their new list positions, so
     * turning shuffle off later follows the new order. With [shuffle] off, "Next from" becomes
     * every track after the current one in the new order, except those played out of turn from the
     * queue screen; with it on, the shuffled order stays. Queued tracks are untouched.
     */
    fun resort(context: QueueContext, trackIds: List<String>, shuffle: Boolean): List<QueueEdit> {
        if (playingContext != context) return emptyList()
        val position = trackIds.withIndex().associate { (i, id) -> id to i }
        val listIndices = entries.map {
            if (it.context == context && it.listIndex != null) position[it.trackId] else null
        }
        val relist = if (listIndices == entries.map { it.listIndex }) {
            emptyList()
        } else {
            listOf(QueueEdit.Relist(listIndices))
        }
        if (shuffle) return relist
        val relisted = applying(relist)
        val anchor = relisted.entries.take(current + 1).lastOrNull { it.listIndex != null }
            ?.listIndex ?: return relist
        // The whole rest of the list, not only the tracks the queue still holds, but without those
        // played out of turn; tracks outside the list left in "Next from" (by going back past them)
        // stay, ahead of it.
        val start = nextFromStart
        val stranded = entries.drop(start).filter { it.listIndex == null }
        val playedOutOfTurn = entries.filter { it.context == context && it.listIndex == null }
            .mapTo(mutableSetOf()) { it.trackId }
        val rest = trackIds.withIndex().drop(anchor + 1)
            .filter { (_, id) -> id !in playedOutOfTurn }
            .map { (i, id) -> QueueEntry(id, context, i) }
        val next = stranded + rest
        if (next == relisted.entries.drop(start)) return relist
        return relist + buildList<QueueEdit> {
            if (start < entries.size) add(QueueEdit.Remove(start, entries.size))
            if (next.isNotEmpty()) add(QueueEdit.Insert(start, next))
        }
    }

    /** The queue after [edits], applied in order as the player applies them. */
    fun applying(edits: List<QueueEdit>): PlayQueue = edits.fold(this) { queue, edit ->
        queue.applying(edit)
    }

    private fun applying(edit: QueueEdit): PlayQueue {
        // Tracks the current entry by marking it, so moves and removals can't lose it.
        val marked = entries.mapIndexed { i, entry -> entry to (i == current) }
        val result: List<Pair<QueueEntry, Boolean>> = when (edit) {
            is QueueEdit.Replace -> return PlayQueue(edit.entries, edit.startIndex)

            is QueueEdit.Seek -> return copy(current = edit.index)

            is QueueEdit.Relist -> return copy(
                entries = entries.zip(edit.listIndices) { entry, index ->
                    entry.copy(listIndex = index)
                }
            )

            is QueueEdit.Insert ->
                marked.take(edit.index) + edit.entries.map { it to false } + marked.drop(edit.index)

            is QueueEdit.Remove -> marked.take(edit.from) + marked.drop(edit.to)

            is QueueEdit.Rearrange ->
                marked.take(edit.from) + edit.sourceIndices.map { entries[it] to false } +
                    marked.drop(edit.to)

            is QueueEdit.Move -> {
                val moving = marked.subList(edit.from, edit.to)
                val rest = marked.take(edit.from) + marked.drop(edit.to)
                rest.take(edit.newIndex) + moving + rest.drop(edit.newIndex)
            }
        }
        val kept = result.indexOfFirst { it.second }
        // A removed current entry hands over to the one after it, or the last, as the player does.
        val removedAt = (edit as? QueueEdit.Remove)?.takeIf { current in it.from until it.to }?.from
        val newCurrent = if (kept < 0 && removedAt != null) {
            removedAt.coerceAtMost(result.size - 1)
        } else {
            kept
        }
        return PlayQueue(result.map { it.first }, newCurrent)
    }

    companion object {
        val EMPTY = PlayQueue(emptyList(), current = -1)
    }
}

/** A change to the player's queue. */
sealed interface QueueEdit {
    /** Replace the whole queue and play [startIndex] from its start. */
    data class Replace(val entries: List<QueueEntry>, val startIndex: Int) : QueueEdit

    /** Insert [entries] at [index] without interrupting playback. */
    data class Insert(val index: Int, val entries: List<QueueEntry>) : QueueEdit

    /** Move entries [from] until [to] so the first lands at [newIndex] of the list without them. */
    data class Move(val from: Int, val to: Int, val newIndex: Int) : QueueEdit

    /** Remove entries [from] until [to]. */
    data class Remove(val from: Int, val to: Int) : QueueEdit

    /**
     * Replace entries [from] until [to] with the entries now at [sourceIndices], which may repeat
     * ones elsewhere in the queue. The player reuses its own items for them.
     */
    data class Rearrange(val from: Int, val to: Int, val sourceIndices: List<Int>) : QueueEdit

    /**
     * Give each entry its new place in its list, one [listIndices] item per entry (null for a
     * queued one), without moving or interrupting any.
     */
    data class Relist(val listIndices: List<Int?>) : QueueEdit

    /** Play entry [index] from its start. */
    data class Seek(val index: Int) : QueueEdit
}
