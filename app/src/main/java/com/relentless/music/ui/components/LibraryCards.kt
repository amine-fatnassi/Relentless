package com.relentless.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.library.Playlists
import com.relentless.music.data.model.AlbumItem
import com.relentless.music.data.model.BrowseItem
import com.relentless.music.data.model.PlaylistItem
import com.relentless.music.data.model.Shelf
import com.relentless.music.data.model.Song
import com.relentless.music.ui.Nav
import com.relentless.music.ui.screens.CollectionMenu
import com.relentless.music.ui.theme.Radius
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space
import kotlinx.coroutines.launch

/** Where the header of Home's "From your library" shelf leads, whatever language it's titled in. */
const val LIBRARY_PAGE = "FEmusic_library_landing"

/** The library shelf as big cards to swipe through: cover, play, and the first songs. */
@Composable
fun LibraryCards(shelf: Shelf, nav: Nav, openLibrary: () -> Unit) {
    Column(Modifier.padding(vertical = Space.sm)) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = openLibrary).padding(horizontal = Space.md, vertical = Space.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(shelf.title, style = Rl.type.title, color = Rl.colors.ink, modifier = Modifier.weight(1f))
            // The back arrow turned around: onward to the library.
            Icon(painterResource(R.drawable.ic_back), stringResource(R.string.tab_library), tint = Rl.colors.ink, modifier = Modifier.rotate(180f))
        }
        val state = rememberLazyListState()
        LazyRow(
            state = state, flingBehavior = rememberSnapFlingBehavior(state, SnapPosition.Center),
            contentPadding = PaddingValues(horizontal = Space.md), horizontalArrangement = Arrangement.spacedBy(Space.sm),
        ) {
            items(shelf.items, key = { it.id }) { item -> LibraryCard(item, nav, Modifier.fillParentMaxWidth(0.94f)) }
        }
    }
}

@Composable
private fun LibraryCard(item: BrowseItem, nav: Nav, modifier: Modifier) {
    val c = Rl.colors
    val album = item is AlbumItem
    // A mix has no fixed songs, and an artist or a single song has none to list.
    val listable = album || item is PlaylistItem && !item.isMix
    val account by AppGraph.accounts.state.collectAsState()
    // Asked for only once the card is on screen, and the first page is plenty for three rows.
    val load = if (!listable) null else rememberLoad("peek:${account.dataSyncId}:${item.id}", Playlists.version(item.id)) {
        if (album) AppGraph.ytm.album(item.id).songs else AppGraph.ytm.playlist(item.id, maxPages = 1).songs
    }
    val downloads by AppGraph.downloads.all.collectAsState()
    val playing by AppGraph.player.state.collectAsState()

    fun play() {
        if (!listable) return nav.item(item)
        AppGraph.scope.launch {
            // All of it, not just the page shown on the card.
            runCatching { if (album) AppGraph.ytm.album(item.id) else AppGraph.ytm.playlist(item.id) }.fold(
                { page ->
                    val songs = page.songs.filter(AppGraph.player::canPlay)
                    if (songs.isEmpty()) AppGraph.player.tellOffline() else {
                        AppGraph.player.play(songs)
                        AppGraph.played.played(item.id)
                    }
                },
                { SongMenu.notice(it.message ?: AppGraph.app.getString(R.string.error_title)) },
            )
        }
    }

    Column(
        modifier.clip(RoundedCornerShape(Radius.lg)).background(c.surfaceAlt)
            .combinedClickable(onClick = { nav.item(item) }, onLongClick = CollectionMenu.hold(item))
            .padding(top = Space.lg, bottom = Space.xs),
    ) {
        Artwork(item.thumbnail, 160.dp, Modifier.align(Alignment.CenterHorizontally), px = 360)
        Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = Space.sm)) {
                Text(item.title, style = Rl.type.title, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.subtitle, style = Rl.type.bodySm, color = c.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(52.dp).clip(CircleShape).background(c.green).clickable(role = Role.Button, onClick = ::play), contentAlignment = Alignment.Center) {
                Icon(painterResource(R.drawable.ic_play), stringResource(R.string.play), tint = c.onGreen, modifier = Modifier.size(26.dp))
            }
        }
        // Room for three rows from the start, so cards don't change height as their songs arrive.
        Column(Modifier.heightIn(min = 192.dp)) {
            when (val s = load?.state) {
                Load.Loading -> SkeletonGroup { Column { repeat(3) { SongRowSkeleton() } } }
                is Load.Ready<List<Song>> -> s.value.take(3).forEach { song ->
                    SongRow(song, { AppGraph.player.play(s.value, s.value.indexOf(song)) }, download = downloads[song.id], playing = song.id == playing.song?.id) {
                        IconButton(onClick = { SongMenu.open(song) }) {
                            Icon(painterResource(R.drawable.ic_more), stringResource(R.string.more), tint = c.inkMuted)
                        }
                    }
                }
                else -> {}
            }
        }
    }
}
