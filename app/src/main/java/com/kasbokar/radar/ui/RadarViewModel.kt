package com.kasbokar.radar.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kasbokar.radar.RadarApp
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import com.kasbokar.radar.BuildConfig
import com.kasbokar.radar.backup.AutoBackup
import com.kasbokar.radar.backup.AutoBackupFile
import com.kasbokar.radar.notify.BudgetAlerts
import com.kasbokar.radar.notify.Notifier
import com.kasbokar.radar.update.UpdateChecker
import com.kasbokar.radar.update.UpdateResult
import com.kasbokar.radar.widget.RadarWidget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(kotlinx.coroutines.FlowPreview::class)
class RadarViewModel(app: Application) : AndroidViewModel(app) {
    val repo = (app as RadarApp).repo
    private val dao = repo.dao
    private fun <T> Flow<List<T>>.st() = stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val projects = dao.projects().st()
    val tasks = dao.tasks().st()
    val opportunities = dao.opportunities().st()
    val memory = dao.memory().st()
    val finance = dao.finance().st()
    val goals = dao.goals().st()
    val decisions = dao.decisions().st()
    val activity = dao.activity().st()
    val budgets = dao.budgets().st()
    val settings = repo.settings.state
    val researchRuns = dao.researchRuns().st()
    val researchSources = dao.researchSources().st()
    val researchFindings = dao.researchFindings().st()
    val researchQa = dao.allQaFlow().st()
    val researchTokens = com.kasbokar.radar.research.ResearchTokenStore(app, com.kasbokar.radar.research.ResearchDeps.boxFactory())
    val research = com.kasbokar.radar.research.ResearchService(repo, com.kasbokar.radar.research.ResearchDeps.clientFactory(), researchTokens)
    /** Project id (0 = general) → running job, so a research can be cancelled. */
    private val researchJobs = java.util.concurrent.ConcurrentHashMap<Long, kotlinx.coroutines.Job>()
    val researchRunning = MutableStateFlow<Set<Long>>(emptySet())
    val researchPaired = MutableStateFlow(false)
    val researchCanSync = MutableStateFlow(false)
    val researchSyncNote = MutableStateFlow<String?>(null)

    /** Set by the home-screen widget: "capture" or "voice". Consumed by RadarRoot once the app is unlocked. */
    val pendingCapture = MutableStateFlow<String?>(null)
    /** Latest update-check result shown in a dialog / settings. */
    val update = MutableStateFlow<UpdateResult?>(null)
    val updateChecking = MutableStateFlow(false)

    init {
        viewModelScope.launch(Dispatchers.IO) { runCatching { research.recoverStale() }; researchPaired.value = researchTokens.has() }
        // Keep the home-screen widget in sync with local data (cheap no-op when no widget is placed).
        viewModelScope.launch(Dispatchers.IO) {
            combine(tasks, projects, settings) { t, p, s -> Triple(t.size, t.hashCode() + p.hashCode(), s.lockEnabled) }
                .distinctUntilChanged().debounce(600).collect { RadarWidget.refresh(getApplication()) }
        }
        // Budget alerts (local notification, once per category per month).
        viewModelScope.launch(Dispatchers.IO) {
            combine(finance, budgets) { f, b -> f.hashCode() + b.hashCode() }.distinctUntilChanged().debounce(800)
                .collect { runCatching { BudgetAlerts.check(getApplication(), repo) } }
        }
    }

    /** One-shot UI messages (snackbar). */
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    /** Fired when something meaningful is completed → short celebration animation. */
    val celebrate = MutableSharedFlow<String>(extraBufferCapacity = 2)

    private fun io(block: suspend () -> Unit) = viewModelScope.launch(Dispatchers.IO) { block() }
    fun toast(s: String) { messages.tryEmit(s) }

    // Projects
    fun saveProject(p: Project, onId: (Long) -> Unit = {}) = io { val id = repo.saveProject(p); withContext(Dispatchers.Main) { onId(id) }; toast("پروژه ذخیره شد") }
    fun deleteProject(p: Project) = io { repo.deleteProject(p); toast("پروژه حذف شد") }
    fun projectNote(p: Project, text: String) = io { repo.projectNote(p, text) }
    fun toggleStage(p: Project, index: Int) = io {
        val st = decodeChecklist(p.stagesJson).toMutableList()
        if (index in st.indices) {
            st[index] = st[index].copy(done = !st[index].done)
            repo.saveProject(p.copy(stagesJson = encodeChecklist(st)))
            if (st[index].done) celebrate.tryEmit("مرحله «${st[index].title}» تمام شد")
        }
    }

    // Tasks
    fun saveTask(t: Task) = io {
        val id = repo.saveTask(t)
        dao.task(id)?.let { Notifier.scheduleReminder(getApplication(), it) }
        toast("کار ذخیره شد")
    }
    fun toggleTask(t: Task) = io {
        val wasDone = t.status == TaskStatus.DONE
        val nextId = repo.toggleTask(t)
        Notifier.cancelReminder(getApplication(), t.id)
        if (!wasDone) {
            celebrate.tryEmit(if (t.priority >= 2) "کار مهم انجام شد" else "انجام شد")
            nextId?.let { dao.task(it)?.let { n -> Notifier.scheduleReminder(getApplication(), n); toast("نوبت بعدی «${n.title}» ${Time.relative(n.dueDate ?: 0, java.time.LocalDate.now(Time.zone))} ساخته شد") } }
        } else dao.task(t.id)?.let { Notifier.scheduleReminder(getApplication(), it) }
    }
    fun postpone(t: Task, days: Long) = io { repo.postponeTask(t, days); dao.task(t.id)?.let { Notifier.scheduleReminder(getApplication(), it) }; toast("منتقل شد") }
    fun archiveTask(t: Task) = io { repo.saveTask(t.copy(archived = !t.archived)); toast(if (t.archived) "از آرشیو خارج شد" else "آرشیو شد") }
    fun deleteTask(t: Task) = io { Notifier.cancelReminder(getApplication(), t.id); repo.deleteTask(t); toast("کار حذف شد") }

    // Opportunities
    fun saveOpportunity(o: Opportunity) = io { repo.saveOpportunity(o); toast("فرصت ذخیره شد") }
    fun deleteOpportunity(o: Opportunity) = io { repo.deleteOpportunity(o); toast("فرصت حذف شد") }
    fun setWeights(w: ScoreWeights) = repo.settings.update { it.copy(weights = w) }

    // Memory
    fun saveMemory(m: MemoryItem) = io { repo.saveMemory(m); toast("در حافظه ذخیره شد") }
    fun toggleFavorite(m: MemoryItem) = io { repo.saveMemory(m.copy(favorite = !m.favorite)) }
    fun archiveMemory(m: MemoryItem) = io { repo.saveMemory(m.copy(archived = !m.archived)); toast(if (m.archived) "از آرشیو خارج شد" else "آرشیو شد") }
    fun deleteMemory(m: MemoryItem) = io { repo.deleteMemory(m); toast("حذف شد") }

    // Finance
    fun saveFinance(f: FinanceRecord) = io { repo.saveFinance(f); toast("ثبت شد") }
    fun settle(f: FinanceRecord) = io { repo.settleFinance(f); if (!f.settled) celebrate.tryEmit(if (f.kind == FinKind.RECEIVABLE) "طلب دریافت شد" else "بدهی پرداخت شد") }
    fun deleteFinance(f: FinanceRecord) = io { repo.deleteFinance(f); toast("حذف شد") }

    // Site-file import (local file only, no network)
    val lastImportBatch = dao.lastImportBatchFlow().stateIn(viewModelScope, SharingStarted.Eagerly, null)
    fun readSiteFile(uri: Uri, onResult: (Result<Pair<SiteImport.Parsed, SiteImport.Plan>>) -> Unit) = io {
        val res = runCatching {
            val bytes = getApplication<Application>().contentResolver.openInputStream(uri)!!.use { input ->
                val buf = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(chunk); if (n < 0) break
                    buf.write(chunk, 0, n)
                    if (buf.size() > SiteImport.MAX_BYTES) throw SiteImport.ImportException("فایل خیلی بزرگ است.")
                }
                buf.toByteArray()
            }
            val parsed = SiteImport.parse(bytes.toString(Charsets.UTF_8))
            parsed to repo.planSiteImport(parsed)
        }
        withContext(Dispatchers.Main) { onResult(res) }
    }
    fun importSite(parsed: SiteImport.Parsed) = io {
        runCatching { repo.importSite(parsed) }
            .onSuccess { n -> toast(if (n > 0) "${Fa.num(n)} ردیف از سایت وارد شد" else "ردیف تازه‌ای نبود؛ همه قبلاً وارد شده بودند") }
            .onFailure { toast("ورود ناموفق بود: ${it.message}") }
    }
    fun undoLastImport() = io {
        runCatching { repo.undoLastSiteImport() }
            .onSuccess { n -> toast(if (n > 0) "${Fa.num(n)} ردیف ورود آخر حذف شد" else "ورودی برای برگرداندن نیست") }
            .onFailure { toast("برگرداندن ناموفق بود: ${it.message}") }
    }

    // Budgets
    fun saveBudget(category: String, limit: Long) = io { repo.saveBudget(category, limit); toast("بودجه ذخیره شد") }
    fun deleteBudget(b: Budget) = io { repo.deleteBudget(b); toast("بودجه حذف شد") }

    // Goals
    fun saveGoal(g: Goal) = io {
        val wasDone = g.completedAt != null
        repo.saveGoal(g)
        if (!wasDone && g.target > 0 && g.current >= g.target) celebrate.tryEmit("هدف «${g.title}» محقق شد") else toast("هدف ذخیره شد")
    }
    fun checkIn(g: Goal) = io { repo.checkInGoal(g); celebrate.tryEmit("ثبت شد؛ زنجیره ادامه دارد") }
    fun deleteGoal(g: Goal) = io { repo.deleteGoal(g); toast("هدف حذف شد") }

    // Decisions
    fun saveDecision(d: Decision) = io { repo.saveDecision(d); toast("تصمیم ذخیره شد") }
    fun deleteDecision(d: Decision) = io { repo.deleteDecision(d); toast("حذف شد") }

    // Settings
    fun updateSettings(f: (AppSettings) -> AppSettings) {
        val before = settings.value.digestHour
        repo.settings.update(f)
        if (settings.value.digestHour != before) Notifier.scheduleDaily(getApplication(), settings.value.digestHour)
    }

    // Automatic encrypted backup
    fun hasAutoPass() = runCatching { AutoBackup.passphrases(getApplication()).has() }.getOrDefault(false)
    fun setAutoBackup(enabled: Boolean, days: Int, keep: Int, tree: String, newPass: String?) = io {
        runCatching {
            if (!newPass.isNullOrEmpty()) AutoBackup.passphrases(getApplication()).set(newPass)
            if (enabled && !AutoBackup.passphrases(getApplication()).has()) error("اول یک رمز برای پشتیبان خودکار تعیین کن")
            repo.settings.update { it.copy(autoBackup = enabled, autoBackupDays = days, autoBackupKeep = keep, autoBackupTree = tree) }
            AutoBackup.schedule(getApplication(), settings.value, replace = true)
        }.onSuccess { toast(if (enabled) "پشتیبان خودکار فعال شد" else "تنظیمات ذخیره شد") }
            .onFailure { toast(it.message ?: "خطا در تنظیم پشتیبان خودکار") }
    }
    fun autoBackupNow() { AutoBackup.runNow(getApplication()); toast("پشتیبان خودکار در حال ساخت است…") }
    fun autoBackups(): List<AutoBackupFile> = runCatching { AutoBackup.list(getApplication(), settings.value.autoBackupTree) }.getOrDefault(emptyList())
    fun readAutoBackup(f: AutoBackupFile, onResult: (Result<BackupData>) -> Unit) = io {
        val res = runCatching {
            val pass = AutoBackup.passphrases(getApplication()).get() ?: throw BackupException("رمز پشتیبان خودکار روی این گوشی نیست؛ از «انتخاب فایل پشتیبان» با رمز خودت استفاده کن")
            BackupCodec.decode(AutoBackup.read(getApplication(), f), pass)
        }
        withContext(Dispatchers.Main) { onResult(res) }
    }

    // Update check (the only network use)
    fun checkUpdate(manual: Boolean) {
        if (updateChecking.value) return
        updateChecking.value = true
        io {
            val r = UpdateChecker.check(BuildConfig.VERSION_CODE)
            repo.settings.update { it.copy(updateLastCheckAt = System.currentTimeMillis()) }
            updateChecking.value = false
            if (manual || r is UpdateResult.Available) update.value = r
        }
    }
    fun maybeAutoCheckUpdate() {
        val s = settings.value
        if (!s.updateCheck || android.os.Build.FINGERPRINT == "robolectric") return
        if (System.currentTimeMillis() - s.updateLastCheckAt < 24 * 3600_000L) return
        checkUpdate(manual = false)
    }

    fun setPin(pin: String?) = repo.settings.update {
        if (pin.isNullOrEmpty()) it.copy(pinHash = "", pinSalt = "", biometric = false)
        else { val salt = PinHasher.newSalt(); it.copy(pinHash = PinHasher.hash(pin, salt), pinSalt = salt) }
    }

    // Demo data
    fun loadDemo() = io { repo.loadDemo(); toast("دادهٔ نمونه اضافه شد (با یک دکمه حذف می‌شود)") }
    fun clearDemo() = io { repo.clearDemo(); toast("همهٔ داده‌های نمونه حذف شد") }

    // Backup
    fun exportTo(uri: Uri, password: String?) = io {
        runCatching {
            val text = BackupCodec.encode(repo.snapshot(), password)
            getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
            repo.settings.update { it.copy(lastBackupAt = System.currentTimeMillis()) }
        }.onSuccess { toast(if (password.isNullOrEmpty()) "پشتیبان ذخیره شد" else "پشتیبان رمزدار ذخیره شد") }
            .onFailure { toast("ذخیرهٔ پشتیبان ناموفق بود: ${it.message}") }
    }

    fun readBackup(uri: Uri, password: String?, onResult: (Result<BackupData>, Boolean) -> Unit) = io {
        val res = runCatching {
            val text = getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
            val enc = BackupCodec.isEncrypted(text)
            if (enc && password.isNullOrEmpty()) { withContext(Dispatchers.Main) { onResult(Result.failure(BackupException("NEED_PASSWORD")), true) }; return@io }
            BackupCodec.decode(text, password)
        }
        withContext(Dispatchers.Main) { onResult(res, false) }
    }

    fun restore(data: BackupData) = io {
        runCatching { repo.restore(data) }
            .onSuccess { toast("بازیابی انجام شد. نسخهٔ قبلی هم خودکار ذخیره شد.") }
            .onFailure { toast("بازیابی ناموفق بود: ${it.message}") }
    }
    fun mergeBackup(data: BackupData) = io {
        runCatching { repo.merge(data) }
            .onSuccess { toast("اطلاعات فایل به داده‌های فعلی اضافه شد. چیزی پاک نشد.") }
            .onFailure { toast("افزودن ناموفق بود: ${it.message}") }
    }
    fun shareBackup(password: String?) = io {
        runCatching {
            val dir = java.io.File(getApplication<Application>().cacheDir, "share").apply { mkdirs() }
            val f = java.io.File(dir, "RADAR-backup-${System.currentTimeMillis()}.json")
            f.writeText(com.kasbokar.radar.core.BackupCodec.encode(repo.snapshot(), password))
            val uri = androidx.core.content.FileProvider.getUriForFile(getApplication(), getApplication<Application>().packageName + ".files", f)
            withContext(Dispatchers.Main) {
                val i = android.content.Intent(android.content.Intent.ACTION_SEND).setType("application/json").putExtra(android.content.Intent.EXTRA_STREAM, uri).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                getApplication<Application>().startActivity(android.content.Intent.createChooser(i, "اشتراک پشتیبان RADAR").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }.onFailure { toast("اشتراک ناموفق بود: ${it.message}") }
    }

    fun localBackups() = repo.backupDir().listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
    fun manualLocalBackup() = io { repo.autoBackup("manual"); toast("نسخهٔ پشتیبان داخلی ساخته شد") }
    fun restoreLocal(f: java.io.File) = io {
        runCatching { repo.restore(BackupCodec.decode(f.readText())) }
            .onSuccess { toast("بازیابی از نسخهٔ داخلی انجام شد") }.onFailure { toast("ناموفق: ${it.message}") }
    }

    // ---- RADAR Research ----
    fun startResearch(projectId: Long?, type: String, question: String = "", focus: String = "", force: Boolean = false,
                      onDuplicate: (Long) -> Unit = {}, onDone: (Long?) -> Unit = {}) {
        val key = projectId ?: 0L
        if (researchJobs[key]?.isActive == true) { toast("یک تحقیق برای این پروژه در حال انجام است"); return }
        val job = viewModelScope.launch(Dispatchers.IO) {
            try {
                when (val r = research.start(projectId, type, question, focus, force = force)) {
                    is com.kasbokar.radar.research.StartOutcome.Duplicate -> withContext(Dispatchers.Main) { onDuplicate(r.existingRunId) }
                    is com.kasbokar.radar.research.StartOutcome.Finished -> {
                        toast(if (r.status == ResearchStatus.DONE) "تحقیق تمام شد" else "تحقیق با نتیجهٔ ناقص تمام شد")
                        withContext(Dispatchers.Main) { onDone(r.runId) }
                    }
                    is com.kasbokar.radar.research.StartOutcome.Failed -> { toast(r.message); withContext(Dispatchers.Main) { onDone(r.runId) } }
                }
            } finally {
                researchJobs.remove(key); researchRunning.value = researchJobs.keys.toSet()
            }
        }
        researchJobs[key] = job; researchRunning.value = researchJobs.keys.toSet()
    }
    suspend fun researchDuplicate(projectId: Long?, type: String, question: String, focus: String): Long? =
        withContext(Dispatchers.IO) { research.findDuplicate(projectId, type, question, focus)?.id }
    fun cancelResearch(projectId: Long?) { researchJobs[projectId ?: 0L]?.cancel(); toast("تحقیق لغو شد") }
    fun retryResearch(run: ResearchRun, onDone: (Long?) -> Unit = {}) = startResearch(run.projectId, run.type, run.question, run.focus, force = true, onDone = onDone)
    suspend fun researchPreview(projectId: Long?, type: String, question: String, focus: String) =
        withContext(Dispatchers.IO) { research.buildRequest(projectId, type, question, focus) }
    fun deleteResearch(id: Long) = io { research.deleteResearch(id); toast("تحقیق حذف شد (پروژه و کارها دست نخوردند)") }
    fun syncResearch(quiet: Boolean = true) = io {
        val note = research.syncNow()
        researchCanSync.value = note == null && researchTokens.has()
        researchSyncNote.value = note
        if (!quiet && note != null) toast(note)
    }
    fun toggleFollow(run: ResearchRun) = io {
        val on = !run.followed
        research.setFollowed(run.id, on)
        toast(if (on) "این موضوع دنبال می‌شود؛ هفته‌ای یک بار اگر چیز تازه‌ای باشد خبر می‌دهی." else "دیگر دنبال نمی‌شود")
    }
    fun deleteFinding(id: Long) = io { research.deleteFinding(id); toast("یافته حذف شد") }
    fun askFollowup(runId: Long, question: String, onDone: (String?) -> Unit = {}) = io {
        val (qa, err) = research.askFollowup(runId, question)
        withContext(Dispatchers.Main) {
            if (err != null) { toast(err); onDone(null) } else { onDone(qa?.answer) }
        }
    }
    fun prepareResearchTasks(ids: List<Long>, onDrafts: (List<com.kasbokar.radar.research.TaskDraft>) -> Unit) = io {
        val d = research.prepareTasks(ids); withContext(Dispatchers.Main) { onDrafts(d) }
    }
    fun commitResearchTasks(drafts: List<com.kasbokar.radar.research.TaskDraft>) = io {
        val ids = research.commitTasks(drafts); toast("${com.kasbokar.radar.core.Fa.num(ids.size.toLong())} کار ساخته شد")
    }
    fun findingToNotes(id: Long) = io { research.addFindingToNotes(id); toast("به یادداشت‌ها اضافه شد") }
    fun sourceToNotes(s: ResearchSource) = io { research.addSourceToNotes(s); toast("منبع در حافظه ذخیره شد") }
    fun editFinding(id: Long, title: String, detail: String, action: String) = io { research.editFinding(id, title, detail, action); toast("ویرایش شد") }
    fun rejectFinding(id: Long, rejected: Boolean) = io { research.rejectFinding(id, rejected) }
    fun toggleSourceSaved(s: ResearchSource) = io { research.toggleSaved(s) }
    fun toggleSourceFavorite(s: ResearchSource) = io { research.toggleFavorite(s) }
    fun setResearchToken(t: String): Boolean {
        if (!com.kasbokar.radar.research.ResearchTokenStore.looksValid(t)) return false
        researchTokens.set(t); researchPaired.value = true; researchCanSync.value = false; researchSyncNote.value = "برای همگام‌سازی با گوگل وارد شو"; toast("کد اتصال ذخیره شد"); return true
    }
    /** 1.4.0: token handed back by the site's Google sign-in (radar://research-login?token=...). */
    fun loginWithResearchToken(t: String) {
        if (!com.kasbokar.radar.research.ResearchTokenStore.looksValid(t)) { toast("ورود ناموفق بود؛ دوباره «ورود با گوگل» را بزن."); return }
        researchTokens.set(t); researchPaired.value = true
        updateSettings { it.copy(researchEnabled = true) }
        toast("ورود با گوگل انجام شد ✅")
    }
    fun clearResearchToken() { researchTokens.clear(); researchPaired.value = false; researchCanSync.value = false; researchSyncNote.value = null; toast("اتصال تحقیق قطع شد") }
    fun checkResearchServer(onResult: (com.kasbokar.radar.research.RResult<com.kasbokar.radar.research.RStatus>) -> Unit) = io {
        val r = research.checkServer(); withContext(Dispatchers.Main) { onResult(r) }
    }
}
