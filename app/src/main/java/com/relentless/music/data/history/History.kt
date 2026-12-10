package com.relentless.music.data.history

import com.relentless.music.data.model.ArtistRef
import com.relentless.music.data.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Calendar

/** One listen: the song, when it started, and how long it was actually heard. */
@Serializable
data class Play(val song: Song, val at: Long, val ms: Long)

/**
 * Everything listened to on this phone, one line of JSON per play in [file]. A play counts once a song was heard for
 * 30 seconds or half its length (whichever comes first); time is only counted while sound was playing.
 */
class History(private val file: File) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val _plays = MutableStateFlow<List<Play>>(emptyList())
    /** Oldest first. */
    val plays: StateFlow<List<Play>> = _plays

    init {
        scope.launch {
            lock.withLock {
                _plays.value = runCatching {
                    file.takeIf { it.exists() }?.readLines()?.mapNotNull { line -> runCatching { json.decodeFromString<Play>(line) }.getOrNull() }
                }.getOrNull().orEmpty()
            }
        }
    }

    fun record(play: Play) {
        if (!counts(play)) return
        scope.launch {
            lock.withLock {
                _plays.value = _plays.value + play
                runCatching { file.appendText(json.encodeToString(Play.serializer(), play) + "\n") }
            }
        }
    }

    fun clear() {
        scope.launch { lock.withLock { _plays.value = emptyList(); file.delete() } }
    }

    /** The last songs heard, newest first, each once. */
    fun recent(limit: Int = 20): List<Song> = _plays.value.asReversed().asSequence().map { it.song }.distinctBy { it.id }.take(limit).toList()

    /** Songs heard in the last [hours]. */
    fun heardWithin(hours: Int): Set<String> {
        val since = System.currentTimeMillis() - hours * 3_600_000L
        return _plays.value.asReversed().asSequence().takeWhile { it.at >= since }.map { it.song.id }.toSet()
    }

    companion object {
        const val MIN_MS = 30_000L
        fun counts(p: Play) = p.ms >= MIN_MS || (p.song.durationSec > 0 && p.ms >= p.song.durationSec * 500L)
    }
}

enum class StatsRange(val days: Int?) { WEEK(7), MONTH(30), YEAR(365), ALL(null) }

data class SongStat(val song: Song, val plays: Int, val ms: Long)
data class ArtistStat(val artist: ArtistRef, val picture: String?, val plays: Int, val ms: Long)

data class Stats(
    val totalMs: Long,
    val plays: Int,
    val songs: List<SongStat>,
    val artists: List<ArtistStat>,
    /** Listening time by hour of the day (0..23). */
    val byHour: LongArray,
    /** Listening time by day, oldest first, for the range's days (at most the last 30 shown). */
    val byDay: List<Long>,
    /** Days in a row with some listening, up to today. */
    val streak: Int,
    val distinctSongs: Int,
    val distinctArtists: Int,
) {
    val isEmpty get() = plays == 0
    val topHour: Int? get() = byHour.indices.maxByOrNull { byHour[it] }?.takeIf { byHour[it] > 0 }

    companion object {
        fun of(all: List<Play>, range: StatsRange, now: Long = System.currentTimeMillis()): Stats {
            val since = range.days?.let { now - it * 86_400_000L } ?: 0L
            val plays = all.filter { it.at >= since }
            val songs = plays.groupBy { it.song.id }
                .map { (_, ps) -> SongStat(ps.last().song, ps.size, ps.sumOf { it.ms }) }
                .sortedWith(compareByDescending<SongStat> { it.plays }.thenByDescending { it.ms })
            val artists = plays.flatMap { p -> p.song.artists.take(1).map { it to p } }
                .groupBy { (a, _) -> a.id ?: a.name.lowercase() }
                .map { (_, list) -> ArtistStat(list.first().first, list.last().second.song.thumbnail, list.size, list.sumOf { it.second.ms }) }
                .sortedWith(compareByDescending<ArtistStat> { it.ms }.thenByDescending { it.plays })
            val cal = Calendar.getInstance()
            val byHour = LongArray(24)
            plays.forEach { cal.timeInMillis = it.at; byHour[cal.get(Calendar.HOUR_OF_DAY)] += it.ms }
            val shownDays = (range.days ?: 30).coerceAtMost(30)
            val today = dayIndex(now)
            val byDay = LongArray(shownDays)
            plays.forEach { val d = today - dayIndex(it.at); if (d in 0 until shownDays) byDay[shownDays - 1 - d.toInt()] += it.ms }
            val days = all.map { dayIndex(it.at) }.toSet()
            var streak = 0
            var d = if (today in days) today else today - 1
            while (d in days) { streak++; d-- }
            return Stats(
                totalMs = plays.sumOf { it.ms }, plays = plays.size, songs = songs, artists = artists, byHour = byHour,
                byDay = byDay.toList(), streak = streak, distinctSongs = songs.size, distinctArtists = artists.size,
            )
        }

        private fun dayIndex(ms: Long): Long {
            val c = Calendar.getInstance().apply { timeInMillis = ms }
            return (ms + c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET)) / 86_400_000L
        }
    }
}
