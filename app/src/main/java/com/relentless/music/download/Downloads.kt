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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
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
            override fun onInitialized(downloadManager: DownloadManager) = refresh()
            override fun onDownloadChanged(downloadManager: DownloadManager, download: Download, finalException: Exception?) = refresh()
            override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) = refresh()
        })
        refresh()
    }

    private fun entry(d: Download): DownloadEntry? {
        val song = runCatching { json.decodeFromString<Song>(String(d.request.data)) }.getOrNull() ?: return null
        return DownloadEntry(song, d.state, d.percentDownloaded.coerceAtLeast(0f), d.bytesDownloaded)
    }

    private fun refresh() {
        // Everything saved, newest progress on top for the ones under way.
        val out = LinkedHashMap<String, DownloadEntry>()
        manager.downloadIndex.getDownloads().use { c -> while (c.moveToNext()) entry(c.download)?.let { out[it.song.id] = it } }
        manager.currentDownloads.forEach { d -> entry(d)?.let { out[it.song.id] = it } }
        _all.value = out
        // Progress isn't announced as it goes: while anything downloads, it's read twice a second.
        if (_all.value.values.any { it.active }) {
            if (poll?.isActive != true) poll = scope.launch {
                while (isActive && _all.value.values.any { it.active }) { delay(500); refreshProgress() }
            }
        }
    }

    /** How far a saved playlist or album has got: songs done and the whole as 0..1, or null if none of it is saved. */
    fun progressOf(songIds: List<String>): Pair<Int, Float>? {
        if (songIds.isEmpty()) return null
        val entries = songIds.mapNotNull { _all.value[it] }
        if (entries.isEmpty()) return null
        val done = entries.count { it.done }
        val frac = songIds.sumOf { id -> _all.value[id]?.let { if (it.done) 100.0 else it.percent.toDouble() } ?: 0.0 } / (songIds.size * 100.0)
        return done to frac.toFloat().coerceIn(0f, 1f)
    }

    private fun refreshProgress() {
        val now = manager.currentDownloads.mapNotNull(::entry).associateBy { it.song.id }
        if (now.isNotEmpty()) _all.value = _all.value + now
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

    override fun getForegroundNotification(downloads: MutableList<Download>, notMetRequirements: Int): Notification =
        DownloadNotificationHelper(this, CHANNEL).buildProgressNotification(
            this, R.drawable.ic_download, null, null, downloads, notMetRequirements,
        )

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
