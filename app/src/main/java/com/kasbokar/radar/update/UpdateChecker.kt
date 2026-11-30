package com.kasbokar.radar.update

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URL
import javax.net.ssl.HttpsURLConnection

/** Contents of https://kasbokarapp.com/radar/version.json */
@Serializable
data class VersionInfo(val versionCode: Int, val versionName: String, val apkUrl: String, val notes: String = "")

sealed class UpdateResult {
    data class Available(val info: VersionInfo) : UpdateResult()
    data object UpToDate : UpdateResult()
    data class Failed(val reason: String) : UpdateResult()
}

/**
 * RADAR's ONLY network code. One HTTPS GET of a small public static file.
 * - Sends no user data, no identifiers, no analytics: no query string, no cookies, a fixed User-Agent "RADAR"
 *   (instead of the default one that contains the phone model), no request body.
 * - Only trusts download links on kasbokarapp.com over HTTPS.
 * Like any web request, the server can see the phone's IP address; nothing else is sent.
 */
object UpdateChecker {
    const val URL_VERSION = "https://kasbokarapp.com/radar/version.json"
    private const val MAX_BYTES = 16 * 1024
    private val json = Json { ignoreUnknownKeys = true }

    fun isTrustedApkUrl(u: String): Boolean = u.startsWith("https://kasbokarapp.com/") && !u.contains('@') && !u.contains("..")

    /** Pure decision logic (unit-tested). */
    fun evaluate(body: String, currentVersionCode: Int): UpdateResult {
        val info = runCatching { json.decodeFromString<VersionInfo>(body) }.getOrNull() ?: return UpdateResult.Failed("پاسخ سرور قابل خواندن نبود")
        if (!isTrustedApkUrl(info.apkUrl)) return UpdateResult.Failed("لینک دانلود معتبر نبود")
        return if (info.versionCode > currentVersionCode) UpdateResult.Available(info) else UpdateResult.UpToDate
    }

    /** Blocking; call from a background thread. */
    fun check(currentVersionCode: Int): UpdateResult = runCatching {
        val c = (URL(URL_VERSION).openConnection() as HttpsURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000; readTimeout = 10_000
            useCaches = false; instanceFollowRedirects = true; doOutput = false
            setRequestProperty("User-Agent", "RADAR")
            setRequestProperty("Accept", "application/json")
        }
        try {
            if (c.responseCode != 200) return UpdateResult.Failed("سرور پاسخ نداد (${c.responseCode})")
            if (c.url.protocol != "https" || c.url.host != "kasbokarapp.com") return UpdateResult.Failed("آدرس پاسخ معتبر نبود")
            val bytes = c.inputStream.use { ins ->
                val buf = java.io.ByteArrayOutputStream(); val chunk = ByteArray(4096)
                while (true) { val n = ins.read(chunk); if (n < 0) break; buf.write(chunk, 0, n); if (buf.size() > MAX_BYTES) error("too big") }
                buf.toByteArray()
            }
            evaluate(String(bytes, Charsets.UTF_8), currentVersionCode)
        } finally { c.disconnect() }
    }.getOrElse { UpdateResult.Failed("اتصال برقرار نشد؛ اینترنت را بررسی کن") }
}
