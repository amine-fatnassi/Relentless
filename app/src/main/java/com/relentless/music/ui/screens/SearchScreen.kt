package com.relentless.music.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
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
import com.relentless.music.data.yt.SearchPage
import com.relentless.music.ui.components.SecondaryButton
import androidx.compose.material3.CircularProgressIndicator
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

/**
 * Search like YouTube Music: with nothing typed, your recent searches and songs picked from what you listen to; while
 * typing, past searches and YouTube's suggestions; on Search (or a suggestion), the results by kind.
 */
@Composable
fun SearchScreen(nav: Nav) {
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var settled by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(SearchFilter.ALL) }
    val keyboard = LocalSoftwareKeyboardController.current
    val online by AppGraph.network.online.collectAsState()
    LaunchedEffect(query) {
        if (query.isBlank()) { settled = ""; submitted = ""; return@LaunchedEffect }
        delay(250)
        settled = query.trim()
    }
    fun submit(q: String) {
        val t = q.trim()
        if (t.isEmpty()) return
        query = t; submitted = t; settled = t
        AppGraph.searchHistory.add(t)
        keyboard?.hide()
    }
    Column(Modifier.fillMaxSize()) {
        SectionHeader(
            stringResource(R.string.tab_search),
            modifier = Modifier.padding(start = Space.md, end = Space.md, top = Space.lg, bottom = Space.md), big = true,
        )
        SearchField(query, { query = it }, onSubmit = { submit(query) }, modifier = Modifier.padding(horizontal = Space.md))
        val showResults = submitted.isNotBlank() && submitted == query.trim()
        // Offline there is only one kind of result (songs saved here), so no filters.
        if (online && showResults) LazyRow(
            contentPadding = PaddingValues(horizontal = Space.md, vertical = Space.sm),
            horizontalArrangement = Arrangement.spacedBy(Space.xs),
        ) {
            items(SearchFilter.entries) { f -> Chip(stringResource(f.label()), f == filter) { filter = f } }
        } else Spacer(Modifier.height(Space.sm))
        when {
            !online -> OfflineResults(settled)
            query.isBlank() -> StartPage(::submit, nav)
            showResults -> Results(submitted, filter, nav)
            else -> Suggestions(settled, ::submit) { query = it }
        }
    }
}

/** Nothing typed yet: recent searches, then songs like the ones you've been playing. */
@Composable
private fun StartPage(search: (String) -> Unit, nav: Nav) {
    val history by AppGraph.searchHistory.items.collectAsState()
    val seed = remember { AppGraph.history.recent(5).firstOrNull { !it.isLocal } }
    val downloads by AppGraph.downloads.all.collectAsState()
    val playing by AppGraph.player.state.collectAsState()
    val recs = seed?.let { song ->
        rememberLoad("search-recs:${song.id}") { AppGraph.ytm.next(song.id, playlistId = "RDAMVM${song.id}").songs.filter { it.id != song.id }.distinctBy { it.id }.take(12) }
    }
    val picks = (recs?.state as? Load.Ready<List<com.relentless.music.data.model.Song>>)?.value.orEmpty()
    if (history.isEmpty() && seed == null) {
        EmptyState(R.drawable.ic_search, stringResource(R.string.search_empty_title), stringResource(R.string.search_empty_body))
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        if (history.isNotEmpty()) {
            item(key = "h") {
                Row(Modifier.fillMaxWidth().padding(start = Space.md, end = Space.xs), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.recent_searches), style = Rl.type.title, color = Rl.colors.ink, modifier = Modifier.weight(1f))
                    androidx.compose.material3.TextButton(onClick = AppGraph.searchHistory::clear) {
                        Text(stringResource(R.string.clear_all), style = Rl.type.label, color = Rl.colors.greenDeep)
                    }
                }
            }
            items(history.take(8), key = { "h:$it" }) { q ->
                QueryRow(R.drawable.ic_history, q, { search(q) }) {
                    IconButton(onClick = { AppGraph.searchHistory.remove(q) }) {
                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.remove), tint = Rl.colors.inkMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        if (picks.isNotEmpty()) {
            item(key = "r") {
                SectionHeader(
                    stringResource(R.string.recommended_for_you),
                    modifier = Modifier.padding(start = Space.md, end = Space.md, top = Space.md, bottom = Space.xs),
                )
            }
            items(picks, key = { "r:${it.id}" }) { song ->
                SongRow(song, { AppGraph.player.playRadio(song) }, download = downloads[song.id], playing = song.id == playing.song?.id)
            }
        } else if (recs?.state == Load.Loading) item { SkeletonGroup { Column { repeat(4) { SongRowSkeleton() } } } }
        item { Spacer(Modifier.height(Space.lg)) }
    }
}

/** While typing: past searches that match first, then YouTube Music's suggestions. The arrow copies one into the box. */
@Composable
private fun Suggestions(typed: String, search: (String) -> Unit, fill: (String) -> Unit) {
    val history by AppGraph.searchHistory.items.collectAsState()
    val remote by androidx.compose.runtime.produceState(emptyList<String>(), typed) {
        value = if (typed.isBlank()) emptyList() else runCatching { AppGraph.ytm.searchSuggestions(typed) }.getOrDefault(value)
    }
    val past = history.filter { it.contains(typed, ignoreCase = true) }.take(4)
    val rest = remote.filter { r -> past.none { it.equals(r, ignoreCase = true) } }
    LazyColumn(Modifier.fillMaxSize()) {
        items(past, key = { "p:$it" }) { q -> QueryRow(R.drawable.ic_history, q, { search(q) }) { FillButton { fill(q) } } }
        items(rest, key = { "s:$it" }) { q -> QueryRow(R.drawable.ic_search, q, { search(q) }) { FillButton { fill(q) } } }
    }
}

@Composable
private fun FillButton(onClick: () -> Unit) = IconButton(onClick = onClick) {
    Icon(painterResource(R.drawable.ic_north_west), stringResource(R.string.fill_query), tint = Rl.colors.inkMuted, modifier = Modifier.size(20.dp))
}

@Composable
private fun QueryRow(icon: Int, text: String, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(start = Space.md, end = Space.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, tint = Rl.colors.inkMuted, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(Space.md))
        Text(text, style = Rl.type.body, color = Rl.colors.ink, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        trailing()
    }
}

private fun SearchFilter.label() = when (this) {
    SearchFilter.ALL -> R.string.filter_all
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
        is Load.Ready<SearchPage> -> if (s.value.items.isEmpty()) {
            EmptyState(R.drawable.ic_search, stringResource(R.string.search_none_title), stringResource(R.string.search_none_body))
        } else {
            // Reaching the end of the list fetches the next batch.
            var more by remember(s.value) { mutableStateOf(emptyList<BrowseItem>()) }
            var next by remember(s.value) { mutableStateOf(s.value.next) }
            var failed by remember(s.value) { mutableStateOf(false) }
            val list = remember(s.value, more) { (s.value.items + more).distinctBy { it.id } }
            LazyColumn(Modifier.fillMaxSize()) {
                items(list, key = { it.id }) { item ->
                    if (item is SongItem) SongRow(item.song, { nav.item(item) }, download = downloads[item.id], playing = item.id == playing.song?.id)
                    else ItemRow(item) { nav.item(item) }
                }
                val token = next
                if (token != null) item(key = "more") {
                    Box(Modifier.fillMaxWidth().padding(Space.md), contentAlignment = Alignment.Center) {
                        if (failed) SecondaryButton(stringResource(R.string.retry), { failed = false }, icon = R.drawable.ic_retry)
                        else {
                            CircularProgressIndicator(color = Rl.colors.greenDeep, modifier = Modifier.size(28.dp))
                            LaunchedEffect(token) {
                                try {
                                    val page = AppGraph.ytm.searchMore(token)
                                    more = more + page.items
                                    next = page.next.takeIf { page.items.isNotEmpty() }
                                } catch (e: Exception) {
                                    if (e is kotlinx.coroutines.CancellationException) throw e
                                    failed = true
                                }
                            }
                        }
                    }
                }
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
