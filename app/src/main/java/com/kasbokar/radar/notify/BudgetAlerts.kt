package com.kasbokar.radar.notify

import android.content.Context
import com.kasbokar.radar.core.Fa
import com.kasbokar.radar.core.FinanceInsights
import com.kasbokar.radar.core.Time
import com.kasbokar.radar.data.Repo
import java.time.LocalDate

/** Local budget alerts. Each alert (80% / exceeded) fires at most once per category per Jalali month. Nothing leaves the phone. */
object BudgetAlerts {
    suspend fun check(ctx: Context, repo: Repo, today: LocalDate = LocalDate.now(Time.zone)) {
        val s = repo.settings.state.value
        if (!s.notifyFinance) return
        val sp = ctx.getSharedPreferences("radar_alerts", Context.MODE_PRIVATE)
        FinanceInsights.budgets(repo.dao.allFinance(), repo.dao.allBudgets(), today).forEach { b ->
            val level = when { b.exceeded -> "over"; b.warning -> "warn"; else -> return@forEach }
            val key = FinanceInsights.alertKey(b.budget.category, level, today)
            if (sp.getBoolean(key, false)) return@forEach
            sp.edit().putBoolean(key, true).apply()
            val title = if (level == "over") "از بودجهٔ «${b.budget.category}» رد شدی" else "۸۰٪ بودجهٔ «${b.budget.category}» خرج شد"
            val text = "خرج این ماه: ${Fa.money(b.spent, s.currency)} از ${Fa.money(b.budget.monthlyLimit, s.currency)}"
            Notifier.post(ctx, Notifier.CH_FINANCE, 20_000 + (b.budget.category.hashCode() and 0xFFFF), title, text)
        }
    }
}
