package com.relentless.music

import android.app.Application
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.NoOpCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import com.relentless.music.data.account.AccountStore
import com.relentless.music.data.lyrics.LyricsRepository
import com.relentless.music.data.stream.ChunkedStreams
import com.relentless.music.data.stream.StreamResolver
import com.relentless.music.data.yt.InnerTube
import com.relentless.music.data.yt.YouTubeMusic
import com.relentless.music.download.Downloads
import com.relentless.music.playback.PlayerConnection
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.async

class App : Application(), coil3.SingletonImageLoader.Factory {
    /** A downloaded cover is read from the phone, whatever size is asked for. */
    override fun newImageLoader(context: coil3.PlatformContext): coil3.ImageLoader =
        coil3.ImageLoader.Builder(context)
            .components { add(coil3.map.Mapper<String, File> { data, _ -> com.relentless.music.download.Covers.saved(data) }) }
            .build()

    override fun onCreate() {
        super.onCreate()
        AppGraph.app = this
    }
}

/** The app's long-lived parts, made on first use. */
@OptIn(UnstableApi::class)
object AppGraph {
    lateinit var app: Application

    /** A song's address inside the app: resolved to a real stream link only when its bytes aren't saved. */
    fun songUri(videoId: String): Uri = Uri.parse("relentless://song/$videoId")

    val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            // A refused stream link (expired, or from another network) is dropped, so the retry gets a fresh one.
            .addInterceptor { chain ->
                val resp = chain.proceed(chain.request())
                if (resp.code == 403 && chain.request().url.host.endsWith("googlevideo.com")) streams.invalidateUrl(chain.request().url.toString())
                resp
            }
            // Long stream reads in full-speed pieces (the servers slow open-ended reads to playback speed).
            .addInterceptor(ChunkedStreams({ http }))
            .build()
    }
    val accounts by lazy { AccountStore(app) }
    val settings by lazy { com.relentless.music.data.settings.SettingsStore(app) }
    val network by lazy { com.relentless.music.data.NetworkState(app) }
    val history by lazy { com.relentless.music.data.history.History(File(app.filesDir, "history.jsonl")) }
    val searchHistory by lazy { com.relentless.music.data.local.SearchHistory(app) }
    val saved by lazy { com.relentless.music.data.library.SavedCollections(app) }
    val played by lazy { com.relentless.music.data.library.PlayedCollections(app) }

    /** Work that must finish even when the page that started it is closed (saving playlist edits). */
    val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
    /** Playlist edits go to YouTube one at a time, in order: a move names the song after it, so order matters. */
    val playlistEdits = kotlinx.coroutines.sync.Mutex()
    val innerTube by lazy {
        InnerTube(http, accounts, com.relentless.music.data.yt.ResponseCache(File(app.filesDir, "pages")), isOnline = { network.online.value })
    }
    val ytm by lazy { YouTubeMusic(innerTube) }
    val streams by lazy {
        StreamResolver(innerTube, http, solver = com.relentless.music.data.stream.PlayerJsSolver(app, http), onFormatChanged = { id ->
            runCatching { playCache.removeResource(id) }
            // A download half-saved in the old format starts over (a finished one is never re-fetched).
            if (downloads.all.value[id]?.done != true) runCatching { downloadCache.removeResource(id) }
        }, dataSaver = { settings.current.dataSaver }, formats = app.getSharedPreferences("stream_formats", android.content.Context.MODE_PRIVATE))
    }
    val lyrics by lazy { LyricsRepository(ytm, http, File(app.filesDir, "lyrics")) }

    val databaseProvider by lazy { StandaloneDatabaseProvider(app) }
    /** Songs played recently, so replays and seeks don't download again. Oldest go first past 512 MB. */
    val playCache by lazy { SimpleCache(File(app.cacheDir, "play"), LeastRecentlyUsedCacheEvictor(512L shl 20), databaseProvider) }
    /** Downloaded songs: never evicted. */
    val downloadCache by lazy { SimpleCache(File(app.filesDir, "downloads"), NoOpCacheEvictor(), databaseProvider) }

    /** Network reads, with relentless://song/<id> turned into the song's stream link at the last moment. */
    fun streamSource(): DataSource.Factory =
        ResolvingDataSource.Factory(OkHttpDataSource.Factory(http).setUserAgent(InnerTube.USER_AGENT)) { spec -> resolve(spec) }

    private fun resolve(spec: DataSpec): DataSpec {
        if (spec.uri.scheme != "relentless") return spec
        val id = spec.uri.lastPathSegment ?: return spec
        return spec.withUri(Uri.parse(streams.resolve(id).url))
    }

    /** What the player reads: a download first, then the play cache, then the network (which fills the play cache). */
    fun playerSource(): DataSource.Factory {
        val cached = CacheDataSource.Factory()
            .setCache(playCache)
            .setUpstreamDataSourceFactory(streamSource())
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        return CacheDataSource.Factory()
            .setCache(downloadCache)
            .setUpstreamDataSourceFactory(cached)
            .setCacheWriteDataSinkFactory(null)
    }

    /** True once Home has its first page (or gave up): the launch animation then settles and fades. */
    val homeReady = kotlinx.coroutines.flow.MutableStateFlow(false)

    /** Home's first page, asked for the moment the app opens so it loads under the launch animation. Taken once. */
    private var homePrefetch: kotlinx.coroutines.Deferred<com.relentless.music.data.model.HomeFeed>? = null

    fun prefetchHome() {
        if (homePrefetch != null || homeReady.value) return
        homePrefetch = scope.async {
            val feed = ytm.home()
            warmCovers(feed)
            feed
        }
    }

    /** Home's first page: the one already on its way if there is one, else asked for now. */
    suspend fun homeFirstPage(): com.relentless.music.data.model.HomeFeed {
        val pending = homePrefetch.also { homePrefetch = null }
        return pending?.let { runCatching { it.await() }.getOrNull() } ?: ytm.home().also { warmCovers(it) }
    }

    /**
     * Loads the covers of Home's top shelves into the image cache (for up to 0.8 s), so they are there when the
     * launch animation fades instead of popping in after it.
     */
    private suspend fun warmCovers(feed: com.relentless.music.data.model.HomeFeed) {
        val loader = coil3.SingletonImageLoader.get(app)
        val urls = feed.shelves.take(3).flatMap { shelf ->
            shelf.items.take(if (shelf.rows) 8 else 4).mapNotNull { com.relentless.music.playback.hiRes(it.thumbnail, if (shelf.rows) 226 else 360) }
        }
        kotlinx.coroutines.withTimeoutOrNull(800) {
            kotlinx.coroutines.coroutineScope {
                urls.map { u -> async { runCatching { loader.execute(coil3.request.ImageRequest.Builder(app).data(u).build()) } } }.forEach { it.await() }
            }
        }
    }

    val downloads by lazy { Downloads(app) }
    val player by lazy { PlayerConnection(app) }
    val local by lazy { com.relentless.music.data.local.LocalMusic(app) }
    val updater by lazy { com.relentless.music.update.Updater(app) }
}
