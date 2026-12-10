package com.relentless.music.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Request
import java.io.File

/** A newer version published on GitHub: its version, what changed, and where its APK is. */
data class Release(val version: String, val notes: String, val apkUrl: String, val pageUrl: String)

/**
 * Looks for a newer release on the project's GitHub page (each launch) and installs it on request.
 * The update is the same app signed with the same key, so Android keeps everything: sign-in, settings, history and
 * downloaded songs.
 */
class Updater(private val context: Context) {
    private val prefs = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }
    /** Its own client: GitHub needs none of the YouTube plumbing (or its cookies). */
    private val http = okhttp3.OkHttpClient()
    private var launchChecked = false
    /** A version turned down with "Later": not offered again at launch until the app restarts. */
    private var dismissed: String? = null

    private val _available = MutableStateFlow<Release?>(null)
    /** A release newer than this app, once found. */
    val available: StateFlow<Release?> = _available

    private val _progress = MutableStateFlow<Float?>(null)
    /** 0..1 while the new version downloads. */
    val progress: StateFlow<Float?> = _progress

    val currentVersion: String =
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "0"

    /** The check at launch: once per app run, so reopening the screen doesn't ask again after "Later". */
    suspend fun checkOnLaunch() {
        if (launchChecked) return
        launchChecked = true
        check()
        if (_available.value?.version == dismissed) _available.value = null
    }

    /** Asks GitHub for the latest release (at launch, and from Settings, which offers it even after "Later"). */
    suspend fun check(): Release? = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val release = runCatching {
            val req = Request.Builder().url(LATEST).header("Accept", "application/vnd.github+json").build()
            http.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val o = json.parseToJsonElement(res.body.string()).jsonObject
                val version = o.str("tag_name")?.removePrefix("v") ?: return@use null
                val apk = o["assets"]?.jsonArray?.map { it.jsonObject }
                    ?.firstOrNull { it.str("name")?.endsWith(".apk") == true }?.str("browser_download_url") ?: return@use null
                Release(version, o.str("body").orEmpty(), apk, o.str("html_url").orEmpty())
            }
        }.getOrNull()
        prefs.edit { putLong("checkedAt", now) }
        val newer = release?.takeIf { isNewer(it.version, currentVersion) }
        _available.value = newer
        newer
    }

    /** Downloads the release's APK (progress in [progress]), then hands it to Android's installer. */
    suspend fun install(release: Release) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val out = File(dir, "Relentless-${release.version}.apk")
            _progress.value = 0f
            try {
                http.newCall(Request.Builder().url(release.apkUrl).build()).execute().use { res ->
                    if (!res.isSuccessful) error("HTTP ${res.code}")
                    val total = res.body.contentLength().takeIf { it > 0 } ?: -1L
                    res.body.byteStream().use { input ->
                        out.outputStream().use { output ->
                            val buf = ByteArray(64 * 1024)
                            var read = 0L
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                read += n
                                if (total > 0) _progress.value = read.toFloat() / total
                            }
                        }
                    }
                }
                out
            } finally {
                _progress.value = null
            }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** "Later": this version isn't offered again until the next launch. */
    fun dismiss() { dismissed = _available.value?.version; _available.value = null }

    private fun JsonObject.str(key: String): String? = runCatching { this[key]?.jsonPrimitive?.content }.getOrNull()

    companion object {
        private const val LATEST = "https://api.github.com/repos/amine-fatnassi/Relentless/releases/latest"

        /** "1.10.0" is newer than "1.9.2": compared number by number. */
        fun isNewer(candidate: String, current: String): Boolean {
            fun parts(v: String) = v.split('.', '-').map { it.toIntOrNull() ?: 0 }
            val a = parts(candidate); val b = parts(current)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }; val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}
