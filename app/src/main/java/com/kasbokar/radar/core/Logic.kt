package com.kasbokar.radar.core

import com.kasbokar.radar.data.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.LocalDate
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

val RadarJson = Json { ignoreUnknownKeys = true; encodeDefaults = true; prettyPrint = false }

fun decodeChecklist(s: String): List<CheckItem> = runCatching { RadarJson.decodeFromString<List<CheckItem>>(s) }.getOrDefault(emptyList())
fun encodeChecklist(l: List<CheckItem>): String = RadarJson.encodeToString(l)
fun decodeOptions(s: String): List<DecisionOption> = runCatching { RadarJson.decodeFromString<List<DecisionOption>>(s) }.getOrDefault(emptyList())
fun encodeOptions(l: List<DecisionOption>): String = RadarJson.encodeToString(l)

private fun clamp01(v: Double) = min(1.0, max(0.0, v))

// ---------------------------------------------------------------- Opportunity scoring

@Serializable
data class ScoreWeights(
    val income: Int = 25,
    val cost: Int = 15,
    val time: Int = 10,
    val success: Int = 20,
    val risk: Int = 10,
    val ease: Int = 10,
    val fit: Int = 10,
) {
    val total get() = income + cost + time + success + risk + ease + fit
}

data class ScoreFactor(val key: String, val label: String, val value: Double, val weight: Int, val points: Double, val explain: String)
data class OppScore(val total: Int, val factors: List<ScoreFactor>) {
    val grade get() = when { total >= 75 -> "عالی"; total >= 60 -> "خوب"; total >= 45 -> "متوسط"; else -> "ضعیف" }
}

/**
 * Explainable opportunity score (0–100). Each factor is normalised to 0..1 then weighted.
 * - income: log scale, 100k/month → 0, 100M/month → 1
 * - cost: inverse log scale, ≤100k → 1, ≥1B → 0
 * - time: 1 - hoursPerWeek/40
 * - success: successChance/100
 * - risk: (5 - risk)/4, ease: (5 - difficulty)/4, fit: (fit - 1)/4
 */
object OpportunityScorer {
    fun incomeFactor(income: Long) = clamp01((log10(income.toDouble() + 1) - 5.0) / 3.0)
    fun costFactor(cost: Long) = 1.0 - clamp01((log10(cost.toDouble() + 1) - 5.0) / 4.0)
    fun timeFactor(h: Int) = 1.0 - clamp01(h / 40.0)

    fun score(o: Opportunity, w: ScoreWeights = ScoreWeights()): OppScore {
        val total = w.total.coerceAtLeast(1)
        val raw = listOf(
            Triple("income", "پتانسیل درآمد", incomeFactor(o.estIncome)) to w.income,
            Triple("cost", "هزینه شروع کم", costFactor(o.startCost)) to w.cost,
            Triple("time", "زمان لازم کم", timeFactor(o.hoursPerWeek)) to w.time,
            Triple("success", "احتمال موفقیت", clamp01(o.successChance / 100.0)) to w.success,
            Triple("risk", "ریسک پایین", clamp01((5 - o.risk) / 4.0)) to w.risk,
            Triple("ease", "سهولت اجرا", clamp01((5 - o.difficulty) / 4.0)) to w.ease,
            Triple("fit", "تناسب با منابع من", clamp01((o.fit - 1) / 4.0)) to w.fit,
        )
        val factors = raw.map { (t, weight) ->
            val pts = t.third * weight * 100.0 / total
            ScoreFactor(t.first, t.second, t.third, weight, pts, "${Fa.percent((t.third * 100).roundToInt())} × وزن ${Fa.num(weight)}")
        }
        return OppScore(factors.sumOf { it.points }.roundToInt().coerceIn(0, 100), factors)
    }

    fun isLowCost(o: Opportunity) = o.startCost <= 5_000_000
    fun isQuick(o: Opportunity) = o.hoursPerWeek <= 10 && o.difficulty <= 3
    fun isLongTerm(o: Opportunity) = o.hoursPerWeek > 20 || o.difficulty >= 4
}

// ---------------------------------------------------------------- "What should I do now?"

data class Suggestion(val title: String, val reasons: List<String>, val score: Int, val taskId: Long? = null, val kind: String = "task", val refId: Long? = null)

object NextStepEngine {
    fun taskScore(t: Task, today: LocalDate, projects: Map<Long, Project>): Pair<Int, List<String>> {
        var s = 0
        val why = mutableListOf<String>()
        t.dueDate?.let { due ->
            val diff = Time.daysBetween(today, Time.date(due))
            when {
                diff < 0 -> { s += 40 + min(20, (-diff * 4).toInt()); why += "${Fa.num(-diff)} روز عقب افتاده" }
                diff == 0L -> { s += 30; why += "موعدش امروز است" }
                diff == 1L -> { s += 18; why += "موعدش فرداست" }
                diff <= 3 -> { s += 10; why += "موعد نزدیک (${Fa.num(diff)} روز)" }
                diff <= 7 -> s += 5
            }
        }
        when (t.priority) {
            3 -> { s += 25; why += "اولویت فوری" }
            2 -> { s += 16; why += "اولویت بالا" }
            1 -> s += 8
        }
        if (t.important) { s += 10; why += "مهم علامت خورده" }
        if (t.status == TaskStatus.DOING) { s += 6; why += "قبلاً شروعش کرده‌ای" }
        t.projectId?.let { projects[it] }?.let { p ->
            when (p.status) {
                ProjectStatus.ACTIVE -> { s += 8 + p.priority * 2; why += "پروژهٔ فعال «${p.name}»" }
                ProjectStatus.PAUSED, ProjectStatus.ARCHIVED -> s -= 10
            }
            val idle = Time.daysBetween(Time.date(p.lastActivityAt), today)
            if (p.status == ProjectStatus.ACTIVE && idle >= 7) { s += 5; why += "پروژه ${Fa.num(idle)} روز بی‌حرکت مانده" }
        }
        if (t.estimateMinutes in 1..30) { s += 6; why += "سریع انجام می‌شود (${Fa.num(t.estimateMinutes)} دقیقه)" }
        else if (t.estimateMinutes > 180) s -= 4
        if (t.postponeCount >= 2) { s += 4; why += "${Fa.num(t.postponeCount)} بار عقب انداخته شده" }
        return s to why
    }

    fun rank(tasks: List<Task>, projects: List<Project>, today: LocalDate): List<Suggestion> {
        val pm = projects.associateBy { it.id }
        return tasks.filter { it.status != TaskStatus.DONE && !it.archived }
            .filter { t -> t.startDate == null || !Time.date(t.startDate).isAfter(today) }
            .map { t -> val (s, why) = taskScore(t, today, pm); Suggestion(t.title, why, s, t.id) }
            .sortedByDescending { it.score }
    }

    /** Best next step: top task, otherwise an overdue receivable, an opportunity to review or a project lacking a next action. */
    fun suggest(
        tasks: List<Task>, projects: List<Project>, opps: List<Opportunity>, finance: List<FinanceRecord>, today: LocalDate,
    ): Suggestion? {
        rank(tasks, projects, today).firstOrNull()?.let { return it }
        finance.filter { !it.settled && it.dueDate != null && Time.date(it.dueDate).isBefore(today.plusDays(1)) }
            .minByOrNull { it.dueDate!! }?.let {
                val verb = if (it.kind == FinKind.RECEIVABLE) "پیگیری طلب" else "پرداخت بدهی"
                return Suggestion("$verb: ${it.title}", listOf("موعدش رسیده"), 50, kind = "finance", refId = it.id)
            }
        opps.filter { it.status in listOf(OppStatus.NEW, OppStatus.REVIEWING) && it.reviewDate != null && !Time.date(it.reviewDate).isAfter(today) }
            .firstOrNull()?.let { return Suggestion("بررسی فرصت: ${it.name}", listOf("موعد بررسی رسیده"), 40, kind = "opp", refId = it.id) }
        projects.filter { it.status == ProjectStatus.ACTIVE && it.nextAction.isBlank() }.firstOrNull()?.let {
            return Suggestion("قدم بعدی پروژهٔ «${it.name}» را مشخص کن", listOf("پروژهٔ فعال بدون اقدام بعدی"), 30, kind = "project", refId = it.id)
        }
        return null
    }
}

// ---------------------------------------------------------------- Recurrence

/**
 * Repeat rules. DAILY/WEEKLY use the Gregorian day count (identical in any calendar);
 * MONTHLY/YEARLY follow the Jalali (Shamsi) calendar so "first of every month" means 1 Farvardin, 1 Ordibehesht…
 */
data class RepeatRule(val kind: String, val interval: Int = 1, val weekDays: Set<Int> = emptySet(), val anchorDay: Int = 0) {
    companion object {
        fun of(t: Task) = RepeatRule(t.recurrence, t.recurInterval.coerceAtLeast(1), RecurrenceCalc.parseDays(t.recurDays), t.recurAnchor)
    }
}

object RecurrenceCalc {
    fun parseDays(s: String): Set<Int> = s.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 1..7 }.toSet()
    fun encodeDays(d: Set<Int>): String = d.sorted().joinToString(",")

    /** Persian week order: Saturday first. ISO numbers: 6 = Sat, 7 = Sun, 1 = Mon … 5 = Fri. */
    val PERSIAN_WEEK = listOf(6, 7, 1, 2, 3, 4, 5)
    fun dayShort(iso: Int) = when (iso) { 6 -> "شنبه"; 7 -> "یکشنبه"; 1 -> "دوشنبه"; 2 -> "سه‌شنبه"; 3 -> "چهارشنبه"; 4 -> "پنجشنبه"; else -> "جمعه" }
    private fun persianIndex(iso: Int) = PERSIAN_WEEK.indexOf(iso)

    private fun addJalaliMonths(date: LocalDate, months: Int, anchor: Int): LocalDate {
        val j = Jalali.fromGregorian(date)
        var total = (j.y * 12 + (j.m - 1)) + months
        val y = Math.floorDiv(total, 12); val m = Math.floorMod(total, 12) + 1
        val day = (if (anchor in 1..31) anchor else j.d).coerceAtMost(Jalali.monthLength(y, m))
        return Jalali.toGregorian(JDate(y, m, day))
    }

    /** One step forward from [date] (which is assumed to be a valid occurrence). */
    fun advance(date: LocalDate, rule: RepeatRule): LocalDate {
        val n = rule.interval.coerceAtLeast(1)
        return when (rule.kind) {
            Recurrence.DAILY -> date.plusDays(n.toLong())
            Recurrence.WEEKLY -> {
                if (rule.weekDays.isEmpty()) date.plusWeeks(n.toLong())
                else {
                    val cur = persianIndex(date.dayOfWeek.value)
                    val laterThisWeek = rule.weekDays.map { persianIndex(it) }.filter { it > cur }.minOrNull()
                    if (laterThisWeek != null) date.plusDays((laterThisWeek - cur).toLong())
                    else {
                        val first = rule.weekDays.minOf { persianIndex(it) }
                        Time.weekStart(date).plusWeeks(n.toLong()).plusDays(first.toLong())
                    }
                }
            }
            Recurrence.MONTHLY -> addJalaliMonths(date, n, rule.anchorDay)
            Recurrence.YEARLY -> addJalaliMonths(date, 12 * n, rule.anchorDay)
            else -> date
        }
    }

    fun advance(date: LocalDate, kind: String): LocalDate = advance(date, RepeatRule(kind))

    /** Next due date strictly after the old one and not in the past. */
    fun nextDue(oldDue: LocalDate, rule: RepeatRule, today: LocalDate): LocalDate? {
        if (rule.kind == Recurrence.NONE || rule.kind !in Recurrence.ALL) return null
        var d = advance(oldDue, rule)
        var guard = 0
        while (d.isBefore(today) && guard++ < 5000) d = advance(d, rule)
        return d
    }

    fun nextDue(oldDue: LocalDate, kind: String, today: LocalDate): LocalDate? = nextDue(oldDue, RepeatRule(kind), today)

    /** Occurrences of a repeating task within [from, toExclusive), starting from its current due date (inclusive). */
    fun occurrences(t: Task, from: LocalDate, toExclusive: LocalDate, max: Int = 62): List<LocalDate> {
        val rule = RepeatRule.of(t)
        val start = t.dueDate?.let { Time.date(it) } ?: return emptyList()
        if (rule.kind == Recurrence.NONE) return if (!start.isBefore(from) && start.isBefore(toExclusive)) listOf(start) else emptyList()
        val out = mutableListOf<LocalDate>()
        var d = start; var guard = 0
        while (d.isBefore(toExclusive) && guard++ < 5000 && out.size < max) {
            if (!d.isBefore(from)) out += d
            val n = advance(d, rule); if (!n.isAfter(d)) break; d = n
        }
        return out
    }

    fun describe(t: Task): String = describe(RepeatRule.of(t), t.dueDate?.let { Time.date(it) })

    fun describe(rule: RepeatRule, due: LocalDate? = null): String {
        val n = rule.interval.coerceAtLeast(1)
        fun every(unit: String, single: String) = if (n == 1) single else "هر ${Fa.num(n)} $unit یک بار"
        return when (rule.kind) {
            Recurrence.DAILY -> every("روز", "هر روز")
            Recurrence.WEEKLY -> {
                val base = every("هفته", "هر هفته")
                val days = rule.weekDays.ifEmpty { due?.let { setOf(it.dayOfWeek.value) } ?: emptySet() }
                if (days.isEmpty()) base else base + "، " + days.sortedBy { persianIndex(it) }.joinToString("، ") { dayShort(it) }
            }
            Recurrence.MONTHLY -> {
                val day = rule.anchorDay.takeIf { it in 1..31 } ?: due?.let { Jalali.fromGregorian(it).d }
                every("ماه", "هر ماه") + (day?.let { if (it == 1) "، اول ماه" else "، روز ${Fa.num(it)}" } ?: "")
            }
            Recurrence.YEARLY -> every("سال", "هر سال") + (due?.let { "، " + Jalali.shortDate(it) } ?: "")
            else -> "بدون تکرار"
        }
    }

    fun nextInstance(t: Task, today: LocalDate, now: Long = System.currentTimeMillis()): Task? {
        if (t.recurrence == Recurrence.NONE) return null
        val base = t.dueDate?.let { Time.date(it) } ?: today
        val next = nextDue(base, RepeatRule.of(t), today) ?: return null
        val shift = Time.startOfDay(next) - Time.startOfDay(base)
        return t.copy(
            id = 0, status = TaskStatus.TODO, completedAt = null, postponeCount = 0, createdAt = now,
            dueDate = (t.dueDate ?: Time.startOfDay(today)) + shift,
            startDate = t.startDate?.let { it + shift },
            reminderAt = t.reminderAt?.let { it + shift },
            checklistJson = encodeChecklist(decodeChecklist(t.checklistJson).map { it.copy(done = false) }),
        )
    }
}

// ---------------------------------------------------------------- Projects

object ProjectCalc {
    /** Progress: manual override, else stages + tasks done ratio, DONE status = 100. */
    fun progress(p: Project, tasks: List<Task>): Int {
        if (p.status == ProjectStatus.DONE) return 100
        p.manualProgress?.let { return it.coerceIn(0, 100) }
        val stages = decodeChecklist(p.stagesJson)
        val own = tasks.filter { it.projectId == p.id && !it.archived }
        val total = stages.size + own.size
        if (total == 0) return 0
        val done = stages.count { it.done } + own.count { it.status == TaskStatus.DONE }
        return (done * 100.0 / total).roundToInt()
    }
}

// ---------------------------------------------------------------- Finance

data class MonthBar(val label: String, val income: Long, val expense: Long)
data class FinanceAlert(val text: String, val severe: Boolean)
data class FinanceSummary(
    val income: Long, val expense: Long, val balance: Long,
    val receivables: Long, val debts: Long,
    val overdueReceivables: List<FinanceRecord>, val overdueDebts: List<FinanceRecord>,
    val upcomingIn: List<FinanceRecord>, val upcomingOut: List<FinanceRecord>,
    val months: List<MonthBar>, val alerts: List<FinanceAlert>,
)

object FinanceCalc {
    fun summarize(records: List<FinanceRecord>, today: LocalDate, monthsBack: Int = 6): FinanceSummary {
        val income = records.filter { it.kind == FinKind.INCOME }.sumOf { it.amount } +
            records.filter { it.kind == FinKind.RECEIVABLE && it.settled }.sumOf { it.amount }
        val expense = records.filter { it.kind == FinKind.EXPENSE }.sumOf { it.amount } +
            records.filter { it.kind == FinKind.DEBT && it.settled }.sumOf { it.amount }
        val openRec = records.filter { it.kind == FinKind.RECEIVABLE && !it.settled }
        val openDebt = records.filter { it.kind == FinKind.DEBT && !it.settled }
        fun overdue(l: List<FinanceRecord>) = l.filter { it.dueDate != null && Time.date(it.dueDate).isBefore(today) }
        fun upcoming(l: List<FinanceRecord>) = l.filter { it.dueDate != null && !Time.date(it.dueDate).isBefore(today) && !Time.date(it.dueDate).isAfter(today.plusDays(7)) }
        val months = (monthsBack - 1 downTo 0).map { back -> monthBar(records, today, back) }
        val alerts = mutableListOf<FinanceAlert>()
        overdue(openRec).forEach { alerts += FinanceAlert("طلب «${it.title}» از موعدش گذشته", true) }
        overdue(openDebt).forEach { alerts += FinanceAlert("بدهی «${it.title}» از موعدش گذشته", true) }
        upcoming(openDebt).forEach { alerts += FinanceAlert("پرداخت نزدیک: ${it.title} (${Time.relative(it.dueDate!!, today)})", false) }
        upcoming(openRec).forEach { alerts += FinanceAlert("دریافت نزدیک: ${it.title} (${Time.relative(it.dueDate!!, today)})", false) }
        alerts += unusualExpenses(records, today)
        return FinanceSummary(
            income, expense, income - expense, openRec.sumOf { it.amount }, openDebt.sumOf { it.amount },
            overdue(openRec), overdue(openDebt), upcoming(openRec), upcoming(openDebt), months, alerts,
        )
    }

    /** Jalali month window [start, end) going `back` months from today's Jalali month. */
    fun jalaliMonthRange(today: LocalDate, back: Int): Pair<LocalDate, LocalDate> {
        val j = Jalali.fromGregorian(today)
        var y = j.y; var m = j.m - back
        while (m < 1) { m += 12; y -= 1 }
        val start = Jalali.toGregorian(JDate(y, m, 1))
        val ny = if (m == 12) y + 1 else y
        val nm = if (m == 12) 1 else m + 1
        return start to Jalali.toGregorian(JDate(ny, nm, 1))
    }

    private fun inRange(ms: Long, r: Pair<LocalDate, LocalDate>): Boolean { val d = Time.date(ms); return !d.isBefore(r.first) && d.isBefore(r.second) }

    fun monthBar(records: List<FinanceRecord>, today: LocalDate, back: Int): MonthBar {
        val r = jalaliMonthRange(today, back)
        val inc = records.filter { it.kind == FinKind.INCOME && inRange(it.date, r) }.sumOf { it.amount }
        val exp = records.filter { it.kind == FinKind.EXPENSE && inRange(it.date, r) }.sumOf { it.amount }
        return MonthBar(Jalali.MONTHS[Jalali.fromGregorian(r.first).m - 1], inc, exp)
    }

    /** Category spend this month > 1.5× its average over the previous 3 months (needs history). */
    fun unusualExpenses(records: List<FinanceRecord>, today: LocalDate): List<FinanceAlert> {
        val exp = records.filter { it.kind == FinKind.EXPENSE }
        val cur = jalaliMonthRange(today, 0)
        val prev = (1..3).map { jalaliMonthRange(today, it) }
        val cats = exp.map { it.category.ifBlank { "سایر" } }.toSet()
        val out = mutableListOf<FinanceAlert>()
        for (c in cats) {
            val ofCat = exp.filter { it.category.ifBlank { "سایر" } == c }
            val now = ofCat.filter { inRange(it.date, cur) }.sumOf { it.amount }
            val hist = prev.map { r -> ofCat.filter { inRange(it.date, r) }.sumOf { it.amount } }
            if (hist.count { it > 0 } < 2) continue
            val avg = hist.average()
            if (avg > 0 && now > avg * 1.5) out += FinanceAlert("هزینهٔ «$c» این ماه ${Fa.percent(((now / avg) * 100).roundToInt())} میانگین سه ماه قبل است", false)
        }
        return out
    }
}

// ---------------------------------------------------------------- Goals

object GoalCalc {
    fun progress(g: Goal): Int = if (g.target <= 0) 0 else ((g.current / g.target) * 100).roundToInt().coerceIn(0, 100)

    /** Check-in for habit goals. Returns updated goal with streak logic (daily: consecutive days, weekly: consecutive weeks). */
    fun checkIn(g: Goal, today: LocalDate, now: Long = System.currentTimeMillis()): Goal {
        val last = g.lastCheckIn?.let { Time.date(it) }
        val weekly = g.kind == GoalKind.WEEKLY
        val sameUnit = last != null && if (weekly) Time.weekStart(last) == Time.weekStart(today) else last == today
        if (sameUnit) return g
        val consecutive = last != null && if (weekly) Time.weekStart(last) == Time.weekStart(today).minusWeeks(1) else last == today.minusDays(1)
        val streak = if (consecutive) g.streak + 1 else 1
        return g.copy(streak = streak, bestStreak = max(g.bestStreak, streak), lastCheckIn = now, current = g.current + 1)
    }

    /** Streak is shown as broken if the user missed the last unit. */
    fun liveStreak(g: Goal, today: LocalDate): Int {
        val last = g.lastCheckIn?.let { Time.date(it) } ?: return 0
        val ok = if (g.kind == GoalKind.WEEKLY) Time.weekStart(last) >= Time.weekStart(today).minusWeeks(1) else !last.isBefore(today.minusDays(1))
        return if (ok) g.streak else 0
    }
}

// ---------------------------------------------------------------- Decisions

object DecisionCalc {
    /** 0..100: benefit counts double; cost, risk and time count against. */
    fun optionScore(o: DecisionOption): Int {
        val v = (o.benefit * 2.0 + (11 - o.costScore) + (11 - o.riskScore) + (11 - o.timeScore)) / 50.0
        return (v * 100).roundToInt().coerceIn(0, 100)
    }
    fun best(options: List<DecisionOption>): DecisionOption? = options.maxByOrNull { optionScore(it) }
}

// ---------------------------------------------------------------- Quick capture type suggestion

object CaptureType {
    const val IDEA = "IDEA"; const val TASK = "TASK"; const val PROJECT = "PROJECT"; const val NOTE = "NOTE"
    const val OPPORTUNITY = "OPPORTUNITY"; const val EXPENSE = "EXPENSE"; const val INCOME = "INCOME"
    const val RECEIVABLE = "RECEIVABLE"; const val DEBT = "DEBT"; const val REMINDER = "REMINDER"
    const val APPOINTMENT = "APPOINTMENT"; const val LINK = "LINK"; const val FILE = "FILE"; const val INFO = "INFO"
    val ALL = listOf(TASK, IDEA, NOTE, PROJECT, OPPORTUNITY, EXPENSE, INCOME, RECEIVABLE, DEBT, REMINDER, APPOINTMENT, LINK, FILE, INFO)
    fun label(s: String) = when (s) {
        IDEA -> "ایده"; TASK -> "کار"; PROJECT -> "پروژه"; NOTE -> "یادداشت"; OPPORTUNITY -> "فرصت درآمد"
        EXPENSE -> "هزینه"; INCOME -> "درآمد"; RECEIVABLE -> "طلب"; DEBT -> "بدهی"; REMINDER -> "یادآوری"
        APPOINTMENT -> "قرار"; LINK -> "لینک"; FILE -> "فایل"; INFO -> "اطلاعات مهم"; else -> s
    }
    fun isMoney(s: String) = s in listOf(EXPENSE, INCOME, RECEIVABLE, DEBT)
}

data class CaptureGuess(val type: String, val confidence: Int, val amount: Long?, val dueOffsetDays: Int?, val reason: String)

object TypeSuggester {
    private val rules: List<Triple<String, List<String>, String>> = listOf(
        Triple(CaptureType.DEBT, listOf("بدهکار", "بدهی", "قرض گرفتم", "باید بدم", "باید بدهم", "قسط"), "کلمهٔ بدهی/قسط"),
        Triple(CaptureType.RECEIVABLE, listOf("طلب", "طلبکار", "قرض دادم", "باید بده", "باید بدهد", "بهم بده"), "کلمهٔ طلب"),
        Triple(CaptureType.INCOME, listOf("درآمد", "واریز شد", "دریافت کردم", "گرفتم", "فروختم", "فروش", "حقوق"), "کلمهٔ درآمد/دریافت"),
        Triple(CaptureType.EXPENSE, listOf("خرید", "خریدم", "هزینه", "پرداخت کردم", "دادم", "پول", "قبض", "اجاره"), "کلمهٔ خرید/هزینه"),
        Triple(CaptureType.OPPORTUNITY, listOf("فرصت", "کسب درآمد", "بیزینس", "کسب‌وکار", "سرمایه‌گذاری", "درآمدزایی"), "کلمهٔ فرصت/کسب درآمد"),
        Triple(CaptureType.APPOINTMENT, listOf("جلسه", "قرار", "ملاقات", "وقت دکتر", "مصاحبه"), "کلمهٔ جلسه/قرار"),
        Triple(CaptureType.REMINDER, listOf("یادم باشه", "یادم باشد", "یادآوری", "یادت باشه", "فراموش نکنم"), "عبارت یادآوری"),
        Triple(CaptureType.PROJECT, listOf("پروژه", "راه‌اندازی", "راه اندازی", "ساخت سایت", "طراحی اپ"), "کلمهٔ پروژه/راه‌اندازی"),
        Triple(CaptureType.IDEA, listOf("ایده", "اگه", "اگر", "شاید", "چطوره", "میشه که"), "کلمهٔ ایده/شاید"),
        Triple(CaptureType.INFO, listOf("رمز", "شماره", "کد ملی", "آدرس", "شبا", "کارت"), "اطلاعات مرجع"),
        Triple(CaptureType.TASK, listOf("باید", "انجام", "تماس", "زنگ", "بفرست", "ارسال", "تمام کنم", "بنویسم", "بخرم"), "فعل انجام‌دادنی"),
    )

    fun extractAmount(text: String): Long? {
        val t = Fa.normalizeDigits(text).replace("٬", "").replace(",", "")
        val m = Regex("(\\d+(?:[.٫]\\d+)?)\\s*(میلیارد|میلیون|هزار|تومن|تومان|ریال|k|K)?").findAll(t)
            .firstOrNull { it.groupValues[1].length >= 2 || it.groupValues[2].isNotEmpty() } ?: return null
        val base = m.groupValues[1].replace('٫', '.').toDoubleOrNull() ?: return null
        val mul = when (m.groupValues[2]) { "میلیارد" -> 1_000_000_000.0; "میلیون" -> 1_000_000.0; "هزار", "k", "K" -> 1_000.0; else -> 1.0 }
        val v = (base * mul).toLong()
        return if (v > 0) v else null
    }

    fun extractDue(text: String): Int? = when {
        "پس‌فردا" in text || "پس فردا" in text -> 2
        "فردا" in text -> 1
        "امروز" in text || "امشب" in text -> 0
        "هفته بعد" in text || "هفته آینده" in text || "هفته‌ی بعد" in text -> 7
        else -> null
    }

    fun guess(text: String): CaptureGuess {
        val t = text.trim()
        if (t.isEmpty()) return CaptureGuess(CaptureType.NOTE, 0, null, null, "")
        val amount = extractAmount(t)
        val due = extractDue(t)
        if (Regex("https?://|www\\.").containsMatchIn(t)) return CaptureGuess(CaptureType.LINK, 95, null, due, "متن شامل لینک است")
        for ((type, words, why) in rules) {
            val hit = words.firstOrNull { t.contains(it) } ?: continue
            if (CaptureType.isMoney(type) && amount == null && type != CaptureType.DEBT && type != CaptureType.RECEIVABLE) {
                // money word without amount: weaker signal
                return CaptureGuess(type, 55, null, due, "$why («$hit») بدون مبلغ")
            }
            return CaptureGuess(type, if (amount != null && CaptureType.isMoney(type)) 90 else 75, amount, due, "$why («$hit»)")
        }
        if (amount != null && amount >= 1000) return CaptureGuess(CaptureType.EXPENSE, 50, amount, due, "مبلغ پیدا شد")
        if (due != null) return CaptureGuess(CaptureType.TASK, 60, null, due, "تاریخ پیدا شد")
        return CaptureGuess(if (t.length > 80) CaptureType.NOTE else CaptureType.IDEA, 35, null, null, "حدس کلی")
    }
}

// ---------------------------------------------------------------- Reports

data class ProjectMove(val project: Project, val tasksDone: Int, val activity: Int)
data class Report(
    val title: String,
    val from: LocalDate, val toExclusive: LocalDate,
    val completed: List<Task>, val overdue: List<Task>, val postponed: List<Task>,
    val progressed: List<ProjectMove>, val stalled: List<Project>, val needDecision: List<Project>,
    val goals: List<Goal>, val goalsCompleted: Int,
    val oppsReviewed: Int, val oppsActive: Int,
    val income: Long, val expense: Long,
    val completionRate: Int, val focusMinutes: Int,
    val nextImportant: List<Task>,
    val timeSinks: List<String>,
)

object ReportBuilder {
    fun build(
        title: String, from: LocalDate, toExclusive: LocalDate, today: LocalDate,
        tasks: List<Task>, projects: List<Project>, opps: List<Opportunity>, finance: List<FinanceRecord>,
        goals: List<Goal>, activity: List<Activity>,
    ): Report {
        val s = Time.startOfDay(from); val e = Time.startOfDay(toExclusive)
        fun inR(ms: Long?) = ms != null && ms >= s && ms < e
        val completed = tasks.filter { it.status == TaskStatus.DONE && inR(it.completedAt) }
        val dueInRange = tasks.filter { !it.archived && inR(it.dueDate) }
        val overdue = tasks.filter { !it.archived && it.status != TaskStatus.DONE && it.dueDate != null && Time.date(it.dueDate).isBefore(today) }
        val postponed = tasks.filter { it.postponeCount >= 2 && it.status != TaskStatus.DONE }.sortedByDescending { it.postponeCount }
        val progressed = projects.mapNotNull { p ->
            val done = completed.count { it.projectId == p.id }
            val act = activity.count { it.projectId == p.id && inR(it.at) }
            if (done + act > 0) ProjectMove(p, done, act) else null
        }.sortedByDescending { it.tasksDone * 3 + it.activity }
        val stalled = projects.filter { it.status == ProjectStatus.ACTIVE && Time.daysBetween(Time.date(it.lastActivityAt), today) >= 14 }
        val needDecision = projects.filter { it.status == ProjectStatus.WAITING || it.blocker.isNotBlank() || (it.status == ProjectStatus.PAUSED) }
        val rate = if (dueInRange.isEmpty()) (if (completed.isEmpty()) 0 else 100) else (dueInRange.count { it.status == TaskStatus.DONE } * 100 / dueInRange.size)
        val nextWeek = tasks.filter { it.status != TaskStatus.DONE && !it.archived && it.dueDate != null && !Time.date(it.dueDate).isAfter(today.plusDays(7)) }
            .sortedWith(compareByDescending<Task> { it.priority * 10 + if (it.important) 5 else 0 }.thenBy { it.dueDate })
            .take(5)
        val sinks = mutableListOf<String>()
        postponed.take(3).forEach { sinks += "«${it.title}» ${Fa.num(it.postponeCount)} بار عقب افتاده؛ یا کوچکش کن یا حذفش کن." }
        val doneLow = completed.count { it.priority == 0 }
        if (completed.size >= 4 && doneLow * 2 > completed.size) sinks += "بیشتر کارهای انجام‌شده کم‌اولویت بودند؛ کارهای مهم را جلوتر بینداز."
        stalled.take(2).forEach { sinks += "پروژهٔ «${it.name}» فعال است ولی دو هفته کاری رویش نشده." }
        if (overdue.size >= 5) sinks += "${Fa.num(overdue.size)} کار عقب‌افتاده داری؛ موعدهای واقع‌بینانه‌تر بگذار."
        return Report(
            title, from, toExclusive, completed, overdue, postponed, progressed, stalled, needDecision,
            goals.filter { !it.archived }, goals.count { inR(it.completedAt) },
            opps.count { inR(it.updatedAt) }, opps.count { it.status == OppStatus.ACTIVE },
            finance.filter { it.kind == FinKind.INCOME && inR(it.date) }.sumOf { it.amount },
            finance.filter { it.kind == FinKind.EXPENSE && inR(it.date) }.sumOf { it.amount },
            rate, completed.sumOf { it.estimateMinutes }, nextWeek, sinks,
        )
    }

    fun weekly(today: LocalDate, tasks: List<Task>, projects: List<Project>, opps: List<Opportunity>, fin: List<FinanceRecord>, goals: List<Goal>, act: List<Activity>): Report {
        val ws = Time.weekStart(today)
        return build("گزارش این هفته", ws, ws.plusDays(7), today, tasks, projects, opps, fin, goals, act)
    }

    fun monthly(today: LocalDate, tasks: List<Task>, projects: List<Project>, opps: List<Opportunity>, fin: List<FinanceRecord>, goals: List<Goal>, act: List<Activity>): Report {
        val (s, e) = FinanceCalc.jalaliMonthRange(today, 0)
        return build("گزارش ${Jalali.monthTitle(today)}", s, e, today, tasks, projects, opps, fin, goals, act)
    }

    /** Tasks completed per day for the last 7 days (oldest first). */
    fun last7(tasks: List<Task>, today: LocalDate): List<Pair<LocalDate, Int>> = (6 downTo 0).map { back ->
        val d = today.minusDays(back.toLong())
        d to tasks.count { it.completedAt != null && Time.date(it.completedAt) == d }
    }
}
