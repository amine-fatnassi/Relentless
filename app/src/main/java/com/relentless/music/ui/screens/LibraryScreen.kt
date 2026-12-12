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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.foundation.layout.Box
import com.relentless.music.ui.components.NewPlaylistDialog
import com.relentless.music.ui.components.PrimaryButton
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
import com.relentless.music.ui.components.Refreshable
import com.relentless.music.data.local.matching
import com.relentless.music.ui.components.Load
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
    var query by rememberSaveable { mutableStateOf("") }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val header = @Composable {
        // The channel in use, with switching and signing out.
        Row(Modifier.fillMaxWidth().padding(start = Space.md, end = Space.xs, top = Space.lg, bottom = Space.xs), verticalAlignment = Alignment.CenterVertically) {
            Artwork(account.avatar.ifBlank { null }, 48.dp, shape = CircleShape)
            Spacer(Modifier.width(Space.sm))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.library_title), style = Rl.type.headline, color = Rl.colors.ink)
                if (account.name.isNotBlank()) Text(account.name, style = Rl.type.bodySm, color = Rl.colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (account.signedIn) IconButton(onClick = { nav.open(Route.Channels) }) {
                Icon(painterResource(R.drawable.ic_swap), stringResource(R.string.switch_channel), tint = Rl.colors.inkMuted)
            }
            if (account.signedIn) IconButton(onClick = { signOutEverywhere(ctx) }) {
                Icon(painterResource(R.drawable.ic_logout), stringResource(R.string.sign_out), tint = Rl.colors.inkMuted)
            }
        }
        SearchField(query, { query = it }, onSubmit = {}, modifier = Modifier.padding(horizontal = Space.md, vertical = Space.xs), hint = R.string.library_search_hint)
        LazyRow(contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.xs)) {
            items(sections.size) { i -> Chip(stringResource(sections[i]), i == section) { section = i } }
        }
    }
    val key = "${account.cookie.hashCode()}:${account.dataSyncId}:${account.authUser}"
    // Offline the header scrolls with the list: under the offline notice there's little room otherwise.
    when {
        !online && section != 1 -> DownloadedList(section, query.trim(), nav, header)
        !online -> LikedSongs(key, query, header)
        else -> Column(Modifier.fillMaxSize()) {
            header()
            if (section == 1) LikedSongs(key, query) else LibraryList(key, section, query.trim(), nav)
        }
    }
}

/** The downloaded playlists, albums or artists, shown in place of YouTube's lists while offline. */
@Composable
private fun DownloadedList(section: Int, query: String, nav: Nav, header: @Composable () -> Unit) {
    val all by AppGraph.downloads.all.collectAsState()
    val saved by AppGraph.saved.all.collectAsState()
    val played by AppGraph.played.at.collectAsState()
    val list = remember(all, saved, played, section) {
        val kind = when (section) { 0 -> "playlist"; 2 -> "album"; else -> "artist" }
        groups(kind, all.values.filter { it.done }.map { it.song }, all, played)
    }.filter { it.title.contains(query, ignoreCase = true) }
    HeadedList(header) {
        if (list.isEmpty()) filling {
            if (query.isNotEmpty()) NoMatch()
            else EmptyState(R.drawable.ic_download, stringResource(R.string.downloads_empty_title), stringResource(R.string.downloads_empty_body))
        }
        items(list, key = { it.key }, contentType = { "group" }) { g -> GroupRow(g) { nav.open(Route.Downloaded(g.key)) } }
    }
}

@Composable
private fun LikedSongs(key: String, query: String, header: (@Composable () -> Unit)? = null) {
    val load = rememberLoad("liked:$key", Playlists.version("LM")) { AppGraph.ytm.likedSongs() }
    val downloads by AppGraph.downloads.all.collectAsState()
    val playing by AppGraph.player.state.collectAsState()
    when (val s = load.state) {
        Load.Loading -> Column { header?.invoke(); SkeletonGroup { Column { repeat(8) { SongRowSkeleton() } } } }
        is Load.Failed -> Column { header?.invoke(); FailedState(s, load::reload) }
        is Load.Ready<List<Song>> -> Refreshable(load.refreshing, load::refresh) {
            val shown = remember(s.value, query) { s.value.matching(query) }
            LazyColumn(Modifier.fillMaxSize()) {
                if (header != null) item(key = "header") { header() }
                if (shown.isEmpty()) item { Box(Modifier.fillParentMaxSize()) { if (s.value.isEmpty()) Nothing() else NoMatch() } }
                itemsIndexed(shown, key = { _, it -> it.id }) { _, song ->
                    // A found song plays within all the liked ones, so what follows isn't just the matches.
                    SongRow(song, { AppGraph.player.play(s.value, s.value.indexOf(song)) }, download = downloads[song.id], playing = song.id == playing.song?.id)
                }
            }
        }
    }
}

@Composable
private fun LibraryList(key: String, section: Int, query: String, nav: Nav) {
    val load = rememberLoad("library:$section:$key", if (section == 0 || section == 2) Playlists.listVersion else 0) {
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
            val list = remember(s.value, played, section, deleted, query) {
                val left = s.value.filter { it.id.removePrefix("VL") !in deleted && it.title.contains(query, ignoreCase = true) }
                if (section == 0 || section == 2) left.byLastPlayed(played) { it.id } else left
            }
            // A long-press opens the menu, which can also start picking several. Liked music and saved episodes are
            // YouTube's own: not picked or deleted.
            val sel = rememberSelection(section to query)
            var creating by rememberSaveable { mutableStateOf(false) }
            fun pickable(item: BrowseItem) = section == 0 && item is PlaylistItem && !item.isMix && item.id.removePrefix("VL") !in setOf("LM", "SE")
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.weight(1f)) { Refreshable(load.refreshing, load::refresh) { LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = if (section == 0) 80.dp else 0.dp)) {
                        // Still a list when empty, so it can be pulled to refresh.
                        if (list.isEmpty()) item { Box(Modifier.fillParentMaxSize()) { if (query.isEmpty()) Nothing() else NoMatch() } }
                        items(list, key = { it.id }, contentType = { "row" }) { item ->
                            ItemRow(
                                item,
                                selected = if (pickable(item)) sel.state(item.id) else null,
                                onLongClick = if (!pickable(item)) null else ({
                                    if (sel.active) sel.toggle(item.id) else CollectionMenu.open(item, onSelect = { sel.toggle(item.id) }, deletable = true)
                                }),
                            ) { if (!sel.active) nav.item(item) else if (pickable(item)) sel.toggle(item.id) }
                        }
                    } } }
                    PlaylistSelectionBar(sel, list.filter(::pickable))
                }
                if (section == 0 && !sel.active) PrimaryButton(
                    "+  " + stringResource(R.string.new_playlist), { creating = true },
                    Modifier.align(Alignment.BottomEnd).padding(Space.md),
                )
            }
            if (creating) NewPlaylistDialog(emptyList(), onDismiss = { creating = false })
        }
    }
}

@Composable
private fun NoMatch() = EmptyState(R.drawable.ic_search, stringResource(R.string.search_none_title), stringResource(R.string.search_none_body))

@Composable
private fun Nothing() = EmptyState(R.drawable.ic_library, stringResource(R.string.library_nothing), "")
