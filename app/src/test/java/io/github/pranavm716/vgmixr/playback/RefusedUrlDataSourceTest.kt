package io.github.pranavm716.vgmixr.playback

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@UnstableApi
@RunWith(AndroidJUnit4::class)
@Config(application = android.app.Application::class)
class RefusedUrlDataSourceTest {
    private val upstream = mockk<DataSource>(relaxed = true)
    private val forgotten = mutableListOf<String>()
    private val source = RefusedUrlDataSource(upstream) { forgotten += it }
    private val spec = DataSpec(Uri.parse(STREAM_URI_PREFIX + "abc"))
    private val refusal = HttpDataSource.InvalidResponseCodeException(
        403,
        null,
        null,
        emptyMap(),
        spec,
        ByteArray(0)
    )

    @Test
    fun `a URL refused when opened is forgotten`() {
        every { upstream.open(any()) } throws refusal

        assertThrows(IOException::class.java) { source.open(spec) }
        assertEquals(listOf("abc"), forgotten)
    }

    @Test
    fun `a URL refused on a later range is forgotten`() {
        every { upstream.read(any(), any(), any()) } throws refusal
        source.open(spec)

        assertThrows(IOException::class.java) { source.read(ByteArray(1), 0, 1) }
        assertEquals(listOf("abc"), forgotten)
    }

    @Test
    fun `a URL survives network trouble`() {
        every { upstream.open(any()) } throws IOException("timeout")

        assertThrows(IOException::class.java) { source.open(spec) }
        assertEquals(emptyList<String>(), forgotten)
    }
}
