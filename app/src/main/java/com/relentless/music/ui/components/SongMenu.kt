package com.relentless.music.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.model.PlaylistItem
import com.relentless.music.data.model.Song
import com.relentless.music.ui.Nav
import com.relentless.music.ui.Route
import com.relentless.music.ui.theme.Radius
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** The song a long-press opened the menu for, and short confirmations shown at the bottom. */
object SongMenu {
    val target = MutableStateFlow<Song?>(null)
    /** Set when the menu was opened from the channel's own playlist: takes the song out of it. */
    var removeFromPlaylist: (() -> Unit)? = null
        private set
    val notices = MutableSharedFlow<String>(extraBufferCapacity = 4)
    fun open(song: Song, removeFromPlaylist: (() -> Unit)? = null) { this.removeFromPlaylist = removeFromPlaylist; target.value = song }
    fun notice(text: String) { notices.tryEmit(text) }
}

/** What can be done with one song: queue it, start its radio, save it, add it to a playlist, or go to its artist/album. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMenuSheet(nav: Nav) {
    val song by SongMenu.target.collectAsState()
    val s = song ?: return
    val c = Rl.colors
    val ctx = LocalContext.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val downloads by AppGraph.downloads.all.collectAsState()
    val account by AppGraph.accounts.state.collectAsState()
    var picking by remember(s.id) { mutableStateOf(false) }
    fun close() { scope.launch { state.hide() }.invokeOnCompletion { SongMenu.target.value = null } }
    fun act(note: Int? = null, block: () -> Unit) { block(); note?.let { SongMenu.notice(ctx.getString(it)) }; close() }

    ModalBottomSheet(onDismissRequest = { SongMenu.target.value = null }, sheetState = state, containerColor = c.bg) {
        Column(Modifier.navigationBarsPadding().padding(bottom = Space.md)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                Artwork(s.thumbnail, 52.dp)
                Spacer(Modifier.width(Space.sm))
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = Rl.type.titleSm, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.artistText, style = Rl.type.bodySm, color = c.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = Space.xs), color = c.borderSubtle)
            if (picking) {
                PlaylistPicker(listOf(s.id)) { close() }
                return@Column
            }
            // Offline, a song that isn't saved can't be queued: that's said instead.
            val playable = AppGraph.player.canPlay(s)
            MenuRow(R.drawable.ic_queue_next, R.string.play_next) { if (playable) act(R.string.playing_next) { AppGraph.player.playNext(s) } else act { AppGraph.player.tellOffline() } }
            MenuRow(R.drawable.ic_queue_add, R.string.add_to_queue) { if (playable) act(R.string.added_to_queue) { AppGraph.player.addToQueue(s) } else act { AppGraph.player.tellOffline() } }
            // A file from the phone has no YouTube radio, download, playlist or pages.
            if (s.isLocal) return@Column
            MenuRow(R.drawable.ic_radio, R.string.start_radio) { act { AppGraph.player.playRadio(s) } }
            val d = downloads[s.id]
            if (d == null || d.failed) MenuRow(R.drawable.ic_download, R.string.download) { act { AppGraph.downloads.download(s) } }
            else MenuRow(R.drawable.ic_delete, R.string.remove_download) { act { AppGraph.downloads.remove(s.id) } }
            if (account.signedIn) MenuRow(R.drawable.ic_add, R.string.add_to_playlist) { picking = true }
            SongMenu.removeFromPlaylist?.let { remove -> MenuRow(R.drawable.ic_delete, R.string.remove_from_playlist) { act { remove() } } }
            s.artists.firstOrNull { it.id != null }?.let { a -> MenuRow(R.drawable.ic_person, R.string.go_to_artist) { act { nav.open(Route.Artist(a.id!!)) } } }
            s.album?.id?.let { id -> MenuRow(R.drawable.ic_album, R.string.go_to_album) { act { nav.open(Route.Album(id)) } } }
        }
    }
}

@Composable
private fun MenuRow(icon: Int, label: Int, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = Rl.colors.ink, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(Space.md))
        Text(stringResource(label), style = Rl.type.body, color = Rl.colors.ink)
    }
}

/** The channel's own playlists; tapping one adds the songs to it. */
@Composable
internal fun PlaylistPicker(songIds: List<String>, done: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val load = rememberLoad("own-playlists") {
        // Only playlists the channel made can take songs; "Liked music" and saved ones can't.
        AppGraph.ytm.libraryPlaylists().filterIsInstance<PlaylistItem>().filter { !it.isMix && it.id.removePrefix("VL") != "LM" }
    }
    Text(stringResource(R.string.your_playlists), style = Rl.type.title, color = Rl.colors.ink, modifier = Modifier.padding(horizontal = Space.md, vertical = Space.xs))
    when (val st = load.state) {
        Load.Loading -> Box(Modifier.fillMaxWidth().padding(Space.lg), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Rl.colors.greenDeep, modifier = Modifier.size(28.dp))
        }
        is Load.Failed -> FailedState(st, load::reload)
        is Load.Ready<List<PlaylistItem>> -> if (st.value.isEmpty()) {
            Text(stringResource(R.string.no_own_playlists), style = Rl.type.body, color = Rl.colors.inkMuted, modifier = Modifier.padding(Space.md))
        } else LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(st.value, key = { it.id }) { p ->
                ItemRow(p) {
                    scope.launch {
                        val r = runCatching { AppGraph.ytm.addToPlaylist(p.id, songIds) }
                        SongMenu.notice(
                            r.fold({ ctx.getString(R.string.added_to_playlist, p.title) }, { ctx.getString(R.string.add_failed, it.message ?: "") }),
                        )
                        done()
                    }
                }
            }
        }
    }
}

/** A short confirmation over the bottom of the screen for two and a half seconds. */
@Composable
fun NoticeHost(modifier: Modifier = Modifier) {
    var text by remember { mutableStateOf<String?>(null) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        SongMenu.notices.collect { t ->
            text = t; shown = true
            delay(2_500)
            shown = false
        }
    }
    AnimatedVisibility(shown, modifier, enter = fadeIn() + slideInVertically { it / 2 }, exit = fadeOut() + slideOutVertically { it / 2 }) {
        Text(
            text.orEmpty(), style = Rl.type.bodySm, color = Rl.colors.bg,
            modifier = Modifier.padding(Space.md).background(Rl.colors.ink, RoundedCornerShape(Radius.ctl)).padding(horizontal = Space.md, vertical = Space.sm),
        )
    }
}
