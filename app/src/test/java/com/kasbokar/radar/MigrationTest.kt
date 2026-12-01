package com.kasbokar.radar

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kasbokar.radar.data.*
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Builds a REAL 1.0.0 database (exact SQL from the exported schema 1.json, same identity hash Room 1.0.0 wrote),
 * fills it with data, then opens it with the 1.1.0 Room database (version 2 + MIGRATION_1_2) and checks every row survived.
 * Room also validates the migrated schema against the 2.json schema on open and would throw if anything differed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MigrationTest {
    private val ctx = ApplicationProvider.getApplicationContext<android.app.Application>()

    private fun schema(v: Int): JsonObject {
        val f = listOf(File("schemas/com.kasbokar.radar.data.RadarDb/$v.json"), File("app/schemas/com.kasbokar.radar.data.RadarDb/$v.json")).first { it.exists() }
        return Json.parseToJsonElement(f.readText()).jsonObject["database"]!!.jsonObject
    }

    private fun createV1(name: String): File {
        val file = ctx.getDatabasePath(name).apply { parentFile?.mkdirs(); delete() }
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        val s1 = schema(1)
        for (e in s1["entities"]!!.jsonArray) {
            val o = e.jsonObject; val t = o["tableName"]!!.jsonPrimitive.content
            db.execSQL(o["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t))
            o["indices"]?.jsonArray?.forEach { i -> db.execSQL(i.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t)) }
        }
        s1["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
        db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '${s1["identityHash"]!!.jsonPrimitive.content}')")
        // v1.0.0 user data
        db.insert("radar_projects", null, ContentValues().apply {
            put("id", 1); put("name", "پروژهٔ واقعی"); put("description", ""); put("goal", ""); put("category", ""); put("color", 0); put("icon", "rocket")
            put("priority", 2); put("status", "ACTIVE"); put("stagesJson", "[]"); put("cost", 0); put("expectedIncome", 0); put("links", ""); put("notes", "")
            put("blocker", ""); put("nextAction", ""); put("createdAt", 1000L); put("lastActivityAt", 1000L); put("isDemo", 0)
        })
        db.insert("radar_tasks", null, ContentValues().apply {
            put("id", 7); put("title", "پرداخت اجاره"); put("description", "d"); put("priority", 3); put("important", 1); put("projectId", 1); put("dueDate", 1_800_000_000_000L)
            put("estimateMinutes", 30); put("status", "TODO"); put("category", ""); put("recurrence", "MONTHLY"); put("notes", ""); put("checklistJson", "[]"); put("tags", "")
            put("archived", 0); put("postponeCount", 2); put("createdAt", 1000L); put("isDemo", 0)
        })
        db.insert("radar_finance", null, ContentValues().apply {
            put("id", 3); put("kind", "EXPENSE"); put("title", "اجاره"); put("amount", 7_000_000L); put("category", "دفتر"); put("date", 1_790_000_000_000L)
            put("note", ""); put("settled", 1); put("createdAt", 1000L); put("isDemo", 0)
        })
        db.version = 1
        db.close()
        return file
    }

    @Test fun migrate1to2KeepsAllData() = runBlocking {
        createV1("mig-test.db")
        val db = Room.databaseBuilder(ctx, RadarDb::class.java, "mig-test.db").addMigrations(*RadarDb.MIGRATIONS).allowMainThreadQueries().build()
        val dao = db.dao()
        val tasks = dao.allTasks()
        assertEquals(1, tasks.size)
        val t = tasks.first()
        assertEquals("پرداخت اجاره", t.title); assertEquals(3, t.priority); assertEquals(1L, t.projectId); assertEquals(2, t.postponeCount)
        assertEquals(Recurrence.MONTHLY, t.recurrence)
        // new columns got their defaults
        assertEquals(1, t.recurInterval); assertEquals("", t.recurDays); assertEquals(0, t.recurAnchor)
        assertEquals("پروژهٔ واقعی", dao.allProjects().single().name)
        assertEquals(7_000_000L, dao.allFinance().single().amount)
        // new table works
        assertTrue(dao.allBudgets().isEmpty())
        dao.upsertBudget(Budget(category = "دفتر", monthlyLimit = 8_000_000))
        assertEquals(1, dao.allBudgets().size)
        // new columns are writable
        dao.upsertTask(t.copy(recurInterval = 2, recurDays = "6,1"))
        assertEquals("6,1", dao.task(7)!!.recurDays)
        val ver = db.openHelper.readableDatabase.version
        assertEquals(7, ver) // 1 -> … -> 7 chained
        assertEquals("", dao.allFinance().single().sourceId)
        db.close()
    }

    @Test fun migrationSqlMatchesExportedSchema2() {
        val s2 = schema(2)
        val budgets = s2["entities"]!!.jsonArray.map { it.jsonObject }.first { it["tableName"]!!.jsonPrimitive.content == "radar_budgets" }
        val expected = budgets["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", "radar_budgets")
        val src = listOf(File("src/main/java/com/kasbokar/radar/data/Db.kt"), File("app/src/main/java/com/kasbokar/radar/data/Db.kt")).first { it.exists() }.readText()
        assertTrue("migration CREATE TABLE must equal Room's", src.contains(expected))
        assertFalse("never destructive", src.contains("fallbackToDestructiveMigration"))
    }

    /** Builds a REAL 1.1.0 (schema 2) database with user data, then opens it with 1.2.0 (version 3 + MIGRATION_2_3). */
    private fun createV2(name: String): File {
        val file = ctx.getDatabasePath(name).apply { parentFile?.mkdirs(); delete() }
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        val s2 = schema(2)
        for (e in s2["entities"]!!.jsonArray) {
            val o = e.jsonObject; val t = o["tableName"]!!.jsonPrimitive.content
            db.execSQL(o["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t))
            o["indices"]?.jsonArray?.forEach { i -> db.execSQL(i.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t)) }
        }
        s2["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
        db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '${s2["identityHash"]!!.jsonPrimitive.content}')")
        for ((id, kind, amount) in listOf(Triple(1, "INCOME", 9_000_000L), Triple(2, "EXPENSE", 1_500_000L), Triple(3, "DEBT", 3_200_000L))) {
            db.insert("radar_finance", null, ContentValues().apply {
                put("id", id); put("kind", kind); put("title", "رکورد $id"); put("amount", amount); put("category", "دسته"); put("date", 1_790_000_000_000L + id)
                put("note", "یادداشت"); put("settled", if (kind == "DEBT") 0 else 1); put("createdAt", 1000L); put("isDemo", 0)
            })
        }
        db.insert("radar_budgets", null, ContentValues().apply { put("id", 1); put("category", "دسته"); put("monthlyLimit", 5_000_000L); put("createdAt", 1L); put("isDemo", 0) })
        db.version = 2
        db.close()
        return file
    }

    @Test fun migrate2to3KeepsAllFinanceAndAddsSourceColumns() = runBlocking {
        createV2("mig-test-v2.db")
        val db = Room.databaseBuilder(ctx, RadarDb::class.java, "mig-test-v2.db").addMigrations(*RadarDb.MIGRATIONS).allowMainThreadQueries().build()
        val dao = db.dao()
        val fin = dao.allFinance().sortedBy { it.id }
        assertEquals(listOf(1L, 2L, 3L), fin.map { it.id })
        assertEquals(listOf(9_000_000L, 1_500_000L, 3_200_000L), fin.map { it.amount })
        assertEquals("یادداشت", fin[0].note); assertFalse(fin[2].settled)
        assertTrue(fin.all { it.sourceId == "" && it.importBatch == "" })
        assertEquals(1, dao.allBudgets().size)
        assertNull(dao.lastImportBatch())
        assertEquals(7, db.openHelper.readableDatabase.version)
        db.close()
    }

    @Test fun migrationSqlMatchesExportedSchema3() {
        val s3 = schema(3)
        val fin = s3["entities"]!!.jsonArray.map { it.jsonObject }.first { it["tableName"]!!.jsonPrimitive.content == "radar_finance" }
        val cols = fin["fields"]!!.jsonArray.map { it.jsonObject["columnName"]!!.jsonPrimitive.content }
        assertTrue(cols.containsAll(listOf("sourceId", "importBatch")))
        val idx = fin["indices"]!!.jsonArray.map { it.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", "radar_finance") }
        val src = listOf(File("src/main/java/com/kasbokar/radar/data/Db.kt"), File("app/src/main/java/com/kasbokar/radar/data/Db.kt")).first { it.exists() }.readText()
        assertTrue("index SQL must equal Room's", idx.any { it.contains("sourceId") && src.contains(it) })
        assertFalse("never destructive", src.contains("fallbackToDestructiveMigration"))
        assertFalse("no DROP in migrations", src.contains("DROP TABLE") || src.contains("DROP COLUMN"))
    }

    /** Builds a REAL 1.2.0 (schema 3) database with user data, then opens it with 1.3.0 (version 4 + MIGRATION_3_4). */
    private fun createV3(name: String): File {
        val file = ctx.getDatabasePath(name).apply { parentFile?.mkdirs(); delete() }
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        val s3 = schema(3)
        for (e in s3["entities"]!!.jsonArray) {
            val o = e.jsonObject; val t = o["tableName"]!!.jsonPrimitive.content
            db.execSQL(o["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t))
            o["indices"]?.jsonArray?.forEach { i -> db.execSQL(i.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t)) }
        }
        s3["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
        db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '${s3["identityHash"]!!.jsonPrimitive.content}')")
        db.insert("radar_projects", null, ContentValues().apply {
            put("id", 5); put("name", "پروژهٔ ۱.۲"); put("description", "توضیح"); put("goal", "هدف"); put("category", ""); put("color", 1); put("icon", "rocket")
            put("priority", 2); put("status", "ACTIVE"); put("stagesJson", "[]"); put("cost", 0); put("expectedIncome", 0); put("links", ""); put("notes", "")
            put("blocker", ""); put("nextAction", "قدم"); put("createdAt", 1000L); put("lastActivityAt", 1000L); put("isDemo", 0)
        })
        db.insert("radar_tasks", null, ContentValues().apply {
            put("id", 9); put("title", "کار قدیمی"); put("description", ""); put("priority", 1); put("important", 0); put("projectId", 5)
            put("estimateMinutes", 0); put("status", "TODO"); put("category", ""); put("recurrence", "NONE"); put("notes", ""); put("checklistJson", "[]"); put("tags", "")
            put("archived", 0); put("postponeCount", 0); put("createdAt", 1000L); put("isDemo", 0); put("recurInterval", 1); put("recurDays", ""); put("recurAnchor", 0)
        })
        db.insert("radar_finance", null, ContentValues().apply {
            put("id", 4); put("kind", "INCOME"); put("title", "درآمد"); put("amount", 12_000_000L); put("category", "سایت"); put("date", 1_790_000_000_000L)
            put("note", ""); put("settled", 1); put("createdAt", 1000L); put("isDemo", 0); put("sourceId", "site:1"); put("importBatch", "b1")
        })
        db.version = 3
        db.close()
        return file
    }

    @Test fun migrate3to4KeepsAllDataAndAddsResearchTables() = runBlocking {
        createV3("mig-test-v3.db")
        val db = Room.databaseBuilder(ctx, RadarDb::class.java, "mig-test-v3.db").addMigrations(*RadarDb.MIGRATIONS).allowMainThreadQueries().build()
        val dao = db.dao()
        assertEquals("پروژهٔ ۱.۲", dao.allProjects().single().name)
        assertEquals("کار قدیمی", dao.allTasks().single().title)
        val f = dao.allFinance().single(); assertEquals(12_000_000L, f.amount); assertEquals("site:1", f.sourceId); assertEquals("b1", f.importBatch)
        assertEquals(7, db.openHelper.readableDatabase.version)
        assertTrue(dao.allResearch().isEmpty() && dao.allResearchSources().isEmpty() && dao.allResearchFindings().isEmpty())
        val rid = dao.insertResearch(ResearchRun(projectId = 5, type = "initial"))
        dao.insertSources(listOf(
            ResearchSource(researchId = rid, projectId = 5, url = "https://example.com/a", title = "A"),
            ResearchSource(researchId = rid, projectId = 5, url = "https://example.com/a", title = "duplicate"),
        ))
        assertEquals("unique (researchId,url) dedupes", 1, dao.sourcesFor(rid).size)
        dao.insertFindings(listOf(ResearchFinding(researchId = rid, projectId = 5, title = "یافته")))
        assertEquals(1, dao.findingsFor(rid).size)
        db.close()
        // reopen: data persists across "restart"
        val db2 = Room.databaseBuilder(ctx, RadarDb::class.java, "mig-test-v3.db").addMigrations(*RadarDb.MIGRATIONS).allowMainThreadQueries().build()
        assertEquals(1, db2.dao().allResearch().size); assertEquals(1, db2.dao().allTasks().size)
        db2.close()
    }

    @Test fun migrationSqlMatchesExportedSchema4() {
        val s4 = schema(4)
        val src = listOf(File("src/main/java/com/kasbokar/radar/data/Db.kt"), File("app/src/main/java/com/kasbokar/radar/data/Db.kt")).first { it.exists() }.readText()
        for (t in listOf("radar_research", "radar_research_sources", "radar_research_findings")) {
            val e = s4["entities"]!!.jsonArray.map { it.jsonObject }.first { it["tableName"]!!.jsonPrimitive.content == t }
            assertTrue("CREATE TABLE $t must equal Room's", src.contains(e["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t)))
            e["indices"]?.jsonArray?.forEach { i -> assertTrue("index on $t", src.contains(i.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t))) }
        }
        // the 3 -> 4 migration only creates; it never touches existing tables
        val m = src.substringAfter("MIGRATION_3_4").substringBefore("MIGRATION_4_5")
        assertFalse(m.contains("ALTER TABLE") || m.contains("DROP") || m.contains("DELETE") || m.contains("UPDATE "))
        assertFalse("never destructive", src.contains("fallbackToDestructiveMigration"))
    }

    /** Builds a REAL 1.5.0 (schema 4) database with one research, then opens it with 1.5.1 (version 5 + MIGRATION_4_5). */
    private fun createV4(name: String): File {
        val file = ctx.getDatabasePath(name).apply { parentFile?.mkdirs(); delete() }
        val db = SQLiteDatabase.openOrCreateDatabase(file, null)
        val s4 = schema(4)
        for (e in s4["entities"]!!.jsonArray) {
            val o = e.jsonObject; val t = o["tableName"]!!.jsonPrimitive.content
            db.execSQL(o["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t))
            o["indices"]?.jsonArray?.forEach { i -> db.execSQL(i.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", t)) }
        }
        s4["setupQueries"]!!.jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
        db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '${s4["identityHash"]!!.jsonPrimitive.content}')")
        db.execSQL("INSERT INTO radar_research (id, type, question, focus, status, queriesJson, summary, pathJson, contradictionsJson, warningsJson, error, sentJson, fingerprint, sourceCount, createdAt, finishedAt) VALUES (11, 'quick', 'موضوع قدیمی', '', 'DONE', '[]', 'خلاصه', '[]', '[]', '[]', '', '', 'fp', 2, 1000, 2000)")
        db.version = 4
        db.close()
        return file
    }

    @Test fun migrate4to5KeepsResearchAndAddsQa() = runBlocking {
        createV4("mig-test-v4.db")
        val db = Room.databaseBuilder(ctx, RadarDb::class.java, "mig-test-v4.db").addMigrations(*RadarDb.MIGRATIONS).allowMainThreadQueries().build()
        val dao = db.dao()
        val r = dao.allResearch().single()
        assertEquals(11L, r.id)
        assertEquals("موضوع قدیمی", r.question)
        assertEquals("خلاصه", r.summary)
        assertEquals("", r.directAnswer)
        assertEquals("", r.confidence)
        assertEquals("[]", r.followUpsJson)
        assertEquals(7, db.openHelper.readableDatabase.version)
        assertTrue(dao.allQa().isEmpty())
        dao.insertQa(ResearchQa(researchId = 11, question = "چرا؟", answer = "چون منابع همین گزارش می‌گویند.", createdAt = 3000))
        assertEquals(1, dao.allQa().size)
        db.close()
    }

    @Test fun migrationSqlMatchesExportedSchema5() {
        val s5 = schema(5)
        val src = listOf(File("src/main/java/com/kasbokar/radar/data/Db.kt"), File("app/src/main/java/com/kasbokar/radar/data/Db.kt")).first { it.exists() }.readText()
        val qa = s5["entities"]!!.jsonArray.map { it.jsonObject }.first { it["tableName"]!!.jsonPrimitive.content == "radar_research_qa" }
        assertTrue("CREATE TABLE radar_research_qa must equal Room's", src.contains(qa["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", "radar_research_qa")))
        qa["indices"]?.jsonArray?.forEach { i -> assertTrue("index on qa", src.contains(i.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", "radar_research_qa"))) }
        val m = src.substringAfter("MIGRATION_4_5").substringBefore("MIGRATION_5_6")
        assertFalse(m.contains("DROP") || m.contains("DELETE") || m.contains("UPDATE "))
        assertTrue(m.contains("ALTER TABLE `radar_research` ADD COLUMN"))
        assertFalse("never destructive", src.contains("fallbackToDestructiveMigration"))
    }

    @Test fun migrate5to6KeepsFollowDefault() = runBlocking {
        createV4("mig-test-v5via4.db")
        val db = Room.databaseBuilder(ctx, RadarDb::class.java, "mig-test-v5via4.db").addMigrations(*RadarDb.MIGRATIONS).allowMainThreadQueries().build()
        val r = db.dao().allResearch().single()
        assertEquals(false, r.followed)
        assertEquals(7, db.openHelper.readableDatabase.version)
        db.dao().updateResearch(r.copy(followed = true))
        assertEquals(true, db.dao().followedRuns().single().followed)
        db.close()
    }

    @Test fun migrationSqlMatchesExportedSchema6() {
        val src = listOf(File("src/main/java/com/kasbokar/radar/data/Db.kt"), File("app/src/main/java/com/kasbokar/radar/data/Db.kt")).first { it.exists() }.readText()
        val m = src.substringAfter("MIGRATION_5_6").substringBefore("MIGRATION_6_7")
        assertTrue(m.contains("ALTER TABLE `radar_research` ADD COLUMN `followed`"))
        assertFalse(m.contains("DROP") || m.contains("DELETE") || m.contains("UPDATE "))
        assertFalse("never destructive", src.contains("fallbackToDestructiveMigration"))
    }

    @Test fun migrate6to7AddsSyncId() = runBlocking {
        createV4("mig-test-v6via4.db")
        val db = Room.databaseBuilder(ctx, RadarDb::class.java, "mig-test-v6via4.db").addMigrations(*RadarDb.MIGRATIONS).allowMainThreadQueries().build()
        val r = db.dao().allResearch().single()
        assertEquals("", r.syncId)
        assertEquals(0L, r.syncUpdatedAt)
        assertEquals(7, db.openHelper.readableDatabase.version)
        db.close()
    }

    @Test fun migrationSqlMatchesExportedSchema7() {
        val src = listOf(File("src/main/java/com/kasbokar/radar/data/Db.kt"), File("app/src/main/java/com/kasbokar/radar/data/Db.kt")).first { it.exists() }.readText()
        val m = src.substringAfter("MIGRATION_6_7").substringBefore("MIGRATIONS")
        assertTrue(m.contains("ALTER TABLE `radar_research` ADD COLUMN `syncId`"))
        assertFalse(m.contains("DROP") || m.contains("DELETE") || m.contains("UPDATE "))
        assertFalse("never destructive", src.contains("fallbackToDestructiveMigration"))
    }
}
