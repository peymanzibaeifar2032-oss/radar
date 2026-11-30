package com.kasbokar.radar

import androidx.test.core.app.ApplicationProvider
import com.kasbokar.radar.backup.AutoBackup
import com.kasbokar.radar.backup.PassphraseStore
import com.kasbokar.radar.backup.SecretBox
import com.kasbokar.radar.core.BackupCodec
import com.kasbokar.radar.core.Time
import com.kasbokar.radar.data.*
import com.kasbokar.radar.widget.RadarWidget
import com.kasbokar.radar.widget.WidgetData
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Robolectric tests for 1.1.0 Android pieces (auto backup files, passphrase store, widget content). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class V11AndroidTest {
    private val app = ApplicationProvider.getApplicationContext<RadarApp>()

    /** Stand-in for the Android Keystore (not available on the JVM): XOR "encryption" just to prove the value is not stored in clear. */
    @OptIn(ExperimentalEncodingApi::class)
    private class FakeBox : SecretBox {
        override fun seal(plain: ByteArray) = Base64.encode(plain.map { (it.toInt() xor 0x5A).toByte() }.toByteArray())
        override fun open(sealed: String) = Base64.decode(sealed).map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    }

    @Test fun passphraseIsNeverStoredInClear() {
        val store = PassphraseStore(app, FakeBox())
        assertFalse(store.has())
        store.set("رمز-خیلی-امن-123")
        assertTrue(store.has())
        assertEquals("رمز-خیلی-امن-123", store.get())
        val raw = app.getSharedPreferences("radar_secure", 0).all.values.joinToString()
        assertFalse(raw.contains("رمز-خیلی-امن-123"))
        // Not part of the exportable settings / backups
        assertFalse(app.repo.settings.exportMap().values.any { it.contains("رمز-خیلی-امن") })
        store.clear(); assertFalse(store.has())
    }

    @Test fun autoBackupWritesEncryptedFilesAndKeepsLastN() = runBlocking {
        app.repo.dao.upsertTask(Task(title = "کار واقعی برای پشتیبان"))
        val pass = "abcdef12"
        repeat(4) { i ->
            val text = BackupCodec.encode(app.repo.snapshot(), pass)
            val name = AutoBackup.write(app, "", text, keep = 2)
            assertTrue(name.startsWith(AutoBackup.PREFIX))
            Thread.sleep(1100) // file names have one-second resolution
        }
        val files = AutoBackup.list(app, "")
        assertEquals(2, files.size)
        val text = AutoBackup.read(app, files.first())
        assertTrue(BackupCodec.isEncrypted(text))
        assertFalse(text.contains("کار واقعی برای پشتیبان"))
        val back = BackupCodec.decode(text, pass)
        assertTrue(back.tasks.any { it.title == "کار واقعی برای پشتیبان" })
    }

    @Test fun backupIncludesBudgetsAndOldBackupsStillLoad() = runBlocking {
        app.repo.saveBudget("دفتر", 8_000_000)
        val d = BackupCodec.decode(BackupCodec.encode(app.repo.snapshot()))
        assertEquals(8_000_000L, d.budgets.single { it.category == "دفتر" }.monthlyLimit)
        // a 1.0.0 backup has no "budgets" nor recur* fields
        val old = """{"format":"radar-backup","schema":1,"appVersion":"1.0.0","exportedAt":1,"tasks":[{"id":1,"title":"قدیمی","recurrence":"WEEKLY"}]}"""
        val o = BackupCodec.decode(old)
        assertTrue(o.budgets.isEmpty()); assertEquals(1, o.tasks.single().recurInterval)
    }

    @Test fun widgetShowsTopTasksButHidesThemWhenLocked() = runBlocking {
        val today = LocalDate.now(Time.zone)
        app.repo.dao.upsertTask(Task(title = "تماس فوری با بانک", priority = 3, dueDate = Time.startOfDay(today) + 3600_000L))
        val open = WidgetData.build(app.repo, today)
        assertTrue(open.lines.first().contains("تماس فوری با بانک"))
        app.repo.settings.update { it.copy(pinHash = "x", pinSalt = "y") }
        val locked = WidgetData.build(app.repo, today)
        assertFalse(locked.lines.joinToString().contains("تماس فوری با بانک"))
        app.repo.settings.update { it.copy(pinHash = "", pinSalt = "") }
        // RemoteViews build without crashing
        assertNotNull(RadarWidget.views(app, open))
    }

    @Test fun recurringCompletionCreatesOneNextInstanceOnly() = runBlocking {
        val today = LocalDate.now(Time.zone)
        val id = app.repo.saveTask(Task(title = "اجاره", recurrence = Recurrence.MONTHLY, dueDate = Time.startOfDay(today) + 3600_000L))
        val t = app.repo.dao.task(id)!!
        assertTrue(t.recurAnchor in 1..31) // anchor remembered on save
        app.repo.toggleTask(t)                          // done → next created
        app.repo.toggleTask(app.repo.dao.task(id)!!)    // undo
        app.repo.toggleTask(app.repo.dao.task(id)!!)    // done again → no duplicate
        assertEquals(1, app.repo.dao.allTasks().count { it.title == "اجاره" && it.status == TaskStatus.TODO })
    }
}
