package io.github.pranavm716.vgmixr.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChangeIgnoreConsumed
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.pranavm716.vgmixr.R
import io.github.pranavm716.vgmixr.domain.playback.PlaybackProgress
import io.github.pranavm716.vgmixr.ui.components.ART_ASPECT
import io.github.pranavm716.vgmixr.ui.components.ArtTile
import io.github.pranavm716.vgmixr.ui.components.ChipsLine
import io.github.pranavm716.vgmixr.ui.components.MarqueeText
import io.github.pranavm716.vgmixr.ui.components.PlayPauseIcon
import io.github.pranavm716.vgmixr.ui.components.ThumbnailArt
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Now playing's header: the flag that reports the playing stream as wrong (step 15e), lit once
 * reported, and "Playing from" over where the track plays from; tapping that opens the family or
 * playlist. The arrow at the end opens the playing video on YouTube. As tall as the mini player, which cross-fades into it at the top of
 * the sheet.
 */
@Composable
fun NowPlayingHeader(
    onOpenPlayingFrom: (PlayingFromUi) -> Unit,
    viewModel: NowPlayingViewModel = hiltViewModel()
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    val visible = state as? NowPlayingUiState.Visible
    val playingFrom = visible?.playingFrom
    val youtubeUrl = visible?.youtubeUrl
    val uriHandler = LocalUriHandler.current
    Row(
        Modifier
            .fillMaxWidth()
            .height(66.dp)
            // Puts the flag's and the arrow's outer edges in line with the art's.
            .padding(horizontal = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val reported = visible?.reported == true
        IconButton(onClick = viewModel::onReport) {
            Icon(
                painterResource(if (reported) R.drawable.ic_flag_filled else R.drawable.ic_flag),
                contentDescription = stringResource(
                    if (reported) R.string.report_remove else R.string.report_wrong_source
                )
            )
        }
        // The tap target is as wide as the text and as tall as the header, with no ripple.
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Column(
                Modifier
                    .fillMaxHeight()
                    .then(
                        if (playingFrom != null && playingFrom != PlayingFromUi.Queue) {
                            Modifier.clickable(interactionSource = null, indication = null) {
                                onOpenPlayingFrom(playingFrom)
                            }
                        } else {
                            Modifier
                        }
                    ),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                PlayingFromText(playingFrom)
            }
        }
        // As wide as the flag, also when empty, so the context sits in the middle.
        if (youtubeUrl != null) {
            IconButton(onClick = { uriHandler.openUri(youtubeUrl) }) {
                Icon(
                    painterResource(R.drawable.ic_arrow_outward),
                    contentDescription = stringResource(R.string.open_on_youtube),
                    // Lighter than the flag, and with its weight at the top: larger and lower, it
                    // looks as large and as high.
                    modifier = Modifier.offset(y = 1.dp).size(27.dp)
                )
            }
        } else {
            Spacer(Modifier.width(48.dp))
        }
    }
}

/** "Playing from" over the family's or playlist's name, "Queue" or "Remixes". */
@Composable
private fun PlayingFromText(playingFrom: PlayingFromUi?) {
    if (playingFrom == null) return
    Text(
        stringResource(R.string.playing_from),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1
    )
    Text(
        when (playingFrom) {
            is PlayingFromUi.Family -> playingFrom.name
            is PlayingFromUi.Playlist -> playingFrom.name
            PlayingFromUi.Queue -> stringResource(R.string.playing_from_queue)
            PlayingFromUi.Remixes -> stringResource(R.string.playing_from_remixes)
            is PlayingFromUi.Games -> stringResource(R.string.playing_from_games)
            is PlayingFromUi.Playlists -> stringResource(R.string.playing_from_playlists)
        },
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

/**
 * Now playing's body, Shuttle's look: the 16:9 art, the title over its game chips, the seek
 * bar between the elapsed time and the length, previous / play-pause / next, and under them the
 * row of add to playlist (start), the favorite heart (centered) and the queue button (end). The
 * controls end in the timer button, whose dial ([TimerDialOverlay]) covers the lower part while it
 * is dragged. The title, seek bar and controls are one group, sitting low; the art is centered above it, between
 * the header's text and the title's letters (layout E of roadmap 13b's mockups).
 * Tapping the title or chips opens the track's own family ([onOpenFamily]), also when it plays
 * from a playlist, to reach the tracks around it; a user track's opens the Remixes tab
 * ([onOpenRemixes]). Swiping anywhere from the header to halfway between the chips and the seek
 * bar goes to the next track (left)
 * or always back to the previous one (right), sliding only the art until the track changes.
 */
@Composable
fun NowPlayingScreen(
    onOpenQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenFamily: (familyId: String) -> Unit,
    onOpenRemixes: () -> Unit,
    viewModel: NowPlayingViewModel = hiltViewModel()
) {
    val state = viewModel.uiState.collectAsStateWithLifecycle().value
    val visible = state as? NowPlayingUiState.Visible ?: return
    val background = MaterialTheme.colorScheme.background
    val tint = gameTint(visible.chips)
    val timer = remember { TimerButtonState() }
    Column(
        Modifier
            .fillMaxSize()
            // The track's game colors, faint at the top and gone by 40% down, carrying the mini
            // player's tint into now playing.
            .drawWithCache {
                val fade = Brush.verticalGradient(
                    0f to Color.Transparent,
                    TINT_FADE_END to background,
                    endY = size.height
                )
                onDrawBehind {
                    drawRect(tint)
                    drawRect(fade)
                }
            }
            .windowInsetsPadding(WindowInsets.systemBars)
            // Below the header, which the sheet draws on top.
            .padding(top = 66.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Everything from the header to halfway between the chips and the seek bar swipes: left
        // for the next track, right for the previous one. One drag state over the pieces makes
        // them one touch area.
        // The id comes with the art it names, so a swipe settles in the frame the art changes.
        val currentTrackId by rememberUpdatedState(visible.trackId)
        val swipe = rememberTrackSwipeState(visible.previous != null, visible.next != null)
        val swipeArea = Modifier
            .fillMaxWidth()
            .draggable(
                state = swipe.draggable,
                orientation = Orientation.Horizontal,
                onDragStopped = { velocity ->
                    swipe.settle(velocity, viewModel::onSwipePrevious, viewModel::onNext) {
                        currentTrackId
                    }
                }
            )
        Spacer(Modifier.weight(ABOVE_ART).then(swipeArea))
        // Only the art slides; the title and tint switch once the player has.
        Box(swipeArea.clipToBounds().onSizeChanged { swipe.widthPx = it.width.toFloat() }) {
            fun slot(side: Int) =
                IntOffset((swipe.offsetFor(visible.trackId) + side * swipe.widthPx).roundToInt(), 0)
            visible.previous?.let { TrackArt(it) { slot(-1) } }
            TrackArt(
                NowPlayingArt(visible.familyId, visible.thumbnail),
                Modifier.trackStretch(swipe)
            ) { slot(0) }
            visible.next?.let { TrackArt(it) { slot(1) } }
        }
        Spacer(Modifier.weight(BELOW_ART).then(swipeArea))
        // The title and chips swipe too, down to halfway to the seek bar; a tap still opens.
        Column(swipeArea, horizontalAlignment = Alignment.CenterHorizontally) {
            // A tap target without a ripple, as the header's "Playing from".
            Column(
                Modifier
                    .offset(y = INFO_NUDGE)
                    .clickable(interactionSource = null, indication = null) {
                        if (visible.opensRemixes) {
                            onOpenRemixes()
                        } else {
                            visible.familyId?.let(
                                onOpenFamily
                            )
                        }
                    },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // A title too wide scrolls, fading at both edges.
                MarqueeText(
                    visible.title,
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.padding(horizontal = SIDE_MARGIN)
                )
                Spacer(Modifier.height(12.dp))
                ChipsLine(visible.chips, visible.subtitle)
            }
            // The chips are drawn INFO_NUDGE low, so the swipe area ends halfway between them, as
            // seen, and the seek row.
            Spacer(Modifier.height((INFO_TO_SEEK + INFO_NUDGE) / 2))
        }
        Spacer(Modifier.height((INFO_TO_SEEK - INFO_NUDGE) / 2))
        Column(Modifier.padding(horizontal = SIDE_MARGIN)) {
            SeekRow(viewModel, timer)
            Spacer(Modifier.height(16.dp))
            Controls(
                visible.isPlaying,
                visible.isLoading,
                visible.shuffle,
                timer,
                viewModel
            )
        }
        Spacer(Modifier.weight(BELOW_CONTROLS))
        Box(Modifier.fillMaxWidth().padding(horizontal = SIDE_MARGIN)) {
            // White in both states, not the accent: filled when the track is a favorite.
            IconButton(onClick = viewModel::onToggleFavorite, Modifier.align(Alignment.Center)) {
                val favorite = visible.isFavorite
                Icon(
                    painterResource(
                        if (favorite) R.drawable.ic_favorite else R.drawable.ic_favorite_border
                    ),
                    contentDescription = stringResource(
                        if (favorite) R.string.remove_from_favorites else R.string.add_to_favorites
                    ),
                    tint = Color.White,
                    modifier = Modifier.size(BOTTOM_ICON)
                )
            }
            IconButton(onClick = onAddToPlaylist, Modifier.align(Alignment.CenterStart)) {
                Icon(
                    painterResource(R.drawable.ic_add),
                    contentDescription = stringResource(R.string.add_to_playlist),
                    modifier = Modifier.size(BOTTOM_ICON)
                )
            }
            IconButton(onClick = onOpenQueue, Modifier.align(Alignment.CenterEnd)) {
                Icon(
                    painterResource(R.drawable.ic_queue),
                    contentDescription = stringResource(R.string.queue),
                    modifier = Modifier.size(BOTTOM_ICON)
                )
            }
        }
        Spacer(Modifier.height(BOTTOM_MARGIN))
    }
    TimerDialOverlay(timer, viewModel)
}

/**
 * A track's 16:9 art, moved sideways by [offset] while the art is swiped; [stretch] is the
 * current track's [trackStretch].
 */
@Composable
private fun TrackArt(art: NowPlayingArt, stretch: Modifier = Modifier, offset: () -> IntOffset) {
    val modifier = Modifier
        .offset { offset() }
        .padding(horizontal = ART_MARGIN)
        .then(stretch)
        .fillMaxWidth()
        .aspectRatio(ART_ASPECT)
    val thumbnail = art.thumbnail
    if (thumbnail != null) ThumbnailArt(thumbnail, modifier) else ArtTile(modifier, art.familyId)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SeekRow(viewModel: NowPlayingViewModel, timer: TimerButtonState) {
    val progress = viewModel.progress.collectAsStateWithLifecycle().value
    val duration = progress.durationMs?.takeIf { it > 0 }
    // While dragging, the thumb and the elapsed time follow the finger; the seek happens on release.
    var dragged by remember { mutableStateOf<Float?>(null) }
    // Let go, they stay there until the player reports the new position, or the old one would flash
    // up in between. Another length is another track.
    var sought by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(sought) {
        val target = sought ?: return@LaunchedEffect
        withTimeoutOrNull(SEEK_WAIT_MS) {
            viewModel.progress.first { it.isAt(target) || it.durationMs != duration }
        }
        dragged = null
        sought = null
    }
    val fraction = dragged ?: progress.fraction()
    // New when the bar is enabled: one disabled mid-drag would count as dragged for good.
    val slider = remember(duration != null) { SliderState() }
    slider.value = fraction
    // A tap's; a drag moves the dot by itself, below.
    slider.onValueChange = { tapped ->
        if (!slider.isDragging) {
            dragged = tapped
            sought = null
        }
    }
    slider.onValueChangeFinished = {
        val target = dragged
        if (target != null && duration != null) {
            val position = (target * duration).toLong()
            viewModel.onSeek(position)
            sought = position
        } else {
            dragged = null
        }
    }
    val dot by animateDpAsState(
        if (slider.isDragging) DOT_DRAGGED else DOT,
        tween(DOT_GROW_MS),
        label = "seek dot"
    )
    val accent = MaterialTheme.colorScheme.primary
    val cap = viewModel.cap.collectAsStateWithLifecycle().value
    // Where the length cap ends this track; while the cap is dragged, where the new one would.
    val picked = timer.dial?.takeIf { it.axis == TimerAxis.CAP }?.picked
    val mark = cap.copy(seconds = picked ?: cap.seconds).markAt(duration)
    // Glides from one length to the next, but another track's mark is there at once.
    val markAt = remember(duration, mark == null) { Animatable(mark ?: 0f) }
    LaunchedEffect(markAt, mark) { mark?.let { markAt.animateTo(it, tween(MARK_GLIDE_MS)) } }
    val markColor = LocalContentColor.current
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TimeText(formatTime(if (duration != null) (fraction * duration).toLong() else 0))
        Slider(
            state = slider,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp)
                // A drag moves the dot from where it was by as much as the finger moves. The slider
                // would put it under the finger, and stops following that at the line's end.
                .pointerInput(slider) {
                    val line = size.width - DOT_DRAGGED.toPx()
                    awaitPointerEventScope {
                        while (true) {
                            val finger = awaitPointerEvent(PointerEventPass.Initial).changes.first()
                            val moved = finger.positionChangeIgnoreConsumed().x / line
                            if (!slider.isDragging || moved == 0f) continue
                            val from = dragged ?: viewModel.progress.value.fraction()
                            dragged = (from + moved).coerceIn(0f, 1f)
                            sought = null
                        }
                    }
                },
            enabled = duration != null,
            thumb = {
                // As large as the dot gets, or the line would shift as it grows.
                Box(Modifier.size(DOT_DRAGGED), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(dot).testTag(SEEK_DOT).background(accent, CircleShape))
                }
            },
            track = { sliderState ->
                SliderDefaults.Track(
                    sliderState = sliderState,
                    modifier = Modifier.height(3.dp).drawWithContent {
                        drawContent()
                        if (mark != null) drawCapMark(markAt.value, markColor)
                    },
                    colors = SliderDefaults.colors(
                        activeTrackColor = accent,
                        inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant,
                        disabledInactiveTrackColor = MaterialTheme.colorScheme.outlineVariant
                    ),
                    drawStopIndicator = null,
                    thumbTrackGapSize = 0.dp
                )
            }
        )
        TimeText(duration?.let(::formatTime) ?: "–:––")
    }
}

/** A small upright line across the seek bar's track, [at] of its width. */
private fun DrawScope.drawCapMark(at: Float, color: Color) {
    val mark = Size(2.dp.toPx(), 12.dp.toPx())
    drawRoundRect(
        color,
        topLeft = Offset(size.width * at - mark.width / 2, (size.height - mark.height) / 2),
        size = mark,
        cornerRadius = CornerRadius(1.dp.toPx())
    )
}

@Composable
private fun TimeText(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun Controls(
    isPlaying: Boolean,
    isLoading: Boolean,
    shuffle: Boolean,
    timer: TimerButtonState,
    viewModel: NowPlayingViewModel
) {
    // Spotify's row: each control centered a fixed distance from the middle, play/pause on it.
    // The far right is the timer button (step 15g).
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        ControlSlot(-OUTER_OFFSET) {
            IconButton(onClick = viewModel::onShuffle, Modifier.requiredSize(48.dp)) {
                Icon(
                    painterResource(R.drawable.ic_shuffle),
                    contentDescription = stringResource(
                        if (shuffle) R.string.shuffle_on else R.string.shuffle_off
                    ),
                    // The accent when on; off, previous and next's color.
                    tint = if (shuffle) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        LocalContentColor.current
                    },
                    modifier = Modifier.size(SHUFFLE_ICON)
                )
            }
        }
        ControlSlot(-SKIP_OFFSET) {
            IconButton(onClick = viewModel::onPrevious, Modifier.requiredSize(56.dp)) {
                Icon(
                    painterResource(R.drawable.ic_skip_previous),
                    contentDescription = stringResource(R.string.previous),
                    modifier = Modifier.size(SKIP_ICON)
                )
            }
        }
        ControlSlot(0.dp) {
            Box(
                Modifier
                    .size(PLAY_SIZE)
                    // Clipped first, so the ripple stays inside the circle.
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .clickable(onClick = viewModel::onPlayPause),
                contentAlignment = Alignment.Center
            ) {
                when {
                    isLoading -> CircularProgressIndicator(
                        modifier = Modifier.size(LOADING_SIZE),
                        color = Color.White,
                        strokeWidth = 3.dp
                    )

                    else -> PlayPauseIcon(isPlaying, Modifier.size(PLAY_ICON), tint = Color.White)
                }
            }
        }
        ControlSlot(SKIP_OFFSET) {
            IconButton(onClick = viewModel::onNext, Modifier.requiredSize(56.dp)) {
                Icon(
                    painterResource(R.drawable.ic_skip_next),
                    contentDescription = stringResource(R.string.next),
                    modifier = Modifier.size(SKIP_ICON)
                )
            }
        }
        ControlSlot(OUTER_OFFSET) {
            TimerButton(timer, viewModel)
        }
    }
}

/** A control centered [offset] from the row's middle; its touch target may overflow the row. */
@Composable
private fun ControlSlot(offset: Dp, content: @Composable () -> Unit) {
    Box(Modifier.offset(x = offset), contentAlignment = Alignment.Center) { content() }
}

// Spotify's controls row, measured from a screenshot of its now playing on the phone (360dp
// wide). Each control's center lies a fixed distance from the middle: skips 76dp, shuffle and
// repeat 144dp. Material Symbols' glyphs have other proportions than Spotify's, so each icon is
// sized for its glyph to cover the same area as Spotify's (glyph sizes in dp).
private val SKIP_OFFSET = 76.dp
private val OUTER_OFFSET = TIMER_FROM_MIDDLE.dp

private val SHUFFLE_ICON = 31.5.dp

// Glyph 23.8 x 22 (Spotify's 21.5 x 23.8).
private val SKIP_ICON = 44.dp

// The circle is Spotify's; its triangle 15.6 x 19.8 (Spotify's 17.2 x 19.5).
private val PLAY_SIZE = 64.dp
private val PLAY_ICON = 34.dp
private val LOADING_SIZE = 27.dp

/** Whether this was read after a seek to [target]: there, or played on a little from it. */
private fun PlaybackProgress.isAt(target: Long): Boolean =
    positionMs - target in -50..SEEK_PLAYED_ON_MS

/** The seek bar's dot, for tests. */
const val SEEK_DOT = "seekDot"

private val DOT = 10.dp
private val DOT_DRAGGED = 16.dp
private const val DOT_GROW_MS = 100

// How long the length cap's mark takes to its next place.
private const val MARK_GLIDE_MS = 120

// The player reports its position every 250 ms; a seek that hasn't shown after this never will.
private const val SEEK_WAIT_MS = 1_000L
private const val SEEK_PLAYED_ON_MS = 500L

private fun PlaybackProgress.fraction(): Float {
    val duration = durationMs?.takeIf { it > 0 } ?: return 0f
    return (positionMs.toFloat() / duration).coerceIn(0f, 1f)
}

// The art takes most of the width, a little less than Shuttle's; the tint is gone 40% down.
// The art's distance from the screen edges: half of the 40dp it had, so it fills more of the width.
private val ART_MARGIN = 20.dp

// Measured on the phone: with equal gaps, the title's letters sat 11dp closer to the art than the
// chips to the slider's thumb, since the slider leaves room above its thumb. The group keeps it.
private val INFO_NUDGE = 6.dp

// The margin of everything else.
private val SIDE_MARGIN = 24.dp

// From the chips to the seek bar, as far as the art was from the title before the art went 16:9.
private val INFO_TO_SEEK = 35.dp

// How the free space splits, in the dp it comes to on the phone (360x780dp): the controls start
// where an equal split around the title would put them, and the art is centered between the
// header's text and the title's letters (each 94dp away), which puts it 4.7dp above the middle of
// its gap, since the header's text sits high in its box and the title's letters low in theirs.
private const val ABOVE_ART = 73.4f
private const val BELOW_ART = 82.74f
private const val BELOW_CONTROLS = 51.06f

// Under the row of add to playlist, favorite and queue: it sits two thirds of its icons' height
// (16dp) above where 8dp put it.
// The bottom row's add, heart and queue: a touch over Material's 24dp, inside their 48dp buttons.
private val BOTTOM_ICON = 26.dp

private val BOTTOM_MARGIN = 24.dp
private const val TINT_FADE_END = 0.4f
