// Adapted from Prism (https://github.com/Yigder/Prism), GPL-3.0-or-later.
package com.relentless.music.data.yt

import com.relentless.music.data.model.AccountInfo
import com.relentless.music.data.model.AlbumRef
import com.relentless.music.data.model.ArtistPage
import com.relentless.music.data.model.BrowseItem
import com.relentless.music.data.model.CollectionPage
import com.relentless.music.data.model.HomeFeed
import com.relentless.music.data.model.NextResult
import com.relentless.music.data.model.Shelf
import com.relentless.music.data.model.Song
import com.relentless.music.data.model.SongItem
import com.relentless.music.data.model.YtChannel
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import kotlinx.serialization.json.put
import java.util.Locale

enum class SearchFilter(val params: String?) {
    /** Everything: songs, videos, artists… under YouTube's own top result. */
    ALL(null),
    SONGS("EgWKAQIIAWoMEA4QChADEAQQCRAF"),
    VIDEOS("EgWKAQIQAWoMEA4QChADEAQQCRAF"),
    ALBUMS("EgWKAQIYAWoMEA4QChADEAQQCRAF"),
    ARTISTS("EgWKAQIgAWoMEA4QChADEAQQCRAF"),
    PLAYLISTS("EgeKAQQoAEABagwQDhAKEAMQBBAJEAU="),
}

/** One batch of search results; [next] fetches the following one (the filtered kinds only). */
data class SearchPage(val items: List<BrowseItem>, val next: String?)

/** The YouTube Music operations the app uses, built on [InnerTube]. */
class YouTubeMusic(private val api: InnerTube) {

    private suspend fun browse(browseId: String, params: String? = null): JsonObject {
        val body = buildJsonObject {
            put("browseId", browseId)
            params?.let { put("params", it) }
        }
        return try {
            api.post("browse", body)
        } catch (e: InnerTubeException) {
            // Signed in, a public page can be "not found" for the account while it opens signed out.
            if (e.code != 404) throw e
            runCatching { api.postAnonymous("browse", body) }.getOrElse { throw e }
        }
    }

    private suspend fun continueBrowse(token: String): JsonObject =
        api.post("browse", buildJsonObject { put("continuation", token) }, "&ctoken=$token&continuation=$token&type=next")

    private fun songsIn(root: JsonElement?): List<Song> =
        root.findAll("musicResponsiveListItemRenderer").mapNotNull { (Parser.responsive(it) as? SongItem)?.song }

    private fun nextToken(res: JsonObject): String? =
        res.findAll("continuationItemRenderer").firstOrNull()?.findFirst("continuationCommand").str("token")
            ?: Parser.continuation(res.obj("continuationContents"))

    // ------------------------------------------------------------------ Home & search

    suspend fun home(continuation: String? = null): HomeFeed {
        val res = if (continuation == null) browse("FEmusic_home") else continueBrowse(continuation)
        // Continuation pages carry a stale "contents" block too; the next token lives in "continuationContents".
        return HomeFeed(Parser.shelves(res), Parser.continuation(res.obj("continuationContents") ?: res.obj("contents")))
    }

    private var lastHits: Shelf? = null

    /**
     * "Today's hits" is a shelf of the signed-out US home, where YouTube swaps shelves from one request to the next.
     * shortcut: asked until it comes up (about one time in four); keep it on disk if the requests start to matter.
     */
    suspend fun todaysHits(): Shelf? {
        repeat(10) {
            val res = api.postAnonymous("browse", buildJsonObject { put("browseId", "FEmusic_home") }, us = true)
            Parser.shelves(res).firstOrNull { it.title.equals("Today's hits", ignoreCase = true) }?.let { lastHits = it; return it }
        }
        return lastHits
    }

    suspend fun search(query: String, filter: SearchFilter): SearchPage = searchPage(
        api.postAnonymous("search", buildJsonObject {
            put("query", query)
            filter.params?.let { put("params", it) }
        }),
    )

    suspend fun searchMore(token: String): SearchPage =
        searchPage(api.postAnonymous("search", query = "&ctoken=$token&continuation=$token&type=next"))

    private fun searchPage(res: JsonObject): SearchPage {
        // The top result is a card of its own, not a row: without it the very thing searched for can be missing.
        val top = (res.findFirst("musicCardShelfRenderer") as? JsonObject)?.let(Parser::card)
        val rows = res.findAll("musicResponsiveListItemRenderer").mapNotNull { Parser.responsive(it) }
        return SearchPage((listOfNotNull(top) + rows).distinctBy { it.id }, Parser.continuation(res))
    }

    suspend fun searchSuggestions(query: String): List<String> {
        val res = api.postAnonymous("music/get_search_suggestions", buildJsonObject { put("input", query) })
        return res.findAll("searchSuggestionRenderer").mapNotNull { it.obj("suggestion").text() }
    }

    // ------------------------------------------------------------------ Pages

    suspend fun album(browseId: String): CollectionPage {
        val res = browse(browseId)
        val header = res.findFirst("musicResponsiveHeaderRenderer") ?: res.findFirst("musicDetailHeaderRenderer")
        val title = header.obj("title").text() ?: ""
        val thumb = header.obj("thumbnail").bestThumbnail()
        val artists = Parser.artistsFromRuns(header.obj("straplineTextOne").runs())
        val ref = AlbumRef(title, browseId)
        val playlistId = res.findFirst("microformatDataRenderer").str("urlCanonical")?.substringAfter("list=", "")?.substringBefore('&')
            ?.takeIf { it.isNotBlank() } ?: header.findFirst("watchPlaylistEndpoint").str("playlistId")
        // Album rows carry neither cover nor (often) artist: they're the album's.
        val songs = songsIn(res.findFirst("musicShelfRenderer") ?: res).map { s ->
            s.copy(artists = s.artists.ifEmpty { artists }, album = s.album ?: ref, thumbnail = s.thumbnail ?: thumb)
        }
        val year = header.obj("subtitle").text()?.split(" • ")?.lastOrNull().orEmpty()
        val (libraryId, inLibrary) = libraryButton(header)
        return CollectionPage(
            browseId, title, listOfNotNull(header.obj("straplineTextOne").text(), year.ifBlank { null }).joinToString(" • "), thumb, songs, playlistId,
            libraryId = libraryId, inLibrary = inLibrary,
        )
    }

    /** A playlist with up to [maxPages] pages of songs (100 a page). */
    suspend fun playlist(playlistId: String, maxPages: Int = 10): CollectionPage {
        val id = playlistId.removePrefix("VL")
        val res = browse("VL$id")
        // An editable header means the channel owns the playlist (Prism reads it the same way).
        val editable = res.findFirst("musicEditablePlaylistDetailHeaderRenderer")
        val header = editable?.findFirst("musicResponsiveHeaderRenderer") ?: res.findFirst("musicResponsiveHeaderRenderer") ?: res.findFirst("musicDetailHeaderRenderer")
        val shelf = res.findFirst("musicPlaylistShelfRenderer") ?: res.findFirst("musicShelfRenderer")
        val songs = songsIn(shelf).toMutableList()
        val setIds = setIdsIn(shelf).toMutableMap()
        var token = Parser.continuation(shelf) ?: nextToken(res)
        var pages = 1
        while (token != null && pages < maxPages) {
            val more = runCatching { continueBrowse(token) }.getOrNull() ?: break
            val got = songsIn(more)
            if (got.isEmpty()) break
            songs += got
            setIds += setIdsIn(more)
            token = nextToken(more)
            pages++
        }
        return CollectionPage(
            id = id,
            title = header.obj("title").text() ?: "",
            subtitle = listOfNotNull(header.obj("straplineTextOne").text(), header.obj("secondSubtitle").text() ?: header.obj("subtitle").text())
                .joinToString(" • "),
            thumbnail = header.obj("thumbnail").bestThumbnail() ?: songs.firstOrNull()?.thumbnail,
            songs = songs.distinctBy { it.id },
            playlistId = id,
            owned = editable != null && api.signedIn,
            setIds = setIds,
            libraryId = if (editable == null) libraryButton(header).first else null,
            inLibrary = libraryButton(header).second,
        )
    }

    /** The header's "Save to library" toggle: the id it saves (null without one, as when signed out) and whether it's on. */
    private fun libraryButton(header: JsonElement?): Pair<String?, Boolean> = header.findAll("toggleButtonRenderer").firstNotNullOfOrNull { b ->
        b.findFirst("likeEndpoint").str("target", "playlistId")?.let { it to (b.str("isToggled") == "true") }
    } ?: (null to false)

    private fun setIdsIn(root: JsonElement?): Map<String, String> =
        root.findAll("musicResponsiveListItemRenderer").mapNotNull { r ->
            val v = r.str("playlistItemData", "videoId") ?: return@mapNotNull null
            val set = r.str("playlistItemData", "playlistSetVideoId") ?: return@mapNotNull null
            v to set
        }.toMap()

    /** Moves an entry of an owned playlist to just before [beforeSetId], or to the end when that's null. */
    suspend fun moveInPlaylist(playlistId: String, setId: String, beforeSetId: String?) = editPlaylist(playlistId) {
        addJsonObject {
            put("action", "ACTION_MOVE_VIDEO_BEFORE"); put("setVideoId", setId)
            beforeSetId?.let { put("movedSetVideoIdSuccessor", it) }
        }
    }

    /** Takes songs out of an owned playlist: (song id, entry id) pairs. */
    suspend fun removeFromPlaylist(playlistId: String, entries: List<Pair<String, String>>) = editPlaylist(playlistId) {
        entries.forEach { (videoId, setId) ->
            addJsonObject { put("action", "ACTION_REMOVE_VIDEO"); put("setVideoId", setId); put("removedVideoId", videoId) }
        }
    }

    private suspend fun editPlaylist(playlistId: String, actions: kotlinx.serialization.json.JsonArrayBuilder.() -> Unit) {
        val res = api.post("browse/edit_playlist", buildJsonObject {
            put("playlistId", playlistId.removePrefix("VL"))
            putJsonArray("actions", actions)
        })
        val status = res.str("status")
        if (status != null && status != "STATUS_SUCCEEDED") throw java.io.IOException("YouTube Music didn't save the change")
    }

    /** Songs like a playlist's (its radio), without the ones already in it. */
    suspend fun playlistSuggestions(playlistId: String, have: Set<String>): List<Song> =
        next(null, playlistId = "RDAMPL" + playlistId.removePrefix("VL")).songs.filter { it.id !in have }.distinctBy { it.id }

    /**
     * Adds songs to an owned playlist; ones already there are skipped. Throws with YouTube's reason when it says no.
     * Adapted from Prism (https://github.com/Yigder/Prism), GPL-3.0-or-later: the answer is read, not assumed.
     */
    suspend fun addToPlaylist(playlistId: String, videoIds: List<String>) {
        val res = api.post("browse/edit_playlist", buildJsonObject {
            put("playlistId", playlistId.removePrefix("VL"))
            putJsonArray("actions") {
                videoIds.forEach { id ->
                    addJsonObject { put("action", "ACTION_ADD_VIDEO"); put("addedVideoId", id); put("dedupeOption", "DEDUPE_OPTION_SKIP") }
                }
            }
        })
        val status = res.str("status")
        if (status != null && status != "STATUS_SUCCEEDED") {
            throw java.io.IOException(res.findFirst("addToToastAction").findFirst("text").text() ?: "YouTube Music didn't add it")
        }
    }

    /** A new private playlist, with [videoIds] already in it; returns its id. */
    suspend fun createPlaylist(title: String, videoIds: List<String>): String {
        val res = api.post("playlist/create", buildJsonObject {
            put("title", title)
            put("privacyStatus", "PRIVATE")
            if (videoIds.isNotEmpty()) putJsonArray("videoIds") { videoIds.forEach { add(JsonPrimitive(it)) } }
        })
        return res.str("playlistId") ?: throw java.io.IOException("YouTube Music didn't create it")
    }

    suspend fun deletePlaylist(playlistId: String) {
        val res = api.post("playlist/delete", buildJsonObject { put("playlistId", playlistId.removePrefix("VL")) })
        val status = res.str("status")
        if (status != null && status != "STATUS_SUCCEEDED") throw java.io.IOException("YouTube Music didn't delete it")
    }

    /** Takes someone else's playlist out of the library. */
    suspend fun addToLibrary(playlistId: String) {
        api.post("like/like", buildJsonObject { putJsonObject("target") { put("playlistId", playlistId.removePrefix("VL")) } })
    }

    suspend fun removeFromLibrary(playlistId: String) {
        api.post("like/removelike", buildJsonObject { putJsonObject("target") { put("playlistId", playlistId.removePrefix("VL")) } })
    }

    /**
     * The music video to show for a song, if it has one: the song itself when it's a video, else the video YouTube Music
     * pairs with the audio track (its "counterpart", as Prism reads it). Null for songs with only a still cover.
     */
    suspend fun musicVideo(videoId: String): String? {
        val res = api.post("next", buildJsonObject { put("videoId", videoId); put("playlistId", "RDAMVM$videoId") })
        res.findAll("playlistPanelVideoWrapperRenderer").forEach { w ->
            if (w.str("primaryRenderer", "playlistPanelVideoRenderer", "videoId") == videoId) {
                w.str("counterpart", 0, "counterpartRenderer", "playlistPanelVideoRenderer", "videoId")?.let { return it }
            }
        }
        val own = res.findAll("playlistPanelVideoRenderer").firstOrNull { it.str("videoId") == videoId }
        val type = own.findFirst("watchEndpointMusicConfig").str("musicVideoType")
        if (type != null && type != "MUSIC_VIDEO_TYPE_ATV") return videoId
        // Not linked (often signed out): search the videos for this very song by its artist.
        val song = own?.let { Parser.panelVideo(it) } ?: return null
        return matchVideo(song, search("${song.title} ${song.artists.firstOrNull()?.name.orEmpty()}", SearchFilter.VIDEOS).items.filterIsInstance<SongItem>().map { it.song })
    }

    /**
     * The song's own music video among search results, or null: same title once tags like "(Official Video)" are
     * dropped, the artist named in the title or as the channel, about the same length, and not a lyric video, cover,
     * live take, remix or edit (unless the song is one). Better no video than someone else's. A simpler take on
     * Prism's MusicVideoMatch (https://github.com/Yigder/Prism), GPL-3.0-or-later.
     */
    private fun matchVideo(song: Song, videos: List<Song>): String? {
        fun norm(t: String) = t.lowercase().replace(Regex("[(\\[][^)\\]]*[)\\]]"), " ").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        val title = norm(song.title)
        val artist = song.artists.firstOrNull()?.name?.let(::norm).orEmpty()
        if (title.isBlank() || artist.isBlank()) return null
        val songWords = song.title.lowercase()
        val never = listOf("lyric", "karaoke", "cover", "live", "remix", "sped up", "slowed", "reaction", "instrumental", "8d", "nightcore", "tutorial")
        return videos.firstOrNull { v ->
            val words = v.title.lowercase()
            val clean = norm(v.title).replace(artist, " ").replace(Regex("\\b(official|music|video|hd|4k|mv|ft|feat)\\b"), " ").replace(Regex("\\s+"), " ").trim()
            val byArtist = norm(v.artistText).contains(artist) || norm(v.title).contains(artist)
            val length = song.durationSec == 0 || v.durationSec == 0 || kotlin.math.abs(v.durationSec - song.durationSec) <= 45
            clean == title && byArtist && length && never.none { it in words && it !in songWords }
        }?.id
    }

    /** The account's YouTube Music history (signed in only), newest first. */
    suspend fun history(): List<Song> = songsIn(browse("FEmusic_history"))

    suspend fun artist(browseId: String): ArtistPage {
        val res = browse(browseId)
        val header = res.findFirst("musicImmersiveHeaderRenderer") ?: res.findFirst("musicVisualHeaderRenderer") ?: res.findFirst("musicResponsiveHeaderRenderer")
        val shelves = Parser.shelves(res)
        val top = shelves.firstOrNull { it.rows }?.items.orEmpty().filterIsInstance<SongItem>().map { it.song }
        return ArtistPage(browseId, header.obj("title").text() ?: "", header.obj("thumbnail").bestThumbnail(), top, shelves.filter { !it.rows })
    }

    /**
     * The queue for a song, a playlist or a radio (YouTube's "up next"), and where the song's lyrics are. Since late
     * 2026 a single song's page may come without its queue, only a token to load it with; it's asked for once more.
     */
    suspend fun next(videoId: String?, playlistId: String? = null, params: String? = null, continuation: String? = null): NextResult {
        fun body(token: String?) = buildJsonObject {
            if (token == null) {
                videoId?.let { put("videoId", it) }
                playlistId?.let { put("playlistId", it) }
                params?.let { put("params", it) }
            } else put("continuation", token)
            put("isAudioOnly", true)
            put("enablePersistentPlaylistPanel", true)
            put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
        }
        val res = api.post("next", body(continuation))
        val reload = if (res.findFirst("playlistPanelRenderer") != null || res.findFirst("playlistPanelContinuation") != null) null
        else res.findFirst("reloadContinuationData").str("continuation")
        val panel = reload?.let { t -> runCatching { api.post("next", body(t)) }.getOrNull() } ?: res
        val items = (panel.findFirst("playlistPanelRenderer") ?: panel.findFirst("playlistPanelContinuation")).arr("contents").orEmpty()
        val songs = items.mapNotNull { item ->
            item.obj("playlistPanelVideoRenderer")?.let(Parser::panelVideo)
                ?: item.obj("playlistPanelVideoWrapperRenderer", "primaryRenderer", "playlistPanelVideoRenderer")?.let(Parser::panelVideo)
        }
        val tabs = res.findFirst("watchNextTabbedResultsRenderer").arr("tabs").orEmpty()
        val lyricsId = tabs.firstNotNullOfOrNull { t -> t.str("tabRenderer", "endpoint", "browseEndpoint", "browseId")?.takeIf { it.startsWith("MPLY") } }
        val cont = panel.findFirst("playlistPanelRenderer")?.let { Parser.continuation(it.arr("continuations")) }
            ?: Parser.continuation(panel.obj("continuationContents"))
        val relatedId = tabs.firstNotNullOfOrNull { t -> t.str("tabRenderer", "endpoint", "browseEndpoint", "browseId")?.takeIf { it.startsWith("MPTR") } }
        return NextResult(songs, cont, lyricsId, relatedId)
    }

    /** YouTube Music's "Related" tab for a song: shelves of songs, mixes, albums and artists like it. */
    suspend fun related(videoId: String): List<Shelf> {
        val id = next(videoId).relatedId ?: return emptyList()
        return Parser.shelves(browse(id))
    }

    // ------------------------------------------------------------------ Lyrics

    /** Plain-text lyrics from the song's lyrics tab. */
    suspend fun lyrics(browseId: String): String? =
        browse(browseId).findFirst("musicDescriptionShelfRenderer").obj("description").text()

    /** Time-synced lyrics as LRC, from the Android app's lyrics page; null when the song only has plain text. */
    suspend fun syncedLyrics(browseId: String): String? {
        val res = api.androidMusicPost("browse", buildJsonObject { put("browseId", browseId) })
        val lines = res.findFirst("timedLyricsData") as? JsonArray ?: return null
        val out = StringBuilder()
        for (l in lines) {
            val ms = l.str("cueRange", "startTimeMilliseconds")?.toLongOrNull() ?: continue
            val text = l.str("lyricLine") ?: continue
            out.append("[%02d:%02d.%02d]%s\n".format(Locale.ROOT, ms / 60_000, ms / 1000 % 60, ms % 1000 / 10, text.trim()))
        }
        return out.toString().takeIf { it.isNotBlank() }
    }

    // ------------------------------------------------------------------ Account & library

    suspend fun accountInfo(): AccountInfo? {
        val h = api.post("account/account_menu").findFirst("activeAccountHeaderRenderer") ?: return null
        return AccountInfo(
            name = h.obj("accountName").text() ?: "YouTube Music",
            email = h.obj("email").text() ?: h.obj("channelHandle").text(),
            avatar = h.obj("accountPhoto").bestThumbnail(),
        )
    }

    /**
     * Every channel the session can act as: each Google account signed in on it (up to ten), with its own channel and
     * its brand accounts. [cookie]: a session that isn't saved yet (right after signing in).
     */
    suspend fun channels(cookie: String? = null): List<YtChannel> {
        val out = mutableListOf<YtChannel>()
        val emails = HashSet<String>()
        for (authUser in 0 until 10) {
            val res = (if (cookie != null) api.accountsList(authUser, cookie) else api.accountsList(authUser)) ?: break
            val email = res.findFirst("googleAccountHeaderRenderer").obj("email").text()
            // Past the last account YouTube answers with the first one again.
            if (email != null && !emails.add(email)) break
            val items = res.findAll("accountItem")
            if (items.isEmpty()) break
            for (item in items) {
                val name = item.obj("accountName").text() ?: continue
                val pageId = item.findFirst("pageIdToken").str("pageId")
                val sync = item.findFirst("datasyncIdToken").str("datasyncIdToken") ?: if (pageId != null) "$pageId||brand" else "||"
                out += YtChannel(
                    name = name,
                    byline = item.obj("channelHandle").text() ?: item.obj("accountByline").text(),
                    email = email,
                    avatar = item.obj("accountPhoto").bestThumbnail(),
                    authUser = authUser,
                    dataSyncId = sync,
                )
            }
        }
        return out.distinctBy { it.authUser to it.dataSyncId }
    }

    suspend fun likedSongs(): List<Song> = playlist("LM", maxPages = 30).songs

    /** A library page plus its continuations (they come 25 at a time). */
    private suspend fun libraryItems(browseId: String, maxPages: Int = 20): List<BrowseItem> {
        val out = mutableListOf<BrowseItem>()
        var res = browse(browseId)
        var pages = 0
        while (true) {
            out += res.findAll("musicTwoRowItemRenderer").mapNotNull { Parser.twoRow(it) }
            out += res.findAll("musicResponsiveListItemRenderer").mapNotNull { Parser.responsive(it) }
            val token = Parser.continuation(res) ?: break
            if (++pages >= maxPages) break
            res = runCatching { continueBrowse(token) }.getOrNull() ?: break
        }
        return out.distinctBy { it.id }
    }

    suspend fun libraryPlaylists(): List<BrowseItem> = libraryItems("FEmusic_liked_playlists")
    suspend fun libraryAlbums(): List<BrowseItem> = libraryItems("FEmusic_liked_albums")
    suspend fun libraryArtists(): List<BrowseItem> = libraryItems("FEmusic_library_corpus_artists")
}
