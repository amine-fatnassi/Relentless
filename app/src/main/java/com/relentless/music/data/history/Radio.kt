// Adapted from Prism (https://github.com/Yigder/Prism), GPL-3.0-or-later: RadioTopUp, LocalRadio and Variety.
package com.relentless.music.data.history

import com.relentless.music.data.model.Song

/**
 * What a radio adds to the queue. YouTube's radio for the song is the base; on top of it:
 * - songs heard in the last [HEARD_HOURS] hours are left out (YouTube's radio for a favourite brings the same songs
 *   back day after day), unless that would leave too few;
 * - songs the listener often plays right around the seed are mixed in, about two in five;
 * - no artist more than [PER_ARTIST] times in a batch, and never twice running.
 */
object Radio {
    const val HEARD_HOURS = 4
    const val PER_ARTIST = 3
    /** Below this many fresh songs, heard ones are let back in at the end. */
    const val ENOUGH = 8
    /** Plays more than this far apart are different sittings. */
    private const val SESSION_GAP_MS = 30L * 60_000
    /** How many songs apart still count as "played around" one another. */
    private const val WINDOW = 3

    fun arrange(
        youtube: List<Song>,
        own: List<Song>,
        heardLately: Set<String>,
        inQueue: Set<String>,
        fresh: Boolean,
    ): List<Song> {
        val candidates = youtube.filter { it.id !in inQueue }
        val theirs = if (!fresh) candidates else candidates.filter { it.id !in heardLately }.let { new ->
            if (new.size >= ENOUGH) new else new + candidates.filter { it.id in heardLately }
        }
        val mine = own.filter { it.id !in inQueue && it.id !in heardLately }
        // About two in five of the listener's own, spread through YouTube's.
        val mixed = ArrayList<Song>()
        val a = theirs.iterator()
        val b = mine.iterator()
        var i = 0
        while (a.hasNext() || b.hasNext()) {
            val takeOwn = b.hasNext() && (!a.hasNext() || i % 5 == 1 || i % 5 == 3)
            mixed += if (takeOwn) b.next() else a.next()
            i++
        }
        return spread(mixed.distinctBy { it.id })
    }

    /** At most [PER_ARTIST] per artist, and the same artist never twice running (moved later when possible). */
    fun spread(songs: List<Song>): List<Song> {
        val key = { s: Song -> s.artists.firstOrNull()?.let { it.id ?: it.name.lowercase() } ?: s.id }
        val counts = HashMap<String, Int>()
        val capped = songs.filter { s -> (counts.merge(key(s), 1, Int::plus) ?: 0) <= PER_ARTIST }
        val left = capped.toMutableList()
        val out = ArrayList<Song>(capped.size)
        while (left.isNotEmpty()) {
            val last = out.lastOrNull()?.let(key)
            val at = left.indexOfFirst { key(it) != last }.takeIf { it >= 0 } ?: 0
            out += left.removeAt(at)
        }
        return out
    }

    /**
     * The listener's own songs that go with [seed]: the ones they played right around it (summed 1/distance over every
     * sitting), then other songs by the same artist they've played, most played first.
     */
    fun ownPicks(seed: Song, plays: List<Play>, limit: Int = 10): List<Song> {
        if (plays.isEmpty()) return emptyList()
        val byId = HashMap<String, Song>()
        val near = HashMap<String, Double>()
        var start = 0
        for (i in plays.indices) {
            byId[plays[i].song.id] = plays[i].song
            if (i > 0 && plays[i].at - plays[i - 1].at > SESSION_GAP_MS) start = i
            for (j in maxOf(start, i - WINDOW) until i) {
                val x = plays[i].song.id
                val y = plays[j].song.id
                if (x == y) continue
                if (x == seed.id) near.merge(y, 1.0 / (i - j), Double::plus)
                if (y == seed.id) near.merge(x, 1.0 / (i - j), Double::plus)
            }
        }
        // Once is chance (whatever came before a song picked from search); twice close by, or more, is a habit.
        val together = near.filter { it.value >= 1.5 }.entries.sortedByDescending { it.value }.mapNotNull { byId[it.key] }
        val artist = seed.artists.firstOrNull()?.let { it.id ?: it.name.lowercase() }
        val sameArtist = if (artist == null) emptyList() else plays.groupBy { it.song.id }
            .filter { (id, ps) -> id != seed.id && ps.last().song.artists.firstOrNull()?.let { a -> (a.id ?: a.name.lowercase()) == artist } == true }
            .entries.sortedByDescending { it.value.size }.map { it.value.last().song }
        return (together + sameArtist).distinctBy { it.id }.filter { it.id != seed.id }.take(limit)
    }
}
