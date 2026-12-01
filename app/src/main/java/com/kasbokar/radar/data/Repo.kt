package com.kasbokar.radar.data

import android.content.Context
import androidx.room.withTransaction
import com.kasbokar.radar.BuildConfig
import com.kasbokar.radar.core.*
import java.io.File
import java.time.LocalDate

class Repo(private val ctx: Context, val db: RadarDb, val settings: SettingsStore) {
    val dao = db.dao()

    private suspend fun log(kind: String, entity: String, id: Long, text: String, projectId: Long? = null) {
        dao.log(Activity(kind = kind, entity = entity, entityId = id, projectId = projectId, text = text))
        projectId?.let { dao.touchProject(it, System.currentTimeMillis()) }
    }

    // ---------------- Projects
    suspend fun saveProject(p: Project): Long {
        val isNew = p.id == 0L
        val id = dao.upsertProject(p.copy(lastActivityAt = System.currentTimeMillis()))
        val realId = if (isNew) id else p.id
        log(if (isNew) "create" else "update", "project", realId, if (isNew) "پروژهٔ «${p.name}» ساخته شد" else "پروژهٔ «${p.name}» به‌روز شد", realId)
        return realId
    }
    suspend fun deleteProject(p: Project) { dao.detachTasks(p.id); dao.deleteProject(p); log("delete", "project", p.id, "پروژهٔ «${p.name}» حذف شد") }
    suspend fun projectNote(p: Project, text: String) { log("note", "project", p.id, text, p.id) }

    // ---------------- Tasks
    suspend fun saveTask(t0: Task): Long {
        // Monthly/yearly repeats remember the Jalali day so "31st" doesn't drift to "30th" after a short month.
        val t = if ((t0.recurrence == Recurrence.MONTHLY || t0.recurrence == Recurrence.YEARLY) && t0.recurAnchor == 0 && t0.dueDate != null)
            t0.copy(recurAnchor = Jalali.fromGregorian(Time.date(t0.dueDate)).d) else t0
        val isNew = t.id == 0L
        val old = if (isNew) null else dao.task(t.id)
        val postponed = old?.dueDate != null && t.dueDate != null && t.dueDate > old.dueDate && t.status != TaskStatus.DONE
        val toSave = if (postponed) t.copy(postponeCount = t.postponeCount + 1) else t
        val id = dao.upsertTask(toSave)
        val realId = if (isNew) id else t.id
        log(if (isNew) "create" else "update", "task", realId, if (isNew) "کار «${t.title}» ثبت شد" else "کار «${t.title}» ویرایش شد", t.projectId)
        return realId
    }

    /** Toggle done. Completing a recurring task schedules the next instance. Returns the next instance id if created. */
    suspend fun toggleTask(t: Task): Long? {
        val today = LocalDate.now(Time.zone)
        return if (t.status == TaskStatus.DONE) {
            dao.upsertTask(t.copy(status = TaskStatus.TODO, completedAt = null)); null
        } else {
            dao.upsertTask(t.copy(status = TaskStatus.DONE, completedAt = System.currentTimeMillis()))
            log("done", "task", t.id, "کار «${t.title}» انجام شد", t.projectId)
            RecurrenceCalc.nextInstance(t, today)?.let { next ->
                // Guard against duplicates when a repeating task is un-done and done again.
                val dup = dao.allTasks().any { o -> o.id != t.id && o.status != TaskStatus.DONE && o.title == next.title && o.recurrence == next.recurrence && o.dueDate == next.dueDate }
                if (dup) null else dao.upsertTask(next)
            }
        }
    }

    suspend fun postponeTask(t: Task, days: Long) {
        val today = LocalDate.now(Time.zone)
        val base = t.dueDate?.let { maxOf(Time.date(it), today) } ?: today
        val shift = Time.startOfDay(base.plusDays(days)) - Time.startOfDay(t.dueDate?.let { Time.date(it) } ?: today)
        dao.upsertTask(t.copy(
            dueDate = (t.dueDate ?: Time.startOfDay(today)) + shift,
            reminderAt = t.reminderAt?.let { it + shift },
            postponeCount = t.postponeCount + 1,
        ))
        log("postpone", "task", t.id, "کار «${t.title}» به ${Time.relative(Time.startOfDay(base.plusDays(days)), today)} منتقل شد", t.projectId)
    }

    suspend fun deleteTask(t: Task) { dao.deleteTask(t); log("delete", "task", t.id, "کار «${t.title}» حذف شد", t.projectId) }

    // ---------------- Opportunities
    suspend fun saveOpportunity(o: Opportunity): Long {
        val isNew = o.id == 0L
        val id = dao.upsertOpportunity(o.copy(updatedAt = System.currentTimeMillis()))
        log(if (isNew) "create" else "update", "opp", if (isNew) id else o.id, if (isNew) "فرصت «${o.name}» ثبت شد" else "فرصت «${o.name}» ${OppStatus.label(o.status)}")
        return if (isNew) id else o.id
    }
    suspend fun deleteOpportunity(o: Opportunity) { dao.deleteOpportunity(o); log("delete", "opp", o.id, "فرصت «${o.name}» حذف شد") }

    // ---------------- Memory
    suspend fun saveMemory(m: MemoryItem): Long {
        val isNew = m.id == 0L
        val id = dao.upsertMemory(m.copy(updatedAt = System.currentTimeMillis()))
        if (isNew) log("create", "memory", id, "${MemType.label(m.type)} «${m.title}» ذخیره شد", m.projectId)
        return if (isNew) id else m.id
    }
    suspend fun deleteMemory(m: MemoryItem) { dao.deleteMemory(m); log("delete", "memory", m.id, "«${m.title}» از حافظه حذف شد") }

    // ---------------- Finance
    suspend fun saveFinance(f: FinanceRecord): Long {
        val isNew = f.id == 0L
        val id = dao.upsertFinance(f)
        if (isNew) log("create", "finance", id, "${FinKind.label(f.kind)} «${f.title}» ثبت شد", f.projectId)
        return if (isNew) id else f.id
    }
    suspend fun settleFinance(f: FinanceRecord) {
        dao.upsertFinance(f.copy(settled = !f.settled, date = if (!f.settled) System.currentTimeMillis() else f.date))
        if (!f.settled) log("settle", "finance", f.id, if (f.kind == FinKind.RECEIVABLE) "طلب «${f.title}» دریافت شد" else "بدهی «${f.title}» پرداخت شد", f.projectId)
    }
    suspend fun deleteFinance(f: FinanceRecord) { dao.deleteFinance(f); log("delete", "finance", f.id, "رکورد مالی «${f.title}» حذف شد") }

    // ---------------- Site-file import (v1.2)
    suspend fun planSiteImport(parsed: SiteImport.Parsed): SiteImport.Plan = SiteImport.plan(parsed, dao.financeSourceIds().toHashSet())

    /** Adds only entries whose source id is not already stored. A local safety copy is written first. Returns rows added. */
    suspend fun importSite(parsed: SiteImport.Parsed, now: Long = System.currentTimeMillis()): Int {
        autoBackup("before-site-import")
        val batch = SiteImport.newBatchId(now)
        var added = 0
        db.withTransaction {
            // Re-check inside the transaction so a double tap can never insert the same source id twice.
            val fresh = SiteImport.plan(parsed, dao.financeSourceIds().toHashSet()).fresh
            if (fresh.isNotEmpty()) dao.insertNewFinance(fresh.map { SiteImport.toRecord(it, batch, now) })
            added = fresh.size
        }
        if (added > 0) log("import", "finance", 0, "${Fa.num(added)} ردیف مالی از فایل سایت وارد شد")
        return added
    }

    /** Removes only the rows created by the most recent site import. Returns rows removed. */
    suspend fun undoLastSiteImport(): Int {
        val batch = dao.lastImportBatch() ?: return 0
        autoBackup("before-undo-import")
        val n = dao.deleteBatch(batch)
        if (n > 0) log("import", "finance", 0, "ورود آخر از فایل سایت برگردانده شد (${Fa.num(n)} ردیف)")
        return n
    }

    // ---------------- Budgets (v2)
    suspend fun saveBudget(category: String, limit: Long) {
        val cat = category.trim().ifBlank { "سایر" }
        val old = dao.allBudgets().firstOrNull { it.category == cat }
        dao.upsertBudget(old?.copy(monthlyLimit = limit) ?: Budget(category = cat, monthlyLimit = limit))
        log("create", "budget", 0, "بودجهٔ ماهانهٔ «$cat» تنظیم شد")
    }
    suspend fun deleteBudget(b: Budget) { dao.deleteBudget(b) }

    // ---------------- Goals
    suspend fun saveGoal(g: Goal): Long {
        val isNew = g.id == 0L
        val done = g.target > 0 && g.current >= g.target
        val id = dao.upsertGoal(g.copy(completedAt = if (done) (g.completedAt ?: System.currentTimeMillis()) else null))
        if (isNew) log("create", "goal", id, "هدف «${g.title}» تعریف شد", g.projectId)
        else if (done && g.completedAt == null) log("goal", "goal", g.id, "هدف «${g.title}» محقق شد", g.projectId)
        return if (isNew) id else g.id
    }
    suspend fun checkInGoal(g: Goal) {
        val n = GoalCalc.checkIn(g, LocalDate.now(Time.zone))
        if (n != g) { saveGoal(n); log("checkin", "goal", g.id, "ثبت پیشرفت «${g.title}» — زنجیره ${Fa.num(n.streak)}") }
    }
    suspend fun deleteGoal(g: Goal) { dao.deleteGoal(g) }

    // ---------------- Decisions
    suspend fun saveDecision(d: Decision): Long {
        val isNew = d.id == 0L
        val id = dao.upsertDecision(d)
        if (isNew) log("create", "decision", id, "تصمیم «${d.title}» باز شد", d.projectId)
        return if (isNew) id else d.id
    }
    suspend fun deleteDecision(d: Decision) { dao.deleteDecision(d) }

    // ---------------- Backup / restore
    suspend fun snapshot(): BackupData = BackupData(
        appVersion = BuildConfig.VERSION_NAME,
        projects = dao.allProjects(), tasks = dao.allTasks(), opportunities = dao.allOpportunities(), memory = dao.allMemory(),
        finance = dao.allFinance(), goals = dao.allGoals(), decisions = dao.allDecisions(), activity = dao.allActivity(),
        budgets = dao.allBudgets(), settings = settings.exportMap(),
        research = dao.allResearch(), researchSources = dao.allResearchSources(), researchFindings = dao.allResearchFindings(), researchQa = dao.allQa(),
    )

    fun backupDir(): File = File(ctx.filesDir, "backups").apply { mkdirs() }

    /** Writes an automatic local safety copy (kept: newest 10). */
    suspend fun autoBackup(tag: String): File {
        val f = File(backupDir(), "radar-$tag-${System.currentTimeMillis()}.json")
        f.writeText(BackupCodec.encode(snapshot()))
        backupDir().listFiles()?.sortedByDescending { it.lastModified() }?.drop(10)?.forEach { it.delete() }
        return f
    }

    /** Replace all data with the backup. A safety copy of current data is written first. */
    suspend fun restore(data: BackupData): File {
        val safety = autoBackup("before-restore")
        db.withTransaction {
            dao.clearActivity(); dao.clearTasks(); dao.clearProjects(); dao.clearOpportunities(); dao.clearMemory()
            dao.clearFinance(); dao.clearGoals(); dao.clearDecisions(); dao.clearBudgets()
            dao.clearQa(); dao.clearResearchFindings(); dao.clearResearchSources(); dao.clearResearch()
            dao.insertBudgets(data.budgets)
            dao.insertResearchRuns(data.research); dao.insertResearchSources(data.researchSources); dao.insertResearchFindings(data.researchFindings); dao.insertQas(data.researchQa)
            dao.insertProjects(data.projects); dao.insertTasks(data.tasks); dao.insertOpportunities(data.opportunities)
            dao.insertMemory(data.memory); dao.insertFinance(data.finance); dao.insertGoals(data.goals)
            dao.insertDecisions(data.decisions); dao.insertActivity(data.activity)
        }
        settings.importMap(data.settings)
        log("restore", "backup", 0, "اطلاعات از پشتیبان بازیابی شد (${Fa.num(data.count)} مورد)")
        return safety
    }

    /** Adds backup items as new rows (new ids). Does not delete or overwrite existing data or settings. */
    suspend fun merge(data: BackupData): File {
        val safety = autoBackup("before-merge")
        db.withTransaction {
            val proj = mutableMapOf<Long, Long>()
            for (p in data.projects) proj[p.id] = dao.upsertProject(p.copy(id = 0))
            fun pid(id: Long?) = id?.let { proj[it] }
            for (t in data.tasks) dao.upsertTask(t.copy(id = 0, projectId = pid(t.projectId)))
            for (o in data.opportunities) dao.upsertOpportunity(o.copy(id = 0))
            for (m in data.memory) dao.upsertMemory(m.copy(id = 0, projectId = pid(m.projectId)))
            for (f in data.finance) dao.upsertFinance(f.copy(id = 0, projectId = pid(f.projectId)))
            for (g in data.goals) dao.upsertGoal(g.copy(id = 0, projectId = pid(g.projectId)))
            for (d in data.decisions) dao.upsertDecision(d.copy(id = 0, projectId = pid(d.projectId)))
            for (b in data.budgets) runCatching { dao.upsertBudget(b.copy(id = 0)) }
            val rmap = mutableMapOf<Long, Long>()
            for (r in data.research) rmap[r.id] = dao.insertResearch(r.copy(id = 0, projectId = pid(r.projectId), taskId = null))
            for (s in data.researchSources) rmap[s.researchId]?.let { nid -> dao.insertSources(listOf(s.copy(id = 0, researchId = nid, projectId = pid(s.projectId)))) }
            for (f in data.researchFindings) rmap[f.researchId]?.let { nid -> dao.insertFindings(listOf(f.copy(id = 0, researchId = nid, projectId = pid(f.projectId), taskId = null))) }
            for (q in data.researchQa) rmap[q.researchId]?.let { nid -> dao.insertQa(q.copy(id = 0, researchId = nid)) }
        }
        log("restore", "backup", 0, "اطلاعات پشتیبان به داده‌های فعلی اضافه شد (${Fa.num(data.count)} مورد)")
        return safety
    }

    // ---------------- Optional demo data (clearly flagged isDemo, removable in one tap)
    suspend fun clearDemo() {
        db.withTransaction {
            dao.clearDemoActivity(); dao.clearDemoTasks(); dao.clearDemoProjects(); dao.clearDemoOpportunities(); dao.clearDemoMemory()
            dao.clearDemoFinance(); dao.clearDemoGoals(); dao.clearDemoDecisions(); dao.clearDemoBudgets()
        }
        settings.update { it.copy(demoLoaded = false) }
    }

    suspend fun loadDemo() {
        val today = LocalDate.now(Time.zone)
        fun d(off: Long, h: Int = 10) = Time.startOfDay(today.plusDays(off)) + h * 3600_000L
        db.withTransaction {
            val p1 = dao.upsertProject(Project(name = "اپ نوبت‌دهی آرایشگاه", description = "نسخهٔ موبایل سیستم نوبت", goal = "۵۰ مشتری فعال", category = "نرم‌افزار", color = 0, icon = "rocket", priority = 3, status = ProjectStatus.ACTIVE, stagesJson = encodeChecklist(listOf(CheckItem("طراحی صفحات", true), CheckItem("ساخت نسخهٔ اول", true), CheckItem("تست با ۵ مشتری"), CheckItem("انتشار"))), expectedIncome = 40_000_000, cost = 6_000_000, nextAction = "ارسال نسخهٔ آزمایشی برای ۵ آرایشگاه", startDate = d(-40), targetDate = d(30), lastActivityAt = d(0), isDemo = true))
            val p2 = dao.upsertProject(Project(name = "دورهٔ آموزش آنلاین", description = "ضبط ۱۰ جلسهٔ آموزشی", category = "آموزش", color = 1, icon = "school", priority = 2, status = ProjectStatus.PLANNING, stagesJson = encodeChecklist(listOf(CheckItem("سرفصل‌ها", true), CheckItem("ضبط جلسه ۱"), CheckItem("ادیت"))), expectedIncome = 25_000_000, nextAction = "نوشتن متن جلسهٔ اول", lastActivityAt = d(-3), isDemo = true))
            val p3 = dao.upsertProject(Project(name = "بازطراحی سایت شخصی", category = "برند شخصی", color = 3, icon = "web", priority = 1, status = ProjectStatus.WAITING, blocker = "منتظر عکس‌های جدید", lastActivityAt = d(-16), isDemo = true))
            dao.insertTasks(listOf(
                Task(title = "تماس با حسابدار دربارهٔ مالیات", priority = 3, important = true, dueDate = d(-1), estimateMinutes = 20, isDemo = true),
                Task(title = "ارسال نسخهٔ آزمایشی برای آرایشگاه‌ها", priority = 2, projectId = p1, dueDate = d(0), estimateMinutes = 60, isDemo = true),
                Task(title = "۳۰ دقیقه ورزش", priority = 1, recurrence = Recurrence.DAILY, dueDate = d(0, 19), estimateMinutes = 30, isDemo = true),
                Task(title = "نوشتن متن جلسهٔ اول دوره", priority = 2, projectId = p2, dueDate = d(1), estimateMinutes = 90, isDemo = true),
                Task(title = "پیگیری عکس‌های سایت", priority = 1, projectId = p3, dueDate = d(3), postponeCount = 2, isDemo = true),
                Task(title = "مرور هفتگی اهداف", priority = 1, recurrence = Recurrence.WEEKLY, dueDate = d(5), isDemo = true),
                Task(title = "پرداخت اجارهٔ دفتر", priority = 2, recurrence = Recurrence.MONTHLY, recurAnchor = 1, dueDate = Time.startOfDay(Jalali.toGregorian(Jalali.fromGregorian(today).let { j -> if (j.m == 12) JDate(j.y + 1, 1, 1) else JDate(j.y, j.m + 1, 1) })) + 10 * 3600_000L, isDemo = true),
                Task(title = "طراحی لوگوی جدید", priority = 2, projectId = p1, status = TaskStatus.DONE, completedAt = d(0, 9), dueDate = d(0), isDemo = true),
                Task(title = "جلسه با برنامه‌نویس", priority = 2, projectId = p1, status = TaskStatus.DONE, completedAt = d(-1), isDemo = true),
                Task(title = "خرید هاست", priority = 1, status = TaskStatus.DONE, completedAt = d(-2), isDemo = true),
                Task(title = "تنظیم بودجهٔ ماه", priority = 2, status = TaskStatus.DONE, completedAt = d(-4), isDemo = true),
                Task(title = "تمام کردن سرفصل دوره", priority = 2, projectId = p2, status = TaskStatus.DONE, completedAt = d(-3), isDemo = true),
            ))
            dao.insertOpportunities(listOf(
                Opportunity(name = "فروش قالب نوبت‌دهی به سالن‌ها", category = "نرم‌افزار", revenueModel = "اشتراک ماهانه", startCost = 2_000_000, estIncome = 30_000_000, hoursPerWeek = 8, difficulty = 2, risk = 2, successChance = 70, fit = 5, status = OppStatus.ACTIVE, nextAction = "تماس با ۱۰ سالن", isDemo = true),
                Opportunity(name = "کارگاه آموزشی حضوری", category = "آموزش", revenueModel = "فروش بلیت", startCost = 8_000_000, estIncome = 15_000_000, hoursPerWeek = 6, difficulty = 3, risk = 2, successChance = 60, fit = 4, status = OppStatus.REVIEWING, reviewDate = d(2), isDemo = true),
                Opportunity(name = "واردات تجهیزات", category = "تجارت", revenueModel = "فروش کالا", startCost = 400_000_000, estIncome = 60_000_000, hoursPerWeek = 30, difficulty = 5, risk = 5, successChance = 25, fit = 1, status = OppStatus.WAITING, isDemo = true),
                Opportunity(name = "مشاوره راه‌اندازی سایت", category = "خدمات", revenueModel = "پروژه‌ای", startCost = 0, estIncome = 12_000_000, hoursPerWeek = 5, difficulty = 2, risk = 1, successChance = 80, fit = 5, status = OppStatus.NEW, isDemo = true),
            ))
            dao.insertMemory(listOf(
                MemoryItem(title = "ایدهٔ پیامک یادآوری خودکار", body = "یک روز قبل از نوبت پیامک برود و لینک تأیید داشته باشد.", type = MemType.IDEA, tags = "محصول,نوبت", favorite = true, projectId = p1, isDemo = true),
                MemoryItem(title = "مستندات Jetpack Compose", type = MemType.LINK, url = "https://developer.android.com/compose", tags = "آموزش", isDemo = true),
                MemoryItem(title = "چک‌لیست انتشار اپ", body = "آیکون\nنسخه\nتست روی گوشی\nراهنمای نصب", type = MemType.CHECKLIST, tags = "انتشار", color = 2, isDemo = true),
                MemoryItem(title = "نکات جلسه با مشتری", body = "قیمت‌گذاری پلکانی می‌خواهد.", type = MemType.NOTE, isDemo = true),
            ))
            dao.insertFinance(listOf(
                FinanceRecord(kind = FinKind.INCOME, title = "پروژهٔ طراحی سایت", amount = 18_000_000, category = "پروژه", date = d(-2), isDemo = true),
                FinanceRecord(kind = FinKind.INCOME, title = "اشتراک ماهانه مشتری", amount = 6_500_000, category = "اشتراک", date = d(-35), isDemo = true),
                FinanceRecord(kind = FinKind.INCOME, title = "پروژهٔ مشاوره", amount = 9_000_000, category = "پروژه", date = d(-65), isDemo = true),
                FinanceRecord(kind = FinKind.EXPENSE, title = "اجارهٔ دفتر", amount = 7_000_000, category = "دفتر", date = d(-1), isDemo = true),
                FinanceRecord(kind = FinKind.EXPENSE, title = "هاست و دامنه", amount = 1_200_000, category = "نرم‌افزار", date = d(-5), projectId = p1, isDemo = true),
                FinanceRecord(kind = FinKind.EXPENSE, title = "اجارهٔ دفتر", amount = 7_000_000, category = "دفتر", date = d(-31), isDemo = true),
                FinanceRecord(kind = FinKind.EXPENSE, title = "تبلیغات", amount = 3_000_000, category = "بازاریابی", date = d(-60), isDemo = true),
                FinanceRecord(kind = FinKind.RECEIVABLE, title = "طلب از سالن رز", amount = 4_500_000, settled = false, dueDate = d(-2), isDemo = true),
                FinanceRecord(kind = FinKind.DEBT, title = "قسط لپ‌تاپ", amount = 3_200_000, settled = false, dueDate = d(4), isDemo = true),
            ))
            dao.insertBudgetsIfMissing(listOf(
                Budget(category = "دفتر", monthlyLimit = 8_000_000, isDemo = true),
                Budget(category = "بازاریابی", monthlyLimit = 2_000_000, isDemo = true),
                Budget(category = "نرم‌افزار", monthlyLimit = 1_000_000, isDemo = true),
            ))
            dao.insertGoals(listOf(
                Goal(title = "پس‌انداز صندوق اضطراری", kind = GoalKind.FINANCIAL, target = 100_000_000.0, current = 42_000_000.0, unit = "تومان", deadline = d(120), isDemo = true),
                Goal(title = "مطالعهٔ روزانه", kind = GoalKind.DAILY, target = 30.0, current = 12.0, unit = "روز", streak = 6, bestStreak = 9, lastCheckIn = d(-1), isDemo = true),
                Goal(title = "یادگیری Kotlin", kind = GoalKind.LEARNING, target = 20.0, current = 13.0, unit = "فصل", isDemo = true),
            ))
            dao.insertDecisions(listOf(
                Decision(title = "استخدام برنامه‌نویس یا برون‌سپاری؟", goal = "سرعت توسعهٔ اپ", optionsJson = encodeOptions(listOf(
                    DecisionOption("استخدام تمام‌وقت", pros = "کنترل کامل", cons = "هزینهٔ ثابت بالا", benefit = 8, costScore = 8, riskScore = 5, timeScore = 4),
                    DecisionOption("برون‌سپاری پروژه‌ای", pros = "هزینهٔ منعطف", cons = "وابستگی", benefit = 6, costScore = 4, riskScore = 5, timeScore = 3),
                )), reviewAt = d(10), isDemo = true),
            ))
            dao.insertActivity(listOf(
                Activity(at = d(0, 9), kind = "done", entity = "task", text = "کار «طراحی لوگوی جدید» انجام شد", projectId = p1, isDemo = true),
                Activity(at = d(-1), kind = "done", entity = "task", text = "کار «جلسه با برنامه‌نویس» انجام شد", projectId = p1, isDemo = true),
                Activity(at = d(-2), kind = "create", entity = "finance", text = "درآمد «پروژهٔ طراحی سایت» ثبت شد", isDemo = true),
            ))
        }
        settings.update { it.copy(demoLoaded = true) }
    }
}
