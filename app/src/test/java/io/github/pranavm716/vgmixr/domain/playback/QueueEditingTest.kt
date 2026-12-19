package io.github.pranavm716.vgmixr.domain.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class QueueEditingTest {
    private val rse = QueueContext.Family("rse")

    private fun context(vararg ids: String) = ids.map { QueueEntry(it, rse) }

    private fun queued(vararg ids: String) = ids.map { QueueEntry(it, QueueContext.Queue) }

    // [history h, current c, queued q1 q2 q3, context x y z]
    private val queue = PlayQueue(
        context("h", "c") + queued("q1", "q2", "q3") + context("x", "y", "z"),
        current = 1
    )

    private fun PlayQueue.ids() = entries.map { it.trackId }

    private fun PlayQueue.currentId() = entries[current].trackId

    /** The list a..f at its positions, b playing, q1 and q2 waiting in the queue. */
    private val listed = PlayQueue(
        listOf(at("a", 0), at("b", 1)) + queued("q1", "q2") +
            listOf(at("c", 2), at("d", 3), at("e", 4), at("f", 5)),
        current = 1
    )

    private fun at(id: String, index: Int) = QueueEntry(id, rse, listIndex = index)

    private fun PlayQueue.tap(id: String) = applying(
        jumpTo(entries.withIndex().first { (i, entry) -> i > current && entry.trackId == id }.index)
    )

    @Test
    fun `tapping a queued track plays it and keeps the queued tracks before it`() {
        val after = queue.tap("q3")

        assertEquals(listOf("h", "c", "q3", "q1", "q2", "x", "y", "z"), after.ids())
        assertEquals("q3", after.currentId())
        assertEquals(queued("q1", "q2"), after.upNext)
    }

    @Test
    fun `tapping the first queued track plays it and keeps the rest of the queue`() {
        val after = queue.tap("q1")

        assertEquals(listOf("h", "c", "q1", "q2", "q3", "x", "y", "z"), after.ids())
        assertEquals("q1", after.currentId())
        assertEquals(queued("q2", "q3"), after.upNext)
    }

    @Test
    fun `tapping a track of the family plays it once, and the rest keeps its order`() {
        val after = listed.tap("e")

        assertEquals(listOf("a", "b", "e", "q1", "q2", "c", "d", "f"), after.ids())
        assertEquals("e", after.currentId())
        assertEquals(queued("q1", "q2"), after.upNext)
        assertEquals(listOf(at("c", 2), at("d", 3), at("f", 5)), after.nextFromContext)
    }

    @Test
    fun `a tapped track still plays from its family, but gives up its place in the list`() {
        val after = listed.tap("e")

        assertEquals(QueueEntry("e", rse, listIndex = null), after.entries[after.current])
        assertEquals(rse, after.playingContext)
    }

    @Test
    fun `tapping one track after another keeps everything else in order`() {
        val after = listed.tap("e").tap("q2").tap("f")

        assertEquals(listOf("a", "b", "e", "q2", "f", "q1", "c", "d"), after.ids())
        assertEquals("f", after.currentId())
    }

    @Test
    fun `tapping the family's next track with nothing queued is just next`() {
        val plain = PlayQueue(listOf(at("a", 0), at("b", 1), at("c", 2)), current = 0)

        assertEquals(listOf(QueueEdit.Seek(1)), plain.jumpTo(1))
    }

    @Test
    fun `turning shuffle off after a tap goes on with the tracks jumped over`() {
        // b plays from the shuffled list; e is tapped past f, c and d.
        val shuffled = PlayQueue(
            listOf(at("b", 1), at("f", 5), at("c", 2), at("d", 3), at("e", 4)),
            current = 0
        )

        val tapped = shuffled.tap("e")
        val after = tapped.applying(tapped.unshuffle())

        assertEquals(listOf("b", "e", "c", "d", "f"), after.ids())
        assertEquals("e", after.currentId())
    }

    @Test
    fun `a tapped track gone back past is kept when shuffle goes off`() {
        val tapped = listed.tap("e")
        val back = tapped.applying(listOf(QueueEdit.Seek(1)))

        val after = back.applying(back.unshuffle())

        assertEquals(listOf("a", "b", "e", "q1", "q2", "c", "d", "f"), after.ids())
    }

    @Test
    fun `queueing a track of the family moves it to the end of the queue`() {
        val after = listed.applying(listed.moveToQueue(6))

        assertEquals(listOf("a", "b", "q1", "q2", "e", "c", "d", "f"), after.ids())
        assertEquals("b", after.currentId())
        assertEquals(queued("q1", "q2", "e"), after.upNext)
        assertEquals(listOf(at("c", 2), at("d", 3), at("f", 5)), after.nextFromContext)
    }

    @Test
    fun `only tracks in next from move to the queue`() {
        listOf(-1, 0, 1, 2, 3, 8).forEach {
            assertEquals(emptyList<QueueEdit>(), listed.moveToQueue(it))
        }
    }

    @Test
    fun `tapping the current track does nothing`() {
        assertEquals(emptyList<QueueEdit>(), queue.jumpTo(1))
    }

    @Test
    fun `a queued track can be removed`() {
        val after = queue.applying(queue.remove(3))

        assertEquals(listOf("h", "c", "q1", "q3", "x", "y", "z"), after.ids())
        assertEquals("c", after.currentId())
    }

    @Test
    fun `a track from the rest of the family can be removed`() {
        val after = queue.applying(queue.remove(6))

        assertEquals(listOf("h", "c", "q1", "q2", "q3", "x", "z"), after.ids())
        assertEquals("c", after.currentId())
    }

    @Test
    fun `the current track and the ones already played are not removed`() {
        assertEquals(emptyList<QueueEdit>(), queue.remove(1))
        assertEquals(emptyList<QueueEdit>(), queue.remove(0))
    }

    @Test
    fun `clearing the queue removes every queued track and keeps playing`() {
        val after = queue.applying(queue.clearQueue())

        assertEquals(listOf("h", "c", "x", "y", "z"), after.ids())
        assertEquals("c", after.currentId())
    }

    @Test
    fun `clearing an empty queue does nothing`() {
        assertEquals(emptyList<QueueEdit>(), PlayQueue(context("a", "b"), 0).clearQueue())
    }

    @Test
    fun `adding plays along with applying, as the player does`() {
        val after = queue.applying(listOf(queue.add(listOf("q4"), hasEnded = false)))

        assertEquals(queued("q1", "q2", "q3", "q4"), after.upNext)
        assertEquals("c", after.currentId())
    }
}
