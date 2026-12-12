// Adapted from Prism (https://github.com/Yigder/Prism), GPL-3.0-or-later.
package com.relentless.music.data.yt

import com.relentless.music.data.account.Account
import com.relentless.music.data.account.AccountStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.util.Locale

class InnerTubeException(message: String, val code: Int = 0) : IOException(message)

/**
 * Client for YouTube Music's private "InnerTube" API, the one music.youtube.com itself uses. Signed-in requests carry
 * the session cookies plus a SAPISIDHASH header; a brand channel is selected with `onBehalfOfUser`.
 */
class InnerTube(
    private val http: OkHttpClient,
    private val accounts: AccountStore,
    /** Last answers to page requests, shown when offline. */
    private val cache: ResponseCache? = null,
    private val isOnline: () -> Boolean = { true },
) {
    companion object {
        const val BASE = "https://music.youtube.com/youtubei/v1/"
        const val ORIGIN = "https://music.youtube.com"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36"
        /** The YouTube Music Android app's version, whose lyrics pages carry time-synced lines. */
        const val ANDROID_MUSIC_VERSION = "7.27.52"
        /** The visionOS YouTube app's version (NewPipe 0.26.5's). Newer NewPipe releases have the current one. */
        const val VISIONOS_VERSION = "1.02"
        private val JSON_TYPE = "application/json".toMediaType()
        val json = Json { ignoreUnknownKeys = true; isLenient = true }
    }

    private val account: Account get() = accounts.current
    val signedIn: Boolean get() = account.signedIn

    @Volatile var clientVersion = "1.20260928.13.00"
        private set
    @Volatile private var versionChecked = false
    private val versionLock = Mutex()

    /**
     * Set after YouTube refused a request as "invalid argument" and the plain version went through: from then on the
     * brand delegation and visitor id are left out for this session (seen right after signing in).
     */
    @Volatile private var plainContext = false

    private val hl: String get() = if (plainContext) "en" else
        Locale.getDefault().language.lowercase().takeIf { it.matches(Regex("[a-z]{2,3}")) } ?: "en"
    /** Regions that aren't countries ("419") make YouTube refuse requests. */
    private val gl: String get() = if (plainContext) "US" else
        Locale.getDefault().country.uppercase().takeIf { it.matches(Regex("[A-Z]{2}")) } ?: "US"

    /** A brand channel's id when one is in use (DATASYNC_ID "brand||user"), else null. */
    private fun onBehalfOfUser(): String? {
        if (plainContext) return null
        val parts = account.dataSyncId.split("||")
        return parts[0].takeIf { parts.size > 1 && parts[1].isNotBlank() && it.isNotBlank() }
    }

    private fun sha1(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun sapisid(cookie: String): String? = cookie.split(";").map { it.trim() }.firstNotNullOfOrNull { part ->
        part.takeIf { it.startsWith("SAPISID=") || it.startsWith("__Secure-3PAPISID=") }?.substringAfter('=')
    }

    /** Same scheme as ytmusicapi's browser auth. */
    private fun authorization(cookie: String, origin: String = ORIGIN): String? {
        val id = sapisid(cookie) ?: return null
        val ts = System.currentTimeMillis() / 1000
        return "SAPISIDHASH ${ts}_${sha1("$ts $id $origin")}"
    }

    /** [us] asks as an English-speaking visitor in the United States, for what only that feed has. */
    private fun context(anonymous: Boolean, us: Boolean = false): JsonObject = buildJsonObject {
        putJsonObject("client") {
            put("clientName", "WEB_REMIX")
            put("clientVersion", clientVersion)
            put("hl", if (us) "en" else hl)
            put("gl", if (us) "US" else gl)
            put("platform", "DESKTOP")
            put("userAgent", USER_AGENT)
            if (account.visitorData.isNotBlank() && !plainContext && !us) put("visitorData", account.visitorData)
        }
        putJsonObject("user") {
            if (account.signedIn && !anonymous) onBehalfOfUser()?.let { put("onBehalfOfUser", it) }
        }
    }

    private fun Request.Builder.webHeaders(anonymous: Boolean, us: Boolean = false): Request.Builder {
        val a = account
        header("User-Agent", USER_AGENT)
        header("Origin", ORIGIN)
        header("Referer", "$ORIGIN/")
        header("X-Origin", ORIGIN)
        header("X-YouTube-Client-Name", "67")
        header("X-YouTube-Client-Version", clientVersion)
        if (a.visitorData.isNotBlank() && !plainContext && !us) header("X-Goog-Visitor-Id", a.visitorData)
        if (a.signedIn && !anonymous) {
            header("Cookie", a.cookie)
            authorization(a.cookie)?.let { header("Authorization", it) }
            header("X-Goog-AuthUser", a.authUser.toString())
        }
        return this
    }

    /** Reads the live web client version (and a visitor id) once, so requests look like today's web app. */
    private suspend fun ensureClientVersion() {
        if (versionChecked) return
        versionLock.withLock {
            if (versionChecked) return
            runCatching {
                val req = Request.Builder().url(ORIGIN).header("User-Agent", USER_AGENT).build()
                val html = http.newCall(req).execute().use { it.body.string() }
                Regex("\"INNERTUBE_CLIENT_VERSION\":\"([^\"]+)\"").find(html)?.groupValues?.get(1)?.let { clientVersion = it }
                if (account.visitorData.isBlank()) {
                    Regex("\"VISITOR_DATA\":\"([^\"]+)\"").find(html)?.groupValues?.get(1)?.let(accounts::setVisitorData)
                }
                // Only a read that went through counts: one made offline is tried again once back online.
                versionChecked = true
            }
        }
    }

    /** VISITOR_DATA and DATASYNC_ID for a freshly signed-in cookie. */
    suspend fun sessionInfo(cookie: String): Pair<String?, String?> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url(ORIGIN).header("User-Agent", USER_AGENT).header("Cookie", cookie).build()
            val html = http.newCall(req).execute().use { it.body.string() }
            Regex("\"VISITOR_DATA\":\"([^\"]+)\"").find(html)?.groupValues?.get(1) to
                Regex("\"DATASYNC_ID\":\"([^\"]+)\"").find(html)?.groupValues?.get(1)
        }.getOrDefault(null to null)
    }

    /**
     * Pages (browse, next) are kept as they come in, per account. Offline they come from the phone straight away;
     * a request that fails for want of a connection falls back to the kept copy too. Edits are never kept.
     */
    suspend fun post(endpoint: String, body: JsonObject = JsonObject(emptyMap()), query: String = ""): JsonObject =
        withContext(Dispatchers.IO) {
            val a = account
            val key = if ((endpoint == "browse" || endpoint == "next") && cache != null)
                "$endpoint|$query|$body|${a.cookie.hashCode()}|${a.dataSyncId}|${a.authUser}" else null
            if (key != null && !isOnline()) return@withContext cache!!.get(key) ?: throw java.net.UnknownHostException("offline")
            try {
                postOnline(endpoint, body, query).also { res -> key?.let { cache!!.put(it, res) } }
            } catch (e: IOException) {
                if (e is InnerTubeException || key == null) throw e
                cache!!.get(key) ?: throw e
            }
        }

    private suspend fun postOnline(endpoint: String, body: JsonObject, query: String): JsonObject {
        ensureClientVersion()
        return try {
            postOnce(endpoint, body, query, anonymous = false)
        } catch (e: InnerTubeException) {
            if (e.code != 400 || plainContext) throw e
            plainContext = true
            try { postOnce(endpoint, body, query, anonymous = false) } catch (again: InnerTubeException) { plainContext = false; throw e }
        }
    }

    /** Without the account: searches (so every keystroke doesn't land in the account's search history). */
    suspend fun postAnonymous(endpoint: String, body: JsonObject = JsonObject(emptyMap()), query: String = "", us: Boolean = false): JsonObject =
        withContext(Dispatchers.IO) {
            ensureClientVersion()
            postOnce(endpoint, body, query, anonymous = true, us = us)
        }

    private fun postOnce(endpoint: String, body: JsonObject, query: String, anonymous: Boolean, us: Boolean = false): JsonObject {
        val payload = buildJsonObject {
            put("context", context(anonymous, us))
            body.forEach { (k, v) -> put(k, v) }
        }
        val req = Request.Builder()
            .url("$BASE$endpoint?prettyPrint=false$query")
            .post(payload.toString().toRequestBody(JSON_TYPE))
            .webHeaders(anonymous, us)
            .build()
        return http.newCall(req).execute().use { resp -> readJson(resp.code, resp.isSuccessful, resp.body.string()) }
    }

    private fun readJson(code: Int, ok: Boolean, text: String): JsonObject {
        if (!ok) {
            val msg = runCatching { json.parseToJsonElement(text).str("error", "message") }.getOrNull()
            throw InnerTubeException(msg ?: "YouTube Music returned HTTP $code", code)
        }
        return json.parseToJsonElement(text).jsonObject
    }

    /**
     * The channels of the Google account at [authUser] in [cookie]'s session, as YouTube's account switcher lists
     * them (the account's own channel and its brand accounts). Null when there's no Google account at that index.
     */
    suspend fun accountsList(authUser: Int, cookie: String = account.cookie): JsonObject? = withContext(Dispatchers.IO) {
        ensureClientVersion()
        val auth = authorization(cookie) ?: return@withContext null
        val req = Request.Builder()
            .url("${BASE}account/accounts_list?prettyPrint=false")
            .post(buildJsonObject { put("context", context(anonymous = true)) }.toString().toRequestBody(JSON_TYPE))
            .webHeaders(anonymous = true)
            .header("Cookie", cookie)
            .header("Authorization", auth)
            .header("X-Goog-AuthUser", authUser.toString())
            .build()
        runCatching {
            http.newCall(req).execute().use { r -> if (r.isSuccessful) json.parseToJsonElement(r.body.string()).jsonObject else null }
        }.getOrNull()
    }

    /** As the YouTube Music Android app (anonymously): its lyrics pages carry time-synced lines. */
    suspend fun androidMusicPost(endpoint: String, body: JsonObject): JsonObject = withContext(Dispatchers.IO) {
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "ANDROID_MUSIC")
                    put("clientVersion", ANDROID_MUSIC_VERSION)
                    put("androidSdkVersion", 30)
                    put("osName", "Android")
                    put("osVersion", "11")
                    put("hl", hl)
                    put("gl", gl)
                }
            }
            body.forEach { (k, v) -> put(k, v) }
        }
        val req = Request.Builder()
            .url("${BASE}$endpoint?prettyPrint=false")
            .post(payload.toString().toRequestBody(JSON_TYPE))
            .header("User-Agent", "com.google.android.apps.youtube.music/$ANDROID_MUSIC_VERSION (Linux; U; Android 11) gzip")
            .header("X-YouTube-Client-Name", "21")
            .header("X-YouTube-Client-Version", ANDROID_MUSIC_VERSION)
            .build()
        http.newCall(req).execute().use { r -> readJson(r.code, r.isSuccessful, r.body.string()) }
    }

    /**
     * The YouTube apps that can be asked for a song's audio with the account, for what a signed-out visitor is refused
     * (age-restricted, Premium-only). Names and versions are yt-dlp's, as Prism uses them.
     */
    enum class PlayerClient(
        val clientName: String, val nameId: Int, val version: String, val userAgent: String,
        val extra: Map<String, String> = emptyMap(),
    ) {
        TV_SAMSUNG(
            "TVHTML5", 7, "5.20260707",
            "Mozilla/5.0 (SMART-TV; Linux; Tizen 2.4.0) AppleWebKit/538.1 (KHTML, like Gecko) Version/2.4.0 TV Safari/538.1",
            mapOf("deviceMake" to "Samsung", "deviceModel" to "UKS9800", "osName" to "Tizen", "osVersion" to "2.4.0"),
        ),
        WEB_EMBEDDED(
            "WEB_EMBEDDED_PLAYER", 56, "2.20260708.00.00",
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/15.5 Safari/605.1.15,gzip(gfe)",
        ),
        TV_OLD("TVHTML5", 7, "5.20260707", "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version"),
    }

    /**
     * A song's player response as the signed-in user. [signatureTimestamp] is the current player script's, so the
     * links' signatures can be solved with it. Blocking.
     */
    fun signedInPlayer(client: PlayerClient, videoId: String, signatureTimestamp: Int): JsonObject {
        val a = account
        val origin = "https://www.youtube.com"
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", client.clientName)
                    put("clientVersion", client.version)
                    client.extra.forEach { (k, v) -> put(k, v) }
                    put("hl", hl)
                    put("gl", gl)
                    put("userAgent", client.userAgent)
                    if (a.visitorData.isNotBlank()) put("visitorData", a.visitorData)
                }
                putJsonObject("user") { onBehalfOfUser()?.let { put("onBehalfOfUser", it) } }
            }
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
            putJsonObject("playbackContext") {
                putJsonObject("contentPlaybackContext") {
                    put("html5Preference", "HTML5_PREF_WANTS")
                    put("signatureTimestamp", signatureTimestamp)
                }
            }
        }
        val req = Request.Builder()
            .url("$origin/youtubei/v1/player?prettyPrint=false")
            .post(payload.toString().toRequestBody(JSON_TYPE))
            .header("User-Agent", client.userAgent)
            .header("Origin", origin)
            .header("Referer", "$origin/")
            .header("X-Origin", origin)
            .header("X-YouTube-Client-Name", client.nameId.toString())
            .header("X-YouTube-Client-Version", client.version)
            .header("Cookie", a.cookie)
            .header("X-Goog-AuthUser", a.authUser.toString())
            .apply {
                if (a.visitorData.isNotBlank()) header("X-Goog-Visitor-Id", a.visitorData)
                authorization(a.cookie, origin)?.let { header("Authorization", it) }
            }
            .build()
        return http.newCall(req).execute().use { r -> readJson(r.code, r.isSuccessful, r.body.string()) }
    }

    @Volatile private var visionVisitor: String? = null

    private fun visionOsPost(endpoint: String, body: JsonObject, visitor: String?): JsonObject {
        val payload = buildJsonObject {
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "VISIONOS")
                    put("clientVersion", VISIONOS_VERSION)
                    put("clientScreen", "WATCH")
                    put("platform", "MOBILE")
                    put("deviceMake", "Apple")
                    put("deviceModel", "RealityDevice14,1")
                    put("osName", "visionOS")
                    put("osVersion", "25.6.0.23O471")
                    put("hl", hl)
                    put("gl", gl)
                    put("utcOffsetMinutes", 0)
                    if (visitor != null) put("visitorData", visitor)
                }
            }
            body.forEach { (k, v) -> put(k, v) }
        }
        val req = Request.Builder()
            .url("https://www.youtube.com/youtubei/v1/$endpoint?prettyPrint=false")
            .post(payload.toString().toRequestBody(JSON_TYPE))
            .header("User-Agent", "com.google.visionos.youtube/$VISIONOS_VERSION(RealityDevice14,1; U; CPU visionOS 25_6_0 like Mac OS X; $gl)")
            .header("X-Goog-Api-Format-Version", "2")
            .header("X-YouTube-Client-Name", "101")
            .header("X-YouTube-Client-Version", VISIONOS_VERSION)
            .apply { if (visitor != null) header("X-Goog-Visitor-Id", visitor) }
            .build()
        return http.newCall(req).execute().use { r -> readJson(r.code, r.isSuccessful, r.body.string()) }
    }

    private fun visionVisitor(): String =
        visionVisitor ?: (visionOsPost("visitor_id", JsonObject(emptyMap()), null).str("responseContext", "visitorData")
            ?: throw InnerTubeException("No visitor id")).also { visionVisitor = it }

    /**
     * A song's player response as YouTube's visionOS app, anonymously: one quick request whose stream links need no
     * signature solving and are served whole. Without a visitor id YouTube answers with a bot check, so one is kept;
     * a bot check later gets a fresh id and one more try. Blocking.
     */
    fun visionOsPlayer(videoId: String): JsonObject {
        val body = buildJsonObject {
            put("videoId", videoId)
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }
        val res = visionOsPost("player", body, visionVisitor())
        val botCheck = res.str("playabilityStatus", "status") == "LOGIN_REQUIRED" &&
            res.str("playabilityStatus", "reason")?.contains("bot", ignoreCase = true) == true
        if (!botCheck) return res
        visionVisitor = null
        return visionOsPost("player", body, visionVisitor())
    }
}
