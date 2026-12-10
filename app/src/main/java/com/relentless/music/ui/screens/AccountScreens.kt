// Sign-in adapted from Prism (https://github.com/Yigder/Prism), GPL-3.0-or-later.
package com.relentless.music.ui.screens

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.model.YtChannel
import com.relentless.music.ui.Nav
import com.relentless.music.ui.components.Artwork
import com.relentless.music.ui.components.FailedState
import com.relentless.music.ui.components.Load
import com.relentless.music.ui.components.SectionHeader
import com.relentless.music.ui.components.TopBar
import com.relentless.music.ui.components.rememberLoad
import com.relentless.music.ui.theme.Rl
import com.relentless.music.ui.theme.Space
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Google's own sign-in page in a web view. The app never sees the password: once YouTube's session cookies exist,
 * they're kept and the page closes. Then the channel picker opens when the account has more than one channel.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(nav: Nav, onSignedIn: (pickChannel: Boolean) -> Unit) {
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(0f) }
    var finishing by remember { mutableStateOf(false) }

    fun complete(cookie: String) {
        if (finishing) return
        finishing = true
        scope.launch {
            CookieManager.getInstance().flush()
            val (visitor, dataSync) = withTimeoutOrNull(10_000) { AppGraph.innerTube.sessionInfo(cookie) } ?: (null to null)
            AppGraph.accounts.signIn(cookie, visitor.orEmpty(), dataSync.orEmpty())
            val channels = withTimeoutOrNull(15_000) { runCatching { AppGraph.ytm.channels() }.getOrNull() }.orEmpty()
            if (channels.size == 1) AppGraph.accounts.chooseChannel(channels[0].authUser, channels[0].dataSyncId)
            refreshProfile()
            onSignedIn(channels.size > 1)
        }
    }

    fun checkCookies() {
        if (finishing) return
        val cm = CookieManager.getInstance()
        val cookie = cm.getCookie("https://music.youtube.com") ?: return
        if (cookie.contains("SAPISID=") || cookie.contains("__Secure-3PAPISID=")) complete(cookie)
    }

    LaunchedEffect(Unit) {
        while (isActive && !finishing) { checkCookies(); delay(500) }
    }

    Column(Modifier.fillMaxSize().background(Rl.colors.bg)) {
        TopBar(stringResource(R.string.login_title), nav.back)
        if (finishing) {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Rl.colors.greenDeep, trackColor = Rl.colors.surfaceAlt)
                Spacer(Modifier.height(Space.md))
                Text(stringResource(R.string.login_finishing), style = Rl.type.titleSm, color = Rl.colors.ink)
            }
            return@Column
        }
        if (progress < 1f) LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth().height(2.dp), color = Rl.colors.green, trackColor = Rl.colors.surfaceAlt)
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.stopLoading(); it.destroy() },
            factory = { ctx ->
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // Google refuses sign-in from user agents marked as embedded web views.
                    settings.userAgentString = settings.userAgentString.replace("; wv", "")
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webChromeClient = object : android.webkit.WebChromeClient() {
                        override fun onProgressChanged(view: WebView, newProgress: Int) { progress = newProgress / 100f }
                    }
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            checkCookies()
                            // App links (intent://, vnd.youtube://) would dead-end: stay on YouTube Music instead.
                            val scheme = request.url.scheme ?: return false
                            if (scheme != "http" && scheme != "https") { view.loadUrl("https://music.youtube.com/"); return true }
                            return false
                        }

                        override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) = checkCookies()

                        override fun onPageFinished(view: WebView, url: String) {
                            checkCookies()
                            if (finishing) return
                            // Signed in but left on youtube.com's home or Google's account page: hop to Music so its
                            // session cookies get set. Only those pages: Google's in-between pages (recovery, "protect
                            // your account") must finish first.
                            val cm = CookieManager.getInstance()
                            val host = android.net.Uri.parse(url).host.orEmpty()
                            val strayYouTube = host.endsWith("youtube.com") && host != "music.youtube.com" &&
                                cm.getCookie("https://www.youtube.com")?.contains("SID=") == true
                            val strayGoogle = (host == "myaccount.google.com" || host == "www.google.com") &&
                                cm.getCookie("https://accounts.google.com")?.contains("SID=") == true
                            if (strayYouTube || strayGoogle) view.loadUrl("https://music.youtube.com/")
                        }
                    }
                    loadUrl("https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fmusic.youtube.com%2F&service=youtube&passive=true")
                }
            },
        )
    }
}

/** Reads the name and picture of the channel in use. */
suspend fun refreshProfile() {
    withTimeoutOrNull(15_000) { runCatching { AppGraph.ytm.accountInfo() }.getOrNull() }
        ?.let { AppGraph.accounts.setProfile(it.name, it.email, it.avatar) }
}

/** Every channel of every Google account in the session; the one picked is what requests act as. */
@Composable
fun ChannelScreen(nav: Nav) {
    val account by AppGraph.accounts.state.collectAsState()
    val scope = rememberCoroutineScope()
    val load = rememberLoad("channels:${account.cookie.hashCode()}") { AppGraph.ytm.channels() }
    Column(Modifier.fillMaxSize().background(Rl.colors.bg)) {
        TopBar(stringResource(R.string.channels_title), nav.back)
        SectionHeader(stringResource(R.string.channels_title), stringResource(R.string.channels_body), Modifier.padding(horizontal = Space.md, vertical = Space.xs))
        when (val s = load.state) {
            Load.Loading -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Rl.colors.greenDeep, trackColor = Rl.colors.surfaceAlt)
                Spacer(Modifier.height(Space.md))
                Text(stringResource(R.string.channels_loading), style = Rl.type.bodySm, color = Rl.colors.inkMuted)
            }
            is Load.Failed -> FailedState(s, load::reload)
            is Load.Ready<List<YtChannel>> -> LazyColumn(Modifier.fillMaxSize()) {
                items(s.value, key = { "${it.authUser}:${it.dataSyncId}" }) { ch ->
                    val selected = account.channelChosen && ch.authUser == account.authUser && ch.dataSyncId == account.dataSyncId
                    ChannelRow(ch, selected) {
                        AppGraph.accounts.chooseChannel(ch.authUser, ch.dataSyncId)
                        scope.launch { refreshProfile() }
                        nav.back()
                    }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(ch: YtChannel, selected: Boolean, onClick: () -> Unit) {
    val c = Rl.colors
    Row(
        Modifier.fillMaxWidth().heightIn(min = 64.dp).background(if (selected) c.greenSoft else c.bg).clickable(onClick = onClick)
            .padding(horizontal = Space.md, vertical = Space.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Artwork(ch.avatar, 44.dp, shape = CircleShape)
        Spacer(Modifier.width(Space.sm))
        Column(Modifier.weight(1f)) {
            Text(ch.name, style = Rl.type.titleSm, color = if (selected) c.greenText else c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            listOfNotNull(ch.byline, ch.email).distinct().joinToString(" · ").takeIf { it.isNotBlank() }?.let {
                Text(it, style = Rl.type.bodySm, color = c.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected) Icon(painterResource(R.drawable.ic_check), null, tint = c.greenDeep, modifier = Modifier.size(20.dp))
    }
}

/**
 * Signs out of the app and of the sign-in page inside it: its cookies, site storage, cache and saved form entries go
 * too, so the next sign-in starts at Google's empty form instead of quietly reusing the old session.
 */
fun signOutEverywhere(context: android.content.Context) {
    AppGraph.accounts.signOut()
    val cookies = CookieManager.getInstance()
    cookies.removeAllCookies { cookies.flush() }
    cookies.removeSessionCookies(null)
    android.webkit.WebStorage.getInstance().deleteAllData()
    runCatching {
        android.webkit.WebView(context).apply { clearCache(true); clearFormData(); clearHistory(); destroy() }
    }
    @Suppress("DEPRECATION") android.webkit.WebViewDatabase.getInstance(context).run { clearFormData(); clearHttpAuthUsernamePassword() }
}
