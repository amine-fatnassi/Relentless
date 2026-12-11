package com.relentless.music.ui.screens

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import com.relentless.music.data.model.SongItem
import com.relentless.music.ui.Route
import com.relentless.music.ui.theme.Rl
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.model.Shelf
import com.relentless.music.ui.Nav
import com.relentless.music.ui.components.FailedState
import com.relentless.music.ui.components.LIBRARY_PAGE
import com.relentless.music.ui.components.LibraryCards
import com.relentless.music.ui.components.Load
import com.relentless.music.ui.components.Refreshable
import com.relentless.music.ui.components.SectionHeader
import com.relentless.music.ui.components.ShelfSkeleton
import com.relentless.music.ui.components.ShelfView
import com.relentless.music.ui.components.SkeletonGroup
import com.relentless.music.ui.components.SongRowSkeleton
import com.relentless.music.ui.components.rememberLoad
import com.relentless.music.ui.theme.Space

/** YouTube Music's home feed for the channel in use (a general one signed out), all its pages. */
@Composable
fun HomeScreen(nav: Nav, openLibrary: () -> Unit) {
    val account by AppGraph.accounts.state.collectAsState()
    val downloads by AppGraph.downloads.all.collectAsState()
    val playing by AppGraph.player.state.collectAsState()
    // The first page shows (and ends the launch animation) as soon as it's here; the rest fill in under it.
    val load = rememberLoad("home:${account.cookie.hashCode()}:${account.dataSyncId}:${account.authUser}") { AppGraph.homeFirstPage() }
    val token = (load.state as? Load.Ready<com.relentless.music.data.model.HomeFeed>)?.value?.continuation
    // Page two on its own so it shows at once; the pages after it come together.
    val second = token?.let { rememberLoad("home-more:$it") { AppGraph.ytm.home(it) } }
    val secondFeed = (second?.state as? Load.Ready<com.relentless.music.data.model.HomeFeed>)?.value
    val rest = secondFeed?.continuation?.let { first ->
        rememberLoad("home-rest:$first") {
            val all = mutableListOf<Shelf>()
            var next: String? = first
            var pages = 0
            while (next != null && pages++ < 5) {
                // A later page that fails keeps what already came.
                val feed = runCatching { AppGraph.ytm.home(next) }.getOrNull() ?: break
                all += feed.shelves
                next = feed.continuation
            }
            all.toList()
        }
    }
    val hits = rememberLoad("todays-hits") { runCatching { AppGraph.ytm.todaysHits() }.getOrNull() }
    val plays by AppGraph.history.plays.collectAsState()
    val local = remember(plays) { AppGraph.history.recent(20) }
    // Signed in, YouTube Music's own history fills in behind this phone's (it's all there is on day one).
    val ytHistory = rememberLoad("yt-history:${account.cookie.hashCode()}:${account.dataSyncId}") {
        if (account.signedIn) runCatching { AppGraph.ytm.history() }.getOrDefault(emptyList()) else emptyList()
    }
    val recent = remember(local, ytHistory.state) {
        (local + (ytHistory.state as? Load.Ready<List<com.relentless.music.data.model.Song>>)?.value.orEmpty()).distinctBy { it.id }.take(20)
    }
    val header = @Composable {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionHeader(
                stringResource(R.string.home_title),
                if (account.signedIn && account.name.isNotBlank()) stringResource(R.string.home_sub_signed_in, account.name)
                else if (!account.signedIn) stringResource(R.string.home_sub_signed_out) else null,
                Modifier.weight(1f).padding(start = Space.md, end = Space.xs, top = Space.lg, bottom = Space.xs), big = true,
            )
            IconButton(onClick = { nav.open(Route.Settings) }, modifier = Modifier.padding(top = Space.md, end = Space.xs)) {
                Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings), tint = Rl.colors.ink)
            }
        }
    }
    // What you played last, first: from this phone's history, in columns of four to swipe through.
    val recentShelf = @Composable {
        if (recent.isNotEmpty()) ShelfView(Shelf(stringResource(R.string.recently_played), recent.map { SongItem(it) }, rows = true), nav::item, downloads, playing.song?.id)
    }
    if (load.state !is Load.Loading) AppGraph.homeReady.value = true
    Refreshable(load.refreshing, { load.refresh(); second?.refresh(); rest?.refresh(); ytHistory.refresh(); hits.refresh() }) { when (val s = load.state) {
        Load.Loading -> SkeletonGroup {
            LazyColumn(Modifier.fillMaxSize()) {
                item { header() }
                item { ShelfSkeleton() }
                item { Spacer(Modifier.height(Space.lg)) }
                items(6) { SongRowSkeleton() }
            }
        }
        is Load.Failed -> LazyColumn(Modifier.fillMaxSize()) {
            item { header() }
            item { recentShelf() }
            item { FailedState(s, load::reload) }
        }
        is Load.Ready<com.relentless.music.data.model.HomeFeed> -> LazyColumn(Modifier.fillMaxSize()) {
            item(contentType = "header") { header() }
            item(contentType = "recent") { recentShelf() }
            // Today's hits goes after the first page, where YouTube's own shelves for you start.
            val all = s.value.shelves + listOfNotNull((hits.state as? Load.Ready<Shelf?>)?.value) +
                secondFeed?.shelves.orEmpty() + (rest?.state as? Load.Ready<List<Shelf>>)?.value.orEmpty()
            items(all.distinctBy { it.title + it.items.firstOrNull()?.id }, key = { it.title + it.items.firstOrNull()?.id }, contentType = { if (it.rows) "rows" else "cards" }) { shelf ->
                if (shelf.more == LIBRARY_PAGE) LibraryCards(shelf, nav, openLibrary)
                else ShelfView(shelf, nav::item, downloads, playing.song?.id)
            }
            item { Spacer(Modifier.height(Space.lg)) }
        }
    } }
}
