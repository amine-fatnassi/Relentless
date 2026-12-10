package com.relentless.music.data.yt

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.security.MessageDigest

/**
 * The last answer YouTube Music gave to each page request (Home, library, playlists, albums, artists, Up next…),
 * kept on the phone. With no connection the app shows these instead: the music as it was the last time it was online.
 * The newest [MAX] are kept; reading one counts as using it.
 */
class ResponseCache(private val dir: File) {
    private companion object { const val MAX = 400 }

    private fun file(key: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(key.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, "$hash.json")
    }

    fun get(key: String): JsonObject? {
        val f = file(key)
        if (!f.exists()) return null
        return runCatching { InnerTube.json.parseToJsonElement(f.readText()).jsonObject }.getOrNull()
            ?.also { f.setLastModified(System.currentTimeMillis()) }
    }

    fun put(key: String, value: JsonObject) {
        runCatching {
            dir.mkdirs()
            // Written beside, then swapped in: a half-written file is never read.
            val tmp = File(dir, "${file(key).name}.tmp")
            tmp.writeText(value.toString())
            tmp.renameTo(file(key))
            prune()
        }
    }

    private var writes = 0

    private fun prune() {
        if (++writes % 20 != 0) return
        val files = dir.listFiles { f -> f.name.endsWith(".json") } ?: return
        if (files.size <= MAX) return
        files.sortedByDescending { it.lastModified() }.drop(MAX).forEach { it.delete() }
    }
}
