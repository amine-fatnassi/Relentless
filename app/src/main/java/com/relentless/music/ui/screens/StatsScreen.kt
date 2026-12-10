package com.relentless.music.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.history.Stats
import com.relentless.music.data.history.StatsRange
import com.relentless.music.ui.Nav
import com.relentless.music.ui.Route
import com.relentless.music.ui.components.Artwork
import com.relentless.music.ui.components.Chip
import com.relentless.music.ui.components.EmptyState
import com.relentless.music.ui.components.SongRow
import com.relentless.music.ui.theme.Radius
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space
import java.text.DateFormat
import java.util.Calendar

/** What you listened to, from this phone's history: time, plays, streak, most played songs and artists, and when. */
@Composable
fun StatsScreen(nav: Nav) {
    val plays by AppGraph.history.plays.collectAsState()
    var range by rememberSaveable { mutableStateOf(StatsRange.MONTH) }
    val stats = remember(plays, range) { Stats.of(plays, range) }
    val downloads by AppGraph.downloads.all.collectAsState()
    val playing by AppGraph.player.state.collectAsState()

    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text(
                stringResource(R.string.stats_title), style = Rl.type.display, color = Rl.colors.ink,
                modifier = Modifier.padding(start = Space.md, end = Space.md, top = Space.lg),
            )
            LazyRow(contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
                items(StatsRange.entries) { r ->
                    val label = when (r) { StatsRange.WEEK -> R.string.stats_week; StatsRange.MONTH -> R.string.stats_month; StatsRange.YEAR -> R.string.stats_year; StatsRange.ALL -> R.string.stats_all }
                    Chip(stringResource(label), r == range) { range = r }
                }
            }
        }
        if (stats.isEmpty) {
            item { Box(Modifier.fillMaxWidth().height(420.dp)) { EmptyState(R.drawable.ic_stats, stringResource(R.string.stats_empty_title), stringResource(R.string.stats_empty_body)) } }
            return@LazyColumn
        }
        item { Hero(stats) }
        item {
            ChartTitle(R.string.stats_by_day)
            val today = stringResource(R.string.today)
            val yesterday = stringResource(R.string.yesterday)
            BarChart(stats.byDay, Modifier.padding(horizontal = Space.md).fillMaxWidth().height(120.dp), label = { i -> dayLabel(stats.byDay.size - 1 - i, today, yesterday) })
        }
        item { ChartTitle(R.string.stats_top_artists) }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                itemsIndexed(stats.artists.take(10)) { i, a ->
                    Column(
                        Modifier.width(96.dp).pointerInput(a) { detectTapGestures { a.artist.id?.let { nav.open(Route.Artist(it)) } } },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box {
                            Artwork(a.picture, 88.dp, shape = CircleShape)
                            Text(
                                "${i + 1}", style = Rl.type.label, color = Rl.colors.onGreen,
                                modifier = Modifier.align(Alignment.BottomEnd).background(Rl.colors.green, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        Spacer(Modifier.height(Space.xs))
                        Text(a.artist.name, style = Rl.type.titleSm, color = Rl.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                        Text(duration(a.ms), style = Rl.type.caption, color = Rl.colors.inkMuted)
                    }
                }
            }
        }
        item { ChartTitle(R.string.stats_top_songs) }
        itemsIndexed(stats.songs.take(10), key = { _, s -> "top:" + s.song.id }) { i, s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "${i + 1}", style = Rl.type.title, color = if (i < 3) Rl.colors.greenText else Rl.colors.inkMuted,
                    textAlign = TextAlign.End, modifier = Modifier.padding(start = Space.md).width(24.dp),
                )
                SongRow(
                    s.song, { AppGraph.player.play(stats.songs.take(10).map { it.song }, i) }, Modifier.weight(1f),
                    download = downloads[s.song.id], playing = s.song.id == playing.song?.id,
                    trailing = { Text(pluralStringResource(R.plurals.plays_count, s.plays, s.plays), style = Rl.type.bodySm, color = Rl.colors.inkMuted) },
                )
            }
        }
        item {
            ChartTitle(R.string.stats_when)
            BarChart(stats.byHour.toList(), Modifier.padding(horizontal = Space.md).fillMaxWidth().height(100.dp), label = { h -> hourLabel(h) })
            stats.topHour?.let {
                Text(stringResource(R.string.stats_peak, hourLabel(it)), style = Rl.type.bodySm, color = Rl.colors.inkMuted, modifier = Modifier.padding(horizontal = Space.md, vertical = Space.xs))
            }
            Spacer(Modifier.height(Space.xl))
        }
    }
}

/** The big number (time listened) and four small ones. */
@Composable
private fun Hero(s: Stats) {
    val c = Rl.colors
    Column(Modifier.padding(horizontal = Space.md).fillMaxWidth().background(c.greenSoft, RoundedCornerShape(Radius.lg)).padding(Space.md)) {
        Text(stringResource(R.string.stats_listened), style = Rl.type.label, color = c.greenText)
        Text(duration(s.totalMs), style = Rl.type.display, color = c.ink)
        Spacer(Modifier.height(Space.sm))
        Row(Modifier.fillMaxWidth()) {
            Tile(R.string.stats_plays, "${s.plays}", Modifier.weight(1f))
            Tile(R.string.stats_songs, "${s.distinctSongs}", Modifier.weight(1f))
            Tile(R.string.stats_artists, "${s.distinctArtists}", Modifier.weight(1f))
            Tile(R.string.stats_streak, "${s.streak}", Modifier.weight(1f))
        }
    }
}

@Composable
private fun Tile(label: Int, value: String, modifier: Modifier) {
    Column(modifier) {
        Text(value, style = Rl.type.title, color = Rl.colors.ink)
        Text(stringResource(label), style = Rl.type.caption, color = Rl.colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ChartTitle(title: Int) = Text(
    stringResource(title), style = Rl.type.title, color = Rl.colors.ink,
    modifier = Modifier.padding(start = Space.md, end = Space.md, top = Space.lg, bottom = Space.sm),
)

/**
 * One series of listening time as thin bars on a baseline (rounded tops, 2dp gaps, no gridlines). The tallest bar is
 * labelled; tapping any bar shows its value instead. Light mode uses the deeper green: the bright one is too faint on
 * white to read as a mark.
 */
@Composable
private fun BarChart(values: List<Long>, modifier: Modifier, label: (Int) -> String) {
    val c = Rl.colors
    val bar = if (c.isDark) c.green else c.greenDeep
    val max = values.maxOrNull()?.coerceAtLeast(1) ?: 1
    var picked by remember(values) { mutableStateOf(values.indices.maxByOrNull { values[it] } ?: -1) }
    Column(modifier) {
        val p = picked
        Text(
            if (p in values.indices) "${label(p)} · ${duration(values[p])}" else " ",
            style = Rl.type.bodySm, color = c.ink, modifier = Modifier.padding(bottom = Space.xxs),
        )
        Canvas(
            Modifier.fillMaxWidth().weight(1f).pointerInput(values) {
                detectTapGestures { o -> picked = (o.x / (size.width.toFloat() / values.size)).toInt().coerceIn(0, values.lastIndex) }
            },
        ) {
            val slot = size.width / values.size
            val gap = 2.dp.toPx()
            val w = (slot - gap).coerceAtLeast(1f)
            val r = minOf(4.dp.toPx(), w / 2)
            values.forEachIndexed { i, v ->
                if (v <= 0) return@forEachIndexed
                val h = (size.height * v / max).coerceAtLeast(r * 2)
                val x = i * slot + gap / 2
                val top = size.height - h
                // Rounded at the data end only, square on the baseline.
                val path = Path().apply {
                    moveTo(x, size.height); lineTo(x, top + r)
                    quadraticTo(x, top, x + r, top); lineTo(x + w - r, top)
                    quadraticTo(x + w, top, x + w, top + r); lineTo(x + w, size.height); close()
                }
                drawPath(path, if (i == picked) bar else bar.copy(alpha = 0.55f))
            }
            drawRect(c.borderStrong, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
        }
    }
}

private fun duration(ms: Long): String {
    val min = ms / 60_000
    return when {
        min >= 60 -> "${min / 60} h ${min % 60} min"
        min >= 1 -> "$min min"
        else -> "${ms / 1000} s"
    }
}

/** "Today", "Yesterday", or a short date, [daysAgo] days back. */
private fun dayLabel(daysAgo: Int, today: String, yesterday: String): String = when (daysAgo) {
    0 -> today
    1 -> yesterday
    else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -daysAgo) }.time)
}

private fun hourLabel(h: Int): String = DateFormat.getTimeInstance(DateFormat.SHORT).format(
    Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, 0) }.time,
)
