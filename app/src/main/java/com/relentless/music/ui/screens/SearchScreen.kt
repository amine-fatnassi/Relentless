package com.relentless.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.model.BrowseItem
import com.relentless.music.data.model.SongItem
import com.relentless.music.data.yt.SearchFilter
import com.relentless.music.ui.Nav
import com.relentless.music.ui.components.Chip
import com.relentless.music.ui.components.EmptyState
import com.relentless.music.ui.components.FailedState
import com.relentless.music.ui.components.ItemRow
import com.relentless.music.ui.components.Load
import com.relentless.music.ui.components.SectionHeader
import com.relentless.music.ui.components.SkeletonGroup
import com.relentless.music.ui.components.SongRow
import com.relentless.music.ui.components.SongRowSkeleton
import com.relentless.music.ui.components.rememberLoad
import com.relentless.music.ui.theme.Radius
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Size
import com.relentless.music.ui.theme.Space
import kotlinx.coroutines.delay
import com.relentless.music.data.local.matching

/** Searches as you type (after a short pause), by kind: songs, videos, albums, artists, playlists. */
@Composable
fun SearchScreen(nav: Nav) {
    var query by rememberSaveable { mutableStateOf("") }
    var settled by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(SearchFilter.SONGS) }
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(query) {
        if (query.isBlank()) { settled = ""; return@LaunchedEffect }
        delay(400)
        settled = query.trim()
    }
    Column(Modifier.fillMaxSize()) {
        SectionHeader(
            stringResource(R.string.tab_search),
            modifier = Modifier.padding(start = Space.md, end = Space.md, top = Space.lg, bottom = Space.md), big = true,
        )
        SearchField(query, { query = it }, onSubmit = { settled = query.trim(); keyboard?.hide() }, modifier = Modifier.padding(horizontal = Space.md))
        val online by AppGraph.network.online.collectAsState()
        // Offline there is only one kind of result (songs saved here), so no filters.
        if (online) LazyRow(
            contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.sm),
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            items(SearchFilter.entries) { f -> Chip(stringResource(f.label()), f == filter) { filter = f } }
        }
        if (!online) OfflineResults(settled)
        else if (settled.isBlank()) {
            EmptyState(R.drawable.ic_search, stringResource(R.string.search_empty_title), stringResource(R.string.search_empty_body))
        } else {
            Results(settled, filter, nav)
        }
    }
}

private fun SearchFilter.label() = when (this) {
    SearchFilter.SONGS -> R.string.filter_songs
    SearchFilter.VIDEOS -> R.string.filter_videos
    SearchFilter.ALBUMS -> R.string.filter_albums
    SearchFilter.ARTISTS -> R.string.filter_artists
    SearchFilter.PLAYLISTS -> R.string.filter_playlists
}

@Composable
private fun Results(query: String, filter: SearchFilter, nav: Nav) {
    val load = rememberLoad("search:$filter:$query") { AppGraph.ytm.search(query, filter) }
    val downloads by AppGraph.downloads.all.collectAsState()
    val playing by AppGraph.player.state.collectAsState()
    when (val s = load.state) {
        Load.Loading -> SkeletonGroup { Column { repeat(8) { SongRowSkeleton() } } }
        is Load.Failed -> FailedState(s, load::reload)
        is Load.Ready<List<BrowseItem>> -> if (s.value.isEmpty()) {
            EmptyState(R.drawable.ic_search, stringResource(R.string.search_none_title), stringResource(R.string.search_none_body))
        } else LazyColumn(Modifier.fillMaxSize()) {
            items(s.value, key = { it.id }) { item ->
                if (item is SongItem) SongRow(item.song, { nav.item(item) }, download = downloads[item.id], playing = item.id == playing.song?.id)
                else ItemRow(item) { nav.item(item) }
            }
        }
    }
}

/** Text field per the theme: 46 tall, radius 12, 1px border, focused border greenDeep. */
@Composable
fun SearchField(value: String, onChange: (String) -> Unit, onSubmit: () -> Unit, modifier: Modifier = Modifier, hint: Int = R.string.search_hint) {
    val c = Rl.colors
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(Radius.ctl)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = Rl.type.body.copy(color = c.ink),
        cursorBrush = SolidColor(c.greenDeep),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        modifier = modifier
            .fillMaxWidth()
            .height(Size.field)
            .onFocusChanged { focused = it.isFocused }
            .border(1.dp, if (focused) c.greenDeep else c.border, shape)
            .background(c.bg, shape),
        decorationBox = { inner ->
            Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_search), null, tint = c.inkMuted, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Space.xs))
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(stringResource(hint), style = Rl.type.body, color = c.inkMuted)
                    inner()
                }
                if (value.isNotEmpty()) IconButton(onClick = { onChange("") }) {
                    Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close), tint = c.inkMuted, modifier = Modifier.size(20.dp))
                }
            }
        },
    )
}

/** No connection: the search looks through the downloaded songs and the phone's own music files instead. */
@Composable
private fun OfflineResults(query: String) {
    val downloads by AppGraph.downloads.all.collectAsState()
    val device by AppGraph.local.songs.collectAsState()
    val playing by AppGraph.player.state.collectAsState()
    LaunchedEffect(Unit) { if (device == null) AppGraph.local.refresh() }
    val pool = (downloads.values.filter { it.done }.map { it.song } + device.orEmpty()).distinctBy { it.id }
    val found = pool.matching(query)
    OfflineBanner(R.string.search_offline)
    if (found.isEmpty()) {
        EmptyState(R.drawable.ic_search, stringResource(R.string.search_none_title), stringResource(R.string.search_none_body))
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(found, key = { it.id }) { s ->
            SongRow(s, { AppGraph.player.play(found, found.indexOf(s)) }, download = downloads[s.id], playing = s.id == playing.song?.id)
        }
    }
}
