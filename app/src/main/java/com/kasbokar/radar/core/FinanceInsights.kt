package com.kasbokar.radar.core

import com.kasbokar.radar.data.Budget
import com.kasbokar.radar.data.FinKind
import com.kasbokar.radar.data.FinanceRecord
import java.time.LocalDate
import kotlin.math.roundToInt

/** Spending of one category in one Jalali month vs. the previous month. All local, nothing leaves the phone. */
data class CategorySpend(val category: String, val amount: Long, val previous: Long, val share: Float) {
    /** Percent change vs previous month, null when there is nothing to compare with. */
    val changePct: Int? get() = if (previous <= 0) null else (((amount - previous).toDouble() / previous) * 100).roundToInt()
}

data class MonthCompare(val title: String, val prevTitle: String, val expense: Long, val prevExpense: Long, val income: Long, val prevIncome: Long) {
    val expenseChangePct: Int? get() = if (prevExpense <= 0) null else (((expense - prevExpense).toDouble() / prevExpense) * 100).roundToInt()
    val incomeChangePct: Int? get() = if (prevIncome <= 0) null else (((income - prevIncome).toDouble() / prevIncome) * 100).roundToInt()
}

data class BudgetStatus(val budget: Budget, val spent: Long) {
    val ratio: Float get() = if (budget.monthlyLimit <= 0) 0f else spent.toFloat() / budget.monthlyLimit
    val exceeded: Boolean get() = budget.monthlyLimit > 0 && spent > budget.monthlyLimit
    val warning: Boolean get() = !exceeded && ratio >= 0.8f
    val remaining: Long get() = budget.monthlyLimit - spent
}

object FinanceInsights {
    const val OTHER = "سایر"
    fun cat(r: FinanceRecord) = r.category.trim().ifBlank { OTHER }

    private fun inRange(ms: Long, r: Pair<LocalDate, LocalDate>): Boolean { val d = Time.date(ms); return !d.isBefore(r.first) && d.isBefore(r.second) }

    /** Expenses (and paid debts are NOT included: they are transfers, not spending categories). */
    fun expensesIn(records: List<FinanceRecord>, range: Pair<LocalDate, LocalDate>) =
        records.filter { it.kind == FinKind.EXPENSE && inRange(it.date, range) }

    /** Category breakdown for the Jalali month `back` months ago (0 = this month), biggest first. */
    fun byCategory(records: List<FinanceRecord>, today: LocalDate, back: Int = 0): List<CategorySpend> {
        val cur = expensesIn(records, FinanceCalc.jalaliMonthRange(today, back)).groupBy { cat(it) }.mapValues { e -> e.value.sumOf { it.amount } }
        val prev = expensesIn(records, FinanceCalc.jalaliMonthRange(today, back + 1)).groupBy { cat(it) }.mapValues { e -> e.value.sumOf { it.amount } }
        val total = cur.values.sum().coerceAtLeast(1)
        return cur.map { (c, a) -> CategorySpend(c, a, prev[c] ?: 0, a.toFloat() / total) }.sortedByDescending { it.amount }
    }

    fun compare(records: List<FinanceRecord>, today: LocalDate, back: Int = 0): MonthCompare {
        val r0 = FinanceCalc.jalaliMonthRange(today, back); val r1 = FinanceCalc.jalaliMonthRange(today, back + 1)
        fun sum(kind: String, r: Pair<LocalDate, LocalDate>) = records.filter { it.kind == kind && inRange(it.date, r) }.sumOf { it.amount }
        return MonthCompare(
            Jalali.monthTitle(r0.first), Jalali.monthTitle(r1.first),
            sum(FinKind.EXPENSE, r0), sum(FinKind.EXPENSE, r1), sum(FinKind.INCOME, r0), sum(FinKind.INCOME, r1),
        )
    }

    fun budgets(records: List<FinanceRecord>, budgets: List<Budget>, today: LocalDate): List<BudgetStatus> {
        val spent = expensesIn(records, FinanceCalc.jalaliMonthRange(today, 0)).groupBy { cat(it) }.mapValues { e -> e.value.sumOf { it.amount } }
        return budgets.map { BudgetStatus(it, spent[it.category.trim().ifBlank { OTHER }] ?: 0) }
            .sortedWith(compareByDescending<BudgetStatus> { it.exceeded }.thenByDescending { it.ratio })
    }

    /** Key used to send each budget alert only once per category, per level, per Jalali month. */
    fun alertKey(category: String, level: String, today: LocalDate): String {
        val j = Jalali.fromGregorian(today)
        return "budget:${j.y}-${j.m}:$level:$category"
    }
}
