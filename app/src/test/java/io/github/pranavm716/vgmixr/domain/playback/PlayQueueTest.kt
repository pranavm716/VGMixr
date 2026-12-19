package io.github.pranavm716.vgmixr.domain.playback

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayQueueTest {
    private val rse = QueueContext.Family("rse")

    private fun context(vararg ids: String) = ids.map { QueueEntry(it, rse) }

    private fun queued(vararg ids: String) = ids.map { QueueEntry(it, QueueContext.Queue) }

    /** Entries of the tapped list, [ids] at its positions [from], [from] + 1, … */
    private fun listed(from: Int, vararg ids: String) =
        ids.mapIndexed { i, id -> QueueEntry(id, rse, listIndex = from + i) }

    private val family = listOf("a", "b", "c", "d")

    @Test
    fun `tapping a track plays it, with the family before it for previous and after it for next`() {
        val edit = PlayQueue.EMPTY.playFrom(family, rse, index = 2)

        assertEquals(QueueEdit.Replace(listed(0, "a", "b", "c", "d"), startIndex = 2), edit)
    }

    @Test
    fun `tapping keeps the tracks waiting in the queue, right after the tapped one`() {
        val queue = PlayQueue(context("x") + queued("q1", "q2") + context("y"), current = 0)

        val edit = queue.playFrom(family, rse, index = 1)

        assertEquals(
            QueueEdit.Replace(listed(0, "a", "b") + queued("q1", "q2") + listed(2, "c", "d"), 1),
            edit
        )
    }

    @Test
    fun `queued tracks already played, or playing, are dropped by a tap`() {
        val queue = PlayQueue(queued("done") + queued("now") + queued("next"), current = 1)

        val edit = queue.playFrom(family, rse, index = 0)

        assertEquals(
            QueueEdit.Replace(listed(0, "a") + queued("next") + listed(1, "b", "c", "d"), 0),
            edit
        )
    }

    @Test
    fun `playing a whole list with shuffle off starts at its first track, in order`() {
        val queue = PlayQueue(context("x") + queued("q1"), current = 0)

        val edit = queue.playAll(family, rse, shuffle = false)

        assertEquals(
            QueueEdit.Replace(listed(0, "a") + queued("q1") + listed(1, "b", "c", "d"), 0),
            edit
        )
    }

    @Test
    fun `playing a whole list with shuffle off continues after its last heard track, wrapping`() {
        val queue = PlayQueue(context("x") + queued("q1"), current = 0)
        // b heard last, d before it.
        val lastPlayed = mapOf("b" to 0, "d" to 1)

        val edit = queue.playAll(family, rse, shuffle = false, lastPlayed = lastPlayed)

        assertEquals(
            QueueEdit.Replace(
                listed(2, "c") + queued("q1") + listed(3, "d") + listed(0, "a", "b"),
                0
            ),
            edit
        )
    }

    @Test
    fun `with shuffle off, a list whose last track was heard last starts at its first`() {
        val edit = PlayQueue.EMPTY.playAll(
            family,
            rse,
            shuffle = false,
            lastPlayed = mapOf("d" to 0)
        )

        assertEquals(QueueEdit.Replace(listed(0, "a", "b", "c", "d"), 0), edit)
    }

    @Test
    fun `tracks heard only outside the list don't move where it starts`() {
        val lastPlayed = mapOf("elsewhere" to 0, "b" to 1)

        val edit = PlayQueue.EMPTY.playAll(family, rse, shuffle = false, lastPlayed = lastPlayed)

        assertEquals(QueueEdit.Replace(listed(2, "c", "d") + listed(0, "a", "b"), 0), edit)
    }

    @Test
    fun `a track listed twice continues after its last copy`() {
        val list = listOf("a", "b", "a", "c")

        val edit = PlayQueue.EMPTY.playAll(list, rse, shuffle = false, lastPlayed = mapOf("a" to 0))

        assertEquals(QueueEdit.Replace(listed(3, "c") + listed(0, "a", "b", "a"), 0), edit)
    }

    @Test
    fun `playing a whole list with shuffle on starts at a random track, the rest shuffled`() {
        val queue = PlayQueue(context("x") + queued("q1"), current = 0)

        val firsts = (0 until 20).map { seed ->
            val edit = queue.playAll(family, rse, shuffle = true, random = Random(seed))
            assertEquals(0, edit.startIndex)
            // The queue still waits right after the first track; every list track plays once.
            assertEquals(queued("q1"), edit.entries.subList(1, 2))
            val listed = edit.entries.filter { it.listIndex != null }
            assertEquals(family.sorted(), listed.map { it.trackId }.sorted())
            listed.forEach { assertEquals(family.indexOf(it.trackId), it.listIndex) }
            edit.entries.first().trackId
        }

        assertEquals(family.toSet(), firsts.toSet())
    }

    @Test
    fun `adding goes after the current track, ahead of the rest of the family`() {
        val queue = PlayQueue(context("a", "b", "c"), current = 1)

        assertEquals(
            QueueEdit.Insert(index = 2, queued("q1")),
            queue.add(listOf("q1"), hasEnded = false)
        )
    }

    @Test
    fun `adding again goes after the tracks added before, so the queue keeps its order`() {
        val queue = PlayQueue(context("a", "b") + queued("q1", "q2") + context("c"), current = 1)

        assertEquals(
            QueueEdit.Insert(index = 4, queued("q3", "q4")),
            queue.add(listOf("q3", "q4"), hasEnded = false)
        )
    }

    @Test
    fun `adding while a queued track plays goes after the rest of the queue`() {
        val queue = PlayQueue(context("a") + queued("q1", "q2") + context("b"), current = 1)

        assertEquals(QueueEdit.Insert(3, queued("q3")), queue.add(listOf("q3"), hasEnded = false))
    }

    @Test
    fun `adding to an empty queue starts playing`() {
        assertEquals(
            QueueEdit.Replace(queued("q1", "q2"), startIndex = 0),
            PlayQueue.EMPTY.add(listOf("q1", "q2"), hasEnded = false)
        )
    }

    @Test
    fun `adding after playback ended starts playing`() {
        val queue = PlayQueue(context("a", "b"), current = 1)

        assertEquals(QueueEdit.Replace(queued("q1"), 0), queue.add(listOf("q1"), hasEnded = true))
    }

    @Test
    fun `playing now plays it next to the current track, ahead of the queue and the family`() {
        val queue = PlayQueue(context("a", "b") + queued("q1") + context("c"), current = 1)

        assertEquals(
            listOf(QueueEdit.Insert(index = 2, queued("x")), QueueEdit.Seek(2)),
            queue.playNow("x", hasEnded = false)
        )
    }

    @Test
    fun `playing now with nothing to play, or after playback ended, just plays it`() {
        val ended = PlayQueue(context("a", "b"), current = 1)

        assertEquals(
            listOf(QueueEdit.Replace(queued("x"), 0)),
            PlayQueue.EMPTY.playNow("x", hasEnded = false)
        )
        assertEquals(listOf(QueueEdit.Replace(queued("x"), 0)), ended.playNow("x", hasEnded = true))
    }

    @Test
    fun `moving a queued track moves it within next in queue`() {
        // a, [b], q1, q2, q3, c
        val queue =
            PlayQueue(context("a", "b") + queued("q1", "q2", "q3") + context("c"), current = 1)

        assertEquals(listOf(QueueEdit.Move(2, 3, 4)), queue.move(from = 2, to = 4))
        assertEquals(listOf(QueueEdit.Move(4, 5, 2)), queue.move(from = 4, to = 2))
    }

    @Test
    fun `a move onto itself, or out of next in queue, does nothing`() {
        val queue =
            PlayQueue(context("a", "b") + queued("q1", "q2", "q3") + context("c"), current = 1)

        assertEquals(emptyList<QueueEdit>(), queue.move(from = 3, to = 3))
        assertEquals(emptyList<QueueEdit>(), queue.move(from = 2, to = 5))
        assertEquals(emptyList<QueueEdit>(), queue.move(from = 2, to = 1))
        assertEquals(emptyList<QueueEdit>(), queue.move(from = 5, to = 2))
    }

    @Test
    fun `the queue tells what is next in queue and what is next from the family`() {
        val queue =
            PlayQueue(context("a", "b") + queued("q1", "q2") + context("c", "d"), current = 1)

        assertEquals(queued("q1", "q2"), queue.upNext)
        assertEquals(context("c", "d"), queue.nextFromContext)
    }

    @Test
    fun `a tapped track remembers the family it was tapped in, and a swiped-in one the queue`() {
        val queue = PlayQueue(queued("q1"), current = 0)

        val edit = queue.playFrom(listOf("x"), QueueContext.Family("frlg"), index = 0)

        assertEquals(
            QueueEdit.Replace(
                listOf(QueueEntry("x", QueueContext.Family("frlg"), listIndex = 0)) +
                    queued("q1").drop(1),
                0
            ),
            edit
        )
        assertEquals(true, QueueEntry("q", QueueContext.Queue).queued)
        assertEquals(false, QueueEntry("x", QueueContext.Family("frlg")).queued)
    }

    @Test
    fun `a context survives being written as a key and read back`() {
        listOf(QueueContext.Queue, QueueContext.Remixes, QueueContext.Family("rse")).forEach {
            assertEquals(it, QueueContext.fromKey(it.key))
        }
        assertEquals(null, QueueContext.fromKey("nonsense"))
    }

    @Test
    fun `a playlist context survives being written as a key and read back`() {
        assertEquals(QueueContext.Playlist(7), QueueContext.fromKey(QueueContext.Playlist(7).key))
        assertEquals(null, QueueContext.fromKey("playlist:abc"))
    }

    @Test
    fun `removing a track takes out each of its entries, keeping the current one`() {
        val queue = PlayQueue(context("x", "a") + queued("x") + context("b", "x"), current = 1)

        val edits = queue.removeTrack("x")

        assertEquals(PlayQueue(context("a", "b"), current = 0), queue.applying(edits))
    }

    @Test
    fun `removing the playing track moves on to the entry after it, as the player does`() {
        val queue = PlayQueue(context("a", "x", "b", "x", "c"), current = 1)

        assertEquals(
            PlayQueue(context("a", "b", "c"), current = 1),
            queue.applying(queue.removeTrack("x"))
        )
    }

    @Test
    fun `removing the playing last track leaves the one before it current`() {
        val queue = PlayQueue(context("a", "x"), current = 1)

        assertEquals(PlayQueue(context("a"), current = 0), queue.applying(queue.removeTrack("x")))
    }

    @Test
    fun `removing a track the queue doesn't have changes nothing`() {
        assertEquals(emptyList<QueueEdit>(), PlayQueue(context("a"), current = 0).removeTrack("x"))
    }
}
