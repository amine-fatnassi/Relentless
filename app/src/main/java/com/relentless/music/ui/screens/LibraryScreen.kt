package com.relentless.music.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import com.relentless.music.data.library.byLastPlayed
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.model.BrowseItem
import com.relentless.music.data.model.PlaylistItem
import com.relentless.music.data.library.Playlists
import com.relentless.music.ui.components.rememberSelection
import com.relentless.music.data.model.Song
import com.relentless.music.ui.Nav
import com.relentless.music.ui.Route
import com.relentless.music.ui.components.Artwork
import com.relentless.music.ui.components.Chip
import com.relentless.music.ui.components.EmptyState
import com.relentless.music.ui.components.FailedState
import com.relentless.music.ui.components.ItemRow
import com.relentless.music.ui.components.Load
import com.relentless.music.ui.components.SecondaryButton
import com.relentless.music.ui.components.SkeletonGroup
import com.relentless.music.ui.components.SongRow
import com.relentless.music.ui.components.SongRowSkeleton
import com.relentless.music.ui.components.rememberLoad
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space

private val sections = listOf(R.string.library_playlists, R.string.library_liked, R.string.library_albums, R.string.library_artists)

/** The signed-in channel's library: playlists (shown first), liked songs, albums and artists, with the channel at the top. */
@Composable
fun LibraryScreen(nav: Nav) {
    val account by AppGraph.accounts.state.collectAsState()
    // Offline the library is what's downloaded, which needs no account.
    val online by AppGraph.network.online.collectAsState()
    if (!account.signedIn && online) {
        EmptyState(
            R.drawable.ic_library, stringResource(R.string.library_empty_title), stringResource(R.string.library_empty_body),
            action = stringResource(R.string.sign_in), onAction = { nav.open(Route.Login) },
        )
        return
    }
    var section by rememberSaveable { mutableIntStateOf(0) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Column(Modifier.fillMaxSize()) {
        // The channel in use, with switching and signing out.
        Row(Modifier.fillMaxWidth().padding(start = Space.md, end = Space.xs, top = Space.lg, bottom = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Artwork(account.avatar.ifBlank { null }, 48.dp, shape = CircleShape)
            Spacer(Modifier.width(Space.sm))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.library_title), style = Rl.type.headline, color = Rl.colors.ink)
                if (account.name.isNotBlank()) Text(account.name, style = Rl.type.bodySm, color = Rl.colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (account.signedIn) IconButton(onClick = { signOutEverywhere(ctx) }) {
                Icon(painterResource(R.drawable.ic_logout), stringResource(R.string.sign_out), tint = Rl.colors.inkMuted)
            }
        }
        if (account.signedIn) SecondaryButton(stringResource(R.string.switch_channel), { nav.open(Route.Channels) }, Modifier.padding(horizontal = Space.md), icon = R.drawable.ic_swap)
        LazyRow(contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            items(sections.size) { i -> Chip(stringResource(sections[i]), i == section) { section = i } }
        }
        val key = "${account.cookie.hashCode()}:${account.dataSyncId}:${account.authUser}"
        when {
            section == 1 -> LikedSongs(key)
            online -> LibraryList(key, section, nav)
            else -> DownloadedList(section, nav)
        }
    }
}

/** The downloaded playlists, albums or artists, shown in place of YouTube's lists while offline. */
@Composable
private fun DownloadedList(section: Int, nav: Nav) {
    val all by AppGraph.downloads.all.collectAsState()
    val saved by AppGraph.saved.all.collectAsState()
    val played by AppGraph.played.at.collectAsState()
    val list = remember(all, saved, played, section) {
        val kind = when (section) { 0 -> "playlist"; 2 -> "album"; else -> "artist" }
        groups(kind, all.values.filter { it.done }.map { it.song }, all, played)
    }
    if (list.isEmpty()) EmptyState(R.drawable.ic_download, stringResource(R.string.downloads_empty_title), stringResource(R.string.downloads_empty_body))
    else LazyColumn(Modifier.fillMaxSize()) {
        items(list, key = { it.key }, contentType = { "group" }) { g -> GroupRow(g) { nav.open(Route.Downloaded(g.key)) } }
    }
}

@Composable
private fun LikedSongs(key: String) {
    val load = rememberLoad("liked:$key", Playlists.version("LM")) { AppGraph.ytm.likedSongs() }
    val downloads by AppGraph.downloads.all.collectAsState()
    val playing by AppGraph.player.state.collectAsState()
    when (val s = load.state) {
        Load.Loading -> SkeletonGroup { Column { repeat(8) { SongRowSkeleton() } } }
        is Load.Failed -> FailedState(s, load::reload)
        is Load.Ready<List<Song>> -> if (s.value.isEmpty()) Nothing() else LazyColumn(Modifier.fillMaxSize()) {
            itemsIndexed(s.value, key = { _, it -> it.id }) { i, song ->
                SongRow(song, { AppGraph.player.play(s.value, i) }, download = downloads[song.id], playing = song.id == playing.song?.id)
            }
        }
    }
}

@Composable
private fun LibraryList(key: String, section: Int, nav: Nav) {
    val load = rememberLoad("library:$section:$key", if (section == 0) Playlists.listVersion else 0) {
        when (section) {
            0 -> AppGraph.ytm.libraryPlaylists()
            2 -> AppGraph.ytm.libraryAlbums()
            else -> AppGraph.ytm.libraryArtists()
        }
    }
    val played by AppGraph.played.at.collectAsState()
    when (val s = load.state) {
        Load.Loading -> SkeletonGroup { Column { repeat(8) { SongRowSkeleton() } } }
        is Load.Failed -> FailedState(s, load::reload)
        is Load.Ready<List<BrowseItem>> -> {
            // Playlists and albums played from last come first; artists keep YouTube's order.
            val deleted = Playlists.deleted.toList()
            val list = remember(s.value, played, section, deleted) {
                val left = s.value.filter { it.id.removePrefix("VL") !in deleted }
                if (section == 0 || section == 2) left.byLastPlayed(played) { it.id } else left
            }
            // A long-press picks playlists. Liked music and saved episodes are YouTube's own: not picked.
            val sel = rememberSelection(section)
            fun pickable(item: BrowseItem) = section == 0 && item is PlaylistItem && !item.isMix && item.id.removePrefix("VL") !in setOf("LM", "SE")
            if (list.isEmpty()) Nothing() else Column(Modifier.fillMaxSize()) {
                LazyColumn(Modifier.weight(1f)) {
                    items(list, key = { it.id }, contentType = { "row" }) { item ->
                        ItemRow(
                            item,
                            selected = if (pickable(item)) sel.state(item.id) else null,
                            onLongClick = if (pickable(item)) ({ sel.toggle(item.id) }) else null,
                        ) { if (!sel.active) nav.item(item) else if (pickable(item)) sel.toggle(item.id) }
                    }
                }
                PlaylistSelectionBar(sel, list.filter(::pickable))
            }
        }
    }
}

@Composable
private fun Nothing() = EmptyState(R.drawable.ic_library, stringResource(R.string.library_nothing), "")
