package com.relentless.music.ui

import com.relentless.music.AppGraph
import com.relentless.music.data.model.AlbumItem
import com.relentless.music.data.model.ArtistItem
import com.relentless.music.data.model.BrowseItem
import com.relentless.music.data.model.PlaylistItem
import com.relentless.music.data.model.SongItem

/** Pages opened over the tabs. Encoded as text so the stack survives rotation. */
sealed interface Route {
    data class Album(val id: String) : Route
    data class Playlist(val id: String) : Route
    data class Artist(val id: String) : Route
    data object Login : Route
    data object Channels : Route
    data object Settings : Route
    /** A downloaded playlist, album or artist ("playlist:<id>", "album:<id>", "artist:<id>"), shown from saved songs. */
    data class Downloaded(val key: String) : Route

    fun encode(): String = when (this) {
        is Album -> "album:$id"
        is Playlist -> "playlist:$id"
        is Artist -> "artist:$id"
        Login -> "login"
        Channels -> "channels"
        Settings -> "settings"
        is Downloaded -> "downloaded:$key"
    }

    companion object {
        fun decode(s: String): Route? = when {
            s.startsWith("album:") -> Album(s.removePrefix("album:"))
            s.startsWith("playlist:") -> Playlist(s.removePrefix("playlist:"))
            s.startsWith("artist:") -> Artist(s.removePrefix("artist:"))
            s == "login" -> Login
            s == "channels" -> Channels
            s == "settings" -> Settings
            s.startsWith("downloaded:") -> Downloaded(s.removePrefix("downloaded:"))
            else -> null
        }
    }
}

class Nav(val open: (Route) -> Unit, val back: () -> Unit) {
    /** What tapping an item does: songs play with their radio, mixes play, the rest open. */
    fun item(item: BrowseItem) {
        when (item) {
            is SongItem -> AppGraph.player.playRadio(item.song)
            is AlbumItem -> open(Route.Album(item.id))
            is ArtistItem -> open(Route.Artist(item.id))
            is PlaylistItem -> if (item.isMix) AppGraph.player.playMix(item) else open(Route.Playlist(item.id))
        }
    }
}
