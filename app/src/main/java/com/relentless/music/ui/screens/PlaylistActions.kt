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
