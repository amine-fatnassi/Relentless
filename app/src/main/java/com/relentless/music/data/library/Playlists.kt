package com.relentless.music.data.library

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import com.relentless.music.AppGraph
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock

/**
 * Changes to the channel's playlists. Pages stay loaded while the app is open, so each change is counted here and the
 * pages showing it fetch themselves again.
 */
object Playlists {
    private val versions = mutableStateMapOf<String, Int>()
    /** Deleted since the app started: hidden at once, even if YouTube still lists them for a moment. */
    val deleted = mutableStateListOf<String>()

    private fun key(id: String) = id.removePrefix("VL")
    fun version(id: String): Int = versions[key(id)] ?: 0
    /** Counts every change: for the lists of playlists. */
    val listVersion: Int get() = versions[""] ?: 0

    private fun bump(id: String) {
        versions[key(id)] = version(id) + 1
        versions[""] = listVersion + 1
    }

    /** YouTube can answer with the old page for a moment after a change, so it's fetched a second time a bit later. */
    private fun changed(id: String) {
        bump(id)
        AppGraph.scope.launch { delay(3_000); bump(id) }
    }

    suspend fun add(playlistId: String, videoIds: List<String>) {
        AppGraph.playlistEdits.withLock { AppGraph.ytm.addToPlaylist(playlistId, videoIds) }
        changed(playlistId)
    }

    suspend fun create(title: String, videoIds: List<String> = emptyList()) {
        val id = AppGraph.playlistEdits.withLock { AppGraph.ytm.createPlaylist(title, videoIds) }
        changed(id)
    }

    /** Saves someone else's playlist or album to the library, or takes it out again. */
    suspend fun setInLibrary(libraryId: String, save: Boolean) {
        AppGraph.playlistEdits.withLock {
            if (save) AppGraph.ytm.addToLibrary(libraryId) else AppGraph.ytm.removeFromLibrary(libraryId)
        }
        if (save) deleted -= key(libraryId)
        changed("") // only the library's lists: the page already shows the change
    }

    /**
     * Deletes the channel's own playlist for good; someone else's only leaves the library. Songs already downloaded
     * stay on the phone.
     */
    suspend fun delete(playlistId: String) {
        val id = key(playlistId)
        AppGraph.playlistEdits.withLock {
            if (AppGraph.ytm.playlist(id, maxPages = 1).owned) AppGraph.ytm.deletePlaylist(id)
            else AppGraph.ytm.removeFromLibrary(id)
        }
        deleted += id
        AppGraph.saved.all.value.firstOrNull { key(it.id) == id }?.let {
            AppGraph.downloads.cancel(it.id)
            AppGraph.saved.remove(it.id)
        }
        changed(id)
    }

    /** Saves a playlist or album and all its songs for offline. */
    fun download(id: String, album: Boolean, page: com.relentless.music.data.model.CollectionPage) {
        page.songs.forEach(AppGraph.downloads::download)
        AppGraph.saved.save(SavedCollection(id, album, page.title, page.subtitle, page.thumbnail, page.songs.map { it.id }, System.currentTimeMillis()))
    }
}
