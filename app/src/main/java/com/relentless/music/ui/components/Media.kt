package com.relentless.music.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import com.relentless.music.AppGraph
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.relentless.music.R
import com.relentless.music.data.model.ArtistItem
import com.relentless.music.data.model.BrowseItem
import com.relentless.music.data.model.Shelf
import com.relentless.music.data.model.Song
import com.relentless.music.data.model.SongItem
import com.relentless.music.data.model.formatDuration
import com.relentless.music.download.DownloadEntry
import com.relentless.music.playback.hiRes
import com.relentless.music.ui.screens.CollectionMenu
import com.relentless.music.ui.theme.Radius
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space

/** Cover art on the surfaceAlt tone (shown while it loads, or when there's none). */
@Composable
fun Artwork(url: String?, size: Dp, modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(Radius.sm), px: Int = 226) {
    Box(modifier.size(size).clip(shape).background(Rl.colors.surfaceAlt), contentAlignment = Alignment.Center) {
        // The note sits under the picture: it shows when there is none, or it fails (a phone file with no cover).
        Icon(painterResource(R.drawable.ic_music), null, tint = Rl.colors.inkMuted, modifier = Modifier.size(size / 3))
        if (url != null) {
            val sized = androidx.compose.runtime.remember(url, px) { hiRes(url, px) }
            AsyncImage(sized, null, Modifier.size(size), contentScale = ContentScale.Crop)
        }
    }
}

/**
 * One song: cover, title, artist and length, and its download state at the end. At least 64 tall; rows are
 * separated by space, not boxed. [playing] marks the song now playing in green.
 */
@Composable
fun SongRow(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    download: DownloadEntry? = null,
    playing: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    /** Null outside selection; in it, whether this row is picked (a check circle replaces nothing, it leads the row). */
    selected: Boolean? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val c = Rl.colors
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .background(if (selected == true) c.greenSoft else androidx.compose.ui.graphics.Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick ?: { SongMenu.open(song) })
            .padding(horizontal = Space.md, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected != null) {
            Icon(
                painterResource(if (selected) R.drawable.ic_check_circle else R.drawable.ic_circle), null,
                tint = if (selected) c.greenDeep else c.inkMuted, modifier = Modifier.padding(end = Space.sm).size(22.dp),
            )
        }
        Box(contentAlignment = Alignment.Center) {
            Artwork(song.thumbnail, 48.dp)
            if (playing) PlayingBars()
        }
        Spacer(Modifier.width(Space.sm))
        Column(Modifier.weight(1f)) {
            Text(song.title, style = Rl.type.titleSm, color = if (playing) c.greenText else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            val meta = listOfNotNull(song.artistText.ifBlank { null }, song.durationSec.takeIf { it > 0 }?.let { formatDuration(it.toLong()) })
            Text(meta.joinToString(" · "), style = Rl.type.bodySm, color = c.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        DownloadMark(download)
        trailing?.invoke()
    }
}

/** The logo's equalizer bars, small and bouncing, over the cover of the song now playing. */
@Composable
fun PlayingBars() {
    val c = Rl.colors
    val t = rememberInfiniteTransition(label = "bars")
    val phase by t.animateFloat(0f, (2 * Math.PI).toFloat(), infiniteRepeatable(tween(900, easing = LinearEasing)), label = "phase")
    Canvas(Modifier.size(48.dp).clip(RoundedCornerShape(Radius.sm)).background(c.ink.copy(alpha = 0.55f))) {
        val w = 4.dp.toPx(); val gap = 3.dp.toPx(); val maxH = 18.dp.toPx()
        val x0 = (size.width - 3 * w - 2 * gap) / 2
        repeat(3) { i ->
            val h = maxH * (0.35f + 0.65f * kotlin.math.abs(kotlin.math.sin(phase + i * 1.9f)))
            drawRoundRect(c.green, Offset(x0 + i * (w + gap), (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
        }
    }
}

/** Small state at a row's end: a tick when saved, a ring while it downloads, nothing otherwise. */
@Composable
fun DownloadMark(d: DownloadEntry?) {
    val c = Rl.colors
    when {
        d == null -> {}
        d.done -> Icon(painterResource(R.drawable.ic_check), stringResource(R.string.downloaded), tint = c.greenDeep, modifier = Modifier.padding(start = Space.xs).size(18.dp))
        d.active -> CircularProgressIndicator(
            progress = { d.percent / 100f }, modifier = Modifier.padding(start = Space.xs).size(18.dp),
            color = c.greenDeep, trackColor = c.surfaceAlt, strokeWidth = 2.dp,
        )
        d.failed -> Icon(painterResource(R.drawable.ic_retry), stringResource(R.string.download_failed), tint = c.red, modifier = Modifier.padding(start = Space.xs).size(18.dp))
    }
}

/** The saved ("Download all") playlist or album with this id, if any: playlist ids match with or without "VL". */
@Composable
fun savedCollection(id: String): com.relentless.music.data.library.SavedCollection? {
    val saved by AppGraph.saved.all.collectAsState()
    val key = id.removePrefix("VL")
    return saved.firstOrNull { it.id.removePrefix("VL") == key }
}

/**
 * A downloaded playlist or album's state, for its row or card: a ring filling up while its songs download, a check
 * once all are saved, nothing if it was never downloaded.
 */
@Composable
fun CollectionMark(id: String, modifier: Modifier = Modifier) {
    val c = Rl.colors
    val saved = savedCollection(id) ?: return
    AppGraph.downloads.all.collectAsState().value // follow progress
    val p = AppGraph.downloads.progressOf(saved.songIds) ?: return
    val frac = p.fraction
    // Stopped part way: neither saving nor saved.
    if (p.finished && p.done + p.failed < saved.songIds.size) return
    // Done once nothing is still on its way: songs that failed are listed inside, to retry, not left spinning here.
    if (p.finished) {
        Icon(painterResource(R.drawable.ic_check), stringResource(R.string.downloaded), tint = c.greenDeep, modifier = modifier.size(18.dp))
    } else {
        CircularProgressIndicator(
            progress = { frac }, modifier = modifier.size(18.dp), color = c.greenDeep, trackColor = c.surfaceAlt, strokeWidth = 2.dp,
        )
    }
}

/** An album, playlist, mix or artist card for shelves (artists round, the rest radius 18). */
@Composable
fun ItemCard(item: BrowseItem, onClick: () -> Unit, width: Dp = 140.dp) {
    val round = item is ArtistItem
    Column(Modifier.width(width).combinedClickable(onClick = onClick, onLongClick = CollectionMenu.hold(item)), horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start) {
        Box {
            Artwork(item.thumbnail, width, shape = if (round) CircleShape else RoundedCornerShape(Radius.md), px = 360)
            // Only a saved one has a mark: without this the circle behind it showed as a stray dot.
            if ((item is com.relentless.music.data.model.PlaylistItem || item is com.relentless.music.data.model.AlbumItem) && savedCollection(item.id) != null) {
                Box(Modifier.align(Alignment.BottomEnd).padding(Space.xs).clip(CircleShape).background(Rl.colors.bg).padding(4.dp)) {
                    CollectionMark(item.id)
                }
            }
        }
        Spacer(Modifier.height(Space.xs))
        Text(item.title, style = Rl.type.titleSm, color = Rl.colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (item.subtitle.isNotBlank()) {
            Text(item.subtitle, style = Rl.type.caption, color = Rl.colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A list row for anything that isn't a song (search results, library lists). */
@Composable
fun ItemRow(item: BrowseItem, selected: Boolean? = null, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = Rl.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp)
            .background(if (selected == true) c.greenSoft else androidx.compose.ui.graphics.Color.Transparent)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick ?: CollectionMenu.hold(item))
            .padding(horizontal = Space.md, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected != null) {
            Icon(
                painterResource(if (selected) R.drawable.ic_check_circle else R.drawable.ic_circle), null,
                tint = if (selected) c.greenDeep else c.inkMuted, modifier = Modifier.padding(end = Space.sm).size(22.dp),
            )
        }
        Artwork(item.thumbnail, 48.dp, shape = if (item is ArtistItem) CircleShape else RoundedCornerShape(Radius.sm))
        Spacer(Modifier.width(Space.sm))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = Rl.type.titleSm, color = Rl.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.subtitle.isNotBlank()) Text(item.subtitle, style = Rl.type.bodySm, color = Rl.colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (item is com.relentless.music.data.model.PlaylistItem || item is com.relentless.music.data.model.AlbumItem) {
            CollectionMark(item.id, Modifier.padding(start = Space.xs))
        }
    }
}

/** A titled shelf: song rows stacked, or cards in a sideways row. */
@Composable
fun ShelfView(shelf: Shelf, onItem: (BrowseItem) -> Unit, downloads: Map<String, DownloadEntry> = emptyMap(), playingId: String? = null) {
    Column(Modifier.padding(vertical = Space.sm)) {
        if (shelf.title.isNotBlank()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                Text(shelf.title, style = Rl.type.title, color = Rl.colors.ink, modifier = Modifier.weight(1f))
                // A shelf of song rows can be played as a whole.
                val songs = if (shelf.rows) shelf.items.filterIsInstance<SongItem>().map { it.song } else emptyList()
                if (songs.size > 1) SecondaryButton(stringResource(R.string.play_all), { AppGraph.player.play(songs) })
            }
        }
        if (shelf.rows) {
            // Columns of four songs side by side; the next column peeks in so it's clear you can swipe.
            val state = rememberLazyListState()
            LazyRow(state = state, flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Start), contentPadding = PaddingValues(end = Space.lg)) {
                items(shelf.items.chunked(4), contentType = { "column" }) { column ->
                    Column(Modifier.fillParentMaxWidth(0.88f)) {
                        column.forEach { item ->
                            if (item is SongItem) SongRow(item.song, { onItem(item) }, download = downloads[item.id], playing = item.id == playingId) {
                                IconButton(onClick = { SongMenu.open(item.song) }) {
                                    Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more), tint = Rl.colors.inkMuted)
                                }
                            }
                            else ItemRow(item) { onItem(item) }
                        }
                    }
                }
            }
        } else {
            LazyRow(contentPadding = PaddingValues(horizontal = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                items(shelf.items, key = { it.id + it.title }, contentType = { "card" }) { item -> ItemCard(item, { onItem(item) }) }
            }
        }
    }
}

/** A back arrow and a title, 64 tall. */
@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = Space.xxs), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back), tint = Rl.colors.ink) }
        Text(title, style = Rl.type.title, color = Rl.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        actions()
    }
}
