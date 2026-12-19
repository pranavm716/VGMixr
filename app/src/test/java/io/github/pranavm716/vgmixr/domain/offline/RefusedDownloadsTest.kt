package io.github.pranavm716.vgmixr.domain.offline

import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class RefusedDownloadsTest {
    private val start = Instant.parse("2026-12-19T12:00:00Z")
    private val refused = RefusedDownloads(hold = Duration.ofMinutes(15))

    @Test
    fun `a refused video lets the others go first, then has its turn again`() {
        refused.onRefused("a", start)

        val videos = listOf("a", "b", "c")
        assertEquals(listOf("b", "c"), refused.ready(videos, start))
        assertEquals(listOf("b", "c"), refused.ready(videos, start.plusSeconds(14 * 60)))
        assertEquals(videos, refused.ready(videos, start.plusSeconds(15 * 60)))
    }

    @Test
    fun `refused again, it waits again`() {
        refused.onRefused("a", start)
        refused.onRefused("a", start.plusSeconds(20 * 60))

        assertEquals(emptyList<String>(), refused.ready(listOf("a"), start.plusSeconds(30 * 60)))
    }
}
