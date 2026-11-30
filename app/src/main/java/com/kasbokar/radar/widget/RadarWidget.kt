package com.kasbokar.radar.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.kasbokar.radar.MainActivity
import com.kasbokar.radar.R
import com.kasbokar.radar.RadarApp
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.Repo
import com.kasbokar.radar.data.TaskStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate

/** What the widget shows. Built from local data only. */
data class WidgetContent(val lines: List<String>, val date: String)

object WidgetData {
    /**
     * Top "what to do now" items. When the app lock is on, task titles are hidden on the home screen
     * (only a count is shown) so nobody can read them without unlocking.
     */
    suspend fun build(repo: Repo, today: LocalDate = LocalDate.now(Time.zone)): WidgetContent {
        val s = repo.settings.state.value
        val tasks = repo.dao.allTasks()
        val projects = repo.dao.allProjects()
        val ranked = NextStepEngine.rank(tasks, projects, today)
        val date = Jalali.shortDate(today)
        if (s.lockEnabled) {
            val open = tasks.count { it.status != TaskStatus.DONE && !it.archived && it.dueDate != null && !Time.date(it.dueDate).isAfter(today) }
            return WidgetContent(listOf("🔒 قفل فعال است", if (open > 0) "${Fa.num(open)} کار برای امروز یا عقب‌افتاده" else "برای دیدن جزئیات اپ را باز کن"), date)
        }
        val lines = ranked.take(3).mapIndexed { i, sug -> (if (i == 0) "⚡ " else "• ") + sug.title + (sug.reasons.firstOrNull()?.takeIf { i == 0 }?.let { " — $it" } ?: "") }
        if (lines.isNotEmpty()) return WidgetContent(lines, date)
        val other = NextStepEngine.suggest(tasks, projects, repo.dao.allOpportunities(), repo.dao.allFinance(), today)
        return WidgetContent(listOfNotNull(other?.let { "⚡ " + it.title }), date)
    }
}

class RadarWidget : AppWidgetProvider() {
    companion object {
        const val ACTION_CAPTURE = "com.kasbokar.radar.action.CAPTURE"
        const val ACTION_VOICE = "com.kasbokar.radar.action.VOICE"

        /** Ask Android to redraw all RADAR widgets (call after data changes). Cheap no-op when there is no widget. */
        fun refresh(ctx: Context) {
            runCatching {
                val mgr = AppWidgetManager.getInstance(ctx)
                val ids = mgr.getAppWidgetIds(ComponentName(ctx, RadarWidget::class.java))
                if (ids.isNotEmpty()) ctx.sendBroadcast(Intent(ctx, RadarWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
            }
        }

        private fun pi(ctx: Context, action: String?, code: Int) = PendingIntent.getActivity(
            ctx, code,
            Intent(ctx, MainActivity::class.java).apply { action?.let { setAction(it) }; flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        fun views(ctx: Context, c: WidgetContent): RemoteViews = RemoteViews(ctx.packageName, R.layout.widget_radar).apply {
            setTextViewText(R.id.w_date, c.date)
            val ids = listOf(R.id.w_item1, R.id.w_item2, R.id.w_item3)
            ids.forEachIndexed { i, id ->
                val text = c.lines.getOrNull(i) ?: if (i == 0) ctx.getString(R.string.widget_empty) else null
                if (text == null) setViewVisibility(id, View.GONE) else { setViewVisibility(id, View.VISIBLE); setTextViewText(id, text) }
            }
            setOnClickPendingIntent(R.id.w_root, pi(ctx, null, 7001))
            setOnClickPendingIntent(R.id.w_capture, pi(ctx, ACTION_CAPTURE, 7002))
            setOnClickPendingIntent(R.id.w_voice, pi(ctx, ACTION_VOICE, 7003))
        }
    }

    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = (ctx.applicationContext as RadarApp).repo
                val content = runCatching { WidgetData.build(repo) }.getOrElse { WidgetContent(emptyList(), "") }
                ids.forEach { mgr.updateAppWidget(it, views(ctx, content)) }
            } finally { pending.finish() }
        }
    }
}
