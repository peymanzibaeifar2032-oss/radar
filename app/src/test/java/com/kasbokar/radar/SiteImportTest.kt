package com.kasbokar.radar

import androidx.test.core.app.ApplicationProvider
import com.kasbokar.radar.core.SiteImport
import com.kasbokar.radar.core.Time
import com.kasbokar.radar.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

/** v1.2 site-file import: parser, dedupe, undo. Synthetic data only. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SiteImportTest {
    private val app = ApplicationProvider.getApplicationContext<RadarApp>()
    private val sample = javaClass.classLoader!!.getResource("radar-finance-sample.json")!!.readText()

    @Before fun zone() { Time.zone = ZoneId.of("Asia/Tehran") }

    private fun file(entries: String, format: String = "radar-finance-export", version: Int = 1) =
        """{"format":"$format","version":$version,"generatedAt":"2026-11-29T00:00:00Z","entries":[$entries]}"""

    @Test fun parsesSampleFile() {
        val p = SiteImport.parse(sample)
        assertEquals(6, p.entries.size); assertEquals(0, p.skippedInvalid)
        val plan = SiteImport.plan(p, emptySet())
        assertEquals(6_300_000L, plan.incomeTotal); assertEquals(9_850_000L, plan.expenseTotal)
        assertEquals(LocalDate.of(2026, 10, 23), plan.firstDate); assertEquals(LocalDate.of(2026, 11, 28), plan.lastDate)
    }

    @Test fun rejectsWrongMarkerVersionOrJunk() {
        for (bad in listOf(file("", format = "pocket-backup"), file("", version = 2), "not json", "[]", """{"format":"radar-finance-export","version":1}""")) {
            assertThrows(SiteImport.ImportException::class.java) { SiteImport.parse(bad) }
        }
    }

    @Test fun skipsInvalidRowsAndIgnoresExtraFields() {
        val p = SiteImport.parse(file("""
            {"id":"kbk:pay:a","date":"2026-11-01","amountToman":100,"type":"income","category":"واریز تاتو","customerName":"نام آزمایشی","phone":"09000000000","note":"x"},
            {"id":"kbk:pay:a","date":"2026-11-01","amountToman":100,"type":"income","category":"تکراری در فایل"},
            {"id":"bad id with spaces","date":"2026-11-01","amountToman":100,"type":"income"},
            {"id":"kbk:pay:b","date":"2026-02-30","amountToman":100,"type":"income"},
            {"id":"kbk:pay:c","date":"2026-11-01","amountToman":-5,"type":"income"},
            {"id":"kbk:pay:d","date":"2026-11-01","amountToman":"100","type":"income"},
            {"id":"kbk:pay:e","date":"2026-11-01","amountToman":100,"type":"transfer"},
            {"id":"kbk:exp:f","date":"2026-11-01","amountToman":50,"type":"expense","category":"تماس 0912"}
        """))
        assertEquals(listOf("kbk:pay:a", "kbk:exp:f"), p.entries.map { it.sourceId })
        assertEquals(6, p.skippedInvalid)
        assertEquals("هزینهٔ سایت", p.entries[1].category) // category with digits is replaced by a generic label
        val rec = SiteImport.toRecord(p.entries[0], "site-1", now = 5L)
        assertEquals("", rec.note)
        assertFalse(rec.toString().contains("نام آزمایشی") || rec.toString().contains("09000000000"))
        assertEquals(LocalDate.of(2026, 11, 1), Time.date(rec.date))
        assertEquals(FinKind.INCOME, rec.kind); assertEquals("kbk:pay:a", rec.sourceId); assertEquals("site-1", rec.importBatch)
    }

    @Test fun importDedupesAndUndoRemovesOnlyLastBatch() = runBlocking {
        val repo = app.repo
        val dao = repo.dao
        dao.clearFinance()
        dao.upsertFinance(FinanceRecord(kind = FinKind.EXPENSE, title = "ثبت دستی در اپ", amount = 123))
        val parsed = SiteImport.parse(sample)
        assertEquals(6, repo.planSiteImport(parsed).fresh.size)
        assertEquals(6, repo.importSite(parsed, now = 1_000L))
        // Same file again: nothing new
        assertEquals(0, repo.planSiteImport(parsed).fresh.size)
        assertEquals(6, repo.planSiteImport(parsed).duplicates)
        assertEquals(0, repo.importSite(parsed, now = 2_000L))
        assertEquals(7, dao.allFinance().size)
        // A newer file with 1 new + 2 old rows only adds the new one, as its own batch
        val newer = SiteImport.parse(file("""
            {"id":"kbk:pay:sample-p1","date":"2026-11-02","amountToman":1000000,"type":"income","category":"بیعانه تاتو"},
            {"id":"kbk:pay:sample-p4","date":"2026-11-28","amountToman":2000000,"type":"income","category":"واریز تاتو"},
            {"id":"kbk:pay:sample-p5","date":"2026-11-29","amountToman":700000,"type":"income","category":"واریز تاتو"}
        """))
        assertEquals(1, repo.importSite(newer, now = 3_000L))
        assertEquals(8, dao.allFinance().size)
        assertEquals("site-3000", dao.lastImportBatch())
        // Undo removes only the last batch; manual entry and the first import stay
        assertEquals(1, repo.undoLastSiteImport())
        assertEquals(7, dao.allFinance().size)
        assertEquals("site-1000", dao.lastImportBatch())
        assertEquals(6, repo.undoLastSiteImport())
        assertEquals(listOf("ثبت دستی در اپ"), dao.allFinance().map { it.title })
        assertEquals(0, repo.undoLastSiteImport())
    }

    @Test fun importedRowsSurviveBackupRoundTrip() = runBlocking {
        val repo = app.repo
        repo.dao.clearFinance()
        repo.importSite(SiteImport.parse(sample), now = 9_000L)
        val snap = repo.snapshot()
        val text = com.kasbokar.radar.core.BackupCodec.encode(snap)
        val back = com.kasbokar.radar.core.BackupCodec.decode(text, null)
        assertEquals(6, back.finance.count { it.sourceId.startsWith("kbk:") })
        repo.restore(back)
        assertEquals(0, repo.planSiteImport(SiteImport.parse(sample)).fresh.size)
    }
}
