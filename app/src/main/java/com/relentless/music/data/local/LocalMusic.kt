package com.relentless.music.data.local

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import com.relentless.music.data.model.AlbumRef
import com.relentless.music.data.model.ArtistRef
import com.relentless.music.data.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext

/**
 * The music files on this phone, from the system's media library. They play straight from the file and work with no
 * connection; their ids are "local:" + the library's id, so they never reach YouTube.
 */
class LocalMusic(private val context: Context) {
    private val _songs = MutableStateFlow<List<Song>?>(null)
    /** Null until read (or while reading isn't allowed). */
    val songs: StateFlow<List<Song>?> = _songs

    val permission: String =
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

    fun allowed(): Boolean = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun uriOf(song: Song): Uri =
        ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, song.id.removePrefix(Song.LOCAL).toLong())

    /** Reads the library again: songs marked as music, at least 30 s long, newest first. */
    suspend fun refresh() {
        if (!allowed()) return
        _songs.value = withContext(Dispatchers.IO) { runCatching { query() }.getOrDefault(emptyList()) }
    }

    private fun query(): List<Song> {
        val cols = arrayOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DURATION,
        )
        val out = mutableListOf<Song>()
        context.contentResolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols,
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 AND ${MediaStore.Audio.Media.DURATION} >= 30000", null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC",
        )?.use { c ->
            while (c.moveToNext()) {
                val artist = c.getString(2)?.takeIf { it.isNotBlank() && it != MediaStore.UNKNOWN_STRING }
                val albumId = c.getLong(4)
                out += Song(
                    id = Song.LOCAL + c.getLong(0),
                    title = c.getString(1).orEmpty(),
                    artists = listOfNotNull(artist?.let { ArtistRef(it) }),
                    album = c.getString(3)?.takeIf { it.isNotBlank() }?.let { AlbumRef(it, "local-album:$albumId") },
                    durationSec = (c.getLong(5) / 1000).toInt(),
                    thumbnail = "content://media/external/audio/albumart/$albumId",
                )
            }
        }
        return out
    }
}

/** Songs whose title, artist or album contain every word of [query] (any case): the offline search. */
fun List<Song>.matching(query: String): List<Song> {
    val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return this
    return filter { s ->
        val hay = "${s.title} ${s.artistText} ${s.album?.title.orEmpty()}".lowercase()
        words.all { it in hay }
    }
}
