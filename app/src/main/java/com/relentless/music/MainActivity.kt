package com.relentless.music

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.toMutableStateList
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.relentless.music.ui.components.LaunchLoader
import com.relentless.music.ui.components.NoticeHost
import com.relentless.music.ui.components.SongMenuSheet
import com.relentless.music.ui.screens.DownloadedGroupScreen
import com.relentless.music.ui.screens.SettingsScreen
import com.relentless.music.ui.screens.StatsScreen
import com.relentless.music.data.settings.ThemeMode
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import com.relentless.music.ui.components.TabBar
import com.relentless.music.ui.components.TabItem
import com.relentless.music.ui.Nav
import com.relentless.music.ui.Route
import com.relentless.music.ui.screens.ArtistScreen
import com.relentless.music.ui.screens.ChannelScreen
import com.relentless.music.ui.screens.CollectionScreen
import com.relentless.music.ui.screens.DownloadsScreen
import com.relentless.music.ui.screens.LoginScreen
import com.relentless.music.ui.screens.MiniPlayer
import com.relentless.music.ui.screens.PlayerScreen
import com.relentless.music.ui.screens.HomeScreen
import com.relentless.music.ui.screens.LibraryScreen
import com.relentless.music.ui.screens.SearchScreen
import com.relentless.music.ui.theme.Motion
import com.relentless.music.ui.theme.RelentlessTheme
import com.relentless.music.ui.theme.Rl
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // The splash hands over to [LaunchLoader], which draws the same mark in the same place: no exit animation.
        splash.setOnExitAnimationListener { it.remove() }
        // Home starts loading now, under the splash and the launch animation, not after them. A fresh start (not a
        // rotation) waits for Home again, even when the app's process stayed alive for the music.
        if (savedInstanceState == null) AppGraph.homeReady.value = false
        AppGraph.prefetchHome()

        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)

        setContent {
            val prefs by AppGraph.settings.state.collectAsState()
            val dark = when (prefs.theme) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }
            // Status and navigation bar icons follow the app's theme, not the phone's.
            LaunchedEffect(dark) {
                val bars = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
            }
            RelentlessTheme(darkTheme = dark) { AppShell() }
        }
    }
}


@Composable
private fun AppShell() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // Pages opened over the tabs, as text so they survive rotation.
    val stack = rememberSaveable(saver = listSaver(save = { it.toList() }, restore = { it.toMutableStateList() })) { mutableStateListOf<String>() }
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    // Each opening gets a fresh player page (one swiped away mid-close must not come back still pulled down).
    var opens by remember { mutableIntStateOf(0) }
    val playing by AppGraph.player.state.collectAsState()
    val nav = remember { Nav(open = { stack.add(it.encode()) }, back = { stack.removeLastOrNull() }) }
    val boosted = AppGraph.settings.state.collectAsState().value.boost > 0 && com.relentless.music.playback.Boost.supported.collectAsState().value
    val tabs = listOf(
        TabItem(stringResource(R.string.tab_home), R.drawable.ic_home, R.drawable.ic_home_outline),
        TabItem(stringResource(R.string.tab_search), R.drawable.ic_search),
        TabItem(stringResource(R.string.tab_library), R.drawable.ic_library, R.drawable.ic_library_outline),
        TabItem(stringResource(R.string.tab_downloads), R.drawable.ic_download),
        TabItem(stringResource(R.string.tab_stats), R.drawable.ic_stats),
        // Says Active while music is playing louder than normal.
        TabItem(stringResource(if (playing.isPlaying && boosted) R.string.tab_boost_active else R.string.tab_boost), R.drawable.ic_boost),
    )
    // Losing the connection (or starting without one) opens Downloads, once per drop: leaving it isn't undone.
    val online by AppGraph.network.online.collectAsState()
    LaunchedEffect(online) {
        if (!online && AppGraph.settings.current.offlineToDownloads) { tab = 3; stack.clear() }
    }
    LaunchedEffect(Unit) { AppGraph.updater.checkOnLaunch() }
    BackHandler(enabled = stack.isNotEmpty() && !playerOpen) { stack.removeLastOrNull() }
    BackHandler(enabled = playerOpen) { playerOpen = false }

    Box(Modifier.fillMaxSize().background(Rl.colors.bg)) {
        Column(Modifier.fillMaxSize()) {
            // Offline, every page shows what was saved the last time it was online, under one notice.
            AnimatedVisibility(
                !online, Modifier.windowInsetsPadding(WindowInsets.statusBars),
                enter = androidx.compose.animation.expandVertically(), exit = androidx.compose.animation.shrinkVertically(),
            ) { com.relentless.music.ui.screens.OfflineBanner(R.string.offline_last_state) }
            Box(Modifier.weight(1f).then(if (online) Modifier.windowInsetsPadding(WindowInsets.statusBars) else Modifier)) {
                Crossfade(tab, animationSpec = tween(Motion.BASE, easing = Motion.EaseOut), label = "tabs") { t ->
                    when (t) {
                        0 -> HomeScreen(nav) { tab = 2 }
                        1 -> SearchScreen(nav)
                        2 -> LibraryScreen(nav)
                        3 -> DownloadsScreen(nav)
                        4 -> StatsScreen(nav)
                        else -> com.relentless.music.ui.screens.BoostScreen()
                    }
                }
                val top = stack.lastOrNull()?.let(Route::decode)
                if (top != null) {
                    // The page covers the tab under it: taps on its empty space must not reach that tab.
                    Box(
                        Modifier.fillMaxSize().background(Rl.colors.bg)
                            .clickable(androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {},
                    ) {
                        key(stack.size, top) {
                            when (top) {
                                is Route.Album -> CollectionScreen(top.id, album = true, nav)
                                is Route.Playlist -> CollectionScreen(top.id, album = false, nav)
                                is Route.Artist -> ArtistScreen(top.id, nav)
                                Route.Login -> LoginScreen(nav) { pickChannel ->
                                    stack.removeLastOrNull()
                                    if (pickChannel) stack.add(Route.Channels.encode())
                                }
                                Route.Channels -> ChannelScreen(nav)
                                Route.Settings -> SettingsScreen(nav)
                                is Route.Downloaded -> DownloadedGroupScreen(top.key, nav)
                            }
                        }
                    }
                }
            }
            UpdateBar()
            if (playing.song != null) MiniPlayer { opens++; playerOpen = true }
            TabBar(tabs, tab) { tab = it; stack.clear() }
        }
        NoticeHost(Modifier.align(Alignment.BottomCenter).padding(bottom = 140.dp))
        // Pages opened from over the player (its menu, Related) close it first.
        val overPlayer = remember { Nav(open = { playerOpen = false; stack.add(it.encode()) }, back = {}) }
        var launched by rememberSaveable { mutableStateOf(false) }
        val homeReady by AppGraph.homeReady.collectAsState()
        // Offline, Home won't load: don't hold the animation for it.
        if (!launched) LaunchLoader(ready = homeReady || !online) { launched = true }
        AnimatedVisibility(
            playerOpen,
            enter = slideInVertically(tween(Motion.SLOW, easing = Motion.EaseOut)) { it },
            exit = slideOutVertically(tween(Motion.SLOW, easing = Motion.EaseOut)) { it },
        ) {
            key(opens) { PlayerScreen({ playerOpen = false }, overPlayer) }
        }
        SongMenuSheet(overPlayer)
        com.relentless.music.ui.screens.CollectionMenuSheet()
    }
}

/**
 * A newer release from GitHub, offered in a slim bar (not a popup): What's new shows its notes, Download fetches it
 * (the bar shows the progress) and opens Android's installer; the cross hides it until the next start.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun UpdateBar() {
    val release by AppGraph.updater.available.collectAsState()
    val progress by AppGraph.updater.progress.collectAsState()
    val r = release
    val c = Rl.colors
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var failed by remember(r) { mutableStateOf(false) }
    var info by remember { mutableStateOf(false) }
    AnimatedVisibility(r != null, enter = androidx.compose.animation.expandVertically(), exit = androidx.compose.animation.shrinkVertically()) {
        val rel = r ?: return@AnimatedVisibility
        androidx.compose.foundation.layout.Column(
            Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth()
                .background(c.greenSoft, androidx.compose.foundation.shape.RoundedCornerShape(14.dp))
                .border(1.dp, c.greenBorder, androidx.compose.foundation.shape.RoundedCornerShape(14.dp)),
        ) {
            androidx.compose.foundation.layout.Row(
                Modifier.padding(start = 12.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                androidx.compose.material3.Icon(painterResource(R.drawable.ic_update), null, tint = c.greenDeep, modifier = Modifier.size(20.dp))
                androidx.compose.foundation.layout.Spacer(Modifier.size(8.dp))
                androidx.compose.material3.Text(
                    stringResource(if (failed) R.string.update_failed else R.string.update_bar, rel.version),
                    style = Rl.type.bodySm, color = if (failed) c.red else c.ink, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                )
                androidx.compose.material3.IconButton(onClick = { info = true }) {
                    androidx.compose.material3.Icon(painterResource(R.drawable.ic_info), stringResource(R.string.update_info), tint = c.inkMuted, modifier = Modifier.size(20.dp))
                }
                androidx.compose.material3.TextButton(enabled = progress == null, onClick = {
                    failed = false
                    scope.launch { runCatching { AppGraph.updater.install(rel) }.onFailure { failed = true } }
                }) { androidx.compose.material3.Text(stringResource(R.string.update_download), style = Rl.type.label, color = c.greenDeep) }
                androidx.compose.material3.IconButton(enabled = progress == null, onClick = AppGraph.updater::dismiss) {
                    androidx.compose.material3.Icon(painterResource(R.drawable.ic_close), stringResource(R.string.update_later), tint = c.inkMuted, modifier = Modifier.size(18.dp))
                }
            }
            progress?.let { p ->
                androidx.compose.material3.LinearProgressIndicator(
                    progress = { p }, color = c.greenDeep, trackColor = c.surfaceAlt,
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 10.dp).fillMaxWidth(),
                )
            }
        }
        if (info) androidx.compose.material3.ModalBottomSheet(onDismissRequest = { info = false }, containerColor = c.bg) {
            androidx.compose.foundation.layout.Column(
                Modifier.navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp)
                    .verticalScroll(androidx.compose.foundation.rememberScrollState()),
            ) {
                androidx.compose.material3.Text(stringResource(R.string.update_whats_new_title, rel.version), style = Rl.type.title, color = c.ink)
                androidx.compose.material3.Text(
                    stringResource(R.string.update_body, rel.version, AppGraph.updater.currentVersion),
                    style = Rl.type.bodySm, color = c.inkMuted, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                )
                // GitHub's notes are Markdown: shown as plain text, without the marks.
                androidx.compose.material3.Text(
                    rel.notes.lines().joinToString("\n") { it.replace(Regex("^#+\\s*"), "").replace("**", "").replace(Regex("^(\\s*)[-*] "), "$1• ") }.trim(),
                    style = Rl.type.body, color = c.ink,
                )
            }
        }
    }
}
