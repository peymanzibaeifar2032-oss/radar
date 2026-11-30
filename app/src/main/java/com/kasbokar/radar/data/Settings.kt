package com.kasbokar.radar.data

import android.content.Context
import com.kasbokar.radar.core.RadarJson
import com.kasbokar.radar.core.ScoreWeights
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString

data class AppSettings(
    val name: String = "",
    val theme: String = "DARK",           // DARK, LIGHT, SYSTEM
    val currency: String = "تومان",
    val weights: ScoreWeights = ScoreWeights(),
    val notifyTasks: Boolean = true,
    val notifyOverdue: Boolean = true,
    val notifyFinance: Boolean = true,
    val notifyFollowUp: Boolean = true,
    val notifyProjects: Boolean = false,
    val digestHour: Int = 9,
    val pinHash: String = "",
    val pinSalt: String = "",
    val biometric: Boolean = false,
    val onboarded: Boolean = false,
    val demoLoaded: Boolean = false,
    val lastBackupAt: Long = 0,
    // v1.1 automatic encrypted backup
    val autoBackup: Boolean = false,
    val autoBackupDays: Int = 3,
    val autoBackupKeep: Int = 5,
    /** "" = app folder on the phone storage; otherwise a SAF tree URI the user picked. */
    val autoBackupTree: String = "",
    val autoBackupLastAt: Long = 0,
    val autoBackupLastError: String = "",
    // v1.1 update check (the ONLY network use; can be turned off)
    val updateCheck: Boolean = true,
    val updateLastCheckAt: Long = 0,
    // v1.3 RADAR Research (network only when the user starts a research; can be turned off entirely)
    val researchEnabled: Boolean = true,
    val researchServer: String = "https://kasbokarapp.com",
    val researchSendDescription: Boolean = true,
    val researchSendGoal: Boolean = true,
    val researchSendTasks: Boolean = true,
    val researchSendBlocker: Boolean = false,
) { val lockEnabled get() = pinHash.isNotEmpty() }

class SettingsStore(ctx: Context) {
    private val sp = ctx.getSharedPreferences("radar_settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<AppSettings> = _state

    private fun read() = AppSettings(
        name = sp.getString("name", "") ?: "",
        theme = sp.getString("theme", "DARK") ?: "DARK",
        currency = sp.getString("currency", "تومان") ?: "تومان",
        weights = runCatching { RadarJson.decodeFromString<ScoreWeights>(sp.getString("weights", "") ?: "") }.getOrDefault(ScoreWeights()),
        notifyTasks = sp.getBoolean("notifyTasks", true),
        notifyOverdue = sp.getBoolean("notifyOverdue", true),
        notifyFinance = sp.getBoolean("notifyFinance", true),
        notifyFollowUp = sp.getBoolean("notifyFollowUp", true),
        notifyProjects = sp.getBoolean("notifyProjects", false),
        digestHour = sp.getInt("digestHour", 9),
        pinHash = sp.getString("pinHash", "") ?: "",
        pinSalt = sp.getString("pinSalt", "") ?: "",
        biometric = sp.getBoolean("biometric", false),
        onboarded = sp.getBoolean("onboarded", false),
        demoLoaded = sp.getBoolean("demoLoaded", false),
        lastBackupAt = sp.getLong("lastBackupAt", 0),
        autoBackup = sp.getBoolean("autoBackup", false),
        autoBackupDays = sp.getInt("autoBackupDays", 3),
        autoBackupKeep = sp.getInt("autoBackupKeep", 5),
        autoBackupTree = sp.getString("autoBackupTree", "") ?: "",
        autoBackupLastAt = sp.getLong("autoBackupLastAt", 0),
        autoBackupLastError = sp.getString("autoBackupLastError", "") ?: "",
        updateCheck = sp.getBoolean("updateCheck", true),
        updateLastCheckAt = sp.getLong("updateLastCheckAt", 0),
        researchEnabled = sp.getBoolean("researchEnabled", true),
        researchServer = sp.getString("researchServer", "https://kasbokarapp.com") ?: "https://kasbokarapp.com",
        researchSendDescription = sp.getBoolean("researchSendDescription", true),
        researchSendGoal = sp.getBoolean("researchSendGoal", true),
        researchSendTasks = sp.getBoolean("researchSendTasks", true),
        researchSendBlocker = sp.getBoolean("researchSendBlocker", false),
    )

    @Synchronized
    fun update(f: (AppSettings) -> AppSettings) {
        val n = f(_state.value)
        sp.edit()
            .putString("name", n.name).putString("theme", n.theme).putString("currency", n.currency)
            .putString("weights", RadarJson.encodeToString(n.weights))
            .putBoolean("notifyTasks", n.notifyTasks).putBoolean("notifyOverdue", n.notifyOverdue)
            .putBoolean("notifyFinance", n.notifyFinance).putBoolean("notifyFollowUp", n.notifyFollowUp)
            .putBoolean("notifyProjects", n.notifyProjects).putInt("digestHour", n.digestHour)
            .putString("pinHash", n.pinHash).putString("pinSalt", n.pinSalt).putBoolean("biometric", n.biometric)
            .putBoolean("onboarded", n.onboarded).putBoolean("demoLoaded", n.demoLoaded).putLong("lastBackupAt", n.lastBackupAt)
            .putBoolean("autoBackup", n.autoBackup).putInt("autoBackupDays", n.autoBackupDays).putInt("autoBackupKeep", n.autoBackupKeep)
            .putString("autoBackupTree", n.autoBackupTree).putLong("autoBackupLastAt", n.autoBackupLastAt).putString("autoBackupLastError", n.autoBackupLastError)
            .putBoolean("updateCheck", n.updateCheck).putLong("updateLastCheckAt", n.updateLastCheckAt)
            .putBoolean("researchEnabled", n.researchEnabled).putString("researchServer", n.researchServer)
            .putBoolean("researchSendDescription", n.researchSendDescription).putBoolean("researchSendGoal", n.researchSendGoal)
            .putBoolean("researchSendTasks", n.researchSendTasks).putBoolean("researchSendBlocker", n.researchSendBlocker)
            .apply()
        _state.value = n
    }

    /** Portable settings for backups (security values like the PIN are deliberately excluded). */
    fun exportMap(): Map<String, String> = _state.value.let {
        mapOf("name" to it.name, "theme" to it.theme, "currency" to it.currency, "weights" to RadarJson.encodeToString(it.weights), "digestHour" to it.digestHour.toString())
    }

    fun importMap(m: Map<String, String>) = update { s ->
        s.copy(
            name = m["name"] ?: s.name, theme = m["theme"] ?: s.theme, currency = m["currency"] ?: s.currency,
            weights = m["weights"]?.let { runCatching { RadarJson.decodeFromString<ScoreWeights>(it) }.getOrNull() } ?: s.weights,
            digestHour = m["digestHour"]?.toIntOrNull() ?: s.digestHour,
        )
    }
}
