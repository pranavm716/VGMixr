package io.github.pranavm716.vgmixr.domain.playback

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val SEED = 1

class ShuffleTest {
    private val rse = QueueContext.Family("rse")

    /** A track of the tapped list, at its position [index]. */
    private fun at(id: String, index: Int) = QueueEntry(id, rse, listIndex = index)

    private fun queued(vararg ids: String) = ids.map { QueueEntry(it, QueueContext.Queue) }

    private fun PlayQueue.ids() = entries.map { it.trackId }

    private fun PlayQueue.currentId() = entries[current].trackId

    // The list a..f, tapped at b, with q1 q2 waiting in the queue.
    private val inOrder = PlayQueue(
        listOf(at("a", 0), at("b", 1)) + queued("q1", "q2") +
            listOf(at("c", 2), at("d", 3), at("e", 4), at("f", 5)),
        current = 1
    )

    @Test
    fun `turning shuffle on shuffles the whole list but the current track, after the queue`() {
        val after = inOrder.applying(inOrder.shuffle(Random(SEED)))

        assertEquals(listOf("a", "b", "q1", "q2"), after.ids().take(4))
        assertEquals("b", after.currentId())
        assertEquals(queued("q1", "q2"), after.upNext)
        // a, before the tapped track, comes too.
        val expected = listOf("a", "c", "d", "e", "f").shuffled(Random(SEED))
        assertNotEquals(listOf("a", "c", "d", "e", "f"), expected)
        assertEquals(expected, after.nextFromContext.map { it.trackId })
    }

    @Test
    fun `shuffled tracks keep their place in the list`() {
        val after = inOrder.applying(inOrder.shuffle(Random(SEED)))

        after.nextFromContext.forEach {
            assertEquals(inOrder.entries.first { e -> e.trackId == it.trackId }, it)
        }
    }

    @Test
    fun `with fewer than two tracks to come there is nothing to shuffle`() {
        val queue = PlayQueue(listOf(at("a", 0)) + queued("q1") + listOf(at("b", 1)), current = 0)

        assertEquals(emptyList<QueueEdit>(), queue.shuffle(Random(SEED)))
        assertEquals(emptyList<QueueEdit>(), PlayQueue.EMPTY.shuffle(Random(SEED)))
    }

    @Test
    fun `turning shuffle on at the list's last track brings back the tracks before it`() {
        val queue = PlayQueue(listOf(at("a", 0), at("b", 1), at("c", 2)), current = 2)

        val after = queue.applying(queue.shuffle(Random(SEED)))

        assertEquals(listOf("a", "b", "c"), after.ids().take(3))
        assertEquals("c", after.currentId())
        assertEquals(setOf("a", "b"), after.nextFromContext.map { it.trackId }.toSet())
        assertEquals(5, after.entries.size)
    }

    @Test
    fun `shuffle off and on again loses no track, however often`() {
        val ids = many.toSet()
        repeat(30) { seed ->
            val random = Random(seed)
            var queue = PlayQueue.EMPTY.applying(
                listOf(PlayQueue.EMPTY.playFrom(many, rse, 5, shuffle = true, random))
            )
            repeat(8) {
                queue = queue.applying(listOf(QueueEdit.Seek(queue.current + random.nextInt(3))))
                val playing = queue.currentId()
                queue = queue.applying(queue.unshuffle())
                assertEquals(many, queue.ids())
                assertEquals(playing, queue.currentId())

                queue = queue.applying(queue.shuffle(random))
                assertEquals(playing, queue.currentId())
                assertEquals(ids - playing, queue.nextFromContext.map { it.trackId }.toSet())
                assertEquals(many.size - 1, queue.nextFromContext.size)
            }
        }
    }

    @Test
    fun `turning shuffle off plays the rest of the list in order, with the start behind`() {
        // a and d played while shuffled; b plays now.
        val queue = PlayQueue(
            listOf(at("a", 0), at("d", 3), at("b", 1), at("f", 5), at("c", 2), at("e", 4)),
            current = 2
        )

        val after = queue.applying(queue.unshuffle())

        assertEquals(listOf("a", "b", "c", "d", "e", "f"), after.ids())
        assertEquals(1, after.current)
        assertEquals(listOf(2, 3, 4, 5), after.nextFromContext.map { it.listIndex })
    }

    @Test
    fun `turning shuffle off puts tracks still to come behind when the list has them earlier`() {
        val queue = PlayQueue(
            listOf(at("f", 5), at("c", 2), at("d", 3), at("a", 0), at("e", 4), at("b", 1)),
            current = 1
        )

        val after = queue.applying(queue.unshuffle())

        assertEquals(listOf("a", "b", "c", "d", "e", "f"), after.ids())
        assertEquals("c", after.currentId())
    }

    @Test
    fun `queued tracks that played go behind the list when shuffle goes off`() {
        val queue = PlayQueue(
            listOf(at("d", 3)) + queued("q1") + listOf(at("b", 1), at("c", 2), at("a", 0)),
            current = 2
        )

        val after = queue.applying(queue.unshuffle())

        assertEquals(listOf("q1", "a", "b", "c", "d"), after.ids())
        assertEquals("b", after.currentId())
    }

    @Test
    fun `turning shuffle off leaves the queue waiting after the current track`() {
        val queue = PlayQueue(
            listOf(at("b", 1)) + queued("q1") + listOf(at("e", 4), at("c", 2), at("d", 3)),
            current = 0
        )

        val after = queue.applying(queue.unshuffle())

        assertEquals(listOf("b", "q1", "c", "d", "e"), after.ids())
    }

    @Test
    fun `shuffle off while a queued track plays goes on after the last list track played`() {
        val queue = PlayQueue(
            listOf(at("a", 0), at("d", 3)) + queued("q1", "q2") +
                listOf(at("f", 5), at("c", 2), at("e", 4), at("b", 1)),
            current = 2
        )

        val after = queue.applying(queue.unshuffle())

        assertEquals(listOf("a", "b", "c", "d", "q1", "q2", "e", "f"), after.ids())
        assertEquals("q1", after.currentId())
        assertEquals(queued("q2"), after.upNext)
    }

    @Test
    fun `tracks removed from next from stay removed when shuffle goes off`() {
        // e was removed from the shuffled list.
        val queue = PlayQueue(
            listOf(at("a", 0), at("d", 3), at("b", 1), at("f", 5), at("c", 2)),
            current = 2
        )

        val after = queue.applying(queue.unshuffle())

        assertEquals(listOf("a", "b", "c", "d", "f"), after.ids())
    }

    // a..f in order with c playing, then shuffled: a and b wait behind and are in "Next from" too.
    private val reshuffled = PlayQueue(
        listOf("a", "b", "c", "d", "e", "f").mapIndexed { i, id -> at(id, i) },
        current = 2
    ).let { it.applying(it.shuffle(Random(SEED))) }

    private fun PlayQueue.upcoming(id: String) =
        (current + 1 until entries.size).single { entries[it].trackId == id }

    /** The track ids after each of a few flips of shuffle, off first. */
    private fun PlayQueue.flipped(): List<List<String>> {
        val off = applying(unshuffle())
        val on = off.applying(off.shuffle(Random(SEED)))
        return listOf(off.ids(), on.ids(), on.applying(on.unshuffle()).ids())
    }

    @Test
    fun `a track removed from next from stays gone, though it was behind too`() {
        val after = reshuffled.applying(reshuffled.remove(reshuffled.upcoming("a")))

        assertEquals("c", after.currentId())
        assertEquals(setOf("b", "d", "e", "f"), after.nextFromContext.map { it.trackId }.toSet())
        after.flipped().forEach { assertTrue("$it", "a" !in it) }
        assertEquals(listOf("b", "c", "d", "e", "f"), after.flipped().last())
    }

    @Test
    fun `a track moved to the queue plays once, though it was behind too`() {
        val after = reshuffled.applying(reshuffled.moveToQueue(reshuffled.upcoming("a")))

        assertEquals("c", after.currentId())
        assertEquals(queued("a"), after.upNext)
        after.flipped().forEach { assertEquals("$it", 1, it.count { id -> id == "a" }) }
        assertEquals(listOf("b", "c", "a", "d", "e", "f"), after.flipped().last())
    }

    @Test
    fun `a track tapped in next from plays once, though it was behind too`() {
        // Not the next one, which would play in its place anyway.
        val id = reshuffled.entries.drop(reshuffled.current + 2).first {
            it.trackId in "ab"
        }.trackId
        val after = reshuffled.applying(reshuffled.jumpTo(reshuffled.upcoming(id)))

        assertEquals(id, after.currentId())
        after.flipped().forEach { assertEquals("$it", 1, it.count { other -> other == id }) }
    }

    @Test
    fun `queued tracks left in next from by going back are kept, first, when shuffle goes off`() {
        // q1 was queued while c played, then previous went back to b.
        val queue = PlayQueue(
            listOf(at("a", 0), at("b", 1), at("e", 4)) + queued("q1") +
                listOf(at("d", 3), at("c", 2)),
            current = 1
        )

        val after = queue.applying(queue.unshuffle())

        assertEquals(listOf("a", "b", "q1", "c", "d", "e"), after.ids())
    }

    @Test
    fun `tapping with shuffle on plays the tapped track, then the queue, then the rest shuffled`() {
        val queue = PlayQueue(listOf(at("x", 0)) + queued("q1", "q2"), current = 0)

        val edit = queue.playFrom(
            listOf("a", "b", "c", "d", "e"),
            rse,
            index = 2,
            shuffle = true,
            random = Random(SEED)
        )

        val rest = listOf(at("a", 0), at("b", 1), at("d", 3), at("e", 4)).shuffled(Random(SEED))
        assertNotEquals(listOf("a", "b", "d", "e"), rest.map { it.trackId })
        assertEquals(QueueEdit.Replace(listOf(at("c", 2)) + queued("q1", "q2") + rest, 0), edit)
    }

    @Test
    fun `tapping with shuffle off keeps list order`() {
        val edit = PlayQueue.EMPTY.playFrom(listOf("a", "b"), rse, 1, shuffle = false, Random(SEED))

        assertEquals(QueueEdit.Replace(listOf(at("a", 0), at("b", 1)), 1), edit)
    }

    @Test
    fun `a list already in order is left alone`() {
        assertEquals(emptyList<QueueEdit>(), inOrder.unshuffle())
    }

    private val many = (0 until 20).map { "t$it" }

    // t0..t7 heard, t0 most recently.
    private val lastPlayed = (0 until 8).associate { "t$it" to it }
    private val heardOldestFirst = (7 downTo 0).map { "t$it" }

    @Test
    fun `tapping with shuffle on plays the tapped track first even if heard, heard ones last`() {
        val queue = PlayQueue(listOf(at("x", 0)) + queued("q1"), current = 0)
        repeat(30) { seed ->
            val edit = queue.playFrom(many, rse, 3, shuffle = true, Random(seed), lastPlayed)

            assertEquals("t3", edit.entries[0].trackId)
            assertEquals(queued("q1"), edit.entries.subList(1, 2))
            val rest = edit.entries.drop(2).map { it.trackId }
            assertEquals((many - "t3").sorted(), rest.sorted())
            assertEquals((heardOldestFirst - "t3").toSet(), rest.takeLast(7).toSet())
            assertEquals(heardOldestFirst.takeLast(2), rest.takeLast(2))
        }
    }

    @Test
    fun `playing all with shuffle on opens with an unheard track and plays heard ones last`() {
        repeat(30) { seed ->
            val ids = PlayQueue.EMPTY.playAll(many, rse, shuffle = true, Random(seed), lastPlayed)
                .entries.map { it.trackId }

            assertEquals(heardOldestFirst.toSet(), ids.takeLast(8).toSet())
            assertEquals(heardOldestFirst.takeLast(2), ids.takeLast(2))
        }
    }

    @Test
    fun `turning shuffle on puts heard tracks at the end of next from, the latest last`() {
        val queue = PlayQueue(
            many.mapIndexed { i, id -> at(id, i) } + listOf(at("z", 20)),
            current = 20
        ).let { PlayQueue(listOf(at("z", 20)) + queued("q1") + it.entries.dropLast(1), 0) }
        repeat(30) { seed ->
            val after = queue.applying(queue.shuffle(Random(seed), lastPlayed))

            assertEquals(listOf("z", "q1"), after.ids().take(2))
            val next = after.nextFromContext.map { it.trackId }
            assertEquals(many.sorted(), next.sorted())
            assertEquals(heardOldestFirst.toSet(), next.takeLast(8).toSet())
            assertEquals(heardOldestFirst.takeLast(2), next.takeLast(2))
        }
    }

    @Test
    fun `turning shuffle off with no list track played changes nothing`() {
        val queueOnly = PlayQueue(queued("q1", "q2"), current = 0)

        assertEquals(emptyList<QueueEdit>(), queueOnly.unshuffle())
        assertEquals(emptyList<QueueEdit>(), PlayQueue.EMPTY.unshuffle())
    }
}
