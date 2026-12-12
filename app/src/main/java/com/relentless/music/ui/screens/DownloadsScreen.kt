package com.relentless.music.ui.screens

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import com.relentless.music.data.local.matching
import com.relentless.music.data.library.byLastPlayed
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import com.relentless.music.ui.components.SongMenu
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.model.Song
import com.relentless.music.download.DownloadEntry
import com.relentless.music.ui.Nav
import com.relentless.music.ui.Route
import com.relentless.music.ui.components.Artwork
import com.relentless.music.ui.components.Chip
import com.relentless.music.ui.components.EmptyState
import com.relentless.music.ui.components.Refreshable
import com.relentless.music.ui.components.SecondaryButton
import com.relentless.music.ui.components.SectionHeader
import com.relentless.music.ui.components.SongRow
import com.relentless.music.ui.components.TopBar
import com.relentless.music.ui.theme.Radius
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space

/**
 * A group of downloaded songs: a saved playlist or album, or all of one artist's. [songs] are the ones saved (what
 * plays); [entries] also has the ones that failed or are still coming, so they can be seen and retried.
 */
data class DownloadGroup(
    val key: String, val title: String, val subtitle: String, val cover: String?, val songs: List<Song>, val round: Boolean = false,
    val entries: List<DownloadEntry> = emptyList(),
) {
    val failed: Int get() = entries.count { it.failed }
}

/** The downloads grouped three ways, from the songs actually saved (so all of it works offline). */
internal fun groups(kind: String, done: List<Song>, entries: Map<String, DownloadEntry>, played: Map<String, Long> = emptyMap()): List<DownloadGroup> = when (kind) {
    "playlist", "album" -> {
        val album = kind == "album"
        // The one played from last first, then newest saved.
        val saved = AppGraph.saved.all.value.filter { it.album == album }.byLastPlayed(played) { it.id }.mapNotNull { c ->
            // Listed from the moment it's saved, even before its first song is done (its row shows the progress).
            val all = c.songIds.mapNotNull { id -> entries[id] }
            if (all.isEmpty()) null
            else DownloadGroup("$kind:${c.id}", c.title, c.subtitle, c.thumbnail, all.filter { it.done }.map { it.song }, entries = all)
        }
        if (!album) saved else {
            // Albums also from single songs saved on their own: every album with at least one song here.
            val have = saved.map { it.key }.toSet()
            saved + done.filter { it.album != null }.groupBy { it.album!!.id ?: it.album.title }
                .filter { (k, _) -> "album:$k" !in have }
                .map { (k, songs) -> DownloadGroup("album:$k", songs.first().album!!.title, songs.first().artistText, songs.first().thumbnail, songs) }
        }
    }
    else -> done.filter { it.artists.isNotEmpty() }.groupBy { it.artists.first().let { a -> a.id ?: a.name } }
        .map { (k, songs) -> DownloadGroup("artist:$k", songs.first().artists.first().name, "", songs.first().thumbnail, songs, round = true) }
        .sortedByDescending { it.songs.size }
}

private val sections = listOf(R.string.downloads_songs, R.string.downloads_device, R.string.downloads_playlists, R.string.downloads_albums, R.string.downloads_artists)
private val kinds = listOf("songs", "device", "playlist", "album", "artist")

/**
 * Everything saved for offline, as songs or grouped by playlist, album and artist, plus the music files on the phone.
 * The search bar narrows whichever list is shown. Failed downloads retry on tap.
 */
@Composable
fun DownloadsScreen(nav: Nav) {
    val all by AppGraph.downloads.all.collectAsState()
    val savedList by AppGraph.saved.all.collectAsState() // regroup when a collection is saved
    val played by AppGraph.played.at.collectAsState()
    val device by AppGraph.local.songs.collectAsState()
    var section by rememberSaveable { mutableIntStateOf(0) }
    var query by rememberSaveable { mutableStateOf("") }
    // Worked out again only when the downloads, the saved playlists or the search change, not on every frame.
    val entries = remember(all) { all.values.toList().asReversed() }
    val done = remember(entries) { entries.filter { it.done }.map { it.song } }
    val shownEntries = remember(entries, query) { if (query.isBlank()) entries else entries.filter { listOf(it.song).matching(query).isNotEmpty() } }
    val shownDone = remember(shownEntries) { shownEntries.filter { it.done }.map { it.song } }
    val allGroups = remember(all, done, savedList, played) { kinds.associateWith { k -> if (k == "songs" || k == "device") emptyList() else groups(k, done, all, played) } }
    val counts = listOf(done.size, device?.size, allGroups["playlist"]?.size, allGroups["album"]?.size, allGroups["artist"]?.size)
    val chips = rememberLazyListState()
    val size = Formatter.formatShortFileSize(LocalContext.current, entries.sumOf { it.bytes })
    val header = @Composable {
        SectionHeader(
            stringResource(R.string.downloads_title),
            pluralStringResource(R.plurals.downloads_count, done.size, done.size, size),
            Modifier.padding(start = Space.md, end = Space.md, top = Space.lg, bottom = Space.xs), big = true,
        )
        SearchField(query, { query = it }, onSubmit = {}, modifier = Modifier.padding(horizontal = Space.md, vertical = Space.xs), hint = R.string.downloads_search_hint)
        LazyRow(state = chips, contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            items(sections.size) { i ->
                // Each section says how many it holds.
                val n = counts[i]
                Chip(if (n == null || n == 0) stringResource(sections[i]) else "${stringResource(sections[i])} · $n", i == section) { section = i }
            }
        }
    }
    when {
        section == 1 -> DeviceSongs(query, header)
        all.isEmpty() -> HeadedList(header) {
            filling { EmptyState(R.drawable.ic_download, stringResource(R.string.downloads_empty_title), stringResource(R.string.downloads_empty_body)) }
        }
        section == 0 -> SongList(shownEntries, shownDone) {
            header()
            PlayButtons(shownDone)
        }
        else -> {
            val list = remember(allGroups, section, query) {
                allGroups[kinds[section]].orEmpty().filter { g -> g.title.contains(query.trim(), ignoreCase = true) || g.songs.matching(query).isNotEmpty() }
            }
            HeadedList(header) {
                if (list.isEmpty()) item { Text(stringResource(R.string.library_nothing), style = Rl.type.body, color = Rl.colors.inkMuted, modifier = Modifier.padding(Space.md)) }
                items(list, key = { it.key }, contentType = { "group" }) { g -> GroupRow(g) { nav.open(Route.Downloaded(g.key)) } }
                item { Spacer(Modifier.height(Space.lg)) }
            }
        }
    }
}

/** A list with the page's top part as its first item, so the whole page scrolls, not just what's under it. */
@Composable
internal fun HeadedList(header: @Composable () -> Unit, modifier: Modifier = Modifier.fillMaxSize(), body: LazyListScope.() -> Unit) {
    LazyColumn(modifier) {
        item(key = "header") { header() }
        body()
    }
}

/** An empty state or a notice filling most of what's under the header. */
internal fun LazyListScope.filling(content: @Composable () -> Unit) = item { Box(Modifier.fillParentMaxHeight(0.6f)) { content() } }

/** The phone's own music files: asks to read them first, then lists them (searchable, playable offline). */
@Composable
private fun DeviceSongs(query: String, header: @Composable () -> Unit) {
    val local = AppGraph.local
    val songs by local.songs.collectAsState()
    val playing by AppGraph.player.state.collectAsState()
    var allowed by remember { mutableStateOf(local.allowed()) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { allowed = it }
    LaunchedEffect(allowed) { if (allowed) local.refresh() }
    if (!allowed) {
        HeadedList(header) {
            filling {
                EmptyState(
                    R.drawable.ic_phone, stringResource(R.string.device_permission_title), stringResource(R.string.device_permission_body),
                    action = stringResource(R.string.device_permission_allow), onAction = { ask.launch(local.permission) },
                )
            }
        }
        return
    }
    val list = songs.orEmpty()
    val shown = list.matching(query)
    val sel = com.relentless.music.ui.components.rememberSelection()
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) {
        Refreshable(refreshing, {
            refreshing = true
            // The read can be instant: the circle stays long enough to be seen (and to know to go away).
            scope.launch { local.refresh(); delay(400); refreshing = false }
        }) {
        HeadedList({ header(); PlayButtons(shown) }) {
            if (songs != null && list.isEmpty()) item { Text(stringResource(R.string.device_empty), style = Rl.type.body, color = Rl.colors.inkMuted, modifier = Modifier.padding(Space.md)) }
            items(shown, key = { it.id }, contentType = { "song" }) { s ->
                SongRow(
                    s, onClick = { if (sel.active) sel.toggle(s.id) else AppGraph.player.play(shown, shown.indexOf(s)) },
                    playing = s.id == playing.song?.id, onLongClick = { sel.toggle(s.id) }, selected = sel.state(s.id),
                )
            }
            item { Spacer(Modifier.height(Space.lg)) }
        }
        }
        }
        com.relentless.music.ui.components.SelectionBar(sel, shown)
    }
}

/** One downloaded playlist, album or artist, its songs only from what's saved. */
@Composable
fun DownloadedGroupScreen(key: String, nav: Nav) {
    val all by AppGraph.downloads.all.collectAsState()
    val done = all.values.filter { it.done }.map { it.song }
    val g = groups(key.substringBefore(':'), done, all).firstOrNull { it.key == key }
    Column(Modifier.fillMaxSize()) {
        TopBar(g?.title.orEmpty(), nav.back)
        if (g == null) return
        // A saved playlist or album lists every song, the ones that didn't download too (tap one to try again).
        val source = g.key.takeIf { it.startsWith("playlist:") || it.startsWith("album:") }?.substringAfter(':')
        SongList(g.entries.ifEmpty { g.songs.mapNotNull { all[it.id] } }, g.songs, source) {
        Column(Modifier.fillMaxWidth().padding(Space.md), horizontalAlignment = Alignment.CenterHorizontally) {
            Artwork(g.cover, 160.dp, shape = if (g.round) CircleShape else RoundedCornerShape(Radius.md), px = 544)
            Spacer(Modifier.height(Space.sm))
            Text(g.title, style = Rl.type.headline, color = Rl.colors.ink)
            Text(groupCount(g), style = Rl.type.bodySm, color = Rl.colors.inkMuted)
        }
        PlayButtons(g.songs, source, centered = true)
        if (source != null && g.entries.any { it.active }) {
            SecondaryButton(
                stringResource(R.string.cancel_download),
                {
                    AppGraph.downloads.cancel(source)
                    if (g.songs.isEmpty()) nav.back() // nothing saved: the page goes with it
                },
                Modifier.padding(horizontal = Space.md, vertical = Space.xs), icon = R.drawable.ic_close,
            )
        }
        }
    }
}

/**
 * Play and shuffle. Under a group's cover ([centered]) a big play button sits in the middle with shuffle and queue
 * balancing it; over a plain list they're a slim row, at the end, above the rows' own marks.
 */
@Composable
private fun PlayButtons(songs: List<Song>, source: String? = null, centered: Boolean = false) {
    if (songs.isEmpty()) return
    val c = Rl.colors
    val ctx = LocalContext.current
    fun play(list: List<Song>) { AppGraph.player.play(list); source?.let(AppGraph.played::played) }
    val shuffle = @Composable { RoundButton(R.drawable.ic_shuffle, R.string.shuffle, 48.dp, c.surfaceAlt, c.ink) { play(songs.shuffled()) } }
    val main = @Composable { size: Dp -> RoundButton(R.drawable.ic_play, R.string.play, size, c.green, c.onGreen) { play(songs) } }
    if (centered) Row(
        Modifier.fillMaxWidth().padding(vertical = Space.xs),
        horizontalArrangement = Arrangement.spacedBy(Space.lg, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        shuffle()
        main(68.dp)
        RoundButton(R.drawable.ic_queue_add, R.string.add_to_queue, 48.dp, c.surfaceAlt, c.ink) {
            // With nothing playing, queueing is just playing.
            if (AppGraph.player.state.value.song == null) play(songs)
            else { songs.forEach(AppGraph.player::addToQueue); SongMenu.notice(ctx.getString(R.string.added_to_queue)) }
        }
    } else Row(
        Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.xxs),
        horizontalArrangement = Arrangement.spacedBy(Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Both lists that use this row are newest first.
        Text(stringResource(R.string.recently_added), style = Rl.type.label, color = c.inkMuted, modifier = Modifier.weight(1f))
        shuffle()
        main(48.dp)
    }
}

@Composable
private fun RoundButton(icon: Int, label: Int, size: Dp, fill: Color, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size(size).clip(CircleShape).background(fill).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), stringResource(label), tint = tint, modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
private fun SongList(entries: List<DownloadEntry>, done: List<Song>, source: String? = null, header: @Composable () -> Unit) {
    val playing by AppGraph.player.state.collectAsState()
    val ctx = LocalContext.current
    // Removing is done by picking songs (long-press), not a button on every row.
    val sel = com.relentless.music.ui.components.rememberSelection()
    Column(Modifier.fillMaxSize()) {
        HeadedList(header, Modifier.weight(1f)) {
            items(entries, key = { it.song.id }, contentType = { "song" }) { e ->
                SongRow(
                    e.song,
                    onClick = {
                        when {
                            sel.active -> sel.toggle(e.song.id)
                            e.done -> { AppGraph.player.play(done, done.indexOf(e.song).coerceAtLeast(0)); source?.let(AppGraph.played::played) }
                            e.failed -> AppGraph.downloads.retry(e.song)
                        }
                    },
                    download = e,
                    playing = e.song.id == playing.song?.id,
                    onLongClick = { sel.toggle(e.song.id) },
                    selected = sel.state(e.song.id),
                )
            }
            item { Spacer(Modifier.height(Space.lg)) }
        }
        com.relentless.music.ui.components.SelectionBar(
            sel, entries.map { it.song },
            listOf(com.relentless.music.ui.components.SelectionAction(R.drawable.ic_delete, R.string.sel_remove_download) { picked ->
                picked.forEach { AppGraph.downloads.remove(it.id) }
                com.relentless.music.ui.components.SongMenu.notice(ctx.getString(R.string.removed_downloads))
            }),
        )
    }
}

@Composable
internal fun GroupRow(g: DownloadGroup, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.dp).clickable(onClick = onClick).padding(horizontal = Space.md, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(g.cover, 56.dp, shape = if (g.round) CircleShape else RoundedCornerShape(Radius.sm))
        Spacer(Modifier.width(Space.sm))
        Column(Modifier.weight(1f)) {
            Text(g.title, style = Rl.type.titleSm, color = Rl.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(g.subtitle, groupCount(g)).filter { it.isNotBlank() }.joinToString(" · "),
                style = Rl.type.bodySm, color = Rl.colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (g.key.startsWith("playlist:") || g.key.startsWith("album:")) {
            com.relentless.music.ui.components.CollectionMark(g.key.substringAfter(':'), Modifier.padding(end = Space.xs))
        }
        Icon(painterResource(R.drawable.ic_chevron), null, tint = Rl.colors.inkMuted)
    }
}

/** "12 songs", and how many didn't download when some failed. */
@Composable
private fun groupCount(g: DownloadGroup): String {
    val songs = pluralStringResource(R.plurals.songs_count, g.songs.size, g.songs.size)
    return if (g.failed == 0) songs else "$songs · ${pluralStringResource(R.plurals.not_downloaded, g.failed, g.failed)}"
}

/** Shown over downloads while there's no connection. */
@Composable
fun OfflineBanner(text: Int = R.string.offline_page) {
    val c = Rl.colors
    Row(
        Modifier.padding(horizontal = Space.md, vertical = Space.xs).fillMaxWidth().background(c.sunSoft, RoundedCornerShape(Radius.ctl)).padding(Space.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(R.drawable.ic_offline), null, tint = c.sunText, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Space.xs))
        Text(stringResource(text), style = Rl.type.bodySm, color = c.sunText)
    }
}
