package com.relentless.music.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadNotificationHelper
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService
import androidx.media3.exoplayer.scheduler.Scheduler
import com.relentless.music.AppGraph
import com.relentless.music.R
import com.relentless.music.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import java.util.concurrent.Executors

private const val CHANNEL = "downloads"

/** A download's song and how far it got. [state] is one of Media3's Download.STATE_* values. */
data class DownloadEntry(val song: Song, val state: Int, val percent: Float, val bytes: Long) {
    val done: Boolean get() = state == Download.STATE_COMPLETED
    val active: Boolean get() = state == Download.STATE_QUEUED || state == Download.STATE_DOWNLOADING || state == Download.STATE_RESTARTING
    val failed: Boolean get() = state == Download.STATE_FAILED
}

/**
 * Offline songs: Media3 saves each song's stream into the download cache (never evicted), which the player reads
 * before the network. The song's details travel inside the download, so the list needs no database.
 */
@OptIn(UnstableApi::class)
class Downloads(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private var poll: Job? = null

    val manager: DownloadManager = DownloadManager(
        context, AppGraph.databaseProvider, AppGraph.downloadCache, AppGraph.streamSource(), Executors.newFixedThreadPool(3),
    ).apply {
        maxParallelDownloads = 3
        minRetryCount = 3
    }

    private val _all = MutableStateFlow<Map<String, DownloadEntry>>(emptyMap())
    val all: StateFlow<Map<String, DownloadEntry>> = _all

    init {
        manager.addListener(object : DownloadManager.Listener {
            override fun onInitialized(downloadManager: DownloadManager) = loadAll()
            override fun onDownloadChanged(downloadManager: DownloadManager, download: Download, finalException: Exception?) {
                entry(download)?.let { _all.value = _all.value + (it.song.id to it) }
                pollWhileActive()
            }
            override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) {
                _all.value = _all.value - download.request.id
            }
        })
        loadAll()
        // Covers of everything saved are kept too: new downloads, and older ones the next time there's a connection.
        scope.launch {
            combine(AppGraph.network.online, _all, AppGraph.saved.all) { online, all, saved ->
                if (online) (all.values.map { it.song.thumbnail } + saved.map { it.thumbnail }).filterNotNull().distinct() else emptyList()
            }.distinctUntilChanged().collect { withContext(Dispatchers.IO) { Covers.keep(it) } }
        }
    }

    private fun entry(d: Download): DownloadEntry? {
        val song = runCatching { json.decodeFromString<Song>(String(d.request.data)) }.getOrNull() ?: return null
        return DownloadEntry(song, d.state, d.percentDownloaded.coerceAtLeast(0f), d.bytesDownloaded)
    }

    /** Everything saved, read from the index off the main thread; changes after that come one download at a time. */
    private fun loadAll() {
        scope.launch {
            val saved = withContext(Dispatchers.IO) {
                val out = LinkedHashMap<String, DownloadEntry>()
                runCatching { manager.downloadIndex.getDownloads().use { c -> while (c.moveToNext()) entry(c.download)?.let { out[it.song.id] = it } } }
                out
            }
            manager.currentDownloads.forEach { d -> entry(d)?.let { saved[it.song.id] = it } }
            // Anything that changed while the index was read keeps its newer state.
            _all.value = saved + _all.value
            pollWhileActive()
        }
    }

    /** Progress isn't announced as it goes: while anything downloads, it's read twice a second. */
    private fun pollWhileActive() {
        if (poll?.isActive == true || _all.value.values.none { it.active }) return
        poll = scope.launch {
            while (isActive && _all.value.values.any { it.active }) { delay(500); refreshProgress() }
        }
    }

    /**
     * How far a saved playlist or album has got, or null if none of it is saved. It's [finished] once nothing in it is
     * still on its way, even if some songs failed: those show inside it, to retry.
     */
    data class Progress(val done: Int, val failed: Int, val fraction: Float, val finished: Boolean)

    fun progressOf(songIds: List<String>): Progress? {
        if (songIds.isEmpty()) return null
        val all = _all.value
        val entries = songIds.mapNotNull { all[it] }
        if (entries.isEmpty()) return null
        val frac = songIds.sumOf { id -> all[id]?.let { if (it.done) 100.0 else it.percent.toDouble() } ?: 0.0 } / (songIds.size * 100.0)
        return Progress(entries.count { it.done }, entries.count { it.failed }, frac.toFloat().coerceIn(0f, 1f), entries.none { it.active })
    }

    private fun refreshProgress() {
        val now = manager.currentDownloads.mapNotNull(::entry).filter { _all.value[it.song.id] != it }
        if (now.isNotEmpty()) _all.value = _all.value + now.associateBy { it.song.id }
    }

    /**
     * Saves [song] for offline. One already saved, or on its way, is left alone: a playlist sharing songs with one
     * downloaded before only fetches the songs it doesn't have yet.
     */
    fun download(song: Song) {
        if (song.isLocal) return
        _all.value[song.id]?.let { if (it.done || it.active) return }
        start(song)
    }

    private fun start(song: Song) {
        val request = DownloadRequest.Builder(song.id, AppGraph.songUri(song.id))
            .setCustomCacheKey(song.id)
            .setData(json.encodeToString(Song.serializer(), song).toByteArray())
            .build()
        DownloadService.sendAddDownload(context, RelDownloadService::class.java, request, false)
    }

    fun remove(id: String) = DownloadService.sendRemoveDownload(context, RelDownloadService::class.java, id, false)

    /**
     * Stops a playlist or album part way. Songs already saved stay; with none saved, it leaves Downloads altogether.
     * A song another saved list also has is left to carry on.
     */
    fun cancel(collectionId: String) {
        val key = collectionId.removePrefix("VL")
        val lists = AppGraph.saved.all.value
        val mine = lists.firstOrNull { it.id.removePrefix("VL") == key } ?: return
        val shared = lists.filter { it.id != mine.id }.flatMap { it.songIds }.toSet()
        val saved = mine.songIds.filter { _all.value[it]?.done == true }.toSet()
        mine.songIds.filter { it !in saved && it !in shared }.forEach(::remove)
        if (saved.isEmpty()) AppGraph.saved.remove(mine.id)
    }

    /** Tries a failed download again (with a fresh link). */
    fun retry(song: Song) {
        AppGraph.streams.invalidate(song.id)
        start(song)
    }
}

/** Runs the downloads with a progress notification, so they go on with the app closed. */
@OptIn(UnstableApi::class)
class RelDownloadService : DownloadService(2, DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL) {
    override fun getDownloadManager(): DownloadManager {
        ensureChannel(this)
        return AppGraph.downloads.manager
    }

    override fun getScheduler(): Scheduler? = null

    override fun getForegroundNotification(downloads: MutableList<Download>, notMetRequirements: Int): Notification {
        // How many songs are still to come: it counts down as each one is saved.
        val left = downloads.count { it.state == Download.STATE_QUEUED || it.state == Download.STATE_DOWNLOADING || it.state == Download.STATE_RESTARTING }
        val open = android.app.PendingIntent.getActivity(
            this, 0, android.content.Intent(this, com.relentless.music.MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP),
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return DownloadNotificationHelper(this, CHANNEL).buildProgressNotification(
            this, R.drawable.ic_download, open, if (left > 0) resources.getQuantityString(R.plurals.songs_left, left, left) else null, downloads, notMetRequirements,
        )
    }

    companion object {
        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = context.getSystemService(NotificationManager::class.java)
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(NotificationChannel(CHANNEL, context.getString(R.string.downloads_title), NotificationManager.IMPORTANCE_LOW))
            }
        }
    }
}
