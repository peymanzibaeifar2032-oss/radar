package com.kasbokar.radar

import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import com.kasbokar.radar.update.UpdateChecker
import com.kasbokar.radar.update.UpdateResult
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

/** Pure-logic tests for the 1.1.0 features (no Android needed). */
class V11LogicTest {
    private val today = LocalDate.of(2026, 11, 29) // یکشنبه ۸ آذر ۱۴۰۵

    @Before fun zone() { Time.zone = ZoneId.of("Asia/Tehran") }
    private fun at(d: LocalDate, h: Int = 10) = Time.startOfDay(d) + h * 3600_000L
    private fun j(y: Int, m: Int, d: Int) = Jalali.toGregorian(JDate(y, m, d))

    // ---------------- Jalali
    @Test fun jalaliMoreKnownDates() {
        assertEquals(JDate(1404, 1, 1), Jalali.fromGregorian(LocalDate.of(2025, 3, 21)))
        assertEquals(JDate(1405, 1, 1), Jalali.fromGregorian(LocalDate.of(2026, 3, 21)))
        assertEquals(JDate(1403, 12, 30), Jalali.fromGregorian(LocalDate.of(2025, 3, 20))) // 1403 is leap
        assertEquals(LocalDate.of(2026, 1, 1), j(1404, 10, 11))
        assertEquals(LocalDate.of(1979, 2, 11), j(1357, 11, 22))
        assertEquals(LocalDate.of(2000, 1, 1), j(1378, 10, 11))
        assertEquals(31, Jalali.monthLength(1405, 6)); assertEquals(30, Jalali.monthLength(1405, 7))
        assertEquals(30, Jalali.monthLength(1403, 12)); assertEquals(29, Jalali.monthLength(1404, 12))
        assertTrue(Jalali.isLeap(1408)); assertFalse(Jalali.isLeap(1405))
    }

    @Test fun jalaliRoundTripFortyYears() {
        var d = LocalDate.of(2000, 1, 1)
        while (d.isBefore(LocalDate.of(2040, 1, 1))) {
            val jd = Jalali.fromGregorian(d)
            assertEquals(d, Jalali.toGregorian(jd))
            assertTrue(jd.d in 1..Jalali.monthLength(jd.y, jd.m))
            d = d.plusDays(1)
        }
    }

    @Test fun calendarGridStartsOnSaturday() {
        val g = CalendarCalc.grid(1405, 9) // 1 Azar 1405 = Sunday 22 Nov 2026 → 1 blank (Saturday)
        assertEquals(LocalDate.of(2026, 11, 22), j(1405, 9, 1))
        assertEquals(DayOfWeek.SUNDAY, j(1405, 9, 1).dayOfWeek)
        assertNull(g.first()); assertEquals(j(1405, 9, 1), g[1]); assertEquals(30, g.filterNotNull().size)
        val g2 = CalendarCalc.grid(1405, 10) // 1 Dey 1405 = Tuesday 22 Dec 2026 → 3 blanks (Sat, Sun, Mon)
        assertEquals(DayOfWeek.TUESDAY, j(1405, 10, 1).dayOfWeek)
        assertEquals(3, g2.takeWhile { it == null }.size)
        val g3 = CalendarCalc.grid(1405, 1) // 1 Farvardin 1405 = Saturday 21 Mar 2026 → no blanks
        assertEquals(DayOfWeek.SATURDAY, j(1405, 1, 1).dayOfWeek); assertEquals(j(1405, 1, 1), g3.first())
        assertEquals(1406 to 1, CalendarCalc.shift(1405, 12, 1)); assertEquals(1404 to 12, CalendarCalc.shift(1405, 1, -1))
    }

    @Test fun calendarItemsIncludeTasksRemindersGoalsMoneyAndRepeats() {
        val from = j(1405, 9, 1); val to = from.plusDays(30)
        val tasks = listOf(
            Task(id = 1, title = "جلسه", dueDate = at(today), reminderAt = at(today.minusDays(1), 20)),
            Task(id = 2, title = "ورزش", dueDate = at(today), recurrence = Recurrence.WEEKLY),
            Task(id = 3, title = "آرشیوی", dueDate = at(today), archived = true),
        )
        val goals = listOf(Goal(id = 4, title = "پس‌انداز", deadline = at(today.plusDays(3))))
        val fin = listOf(FinanceRecord(id = 5, kind = FinKind.DEBT, title = "قسط", amount = 10, settled = false, dueDate = at(today.plusDays(1))))
        val m = CalendarCalc.items(from, to, tasks, goals, fin)
        assertEquals(setOf("جلسه", "ورزش"), m[today]!!.map { it.title }.toSet())
        assertEquals("REMINDER", m[today.minusDays(1)]!!.single().kind)
        assertEquals("GOAL", m[today.plusDays(3)]!!.single().kind)
        assertEquals("MONEY", m[today.plusDays(1)]!!.single().kind)
        assertEquals("REPEAT", m[today.plusDays(7)]!!.single().kind) // next week's preview
    }

    // ---------------- Recurrence
    private fun task(rule: String, due: LocalDate, interval: Int = 1, days: String = "", anchor: Int = 0) =
        Task(id = 9, title = "t", recurrence = rule, recurInterval = interval, recurDays = days, recurAnchor = anchor, dueDate = at(due))

    @Test fun dailyEveryNDays() {
        assertEquals(today.plusDays(3), RecurrenceCalc.nextDue(today, RepeatRule(Recurrence.DAILY, 3), today))
        // overdue daily task jumps to today or later
        assertEquals(today.plusDays(1), RecurrenceCalc.nextDue(today.minusDays(5), RepeatRule(Recurrence.DAILY, 2), today))
    }

    @Test fun weeklyOnChosenDays() {
        // Every Saturday (ISO 6) — from Sunday 29 Nov → Saturday 5 Dec
        assertEquals(LocalDate.of(2026, 12, 5), RecurrenceCalc.advance(today, RepeatRule(Recurrence.WEEKLY, 1, setOf(6))))
        // Sat + Mon + Wed: from Saturday → Monday → Wednesday → next Saturday
        val r = RepeatRule(Recurrence.WEEKLY, 1, setOf(6, 1, 3))
        val sat = LocalDate.of(2026, 12, 5)
        val mon = RecurrenceCalc.advance(sat, r); assertEquals(DayOfWeek.MONDAY, mon.dayOfWeek)
        val wed = RecurrenceCalc.advance(mon, r); assertEquals(DayOfWeek.WEDNESDAY, wed.dayOfWeek)
        assertEquals(sat.plusWeeks(1), RecurrenceCalc.advance(wed, r))
        // Every 2 weeks on Saturday
        assertEquals(sat.plusWeeks(2), RecurrenceCalc.advance(sat, RepeatRule(Recurrence.WEEKLY, 2, setOf(6))))
        // No days chosen = same weekday
        assertEquals(today.plusWeeks(1), RecurrenceCalc.advance(today, RepeatRule(Recurrence.WEEKLY)))
    }

    @Test fun monthlyFollowsJalaliMonthsWithoutDrift() {
        // First of every Shamsi month
        val r1 = RepeatRule(Recurrence.MONTHLY, 1, anchorDay = 1)
        assertEquals(j(1405, 10, 1), RecurrenceCalc.advance(j(1405, 9, 1), r1))
        assertEquals(j(1406, 1, 1), RecurrenceCalc.advance(j(1405, 12, 1), r1))
        // 31 Shahrivar → 30 Mehr (short month) → back to 31 Farvardin next year thanks to the anchor
        val r31 = RepeatRule(Recurrence.MONTHLY, 1, anchorDay = 31)
        var d = j(1405, 6, 31)
        d = RecurrenceCalc.advance(d, r31); assertEquals(j(1405, 7, 30), d)
        repeat(5) { d = RecurrenceCalc.advance(d, r31) } // Aban…Esfand
        assertEquals(j(1405, 12, 29), d) // 1405 Esfand has 29 days
        d = RecurrenceCalc.advance(d, r31); assertEquals(j(1406, 1, 31), d)
        // Every 3 months
        assertEquals(j(1405, 12, 8), RecurrenceCalc.advance(j(1405, 9, 8), RepeatRule(Recurrence.MONTHLY, 3)))
    }

    @Test fun yearlyKeepsJalaliDate() {
        assertEquals(j(1406, 9, 8), RecurrenceCalc.advance(j(1405, 9, 8), RepeatRule(Recurrence.YEARLY)))
        // 30 Esfand 1403 (leap) → 29 Esfand 1404 → back to 30 Esfand 1408 (leap) with anchor
        val r = RepeatRule(Recurrence.YEARLY, 1, anchorDay = 30)
        assertEquals(j(1404, 12, 29), RecurrenceCalc.advance(j(1403, 12, 30), r))
        assertEquals(j(1408, 12, 30), RecurrenceCalc.advance(j(1407, 12, 29), r))
    }

    @Test fun nextInstanceCopiesRuleAndShiftsReminder() {
        val t = task(Recurrence.WEEKLY, today, days = "6").copy(reminderAt = at(today, 9), status = TaskStatus.DONE)
        val n = RecurrenceCalc.nextInstance(t, today)!!
        assertEquals(LocalDate.of(2026, 12, 5), Time.date(n.dueDate!!))
        assertEquals(LocalDate.of(2026, 12, 5), Time.date(n.reminderAt!!))
        assertEquals("6", n.recurDays); assertEquals(TaskStatus.TODO, n.status); assertEquals(0L, n.id)
        assertNull(RecurrenceCalc.nextInstance(task(Recurrence.NONE, today), today))
    }

    @Test fun occurrencesAndDescriptions() {
        val t = task(Recurrence.WEEKLY, j(1405, 9, 7), days = "6") // 7 Azar 1405 is a Saturday
        val occ = RecurrenceCalc.occurrences(t, j(1405, 9, 1), j(1405, 10, 1))
        assertEquals(listOf(7, 14, 21, 28), occ.map { Jalali.fromGregorian(it).d })
        assertEquals("هر هفته، شنبه", RecurrenceCalc.describe(t))
        assertEquals("هر ماه، اول ماه", RecurrenceCalc.describe(task(Recurrence.MONTHLY, j(1405, 9, 1), anchor = 1)))
        assertEquals("هر ۲ روز یک بار", RecurrenceCalc.describe(task(Recurrence.DAILY, today, interval = 2)))
        assertEquals("هر سال، ۸ آذر", RecurrenceCalc.describe(task(Recurrence.YEARLY, today)))
    }

    // ---------------- Finance insights
    private fun exp(cat: String, amount: Long, d: LocalDate) = FinanceRecord(kind = FinKind.EXPENSE, title = cat, amount = amount, category = cat, date = at(d))

    @Test fun categoriesCompareAndBudgets() {
        val thisMonth = j(1405, 9, 5); val lastMonth = j(1405, 8, 10)
        val fin = listOf(
            exp("دفتر", 7_000_000, thisMonth), exp("بازاریابی", 3_000_000, thisMonth), exp("", 500_000, thisMonth),
            exp("دفتر", 5_000_000, lastMonth),
            FinanceRecord(kind = FinKind.INCOME, title = "پروژه", amount = 20_000_000, date = at(thisMonth)),
            FinanceRecord(kind = FinKind.INCOME, title = "پروژه", amount = 10_000_000, date = at(lastMonth)),
        )
        val cats = FinanceInsights.byCategory(fin, today)
        assertEquals(listOf("دفتر", "بازاریابی", "سایر"), cats.map { it.category })
        assertEquals(40, cats.first().changePct) // 7M vs 5M
        assertNull(cats[1].changePct)
        val cmp = FinanceInsights.compare(fin, today)
        assertEquals(10_500_000L, cmp.expense); assertEquals(5_000_000L, cmp.prevExpense); assertEquals(110, cmp.expenseChangePct); assertEquals(100, cmp.incomeChangePct)
        val st = FinanceInsights.budgets(fin, listOf(Budget(category = "دفتر", monthlyLimit = 6_000_000), Budget(category = "بازاریابی", monthlyLimit = 3_600_000), Budget(category = "غذا", monthlyLimit = 1)), today)
        assertTrue(st.first { it.budget.category == "دفتر" }.exceeded)
        assertTrue(st.first { it.budget.category == "بازاریابی" }.warning)
        assertFalse(st.first { it.budget.category == "غذا" }.exceeded)
        assertEquals("دفتر", st.first().budget.category) // exceeded first
        assertNotEquals(FinanceInsights.alertKey("دفتر", "over", today), FinanceInsights.alertKey("دفتر", "over", today.plusMonths(1)))
    }

    // ---------------- Balance tile formatting
    @Test fun compactMoneyNeverLosesMagnitude() {
        assertEquals("۱۲۳٫۵ میلیون", Fa.moneyShort(123_456_789, "").trim())
        assertEquals("−۲٫۵ میلیارد", Fa.moneyShort(-2_500_000_000, "").trim())
    }

    // ---------------- Update check decision
    @Test fun updateEvaluate() {
        val ok = """{"versionCode":3,"versionName":"1.2.0","apkUrl":"https://kasbokarapp.com/radar/RADAR-1.2.0.apk","notes":"x"}"""
        assertTrue(UpdateChecker.evaluate(ok, 2) is UpdateResult.Available)
        assertEquals(UpdateResult.UpToDate, UpdateChecker.evaluate(ok, 3))
        val evil = """{"versionCode":9,"versionName":"9","apkUrl":"https://evil.example/x.apk"}"""
        assertTrue(UpdateChecker.evaluate(evil, 2) is UpdateResult.Failed)
        assertTrue(UpdateChecker.evaluate("""{"versionCode":9,"versionName":"9","apkUrl":"http://kasbokarapp.com/x.apk"}""", 2) is UpdateResult.Failed)
        assertTrue(UpdateChecker.evaluate("<html>", 2) is UpdateResult.Failed)
        assertFalse(UpdateChecker.isTrustedApkUrl("https://kasbokarapp.com.evil.io/x.apk"))
        assertFalse(UpdateChecker.isTrustedApkUrl("https://kasbokarapp.com@evil.io/x.apk"))
    }
}
