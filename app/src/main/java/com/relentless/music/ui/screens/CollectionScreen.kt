package com.relentless.music.ui.screens

import androidx.compose.foundation.layout.width

import androidx.compose.ui.draw.clip

import androidx.compose.foundation.border

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.material3.Icon
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.model.ArtistPage
import com.relentless.music.data.model.CollectionPage
import com.relentless.music.data.model.Song
import com.relentless.music.ui.Nav
import com.relentless.music.ui.components.Artwork
import com.relentless.music.ui.components.FailedState
import com.relentless.music.ui.components.Load
import com.relentless.music.ui.components.PrimaryButton
import com.relentless.music.ui.components.Refreshable
import com.relentless.music.ui.components.SecondaryButton
import com.relentless.music.ui.components.ShelfView
import com.relentless.music.ui.components.SkeletonBlock
import com.relentless.music.ui.components.SkeletonGroup
import com.relentless.music.ui.components.SongRow
import com.relentless.music.ui.components.SongRowSkeleton
import com.relentless.music.ui.components.TopBar
import com.relentless.music.ui.theme.Radius
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space

/** An album or a playlist: cover, title, Play and Download all, then its songs. */
@Composable
fun CollectionScreen(id: String, album: Boolean, nav: Nav) {
    val load = com.relentless.music.ui.components.rememberLoad("${if (album) "album" else "playlist"}:$id", com.relentless.music.data.library.Playlists.version(id)) {
        if (album) AppGraph.ytm.album(id) else AppGraph.ytm.playlist(id)
    }
    Column(Modifier.fillMaxSize()) {
        val shown = (load.state as? Load.Ready<CollectionPage>)?.value
        var deleting by remember { mutableStateOf(false) }
        TopBar(shown?.title ?: "", nav.back) {
            // Liked music can't be deleted.
            if (!album && shown?.owned == true && shown.id != "LM") androidx.compose.material3.IconButton(onClick = { deleting = true }) {
                Icon(painterResource(R.drawable.ic_delete), stringResource(R.string.delete_playlist), tint = Rl.colors.ink)
            }
        }
        if (deleting) DeletePlaylists(listOf(id), onDismiss = { deleting = false }, onConfirm = nav.back)
        when (val s = load.state) {
            Load.Loading -> PageSkeleton()
            is Load.Failed -> FailedState(s, load::reload)
            is Load.Ready<CollectionPage> -> {
                val page = s.value
                val saveAll = {
                    com.relentless.music.data.library.Playlists.download(if (album) id else page.id, album, page)
                }
                val edit = if (!album && page.owned) PlaylistEdit(page, onChanged = load::replace, reload = load::reload) else null
                val source = if (album) id else page.id
                // Saved or removed: shown at once, put back if YouTube says no.
                val library = page.libraryId?.takeIf { AppGraph.accounts.current.signedIn }?.let { libraryId ->
                    @Composable {
                        SecondaryButton(
                            stringResource(if (page.inLibrary) R.string.in_library else R.string.add_to_library),
                            {
                                val save = !page.inLibrary
                                load.replace(page.copy(inLibrary = save))
                                AppGraph.scope.launch {
                                    runCatching { com.relentless.music.data.library.Playlists.setInLibrary(libraryId, save) }.onFailure {
                                        load.replace(page)
                                        com.relentless.music.ui.components.SongMenu.notice(AppGraph.app.getString(R.string.edit_failed, it.message ?: ""))
                                    }
                                }
                            },
                            icon = if (page.inLibrary) R.drawable.ic_check else R.drawable.ic_add,
                        )
                    }
                }
                Refreshable(load.refreshing, load::refresh) { SongList(page.songs, after = { if (!album) suggestions(page) }, playlist = edit, source = source) {
                    PageHeader(page.thumbnail, page.title, source, saveAll, page.subtitle.let { sub ->
                        // Playlists already say how many songs they have; albums don't.
                        if (Regex("\\b${page.songs.size}\\b").containsMatchIn(sub)) sub
                        else listOf(sub, pluralStringResource(R.plurals.songs_count, page.songs.size, page.songs.size)).filter { it.isNotBlank() }.joinToString(" • ")
                    }, page.songs, round = false, library = library)
                } }
            }
        }
    }
}

@Composable
fun ArtistScreen(id: String, nav: Nav) {
    val load = com.relentless.music.ui.components.rememberLoad("artist:$id") { AppGraph.ytm.artist(id) }
    val downloads by AppGraph.downloads.all.collectAsState()
    Column(Modifier.fillMaxSize()) {
        TopBar((load.state as? Load.Ready<ArtistPage>)?.value?.name ?: "", nav.back)
        when (val s = load.state) {
            Load.Loading -> PageSkeleton()
            is Load.Failed -> FailedState(s, load::reload)
            is Load.Ready<ArtistPage> -> {
                val page = s.value
                Refreshable(load.refreshing, load::refresh) {
                    SongList(page.songs, after = {
                        items(page.shelves, key = { it.title }) { ShelfView(it, nav::item, downloads) }
                    }) { PageHeader(page.thumbnail, page.name, "", { page.songs.forEach(AppGraph.downloads::download) }, "", page.songs, round = true) }
                }
            }
        }
    }
}

@Composable
private fun PageHeader(
    cover: String?, title: String, savedId: String, downloadAll: () -> Unit, sub: String, songs: List<Song>, round: Boolean,
    library: (@Composable () -> Unit)? = null,
) {
    Column(Modifier.fillMaxWidth().padding(Space.md), horizontalAlignment = Alignment.CenterHorizontally) {
        Artwork(cover, 200.dp, shape = if (round) CircleShape else RoundedCornerShape(Radius.md), px = 544)
        Spacer(Modifier.height(Space.md))
        Text(title, style = Rl.type.headline, color = Rl.colors.ink, textAlign = TextAlign.Center)
        if (sub.isNotBlank()) {
            Spacer(Modifier.height(Space.xxs))
            Text(sub, style = Rl.type.bodySm, color = Rl.colors.inkMuted, textAlign = TextAlign.Center)
        }
        if (songs.isNotEmpty()) {
            Spacer(Modifier.height(Space.md))
            val saved = com.relentless.music.ui.components.savedCollection(savedId)
            AppGraph.downloads.all.collectAsState().value
            val progress = saved?.let { AppGraph.downloads.progressOf(songs.map { s -> s.id }) }
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), verticalAlignment = Alignment.CenterVertically) {
                PrimaryButton(stringResource(R.string.play), { AppGraph.player.play(songs); if (savedId.isNotBlank()) AppGraph.played.played(savedId) })
                // Once downloading, the button follows it: songs done so far with a ring, then Downloaded.
                val total = songs.count { !it.isLocal }
                when {
                    progress == null -> SecondaryButton(stringResource(R.string.download_all), downloadAll, icon = R.drawable.ic_download)
                    // Finished even if a song failed: it's listed in Downloads, to retry from there.
                    progress.done + progress.failed >= total -> SecondaryButton(stringResource(R.string.downloaded), downloadAll, icon = R.drawable.ic_check)
                    // Nothing on its way but songs missing (cancelled, or added since): the rest can be fetched.
                    progress.finished -> SecondaryButton(stringResource(R.string.download_all), downloadAll, icon = R.drawable.ic_download)
                    else -> Row(
                        Modifier.clip(CircleShape).border(1.dp, Rl.colors.borderStrong, CircleShape).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        com.relentless.music.ui.components.CollectionMark(savedId)
                        Spacer(Modifier.width(Space.xs))
                        Text(stringResource(R.string.downloading_of, progress.done, total), style = Rl.type.label, color = Rl.colors.ink)
                    }
                }
            }
            if (progress != null && !progress.finished) {
                Spacer(Modifier.height(Space.xs))
                SecondaryButton(stringResource(R.string.cancel_download), { AppGraph.downloads.cancel(savedId) }, icon = R.drawable.ic_close)
            }
            if (library != null) {
                Spacer(Modifier.height(Space.xs))
                library()
            }
        }
    }
}

/**
 * The channel's own playlist, which can be reordered and have songs taken out. [onChanged] shows a change at once (and
 * keeps it if the page is opened again); [reload] fetches the playlist afresh when YouTube refused a change.
 */
private class PlaylistEdit(val page: CollectionPage, val onChanged: (CollectionPage) -> Unit, val reload: () -> Unit)

/** Playlists waiting to be read again after an edit (one wait each, so quick drags read it once). */
private val resaving = HashMap<String, kotlinx.coroutines.Job>()

/** Reads the edited playlist again, so the copy kept for offline shows the change too. */
private fun resave(id: String) {
    resaving.remove(id)?.cancel()
    resaving[id] = AppGraph.scope.launch {
        kotlinx.coroutines.delay(1_500)
        runCatching { AppGraph.playlistEdits.withLock { AppGraph.ytm.playlist(id) } }
    }
}

/**
 * Sends one playlist change to YouTube Music. It runs on the app's scope, after any change sent before it, so it is
 * saved even when the page is left right away.
 */
private fun saveEdit(p: PlaylistEdit, done: Int? = null, send: suspend () -> Unit, onSaved: () -> Unit = {}) {
    val ctx = AppGraph.app // the page may be gone by the time YouTube answers
    AppGraph.scope.launch {
        AppGraph.playlistEdits.withLock { runCatching { send() } }
            .onSuccess {
                onSaved(); done?.let { com.relentless.music.ui.components.SongMenu.notice(ctx.getString(it)) }
                resave(p.page.id)
            }
            .onFailure {
                com.relentless.music.ui.components.SongMenu.notice(ctx.getString(R.string.edit_failed, it.message ?: ""))
                p.reload()
            }
    }
}

/**
 * The page's songs. A long-press starts picking songs (the bar at the bottom acts on them). On the channel's own
 * playlist each row has a handle at its end: drag it to move the song, and YouTube Music is told where it went.
 */
@Composable
private fun SongList(
    songs: List<Song>,
    after: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {},
    playlist: PlaylistEdit? = null,
    /** The playlist or album these songs are from: playing one puts it first in lists. */
    source: String? = null,
    header: @Composable () -> Unit,
) {
    val c = Rl.colors
    val downloads by AppGraph.downloads.all.collectAsState()
    val playing by AppGraph.player.state.collectAsState()
    val sel = com.relentless.music.ui.components.rememberSelection(songs)
    // One list for the page's life, brought in step when the page changes: the drag handlers keep hold of it.
    val order = remember { songs.toMutableStateList() }
    val edit by androidx.compose.runtime.rememberUpdatedState(playlist)
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    var dragId by remember { mutableStateOf<String?>(null) }
    var dragDy by remember { mutableFloatStateOf(0f) }
    var from by remember { mutableIntStateOf(-1) }

    androidx.compose.runtime.LaunchedEffect(songs) {
        if (dragId == null && order.toList() != songs) { order.clear(); order.addAll(songs) }
    }

    fun indexOf(id: String?) = order.indexOfFirst { it.id == id }

    /** Takes songs out of the playlist: gone from the page at once, then saved. */
    fun removeSongs(picked: List<Song>) {
        val p = edit ?: return
        val pairs = picked.mapNotNull { s -> p.page.setIds[s.id]?.let { s.id to it } }
        if (pairs.isEmpty()) return
        val gone = pairs.map { it.first }.toSet()
        p.onChanged(p.page.copy(songs = p.page.songs.filter { it.id !in gone }, setIds = p.page.setIds - gone))
        saveEdit(p, R.string.removed_from_playlist, send = { AppGraph.ytm.removeFromPlaylist(p.page.id, pairs) }) {
            AppGraph.saved.removeSongs(p.page.id, gone)
        }
    }

    fun play(i: Int) {
        AppGraph.player.play(order.toList(), i)
        source?.let(AppGraph.played::played)
        // Playing the channel's own playlist: the player's menu can take the song playing out of it.
        if (edit != null) AppGraph.player.removeFromSource = { song ->
            if (edit?.page?.setIds?.containsKey(song.id) == true) ({ removeSongs(listOf(song)) }) else null
        }
    }

    // Moves the dragged song past the row under its middle, and scrolls when it nears an edge.
    fun follow() {
        val info = listState.layoutInfo
        val cur = info.visibleItemsInfo.firstOrNull { it.key == dragId } ?: return
        val mid = cur.offset + dragDy + cur.size / 2f
        val edge = with(density) { 72.dp.toPx() }
        val step = when {
            mid > info.viewportEndOffset - edge -> 18f
            mid < info.viewportStartOffset + edge -> -18f
            else -> 0f
        }
        if (step != 0f) scope.launch { dragDy += listState.scrollBy(step) }
        val target = info.visibleItemsInfo.firstOrNull { it.key != dragId && indexOf(it.key as? String) >= 0 && mid > it.offset && mid < it.offset + it.size }
            ?: return
        order.add(indexOf(target.key as String), order.removeAt(indexOf(dragId)))
        dragDy += cur.offset - target.offset
    }

    fun drop() {
        val id = dragId ?: return
        dragId = null; dragDy = 0f
        val p = edit ?: return
        val to = indexOf(id)
        if (to < 0 || to == from) return
        val setId = p.page.setIds[id] ?: return
        val before = order.getOrNull(to + 1)?.let { p.page.setIds[it.id] }
        // The new order is kept right away (leaving and coming back shows it), then saved in the background.
        p.onChanged(p.page.copy(songs = order.toList()))
        saveEdit(p, send = { AppGraph.ytm.moveInPlaylist(p.page.id, setId, before) })
    }

    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), state = listState) {
            item(key = "header") { header() }
            itemsIndexed(order, key = { i, s -> if (playlist != null) s.id else "$i:${s.id}" }) { i, song ->
                val dragging = song.id == dragId
                SongRow(
                    song,
                    onClick = { if (sel.active) sel.toggle(song.id) else play(i) },
                    modifier = if (dragging) Modifier.zIndex(1f).graphicsLayer { translationY = dragDy; shadowElevation = 12f }.background(c.bg)
                    else Modifier.animateItem(),
                    download = downloads[song.id],
                    playing = song.id == playing.song?.id,
                    onLongClick = { sel.toggle(song.id) },
                    selected = sel.state(song.id),
                ) {
                    if (playlist != null && !sel.active && playlist.page.setIds[song.id] != null) {
                        Icon(
                            painterResource(R.drawable.ic_drag_handle), stringResource(R.string.reorder), tint = c.inkMuted,
                            modifier = Modifier.padding(start = Space.xs).size(28.dp).pointerInput(song.id) {
                                detectDragGestures(
                                    onDragStart = { dragId = song.id; dragDy = 0f; from = indexOf(song.id) },
                                    onDragEnd = { drop() },
                                    onDragCancel = { drop() },
                                ) { change, amount -> change.consume(); dragDy += amount.y; follow() }
                            },
                        )
                    }
                }
            }
            after()
            item { Spacer(Modifier.height(Space.lg)) }
        }
        val remove = playlist?.let {
            com.relentless.music.ui.components.SelectionAction(R.drawable.ic_delete, R.string.sel_remove_playlist) { picked -> removeSongs(picked) }
        }
        com.relentless.music.ui.components.SelectionBar(sel, order, listOfNotNull(remove)) { song ->
            // From the channel's own playlist, the song's menu can also take it out.
            val inPlaylist = playlist?.page?.setIds?.containsKey(song.id) == true
            com.relentless.music.ui.components.SongMenu.open(song, if (inPlaylist) ({ removeSongs(listOf(song)) }) else null)
        }
    }
}

@Composable
private fun PageSkeleton() = SkeletonGroup {
    Column(Modifier.fillMaxWidth().padding(Space.md), horizontalAlignment = Alignment.CenterHorizontally) {
        SkeletonBlock(Modifier.padding(bottom = Space.md).height(200.dp).fillMaxWidth(0.55f), Radius.md)
        SkeletonBlock(Modifier.height(26.dp).fillMaxWidth(0.5f))
    }
    repeat(6) { SongRowSkeleton() }
}

/**
 * Songs like the playlist's (its YouTube radio, minus what's in it). On the channel's own playlist each has Add; on
 * someone else's, tapping one plays it.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.suggestions(page: CollectionPage) {
    item(key = "suggestions") { Suggestions(page) }
}

@Composable
private fun Suggestions(page: CollectionPage) {
    val have = remember(page.id) { page.songs.map { it.id }.toSet() }
    val load = com.relentless.music.ui.components.rememberLoad("suggest:${page.id}") { AppGraph.ytm.playlistSuggestions(page.id, have).take(15) }
    val added = remember(page.id) { androidx.compose.runtime.mutableStateListOf<String>() }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val list = (load.state as? Load.Ready<List<Song>>)?.value.orEmpty()
    if (list.isEmpty()) return
    Column(Modifier.padding(top = Space.lg)) {
        com.relentless.music.ui.components.SectionHeader(
            stringResource(R.string.suggested_songs), stringResource(R.string.suggested_songs_sub),
            Modifier.padding(horizontal = Space.md, vertical = Space.xs),
        )
        list.forEachIndexed { i, song ->
            SongRow(song, { AppGraph.player.playRadio(song) }) {
                if (page.owned) {
                    val done = song.id in added
                    SecondaryButton(stringResource(if (done) R.string.added else R.string.add), {
                        if (!done) AppGraph.scope.launch {
                            runCatching { com.relentless.music.data.library.Playlists.add(page.id, listOf(song.id)) }
                                .onSuccess { added += song.id }
                                .onFailure { com.relentless.music.ui.components.SongMenu.notice(ctx.getString(R.string.add_failed, it.message ?: "")) }
                        }
                    }, icon = if (done) R.drawable.ic_check else R.drawable.ic_add)
                }
            }
        }
    }
}
