package io.github.pranavm716.vgmixr.playback

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener

/**
 * Reads a stream URI from [upstream], which resolves it, and hands its video id to [forget] when the
 * server refuses the URL (a 403), so the download's next retry gets a fresh one instead of the
 * refused one from the cache. Playback does the same in its failover.
 */
@UnstableApi
class RefusedUrlDataSource(
    private val upstream: DataSource,
    private val forget: (videoId: String) -> Unit
) : DataSource {
    private var videoId: String? = null

    override fun addTransferListener(transferListener: TransferListener) =
        upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        videoId = dataSpec.uri.toString().takeIf { it.startsWith(STREAM_URI_PREFIX) }
            ?.removePrefix(STREAM_URI_PREFIX)
        return forgettingRefused { upstream.open(dataSpec) }
    }

    // A download opens its later byte ranges while reading.
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        forgettingRefused { upstream.read(buffer, offset, length) }

    private inline fun <T> forgettingRefused(block: () -> T): T = try {
        block()
    } catch (e: HttpDataSource.InvalidResponseCodeException) {
        videoId?.let(forget)
        throw e
    }

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() = upstream.close()

    class Factory(
        private val upstream: DataSource.Factory,
        private val forget: (videoId: String) -> Unit
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            RefusedUrlDataSource(upstream.createDataSource(), forget)
    }
}
