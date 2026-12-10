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
    val playing by AppGraph.player.state.collectAsState()
    val nav = remember { Nav(open = { stack.add(it.encode()) }, back = { stack.removeLastOrNull() }) }
    val tabs = listOf(
        TabItem(stringResource(R.string.tab_home), R.drawable.ic_home),
        TabItem(stringResource(R.string.tab_search), R.drawable.ic_search),
        TabItem(stringResource(R.string.tab_library), R.drawable.ic_library),
        TabItem(stringResource(R.string.tab_downloads), R.drawable.ic_download),
        TabItem(stringResource(R.string.tab_stats), R.drawable.ic_stats),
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
            Box(Modifier.weight(1f).windowInsetsPadding(WindowInsets.statusBars)) {
                Crossfade(tab, animationSpec = tween(Motion.BASE, easing = Motion.EaseOut), label = "tabs") { t ->
                    when (t) {
                        0 -> HomeScreen(nav)
                        1 -> SearchScreen(nav)
                        2 -> LibraryScreen(nav)
                        3 -> DownloadsScreen(nav)
                        else -> StatsScreen(nav)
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
            if (playing.song != null) MiniPlayer { playerOpen = true }
            TabBar(tabs, tab) { tab = it; stack.clear() }
        }
        NoticeHost(Modifier.align(Alignment.BottomCenter).padding(bottom = 140.dp))
        // Pages opened from over the player (its menu, Related) close it first.
        val overPlayer = remember { Nav(open = { playerOpen = false; stack.add(it.encode()) }, back = {}) }
        var launched by rememberSaveable { mutableStateOf(false) }
        val homeReady by AppGraph.homeReady.collectAsState()
        if (!launched) LaunchLoader(ready = homeReady) { launched = true }
        AnimatedVisibility(
            playerOpen,
            enter = slideInVertically(tween(Motion.SLOW, easing = Motion.EaseOut)) { it },
            exit = slideOutVertically(tween(Motion.SLOW, easing = Motion.EaseOut)) { it },
        ) {
            PlayerScreen({ playerOpen = false }, overPlayer)
        }
        SongMenuSheet(overPlayer)
        if (launched) UpdatePrompt()
    }
}

/** Offers a newer release from GitHub: Update downloads it (with progress) and opens Android's installer. */
@Composable
private fun UpdatePrompt() {
    val release by AppGraph.updater.available.collectAsState()
    val progress by AppGraph.updater.progress.collectAsState()
    val r = release ?: return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var failed by remember(r) { mutableStateOf(false) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = { if (progress == null) AppGraph.updater.dismiss() },
        title = { androidx.compose.material3.Text(stringResource(R.string.update_title), style = Rl.type.title) },
        text = {
            androidx.compose.foundation.layout.Column {
                androidx.compose.material3.Text(stringResource(R.string.update_body, r.version, AppGraph.updater.currentVersion), style = Rl.type.body)
                val p = progress
                if (p != null) {
                    androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 12.dp))
                    androidx.compose.material3.Text(stringResource(R.string.update_downloading), style = Rl.type.bodySm, color = Rl.colors.inkMuted)
                    androidx.compose.material3.LinearProgressIndicator(progress = { p }, modifier = Modifier.padding(top = 8.dp).fillMaxWidth(), color = Rl.colors.greenDeep, trackColor = Rl.colors.surfaceAlt)
                }
                if (failed) androidx.compose.material3.Text(stringResource(R.string.update_failed), style = Rl.type.bodySm, color = Rl.colors.red, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(enabled = progress == null, onClick = {
                failed = false
                scope.launch { runCatching { AppGraph.updater.install(r) }.onFailure { failed = true } }
            }) { androidx.compose.material3.Text(stringResource(R.string.update_now)) }
        },
        dismissButton = {
            androidx.compose.material3.TextButton(enabled = progress == null, onClick = AppGraph.updater::dismiss) {
                androidx.compose.material3.Text(stringResource(R.string.update_later))
            }
        },
        containerColor = Rl.colors.bg,
    )
}
