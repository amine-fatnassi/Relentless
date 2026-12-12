// Adapted from Prism (https://github.com/Yigder/Prism), GPL-3.0-or-later.
package com.relentless.music.data.stream

import android.net.Uri
import android.util.Log
import com.relentless.music.data.yt.InnerTube
import com.relentless.music.data.yt.arr
import com.relentless.music.data.yt.obj
import com.relentless.music.data.yt.str
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import java.io.IOException
import java.util.Locale
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutionException

class StreamException(message: String, cause: Throwable? = null) : IOException(message, cause)

/** A playable audio link for one song, and until when it works. */
data class ResolvedStream(val url: String, val mime: String, val kbps: Int, val contentLength: Long, val expiresAtMs: Long, val via: String, val itag: Int = 0)

/** NewPipe's HTTP hook, on the app's OkHttp client. */
private class NewPipeDownloader(private val client: OkHttpClient) : Downloader() {
    override fun execute(request: Request): Response {
        val data = request.dataToSend()
        val body = when {
            data != null -> data.toRequestBody()
            request.httpMethod() == "POST" -> ByteArray(0).toRequestBody()
            else -> null
        }
        val builder = okhttp3.Request.Builder().url(request.url()).method(request.httpMethod(), body).header("User-Agent", InnerTube.USER_AGENT)
        request.headers().forEach { (name, values) ->
            builder.removeHeader(name)
            values.forEach { builder.addHeader(name, it) }
        }
        client.newCall(builder.build()).execute().use { r ->
            if (r.code == 429) throw ReCaptchaException("reCaptcha challenge requested", request.url())
            return Response(r.code, r.message, r.headers.toMultimap(), r.body.string(), r.request.url.toString())
        }
    }
}

/**
 * Finds a song's audio link. First one quick request as YouTube's visionOS app, whose links need no solving (~0.2 s);
 * when that has nothing to play as it is, NewPipe resolves it (~2 s; it solves YouTube's signatures itself).
 * Links are kept until shortly before they expire, and two asks for the same song share one lookup.
 */
class StreamResolver(
    private val innerTube: InnerTube,
    http: OkHttpClient,
    /** A song came back in another format than before: what was saved of the old one must go (it wouldn't fit). */
    private val onFormatChanged: (videoId: String) -> Unit = {},
    /** Data saver: the smallest audio instead of the best. */
    private val dataSaver: () -> Boolean = { false },
    /** Where each song's format is kept across restarts (its cached bytes outlive the process). */
    private val formats: android.content.SharedPreferences? = null,
    /** Unlocks the links the account is given. */
    private val solver: PlayerJsSolver,
) {
    private val cache = ConcurrentHashMap<String, ResolvedStream>()
    private val inflight = ConcurrentHashMap<String, CompletableFuture<ResolvedStream>>()
    /** Until when the direct way is skipped: YouTube was answering it with bot checks from this network. */
    @Volatile private var directOffUntil = 0L

    init {
        val l = Locale.getDefault()
        NewPipe.init(
            NewPipeDownloader(http),
            Localization(l.language.ifBlank { "en" }, l.country.ifBlank { "US" }),
            ContentCountry(l.country.ifBlank { "US" }),
        )
    }

    /** Songs whose quick link YouTube refused (often partway through): they come through NewPipe from then on. */
    private val directRefused: MutableSet<String> = ConcurrentHashMap.newKeySet()
    /** The format each song was first played in, so a new link carries on the same bytes the cache already holds. */
    private val itags = ConcurrentHashMap<String, Int>()

    /** Drops a song's link, so the next ask gets a fresh one; [refused] when the server said no (not a dropped connection). */
    fun invalidate(videoId: String, refused: Boolean = true) {
        val s = cache.remove(videoId) ?: return
        if (refused) markRefused(videoId, s)
    }

    /** The same, by the refused link itself (the HTTP layer only knows the link; a piece of one carries `&range=`). */
    fun invalidateUrl(url: String) {
        val bare = url.replace(RANGE, "")
        cache.entries.filter { it.value.url == bare }.forEach { (id, s) -> if (cache.remove(id, s)) markRefused(id, s) }
    }

    /** The format this song was first played or saved in, if it ever was. */
    private fun rememberedItag(videoId: String): Int? =
        itags[videoId] ?: formats?.getInt(videoId, 0)?.takeIf { it != 0 }?.also { itags[videoId] = it }

    private fun markRefused(videoId: String, s: ResolvedStream) {
        Log.i("RelStream", "$videoId: link via ${s.via} refused")
        if (s.via == "direct") {
            directRefused.add(videoId)
            // Refused once, the quick way tends to be refused for every song from this network for a while: NewPipe
            // for all of them, rather than each song stalling once first.
            directOffUntil = System.currentTimeMillis() + 30 * 60_000
        }
    }

    /** Blocking: called from the player's and the downloader's loader threads. */
    fun resolve(videoId: String): ResolvedStream {
        cache[videoId]?.let { if (System.currentTimeMillis() < it.expiresAtMs) return it }
        val mine = CompletableFuture<ResolvedStream>()
        inflight.putIfAbsent(videoId, mine)?.let { running ->
            return try { running.get() } catch (e: ExecutionException) { throw e.cause as? IOException ?: StreamException("Couldn't load this song", e.cause) }
        }
        try {
            val started = System.nanoTime()
            val s = (if (videoId in directRefused) null else direct(videoId)) ?: try {
                viaNewPipe(videoId)
            } catch (e: IOException) {
                // Refused to a signed-out visitor (age-restricted, Premium-only): asked again with the account.
                (if (innerTube.signedIn) viaAccount(videoId) else null) ?: throw e
            }
            if (s.itag != 0) {
                val before = rememberedItag(videoId)
                itags[videoId] = s.itag
                if (before != s.itag) formats?.edit()?.putInt(videoId, s.itag)?.apply()
                if (before != null && before != s.itag) {
                    Log.i("RelStream", "$videoId: format $before is gone, now ${s.itag}: dropping saved bytes")
                    onFormatChanged(videoId)
                }
            }
            Log.i("RelStream", "$videoId resolved via ${s.via} (${s.kbps} kbps ${s.mime}) in ${(System.nanoTime() - started) / 1_000_000} ms")
            cache[videoId] = s
            mine.complete(s)
            return s
        } catch (e: Throwable) {
            mine.completeExceptionally(e)
            throw e as? IOException ?: StreamException(e.message ?: "Couldn't load this song", e)
        } finally {
            inflight.remove(videoId, mine)
        }
    }

    private fun direct(videoId: String): ResolvedStream? {
        if (System.currentTimeMillis() < directOffUntil) return null
        val res = try { innerTube.visionOsPlayer(videoId) } catch (e: Exception) { Log.w("RelStream", "direct $videoId: $e"); return null }
        if (res.str("playabilityStatus", "status") != "OK") {
            if (res.str("playabilityStatus", "reason")?.contains("bot", true) == true) directOffUntil = System.currentTimeMillis() + 30 * 60_000
            return null
        }
        val data = res.obj("streamingData") ?: return null
        val formats = data.arr("adaptiveFormats").orEmpty().mapNotNull { it as? JsonObject }
        // A link that still needs YouTube's "n" or signature solved: NewPipe does that.
        if (formats.any { o -> o.str("url").let { it == null || Regex("[?&]n=").containsMatchIn(it) } }) return null
        val audio = formats.filter { it.str("mimeType")?.startsWith("audio/") == true }
            .filter { it.obj("audioTrack")?.str("audioIsDefault") != "false" }
        val best = audio.firstOrNull { it.str("itag")?.toIntOrNull() == rememberedItag(videoId) } ?: audio.pick { worth(it.str("mimeType").orEmpty(), (it.str("averageBitrate") ?: it.str("bitrate"))?.toIntOrNull()?.div(1000) ?: 0) } ?: return null
        val expiresIn = data.str("expiresInSeconds")?.toLongOrNull() ?: 3600
        return ResolvedStream(
            url = best.str("url")!!,
            mime = best.str("mimeType")!!.substringBefore(";"),
            kbps = ((best.str("averageBitrate") ?: best.str("bitrate"))?.toIntOrNull() ?: 0) / 1000,
            contentLength = best.str("contentLength")?.toLongOrNull() ?: -1,
            expiresAtMs = System.currentTimeMillis() + expiresIn * 1000 - 10 * 60_000,
            via = "direct",
            itag = best.str("itag")?.toIntOrNull() ?: 0,
        )
    }

    /** As the signed-in user: the first of YouTube's apps that answers with audio. Null when none does. */
    private fun viaAccount(videoId: String): ResolvedStream? {
        val (playerId, timestamp) = try { solver.currentPlayer() } catch (e: Exception) { Log.w("RelStream", "player script: $e"); return null }
        for (client in InnerTube.PlayerClient.entries) {
            try {
                val res = innerTube.signedInPlayer(client, videoId, timestamp)
                val status = res.str("playabilityStatus", "status")
                if (status != "OK") {
                    Log.i("RelStream", "$videoId as ${client.name}: $status (${res.str("playabilityStatus", "reason")})")
                    continue
                }
                val data = res.obj("streamingData") ?: continue
                val audio = data.arr("adaptiveFormats").orEmpty().mapNotNull { it as? JsonObject }
                    .filter { it.str("mimeType")?.startsWith("audio/") == true && it.arr("drmFamilies").isNullOrEmpty() }
                    .filter { it.str("url") != null || it.str("signatureCipher") != null }
                    .filter { it.obj("audioTrack")?.str("audioIsDefault") != "false" }
                val best = audio.firstOrNull { it.str("itag")?.toIntOrNull() == rememberedItag(videoId) }
                    ?: audio.pick { worth(it.str("mimeType").orEmpty(), (it.str("averageBitrate") ?: it.str("bitrate"))?.toIntOrNull()?.div(1000) ?: 0) }
                    ?: continue
                val expiresIn = data.str("expiresInSeconds")?.toLongOrNull() ?: 3600
                return ResolvedStream(
                    url = unlock(playerId, best.str("url"), best.str("signatureCipher")),
                    mime = best.str("mimeType")!!.substringBefore(";"),
                    kbps = ((best.str("averageBitrate") ?: best.str("bitrate"))?.toIntOrNull() ?: 0) / 1000,
                    contentLength = best.str("contentLength")?.toLongOrNull() ?: -1,
                    expiresAtMs = System.currentTimeMillis() + expiresIn * 1000 - 10 * 60_000,
                    via = "account (${client.name})",
                    itag = best.str("itag")?.toIntOrNull() ?: 0,
                )
            } catch (e: Exception) {
                Log.w("RelStream", "$videoId as ${client.name}: $e")
            }
        }
        return null
    }

    /** A playable link: the signature put back (ciphered links) and YouTube's "n" throttling parameter solved. */
    private fun unlock(playerId: String, direct: String?, cipher: String?): String {
        var sig: String? = null
        var param = "signature"
        val base = direct ?: run {
            val q = cipher!!.split('&').associate { Uri.decode(it.substringBefore('=')) to Uri.decode(it.substringAfter('=', "")) }
            sig = q["s"]
            param = q["sp"] ?: param
            q["url"]?.takeIf { sig != null } ?: throw StreamException("Couldn't read this song's link")
        }
        val uri = Uri.parse(base)
        val n = uri.getQueryParameter("n")
        if (sig == null && n == null) return base
        val (solvedSig, solvedN) = solver.solve(playerId, sig, n)
        val out = uri.buildUpon().clearQuery()
        uri.queryParameterNames.filter { it != "n" && it != param }.forEach { k -> uri.getQueryParameters(k).forEach { out.appendQueryParameter(k, it) } }
        (solvedN ?: n)?.let { out.appendQueryParameter("n", it) }
        if (sig != null) out.appendQueryParameter(param, solvedSig ?: throw StreamException("Couldn't unlock this song"))
        return out.build().toString()
    }

    private val videos = ConcurrentHashMap<String, Pair<String, Long>>()

    /**
     * A picture-only stream of a video for the player's Video view (the sound keeps coming from the song): MP4 at
     * 480p at most (360p with data saver), so it stays light. Blocking.
     */
    fun videoUrl(videoId: String): String {
        videos[videoId]?.let { (url, until) -> if (System.currentTimeMillis() < until) return url }
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        val cap = if (dataSaver()) 360 else 480
        val progressive = info.videoOnlyStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.format?.mimeType == "video/mp4" }
        val best = progressive.filter { it.height in 1..cap }.maxByOrNull { it.height } ?: progressive.minByOrNull { it.height }
            ?: info.videoStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }.minByOrNull { it.height }
            ?: throw StreamException("No video for this song")
        videos[videoId] = best.content to System.currentTimeMillis() + 3 * 3_600_000L
        return best.content
    }

    private fun viaNewPipe(videoId: String): ResolvedStream {
        val info = try {
            StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        } catch (e: AgeRestrictedContentException) {
            throw StreamException("This song is age-restricted", e)
        } catch (e: Exception) {
            throw StreamException(e.message ?: "Couldn't load this song", e)
        }
        val playable = info.audioStreams
            .filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .filter { it.audioTrackType == null || it.audioTrackType.toString() == "ORIGINAL" }
        val best = playable.firstOrNull { it.itag == rememberedItag(videoId) } ?: playable
            .pick { worth(it.format?.mimeType ?: "", it.averageBitrate.takeIf { b -> b > 0 } ?: (it.bitrate / 1000)) }
            ?: throw StreamException("No playable audio for this song")
        val expire = Uri.parse(best.content).getQueryParameter("expire")?.toLongOrNull()?.let { it * 1000 - 10 * 60_000 }
            ?: (System.currentTimeMillis() + 60 * 60_000)
        return ResolvedStream(
            url = best.content,
            mime = best.format?.mimeType ?: "audio/*",
            kbps = best.averageBitrate.takeIf { it > 0 } ?: (best.bitrate / 1000),
            contentLength = best.itagItem?.contentLength ?: -1,
            expiresAtMs = expire,
            via = "NewPipe",
            itag = best.itag,
        )
    }

    private companion object { val RANGE = Regex("&range=[^&]*") }

    /** The best of [this] by [worth], or with data saver on, the smallest. */
    private fun <T> List<T>.pick(worth: (T) -> Double): T? = if (dataSaver()) minByOrNull(worth) else maxByOrNull(worth)

    /** Opus sounds as good as AAC at a lower bitrate, so it's weighted up when comparing. */
    private fun worth(mime: String, kbps: Int): Double = (kbps.takeIf { it > 0 } ?: 128) * if (mime.contains("webm")) 1.3 else 1.0
}
