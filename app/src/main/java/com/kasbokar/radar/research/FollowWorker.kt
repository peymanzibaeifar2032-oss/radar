package com.kasbokar.radar.research

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import com.kasbokar.radar.RadarApp
import com.kasbokar.radar.core.Fa
import com.kasbokar.radar.notify.Notifier
import java.util.concurrent.TimeUnit

/** Once a week, re-runs each followed research (quick) and notifies only when new sources appear. */
class FollowWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as RadarApp
        val tokens = ResearchTokenStore(app, ResearchDeps.boxFactory())
        val research = ResearchService(app.repo, ResearchDeps.clientFactory(), tokens)
        val updates = runCatching { research.refreshFollowed() }.getOrDefault(emptyList())
        for ((title, n) in updates) {
            Notifier.post(
                applicationContext, Notifier.CH_RESEARCH, (20_000 + title.hashCode()).and(0x7fff_ffff),
                "تحقیق به‌روز شد",
                "«$title»: ${Fa.num(n.toLong())} منبع تازه پیدا شد.",
            )
        }
        return Result.success()
    }

    companion object {
        const val WORK = "radar-follow-weekly"
        fun schedule(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<FollowWorker>(7, TimeUnit.DAYS)
                .setInitialDelay(7, TimeUnit.DAYS)
                .build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}
