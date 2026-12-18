package com.kasbokar.radar.research

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Global tattoo-artist opportunities («فرصت‌های جهانی»). Server does search + Persian AI translation; no keys in the app. */
@Serializable
data class OppContact(val type: String = "", val label: String = "", val url: String = "")

@Serializable
data class GlobalOpp(
    val id: String = "",
    val sourceUrl: String = "",
    val sourceTitle: String = "",
    val titleFa: String = "",
    val studio: String = "",
    val countryFa: String = "",
    val cityFa: String = "",
    val countryCode: String = "",
    val descriptionFa: String = "",
    val payFa: String = "",
    val payStated: Boolean = false,
    val perksFa: List<String> = emptyList(),
    val taxMarketFa: String = "",
    val score: Int = 0,
    val reasonFa: String = "",
    val postedFa: String = "",
    val contacts: List<OppContact> = emptyList(),
)

@Serializable
data class GlobalOppList(
    val updatedAt: Long = 0,
    val updatedAtFa: String = "",
    val items: List<GlobalOpp> = emptyList(),
    val message: String? = null,
)

object GlobalOpportunities {
    const val DAY_MS = 24L * 60 * 60 * 1000
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    /** Only http, https, mailto and tel links may ever be opened. */
    fun safeLink(raw: String?): String? {
        val s = raw?.trim() ?: return null
        if (s.isEmpty() || s.length > 600 || s.any { it.isWhitespace() || it == '<' || it == '>' || it == '"' }) return null
        val scheme = s.substringBefore(':', "").lowercase()
        return when (scheme) {
            "http", "https" -> if (s.length > scheme.length + 3 && s.substring(scheme.length + 1).startsWith("//") && s.substring(scheme.length + 3).isNotEmpty()) s else null
            "mailto" -> if (Regex("^mailto:[^\\s@]+@[^\\s@]+\\.[^\\s@]+(\\?.*)?$", RegexOption.IGNORE_CASE).matches(s)) s else null
            "tel" -> if (Regex("^tel:\\+?[0-9()\\-.]{5,25}$", RegexOption.IGNORE_CASE).matches(s)) s else null
            else -> null
        }
    }

    fun isStale(updatedAt: Long, now: Long): Boolean = updatedAt <= 0 || now - updatedAt >= DAY_MS

    /** Parse the server reply; drops items without a safe source URL, cleans contacts, sorts by priority (highest first). */
    fun parse(text: String): GlobalOppList {
        val root = json.parseToJsonElement(text).jsonObject
        val ok = root["ok"]?.jsonPrimitive?.booleanOrNull ?: false
        if (!ok) throw IllegalStateException(root["message"]?.jsonPrimitive?.contentOrNull ?: "دریافت فرصت‌ها ممکن نشد.")
        val list = json.decodeFromJsonElement(GlobalOppList.serializer(), root)
        val items = list.items
            .filter { safeLink(it.sourceUrl)?.let { u -> u.startsWith("http") } == true && it.titleFa.isNotBlank() }
            .map { o ->
                val cs = o.contacts.mapNotNull { c -> safeLink(c.url)?.let { c.copy(url = it) } }.toMutableList()
                if (cs.none { it.url == o.sourceUrl }) cs.add(0, OppContact("source", "مشاهده آگهی در کروم", o.sourceUrl))
                o.copy(score = o.score.coerceIn(0, 100), contacts = cs.distinctBy { it.url.lowercase().trimEnd('/') })
            }
            .distinctBy { it.sourceUrl.lowercase().trimEnd('/') }
            .sortedByDescending { it.score }
        return list.copy(items = items)
    }

    fun filter(items: List<GlobalOpp>, f: String): List<GlobalOpp> = when (f) {
        "pay" -> items.filter { it.payStated }.sortedByDescending { it.score }
        "perks" -> items.sortedWith(compareByDescending<GlobalOpp> { it.perksFa.size }.thenByDescending { it.score })
        "country" -> items.filter { it.countryCode in LOW_TAX_HIGH_DEMAND }.sortedByDescending { it.score }
        else -> items.sortedByDescending { it.score }
    }

    val LOW_TAX_HIGH_DEMAND = setOf("AE", "QA", "OM", "BH", "CY", "GE", "CH", "SG", "TR", "TH", "ID", "MT", "AU")

    fun copyText(o: GlobalOpp): String = buildString {
        append(o.titleFa)
        if (o.studio.isNotBlank()) append("\n").append(o.studio)
        val place = listOf(o.cityFa, o.countryFa).filter { it.isNotBlank() }.joinToString("، ")
        if (place.isNotBlank()) append("\n").append(place)
        append("\nدرآمد: ").append(o.payFa.ifBlank { "در آگهی ذکر نشده" })
        if (o.perksFa.isNotEmpty()) append("\nامکانات: ").append(o.perksFa.joinToString("، "))
        append("\n\n").append(o.descriptionFa)
        if (o.taxMarketFa.isNotBlank()) append("\n\n").append(o.taxMarketFa)
        append("\n\n").append(o.contacts.joinToString("\n") { it.label + ": " + it.url })
    }

    private fun file(ctx: Context) = File(ctx.filesDir, "global-opportunities.json")
    fun loadLocal(ctx: Context): GlobalOppList? = runCatching { json.decodeFromString(GlobalOppList.serializer(), file(ctx).readText()) }.getOrNull()
    fun saveLocal(ctx: Context, list: GlobalOppList) { runCatching { file(ctx).writeText(json.encodeToString(GlobalOppList.serializer(), list.copy(message = null))) } }

    class OppException(msg: String) : Exception(msg)

    /** refresh=false: cached daily list (GET). refresh=true: «آپدیت فرصت‌ها» (POST, fresh search). */
    fun fetch(server: String, token: String, refresh: Boolean): GlobalOppList {
        val base = server.trim().trimEnd('/')
        require(base.startsWith("https://")) { "server must be https" }
        val c = (URL("$base/api/radar-research?op=opportunities").openConnection() as HttpURLConnection).apply {
            requestMethod = if (refresh) "POST" else "GET"
            connectTimeout = 15_000; readTimeout = 170_000
            setRequestProperty("Authorization", "Bearer $token"); setRequestProperty("Accept", "application/json"); setRequestProperty("Accept-Encoding", "identity")
            if (refresh) { doOutput = true; setRequestProperty("Content-Type", "application/json; charset=utf-8") }
        }
        try {
            if (refresh) c.outputStream.use { it.write("{\"refresh\":true}".toByteArray()) }
            val code = c.responseCode
            if (code != 200) {
                val msg = runCatching { Json.parseToJsonElement(c.errorStream.bufferedReader().readText()).jsonObject["message"]?.jsonPrimitive?.contentOrNull }.getOrNull()
                throw OppException(msg ?: when (code) { 401 -> "برای دیدن فرصت‌های جهانی باید در بخش چت/تحقیق با گوگل وارد شده باشی."; else -> "خطا در ارتباط با سرور ($code)" })
            }
            return parse(c.inputStream.bufferedReader().readText())
        } finally { c.disconnect() }
    }
}
