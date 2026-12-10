package com.relentless.music.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import com.relentless.music.ui.theme.Motion
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.lyrics.Lyrics
import com.relentless.music.data.model.Song
import com.relentless.music.data.model.formatDuration
import com.relentless.music.ui.components.Artwork
import com.relentless.music.ui.components.Chip
import com.relentless.music.ui.components.DownloadMark
import com.relentless.music.ui.components.Load
import com.relentless.music.ui.components.SecondaryButton
import com.relentless.music.ui.components.rememberLoad
import com.relentless.music.ui.theme.Radius
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/** The player's position, read a few times a second while shown. */
@Composable
private fun rememberPosition(): Long = produceState(AppGraph.player.positionMs) {
    while (isActive) { value = AppGraph.player.positionMs; delay(250) }
}.value

/** The bar above the tabs while something plays: cover, title, a thin progress line, play/pause and next. */
@Composable
fun MiniPlayer(onOpen: () -> Unit) {
    val state by AppGraph.player.state.collectAsState()
    val song = state.song ?: return
    val c = Rl.colors
    val pos = rememberPosition()
    val frac = if (state.durationMs > 0) (pos.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(c.surface)
            .drawBehind {
                drawLine(c.borderSubtle, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx())
                drawLine(c.green, Offset(0f, 0f), Offset(size.width * frac, 0f), 2.dp.toPx())
            }
            .clickable(onClick = onOpen)
            .padding(start = Space.sm, end = Space.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(song.thumbnail, 44.dp)
        Spacer(Modifier.width(Space.sm))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = Rl.type.titleSm, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(state.error ?: song.artistText, style = Rl.type.caption, color = if (state.error != null) c.red else c.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        PlayPause(state.isPlaying, state.buffering, big = false)
        IconButton(onClick = AppGraph.player::next, enabled = state.hasNext) {
            Icon(painterResource(R.drawable.ic_next), stringResource(R.string.next), tint = if (state.hasNext) c.ink else c.borderStrong)
        }
    }
}

@Composable
private fun PlayPause(playing: Boolean, buffering: Boolean, big: Boolean) {
    val c = Rl.colors
    val size = if (big) 72.dp else 44.dp
    Box(
        Modifier.size(size).clip(CircleShape).background(if (big) c.green else c.bg.copy(alpha = 0f)).clickable(onClick = AppGraph.player::toggle),
        contentAlignment = Alignment.Center,
    ) {
        if (buffering && !playing) {
            CircularProgressIndicator(Modifier.size(if (big) 32.dp else 22.dp), color = if (big) c.onGreen else c.greenDeep, strokeWidth = 2.5.dp, trackColor = c.bg.copy(alpha = 0f))
        } else {
            Icon(
                painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                stringResource(if (playing) R.string.pause else R.string.play),
                tint = if (big) c.onGreen else c.ink, modifier = Modifier.size(if (big) 36.dp else 26.dp),
            )
        }
    }
}

/** Now playing: cover or lyrics, the song, a seek bar and the controls. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerScreen(onClose: () -> Unit) {
    val state by AppGraph.player.state.collectAsState()
    val song = state.song
    val c = Rl.colors
    // 0 cover (always first), 1 the music video, 2 lyrics.
    var view by rememberSaveable { mutableStateOf(0) }
    val downloads by AppGraph.downloads.all.collectAsState()
    val pos = rememberPosition()
    Column(
        Modifier.fillMaxSize().background(c.bg).clickable(enabled = false) {}.windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = Space.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(64.dp), contentAlignment = Alignment.Center) {
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.CenterStart)) {
                Icon(painterResource(R.drawable.ic_collapse), stringResource(R.string.close), tint = c.ink)
            }
            ViewTabs(listOf(stringResource(R.string.show_cover), stringResource(R.string.show_video), stringResource(R.string.lyrics)), view) { view = it }
        }
        if (song == null) return@Column
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (view == 2) LyricsView(song, pos)
            else if (view == 1) VideoPane(song, state.isPlaying, minOf(maxWidth, maxHeight))
            else Artwork(song.thumbnail, minOf(maxWidth, maxHeight), shape = RoundedCornerShape(Radius.lg), px = 720)
        }
        Spacer(Modifier.height(Space.lg))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(song.title, style = Rl.type.headline, color = c.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(state.error ?: song.artistText, style = Rl.type.body, color = if (state.error != null) c.red else c.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val d = downloads[song.id]
            if (song.isLocal) Unit
            else if (d == null || d.failed) {
                IconButton(onClick = { AppGraph.downloads.download(song) }) {
                    Icon(painterResource(R.drawable.ic_download), stringResource(R.string.download), tint = c.ink)
                }
            } else Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) { DownloadMark(d) }
        }
        Spacer(Modifier.height(Space.sm))
        SeekBar(pos, state.durationMs)
        Row(Modifier.fillMaxWidth().padding(vertical = Space.md), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            ModeButton(state.mode)
            IconButton(onClick = AppGraph.player::previous, modifier = Modifier.size(56.dp)) {
                Icon(painterResource(R.drawable.ic_previous), stringResource(R.string.previous), tint = c.ink, modifier = Modifier.size(32.dp))
            }
            PlayPause(state.isPlaying, state.buffering, big = true)
            IconButton(onClick = AppGraph.player::next, enabled = state.hasNext, modifier = Modifier.size(56.dp)) {
                Icon(painterResource(R.drawable.ic_next), stringResource(R.string.next), tint = if (state.hasNext) c.ink else c.borderStrong, modifier = Modifier.size(32.dp))
            }
            IconButton(onClick = { com.relentless.music.ui.components.SongMenu.open(song) }, modifier = Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more), tint = c.ink)
            }
        }
    }
}

/** Cover, Video, Lyrics: text tabs in the middle of the top bar, the chosen one in ink over a short green line. */
@Composable
private fun ViewTabs(labels: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    val c = Rl.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        labels.forEachIndexed { i, label ->
            val on = i == selected
            val line by androidx.compose.animation.core.animateDpAsState(if (on) 20.dp else 0.dp, tween(Motion.BASE, easing = Motion.EaseOut), label = "tab")
            Column(
                Modifier.clip(RoundedCornerShape(Radius.sm))
                    .clickable(role = androidx.compose.ui.semantics.Role.Tab) { onSelect(i) }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(label, style = Rl.type.titleSm, color = if (on) c.ink else c.inkMuted)
                Spacer(Modifier.height(5.dp))
                Box(Modifier.width(line).height(3.dp).clip(CircleShape).background(if (c.isDark) c.green else c.greenDeep))
            }
        }
    }
}

/**
 * One button for the play order, tapped through: in order, shuffle, repeat the queue, repeat this song. Off shows
 * the shuffle sign greyed; on shows its sign in green with a dot under it.
 */
@Composable
private fun ModeButton(mode: com.relentless.music.playback.PlayMode) {
    val c = Rl.colors
    val on = mode != com.relentless.music.playback.PlayMode.IN_ORDER
    val icon = when (mode) {
        com.relentless.music.playback.PlayMode.REPEAT_ALL -> R.drawable.ic_repeat
        com.relentless.music.playback.PlayMode.REPEAT_ONE -> R.drawable.ic_repeat_one
        else -> R.drawable.ic_shuffle
    }
    val label = stringResource(when (mode) {
        com.relentless.music.playback.PlayMode.IN_ORDER -> R.string.mode_in_order
        com.relentless.music.playback.PlayMode.SHUFFLE -> R.string.mode_shuffle
        com.relentless.music.playback.PlayMode.REPEAT_ALL -> R.string.mode_repeat_all
        com.relentless.music.playback.PlayMode.REPEAT_ONE -> R.string.mode_repeat_one
    })
    Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = label, onClick = AppGraph.player::cycleMode), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), label, tint = if (on) (if (c.isDark) c.green else c.greenDeep) else c.inkMuted, modifier = Modifier.size(26.dp))
        if (on) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp).size(4.dp).clip(CircleShape).background(if (c.isDark) c.green else c.greenDeep))
    }
}

/**
 * The progress bar: a slim rounded track, green up to the playhead, with a round handle. Tap or drag anywhere; while
 * dragging the track thickens, the handle grows and the time follows the finger.
 */
@Composable
private fun SeekBar(pos: Long, duration: Long) {
    val c = Rl.colors
    var drag by remember { mutableStateOf<Float?>(null) }
    val frac = drag ?: if (duration > 0) (pos.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val lift by animateFloatAsState(if (drag != null) 1f else 0f, tween(Motion.BASE, easing = Motion.EaseOut), label = "lift")
    val played = if (c.isDark) c.green else c.greenDeep
    fun seek(f: Float) { if (duration > 0) AppGraph.player.seekTo((f.coerceIn(0f, 1f) * duration).toLong()) }
    Canvas(
        Modifier.fillMaxWidth().height(32.dp)
            .pointerInput(duration) { detectTapGestures { o -> seek(o.x / size.width) } }
            .pointerInput(duration) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f) },
                    onDragEnd = { drag?.let(::seek); drag = null },
                    onDragCancel = { drag = null },
                ) { change, _ -> change.consume(); drag = (change.position.x / size.width).coerceIn(0f, 1f) }
            },
    ) {
        val mid = size.height / 2
        val r = 6.dp.toPx() + 3.dp.toPx() * lift
        val track = 4.dp.toPx() + 2.dp.toPx() * lift
        val x = r + frac * (size.width - 2 * r)
        drawLine(c.borderStrong.copy(alpha = 0.5f), Offset(r, mid), Offset(size.width - r, mid), track, StrokeCap.Round)
        drawLine(played, Offset(r, mid), Offset(x, mid), track, StrokeCap.Round)
        drawCircle(c.ink, r, Offset(x, mid))
    }
    Row(Modifier.fillMaxWidth()) {
        Text(
            formatDuration((frac * duration).toLong() / 1000), style = Rl.type.caption,
            color = if (drag != null) c.greenText else c.inkMuted,
        )
        Spacer(Modifier.weight(1f))
        Text(formatDuration(duration / 1000), style = Rl.type.caption, color = c.inkMuted)
    }
}

/**
 * The song's music video, picture only: the sound still comes from the song, and the video is kept within a few
 * tenths of a second of it. Songs with only a still cover say so and keep the cover.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun VideoPane(song: Song, playing: Boolean, size: androidx.compose.ui.unit.Dp) {
    val c = Rl.colors
    val url by produceState<Result<String?>?>(null, song.id) {
        value = runCatching {
            withContext(Dispatchers.IO) {
                val id = if (song.isLocal) null else AppGraph.ytm.musicVideo(song.id)
                id?.let(AppGraph.streams::videoUrl)
            }
        }.onFailure { android.util.Log.w("RelVideo", "${song.id}: no video", it) }
    }
    val u = url
    if (u == null || u.getOrNull() == null) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Artwork(song.thumbnail, size * 0.8f, shape = RoundedCornerShape(Radius.lg), px = 720)
            Spacer(Modifier.height(Space.sm))
            Text(
                stringResource(if (u == null) R.string.video_loading else R.string.no_video),
                style = Rl.type.bodySm, color = c.inkMuted,
            )
        }
        return
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val player = remember(u) {
        androidx.media3.exoplayer.ExoPlayer.Builder(ctx)
            .setMediaSourceFactory(androidx.media3.exoplayer.source.DefaultMediaSourceFactory(androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(AppGraph.http)))
            .build().apply {
                volume = 0f
                setMediaItem(androidx.media3.common.MediaItem.fromUri(u.getOrThrow()!!))
                prepare()
                seekTo(AppGraph.player.positionMs)
            }
    }
    androidx.compose.runtime.DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(player, playing) { player.playWhenReady = playing }
    LaunchedEffect(player) {
        player.addListener(object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) { android.util.Log.w("RelVideo", "video failed", error) }
        })
        while (true) {
            kotlinx.coroutines.delay(1_000)
            // Only a playing video is put back in step: one still loading would be sent back to loading again.
            if (player.playbackState != androidx.media3.common.Player.STATE_READY || !player.isPlaying) continue
            val audio = AppGraph.player.positionMs
            if (kotlin.math.abs(player.currentPosition - audio) > 500) player.seekTo(audio + 250)
        }
    }
    androidx.compose.ui.viewinterop.AndroidView(
        factory = { android.view.TextureView(it).also(player::setVideoTextureView) },
        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(Radius.lg)).background(Color.Black),
    )
}

/** Synced lyrics follow the song (the line being sung in ink, the rest muted; tap a line to go there); plain ones scroll. */
@Composable
private fun LyricsView(song: Song, pos: Long) {
    val c = Rl.colors
    val load = rememberLoad("lyrics:${song.id}") { AppGraph.lyrics.get(song) }
    when (val s = load.state) {
        Load.Loading -> Text(stringResource(R.string.lyrics_loading), style = Rl.type.body, color = c.inkMuted)
        is Load.Failed -> SecondaryButton(stringResource(R.string.retry), load::reload, icon = R.drawable.ic_retry)
        is Load.Ready<Lyrics?> -> {
            val lyrics = s.value
            if (lyrics == null || lyrics.lines.isEmpty()) {
                Text(stringResource(R.string.lyrics_none), style = Rl.type.body, color = c.inkMuted)
                return
            }
            val current = lyrics.indexAt(pos + 300)
            val list = rememberLazyListState()
            LaunchedEffect(current) { if (current >= 0) list.animateScrollToItem(current, -300) }
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(vertical = Space.xxl)) {
                itemsIndexed(lyrics.lines) { i, line ->
                    val now = lyrics.synced && i == current
                    Text(
                        line.text.ifBlank { "♪" },
                        // Each line reads in its own direction (Arabic lines start on the right).
                        style = (if (lyrics.synced) Rl.type.title else Rl.type.body).copy(textDirection = TextDirection.Content),
                        color = if (!lyrics.synced || now) c.ink else c.inkMuted.copy(alpha = if (i < current) 0.55f else 0.8f),
                        modifier = Modifier.fillMaxWidth()
                            .clickable(enabled = lyrics.synced) { AppGraph.player.seekTo(line.timeMs) }
                            .padding(vertical = if (lyrics.synced) Space.xs else 2.dp),
                    )
                }
                item {
                    Text(stringResource(R.string.lyrics_source, lyrics.source), style = Rl.type.caption, color = c.inkMuted,
                        modifier = Modifier.fillMaxWidth().padding(top = Space.lg), textAlign = TextAlign.Start)
                }
            }
        }
    }
}
