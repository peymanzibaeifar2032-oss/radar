package com.kasbokar.radar.core

import com.kasbokar.radar.data.*
import java.time.LocalDate

/** One thing shown on a calendar day. kind: TASK, REPEAT (future occurrence of a repeating task), REMINDER, GOAL, MONEY. */
data class CalItem(val kind: String, val title: String, val refId: Long, val done: Boolean = false, val time: Long? = null)

object CalendarCalc {
    /** Cells of a Jalali month grid, Saturday first; null = empty cell before day 1. */
    fun grid(jy: Int, jm: Int): List<LocalDate?> {
        val first = Jalali.toGregorian(JDate(jy, jm, 1))
        val lead = (first.dayOfWeek.value - java.time.DayOfWeek.SATURDAY.value + 7) % 7
        val len = Jalali.monthLength(jy, jm)
        return List(lead) { null } + (0 until len).map { first.plusDays(it.toLong()) }
    }

    fun shift(jy: Int, jm: Int, by: Int): Pair<Int, Int> {
        val total = jy * 12 + (jm - 1) + by
        return Math.floorDiv(total, 12) to (Math.floorMod(total, 12) + 1)
    }

    /** Everything that falls inside [from, toExclusive), grouped by day. */
    fun items(
        from: LocalDate, toExclusive: LocalDate,
        tasks: List<Task>, goals: List<Goal>, finance: List<FinanceRecord>,
    ): Map<LocalDate, List<CalItem>> {
        val out = HashMap<LocalDate, MutableList<CalItem>>()
        fun add(d: LocalDate, item: CalItem) { if (!d.isBefore(from) && d.isBefore(toExclusive)) out.getOrPut(d) { mutableListOf() } += item }
        for (t in tasks) {
            if (t.archived) continue
            val due = t.dueDate?.let { Time.date(it) }
            if (due != null) add(due, CalItem("TASK", t.title, t.id, t.status == TaskStatus.DONE, t.dueDate))
            // Reminder on a different day than the due date.
            t.reminderAt?.let { r -> val rd = Time.date(r); if (rd != due && t.status != TaskStatus.DONE) add(rd, CalItem("REMINDER", t.title, t.id, false, r)) }
            // Future occurrences of open repeating tasks (preview only; they are created when the current one is done).
            if (t.recurrence != Recurrence.NONE && t.status != TaskStatus.DONE && due != null) {
                RecurrenceCalc.occurrences(t, from, toExclusive).filter { it != due }.forEach { add(it, CalItem("REPEAT", t.title, t.id)) }
            }
        }
        for (g in goals) if (!g.archived) g.deadline?.let { add(Time.date(it), CalItem("GOAL", g.title, g.id, g.completedAt != null)) }
        for (f in finance) if ((f.kind == FinKind.RECEIVABLE || f.kind == FinKind.DEBT)) f.dueDate?.let {
            add(Time.date(it), CalItem("MONEY", (if (f.kind == FinKind.RECEIVABLE) "دریافت: " else "پرداخت: ") + f.title, f.id, f.settled))
        }
        return out.mapValues { (_, l) -> l.sortedWith(compareBy<CalItem> { it.done }.thenBy { it.time ?: Long.MAX_VALUE }) }
    }
}
