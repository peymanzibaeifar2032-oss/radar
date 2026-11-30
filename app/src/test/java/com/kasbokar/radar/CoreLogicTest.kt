package com.kasbokar.radar

import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CoreLogicTest {
    private val today = LocalDate.of(2026, 11, 29)

    @Before fun zone() { Time.zone = ZoneId.of("Asia/Tehran") }

    private fun day(offset: Long) = Time.startOfDay(today.plusDays(offset)) + 10 * 3600_000L

    // ---------- Persian formatting & Jalali
    @Test fun jalaliKnownDates() {
        assertEquals(JDate(1405, 9, 8), Jalali.fromGregorian(today))
        assertEquals(JDate(1403, 1, 1), Jalali.fromGregorian(LocalDate.of(2024, 3, 20)))
        assertEquals(JDate(1399, 12, 30), Jalali.fromGregorian(LocalDate.of(2021, 3, 20)))
        assertEquals(LocalDate.of(2025, 3, 21), Jalali.toGregorian(JDate(1404, 1, 1)))
        assertTrue(Jalali.isLeap(1403)); assertFalse(Jalali.isLeap(1404))
        assertEquals("یکشنبه ۸ آذر ۱۴۰۵", Jalali.longDate(today))
    }

    @Test fun jalaliRoundTripTwoYears() {
        var d = LocalDate.of(2025, 1, 1)
        repeat(800) { assertEquals(d, Jalali.toGregorian(Jalali.fromGregorian(d))); d = d.plusDays(1) }
    }

    @Test fun moneyFormatting() {
        assertEquals("۱۲٬۵۰۰٬۰۰۰ تومان", Fa.money(12_500_000))
        assertEquals("۰ تومان", Fa.money(0))
        assertEquals("۱۲٫۵ میلیون تومان", Fa.moneyShort(12_500_000))
        assertEquals("۲ میلیارد تومان", Fa.moneyShort(2_000_000_000))
        assertEquals(12500L, Fa.parseAmount("۱۲٬۵۰۰"))
        assertNull(Fa.parseAmount("abc"))
    }

    // ---------- Opportunity scoring
    private fun opp(income: Long, cost: Long, hours: Int, diff: Int, risk: Int, chance: Int, fit: Int) =
        Opportunity(name = "x", estIncome = income, startCost = cost, hoursPerWeek = hours, difficulty = diff, risk = risk, successChance = chance, fit = fit)

    @Test fun scoringIsDeterministicAndBounded() {
        val best = OpportunityScorer.score(opp(100_000_000, 0, 0, 1, 1, 100, 5))
        val worst = OpportunityScorer.score(opp(0, 2_000_000_000, 60, 5, 5, 0, 1))
        assertEquals(100, best.total); assertEquals(0, worst.total)
        val mid = opp(10_000_000, 5_000_000, 10, 3, 3, 50, 3)
        assertEquals(OpportunityScorer.score(mid).total, OpportunityScorer.score(mid).total)
        assertEquals(7, OpportunityScorer.score(mid).factors.size)
        assertEquals(OpportunityScorer.score(mid).total.toDouble(), OpportunityScorer.score(mid).factors.sumOf { it.points }, 0.51)
    }

    @Test fun scoringRespondsToWeights() {
        val richRisky = opp(80_000_000, 50_000_000, 30, 4, 5, 30, 2)
        val safeSmall = opp(2_000_000, 100_000, 5, 1, 1, 90, 5)
        val incomeHeavy = ScoreWeights(income = 100, cost = 0, time = 0, success = 0, risk = 0, ease = 0, fit = 0)
        val safetyHeavy = ScoreWeights(income = 0, cost = 10, time = 10, success = 40, risk = 40, ease = 0, fit = 0)
        assertTrue(OpportunityScorer.score(richRisky, incomeHeavy).total > OpportunityScorer.score(safeSmall, incomeHeavy).total)
        assertTrue(OpportunityScorer.score(safeSmall, safetyHeavy).total > OpportunityScorer.score(richRisky, safetyHeavy).total)
    }

    @Test fun moreIncomeNeverLowersScore() {
        var prev = -1
        for (inc in listOf(0L, 500_000L, 5_000_000L, 50_000_000L, 500_000_000L)) {
            val s = OpportunityScorer.score(opp(inc, 1_000_000, 10, 3, 3, 50, 3)).total
            assertTrue(s >= prev); prev = s
        }
    }

    // ---------- Next step
    @Test fun nextStepPrefersOverdueUrgentOverFutureLow() {
        val tasks = listOf(
            Task(id = 1, title = "future low", priority = 0, dueDate = day(10)),
            Task(id = 2, title = "overdue urgent", priority = 3, dueDate = day(-2)),
            Task(id = 3, title = "today normal", priority = 1, dueDate = day(0)),
            Task(id = 4, title = "done", priority = 3, dueDate = day(-5), status = TaskStatus.DONE),
        )
        val ranked = NextStepEngine.rank(tasks, emptyList(), today)
        assertEquals(listOf(2L, 3L, 1L), ranked.map { it.taskId })
        assertTrue(ranked.first().reasons.any { it.contains("عقب") })
    }

    @Test fun nextStepSkipsFutureStartAndPausedProjectsRankLower() {
        val active = Project(id = 1, name = "A", status = ProjectStatus.ACTIVE, lastActivityAt = day(0))
        val paused = Project(id = 2, name = "P", status = ProjectStatus.PAUSED, lastActivityAt = day(0))
        val tasks = listOf(
            Task(id = 1, title = "in paused", priority = 2, dueDate = day(1), projectId = 2),
            Task(id = 2, title = "in active", priority = 2, dueDate = day(1), projectId = 1),
            Task(id = 3, title = "starts later", priority = 3, dueDate = day(0), startDate = day(3)),
        )
        val ranked = NextStepEngine.rank(tasks, listOf(active, paused), today)
        assertEquals(listOf(2L, 1L), ranked.map { it.taskId })
    }

    @Test fun nextStepFallsBackToFinanceAndProjects() {
        val rec = FinanceRecord(id = 9, kind = FinKind.RECEIVABLE, title = "علی", amount = 1_000_000, settled = false, dueDate = day(-1))
        assertEquals("finance", NextStepEngine.suggest(emptyList(), emptyList(), emptyList(), listOf(rec), today)?.kind)
        val p = Project(id = 3, name = "سایت", status = ProjectStatus.ACTIVE)
        assertEquals("project", NextStepEngine.suggest(emptyList(), listOf(p), emptyList(), emptyList(), today)?.kind)
        assertNull(NextStepEngine.suggest(emptyList(), emptyList(), emptyList(), emptyList(), today))
    }

    // ---------- Recurrence
    @Test fun recurrenceAdvancesPastToday() {
        assertEquals(today.plusDays(1), RecurrenceCalc.nextDue(today, Recurrence.DAILY, today))
        assertEquals(today, RecurrenceCalc.nextDue(today.minusDays(14), Recurrence.WEEKLY, today))
        assertEquals(LocalDate.of(2026, 12, 29), RecurrenceCalc.nextDue(today, Recurrence.MONTHLY, today))
        assertNull(RecurrenceCalc.nextDue(today, Recurrence.NONE, today))
        val t = Task(id = 5, title = "ورزش", recurrence = Recurrence.DAILY, dueDate = day(0), status = TaskStatus.DONE,
            checklistJson = encodeChecklist(listOf(CheckItem("a", true))))
        val n = RecurrenceCalc.nextInstance(t, today)!!
        assertEquals(0L, n.id); assertEquals(TaskStatus.TODO, n.status); assertEquals(today.plusDays(1), Time.date(n.dueDate!!))
        assertFalse(decodeChecklist(n.checklistJson).first().done)
    }

    // ---------- Finance
    @Test fun financeSummary() {
        val recs = listOf(
            FinanceRecord(kind = FinKind.INCOME, title = "حقوق", amount = 30_000_000, date = day(0)),
            FinanceRecord(kind = FinKind.EXPENSE, title = "اجاره", amount = 12_000_000, date = day(0), category = "خانه"),
            FinanceRecord(kind = FinKind.RECEIVABLE, title = "علی", amount = 5_000_000, settled = false, dueDate = day(-3)),
            FinanceRecord(kind = FinKind.RECEIVABLE, title = "رضا", amount = 2_000_000, settled = true, date = day(0)),
            FinanceRecord(kind = FinKind.DEBT, title = "قسط", amount = 4_000_000, settled = false, dueDate = day(2)),
        )
        val s = FinanceCalc.summarize(recs, today)
        assertEquals(32_000_000, s.income); assertEquals(12_000_000, s.expense); assertEquals(20_000_000, s.balance)
        assertEquals(5_000_000, s.receivables); assertEquals(4_000_000, s.debts)
        assertEquals(1, s.overdueReceivables.size); assertEquals(1, s.upcomingOut.size)
        assertEquals(6, s.months.size); assertEquals("آذر", s.months.last().label)
        assertTrue(s.alerts.any { it.severe })
    }

    @Test fun unusualExpenseNeedsHistory() {
        fun exp(amount: Long, back: Long) = FinanceRecord(kind = FinKind.EXPENSE, title = "غذا", category = "غذا", amount = amount, date = Time.startOfDay(today.minusDays(back)))
        assertTrue(FinanceCalc.unusualExpenses(listOf(exp(9_000_000, 0)), today).isEmpty())
        val withHistory = listOf(exp(9_000_000, 0), exp(3_000_000, 32), exp(3_000_000, 62), exp(3_000_000, 93))
        assertEquals(1, FinanceCalc.unusualExpenses(withHistory, today).size)
    }

    // ---------- Goals, decisions, projects
    @Test fun streaks() {
        val g = Goal(title = "مطالعه", kind = GoalKind.DAILY, target = 30.0)
        val d1 = GoalCalc.checkIn(g, today.minusDays(1), Time.startOfDay(today.minusDays(1)))
        val d2 = GoalCalc.checkIn(d1, today, Time.startOfDay(today))
        assertEquals(2, d2.streak); assertEquals(2.0, d2.current, 0.0)
        assertEquals(d2, GoalCalc.checkIn(d2, today, Time.startOfDay(today) + 1000))
        val gap = GoalCalc.checkIn(d2, today.plusDays(3), Time.startOfDay(today.plusDays(3)))
        assertEquals(1, gap.streak); assertEquals(2, gap.bestStreak)
        assertEquals(0, GoalCalc.liveStreak(d2, today.plusDays(5)))
    }

    @Test fun decisionAndProjectProgress() {
        val a = DecisionOption("A", benefit = 9, costScore = 2, riskScore = 2, timeScore = 3)
        val b = DecisionOption("B", benefit = 4, costScore = 8, riskScore = 7, timeScore = 7)
        assertEquals("A", DecisionCalc.best(listOf(a, b))?.name)
        val p = Project(id = 1, name = "x", stagesJson = encodeChecklist(listOf(CheckItem("s1", true), CheckItem("s2"))))
        val tasks = listOf(Task(title = "t", projectId = 1, status = TaskStatus.DONE), Task(title = "u", projectId = 1))
        assertEquals(50, ProjectCalc.progress(p, tasks))
        assertEquals(100, ProjectCalc.progress(p.copy(status = ProjectStatus.DONE), tasks))
    }

    // ---------- Type suggestion
    @Test fun captureGuess() {
        assertEquals(CaptureType.EXPENSE, TypeSuggester.guess("خرید لپ‌تاپ ۲۵ میلیون").type)
        assertEquals(25_000_000L, TypeSuggester.guess("خرید لپ‌تاپ ۲۵ میلیون").amount)
        assertEquals(CaptureType.LINK, TypeSuggester.guess("https://kasbokarapp.com").type)
        assertEquals(CaptureType.RECEIVABLE, TypeSuggester.guess("علی ۵۰۰ هزار تومن طلب").type)
        assertEquals(CaptureType.APPOINTMENT, TypeSuggester.guess("جلسه با حسابدار فردا").type)
        assertEquals(1, TypeSuggester.guess("جلسه با حسابدار فردا").dueOffsetDays)
        assertEquals(CaptureType.IDEA, TypeSuggester.guess("ایده: اپ نوبت‌دهی برای آرایشگاه").type)
        assertEquals(CaptureType.TASK, TypeSuggester.guess("باید به بانک زنگ بزنم").type)
    }

    // ---------- Reports
    @Test fun weeklyReportFromRealData() {
        val p = Project(id = 1, name = "سایت", status = ProjectStatus.ACTIVE, lastActivityAt = day(-20))
        val tasks = listOf(
            Task(id = 1, title = "a", projectId = 1, status = TaskStatus.DONE, completedAt = day(0), dueDate = day(0)),
            Task(id = 2, title = "b", dueDate = day(-1), postponeCount = 3),
        )
        val r = ReportBuilder.weekly(today, tasks, listOf(p), emptyList(),
            listOf(FinanceRecord(kind = FinKind.INCOME, title = "x", amount = 1000, date = day(0))), emptyList(), emptyList())
        assertEquals(1, r.completed.size); assertEquals(1, r.overdue.size); assertEquals(1, r.progressed.size)
        assertEquals(1, r.stalled.size); assertEquals(1000L, r.income); assertTrue(r.timeSinks.isNotEmpty())
    }
}
