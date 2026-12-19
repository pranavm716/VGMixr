package io.github.pranavm716.vgmixr.domain.offline

import java.time.Duration
import java.time.Instant

/**
 * Holds back a video YouTube refused through every retry, so it doesn't use up the lookups
 * ([LookupPacer]) the other downloads need. Not thread-safe; one downloader uses it.
 */
class RefusedDownloads(val hold: Duration = Duration.ofMinutes(15)) {
    private val until = mutableMapOf<String, Instant>()

    fun onRefused(videoId: String, now: Instant) {
        until[videoId] = now.plus(hold)
    }

    /** Those of [videoIds] that may download at [now], in their order. */
    fun ready(videoIds: List<String>, now: Instant): List<String> =
        videoIds.filterNot { until[it]?.isAfter(now) == true }
}
