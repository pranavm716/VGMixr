package io.github.pranavm716.vgmixr.domain.playback

import io.github.pranavm716.vgmixr.domain.model.Source

/** This video's YouTube page, starting where the track does when it is a slice of an album. */
fun Source.Stream.youtubeUrl(): String {
    val startSeconds = startMs / 1000
    val start = if (startSeconds > 0) "&t=${startSeconds}s" else ""
    return "https://www.youtube.com/watch?v=$videoId$start"
}
