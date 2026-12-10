package com.relentless.music.data.stream

import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okio.Buffer
import okio.BufferedSource
import okio.Source
import okio.Timeout
import okio.buffer
import java.io.IOException

/**
 * YouTube's stream servers slow a long open-ended read down to about playback speed, which made downloads take as
 * long as the song. Short range requests come at full line speed, so a long read is served here as one continuous
 * response stitched from [chunk]-sized pieces (yt-dlp's `range` parameter). Short reads pass straight through.
 */
class ChunkedStreams(private val client: () -> OkHttpClient, private val chunk: Long = 1L shl 20) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val req = chain.request()
        val url = req.url
        if (req.method != "GET" || !url.host.endsWith("googlevideo.com") || url.queryParameter("range") != null) return chain.proceed(req)
        val total = url.queryParameter("clen")?.toLongOrNull() ?: return chain.proceed(req)
        val asked = req.header("Range")
        val m = asked?.let { Regex("bytes=(\\d+)-(\\d*)").find(it) }
        val from = m?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val end = (m?.groupValues?.get(2)?.toLongOrNull() ?: (total - 1)).coerceAtMost(total - 1)
        if (from > end || end - from + 1 <= chunk) return chain.proceed(req)

        val first = fetch(req, from, minOf(end, from + chunk - 1))
        if (!first.isSuccessful) return first
        val type = first.body.contentType()
        val body = StitchedBody(req, from, end, first, type)
        return first.newBuilder()
            .code(if (asked != null) 206 else 200)
            .message(if (asked != null) "Partial Content" else "OK")
            .header("Content-Length", (end - from + 1).toString())
            .apply { if (asked != null) header("Content-Range", "bytes $from-$end/$total") else removeHeader("Content-Range") }
            .body(body)
            .build()
    }

    private fun piece(req: Request, a: Long, b: Long): Request =
        req.newBuilder().url(req.url.newBuilder().addQueryParameter("range", "$a-$b").build()).removeHeader("Range").build()

    private fun fetch(req: Request, a: Long, b: Long): Response = client().newCall(piece(req, a, b)).execute()

    private inner class StitchedBody(
        private val req: Request, from: Long, private val end: Long, first: Response, private val type: MediaType?,
    ) : ResponseBody() {
        private var current: Response? = first
        /** The first byte the current piece doesn't cover. */
        private var next = minOf(end, from + chunk - 1) + 1

        private val stitched = object : Source {
            override fun read(sink: Buffer, byteCount: Long): Long {
                while (true) {
                    val r = current ?: return -1
                    val n = r.body.source().read(sink, byteCount)
                    if (n != -1L) return n
                    r.close()
                    if (next > end) { current = null; return -1 }
                    val b = minOf(end, next + chunk - 1)
                    val resp = fetch(req, next, b)
                    if (!resp.isSuccessful) { resp.close(); current = null; throw PieceRefused(resp.code) }
                    current = resp
                    next = b + 1
                }
            }

            override fun timeout() = Timeout.NONE
            override fun close() { current?.close(); current = null }
        }
        private val buffered = stitched.buffer()

        private val length = end - from + 1

        override fun contentType() = type
        override fun contentLength() = length
        override fun source(): BufferedSource = buffered
    }
}

/** A piece of a stitched stream the server refused partway through (often 403: the link stopped being accepted). */
class PieceRefused(val code: Int) : IOException("Stream piece refused: HTTP $code")

