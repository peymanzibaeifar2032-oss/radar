package com.kasbokar.radar.research

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLException
import kotlin.coroutines.resume

enum class RFail { DISABLED, NEEDS_SETUP, OFFLINE, TIMEOUT, NOT_CONFIGURED, UNAUTHORIZED, RATE_LIMIT, DAILY_CAP, BUSY, NO_RESULTS, SERVER, BAD_RESPONSE, CANCELLED }

sealed class RResult<out T> {
    data class Ok<T>(val value: T) : RResult<T>()
    data class Fail(val kind: RFail, val message: String, val retryAfterSec: Int? = null) : RResult<Nothing>()
}

fun failText(kind: RFail): String = when (kind) {
    RFail.DISABLED -> "تحقیق در تنظیمات خاموش است."
    RFail.NEEDS_SETUP -> "تحقیق هنوز راه‌اندازی نشده: کد اتصال را در تنظیمات تحقیق وارد کن."
    RFail.OFFLINE -> "اینترنت در دسترس نیست. تحقیق‌های قبلی همچنان قابل مشاهده‌اند."
    RFail.TIMEOUT -> "سرور دیر جواب داد. دوباره تلاش کن."
    RFail.NOT_CONFIGURED -> "تحقیق روی سرور سایت هنوز راه‌اندازی نشده است (کلیدهای سرویس تنظیم نشده‌اند)."
    RFail.UNAUTHORIZED -> "کد اتصال نامعتبر یا منقضی است. یک کد تازه از پنل سایت بساز."
    RFail.RATE_LIMIT -> "درخواست‌ها زیاد بود؛ کمی بعد دوباره تلاش کن."
    RFail.DAILY_CAP -> "سقف تحقیق امروز پر شده است."
    RFail.BUSY -> "یک تحقیق دیگر در حال انجام است."
    RFail.NO_RESULTS -> "نتیجه‌ای پیدا نشد. سؤال را دقیق‌تر یا کلی‌تر بنویس."
    RFail.SERVER -> "سرویس جست‌وجو در دسترس نیست. بعداً تلاش کن."
    RFail.BAD_RESPONSE -> "پاسخ سرور قابل خواندن نبود."
    RFail.CANCELLED -> "تحقیق لغو شد."
}

/** Transport for RADAR Research. The real implementation only talks to the user-configured https server. */
interface ResearchClient {
    suspend fun status(server: String, token: String?): RResult<RStatus>
    suspend fun run(server: String, token: String, request: RRequest): RResult<RResponse>
    suspend fun followup(server: String, token: String, request: RFollowupRequest): RResult<RFollowupResponse>
    suspend fun syncGet(server: String, token: String): RResult<RSyncList>
    suspend fun syncPush(server: String, token: String, request: RSyncPush): RResult<RSyncPushResult>
}

class HttpResearchClient(private val connectTimeoutMs: Int = 15_000, private val readTimeoutMs: Int = 120_000) : ResearchClient {
    override suspend fun status(server: String, token: String?): RResult<RStatus> =
        exchange(server, "GET", token, null).let { r ->
            when (r) {
                is RResult.Fail -> if (r.kind == RFail.NOT_CONFIGURED) RResult.Ok(RStatus(configured = false)) else r
                is RResult.Ok -> runCatching { RResult.Ok(ResearchJson.decodeFromString<RStatus>(r.value.second)) }.getOrElse { RResult.Fail(RFail.BAD_RESPONSE, failText(RFail.BAD_RESPONSE)) }
            }
        }

    override suspend fun run(server: String, token: String, request: RRequest): RResult<RResponse> =
        when (val r = exchange(server, "POST", token, ResearchJson.encodeToString(RRequest.serializer(), request))) {
            is RResult.Fail -> r
            is RResult.Ok -> ResearchParse.response(r.value.first, r.value.second)
        }
    override suspend fun followup(server: String, token: String, request: RFollowupRequest): RResult<RFollowupResponse> =
        when (val r = exchange(server, "POST", token, ResearchJson.encodeToString(RFollowupRequest.serializer(), request))) {
            is RResult.Fail -> r
            is RResult.Ok -> runCatching {
                val body = ResearchJson.decodeFromString(RFollowupResponse.serializer(), r.value.second)
                if (body.error != null && body.answer.isBlank()) RResult.Fail(if (r.value.first == 429) RFail.DAILY_CAP else RFail.SERVER, body.message ?: body.error)
                else RResult.Ok(body)
            }.getOrElse { RResult.Fail(RFail.BAD_RESPONSE, failText(RFail.BAD_RESPONSE)) }
        }

    override suspend fun syncGet(server: String, token: String): RResult<RSyncList> =
        when (val r = exchange(server, "GET", token, null, "/api/radar-research/sync")) {
            is RResult.Fail -> r
            is RResult.Ok -> {
                val (code, body) = r.value
                val parsed = runCatching { ResearchJson.decodeFromString(RSyncList.serializer(), body) }.getOrNull()
                if (code == 403 || parsed?.error == "need_google") RResult.Fail(RFail.NEEDS_SETUP, parsed?.message ?: "برای همگام‌سازی با گوگل وارد شو")
                else if (code in 200..299 && parsed != null) RResult.Ok(parsed)
                else RResult.Fail(RFail.SERVER, parsed?.message ?: "همگام‌سازی انجام نشد.")
            }
        }
    override suspend fun syncPush(server: String, token: String, request: RSyncPush): RResult<RSyncPushResult> =
        when (val r = exchange(server, "POST", token, ResearchJson.encodeToString(RSyncPush.serializer(), request), "/api/radar-research/sync")) {
            is RResult.Fail -> r
            is RResult.Ok -> {
                val (code, body) = r.value
                val parsed = runCatching { ResearchJson.decodeFromString(RSyncPushResult.serializer(), body) }.getOrNull()
                if (code == 403 || parsed?.error == "need_google") RResult.Fail(RFail.NEEDS_SETUP, parsed?.message ?: "برای همگام‌سازی با گوگل وارد شو")
                else if (code in 200..299 && parsed != null) RResult.Ok(parsed)
                else RResult.Fail(RFail.SERVER, parsed?.message ?: "همگام‌سازی انجام نشد.")
            }
        }
    private suspend fun exchange(server: String, method: String, token: String?, body: String?, path: String = "/api/radar-research"): RResult<Pair<Int, String>> = withContext(Dispatchers.IO) {
        val base = ResearchUrls.safeServer(server) ?: return@withContext RResult.Fail(RFail.NEEDS_SETUP, "آدرس سرور باید با https شروع شود.")
        val conn = (URL("$base$path").openConnection() as? HttpsURLConnection)
            ?: return@withContext RResult.Fail(RFail.NEEDS_SETUP, "فقط اتصال امن https مجاز است.")
        suspendCancellableCoroutine<RResult<Pair<Int, String>>> { cont ->
            cont.invokeOnCancellation { runCatching { conn.disconnect() } }
            val result: RResult<Pair<Int, String>> = try {
                conn.requestMethod = method
                conn.connectTimeout = connectTimeoutMs
                conn.readTimeout = readTimeoutMs
                conn.instanceFollowRedirects = false
                conn.useCaches = false
                conn.setRequestProperty("User-Agent", "RADAR")
                conn.setRequestProperty("Accept", "application/json")
                if (token != null) conn.setRequestProperty("Authorization", "Bearer $token")
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.use { s -> s.readBytesLimited(2 * 1024 * 1024).toString(Charsets.UTF_8) } ?: ""
                ResearchParse.httpStatus(code, text)
            } catch (e: SocketTimeoutException) {
                RResult.Fail(RFail.TIMEOUT, failText(RFail.TIMEOUT))
            } catch (e: UnknownHostException) {
                RResult.Fail(RFail.OFFLINE, failText(RFail.OFFLINE))
            } catch (e: ConnectException) {
                RResult.Fail(RFail.OFFLINE, failText(RFail.OFFLINE))
            } catch (e: SSLException) {
                RResult.Fail(RFail.SERVER, "اتصال امن برقرار نشد.")
            } catch (e: IOException) {
                if (cont.isActive) RResult.Fail(RFail.OFFLINE, failText(RFail.OFFLINE)) else RResult.Fail(RFail.CANCELLED, failText(RFail.CANCELLED))
            } finally {
                runCatching { conn.disconnect() }
            }
            if (cont.isActive) cont.resume(result)
        }
    }
}

private fun java.io.InputStream.readBytesLimited(max: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    while (true) {
        val n = read(buf); if (n < 0) break
        out.write(buf, 0, n)
        if (out.size() > max) throw IOException("response too large")
    }
    return out.toByteArray()
}

/** Pure parsing / mapping (unit-tested). */
object ResearchParse {
    fun httpStatus(code: Int, text: String): RResult<Pair<Int, String>> {
        if (code in 200..299) return RResult.Ok(code to text)
        val r = runCatching { ResearchJson.decodeFromString<RResponse>(text) }.getOrNull()
        val kind = when {
            code == 503 && r?.error == "not_configured" -> RFail.NOT_CONFIGURED
            code == 401 -> RFail.UNAUTHORIZED
            code == 429 && r?.error == "daily_cap" -> RFail.DAILY_CAP
            code == 429 && r?.error == "busy" -> RFail.BUSY
            code == 429 -> RFail.RATE_LIMIT
            code == 504 -> RFail.TIMEOUT
            code == 404 -> RFail.NOT_CONFIGURED
            else -> RFail.SERVER
        }
        return RResult.Fail(kind, failText(kind), r?.retryAfterSec)
    }

    /** Validates the body; drops non-https or duplicate sources and dangling source references. */
    fun response(code: Int, text: String): RResult<RResponse> {
        val r = runCatching { ResearchJson.decodeFromString<RResponse>(text) }.getOrNull()
            ?: return RResult.Fail(RFail.BAD_RESPONSE, failText(RFail.BAD_RESPONSE))
        if (r.error == "no_results") return RResult.Fail(RFail.NO_RESULTS, failText(RFail.NO_RESULTS))
        if (r.error != null) return RResult.Fail(RFail.SERVER, r.message?.take(200) ?: failText(RFail.SERVER))
        val seen = HashSet<String>()
        val sources = r.sources.mapNotNull { s ->
            val url = ResearchUrls.safeHttps(s.url) ?: return@mapNotNull null
            if (!seen.add(url) || s.id.isBlank()) null else s.copy(url = url, title = s.title.take(300).ifBlank { url }, relevance = s.relevance.coerceIn(0, 100))
        }.take(40)
        val ids = sources.map { it.id }.toSet()
        val findings = r.findings.filter { it.title.isNotBlank() }.map { it.copy(title = it.title.take(200), sourceIds = it.sourceIds.filter { id -> id in ids }) }.take(40)
        if (sources.isEmpty() && findings.isEmpty()) return RResult.Fail(RFail.NO_RESULTS, failText(RFail.NO_RESULTS))
        val dropped = r.sources.size - sources.size
        val warnings = r.warnings.map { it.take(300) } + if (dropped > 0) listOf("$dropped منبع نامعتبر یا تکراری کنار گذاشته شد.") else emptyList()
        return RResult.Ok(r.copy(sources = sources, findings = findings, warnings = warnings, status = if (r.status == "ok") "ok" else "partial"))
    }
}
