package io.github.pranavm716.vgmixr.data.settings

import android.content.Context
import androidx.core.content.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import io.github.pranavm716.vgmixr.domain.playback.QueueContext
import io.github.pranavm716.vgmixr.domain.playback.QueueEntry
import io.github.pranavm716.vgmixr.domain.playback.QueueStore
import io.github.pranavm716.vgmixr.domain.playback.SavedQueue
import javax.inject.Inject
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * [QueueStore] as JSON in SharedPreferences, a file of its own. Contexts are kept by their
 * [QueueContext.key]; one this version doesn't know loads as added to the queue, as a player item's
 * does.
 */
class PrefsQueueStore @Inject constructor(@ApplicationContext context: Context) : QueueStore {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    override fun load(): SavedQueue? {
        val text = prefs.getString(QUEUE, null) ?: return null
        val saved = try {
            json.decodeFromString<QueueJson>(text)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return SavedQueue(
            entries = saved.entries.map {
                QueueEntry(
                    it.track,
                    QueueContext.fromKey(it.context) ?: QueueContext.Queue,
                    it.listIndex
                )
            },
            current = saved.current,
            positionMs = saved.positionMs,
            durationMs = saved.durationMs
        )
    }

    override fun save(queue: SavedQueue) = prefs.edit {
        if (queue.entries.isEmpty()) {
            remove(QUEUE)
        } else {
            val saved = QueueJson(
                entries = queue.entries.map { EntryJson(it.trackId, it.context.key, it.listIndex) },
                current = queue.current,
                positionMs = queue.positionMs,
                durationMs = queue.durationMs
            )
            putString(QUEUE, json.encodeToString(QueueJson.serializer(), saved))
        }
    }

    @Serializable
    private data class QueueJson(
        val entries: List<EntryJson>,
        val current: Int,
        val positionMs: Long,
        val durationMs: Long? = null
    )

    @Serializable
    private data class EntryJson(val track: String, val context: String, val listIndex: Int? = null)

    private companion object {
        const val PREFS = "playback"
        const val QUEUE = "queue"
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
    }
}
