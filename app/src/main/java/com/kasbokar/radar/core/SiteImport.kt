package com.kasbokar.radar.core

import com.kasbokar.radar.data.FinKind
import com.kasbokar.radar.data.FinanceRecord
import kotlinx.serialization.json.*
import java.time.LocalDate

/**
 * Import of the kasbokarapp.com admin export file (format "radar-finance-export", version 1).
 *
 * Only whitelisted fields are read: id, date, amountToman, type, category. Anything else in the file
 * (even if a future site version added it) is ignored and never stored, so customer data cannot enter RADAR.
 * Purely local: the file is chosen by the user with the system picker; no network is involved.
 */
object SiteImport {
    const val FORMAT = "radar-finance-export"
    const val VERSION = 1
    const val MAX_BYTES = 8 * 1024 * 1024
    const val MAX_ENTRIES = 50_000
    private val ID_RE = Regex("^[A-Za-z0-9_.:-]{1,120}$")
    private val DAY_RE = Regex("^\\d{4}-\\d{2}-\\d{2}$")
    private const val MAX_AMOUNT = 1_000_000_000_000L // 10^12 Toman: anything bigger is a broken file

    data class Entry(val sourceId: String, val date: LocalDate, val amount: Long, val income: Boolean, val category: String)
    data class Parsed(val entries: List<Entry>, val skippedInvalid: Int, val generatedAt: String)
    data class Plan(
        val fresh: List<Entry>,
        val duplicates: Int,
        val skippedInvalid: Int,
        val incomeTotal: Long,
        val expenseTotal: Long,
        val firstDate: LocalDate?,
        val lastDate: LocalDate?,
    )

    class ImportException(message: String) : Exception(message)

    private val json = Json { ignoreUnknownKeys = true; isLenient = false }

    fun parse(text: String): Parsed {
        if (text.length > MAX_BYTES) throw ImportException("فایل خیلی بزرگ است.")
        val root = runCatching { json.parseToJsonElement(text.trimStart('\uFEFF')) }.getOrNull() as? JsonObject
            ?: throw ImportException("این فایل JSON معتبر نیست.")
        val format = (root["format"] as? JsonPrimitive)?.contentOrNull
        if (format != FORMAT) throw ImportException("این فایل خروجی مالی سایت برای رادار نیست.")
        val version = (root["version"] as? JsonPrimitive)?.intOrNull
        if (version != VERSION) throw ImportException("نسخهٔ فایل (${version ?: "؟"}) پشتیبانی نمی‌شود. رادار را به‌روز کن.")
        val arr = root["entries"] as? JsonArray ?: throw ImportException("فهرست ردیف‌ها در فایل نیست.")
        if (arr.size > MAX_ENTRIES) throw ImportException("تعداد ردیف‌ها بیش از حد است.")
        var bad = 0
        val seen = HashSet<String>()
        val out = ArrayList<Entry>(arr.size)
        for (el in arr) {
            val e = parseEntry(el as? JsonObject)
            if (e == null || !seen.add(e.sourceId)) { bad++; continue }
            out += e
        }
        return Parsed(out, bad, (root["generatedAt"] as? JsonPrimitive)?.contentOrNull.orEmpty().take(40))
    }

    private fun parseEntry(o: JsonObject?): Entry? {
        o ?: return null
        val id = (o["id"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        if (!ID_RE.matches(id)) return null
        val day = (o["date"] as? JsonPrimitive)?.takeIf { it.isString }?.content ?: return null
        if (!DAY_RE.matches(day)) return null
        val date = runCatching { LocalDate.parse(day) }.getOrNull() ?: return null
        val amount = (o["amountToman"] as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: return null
        if (amount <= 0 || amount > MAX_AMOUNT) return null
        val income = when ((o["type"] as? JsonPrimitive)?.contentOrNull) { "income" -> true; "expense" -> false; else -> return null }
        val category = cleanCategory((o["category"] as? JsonPrimitive)?.takeIf { it.isString }?.content)
            ?: if (income) "درآمد سایت" else "هزینهٔ سایت"
        return Entry(id, date, amount, income, category)
    }

    /** Categories are short generic labels; anything long, multi-line or containing digits (e.g. a phone) is replaced. */
    internal fun cleanCategory(raw: String?): String? {
        val c = raw?.trim()?.replace(Regex("\\s+"), " ") ?: return null
        if (c.isEmpty() || c.length > 40) return null
        if (c.any { it.isDigit() || it == '@' }) return null
        return c
    }

    fun plan(parsed: Parsed, existingSourceIds: Set<String>): Plan {
        val fresh = parsed.entries.filter { it.sourceId !in existingSourceIds }
        return Plan(
            fresh = fresh,
            duplicates = parsed.entries.size - fresh.size,
            skippedInvalid = parsed.skippedInvalid,
            incomeTotal = fresh.filter { it.income }.sumOf { it.amount },
            expenseTotal = fresh.filter { !it.income }.sumOf { it.amount },
            firstDate = fresh.minOfOrNull { it.date },
            lastDate = fresh.maxOfOrNull { it.date },
        )
    }

    /** Noon of the Tehran day, so the record never slides to a neighbouring day in the app's calendar. */
    fun toRecord(e: Entry, batch: String, now: Long = System.currentTimeMillis()): FinanceRecord = FinanceRecord(
        kind = if (e.income) FinKind.INCOME else FinKind.EXPENSE,
        title = e.category,
        amount = e.amount,
        category = e.category,
        date = Time.startOfDay(e.date) + 12 * 3_600_000L,
        note = "",
        settled = true,
        createdAt = now,
        sourceId = e.sourceId,
        importBatch = batch,
    )

    fun newBatchId(now: Long = System.currentTimeMillis()) = "site-$now"
}
