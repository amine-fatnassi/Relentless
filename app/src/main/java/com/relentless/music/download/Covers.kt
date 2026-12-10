package com.relentless.music.download

import com.relentless.music.AppGraph
import com.relentless.music.playback.hiRes
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/**
 * The cover art of downloaded music, kept for good (the image cache forgets). One file per picture, whatever size
 * a screen asks for.
 */
object Covers {
    private val dir by lazy { File(AppGraph.app.filesDir, "covers") }

    private fun fileFor(url: String): File {
        val hash = MessageDigest.getInstance("SHA-1").digest(hiRes(url)!!.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(dir, hash)
    }

    /** The saved copy of [url], or null if there is none. */
    fun saved(url: String): File? = if (url.startsWith("http")) fileFor(url).takeIf { it.exists() } else null

    /** Fetches the ones not saved yet. Blocking; one that fails is tried again the next time. */
    fun keep(urls: List<String>) {
        dir.mkdirs()
        urls.filter { it.startsWith("http") && saved(it) == null }.forEach { url ->
            runCatching {
                AppGraph.http.newCall(Request.Builder().url(hiRes(url)!!).build()).execute().use { r ->
                    if (!r.isSuccessful) return@use
                    // Written beside, then swapped in: a half-written picture is never shown.
                    val tmp = File(dir, "${fileFor(url).name}.tmp")
                    tmp.writeBytes(r.body.bytes())
                    tmp.renameTo(fileFor(url))
                }
            }
        }
    }
}
