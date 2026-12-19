package io.github.pranavm716.vgmixr.playback

import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.pranavm716.vgmixr.domain.history.RecentPlays
import io.github.pranavm716.vgmixr.domain.playback.BrokenSourceCheck
import io.github.pranavm716.vgmixr.domain.playback.PlaybackController
import io.github.pranavm716.vgmixr.domain.playback.PlaybackEvent
import io.github.pranavm716.vgmixr.domain.playback.PlaybackProgress
import io.github.pranavm716.vgmixr.domain.playback.PlaybackState
import io.github.pranavm716.vgmixr.domain.playback.QueueContext
import io.github.pranavm716.vgmixr.domain.playback.ResolveFailure
import io.github.pranavm716.vgmixr.domain.playback.TryAgainResult
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * [PlaybackController] over a Media3 [MediaController] connected to [PlaybackService]. Commands
 * given before the connection is up run once it is. Create on the main thread.
 */
@Singleton
class MediaControllerPlaybackController @Inject constructor(
    @ApplicationContext context: Context,
    private val brokenSourceCheck: BrokenSourceCheck,
    private val recentPlays: RecentPlays
) : PlaybackController {
    private val main = ContextCompat.getMainExecutor(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlaybackState())
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()
    private val _events = MutableSharedFlow<PlaybackEvent>(extraBufferCapacity = 16)
    override val events: SharedFlow<PlaybackEvent> = _events.asSharedFlow()

    private val controller = MediaController.Builder(
        context,
        SessionToken(context, ComponentName(context, PlaybackService::class.java))
    )
        .setListener(object : MediaController.Listener {
            override fun onExtrasChanged(controller: MediaController, extras: Bundle) =
                update(controller)

            override fun onCustomCommand(
                controller: MediaController,
                command: SessionCommand,
                args: Bundle
            ): ListenableFuture<SessionResult> {
                playbackEvent(command.customAction, args)?.let(_events::tryEmit)
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
        })
        .buildAsync()

    init {
        withController { controller ->
            controller.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = update(controller)
            })
            update(controller)
        }
    }

    override fun playFrom(trackIds: List<String>, index: Int, context: QueueContext) =
        withHistory { lastPlayed ->
            withController {
                it.apply(
                    it.queue().playFrom(
                        trackIds,
                        context,
                        index,
                        it.shuffleModeEnabled,
                        lastPlayed = lastPlayed
                    )
                )
            }
        }

    override fun playAll(trackIds: List<String>, context: QueueContext) =
        withHistory { lastPlayed ->
            withController {
                it.apply(
                    it.queue().playAll(
                        trackIds,
                        context,
                        it.shuffleModeEnabled,
                        lastPlayed = lastPlayed
                    )
                )
            }
        }

    /**
     * Runs [block] with the recent plays once history has loaded (at once after that), so a cold
     * start (a launcher shortcut) doesn't shuffle as if nothing was ever heard.
     */
    private fun withHistory(block: (Map<String, Int>) -> Unit) {
        scope.launch { block(recentPlays.lastPlayed()) }
    }

    // In the service, which updates its items in place, so the playing track isn't rebuilt.
    override fun resort(trackIds: List<String>, context: QueueContext) = withController {
        it.sendCustomCommand(resortCommand, resortArgs(trackIds, context))
    }

    override fun playNow(trackId: String) = withController {
        it.apply(it.queue().playNow(trackId, hasEnded = it.playbackState == Player.STATE_ENDED))
    }

    override fun addToQueue(trackIds: List<String>) = withController {
        it.apply(it.queue().add(trackIds, hasEnded = it.playbackState == Player.STATE_ENDED))
    }

    override fun togglePlayPause() = withController {
        if (it.isPlaying || (it.playWhenReady && it.playbackState == Player.STATE_BUFFERING)) {
            it.pause()
        } else {
            if (it.playbackState == Player.STATE_IDLE) it.prepare()
            it.play()
        }
    }

    override fun setShuffle(on: Boolean) = withController { it.shuffleModeEnabled = on }

    override fun skipToNext() = withController {
        it.seekToNextMediaItem()
        it.playFromHere()
    }

    override fun skipToPrevious() = withController {
        it.seekToPreviousMediaItem()
        it.playFromHere()
    }

    override fun restartOrSkipToPrevious() = withController {
        // Media3's own rule, shared with the notification: restart past
        // maxSeekToPreviousPosition (3 s by default), else the previous item.
        it.seekToPrevious()
        it.playFromHere()
    }

    override fun seekTo(positionMs: Long) = withController { it.seekTo(positionMs) }

    override fun jumpTo(index: Int) = withController { it.apply(it.queue().jumpTo(index)) }

    override fun moveInQueue(from: Int, to: Int) =
        withController { it.apply(it.queue().move(from, to)) }

    override fun moveToQueue(index: Int) =
        withController { it.apply(it.queue().moveToQueue(index)) }

    override fun removeFromQueue(index: Int) = withController { it.apply(it.queue().remove(index)) }

    override fun removeTrack(trackId: String) =
        withController { it.apply(it.queue().removeTrack(trackId)) }

    override fun clearQueue() = withController { it.apply(it.queue().clearQueue()) }

    override suspend fun tryAgain(trackId: String): TryAgainResult =
        brokenSourceCheck.tryAgain(trackId)

    override val progress: Flow<PlaybackProgress> = flow {
        val controller = controller.await()
        while (true) {
            val duration = controller.duration.takeIf { it != C.TIME_UNSET }
            emit(PlaybackProgress(controller.currentPosition, duration))
            delay(PROGRESS_INTERVAL_MS)
        }
    }.flowOn(Dispatchers.Main)

    private fun withController(block: (MediaController) -> Unit) =
        controller.addListener({ block(controller.get()) }, main)

    private fun update(controller: MediaController) {
        _state.value = PlaybackState(
            queue = controller.queue(),
            trackId = controller.currentMediaItem?.mediaId,
            stream = controller.currentMediaItem?.stream,
            isPlaying = controller.isPlaying,
            isLoading = controller.playWhenReady &&
                controller.playbackState == Player.STATE_BUFFERING,
            stoppedBy = controller.sessionExtras.getString(
                STOPPED_BY
            )?.let(ResolveFailure::valueOf),
            shuffle = controller.shuffleModeEnabled,
            connected = true
        )
    }
}

private const val PROGRESS_INTERVAL_MS = 250L

private suspend fun ListenableFuture<MediaController>.await(): MediaController =
    suspendCancellableCoroutine { continuation ->
        addListener({ continuation.resume(get()) }, Runnable::run)
    }
