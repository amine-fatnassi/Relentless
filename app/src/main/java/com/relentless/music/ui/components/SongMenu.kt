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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.library.Playlists
import com.relentless.music.data.library.byLastPlayed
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
            SheetHeader(s.thumbnail, s.title, s.artistText)
            if (picking) {
                PlaylistPicker(listOf(s.id)) { close() }
                return@Column
            }
            Column(Modifier.verticalScroll(rememberScrollState())) {
                // Offline, a song that isn't saved can't be queued: that's said instead.
                val playable = AppGraph.player.canPlay(s)
                TileRow {
                    ActionTile(R.drawable.ic_queue_next, R.string.play_next) { if (playable) act(R.string.playing_next) { AppGraph.player.playNext(s) } else act { AppGraph.player.tellOffline() } }
                    ActionTile(R.drawable.ic_queue_add, R.string.sel_queue) { if (playable) act(R.string.added_to_queue) { AppGraph.player.addToQueue(s) } else act { AppGraph.player.tellOffline() } }
                    if (account.signedIn && !s.isLocal) ActionTile(R.drawable.ic_add, R.string.sel_playlist) { picking = true }
                }
                // A file from the phone has no YouTube radio, download, playlist or pages.
                if (s.isLocal) return@Column
                MenuRow(R.drawable.ic_radio, R.string.start_radio) { act { AppGraph.player.playRadio(s) } }
                val d = downloads[s.id]
                if (d == null || d.failed) MenuRow(R.drawable.ic_download, R.string.download) { act { AppGraph.downloads.download(s) } }
                else MenuRow(R.drawable.ic_delete, R.string.remove_download) { act { AppGraph.downloads.remove(s.id) } }
                SongMenu.removeFromPlaylist?.let { remove -> MenuRow(R.drawable.ic_delete, R.string.remove_from_playlist) { act { remove() } } }
                s.artists.firstOrNull { it.id != null }?.let { a -> MenuRow(R.drawable.ic_person, R.string.go_to_artist) { act { nav.open(Route.Artist(a.id!!)) } } }
                s.album?.id?.let { id -> MenuRow(R.drawable.ic_album, R.string.go_to_album) { act { nav.open(Route.Album(id)) } } }
            }
        }
    }
}

/** The top of a menu sheet: what it's about. */
@Composable
internal fun SheetHeader(thumbnail: String?, title: String, subtitle: String) {
    val c = Rl.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.xs), verticalAlignment = Alignment.CenterVertically) {
        Artwork(thumbnail, 56.dp)
        Spacer(Modifier.width(Space.sm))
        Column(Modifier.weight(1f)) {
            Text(title, style = Rl.type.titleSm, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotBlank()) Text(subtitle, style = Rl.type.bodySm, color = c.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
    HorizontalDivider(Modifier.padding(top = Space.xs), color = c.borderSubtle)
}

/** The sheet's main actions, side by side as large rounded buttons. */
@Composable
internal fun TileRow(content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = Space.md, vertical = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.xs), content = content)
}

@Composable
internal fun RowScope.ActionTile(icon: Int, label: Int, onClick: () -> Unit) {
    val c = Rl.colors
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(Radius.ctl)).background(c.surfaceAlt).clickable(onClick = onClick).padding(vertical = Space.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(painterResource(icon), null, tint = c.ink, modifier = Modifier.size(24.dp))
        Spacer(Modifier.height(Space.xxs))
        Text(stringResource(label), style = Rl.type.caption, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun MenuRow(icon: Int, label: Int, tint: Color = Rl.colors.ink, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = Space.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(Space.md))
        Text(stringResource(label), style = Rl.type.body, color = tint)
    }
}

/** Names a new playlist and makes it, with [songIds] already in it. */
@Composable
internal fun NewPlaylistDialog(songIds: List<String>, onDismiss: () -> Unit, onCreate: () -> Unit = {}) {
    val c = Rl.colors
    var name by rememberSaveable { mutableStateOf("") }
    val online by AppGraph.network.online.collectAsState()
    val focus = remember { FocusRequester() }
    fun create() {
        val title = name.trim()
        if (title.isEmpty() || !online) return
        onDismiss()
        onCreate()
        // On the app's scope: closing the sheet mustn't stop it.
        AppGraph.scope.launch {
            val app = AppGraph.app
            runCatching { Playlists.create(title, songIds) }.fold(
                { SongMenu.notice(app.getString(R.string.playlist_created, title)) },
                { SongMenu.notice(app.getString(R.string.create_failed, it.message ?: "")) },
            )
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.bg,
        title = { Text(stringResource(R.string.new_playlist), style = Rl.type.title, color = c.ink) },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(150) }, singleLine = true,
                label = { Text(stringResource(R.string.playlist_name)) },
                supportingText = { Text(stringResource(R.string.playlist_private)) },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = c.greenDeep, focusedLabelColor = c.greenDeep, cursorColor = c.greenDeep),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { create() }),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
            LaunchedEffect(Unit) { focus.requestFocus() }
        },
        confirmButton = {
            TextButton(onClick = ::create, enabled = online && name.isNotBlank()) {
                Text(stringResource(R.string.create), style = Rl.type.label, color = if (online && name.isNotBlank()) c.greenDeep else c.inkMuted)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel), style = Rl.type.label, color = c.ink) } },
    )
}

/**
 * The channel's own playlists, last played from first. Tapping one adds the songs to it; a long-press picks several
 * to add to at once.
 */
@Composable
internal fun PlaylistPicker(songIds: List<String>, done: () -> Unit) {
    val account by AppGraph.accounts.state.collectAsState()
    val load = rememberLoad("own-playlists:${account.dataSyncId}:${account.authUser}", Playlists.listVersion) {
        // Only playlists the channel made can take songs; "Liked music" and saved ones can't.
        AppGraph.ytm.libraryPlaylists().filterIsInstance<PlaylistItem>().filter { !it.isMix && it.id.removePrefix("VL") != "LM" }
    }
    val played by AppGraph.played.at.collectAsState()
    val sel = rememberSelection()
    var creating by rememberSaveable { mutableStateOf(false) }

    // On the app's scope: closing the sheet mustn't stop it.
    fun add(targets: List<PlaylistItem>) {
        done()
        AppGraph.scope.launch {
            val failed = targets.mapNotNull { p -> runCatching { Playlists.add(p.id, songIds) }.exceptionOrNull() }
            val app = AppGraph.app
            SongMenu.notice(
                when {
                    failed.isNotEmpty() -> app.getString(R.string.add_failed, failed.first().message ?: "")
                    targets.size == 1 -> app.getString(R.string.added_to_playlist, targets[0].title)
                    else -> app.resources.getQuantityString(R.plurals.added_to_playlists, targets.size, targets.size)
                },
            )
        }
    }

    Text(stringResource(R.string.your_playlists), style = Rl.type.title, color = Rl.colors.ink, modifier = Modifier.padding(horizontal = Space.md, vertical = Space.xs))
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable { creating = true }.padding(horizontal = Space.md, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(Radius.sm)).background(Rl.colors.greenSoft), contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_add), null, tint = Rl.colors.greenDeep)
        }
        Spacer(Modifier.width(Space.sm))
        Text(stringResource(R.string.new_playlist), style = Rl.type.titleSm, color = Rl.colors.ink)
    }
    if (creating) NewPlaylistDialog(songIds, onDismiss = { creating = false }, onCreate = done)
    when (val st = load.state) {
        Load.Loading -> Box(Modifier.fillMaxWidth().padding(Space.lg), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = Rl.colors.greenDeep, modifier = Modifier.size(28.dp))
        }
        is Load.Failed -> FailedState(st, load::reload)
        is Load.Ready<List<PlaylistItem>> -> {
            val left = st.value.filter { it.id.removePrefix("VL") !in Playlists.deleted }
            // Saved playlists by others can't take songs: theirs are told apart by the author in the subtitle.
            // shortcut: matched by channel name, and all are shown if none match; read ownership if YouTube lists it.
            val own = left.filter { it.subtitle.substringBefore(" • ").trim() == account.name }
            val list = own.ifEmpty { left }.byLastPlayed(played) { it.id }
            if (list.isEmpty()) {
                Text(stringResource(R.string.no_own_playlists), style = Rl.type.body, color = Rl.colors.inkMuted, modifier = Modifier.padding(Space.md))
            } else LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(list, key = { it.id }) { p ->
                    ItemRow(p, selected = sel.state(p.id), onLongClick = { sel.toggle(p.id) }) { if (sel.active) sel.toggle(p.id) else add(listOf(p)) }
                }
            }
            if (sel.active) {
                PrimaryButton(
                    androidx.compose.ui.res.pluralStringResource(R.plurals.add_to_playlists, sel.ids.size, sel.ids.size),
                    { add(list.filter { it.id in sel }) },
                    Modifier.padding(horizontal = Space.md, vertical = Space.xs),
                )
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
