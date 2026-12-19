package io.github.pranavm716.vgmixr.playback

import androidx.media3.common.C
import androidx.media3.common.Player
import io.github.pranavm716.vgmixr.domain.playback.PlayQueue
import io.github.pranavm716.vgmixr.domain.playback.PlaybackProgress
import io.github.pranavm716.vgmixr.domain.playback.QueueEdit
import io.github.pranavm716.vgmixr.domain.playback.SavedQueue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest

/** The player's items as the domain's queue. */
fun Player.queue(): PlayQueue = PlayQueue(
    entries = (0 until mediaItemCount).map { getMediaItemAt(it).queueEntry() },
    current = if (mediaItemCount == 0) -1 else currentMediaItemIndex
)

/** Where the current track is, and its length: until the player has loaded it, the one last known. */
fun Player.progress() = PlaybackProgress(
    currentPosition,
    duration.takeIf { it != C.TIME_UNSET } ?: currentMediaItem?.knownDurationMs
)

/**
 * Moves within the current track. Names the item, since a track the player hasn't loaded yet counts
 * as not seekable and a seek without one is dropped.
 */
fun Player.seekWithinTrack(positionMs: Long) = seekTo(currentMediaItemIndex, positionMs)

/** The queue to save; one that ended has its last track at the start. */
fun Player.savedQueue(): SavedQueue {
    val queue = queue()
    val progress = progress()
    val position = if (playbackState == Player.STATE_ENDED) 0 else progress.positionMs
    return SavedQueue(queue.entries, queue.current, position, progress.durationMs)
}

/** What [read] gives at once whenever the [track] changes, and a few times a second in between. */
@OptIn(ExperimentalCoroutinesApi::class)
fun progressTicks(track: Flow<String?>, read: () -> PlaybackProgress): Flow<PlaybackProgress> =
    track.distinctUntilChanged().transformLatest {
        while (true) {
            emit(read())
            delay(PROGRESS_INTERVAL_MS)
        }
    }

private const val PROGRESS_INTERVAL_MS = 250L

/** Applies [edit] to the player, as [PlayQueue.applying] does to the queue. */
fun Player.apply(edit: QueueEdit) {
    when (edit) {
        is QueueEdit.Replace -> {
            setMediaItems(edit.entries.map(::queueRequest), edit.startIndex, 0)
            prepare()
            play()
        }

        is QueueEdit.Insert -> addMediaItems(edit.index, edit.entries.map(::queueRequest))

        is QueueEdit.Move -> moveMediaItems(edit.from, edit.to, edit.newIndex)

        is QueueEdit.Remove -> removeMediaItems(edit.from, edit.to)

        is QueueEdit.Rearrange -> {
            val current = currentMediaItemIndex
            val before = edit.before.map(::getMediaItemAt)
            val after = edit.after.map(::getMediaItemAt)
            // Before the current track first. Within a player event (shuffle's) the session hears of
            // each step only after the last, and throws if the track's final place isn't in it yet.
            if (edit.before != (0 until current).toList()) replaceMediaItems(0, current, before)
            replaceMediaItems(edit.from - current + before.size, mediaItemCount, after)
        }

        // Only the list positions change; the items keep their streams and keep playing.
        is QueueEdit.Relist -> edit.listIndices.forEachIndexed { i, listIndex ->
            val item = getMediaItemAt(i)
            if (item.listIndex != listIndex) replaceMediaItem(i, item.withListIndex(listIndex))
        }

        is QueueEdit.Seek -> {
            seekTo(edit.index, 0)
            playFromHere()
        }
    }
}

fun Player.apply(edits: List<QueueEdit>) = edits.forEach { apply(it) }

/** Skipping always plays the new track, also from pause or after playback stopped. */
fun Player.playFromHere() {
    if (playbackState == Player.STATE_IDLE) prepare()
    play()
}
