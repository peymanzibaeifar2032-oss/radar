package com.kasbokar.radar.research

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI

/** Research types offered in the app (wire names match the server). */
object RType {
    const val INITIAL = "initial"; const val DEEP = "deep"; const val PROBLEM = "problem"; const val COMPARE = "compare"
    const val UPDATE = "update"; const val QUESTION = "question"; const val SIMILAR = "similar"
    val ALL = listOf(INITIAL, DEEP, QUESTION, PROBLEM, COMPARE, SIMILAR, UPDATE)
    fun label(t: String) = when (t) {
        INITIAL -> "تحقیق سریع"; DEEP -> "تحقیق عمیق"; PROBLEM -> "حل مشکل"; COMPARE -> "مقایسه‌ای"
        UPDATE -> "به‌روزرسانی"; QUESTION -> "سؤال اختصاصی"; SIMILAR -> "نمونه‌های مشابه"; else -> t
    }
    fun hint(t: String) = when (t) {
        INITIAL -> "مسیر کلی، منابع پایه و قدم‌های شروع"; DEEP -> "بررسی تخصصی یک موضوع"; PROBLEM -> "پیدا کردن راه‌حل یک مشکل یا خطا"
        COMPARE -> "مقایسهٔ ابزارها، روش‌ها یا محصولات"; UPDATE -> "اطلاعات تازه نسبت به تحقیق‌های قبلی"
        QUESTION -> "جواب یک سؤال مشخص"; SIMILAR -> "پروژه‌ها و افرادی با هدف مشابه"; else -> ""
    }
    /** Types that need a typed question / problem / topic. */
    fun needsText(t: String) = t == QUESTION || t == PROBLEM || t == COMPARE
}

/** The 11 result categories (server names) and the UI filter chips. */
object RCat {
    val ALL = listOf("path", "similar", "methods", "learning", "tools", "github", "experience", "risks", "costs", "ideas", "actions")
    fun label(c: String) = when (c) {
        "path" -> "مسیر پیشنهادی"; "similar" -> "نمونهٔ مشابه"; "methods" -> "روش اجرا"; "learning" -> "آموزش"
        "tools" -> "ابزار و فناوری"; "github" -> "GitHub و منابع فنی"; "experience" -> "تجربهٔ واقعی"; "risks" -> "مشکل و ریسک"
        "costs" -> "هزینه"; "ideas" -> "ایدهٔ تازه"; "actions" -> "اقدام بعدی"; else -> c
    }
    /** Filter chips requested in the spec: همه، آموزش، ابزار، نمونه مشابه، GitHub، تجربه، ایده، مشکلات، اقدامات */
    val FILTERS = listOf("all" to "همه", "learning" to "آموزش", "tools" to "ابزار", "similar" to "نمونه مشابه", "github" to "GitHub",
        "experience" to "تجربه", "ideas" to "ایده", "risks" to "مشکلات", "actions" to "اقدامات")
    fun matches(filter: String, category: String) = when (filter) {
        "all" -> true
        "actions" -> category == "actions" || category == "path"
        "risks" -> category == "risks"
        "tools" -> category == "tools" || category == "methods" || category == "costs"
        else -> category == filter
    }
}

object SourceTypeLabel {
    fun label(t: String) = when (t) {
        "github" -> "GitHub"; "video" -> "ویدئو"; "forum" -> "انجمن/تجربه"; "docs" -> "مستندات"; "article" -> "مقاله"; "reference" -> "مرجع"; else -> "وب‌سایت"
    }
}

object ResearchUrls {
    /** Only real https web links are kept or opened (no javascript:, intent:, file:, http:, IPs, credentials). */
    fun safeHttps(raw: String?): String? {
        val s = raw?.trim() ?: return null
        if (s.isEmpty() || s.length > 2000) return null
        val u = runCatching { URI(s) }.getOrNull() ?: return null
        if (!u.scheme.equals("https", ignoreCase = true)) return null
        val host = u.host ?: return null
        if (!host.contains('.') || u.rawUserInfo != null) return null
        if (host == "localhost" || Regex("^\\d+\\.\\d+\\.\\d+\\.\\d+$").matches(host)) return null
        return s
    }

    /** Server base URL entered in settings: https only, no path tricks. */
    fun safeServer(raw: String?): String? {
        val s = safeHttps(raw?.trim()?.trimEnd('/')) ?: return null
        val u = URI(s)
        if (u.rawQuery != null || u.rawFragment != null) return null
        return "https://${u.host}${if (u.port > 0) ":${u.port}" else ""}${u.rawPath ?: ""}".trimEnd('/')
    }
}

val ResearchJson = Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true; isLenient = false }

@Serializable
data class RContext(
    val title: String,
    val description: String? = null,
    val goal: String? = null,
    val stage: String? = null,
    val status: String? = null,
    val tasks: List<String>? = null,
    val constraints: String? = null,
    val question: String? = null,
    val focus: String? = null,
    val knownUrls: List<String>? = null,
)

@Serializable
data class RRequest(val v: Int = 1, val type: String, val context: RContext)

@Serializable
data class RSource(
    val id: String = "", val url: String = "", val title: String = "", val snippet: String = "", val date: String? = null,
    val type: String = "website", val lang: String = "", val category: String = "methods", val relevance: Int = 0,
    val why: String = "", val takeaway: String = "", val howToUse: String = "",
)

@Serializable
data class RFinding(val category: String = "ideas", val title: String = "", val detail: String = "", val action: String = "", val sourceIds: List<String> = emptyList())

@Serializable
data class RRemaining(val researches: Int = 0, val searches: Int = 0, val followups: Int = 0)

@Serializable
data class RResponse(
    val v: Int = 1,
    val status: String? = null,
    val type: String? = null,
    val queries: List<String> = emptyList(),
    val summary: String = "",
    val path: List<String> = emptyList(),
    val sources: List<RSource> = emptyList(),
    val findings: List<RFinding> = emptyList(),
    val contradictions: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val error: String? = null,
    val message: String? = null,
    val retryAfterSec: Int? = null,
    val remainingToday: RRemaining? = null,
    val directAnswer: String = "",
    val confidence: String = "",
    val confidenceReason: String = "",
    val followUps: List<String> = emptyList(),
)

@Serializable
data class RFollowupRequest(val v: Int = 1, val type: String = "followup", val question: String, val report: RFollowupReport)

@Serializable
data class RFollowupReport(
    val title: String = "",
    val summary: String = "",
    val directAnswer: String = "",
    val sources: List<RFollowupSource> = emptyList(),
    val findings: List<RFollowupFinding> = emptyList(),
    val history: List<RFollowupTurn> = emptyList(),
)

@Serializable
data class RFollowupSource(val id: String, val title: String = "", val takeaway: String = "", val snippet: String = "")

@Serializable
data class RFollowupFinding(val title: String = "", val detail: String = "")

@Serializable
data class RFollowupTurn(val q: String, val a: String)

@Serializable
data class RFollowupResponse(
    val v: Int = 1,
    val status: String? = null,
    val answer: String = "",
    val sourceIds: List<String> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val error: String? = null,
    val message: String? = null,
    val remainingToday: RRemaining? = null,
)

@Serializable
data class RStatus(val v: Int = 1, val configured: Boolean = false, val analysis: Boolean = false, val search: String? = null, val paired: Boolean = false, val sync: Boolean = false, val remainingToday: RRemaining? = null)


@Serializable
data class RSyncSource(val url: String = "", val title: String = "", val snippet: String = "", val takeaway: String = "", val sourceType: String = "", val why: String = "", val ref: String = "", val category: String = "")

@Serializable
data class RSyncFinding(val category: String = "", val title: String = "", val detail: String = "", val action: String = "")

@Serializable
data class RSyncQa(val question: String = "", val answer: String = "", val suggestions: List<String> = emptyList())

@Serializable
data class RSyncPayload(
    val v: Int = 1,
    val type: String = "",
    val question: String = "",
    val focus: String = "",
    val status: String = "",
    val summary: String = "",
    val directAnswer: String = "",
    val confidence: String = "",
    val confidenceReason: String = "",
    val path: List<String> = emptyList(),
    val queries: List<String> = emptyList(),
    val contradictions: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val followUps: List<String> = emptyList(),
    val sources: List<RSyncSource> = emptyList(),
    val findings: List<RSyncFinding> = emptyList(),
    val qa: List<RSyncQa> = emptyList(),
    val createdAt: Long = 0,
    val finishedAt: Long? = null,
)

@Serializable
data class RSyncItem(val id: String, val updatedAt: Long = 0, val payload: RSyncPayload? = null)

@Serializable
data class RSyncList(val v: Int = 1, val sync: Boolean = false, val items: List<RSyncItem> = emptyList(), val error: String? = null, val message: String? = null)

@Serializable
data class RSyncPush(val v: Int = 1, val items: List<RSyncItem> = emptyList())

@Serializable
data class RSyncPushResult(val v: Int = 1, val sync: Boolean = false, val error: String? = null, val message: String? = null)
