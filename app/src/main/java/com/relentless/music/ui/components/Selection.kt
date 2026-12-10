package com.relentless.music.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.model.Song
import com.relentless.music.ui.theme.Radius
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space

/** Songs picked in a list: a long-press starts it, taps then add or drop songs, and it ends when none are left. */
@Stable
class Selection {
    val ids = mutableStateListOf<String>()
    val active get() = ids.isNotEmpty()
    operator fun contains(id: String) = id in ids
    fun toggle(id: String) { if (!ids.remove(id)) ids += id }
    fun clear() = ids.clear()
    /** What a row shows: null outside selection, else whether it's picked. */
    fun state(id: String): Boolean? = if (active) id in ids else null
}

@Composable
fun rememberSelection(key: Any? = Unit) = remember(key) { Selection() }

/** One extra action for a screen (removing from its playlist, or from downloads). */
class SelectionAction(val icon: Int, val label: Int, val run: (List<Song>) -> Unit)

/**
 * The bar shown while songs are picked: how many, select all, then what to do with them.
 * [songs] is the whole list on screen, in its order (the picked ones are played and queued in that order).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionBar(sel: Selection, songs: List<Song>, extra: List<SelectionAction> = emptyList(), onMore: (Song) -> Unit = { SongMenu.open(it) }) {
    if (!sel.active) return
    val c = Rl.colors
    val ctx = LocalContext.current
    val account by AppGraph.accounts.state.collectAsState()
    val downloads by AppGraph.downloads.all.collectAsState()
    var picking by remember { mutableStateOf(false) }
    BackHandler { sel.clear() }
    val picked = songs.filter { it.id in sel }
    val online = picked.filter { !it.isLocal }
    fun done(note: Int? = null) { note?.let { SongMenu.notice(ctx.getString(it)) }; sel.clear() }

    Column(Modifier.fillMaxWidth().background(c.surfaceAlt, RoundedCornerShape(topStart = Radius.md, topEnd = Radius.md))) {
        Row(Modifier.fillMaxWidth().padding(start = Space.xxs, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = sel::clear) { Icon(painterResource(R.drawable.ic_close), stringResource(R.string.clear_selection), tint = c.ink) }
            Text(stringResource(R.string.selected_count, picked.size), style = Rl.type.titleSm, color = c.ink, modifier = Modifier.weight(1f))
            if (picked.size < songs.size) TextButton(onClick = { sel.ids.clear(); sel.ids += songs.map { it.id } }) {
                Text(stringResource(R.string.select_all), style = Rl.type.label, color = c.greenDeep)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.xs, vertical = Space.xxs), horizontalArrangement = Arrangement.SpaceEvenly) {
            // Offline, only the saved songs go in the queue; if none are, that's said.
            val playable = picked.filter(AppGraph.player::canPlay)
            BarAction(R.drawable.ic_queue_next, R.string.sel_play_next) {
                if (playable.isEmpty()) { AppGraph.player.tellOffline(); sel.clear() } else { playable.asReversed().forEach(AppGraph.player::playNext); done(R.string.playing_next) }
            }
            BarAction(R.drawable.ic_queue_add, R.string.sel_queue) {
                if (playable.isEmpty()) { AppGraph.player.tellOffline(); sel.clear() } else { playable.forEach(AppGraph.player::addToQueue); done(R.string.added_to_queue) }
            }
            if (online.any { downloads[it.id]?.let { d -> d.failed } ?: true }) {
                BarAction(R.drawable.ic_download, R.string.sel_download) { online.forEach(AppGraph.downloads::download); done() }
            }
            if (account.signedIn && online.isNotEmpty()) BarAction(R.drawable.ic_add, R.string.sel_playlist) { picking = true }
            extra.forEach { a -> BarAction(a.icon, a.label) { a.run(picked); sel.clear() } }
            if (picked.size == 1) BarAction(R.drawable.ic_more, R.string.sel_more) { onMore(picked[0]); sel.clear() }
        }
        Spacer(Modifier.height(Space.xxs))
    }

    if (picking) ModalBottomSheet(onDismissRequest = { picking = false }, containerColor = c.bg) {
        Column(Modifier.navigationBarsPadding().padding(bottom = Space.md)) {
            Text(
                stringResource(R.string.selected_count, online.size), style = Rl.type.bodySm, color = c.inkMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = Space.md),
            )
            HorizontalDivider(Modifier.padding(vertical = Space.xs), color = c.borderSubtle)
            PlaylistPicker(online.map { it.id }) { picking = false; sel.clear() }
        }
    }
}

@Composable
internal fun BarAction(icon: Int, label: Int, onClick: () -> Unit) {
    Column(
        Modifier.clip(RoundedCornerShape(Radius.sm)).clickable(onClick = onClick).padding(horizontal = Space.xs, vertical = Space.xxs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, tint = Rl.colors.ink, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(2.dp))
        Text(stringResource(label), style = Rl.type.bodySm, color = Rl.colors.ink)
    }
}
