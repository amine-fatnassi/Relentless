package com.relentless.music.data.model

import kotlinx.serialization.Serializable

@Serializable
data class ArtistRef(val name: String, val id: String? = null)

@Serializable
data class AlbumRef(val title: String, val id: String? = null)

/** One playable YouTube Music song or video. */
@Serializable
data class Song(
    val id: String,
    val title: String,
    val artists: List<ArtistRef> = emptyList(),
    val album: AlbumRef? = null,
    val durationSec: Int = 0,
    val thumbnail: String? = null,
    val isVideo: Boolean = false,
    val explicit: Boolean = false,
) {
    val artistText: String get() = artists.joinToString(", ") { it.name }
    /** A music file on this phone ([LOCAL] + its MediaStore id), not a YouTube song. */
    val isLocal: Boolean get() = id.startsWith(LOCAL)

    companion object { const val LOCAL = "local:" }
}

/** Anything a shelf, search or library list can show. */
sealed interface BrowseItem {
    val id: String
    val title: String
    val subtitle: String
    val thumbnail: String?
}

data class SongItem(val song: Song) : BrowseItem {
    override val id get() = song.id
    override val title get() = song.title
    override val subtitle get() = song.artistText
    override val thumbnail get() = song.thumbnail
}

data class AlbumItem(
    override val id: String, override val title: String, override val subtitle: String, override val thumbnail: String?,
) : BrowseItem

/** A playlist, or a radio/mix ([isMix]) that is played rather than opened as a page. */
data class PlaylistItem(
    override val id: String, override val title: String, override val subtitle: String, override val thumbnail: String?,
    val isMix: Boolean = false, val seedVideoId: String? = null, val params: String? = null,
) : BrowseItem

data class ArtistItem(
    override val id: String, override val title: String, override val subtitle: String, override val thumbnail: String?,
) : BrowseItem

/** [more] is the page its header leads to: the same in every language, unlike [title]. */
data class Shelf(val title: String, val items: List<BrowseItem>, val rows: Boolean = false, val more: String? = null)

data class HomeFeed(val shelves: List<Shelf>, val continuation: String?)

/** An album or playlist page. [playlistId] plays the whole thing as YouTube orders it. */
data class CollectionPage(
    val id: String,
    val title: String,
    val subtitle: String,
    val thumbnail: String?,
    val songs: List<Song>,
    val playlistId: String? = null,
    /** The signed-in channel's own playlist: songs can be added to it. */
    val owned: Boolean = false,
    /** A playlist's entry ids by song: what YouTube needs to move or remove that song (playlists only). */
    val setIds: Map<String, String> = emptyMap(),
    /** Someone else's playlist or album that can be saved: the id YouTube saves it by (null when it can't be). */
    val libraryId: String? = null,
    val inLibrary: Boolean = false,
)

/** An artist page: their top songs and the shelves under them (albums, singles, videos…). */
data class ArtistPage(val id: String, val name: String, val thumbnail: String?, val songs: List<Song>, val shelves: List<Shelf>)

/** What the "next" endpoint gives for a song: the queue (radio) and where its lyrics live. */
data class NextResult(val songs: List<Song>, val continuation: String?, val lyricsBrowseId: String?, val relatedId: String? = null)

data class AccountInfo(val name: String, val email: String?, val avatar: String?)

/**
 * A channel the signed-in session can act as: a Google account's own channel or one of its brand accounts.
 * [authUser] picks the Google account in the session, [dataSyncId] the channel ("brand||user", or "user||").
 */
data class YtChannel(
    val name: String,
    val byline: String?,
    val email: String?,
    val avatar: String?,
    val authUser: Int,
    val dataSyncId: String,
)

/** "3:45" or "1:02:03" to seconds; 0 when unreadable. */
fun parseDuration(text: String?): Int {
    if (text.isNullOrBlank()) return 0
    val parts = text.trim().split(':').map { it.toIntOrNull() ?: return 0 }
    return parts.fold(0) { acc, p -> acc * 60 + p }
}

fun formatDuration(sec: Long): String {
    if (sec < 0) return "0:00"
    val h = sec / 3600
    val m = sec % 3600 / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
