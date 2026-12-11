// Adapted from Prism (https://github.com/Yigder/Prism), GPL-3.0-or-later.
package com.relentless.music.data.yt

import com.relentless.music.data.model.AlbumItem
import com.relentless.music.data.model.AlbumRef
import com.relentless.music.data.model.ArtistItem
import com.relentless.music.data.model.ArtistRef
import com.relentless.music.data.model.BrowseItem
import com.relentless.music.data.model.PlaylistItem
import com.relentless.music.data.model.Shelf
import com.relentless.music.data.model.Song
import com.relentless.music.data.model.SongItem
import com.relentless.music.data.model.parseDuration
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/** Turns YouTube Music's renderer objects into app models. */
object Parser {
    private const val ARTIST = "MUSIC_PAGE_TYPE_ARTIST"
    private const val CHANNEL = "MUSIC_PAGE_TYPE_USER_CHANNEL"
    private const val ALBUM = "MUSIC_PAGE_TYPE_ALBUM"
    private const val PLAYLIST = "MUSIC_PAGE_TYPE_PLAYLIST"
    private const val LIBRARY_ARTIST = "MUSIC_PAGE_TYPE_LIBRARY_ARTIST"
    private const val EPISODE = "MUSIC_VIDEO_TYPE_PODCAST_EPISODE"
    private const val UPLOAD = "MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK"
    private val typeLabels = setOf("Song", "Video", "Album", "Single", "EP", "Artist", "Playlist", "Episode", "Podcast", "Profile", "Station")
    private val durationRegex = Regex("^\\d{1,2}(:\\d{2}){1,2}$")

    /** A video unless it's one of YouTube's own songs ("ATV") or the listener's upload. */
    private fun isVideoType(vt: String?) = vt != null && vt != "MUSIC_VIDEO_TYPE_ATV" && vt != UPLOAD

    private fun pageType(nav: JsonElement?): String? =
        nav.str("browseEndpoint", "browseEndpointContextSupportedConfigs", "browseEndpointContextMusicConfig", "pageType")

    private fun videoType(endpoint: JsonElement?): String? =
        endpoint.str("watchEndpointMusicSupportedConfigs", "watchEndpointMusicConfig", "musicVideoType")

    private fun joined(runs: List<JsonObject>) = runs.joinToString("") { it.str("text") ?: "" }

    fun artistsFromRuns(runs: List<JsonObject>): List<ArtistRef> {
        val linked = runs.filter { pageType(it["navigationEndpoint"]) in setOf(ARTIST, CHANNEL) }
            .map { ArtistRef(it.str("text") ?: "", it.str("navigationEndpoint", "browseEndpoint", "browseId")) }
        if (linked.isNotEmpty()) return linked
        // Unlinked: "Artist • Album • 3:10" or "Song • Artist • 3:10"
        val name = joined(runs).split(" • ").map { it.trim() }.firstOrNull {
            it.isNotBlank() && it !in typeLabels && !durationRegex.matches(it) && !it.contains(" views") && !it.contains(" plays")
        }
        return name?.split(", ", " & ")?.map { ArtistRef(it) } ?: emptyList()
    }

    private fun albumFromRuns(runs: List<JsonObject>): AlbumRef? =
        runs.firstOrNull { pageType(it["navigationEndpoint"]) == ALBUM }
            ?.let { AlbumRef(it.str("text") ?: "", it.str("navigationEndpoint", "browseEndpoint", "browseId")) }

    fun parseItem(wrapper: JsonElement?): BrowseItem? {
        wrapper.obj("musicResponsiveListItemRenderer")?.let { return responsive(it) }
        wrapper.obj("musicTwoRowItemRenderer")?.let { return twoRow(it) }
        wrapper.obj("playlistPanelVideoRenderer")?.let { return panelVideo(it)?.let(::SongItem) }
        return null
    }

    /** A list row (search results, playlist tracks, Quick picks). */
    fun responsive(r: JsonObject): BrowseItem? {
        val cols = r.arr("flexColumns")?.map { it.obj("musicResponsiveListItemFlexColumnRenderer", "text").runs() } ?: return null
        val title = cols.getOrNull(0)?.let(::joined)?.takeIf { it.isNotBlank() } ?: return null
        val thumb = r.obj("thumbnail").bestThumbnail()
        val watch = r.obj("overlay", "musicItemThumbnailOverlayRenderer", "content", "musicPlayButtonRenderer", "playNavigationEndpoint", "watchEndpoint")
            ?: cols[0].firstOrNull()?.obj("navigationEndpoint", "watchEndpoint")
        val videoId = r.str("playlistItemData", "videoId") ?: watch.str("videoId")
        val rest = cols.drop(1).flatten()
        val browse = r.obj("navigationEndpoint")
        if (videoId != null && pageType(browse) == null) {
            if (videoType(watch) == EPISODE) return null
            val duration = r.arr("fixedColumns")?.firstOrNull()?.obj("musicResponsiveListItemFixedColumnRenderer", "text").text()
                ?: rest.map { it.str("text") ?: "" }.lastOrNull { durationRegex.matches(it.trim()) }
            val explicit = r.arr("badges")?.any { it.str("musicInlineBadgeRenderer", "icon", "iconType") == "MUSIC_EXPLICIT_BADGE" } == true
            return SongItem(
                Song(
                    id = videoId, title = title,
                    artists = artistsFromRuns(cols.getOrNull(1) ?: emptyList()),
                    album = albumFromRuns(rest),
                    durationSec = parseDuration(duration),
                    thumbnail = thumb,
                    isVideo = isVideoType(videoType(watch)),
                    explicit = explicit,
                ),
            )
        }
        val browseId = browse.str("browseEndpoint", "browseId") ?: return null
        val subtitle = joined(rest)
        return when (pageType(browse)) {
            ALBUM -> AlbumItem(browseId, title, subtitle, thumb)
            ARTIST, CHANNEL -> ArtistItem(browseId, title, subtitle, thumb)
            LIBRARY_ARTIST -> ArtistItem(browseId.removePrefix("MPLA"), title, subtitle, thumb)
            PLAYLIST -> PlaylistItem(browseId.removePrefix("VL"), title, subtitle, thumb)
            else -> null
        }
    }

    /** Search's "top result": a song or video to play, or an artist, album or playlist to open. */
    fun card(r: JsonObject): BrowseItem? {
        val titleRuns = r.obj("title").runs()
        val title = joined(titleRuns).takeIf { it.isNotBlank() } ?: return null
        val subtitleRuns = r.obj("subtitle").runs()
        val subtitle = joined(subtitleRuns)
        val thumb = r.obj("thumbnail").bestThumbnail()
        val nav = r.obj("onTap") ?: titleRuns.firstOrNull()?.obj("navigationEndpoint")
        nav.obj("watchEndpoint")?.let { w ->
            val id = w.str("videoId") ?: return null
            if (videoType(w) == EPISODE) return null
            val duration = subtitleRuns.map { it.str("text").orEmpty() }.lastOrNull { durationRegex.matches(it.trim()) }
            return SongItem(
                Song(
                    id = id, title = title, artists = artistsFromRuns(subtitleRuns), album = albumFromRuns(subtitleRuns),
                    durationSec = parseDuration(duration), thumbnail = thumb, isVideo = isVideoType(videoType(w)),
                ),
            )
        }
        val browseId = nav.str("browseEndpoint", "browseId") ?: return null
        return when (pageType(nav)) {
            ALBUM -> AlbumItem(browseId, title, subtitle, thumb)
            ARTIST, CHANNEL -> ArtistItem(browseId, title, subtitle, thumb)
            PLAYLIST -> PlaylistItem(browseId.removePrefix("VL"), title, subtitle, thumb)
            else -> null
        }
    }

    /** A card (home shelves, library grids). */
    fun twoRow(r: JsonObject): BrowseItem? {
        val title = r.obj("title").text() ?: return null
        val subtitleRuns = r.obj("subtitle").runs()
        val subtitle = joined(subtitleRuns)
        val thumb = r.obj("thumbnailRenderer").bestThumbnail()
        val nav = r.obj("navigationEndpoint")
        nav.obj("watchEndpoint")?.let { w ->
            val id = w.str("videoId")
            val pid = w.str("playlistId")
            val kind = subtitle.substringBefore(" • ").trim()
            val songCard = id != null && (kind.equals("Song", true) || kind.equals("Video", true))
            val station = pid != null && !songCard &&
                (id == null || kind.equals("Station", true) || kind.equals("Mix", true) || (pid.startsWith("RD") && !pid.startsWith("RDAMVM")))
            if (pid != null && station) return PlaylistItem(pid, title, subtitle, thumb, isMix = true, seedVideoId = id, params = w.str("params"))
            id ?: return null
            if (videoType(w) == EPISODE) return null
            return SongItem(
                Song(
                    id = id, title = title, artists = artistsFromRuns(subtitleRuns), album = albumFromRuns(subtitleRuns),
                    thumbnail = thumb, isVideo = isVideoType(videoType(w)),
                ),
            )
        }
        nav.obj("watchPlaylistEndpoint")?.let { w ->
            val pid = w.str("playlistId") ?: return null
            return PlaylistItem(pid, title, subtitle, thumb, isMix = true, params = w.str("params"))
        }
        val browseId = nav.str("browseEndpoint", "browseId") ?: return null
        return when (pageType(nav)) {
            ALBUM -> AlbumItem(browseId, title, subtitle, thumb)
            ARTIST, CHANNEL -> ArtistItem(browseId, title, subtitle, thumb)
            LIBRARY_ARTIST -> ArtistItem(browseId.removePrefix("MPLA"), title, subtitle, thumb)
            PLAYLIST -> PlaylistItem(browseId.removePrefix("VL"), title, subtitle, thumb)
            else -> if (browseId.startsWith("VL") || browseId.startsWith("PL") || browseId.startsWith("RD")) {
                PlaylistItem(browseId.removePrefix("VL"), title, subtitle, thumb)
            } else null
        }
    }

    /** A queue row from the "next" endpoint. */
    fun panelVideo(r: JsonObject): Song? {
        val id = r.str("videoId") ?: return null
        val byline = r.obj("longBylineText").runs()
        return Song(
            id = id,
            title = r.obj("title").text() ?: return null,
            artists = artistsFromRuns(byline),
            album = albumFromRuns(byline),
            durationSec = parseDuration(r.obj("lengthText").text()),
            thumbnail = r.obj("thumbnail").bestThumbnail(),
            isVideo = isVideoType(videoType(r.obj("navigationEndpoint", "watchEndpoint"))),
        )
    }

    /** Every carousel, list and grid shelf in a browse response. */
    fun shelves(root: JsonElement): List<Shelf> {
        val out = mutableListOf<Shelf>()
        val sections = root.findAll("sectionListRenderer").flatMap { it.arr("contents") ?: emptyList() } +
            root.findAll("sectionListContinuation").flatMap { it.arr("contents") ?: emptyList() }
        for (node in sections.ifEmpty { listOf(root) }) {
            node.obj("musicCarouselShelfRenderer")?.let { s ->
                val title = s.obj("header", "musicCarouselShelfBasicHeaderRenderer", "title").text() ?: return@let
                val items = s.arr("contents")?.mapNotNull { parseItem(it) }.orEmpty()
                val more = s.str("header", "musicCarouselShelfBasicHeaderRenderer", "moreContentButton", "buttonRenderer", "navigationEndpoint", "browseEndpoint", "browseId")
                if (items.isNotEmpty()) out += Shelf(title, items, rows = s.arr("contents")?.firstOrNull().obj("musicResponsiveListItemRenderer") != null, more = more)
            }
            node.obj("musicShelfRenderer")?.let { s ->
                val items = s.arr("contents")?.mapNotNull { parseItem(it) }.orEmpty()
                if (items.isNotEmpty()) out += Shelf(s.obj("title").text() ?: "", items, rows = true)
            }
            node.obj("gridRenderer")?.let { g ->
                val items = g.arr("items")?.mapNotNull { parseItem(it) }.orEmpty()
                if (items.isNotEmpty()) out += Shelf(g.obj("header", "gridHeaderRenderer", "title").text() ?: "", items)
            }
        }
        return out
    }

    fun continuation(root: JsonElement?): String? =
        root.findFirst("nextContinuationData").str("continuation")
            ?: root.findFirst("nextRadioContinuationData").str("continuation")
            ?: root.findFirst("continuationCommand").str("token")
}
