package com.kasbokar.radar

import android.app.Application
import com.kasbokar.radar.data.RadarDb
import com.kasbokar.radar.data.Repo
import com.kasbokar.radar.data.SettingsStore
import com.kasbokar.radar.notify.Notifier

class RadarApp : Application() {
    lateinit var repo: Repo
        private set

    override fun onCreate() {
        super.onCreate()
        val settings = SettingsStore(this)
        repo = Repo(this, RadarDb.get(this), settings)
        Notifier.createChannels(this)
        runCatching { Notifier.scheduleDaily(this, settings.state.value.digestHour) }
        runCatching { com.kasbokar.radar.backup.AutoBackup.schedule(this, settings.state.value) }
        runCatching { com.kasbokar.radar.research.FollowWorker.schedule(this) }
    }
}
