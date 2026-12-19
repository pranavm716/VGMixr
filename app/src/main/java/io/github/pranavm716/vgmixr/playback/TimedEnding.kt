package io.github.pranavm716.vgmixr.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.github.pranavm716.vgmixr.domain.playback.FADE_MS
import io.github.pranavm716.vgmixr.domain.playback.LengthCapSetting
import io.github.pranavm716.vgmixr.domain.playback.PlaybackDiagnostics
import io.github.pranavm716.vgmixr.domain.playback.SleepTimers
import io.github.pranavm716.vgmixr.domain.playback.fadeVolume
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Ends what plays early, after a fade of the player's own volume: a track at the length cap, so the
 * next one starts, and playback when the sleep timer runs out, with a pause. [player] is the
 * service's own, not the session's, so moving on at the cap never counts as a press of next.
 */
class TimedEnding(
    private val player: Player,
    private val lengthCap: LengthCapSetting,
    private val sleepTimers: SleepTimers,
    private val scope: CoroutineScope,
    private val diagnostics: PlaybackDiagnostics
) : Player.Listener {
    /**
     * Where the track last started, was seeked to or had its cap changed: the cap ends only a track
     * that plays up to it from before.
     */
    private var fromMs = player.currentPosition
    private var watch: Job? = null

    /** The cap that ended the queue's last track; null once it plays again. */
    private var endedAtMs: Long? = null

    /** Where the last track shows it ended, while the queue is over because of the cap. */
    val restsAtMs: Long? get() = endedAtMs?.takeIf { atEnd }

    private val atEnd: Boolean
        get() = player.duration.let {
            it != C.TIME_UNSET && player.currentPosition >= it - END_SLACK_MS
        }

    init {
        scope.launch {
            lengthCap.cap.drop(1).collect {
                fromMs = player.currentPosition
                watch()
            }
        }
        scope.launch { sleepTimers.timer.collect { watch() } }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (!events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                // A track's length becomes known.
                Player.EVENT_TIMELINE_CHANGED
            )
        ) {
            return
        }
        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_POSITION_DISCONTINUITY
            )
        ) {
            fromMs = player.currentPosition
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION) || !atEnd) endedAtMs = null
        }
        // Ran out while paused, with the phone asleep: music started since then plays on.
        if (events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) &&
            player.playWhenReady &&
            sleepTimers.progress()?.leftMs == 0L
        ) {
            sleepTimers.clear()
        }
        watch()
    }

    private fun watch() {
        watch?.cancel()
        watch = scope.launch {
            while (true) delay(step() ?: break)
        }
    }

    /** Fades or ends what plays, as due. Returns when to look again; null if nothing is coming. */
    private fun step(): Long? {
        val sleepLeft = sleepTimers.progress()?.leftMs
        if (sleepLeft == 0L) {
            if (player.playWhenReady) {
                // The volume stays down until the next play, or the last audio would be heard.
                player.pause()
                diagnostics.log("sleep timer ran out")
            }
            sleepTimers.clear()
            return null
        }
        if (!player.playWhenReady) return sleepLeft
        val positionMs = player.currentPosition
        val durationMs = player.duration.takeIf { it != C.TIME_UNSET }
        val capLeft = lengthCap.cap.value.endMs(fromMs, durationMs)?.let { it - positionMs }
        if (capLeft != null && capLeft <= 0) {
            endTrack(positionMs + capLeft)
            return null
        }
        val left = listOfNotNull(sleepLeft, capLeft).minOrNull()
        player.volume = left?.let(::fadeVolume) ?: 1f
        return left?.let { (it - FADE_MS).coerceIn(FADE_STEP_MS, MAX_WAIT_MS) }
    }

    private fun endTrack(capMs: Long) {
        diagnostics.log("length cap ends ${player.currentMediaItem?.mediaId}")
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
        } else {
            // The queue ends as it does when its last track plays out, but shows the cap.
            endedAtMs = capMs
            player.seekTo(player.duration)
        }
    }
}

/**
 * The player as the session sees it (the app's seek bar, the notification): a queue the cap ended
 * stands at the cap ([restsAtMs]), though the player itself went to the end of the track.
 */
@OptIn(UnstableApi::class)
class CappedEnd(player: Player, private val restsAtMs: () -> Long?) : ForwardingPlayer(player) {
    override fun getCurrentPosition(): Long = restsAtMs() ?: super.getCurrentPosition()

    override fun getContentPosition(): Long = restsAtMs() ?: super.getContentPosition()
}

private const val FADE_STEP_MS = 50L

// An ended player can stand a little before the track's length.
private const val END_SLACK_MS = 500L

// The position can stall while buffering, so the wait for a fade is checked on the way.
private const val MAX_WAIT_MS = 1_000L
