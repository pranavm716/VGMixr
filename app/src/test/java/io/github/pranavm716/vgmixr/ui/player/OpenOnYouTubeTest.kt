package io.github.pranavm716.vgmixr.ui.player

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.pranavm716.vgmixr.domain.catalog.Catalog
import io.github.pranavm716.vgmixr.domain.catalog.CatalogTrack
import io.github.pranavm716.vgmixr.domain.catalog.Family
import io.github.pranavm716.vgmixr.domain.model.Source
import io.github.pranavm716.vgmixr.domain.playback.PlaybackState
import io.github.pranavm716.vgmixr.testing.FakeCatalogRepository
import io.github.pranavm716.vgmixr.testing.FakePlaybackController
import io.github.pranavm716.vgmixr.testing.FakePlaylistRepository
import io.github.pranavm716.vgmixr.ui.theme.VGMixrTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The arrow at now playing's top right opens the playing video on YouTube. */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class OpenOnYouTubeTest {
    @get:Rule
    val compose = createComposeRule()

    private val opened = mutableListOf<String>()

    private fun show(sources: List<Source>) {
        val track = CatalogTrack("a", "rse", emptyList(), "Route 101", 0, sources)
        val catalog = Catalog(
            games = emptyList(),
            families = listOf(Family("rse", "RSE", "RSE")),
            tracks = listOf(track)
        )
        val playback = FakePlaybackController()
        playback.state.value = PlaybackState(trackId = "a", isPlaying = true)
        val viewModel =
            NowPlayingViewModel(FakeCatalogRepository(catalog), playback, FakePlaylistRepository())
        val uriHandler = object : UriHandler {
            override fun openUri(uri: String) {
                opened += uri
            }
        }
        compose.setContent {
            VGMixrTheme {
                CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                    NowPlayingHeader(onClose = {}, onOpenPlayingFrom = {}, viewModel)
                }
            }
        }
    }

    @Test
    fun `the arrow opens the playing video`() {
        show(listOf(Source.Stream("VzG7oP2oSUQ", 133_000, 209_000)))

        compose.onNodeWithContentDescription("Open on YouTube").performClick()

        assertEquals(listOf("https://www.youtube.com/watch?v=VzG7oP2oSUQ&t=133s"), opened)
    }

    @Test
    fun `a track without a video has no arrow`() {
        show(listOf(Source.Local("rse/route-101.flac", null)))

        compose.onNodeWithContentDescription("Close now playing", ignoreCase = true).assertExists()
        compose.onNodeWithContentDescription("Open on YouTube").assertDoesNotExist()
    }
}
