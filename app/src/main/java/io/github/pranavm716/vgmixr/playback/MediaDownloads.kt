package io.github.pranavm716.vgmixr.playback

import android.app.Notification
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import dagger.hilt.android.AndroidEntryPoint
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.pranavm716.vgmixr.R
import io.github.pranavm716.vgmixr.di.ApplicationScope
import io.github.pranavm716.vgmixr.di.IoDispatcher
import io.github.pranavm716.vgmixr.domain.catalog.Catalog
import io.github.pranavm716.vgmixr.domain.catalog.CatalogRepository
import io.github.pranavm716.vgmixr.domain.offline.OfflineDownloader
import io.github.pranavm716.vgmixr.domain.offline.OfflineStore
import io.github.pranavm716.vgmixr.domain.offline.OfflineSync
import io.github.pranavm716.vgmixr.domain.offline.RefusedDownloads
import io.github.pranavm716.vgmixr.domain.offline.downloadLabel
import io.github.pranavm716.vgmixr.domain.playback.BrokenSources
import io.github.pranavm716.vgmixr.domain.playback.PlaybackDiagnostics
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Downloads with Media3's download manager into the shared media cache, one video at a time,
 * resuming and retrying on its own. The manager runs on the main thread, so every call to it is
 * posted there.
 */
@UnstableApi
@Singleton
class MediaDownloader @Inject constructor(
    @ApplicationContext private val context: Context,
    private val manager: DownloadManager,
    private val cache: Cache,
    private val store: OfflineStore,
    private val brokenSources: BrokenSources,
    catalogRepository: CatalogRepository,
    private val diagnostics: PlaybackDiagnostics,
    private val clock: Clock,
    @ApplicationScope private val scope: CoroutineScope,
    @IoDispatcher private val io: CoroutineDispatcher
) : OfflineDownloader {
    private val main = Handler(Looper.getMainLooper())

    // Read by the notification, which is built on the main thread.
    private val catalog = catalogRepository.catalog
        .stateIn(scope, SharingStarted.Eagerly, Catalog(emptyList(), emptyList(), emptyList()))
    private val entries = store.entries.stateIn(scope, SharingStarted.Eagerly, emptyMap())

    // Both used on the main thread only.
    private var pending: List<String> = emptyList()
    private val refused = RefusedDownloads()

    init {
        main.post { manager.addListener(Listener()) }
    }

    /** The notification's title and text while [videoId] downloads. */
    fun describe(videoId: String?): Pair<String, String> {
        val label =
            downloadLabel(videoId?.let { entries.value[it]?.trackIds }.orEmpty(), catalog.value)
        val after = (pending.size - 1).coerceAtLeast(0)
        return "Downloading $label" to if (after == 0) "Last one" else "$after more after this"
    }

    /**
     * Only the first two of [videoIds] may run, one at a time; the rest wait, held with their
     * bytes kept, so the fill order holds (the manager runs downloads in the order they were
     * added) and a prefetch can overtake a long album download without losing it. The second
     * keeps the manager busy between one download and the next, so the notification stays up. A
     * video YouTube just refused ([RefusedDownloads]) waits too, whatever its place.
     */
    override fun download(videoIds: List<String>) {
        main.post {
            pending = videoIds
            fill()
        }
    }

    private fun fill() {
        val next = refused.ready(pending, clock.instant()).take(2).toSet()
        manager.currentDownloads
            .filter { it.request.id !in next && it.stopReason == Download.STOP_REASON_NONE }
            .forEach { manager.setStopReason(it.request.id, WAITING) }
        pending.forEach {
            manager.addDownload(
                DownloadRequest.Builder(it, Uri.parse(STREAM_URI_PREFIX + it))
                    .setCustomCacheKey(it)
                    .build(),
                if (it in next) Download.STOP_REASON_NONE else WAITING
            )
        }
        if (next.isNotEmpty()) startService()
    }

    override fun remove(videoIds: List<String>) {
        main.post {
            pending = pending - videoIds.toSet()
            videoIds.forEach(manager::removeDownload)
        }
        // What playback stored of a video has no download to remove, so the cache is cleared too.
        scope.launch(io) { videoIds.forEach(cache::removeResource) }
        diagnostics.log("offline: remove ${videoIds.joinToString()}")
    }

    /**
     * Brings Room in line with the downloads after a crash or a cleared folder: a video Room thinks
     * finished whose download isn't is fetched again, a finished download Room missed is recorded,
     * and a download Room doesn't know is removed, as is audio playback stored that nothing keeps.
     */
    suspend fun reconcile() {
        val entries = store.entries.first()
        val downloads = withContext(io) {
            buildMap {
                manager.downloadIndex.getDownloads().use { cursor ->
                    while (cursor.moveToNext()) put(cursor.download.request.id, cursor.download)
                }
            }
        }
        entries.values.forEach { entry ->
            val download = downloads[entry.videoId]
            val done = download?.state == Download.STATE_COMPLETED
            if (entry.complete && !done) store.setIncomplete(entry.videoId)
            if (!entry.complete && done) store.setComplete(entry.videoId, download.bytesDownloaded)
        }
        val unknown = downloads.keys - entries.keys
        if (unknown.isNotEmpty()) remove(unknown.toList())
        // Audio playback stored for videos nothing keeps (a track played under 10 s, or skipped).
        val stray = withContext(io) { cache.keys } - entries.keys - unknown
        if (stray.isNotEmpty()) remove(stray.toList())
    }

    private fun startService() {
        try {
            DownloadService.start(context, VGMixrDownloadService::class.java)
        } catch (e: IllegalStateException) {
            // Started from the background (Android 12+ forbids it): the downloads still run while
            // the app's process lives, and the service starts with the next call from the app.
            diagnostics.log("offline: service not started (${e.message})")
        }
    }

    private inner class Listener : DownloadManager.Listener {
        override fun onDownloadChanged(
            downloadManager: DownloadManager,
            download: Download,
            finalException: Exception?
        ) {
            val videoId = download.request.id
            when (download.state) {
                Download.STATE_COMPLETED -> {
                    // Or the next fill would fetch it again.
                    pending = pending - videoId
                    scope.launch {
                        store.setComplete(videoId, download.bytesDownloaded)
                        diagnostics.log(
                            "offline: downloaded $videoId (${download.bytesDownloaded / 1024} KB)"
                        )
                    }
                }

                Download.STATE_FAILED -> onFailed(videoId, finalException)

                else -> Unit
            }
        }

        private fun onFailed(videoId: String, exception: Exception?) {
            diagnostics.log("offline: download $videoId failed: $exception")
            val causes = generateSequence<Throwable>(exception) { it.cause }
            if (causes.any { it is HttpDataSource.InvalidResponseCodeException }) {
                refused.onRefused(videoId, clock.instant())
                diagnostics.log("offline: $videoId waits ${refused.hold.toMinutes()} min")
                fill()
                // A second late, so the hold is over by the clock too.
                main.postDelayed(::fill, refused.hold.toMillis() + 1_000)
            }
            val broken = causes.filterIsInstance<BrokenStreamException>().firstOrNull() ?: return
            scope.launch {
                val trackId = store.entries.first()[videoId]?.trackIds?.minOrNull()
                    ?: return@launch
                // The sync then picks the track's next source.
                brokenSources.mark(videoId, trackId, broken.reason, broken.detail)
            }
        }
    }
}

/** The stop reason of a download held back for an earlier one in the fill order. */
private const val WAITING = 1

/** Starts the offline sync once the downloads and Room agree. */
@UnstableApi
class OfflineStarter @Inject constructor(
    private val downloader: MediaDownloader,
    private val sync: OfflineSync,
    @ApplicationScope private val scope: CoroutineScope
) {
    fun start() {
        scope.launch {
            downloader.reconcile()
            sync.run()
        }
    }
}

/**
 * Keeps the app alive while downloads run, with a progress notification. It has no scheduler, so
 * downloads only resume while the app runs, which it does whenever music plays.
 */
@UnstableApi
@AndroidEntryPoint
class VGMixrDownloadService :
    DownloadService(
        NOTIFICATION_ID,
        DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
        CHANNEL_ID,
        R.string.downloads_channel,
        0
    ) {
    @Inject
    lateinit var manager: DownloadManager

    @Inject
    lateinit var downloader: MediaDownloader

    override fun getDownloadManager(): DownloadManager = manager

    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(
        downloads: MutableList<Download>,
        notMetRequirements: Int
    ): Notification {
        // The one running: the manager downloads one at a time.
        val current = downloads.firstOrNull { it.state == Download.STATE_DOWNLOADING }
        val (title, text) = downloader.describe(current?.request?.id)
        val percent = current?.percentDownloaded ?: C.PERCENTAGE_UNSET.toFloat()
        val known = percent != C.PERCENTAGE_UNSET.toFloat()
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download)
            .setContentTitle(title)
            .setContentText(text)
            .setProgress(100, if (known) percent.toInt() else 0, !known)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setShowWhen(false)
            .build()
    }

    private companion object {
        const val NOTIFICATION_ID = 2
        const val CHANNEL_ID = "downloads"
    }
}
