package io.github.pranavm716.vgmixr.domain.history

import io.github.pranavm716.vgmixr.testing.FakePlayHistory
import io.github.pranavm716.vgmixr.testing.FakeSkipHistory
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecentPlaysTest {
    private val now = Instant.parse("2026-10-26T12:00:00Z")

    private fun TestScope.recentPlays(
        history: PlayHistory,
        skips: SkipHistory = FakeSkipHistory()
    ) = RecentPlays(
        history,
        skips,
        CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
    )

    @Test
    fun `ranks every track by its last play, newest first, however long ago`() = runTest {
        val history = FakePlayHistory(
            listOf(
                Play("a", now.minusSeconds(3 * 86_400)),
                Play("b", now.minusSeconds(86_400)),
                Play("a", now.minusSeconds(3600))
            )
        )

        assertEquals(mapOf("a" to 0, "b" to 1), recentPlays(history).lastPlayed())
    }

    @Test
    fun `new plays update the ranks`() = runTest {
        val history = FakePlayHistory(listOf(Play("a", now.minusSeconds(60))))
        val recent = recentPlays(history)

        history.plays.value += Play("b", now)

        assertEquals(mapOf("b" to 0, "a" to 1), recent.lastPlayed())
    }

    @Test
    fun `an empty history ranks nothing`() = runTest {
        assertEquals(emptyMap<String, Int>(), recentPlays(FakePlayHistory()).lastPlayed())
    }

    @Test
    fun `a skip ranks like a play at its time`() = runTest {
        val history = FakePlayHistory(listOf(Play("a", now.minusSeconds(60))))
        val skips = FakeSkipHistory(listOf(Play("b", now)))

        assertEquals(mapOf("b" to 0, "a" to 1), recentPlays(history, skips).lastPlayed())
    }

    @Test
    fun `a track both played and skipped ranks by the later one`() = runTest {
        val history = FakePlayHistory(
            listOf(Play("a", now.minusSeconds(120)), Play("b", now.minusSeconds(60)))
        )
        val skips = FakeSkipHistory(listOf(Play("a", now)))

        assertEquals(mapOf("a" to 0, "b" to 1), recentPlays(history, skips).lastPlayed())
    }

    @Test
    fun `lastPlayed waits for the history's first load`() = runTest {
        val loaded = MutableSharedFlow<List<Play>>()
        val history = object : PlayHistory {
            override val playCounts = flowOf(emptyMap<String, Int>())
            override val plays = loaded

            override suspend fun record(trackId: String) = Unit
        }
        val recent = recentPlays(history)

        val ranks = async(start = CoroutineStart.UNDISPATCHED) { recent.lastPlayed() }
        testScheduler.advanceUntilIdle()
        assertFalse(ranks.isCompleted)

        loaded.emit(listOf(Play("a", now)))

        assertEquals(mapOf("a" to 0), ranks.await())
    }

    @Test
    fun `an empty history, once loaded, answers at once`() = runTest {
        val ranks = async(start = CoroutineStart.UNDISPATCHED) {
            recentPlays(FakePlayHistory()).lastPlayed()
        }

        assertTrue(ranks.isCompleted)
        assertEquals(emptyMap<String, Int>(), ranks.await())
    }
}
