package com.kasbokar.radar.data

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Dao
interface RadarDao {
    // Projects
    @Query("SELECT * FROM radar_projects ORDER BY lastActivityAt DESC") fun projects(): Flow<List<Project>>
    @Query("SELECT * FROM radar_projects") suspend fun allProjects(): List<Project>
    @Query("SELECT * FROM radar_projects WHERE id = :id") suspend fun project(id: Long): Project?
    @Upsert suspend fun upsertProject(p: Project): Long
    @Delete suspend fun deleteProject(p: Project)
    @Query("UPDATE radar_projects SET lastActivityAt = :at WHERE id = :id") suspend fun touchProject(id: Long, at: Long)

    // Tasks
    @Query("SELECT * FROM radar_tasks ORDER BY CASE WHEN dueDate IS NULL THEN 1 ELSE 0 END, dueDate, priority DESC") fun tasks(): Flow<List<Task>>
    @Query("SELECT * FROM radar_tasks") suspend fun allTasks(): List<Task>
    @Query("SELECT * FROM radar_tasks WHERE id = :id") suspend fun task(id: Long): Task?
    @Upsert suspend fun upsertTask(t: Task): Long
    @Delete suspend fun deleteTask(t: Task)
    @Query("UPDATE radar_tasks SET projectId = NULL WHERE projectId = :pid") suspend fun detachTasks(pid: Long)

    // Opportunities
    @Query("SELECT * FROM radar_opportunities ORDER BY updatedAt DESC") fun opportunities(): Flow<List<Opportunity>>
    @Query("SELECT * FROM radar_opportunities") suspend fun allOpportunities(): List<Opportunity>
    @Upsert suspend fun upsertOpportunity(o: Opportunity): Long
    @Delete suspend fun deleteOpportunity(o: Opportunity)

    // Memory
    @Query("SELECT * FROM radar_memory ORDER BY updatedAt DESC") fun memory(): Flow<List<MemoryItem>>
    @Query("SELECT * FROM radar_memory") suspend fun allMemory(): List<MemoryItem>
    @Upsert suspend fun upsertMemory(m: MemoryItem): Long
    @Delete suspend fun deleteMemory(m: MemoryItem)

    // Finance
    @Query("SELECT * FROM radar_finance ORDER BY date DESC") fun finance(): Flow<List<FinanceRecord>>
    @Query("SELECT * FROM radar_finance") suspend fun allFinance(): List<FinanceRecord>
    @Upsert suspend fun upsertFinance(f: FinanceRecord): Long
    @Delete suspend fun deleteFinance(f: FinanceRecord)
    // Site import (v3)
    @Query("SELECT sourceId FROM radar_finance WHERE sourceId != ''") suspend fun financeSourceIds(): List<String>
    @Query("SELECT importBatch FROM radar_finance WHERE importBatch != '' ORDER BY createdAt DESC, id DESC LIMIT 1") suspend fun lastImportBatch(): String?
    @Query("SELECT importBatch FROM radar_finance WHERE importBatch != '' ORDER BY createdAt DESC, id DESC LIMIT 1") fun lastImportBatchFlow(): Flow<String?>
    @Query("SELECT COUNT(*) FROM radar_finance WHERE importBatch = :batch") suspend fun countBatch(batch: String): Int
    @Query("DELETE FROM radar_finance WHERE importBatch = :batch AND importBatch != ''") suspend fun deleteBatch(batch: String): Int
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertNewFinance(l: List<FinanceRecord>)

    // Goals
    @Query("SELECT * FROM radar_goals ORDER BY archived, createdAt DESC") fun goals(): Flow<List<Goal>>
    @Query("SELECT * FROM radar_goals") suspend fun allGoals(): List<Goal>
    @Upsert suspend fun upsertGoal(g: Goal): Long
    @Delete suspend fun deleteGoal(g: Goal)

    // Decisions
    @Query("SELECT * FROM radar_decisions ORDER BY createdAt DESC") fun decisions(): Flow<List<Decision>>
    @Query("SELECT * FROM radar_decisions") suspend fun allDecisions(): List<Decision>
    @Upsert suspend fun upsertDecision(d: Decision): Long
    @Delete suspend fun deleteDecision(d: Decision)

    // Activity
    @Query("SELECT * FROM radar_activity ORDER BY at DESC LIMIT 400") fun activity(): Flow<List<Activity>>
    @Query("SELECT * FROM radar_activity") suspend fun allActivity(): List<Activity>
    @Insert suspend fun log(a: Activity)

    // Budgets (v2)
    @Query("SELECT * FROM radar_budgets ORDER BY category") fun budgets(): Flow<List<Budget>>
    @Query("SELECT * FROM radar_budgets") suspend fun allBudgets(): List<Budget>
    @Upsert suspend fun upsertBudget(b: Budget): Long
    @Delete suspend fun deleteBudget(b: Budget)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertBudgets(l: List<Budget>)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertBudgetsIfMissing(l: List<Budget>)
    @Query("DELETE FROM radar_budgets") suspend fun clearBudgets()
    @Query("DELETE FROM radar_budgets WHERE isDemo = 1") suspend fun clearDemoBudgets()

    // Research (v4)
    @Query("SELECT * FROM radar_research ORDER BY createdAt DESC") fun researchRuns(): Flow<List<ResearchRun>>
    @Query("SELECT * FROM radar_research") suspend fun allResearch(): List<ResearchRun>
    @Query("SELECT * FROM radar_research WHERE followed = 1") suspend fun followedRuns(): List<ResearchRun>
    @Query("SELECT * FROM radar_research WHERE syncId = :syncId LIMIT 1") suspend fun runBySyncId(syncId: String): ResearchRun?
    @Query("SELECT * FROM radar_research WHERE id = :id") suspend fun research(id: Long): ResearchRun?
    @Query("SELECT * FROM radar_research WHERE projectId = :pid ORDER BY createdAt DESC") suspend fun researchForProject(pid: Long): List<ResearchRun>
    @Insert suspend fun insertResearch(r: ResearchRun): Long
    @Update suspend fun updateResearch(r: ResearchRun)
    @Query("DELETE FROM radar_research WHERE id = :id") suspend fun deleteResearchRow(id: Long)
    @Query("SELECT * FROM radar_research_qa WHERE researchId = :rid ORDER BY createdAt ASC") fun qaFor(rid: Long): kotlinx.coroutines.flow.Flow<List<ResearchQa>>
    @Query("SELECT * FROM radar_research_qa") suspend fun allQa(): List<ResearchQa>
    @Query("SELECT * FROM radar_research_qa ORDER BY createdAt ASC") fun allQaFlow(): kotlinx.coroutines.flow.Flow<List<ResearchQa>>
    @Insert suspend fun insertQa(q: ResearchQa): Long
    @Insert suspend fun insertQas(l: List<ResearchQa>)
    @Query("DELETE FROM radar_research_qa") suspend fun clearQa()
    @Query("DELETE FROM radar_research_qa WHERE researchId = :rid") suspend fun deleteQaFor(rid: Long)
    @Query("UPDATE radar_research SET status = 'FAILED', error = :error, finishedAt = :now WHERE status = 'RUNNING' AND createdAt < :before") suspend fun failStaleResearch(before: Long, now: Long, error: String): Int
    @Query("SELECT * FROM radar_research_sources ORDER BY relevance DESC") fun researchSources(): Flow<List<ResearchSource>>
    @Query("SELECT * FROM radar_research_sources") suspend fun allResearchSources(): List<ResearchSource>
    @Query("SELECT * FROM radar_research_sources WHERE researchId = :rid ORDER BY relevance DESC") suspend fun sourcesFor(rid: Long): List<ResearchSource>
    @Query("SELECT url FROM radar_research_sources WHERE projectId = :pid") suspend fun knownSourceUrls(pid: Long): List<String>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertSources(l: List<ResearchSource>)
    @Update suspend fun updateSource(s: ResearchSource)
    @Query("DELETE FROM radar_research_sources WHERE researchId = :rid") suspend fun deleteSourcesFor(rid: Long)
    @Query("SELECT * FROM radar_research_findings ORDER BY id") fun researchFindings(): Flow<List<ResearchFinding>>
    @Query("SELECT * FROM radar_research_findings") suspend fun allResearchFindings(): List<ResearchFinding>
    @Query("SELECT * FROM radar_research_findings WHERE researchId = :rid ORDER BY id") suspend fun findingsFor(rid: Long): List<ResearchFinding>
    @Query("SELECT * FROM radar_research_findings WHERE id = :id") suspend fun finding(id: Long): ResearchFinding?
    @Insert suspend fun insertFindings(l: List<ResearchFinding>)
    @Update suspend fun updateFinding(f: ResearchFinding)
    @Query("DELETE FROM radar_research_findings WHERE id = :id") suspend fun deleteFindingRow(id: Long)
    @Query("DELETE FROM radar_research_findings WHERE researchId = :rid") suspend fun deleteFindingsFor(rid: Long)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertResearchRuns(l: List<ResearchRun>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertResearchSources(l: List<ResearchSource>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertResearchFindings(l: List<ResearchFinding>)
    @Query("DELETE FROM radar_research") suspend fun clearResearch()
    @Query("DELETE FROM radar_research_sources") suspend fun clearResearchSources()
    @Query("DELETE FROM radar_research_findings") suspend fun clearResearchFindings()

    // Bulk (backup / restore / demo)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertProjects(l: List<Project>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertTasks(l: List<Task>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertOpportunities(l: List<Opportunity>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertMemory(l: List<MemoryItem>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertFinance(l: List<FinanceRecord>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertGoals(l: List<Goal>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertDecisions(l: List<Decision>)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertActivity(l: List<Activity>)

    @Query("DELETE FROM radar_projects") suspend fun clearProjects()
    @Query("DELETE FROM radar_tasks") suspend fun clearTasks()
    @Query("DELETE FROM radar_opportunities") suspend fun clearOpportunities()
    @Query("DELETE FROM radar_memory") suspend fun clearMemory()
    @Query("DELETE FROM radar_finance") suspend fun clearFinance()
    @Query("DELETE FROM radar_goals") suspend fun clearGoals()
    @Query("DELETE FROM radar_decisions") suspend fun clearDecisions()
    @Query("DELETE FROM radar_activity") suspend fun clearActivity()

    @Query("DELETE FROM radar_projects WHERE isDemo = 1") suspend fun clearDemoProjects()
    @Query("DELETE FROM radar_tasks WHERE isDemo = 1") suspend fun clearDemoTasks()
    @Query("DELETE FROM radar_opportunities WHERE isDemo = 1") suspend fun clearDemoOpportunities()
    @Query("DELETE FROM radar_memory WHERE isDemo = 1") suspend fun clearDemoMemory()
    @Query("DELETE FROM radar_finance WHERE isDemo = 1") suspend fun clearDemoFinance()
    @Query("DELETE FROM radar_goals WHERE isDemo = 1") suspend fun clearDemoGoals()
    @Query("DELETE FROM radar_decisions WHERE isDemo = 1") suspend fun clearDemoDecisions()
    @Query("DELETE FROM radar_activity WHERE isDemo = 1") suspend fun clearDemoActivity()
}

@Database(
    entities = [Project::class, Task::class, Opportunity::class, MemoryItem::class, FinanceRecord::class, Goal::class, Decision::class, Activity::class, Budget::class, ResearchRun::class, ResearchSource::class, ResearchFinding::class, ResearchQa::class],
    version = 7, exportSchema = true,
)
abstract class RadarDb : RoomDatabase() {
    abstract fun dao(): RadarDao

    companion object {
        @Volatile private var inst: RadarDb? = null
        fun get(ctx: Context): RadarDb = inst ?: synchronized(this) {
            inst ?: Room.databaseBuilder(ctx.applicationContext, RadarDb::class.java, "radar.db")
                // No destructive migration fallback: user data must never be silently wiped.
                .addMigrations(*MIGRATIONS)
                .build().also { inst = it }
        }

        /**
         * 1.0.0 (schema 1) → 1.1.0 (schema 2). Purely additive: three new columns with defaults on
         * radar_tasks and one new table. No existing row or column is changed or dropped.
         */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `radar_tasks` ADD COLUMN `recurInterval` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `radar_tasks` ADD COLUMN `recurDays` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `radar_tasks` ADD COLUMN `recurAnchor` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS `radar_budgets` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `category` TEXT NOT NULL, `monthlyLimit` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `isDemo` INTEGER NOT NULL DEFAULT 0)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_radar_budgets_category` ON `radar_budgets` (`category`)")
            }
        }
        /**
         * 1.1.0 (schema 2) → 1.2.0 (schema 3). Purely additive: two new text columns with empty defaults on
         * radar_finance (site-file source id + import batch) and one index. No existing row or column is changed.
         */
        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `radar_finance` ADD COLUMN `sourceId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `radar_finance` ADD COLUMN `importBatch` TEXT NOT NULL DEFAULT ''")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_radar_finance_sourceId` ON `radar_finance` (`sourceId`)")
            }
        }
        /**
         * 1.2.0 (schema 3) → 1.3.0 (schema 4). Purely additive: three NEW research tables + indices.
         * No existing table, row or column is touched.
         */
        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `radar_research` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `projectId` INTEGER, `taskId` INTEGER, `type` TEXT NOT NULL, `question` TEXT NOT NULL, `focus` TEXT NOT NULL, `status` TEXT NOT NULL, `queriesJson` TEXT NOT NULL, `summary` TEXT NOT NULL, `pathJson` TEXT NOT NULL, `contradictionsJson` TEXT NOT NULL, `warningsJson` TEXT NOT NULL, `error` TEXT NOT NULL, `sentJson` TEXT NOT NULL, `fingerprint` TEXT NOT NULL, `sourceCount` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, `finishedAt` INTEGER)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_radar_research_projectId` ON `radar_research` (`projectId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_radar_research_createdAt` ON `radar_research` (`createdAt`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `radar_research_sources` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `researchId` INTEGER NOT NULL, `projectId` INTEGER, `ref` TEXT NOT NULL, `url` TEXT NOT NULL, `title` TEXT NOT NULL, `snippet` TEXT NOT NULL, `sourceType` TEXT NOT NULL, `lang` TEXT NOT NULL, `date` TEXT NOT NULL, `category` TEXT NOT NULL, `relevance` INTEGER NOT NULL, `why` TEXT NOT NULL, `takeaway` TEXT NOT NULL, `howToUse` TEXT NOT NULL, `saved` INTEGER NOT NULL, `favorite` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_radar_research_sources_researchId` ON `radar_research_sources` (`researchId`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_radar_research_sources_researchId_url` ON `radar_research_sources` (`researchId`, `url`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_radar_research_sources_projectId` ON `radar_research_sources` (`projectId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `radar_research_findings` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `researchId` INTEGER NOT NULL, `projectId` INTEGER, `category` TEXT NOT NULL, `title` TEXT NOT NULL, `detail` TEXT NOT NULL, `action` TEXT NOT NULL, `sourceUrlsJson` TEXT NOT NULL, `status` TEXT NOT NULL, `taskId` INTEGER, `edited` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_radar_research_findings_researchId` ON `radar_research_findings` (`researchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_radar_research_findings_projectId` ON `radar_research_findings` (`projectId`)")
            }
        }
        /**
         * 1.5.0 (schema 4) → 1.5.1 (schema 5). Additive only: four new columns on radar_research
         * (empty defaults) and a new Q&A table. No existing column is changed or dropped.
         */
        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `radar_research` ADD COLUMN `directAnswer` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `radar_research` ADD COLUMN `confidence` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `radar_research` ADD COLUMN `confidenceReason` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `radar_research` ADD COLUMN `followUpsJson` TEXT NOT NULL DEFAULT '[]'")
                db.execSQL("CREATE TABLE IF NOT EXISTS `radar_research_qa` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `researchId` INTEGER NOT NULL, `question` TEXT NOT NULL, `answer` TEXT NOT NULL, `sourceRefsJson` TEXT NOT NULL, `suggestionsJson` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_radar_research_qa_researchId` ON `radar_research_qa` (`researchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_radar_research_qa_createdAt` ON `radar_research_qa` (`createdAt`)")
            }
        }
        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `radar_research` ADD COLUMN `followed` INTEGER NOT NULL DEFAULT 0")
            }
        }
        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `radar_research` ADD COLUMN `syncId` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `radar_research` ADD COLUMN `syncUpdatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_radar_research_syncId` ON `radar_research` (`syncId`)")
            }
        }
        val MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
    }
}
