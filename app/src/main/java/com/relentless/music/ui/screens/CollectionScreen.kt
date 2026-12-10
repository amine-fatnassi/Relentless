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
import kotlinx.coroutines.launch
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
    val load = com.relentless.music.ui.components.rememberLoad("${if (album) "album" else "playlist"}:$id") {
        if (album) AppGraph.ytm.album(id) else AppGraph.ytm.playlist(id)
    }
    Column(Modifier.fillMaxSize()) {
        TopBar((load.state as? Load.Ready<CollectionPage>)?.value?.title ?: "", nav.back)
        when (val s = load.state) {
            Load.Loading -> PageSkeleton()
            is Load.Failed -> FailedState(s, load::reload)
            is Load.Ready<CollectionPage> -> {
                val page = s.value
                val saveAll = {
                    page.songs.forEach(AppGraph.downloads::download)
                    AppGraph.saved.save(
                        com.relentless.music.data.library.SavedCollection(
                            if (album) id else page.id, album, page.title, page.subtitle, page.thumbnail, page.songs.map { it.id }, System.currentTimeMillis(),
                        ),
                    )
                }
                SongList(page.songs, after = { if (!album) suggestions(page) }) {
                    PageHeader(page.thumbnail, page.title, if (album) id else page.id, saveAll, page.subtitle.let { sub ->
                        // Playlists already say how many songs they have; albums don't.
                        if (Regex("\\b${page.songs.size}\\b").containsMatchIn(sub)) sub
                        else listOf(sub, pluralStringResource(R.plurals.songs_count, page.songs.size, page.songs.size)).filter { it.isNotBlank() }.joinToString(" • ")
                    }, page.songs, round = false)
                }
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
                SongList(page.songs, after = {
                    items(page.shelves, key = { it.title }) { ShelfView(it, nav::item, downloads) }
                }) { PageHeader(page.thumbnail, page.name, "", { page.songs.forEach(AppGraph.downloads::download) }, "", page.songs, round = true) }
            }
        }
    }
}

@Composable
private fun PageHeader(cover: String?, title: String, savedId: String, downloadAll: () -> Unit, sub: String, songs: List<Song>, round: Boolean) {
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
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                PrimaryButton(stringResource(R.string.play), { AppGraph.player.play(songs) })
                // Once downloading, the button follows it: songs done so far with a ring, then Downloaded.
                val saved = com.relentless.music.ui.components.savedCollection(savedId)
                AppGraph.downloads.all.collectAsState().value
                val progress = saved?.let { AppGraph.downloads.progressOf(songs.map { s -> s.id }) }
                val total = songs.count { !it.isLocal }
                when {
                    progress == null -> SecondaryButton(stringResource(R.string.download_all), downloadAll, icon = R.drawable.ic_download)
                    progress.first >= total -> SecondaryButton(stringResource(R.string.downloaded), downloadAll, icon = R.drawable.ic_check)
                    else -> Row(
                        Modifier.clip(CircleShape).border(1.dp, Rl.colors.borderStrong, CircleShape).padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        com.relentless.music.ui.components.CollectionMark(savedId)
                        Spacer(Modifier.width(Space.xs))
                        Text(stringResource(R.string.downloading_of, progress.first, total), style = Rl.type.label, color = Rl.colors.ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun SongList(songs: List<Song>, after: androidx.compose.foundation.lazy.LazyListScope.() -> Unit = {}, header: @Composable () -> Unit) {
    val downloads by AppGraph.downloads.all.collectAsState()
    val playing by AppGraph.player.state.collectAsState()
    LazyColumn(Modifier.fillMaxSize()) {
        item { header() }
        itemsIndexed(songs, key = { i, s -> "$i:${s.id}" }) { i, song ->
            SongRow(song, { AppGraph.player.play(songs, i) }, download = downloads[song.id], playing = song.id == playing.song?.id)
        }
        after()
        item { Spacer(Modifier.height(Space.lg)) }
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
    val scope = androidx.compose.runtime.rememberCoroutineScope()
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
                        if (!done) scope.launch {
                            runCatching { AppGraph.ytm.addToPlaylist(page.id, listOf(song.id)) }
                                .onSuccess { added += song.id }
                                .onFailure { com.relentless.music.ui.components.SongMenu.notice(ctx.getString(R.string.add_failed, it.message ?: "")) }
                        }
                    }, icon = if (done) R.drawable.ic_check else R.drawable.ic_add)
                }
            }
        }
    }
}
