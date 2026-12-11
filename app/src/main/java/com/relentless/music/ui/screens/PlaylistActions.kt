package com.relentless.music.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.library.Playlists
import com.relentless.music.data.model.BrowseItem
import com.relentless.music.data.model.CollectionPage
import com.relentless.music.ui.components.BarAction
import com.relentless.music.ui.components.Selection
import com.relentless.music.ui.components.SongMenu
import com.relentless.music.ui.theme.Radius
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import com.relentless.music.data.model.AlbumItem
import com.relentless.music.data.model.PlaylistItem
import com.relentless.music.data.model.SongItem
import com.relentless.music.ui.components.ActionTile
import com.relentless.music.ui.components.MenuRow
import com.relentless.music.ui.components.SheetHeader
import com.relentless.music.ui.components.TileRow

/** Asks first, as deleting can't be undone, then deletes [ids]. */
@Composable
fun DeletePlaylists(ids: List<String>, onDismiss: () -> Unit, onConfirm: () -> Unit = {}) {
    val c = Rl.colors
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bg,
        title = { Text(pluralStringResource(R.plurals.delete_playlists_title, ids.size, ids.size), style = Rl.type.title, color = c.ink) },
        text = { Text(stringResource(R.string.delete_playlists_body), style = Rl.type.body, color = c.inkMuted) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onConfirm() // at once: by the time YouTube answers, the page may have changed
                // On the app's scope, so leaving the page doesn't stop it.
                AppGraph.scope.launch {
                    val results = ids.map { runCatching { Playlists.delete(it) } }
                    val failed = results.mapNotNull { it.exceptionOrNull() }
                    val app = AppGraph.app
                    SongMenu.notice(
                        if (failed.isEmpty()) app.resources.getQuantityString(R.plurals.playlists_deleted, ids.size, ids.size)
                        else app.getString(R.string.delete_failed, failed.first().message ?: ""),
                    )
                }
            }) { Text(stringResource(R.string.delete), style = Rl.type.label, color = c.red) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.keep), style = Rl.type.label, color = c.ink) } },
    )
}

/** The bar shown while playlists are picked in the library: select all, then download, play or delete them. */
@Composable
fun PlaylistSelectionBar(sel: Selection, playlists: List<BrowseItem>) {
    if (!sel.active) return
    val c = Rl.colors
    var deleting by remember { mutableStateOf<List<String>?>(null) }
    BackHandler { sel.clear() }
    val picked = playlists.filter { it.id in sel }

    /** Reads each picked playlist, then does [use] with the ones that came. */
    fun withPages(use: (List<CollectionPage>) -> Unit) {
        val ids = picked.map { it.id }
        sel.clear()
        AppGraph.scope.launch {
            val results = ids.map { runCatching { AppGraph.ytm.playlist(it) } }
            results.firstNotNullOfOrNull { it.exceptionOrNull() }?.let { SongMenu.notice(it.message ?: "") }
            use(results.mapNotNull { it.getOrNull() })
        }
    }

    Column(Modifier.fillMaxWidth().background(c.surfaceAlt, RoundedCornerShape(topStart = Radius.md, topEnd = Radius.md))) {
        Row(Modifier.fillMaxWidth().padding(start = Space.xxs, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = sel::clear) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear_selection), tint = c.ink) }
            Text(stringResource(R.string.selected_count, picked.size), style = Rl.type.titleSm, color = c.ink, modifier = Modifier.weight(1f))
            if (picked.size < playlists.size) TextButton(onClick = { sel.ids.clear(); sel.ids += playlists.map { it.id } }) {
                Text(stringResource(R.string.select_all), style = Rl.type.label, color = c.greenDeep)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.xs),
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly,
        ) {
            BarAction(R.drawable.ic_play, R.string.play) {
                withPages { pages ->
                    AppGraph.player.play(pages.flatMap { it.songs }.distinctBy { it.id })
                    pages.forEach { AppGraph.played.played(it.id) }
                }
            }
            BarAction(R.drawable.ic_download, R.string.download) {
                withPages { pages -> pages.forEach { Playlists.download(it.id, false, it) } }
            }
            BarAction(R.drawable.ic_delete, R.string.delete) { deleting = picked.map { it.id } }
        }
    }
    deleting?.let { ids -> DeletePlaylists(ids, onDismiss = { deleting = null }, onConfirm = sel::clear) }
}

/** The playlist or album a long-press opened the menu for. */
object CollectionMenu {
    /** [onSelect] starts picking several; [deletable] offers taking it out of the library. */
    class Target(val item: BrowseItem, val onSelect: (() -> Unit)?, val deletable: Boolean)

    val target = MutableStateFlow<Target?>(null)
    fun open(item: BrowseItem, onSelect: (() -> Unit)? = null, deletable: Boolean = false) { target.value = Target(item, onSelect, deletable) }

    /** What holding [item] does: songs, playlists and albums have a menu; mixes and artists don't. */
    fun hold(item: BrowseItem): (() -> Unit)? = when {
        item is SongItem -> ({ SongMenu.open(item.song) })
        item is AlbumItem || item is PlaylistItem && !item.isMix -> ({ open(item) })
        else -> null
    }
}

/** Play, shuffle, queue, download, and (from the library) pick several or delete: for a playlist or album. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionMenuSheet() {
    val target by CollectionMenu.target.collectAsState()
    var deleting by remember { mutableStateOf<String?>(null) }
    deleting?.let { id -> DeletePlaylists(listOf(id), onDismiss = { deleting = null }) }
    val t = target ?: return
    val c = Rl.colors
    val item = t.item
    val album = item is AlbumItem
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close() { scope.launch { state.hide() }.invokeOnCompletion { CollectionMenu.target.value = null } }

    /** Reads its songs, then does [use]; on the app's scope, as the sheet closes at once. */
    fun withPage(use: (CollectionPage) -> Unit) {
        close()
        AppGraph.scope.launch {
            runCatching { if (album) AppGraph.ytm.album(item.id) else AppGraph.ytm.playlist(item.id) }
                .fold(use) { SongMenu.notice(it.message ?: "") }
        }
    }

    /** Puts its songs after the current one ([next]) or at the end; with nothing playing, just plays them. */
    fun queue(next: Boolean) = withPage { page ->
        val songs = page.songs.filter(AppGraph.player::canPlay)
        when {
            songs.isEmpty() -> AppGraph.player.tellOffline()
            AppGraph.player.state.value.song == null -> AppGraph.player.play(songs)
            else -> {
                if (next) songs.asReversed().forEach(AppGraph.player::playNext) else songs.forEach(AppGraph.player::addToQueue)
                SongMenu.notice(AppGraph.app.getString(if (next) R.string.playing_next else R.string.added_to_queue))
            }
        }
    }

    fun play(shuffled: Boolean) = withPage { page ->
        // Shuffled from what can play, so offline a random unsaved first song doesn't stop it.
        val songs = page.songs.filter(AppGraph.player::canPlay)
        if (songs.isEmpty()) AppGraph.player.tellOffline() else {
            AppGraph.player.play(if (shuffled) songs.shuffled() else songs)
            AppGraph.played.played(item.id)
        }
    }

    ModalBottomSheet(onDismissRequest = { CollectionMenu.target.value = null }, sheetState = state, containerColor = c.bg) {
        Column(Modifier.navigationBarsPadding().padding(bottom = Space.md).verticalScroll(rememberScrollState())) {
            SheetHeader(item.thumbnail, item.title, item.subtitle)
            TileRow {
                ActionTile(R.drawable.ic_play, R.string.play) { play(shuffled = false) }
                ActionTile(R.drawable.ic_shuffle, R.string.shuffle) { play(shuffled = true) }
                ActionTile(R.drawable.ic_download, R.string.download) { withPage { Playlists.download(item.id, album, it) } }
            }
            MenuRow(R.drawable.ic_queue_next, R.string.play_next) { queue(next = true) }
            MenuRow(R.drawable.ic_queue_add, R.string.add_to_queue) { queue(next = false) }
            t.onSelect?.let { select -> MenuRow(R.drawable.ic_check_circle, R.string.select_several) { close(); select() } }
            if (t.deletable) MenuRow(R.drawable.ic_delete, R.string.delete_playlist, tint = c.red) { close(); deleting = item.id }
        }
    }
}
