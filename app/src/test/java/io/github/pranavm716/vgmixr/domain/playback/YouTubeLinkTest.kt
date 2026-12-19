package io.github.pranavm716.vgmixr.domain.playback

import io.github.pranavm716.vgmixr.domain.model.Source
import org.junit.Assert.assertEquals
import org.junit.Test

class YouTubeLinkTest {
    @Test
    fun `a whole upload opens at its start`() {
        assertEquals(
            "https://www.youtube.com/watch?v=7a_BW6_q8P0",
            Source.Stream("7a_BW6_q8P0", 0, null).youtubeUrl()
        )
    }

    @Test
    fun `an album's slice opens where the track starts, in whole seconds`() {
        assertEquals(
            "https://www.youtube.com/watch?v=VzG7oP2oSUQ&t=133s",
            Source.Stream("VzG7oP2oSUQ", 133_900, 209_000).youtubeUrl()
        )
    }

    @Test
    fun `a start within the first second needs no time`() {
        assertEquals(
            "https://www.youtube.com/watch?v=7a_BW6_q8P0",
            Source.Stream("7a_BW6_q8P0", 400, null).youtubeUrl()
        )
    }
}
