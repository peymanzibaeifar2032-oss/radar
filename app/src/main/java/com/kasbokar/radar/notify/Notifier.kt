package com.kasbokar.radar.notify

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.*
import com.kasbokar.radar.MainActivity
import com.kasbokar.radar.R
import com.kasbokar.radar.RadarApp
import com.kasbokar.radar.core.Fa
import com.kasbokar.radar.core.Time
import com.kasbokar.radar.data.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

object Notifier {
    const val CH_TASKS = "radar_tasks"; const val CH_OVERDUE = "radar_overdue"; const val CH_FINANCE = "radar_finance"
    const val CH_FOLLOW = "radar_followup"; const val CH_PROJECTS = "radar_projects"; const val CH_RESEARCH = "radar_research"

    fun createChannels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        listOf(
            Triple(CH_TASKS, "موعد کارها و یادآوری‌ها", NotificationManager.IMPORTANCE_HIGH),
            Triple(CH_OVERDUE, "کارهای عقب‌افتاده", NotificationManager.IMPORTANCE_DEFAULT),
            Triple(CH_FINANCE, "پرداخت‌ها و دریافت‌ها", NotificationManager.IMPORTANCE_DEFAULT),
            Triple(CH_FOLLOW, "پیگیری فرصت‌ها و تصمیم‌ها", NotificationManager.IMPORTANCE_LOW),
            Triple(CH_PROJECTS, "پروژه‌های بی‌حرکت", NotificationManager.IMPORTANCE_LOW),
            Triple(CH_RESEARCH, "تحقیق رادار", NotificationManager.IMPORTANCE_DEFAULT),
        ).forEach { (id, name, imp) -> nm.createNotificationChannel(NotificationChannel(id, name, imp)) }
    }

    fun canNotify(ctx: Context) = NotificationManagerCompat.from(ctx).areNotificationsEnabled()

    private fun openApp(ctx: Context, req: Int) = PendingIntent.getActivity(
        ctx, req, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    @SuppressLint("MissingPermission")
    fun post(ctx: Context, channel: String, id: Int, title: String, text: String, actions: List<NotificationCompat.Action> = emptyList()) {
        if (!canNotify(ctx)) return
        val b = NotificationCompat.Builder(ctx, channel)
            .setSmallIcon(R.drawable.ic_stat_radar)
            .setColor(0xFF7C4DFF.toInt())
            .setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(openApp(ctx, id)).setAutoCancel(true)
        actions.forEach { b.addAction(it) }
        NotificationManagerCompat.from(ctx).notify(id, b.build())
    }

    // ---- scheduling
    fun scheduleDaily(ctx: Context, hour: Int) {
        val now = LocalDateTime.now(Time.zone)
        var next = now.toLocalDate().atTime(hour, 0)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val req = PeriodicWorkRequestBuilder<DigestWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES).build()
        WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("radar-daily-digest", ExistingPeriodicWorkPolicy.UPDATE, req)
    }

    fun scheduleReminder(ctx: Context, t: Task) {
        val wm = WorkManager.getInstance(ctx)
        val name = "radar-reminder-${t.id}"
        val at = t.reminderAt
        if (at == null || t.status == TaskStatus.DONE || at <= System.currentTimeMillis()) { wm.cancelUniqueWork(name); return }
        val req = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(at - System.currentTimeMillis(), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf("taskId" to t.id)).build()
        wm.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, req)
    }

    fun cancelReminder(ctx: Context, taskId: Long) = WorkManager.getInstance(ctx).cancelUniqueWork("radar-reminder-$taskId")

    fun taskActions(ctx: Context, taskId: Long): List<NotificationCompat.Action> {
        fun pi(action: String, code: Int) = PendingIntent.getBroadcast(
            ctx, code, Intent(ctx, NotificationActionReceiver::class.java).setAction(action).putExtra("taskId", taskId),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return listOf(
            NotificationCompat.Action(0, "انجام شد", pi(NotificationActionReceiver.DONE, (taskId * 10 + 1).toInt())),
            NotificationCompat.Action(0, "یک ساعت بعد", pi(NotificationActionReceiver.SNOOZE, (taskId * 10 + 2).toInt())),
        )
    }
}

class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getLong("taskId", -1)
        val repo = (applicationContext as RadarApp).repo
        val t = repo.dao.task(id) ?: return Result.success()
        if (t.status == TaskStatus.DONE || !repo.settings.state.value.notifyTasks) return Result.success()
        Notifier.post(applicationContext, Notifier.CH_TASKS, (10_000 + id).toInt(), "یادآوری: ${t.title}",
            t.description.ifBlank { "وقتش رسیده. اگر انجام شد علامت بزن." }, Notifier.taskActions(applicationContext, id))
        return Result.success()
    }
}

/** Once a day: at most one calm summary per enabled category (no notification spam). */
class DigestWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as RadarApp).repo
        val s = repo.settings.state.value
        val today = LocalDate.now(Time.zone)
        val tasks = repo.dao.allTasks().filter { it.status != TaskStatus.DONE && !it.archived }
        if (s.notifyTasks) {
            val dueToday = tasks.filter { it.dueDate != null && Time.date(it.dueDate) == today }
            if (dueToday.isNotEmpty()) Notifier.post(applicationContext, Notifier.CH_TASKS, 1, "امروز ${Fa.num(dueToday.size)} کار داری",
                dueToday.sortedByDescending { it.priority }.take(4).joinToString("، ") { it.title })
        }
        if (s.notifyOverdue) {
            val overdue = tasks.filter { it.dueDate != null && Time.date(it.dueDate).isBefore(today) }
            if (overdue.isNotEmpty()) Notifier.post(applicationContext, Notifier.CH_OVERDUE, 2, "${Fa.num(overdue.size)} کار عقب افتاده",
                "مهم‌ترین: ${overdue.maxByOrNull { it.priority }!!.title}")
        }
        if (s.notifyFinance) {
            val fin = repo.dao.allFinance().filter { !it.settled && it.dueDate != null && !Time.date(it.dueDate).isAfter(today.plusDays(2)) }
            val pay = fin.filter { it.kind == FinKind.DEBT }; val get = fin.filter { it.kind == FinKind.RECEIVABLE }
            if (pay.isNotEmpty()) Notifier.post(applicationContext, Notifier.CH_FINANCE, 3, "پرداخت نزدیک یا گذشته", pay.joinToString("، ") { "${it.title} (${Fa.moneyShort(it.amount, s.currency)})" })
            if (get.isNotEmpty()) Notifier.post(applicationContext, Notifier.CH_FINANCE, 4, "طلب برای پیگیری", get.joinToString("، ") { "${it.title} (${Fa.moneyShort(it.amount, s.currency)})" })
        }
        if (s.notifyFollowUp) {
            val opps = repo.dao.allOpportunities().filter { it.reviewDate != null && Time.date(it.reviewDate) == today && it.status != OppStatus.REJECTED }
            val decs = repo.dao.allDecisions().filter { it.reviewAt != null && Time.date(it.reviewAt) == today }
            if (opps.size + decs.size > 0) Notifier.post(applicationContext, Notifier.CH_FOLLOW, 5, "امروز وقت بررسی است",
                (opps.map { "فرصت: ${it.name}" } + decs.map { "تصمیم: ${it.title}" }).joinToString("، "))
        }
        runCatching { BudgetAlerts.check(applicationContext, repo, today) }
        com.kasbokar.radar.widget.RadarWidget.refresh(applicationContext)
        if (s.notifyProjects && today.dayOfWeek == java.time.DayOfWeek.SATURDAY) {
            val idle = repo.dao.allProjects().filter { it.status == ProjectStatus.ACTIVE && Time.daysBetween(Time.date(it.lastActivityAt), today) >= 7 }
            if (idle.isNotEmpty()) Notifier.post(applicationContext, Notifier.CH_PROJECTS, 6, "پروژه‌هایی که منتظر تو هستند", idle.joinToString("، ") { it.name })
        }
        return Result.success()
    }
}

class NotificationActionReceiver : BroadcastReceiver() {
    companion object { const val DONE = "com.kasbokar.radar.DONE"; const val SNOOZE = "com.kasbokar.radar.SNOOZE" }

    override fun onReceive(ctx: Context, intent: Intent) {
        val id = intent.getLongExtra("taskId", -1)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val repo = (ctx.applicationContext as RadarApp).repo
                val t = repo.dao.task(id)
                if (t != null) when (intent.action) {
                    DONE -> if (t.status != TaskStatus.DONE) repo.toggleTask(t)
                    SNOOZE -> repo.dao.task(id)?.let { cur ->
                        val nt = cur.copy(reminderAt = System.currentTimeMillis() + 3600_000L)
                        repo.dao.upsertTask(nt); Notifier.scheduleReminder(ctx, nt)
                    }
                }
                NotificationManagerCompat.from(ctx).cancel((10_000 + id).toInt())
                com.kasbokar.radar.widget.RadarWidget.refresh(ctx)
            } finally { pending.finish() }
        }
    }
}
