package com.relentless.music.data.lyrics

import com.relentless.music.data.model.Song
import com.relentless.music.data.yt.InnerTube
import com.relentless.music.data.yt.YouTubeMusic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

/** A song's lyrics: time-synced lines ([synced]), or plain lines all at time 0. */
data class Lyrics(val lines: List<LyricLine>, val synced: Boolean, val source: String) {
    /** The line being sung at [positionMs], or -1 before the first. */
    fun indexAt(positionMs: Long): Int {
        if (!synced) return -1
        var lo = 0
        var hi = lines.lastIndex
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) / 2
            if (lines[mid].timeMs <= positionMs) { found = mid; lo = mid + 1 } else hi = mid - 1
        }
        return found
    }
}

/** LRC: "[mm:ss.xx]text" lines; a line may carry several times. */
object Lrc {
    private val tag = Regex("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]")

    fun parse(text: String): List<LyricLine> = text.lineSequence().flatMap { raw ->
        val times = tag.findAll(raw).toList()
        if (times.isEmpty()) return@flatMap emptySequence()
        val words = raw.substring(times.last().range.last + 1).trim()
        times.asSequence().map { m ->
            val frac = m.groupValues[3]
            val ms = when (frac.length) { 0 -> 0; 1 -> frac.toInt() * 100; 2 -> frac.toInt() * 10; else -> frac.take(3).toInt() }
            LyricLine(m.groupValues[1].toLong() * 60_000 + m.groupValues[2].toLong() * 1000 + ms, words)
        }
    }.sortedBy { it.timeMs }.toList()

    fun write(lines: List<LyricLine>): String = lines.joinToString("\n") { l ->
        "[%02d:%02d.%02d]%s".format(java.util.Locale.ROOT, l.timeMs / 60_000, l.timeMs / 1000 % 60, l.timeMs % 1000 / 10, l.text)
    }
}

/**
 * Lyrics from YouTube Music's own (LyricFind's, often synced) and LRCLIB's (community, synced), best first: synced
 * beats plain, and a synced answer whose length is far from the song's is refused (another song's lyrics). What's found
 * is kept on disk, so a downloaded song shows its lyrics offline too.
 */
class LyricsRepository(private val ytm: YouTubeMusic, private val http: OkHttpClient, private val dir: File) {
    private val memory = HashMap<String, Lyrics?>()

    suspend fun get(song: Song): Lyrics? {
        synchronized(memory) { if (song.id in memory) return memory[song.id] }
        val found = readSaved(song.id) ?: fetch(song)?.also { save(song.id, it) }
        synchronized(memory) { memory[song.id] = found }
        return found
    }

    private suspend fun fetch(song: Song): Lyrics? {
        val browseId = runCatching { ytm.next(song.id).lyricsBrowseId }.getOrNull()
        val ytSynced = browseId?.let { id -> runCatching { ytm.syncedLyrics(id) }.getOrNull() }
            ?.let { Lrc.parse(it) }?.takeIf { it.isNotEmpty() }?.let { Lyrics(it, true, "YouTube Music") }
        if (ytSynced != null) return ytSynced
        val lrclib = runCatching { lrclib(song) }.getOrNull()
        if (lrclib?.synced == true) return lrclib
        val ytPlain = browseId?.let { id -> runCatching { ytm.lyrics(id) }.getOrNull() }?.let(::plain)?.let { Lyrics(it, false, "YouTube Music") }
        return ytPlain ?: lrclib
    }

    private fun plain(text: String) = text.lines().map { LyricLine(0, it.trim()) }.takeIf { lines -> lines.any { it.text.isNotEmpty() } }

    private suspend fun lrclib(song: Song): Lyrics? = withContext(Dispatchers.IO) {
        val artist = song.artists.firstOrNull()?.name ?: return@withContext null
        val title = cleanTitle(song.title)
        fun call(url: okhttp3.HttpUrl): kotlinx.serialization.json.JsonElement? = runCatching {
            http.newCall(Request.Builder().url(url).header("User-Agent", "Relentless (Android music player)").build()).execute().use { r ->
                if (r.isSuccessful) InnerTube.json.parseToJsonElement(r.body.string()) else null
            }
        }.getOrNull()
        val exact = "https://lrclib.net/api/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", title).addQueryParameter("artist_name", artist)
            .apply { if (song.durationSec > 0) addQueryParameter("duration", song.durationSec.toString()) }
            .build()
        val hit = (call(exact) as? JsonObject)?.takeIf { fits(it, song) }
            ?: (call("https://lrclib.net/api/search".toHttpUrl().newBuilder().addQueryParameter("track_name", title).addQueryParameter("artist_name", artist).build()) as? JsonArray)
                ?.mapNotNull { it as? JsonObject }?.filter { fits(it, song) }
                ?.sortedByDescending { it["syncedLyrics"]?.jsonPrimitive?.contentOrNullSafe() != null }?.firstOrNull()
            ?: return@withContext null
        hit["syncedLyrics"]?.jsonPrimitive?.contentOrNullSafe()?.let { Lrc.parse(it) }?.takeIf { it.isNotEmpty() }
            ?.let { return@withContext Lyrics(it, true, "LRCLIB") }
        hit["plainLyrics"]?.jsonPrimitive?.contentOrNullSafe()?.let(::plain)?.let { Lyrics(it, false, "LRCLIB") }
    }

    /** Within 4 seconds of the song's length (when both are known): otherwise it's likely another version's. */
    private fun fits(o: JsonObject, song: Song): Boolean {
        val d = o["duration"]?.jsonPrimitive?.let { it.longOrNull ?: it.content.toDoubleOrNull()?.toLong() } ?: return true
        return song.durationSec <= 0 || abs(d - song.durationSec) <= 4
    }

    private fun kotlinx.serialization.json.JsonPrimitive.contentOrNullSafe(): String? = if (isString) content.takeIf { it.isNotBlank() } else null

    /** "Song (Official Video) [Remastered]" → "Song": LRCLIB lists the plain title. */
    private fun cleanTitle(t: String) = t.replace(Regex("\\s*[(\\[][^)\\]]*(official|video|audio|lyric|visualizer|remaster)[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE), "").trim()

    private fun file(id: String) = File(dir, "$id.lrc")

    private fun readSaved(id: String): Lyrics? = runCatching {
        val f = file(id)
        if (!f.exists()) return null
        val text = f.readText()
        val source = text.lineSequence().firstOrNull()?.removePrefix("#source:")?.trim() ?: "saved"
        if (text.contains("#plain")) {
            Lyrics(text.lines().drop(2).map { LyricLine(0, it) }, false, source)
        } else Lyrics(Lrc.parse(text), true, source)
    }.getOrNull()

    private fun save(id: String, l: Lyrics) {
        runCatching {
            dir.mkdirs()
            file(id).writeText(
                if (l.synced) "#source:${l.source}\n" + Lrc.write(l.lines)
                else "#source:${l.source}\n#plain\n" + l.lines.joinToString("\n") { it.text },
            )
        }
    }
}
