package com.kasbokar.radar.data

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/*
 * RADAR's own local database. Every table is prefixed `radar_` and has nothing to do with the
 * business website's bookings/customers. All timestamps are epoch milliseconds.
 * Priority: 0 = low, 1 = normal, 2 = high, 3 = urgent.
 */

object ProjectStatus {
    const val IDEA = "IDEA"; const val PLANNING = "PLANNING"; const val ACTIVE = "ACTIVE"; const val PAUSED = "PAUSED"
    const val WAITING = "WAITING"; const val DONE = "DONE"; const val ARCHIVED = "ARCHIVED"
    val ALL = listOf(IDEA, PLANNING, ACTIVE, PAUSED, WAITING, DONE, ARCHIVED)
    fun label(s: String) = when (s) {
        IDEA -> "ایده"; PLANNING -> "برنامه‌ریزی"; ACTIVE -> "فعال"; PAUSED -> "متوقف"
        WAITING -> "منتظر"; DONE -> "تکمیل"; ARCHIVED -> "آرشیو"; else -> s
    }
}

object TaskStatus { const val TODO = "TODO"; const val DOING = "DOING"; const val DONE = "DONE" }

object Recurrence {
    const val NONE = "NONE"; const val DAILY = "DAILY"; const val WEEKLY = "WEEKLY"; const val MONTHLY = "MONTHLY"; const val YEARLY = "YEARLY"
    val ALL = listOf(NONE, DAILY, WEEKLY, MONTHLY, YEARLY)
    fun label(s: String) = when (s) { DAILY -> "روزانه"; WEEKLY -> "هفتگی"; MONTHLY -> "ماهانه"; YEARLY -> "سالانه"; else -> "بدون تکرار" }
}

object OppStatus {
    const val NEW = "NEW"; const val REVIEWING = "REVIEWING"; const val WAITING = "WAITING"
    const val ACTIVE = "ACTIVE"; const val REJECTED = "REJECTED"; const val DONE = "DONE"
    val ALL = listOf(NEW, REVIEWING, WAITING, ACTIVE, REJECTED, DONE)
    fun label(s: String) = when (s) {
        NEW -> "جدید"; REVIEWING -> "در حال بررسی"; WAITING -> "در انتظار"; ACTIVE -> "در حال اجرا"
        REJECTED -> "ردشده"; DONE -> "به نتیجه رسید"; else -> s
    }
}

object MemType {
    const val NOTE = "NOTE"; const val IDEA = "IDEA"; const val LINK = "LINK"; const val CODE = "CODE"; const val INFO = "INFO"
    const val LEARN = "LEARN"; const val REF = "REF"; const val CHECKLIST = "CHECKLIST"; const val DOC = "DOC"; const val FILE = "FILE"
    val ALL = listOf(NOTE, IDEA, LINK, INFO, CODE, LEARN, REF, CHECKLIST, DOC, FILE)
    fun label(s: String) = when (s) {
        NOTE -> "یادداشت"; IDEA -> "ایده"; LINK -> "لینک"; CODE -> "کد"; INFO -> "اطلاعات مهم"; LEARN -> "آموزش"
        REF -> "مرجع"; CHECKLIST -> "چک‌لیست"; DOC -> "سند"; FILE -> "فایل / عکس"; else -> s
    }
}

object FinKind {
    const val INCOME = "INCOME"; const val EXPENSE = "EXPENSE"; const val RECEIVABLE = "RECEIVABLE"; const val DEBT = "DEBT"
    val ALL = listOf(INCOME, EXPENSE, RECEIVABLE, DEBT)
    fun label(s: String) = when (s) { INCOME -> "درآمد"; EXPENSE -> "هزینه"; RECEIVABLE -> "طلب"; DEBT -> "بدهی"; else -> s }
}

object GoalKind {
    const val PERSONAL = "PERSONAL"; const val FINANCIAL = "FINANCIAL"; const val PROJECT = "PROJECT"
    const val LEARNING = "LEARNING"; const val DAILY = "DAILY"; const val WEEKLY = "WEEKLY"
    val ALL = listOf(PERSONAL, FINANCIAL, PROJECT, LEARNING, DAILY, WEEKLY)
    fun label(s: String) = when (s) {
        PERSONAL -> "شخصی"; FINANCIAL -> "مالی"; PROJECT -> "پروژه"; LEARNING -> "یادگیری"
        DAILY -> "عادت روزانه"; WEEKLY -> "عادت هفتگی"; else -> s
    }
}

@Serializable
data class CheckItem(val title: String, val done: Boolean = false)

@Serializable
@Entity(tableName = "radar_projects")
data class Project(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val goal: String = "",
    val category: String = "",
    val color: Int = 0,
    val icon: String = "rocket",
    val startDate: Long? = null,
    val targetDate: Long? = null,
    val priority: Int = 1,
    val status: String = ProjectStatus.ACTIVE,
    val manualProgress: Int? = null,
    val stagesJson: String = "[]",
    val cost: Long = 0,
    val expectedIncome: Long = 0,
    val links: String = "",
    val notes: String = "",
    val blocker: String = "",
    val nextAction: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val lastActivityAt: Long = System.currentTimeMillis(),
    val isDemo: Boolean = false,
)

@Serializable
@Entity(tableName = "radar_tasks", indices = [Index("projectId"), Index("dueDate")])
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    val priority: Int = 1,
    val important: Boolean = false,
    val projectId: Long? = null,
    val startDate: Long? = null,
    val dueDate: Long? = null,
    val estimateMinutes: Int = 30,
    val status: String = TaskStatus.TODO,
    val category: String = "",
    val recurrence: String = Recurrence.NONE,
    /** v2: repeat every N days/weeks/months/years (>= 1). */
    @ColumnInfo(defaultValue = "1") val recurInterval: Int = 1,
    /** v2: for WEEKLY, comma separated ISO day-of-week numbers (1 = Monday … 6 = Saturday, 7 = Sunday). Empty = same weekday as the due date. */
    @ColumnInfo(defaultValue = "") val recurDays: String = "",
    /** v2: for MONTHLY/YEARLY, the Jalali day of month to keep (1..31). 0 = take it from the due date. */
    @ColumnInfo(defaultValue = "0") val recurAnchor: Int = 0,
    val notes: String = "",
    val checklistJson: String = "[]",
    val tags: String = "",
    val reminderAt: Long? = null,
    val archived: Boolean = false,
    val postponeCount: Int = 0,
    val completedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val isDemo: Boolean = false,
)

@Serializable
@Entity(tableName = "radar_opportunities")
data class Opportunity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val source: String = "",
    val category: String = "",
    val revenueModel: String = "",
    val startCost: Long = 0,
    /** Estimated monthly income. */
    val estIncome: Long = 0,
    /** Hours per week needed. */
    val hoursPerWeek: Int = 5,
    /** 1 (very easy) .. 5 (very hard) */
    val difficulty: Int = 3,
    /** 1 (very low) .. 5 (very high) */
    val risk: Int = 3,
    /** 0..100 */
    val successChance: Int = 50,
    /** 1..5 how well it fits my current resources & skills */
    val fit: Int = 3,
    val skills: String = "",
    val status: String = OppStatus.NEW,
    val nextAction: String = "",
    val reviewDate: Long? = null,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDemo: Boolean = false,
)

@Serializable
@Entity(tableName = "radar_memory")
data class MemoryItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String = "",
    val type: String = MemType.NOTE,
    val category: String = "",
    val tags: String = "",
    val color: Int = 0,
    val url: String = "",
    val fileUri: String = "",
    val favorite: Boolean = false,
    val archived: Boolean = false,
    val projectId: Long? = null,
    val opportunityId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isDemo: Boolean = false,
)

@Serializable
@Entity(tableName = "radar_finance", indices = [Index("date"), Index("sourceId")])
data class FinanceRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val title: String,
    val amount: Long,
    val category: String = "",
    val date: Long = System.currentTimeMillis(),
    val note: String = "",
    /** For receivable/debt: true once received/paid. Income/expense are always settled. */
    val settled: Boolean = true,
    val dueDate: Long? = null,
    val projectId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val isDemo: Boolean = false,
    /** v3: stable id from the site export file (e.g. "kbk:pay:…"); empty for entries made in the app. Used for dedupe. */
    @ColumnInfo(defaultValue = "") val sourceId: String = "",
    /** v3: which site-file import created this row; lets the user undo the last import. Empty for app entries. */
    @ColumnInfo(defaultValue = "") val importBatch: String = "",
)

@Serializable
@Entity(tableName = "radar_goals")
data class Goal(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val kind: String = GoalKind.PERSONAL,
    val target: Double = 100.0,
    val current: Double = 0.0,
    val unit: String = "",
    val deadline: Long? = null,
    val milestonesJson: String = "[]",
    val projectId: Long? = null,
    val streak: Int = 0,
    val bestStreak: Int = 0,
    val lastCheckIn: Long? = null,
    val archived: Boolean = false,
    val completedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val isDemo: Boolean = false,
)

@Serializable
data class DecisionOption(
    val name: String,
    val pros: String = "",
    val cons: String = "",
    val cost: String = "",
    val time: String = "",
    val outcome: String = "",
    /** 1..10 scores: higher is better for benefit; for cost/risk/time higher means *worse*. */
    val benefit: Int = 5,
    val costScore: Int = 5,
    val riskScore: Int = 5,
    val timeScore: Int = 5,
)

@Serializable
@Entity(tableName = "radar_decisions")
data class Decision(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    val goal: String = "",
    val optionsJson: String = "[]",
    val chosen: String = "",
    val reason: String = "",
    val decidedAt: Long? = null,
    val reviewAt: Long? = null,
    val projectId: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val isDemo: Boolean = false,
)

@Serializable
@Entity(tableName = "radar_activity", indices = [Index("at")])
data class Activity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long = System.currentTimeMillis(),
    val kind: String,
    val entity: String,
    val entityId: Long = 0,
    val projectId: Long? = null,
    val text: String,
    val isDemo: Boolean = false,
)

/** v2: monthly spending limit for one expense category. Local only. */
@Serializable
@Entity(tableName = "radar_budgets", indices = [Index(value = ["category"], unique = true)])
data class Budget(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String,
    val monthlyLimit: Long,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0") val isDemo: Boolean = false,
)

// ------------------------------------------------------------------ v1.3 RADAR Research (local copies of results)

object ResearchStatus {
    const val RUNNING = "RUNNING"; const val DONE = "DONE"; const val PARTIAL = "PARTIAL"; const val FAILED = "FAILED"; const val CANCELLED = "CANCELLED"
    fun label(s: String) = when (s) { RUNNING -> "در حال انجام"; DONE -> "کامل"; PARTIAL -> "ناقص"; FAILED -> "ناموفق"; CANCELLED -> "لغو شد"; else -> s }
}

object FindingStatus { const val NEW = "NEW"; const val TASKED = "TASKED"; const val NOTED = "NOTED"; const val REJECTED = "REJECTED" }

/** One research run, linked to a project (projectId) and optionally to one task. Deleting it never touches projects or tasks. */
@Serializable
@Entity(tableName = "radar_research", indices = [Index("projectId"), Index("createdAt"), Index("syncId")])
data class ResearchRun(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val projectId: Long? = null,
    val taskId: Long? = null,
    val type: String,
    val question: String = "",
    val focus: String = "",
    val status: String = ResearchStatus.RUNNING,
    val queriesJson: String = "[]",
    val summary: String = "",
    val pathJson: String = "[]",
    val contradictionsJson: String = "[]",
    val warningsJson: String = "[]",
    val error: String = "",
    /** Exactly what was sent to the server (for transparency). */
    val sentJson: String = "",
    val fingerprint: String = "",
    val sourceCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val finishedAt: Long? = null,
    val directAnswer: String = "",
    val confidence: String = "",
    val confidenceReason: String = "",
    val followUpsJson: String = "[]",
    /** 1.6.0: weekly refresh of this topic. */
    val followed: Boolean = false,
    /** 1.6.1: stable id for Google-account sync across devices. */
    val syncId: String = "",
    val syncUpdatedAt: Long = 0,
)

@Serializable
@Entity(tableName = "radar_research_sources", indices = [Index("researchId"), Index(value = ["researchId", "url"], unique = true), Index("projectId")])
data class ResearchSource(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val researchId: Long,
    val projectId: Long? = null,
    val ref: String = "",
    val url: String,
    val title: String,
    val snippet: String = "",
    val sourceType: String = "website",
    val lang: String = "",
    val date: String = "",
    val category: String = "methods",
    val relevance: Int = 0,
    val why: String = "",
    val takeaway: String = "",
    val howToUse: String = "",
    val saved: Boolean = false,
    val favorite: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

@Serializable
@Entity(tableName = "radar_research_findings", indices = [Index("researchId"), Index("projectId")])
data class ResearchFinding(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val researchId: Long,
    val projectId: Long? = null,
    val category: String = "ideas",
    val title: String,
    val detail: String = "",
    val action: String = "",
    val sourceUrlsJson: String = "[]",
    val status: String = FindingStatus.NEW,
    val taskId: Long? = null,
    val edited: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)


@Serializable
@Entity(tableName = "radar_research_qa", indices = [Index("researchId"), Index("createdAt")])
data class ResearchQa(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val researchId: Long,
    val question: String,
    val answer: String,
    val sourceRefsJson: String = "[]",
    val suggestionsJson: String = "[]",
    val createdAt: Long = System.currentTimeMillis(),
)
