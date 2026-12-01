package com.kasbokar.radar.research

import android.content.Context
import androidx.room.withTransaction
import com.kasbokar.radar.backup.SecretBox
import com.kasbokar.radar.data.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import java.security.MessageDigest

/** Pairing code storage: Keystore-encrypted (same SecretBox as the auto-backup passphrase). Never in backups/exports. */
class ResearchTokenStore(ctx: Context, private val box: SecretBox) {
    private val sp = ctx.getSharedPreferences("radar_secure", Context.MODE_PRIVATE)
    fun has(): Boolean = sp.contains("researchToken")
    fun set(token: String) { sp.edit().putString("researchToken", box.seal(token.trim().toByteArray(Charsets.UTF_8))).apply() }
    fun get(): String? = sp.getString("researchToken", null)?.let { runCatching { String(box.open(it), Charsets.UTF_8) }.getOrNull() }
    fun clear() { sp.edit().remove("researchToken").apply() }

    companion object {
        /** Shape check only (the server verifies the signature). */
        fun looksValid(t: String) = Regex("^rr1\\.[A-Za-z0-9_-]{20,600}\\.[A-Za-z0-9_-]{20,100}$").matches(t.trim())
    }
}

/** What the user lets RADAR send, built from ONE project. Finance and anything else are never included. */
data class SendChoice(val description: Boolean, val goal: Boolean, val tasks: Boolean, val blocker: Boolean)

object ResearchRequestBuilder {
    private val strList = ListSerializer(String.serializer())

    fun stageOf(p: Project): String? = runCatching { com.kasbokar.radar.core.decodeChecklist(p.stagesJson).firstOrNull { !it.done }?.title }.getOrNull()

    fun build(
        type: String, project: Project?, tasks: List<Task>, choice: SendChoice,
        question: String = "", focus: String = "", knownUrls: List<String> = emptyList(), freeTitle: String = "",
    ): RRequest {
        val title = (project?.name ?: freeTitle.ifBlank { question.ifBlank { focus } }).trim().take(160)
        val openTasks = if (choice.tasks) tasks.filter { it.status != TaskStatus.DONE && !it.archived }.sortedByDescending { it.priority }.take(5).map { it.title.take(160) } else emptyList()
        return RRequest(
            type = type,
            context = RContext(
                title = title,
                description = project?.description?.takeIf { choice.description && it.isNotBlank() }?.take(800),
                goal = project?.goal?.takeIf { choice.goal && it.isNotBlank() }?.take(400),
                stage = project?.let { stageOf(it) }?.take(80),
                status = project?.status,
                tasks = openTasks.ifEmpty { null },
                constraints = project?.blocker?.takeIf { choice.blocker && it.isNotBlank() }?.take(400),
                question = question.trim().take(500).ifBlank { null },
                focus = focus.trim().take(400).ifBlank { null },
                knownUrls = if (type == RType.UPDATE) knownUrls.take(60).ifEmpty { null } else null,
            ),
        )
    }

    /** Human-readable preview of exactly what leaves the phone. */
    fun preview(r: RRequest): List<Pair<String, String>> = buildList {
        val c = r.context
        add("نوع" to RType.label(r.type)); add("عنوان" to c.title)
        c.goal?.let { add("هدف" to it) }; c.description?.let { add("توضیح" to it) }; c.stage?.let { add("مرحله" to it) }
        c.status?.let { add("وضعیت" to ProjectStatus.label(it)) }; c.tasks?.let { add("کارهای باز" to it.joinToString("، ")) }
        c.constraints?.let { add("محدودیت/مانع" to it) }; c.question?.let { add("سؤال" to it) }; c.focus?.let { add("تمرکز" to it) }
        c.knownUrls?.let { add("لینک‌های قبلی (برای حذف تکرار)" to "${it.size} لینک") }
    }

    fun fingerprint(projectId: Long?, type: String, question: String, focus: String): String {
        val raw = "${projectId ?: 0}|$type|${question.trim().lowercase()}|${focus.trim().lowercase()}"
        return MessageDigest.getInstance("SHA-256").digest(raw.toByteArray()).joinToString("") { "%02x".format(it) }.take(32)
    }

    fun encodeList(l: List<String>) = ResearchJson.encodeToString(strList, l)
    fun decodeList(s: String): List<String> = runCatching { ResearchJson.decodeFromString(strList, s) }.getOrDefault(emptyList())
}

sealed class StartOutcome {
    data class Finished(val runId: Long, val status: String) : StartOutcome()
    data class Failed(val runId: Long?, val kind: RFail, val message: String) : StartOutcome()
    data class Duplicate(val existingRunId: Long) : StartOutcome()
}

data class TaskDraft(val findingId: Long, val title: String, val description: String, val projectId: Long?)

/**
 * RADAR Research logic. Network goes through [client] only; everything else is local Room work.
 * Never deletes or rewrites projects/tasks; tasks are only created by [commitTasks] after the user confirmed drafts.
 */
class ResearchService(
    private val repo: Repo,
    private val client: ResearchClient,
    private val tokens: ResearchTokenStore,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    private val dao get() = repo.dao
    companion object {
        const val DUPLICATE_WINDOW_MS = 24 * 3600 * 1000L
        const val STALE_RUNNING_MS = 5 * 60 * 1000L
    }

    suspend fun checkServer(): RResult<RStatus> {
        val s = repo.settings.state.value
        if (!s.researchEnabled) return RResult.Fail(RFail.DISABLED, failText(RFail.DISABLED))
        return client.status(s.researchServer, tokens.get())
    }

    /** Runs left RUNNING by a killed app become FAILED (retryable) so nothing hangs forever. */
    suspend fun recoverStale(): Int = dao.failStaleResearch(now() - STALE_RUNNING_MS, now(), "اپ در میانهٔ تحقیق بسته شد. دوباره تلاش کن.")

    suspend fun findDuplicate(projectId: Long?, type: String, question: String, focus: String): ResearchRun? {
        if (type == RType.UPDATE) return null
        val fp = ResearchRequestBuilder.fingerprint(projectId, type, question, focus)
        val since = now() - DUPLICATE_WINDOW_MS
        return dao.allResearch().firstOrNull { it.fingerprint == fp && it.createdAt >= since && (it.status == ResearchStatus.DONE || it.status == ResearchStatus.PARTIAL) }
    }

    suspend fun buildRequest(projectId: Long?, type: String, question: String, focus: String, freeTitle: String = ""): RRequest {
        val s = repo.settings.state.value
        val p = projectId?.let { dao.project(it) }
        val tasks = if (p != null) dao.allTasks().filter { it.projectId == p.id } else emptyList()
        val known = if (p != null && type == RType.UPDATE) dao.knownSourceUrls(p.id).distinct() else emptyList()
        return ResearchRequestBuilder.build(type, p, tasks, SendChoice(s.researchSendDescription, s.researchSendGoal, s.researchSendTasks, s.researchSendBlocker), question, focus, known, freeTitle)
    }

    /**
     * Starts and completes one research. [force] skips the 24h duplicate guard. Cancellation (coroutine cancel)
     * marks the run CANCELLED. Results that arrived are saved even when the server reports a partial result.
     */
    suspend fun start(projectId: Long?, type: String, question: String = "", focus: String = "", taskId: Long? = null, force: Boolean = false, request: RRequest? = null): StartOutcome {
        val s = repo.settings.state.value
        if (!s.researchEnabled) return StartOutcome.Failed(null, RFail.DISABLED, failText(RFail.DISABLED))
        val token = tokens.get()
        if (token.isNullOrBlank()) return StartOutcome.Failed(null, RFail.NEEDS_SETUP, failText(RFail.NEEDS_SETUP))
        if (!force) findDuplicate(projectId, type, question, focus)?.let { return StartOutcome.Duplicate(it.id) }
        if (projectId != null && dao.researchForProject(projectId).any { it.status == ResearchStatus.RUNNING && it.createdAt >= now() - STALE_RUNNING_MS })
            return StartOutcome.Failed(null, RFail.BUSY, failText(RFail.BUSY))
        val req = request ?: buildRequest(projectId, type, question, focus)
        if (req.context.title.length < 2) return StartOutcome.Failed(null, RFail.BAD_RESPONSE, "عنوان پروژه خیلی کوتاه است.")
        val runId = dao.insertResearch(ResearchRun(
            projectId = projectId, taskId = taskId, type = type, question = question.trim(), focus = focus.trim(),
            sentJson = ResearchJson.encodeToString(RRequest.serializer(), req),
            fingerprint = ResearchRequestBuilder.fingerprint(projectId, type, question, focus), createdAt = now(),
        ))
        val result = try {
            client.run(s.researchServer, token, req)
        } catch (e: CancellationException) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) {
                dao.research(runId)?.let { dao.updateResearch(it.copy(status = ResearchStatus.CANCELLED, error = failText(RFail.CANCELLED), finishedAt = now())) }
            }
            throw e
        } catch (e: Exception) {
            RResult.Fail(RFail.SERVER, failText(RFail.SERVER))
        }
        val run = dao.research(runId)!!
        return when (result) {
            is RResult.Fail -> {
                dao.updateResearch(run.copy(status = if (result.kind == RFail.CANCELLED) ResearchStatus.CANCELLED else ResearchStatus.FAILED, error = result.message, finishedAt = now()))
                StartOutcome.Failed(runId, result.kind, result.message)
            }
            is RResult.Ok -> {
                val status = save(run, result.value)
                runCatching { syncNow() }
                StartOutcome.Finished(runId, status)
            }
        }
    }

    private suspend fun save(run: ResearchRun, r: RResponse): String {
        val byId = r.sources.associateBy { it.id }
        val status = if (r.status == "ok") ResearchStatus.DONE else ResearchStatus.PARTIAL
        repo.db.withTransaction {
            dao.insertSources(r.sources.map {
                ResearchSource(
                    researchId = run.id, projectId = run.projectId, ref = it.id.take(8), url = it.url, title = it.title, snippet = it.snippet.take(800),
                    sourceType = it.type.take(20), lang = it.lang.take(8), date = it.date.orEmpty().take(40), category = it.category.take(20),
                    relevance = it.relevance, why = it.why.take(600), takeaway = it.takeaway.take(800), howToUse = it.howToUse.take(600), createdAt = now(),
                )
            })
            dao.insertFindings(r.findings.map { f ->
                ResearchFinding(
                    researchId = run.id, projectId = run.projectId, category = f.category.take(20), title = f.title, detail = f.detail.take(1200),
                    action = f.action.take(300), sourceUrlsJson = ResearchRequestBuilder.encodeList(f.sourceIds.mapNotNull { byId[it]?.url }), createdAt = now(),
                )
            })
            val sid = run.syncId.ifBlank { java.util.UUID.randomUUID().toString().replace("-", "") }
            dao.updateResearch(run.copy(
                status = status, queriesJson = ResearchRequestBuilder.encodeList(r.queries.take(12)), summary = r.summary.take(3000),
                pathJson = ResearchRequestBuilder.encodeList(r.path.take(12)), contradictionsJson = ResearchRequestBuilder.encodeList(r.contradictions.take(10)),
                warningsJson = ResearchRequestBuilder.encodeList(r.warnings.take(10)), sourceCount = r.sources.size, finishedAt = now(), error = "",
                directAnswer = r.directAnswer.take(800), confidence = r.confidence.take(20), confidenceReason = r.confidenceReason.take(300),
                followUpsJson = ResearchRequestBuilder.encodeList(r.followUps.take(4)),
                syncId = sid, syncUpdatedAt = now(),
            ))
        }
        return status
    }


    /** Pull missing reports and upload new ones. Google-login only. Returns a Persian note if sync is unavailable. */
    suspend fun syncNow(): String? {
        val s = repo.settings.state.value
        if (!s.researchEnabled) return null
        val token = tokens.get() ?: return "برای همگام‌سازی با گوگل وارد شو"
        when (val st = client.status(s.researchServer, token)) {
            is RResult.Fail -> return null
            is RResult.Ok -> if (!st.value.sync) return "برای همگام‌سازی با گوگل وارد شو"
        }
        val remote = when (val r = client.syncGet(s.researchServer, token)) {
            is RResult.Fail -> return r.message
            is RResult.Ok -> r.value
        }
        for (item in remote.items) importRemote(item)
        val remoteById = remote.items.associateBy { it.id }
        val toPush = mutableListOf<RSyncItem>()
        for (run in dao.allResearch().filter { it.status == ResearchStatus.DONE || it.status == ResearchStatus.PARTIAL }) {
            val packed = pack(run) ?: continue
            val rem = remoteById[packed.id]
            if (rem == null || packed.updatedAt > rem.updatedAt) toPush += packed
        }
        if (toPush.isNotEmpty()) client.syncPush(s.researchServer, token, RSyncPush(items = toPush.take(40)))
        return null
    }

    private suspend fun pack(run: ResearchRun): RSyncItem? {
        var r = run
        if (r.syncId.isBlank()) {
            r = r.copy(syncId = java.util.UUID.randomUUID().toString().replace("-", ""), syncUpdatedAt = r.finishedAt ?: r.createdAt)
            dao.updateResearch(r)
        }
        val payload = RSyncPayload(
            type = r.type, question = r.question, focus = r.focus, status = r.status,
            summary = r.summary, directAnswer = r.directAnswer, confidence = r.confidence, confidenceReason = r.confidenceReason,
            path = ResearchRequestBuilder.decodeList(r.pathJson), queries = ResearchRequestBuilder.decodeList(r.queriesJson),
            contradictions = ResearchRequestBuilder.decodeList(r.contradictionsJson), warnings = ResearchRequestBuilder.decodeList(r.warningsJson),
            followUps = ResearchRequestBuilder.decodeList(r.followUpsJson),
            sources = dao.sourcesFor(r.id).take(40).map { RSyncSource(it.url, it.title, it.snippet, it.takeaway, it.sourceType, it.why, it.ref, it.category) },
            findings = dao.findingsFor(r.id).take(30).map { RSyncFinding(it.category, it.title, it.detail, it.action) },
            qa = dao.allQa().filter { it.researchId == r.id }.takeLast(20).map { RSyncQa(it.question, it.answer, ResearchRequestBuilder.decodeList(it.suggestionsJson)) },
            createdAt = r.createdAt, finishedAt = r.finishedAt,
        )
        val item = RSyncItem(id = r.syncId, updatedAt = r.syncUpdatedAt.let { if (it == 0L) r.finishedAt ?: r.createdAt else it }, payload = payload)
        val size = ResearchJson.encodeToString(RSyncItem.serializer(), item).length
        if (size > 200 * 1024) return null
        return item
    }

    private suspend fun importRemote(item: RSyncItem) {
        val p = item.payload ?: return
        if (item.id.isBlank()) return
        val existing = dao.runBySyncId(item.id)
        if (existing != null && item.updatedAt <= existing.syncUpdatedAt) return
        repo.db.withTransaction {
            val run = (existing ?: ResearchRun(type = p.type.ifBlank { "question" })).copy(
                type = p.type.ifBlank { existing?.type ?: "question" },
                question = p.question.take(500), focus = p.focus.take(500),
                status = p.status.ifBlank { ResearchStatus.DONE },
                summary = p.summary.take(3000), directAnswer = p.directAnswer.take(800),
                confidence = p.confidence.take(20), confidenceReason = p.confidenceReason.take(300),
                pathJson = ResearchRequestBuilder.encodeList(p.path.take(12)),
                queriesJson = ResearchRequestBuilder.encodeList(p.queries.take(12)),
                contradictionsJson = ResearchRequestBuilder.encodeList(p.contradictions.take(10)),
                warningsJson = ResearchRequestBuilder.encodeList(p.warnings.take(10)),
                followUpsJson = ResearchRequestBuilder.encodeList(p.followUps.take(4)),
                sourceCount = p.sources.size, createdAt = if (p.createdAt > 0) p.createdAt else (existing?.createdAt ?: now()),
                finishedAt = p.finishedAt, error = "",
                syncId = item.id, syncUpdatedAt = item.updatedAt,
                projectId = existing?.projectId, taskId = existing?.taskId, followed = existing?.followed ?: false,
            )
            val rid = if (existing == null) dao.insertResearch(run) else { dao.updateResearch(run); existing.id }
            if (existing != null) { dao.deleteQaFor(rid); dao.deleteFindingsFor(rid); dao.deleteSourcesFor(rid) }
            dao.insertSources(p.sources.mapNotNull { src ->
                val url = ResearchUrls.safeHttps(src.url) ?: return@mapNotNull null
                ResearchSource(researchId = rid, url = url, title = src.title.take(200), snippet = src.snippet.take(800),
                    takeaway = src.takeaway.take(800), sourceType = src.sourceType.take(20), why = src.why.take(600),
                    ref = src.ref.take(8), category = src.category.take(20), createdAt = now())
            })
            dao.insertFindings(p.findings.map { f ->
                ResearchFinding(researchId = rid, category = f.category.take(20), title = f.title.take(200), detail = f.detail.take(1200), action = f.action.take(300), createdAt = now())
            })
            p.qa.forEach { q ->
                dao.insertQa(ResearchQa(researchId = rid, question = q.question.take(500), answer = q.answer.take(2000), suggestionsJson = ResearchRequestBuilder.encodeList(q.suggestions), createdAt = now()))
            }
        }
    }

    /** Deletes one research and its sources/findings only. Projects, tasks and notes made from it stay. */
    suspend fun deleteResearch(id: Long) = repo.db.withTransaction {
        dao.deleteQaFor(id); dao.deleteFindingsFor(id); dao.deleteSourcesFor(id); dao.deleteResearchRow(id)
    }

    suspend fun deleteFinding(id: Long) = dao.deleteFindingRow(id)

    /** Step 1 (no writes): drafts the user reviews/edits in a confirmation dialog. */
    suspend fun prepareTasks(findingIds: List<Long>): List<TaskDraft> = findingIds.distinct().mapNotNull { dao.finding(it) }
        .filter { it.status != FindingStatus.TASKED && it.status != FindingStatus.REJECTED }
        .map { f ->
            val urls = ResearchRequestBuilder.decodeList(f.sourceUrlsJson)
            val desc = buildString {
                if (f.detail.isNotBlank()) append(f.detail)
                if (urls.isNotEmpty()) { if (isNotEmpty()) append("\n\n"); append("منبع: "); append(urls.joinToString("\n")) }
                if (isNotEmpty()) append("\n"); append("از تحقیق رادار")
            }
            TaskDraft(f.id, (f.action.ifBlank { f.title }).take(200), desc.take(2000), f.projectId)
        }

    /** Step 2: called only after the user confirmed. Returns created task ids. */
    suspend fun commitTasks(drafts: List<TaskDraft>): List<Long> = drafts.filter { it.title.isNotBlank() }.map { d ->
        val taskId = repo.saveTask(Task(title = d.title.trim(), description = d.description, projectId = d.projectId))
        dao.finding(d.findingId)?.let { dao.updateFinding(it.copy(status = FindingStatus.TASKED, taskId = taskId)) }
        taskId
    }

    suspend fun addFindingToNotes(id: Long): Long? {
        val f = dao.finding(id) ?: return null
        val urls = ResearchRequestBuilder.decodeList(f.sourceUrlsJson)
        val memId = repo.saveMemory(MemoryItem(title = f.title, body = listOf(f.detail, f.action).filter { it.isNotBlank() }.joinToString("\n\n"),
            type = MemType.LEARN, url = urls.firstOrNull().orEmpty(), tags = "تحقیق", projectId = f.projectId))
        if (f.status == FindingStatus.NEW) dao.updateFinding(f.copy(status = FindingStatus.NOTED))
        return memId
    }

    suspend fun addSourceToNotes(s: ResearchSource): Long = repo.saveMemory(MemoryItem(
        title = s.title.take(200), body = listOf(s.takeaway, s.howToUse).filter { it.isNotBlank() }.joinToString("\n\n"),
        type = MemType.LINK, url = ResearchUrls.safeHttps(s.url).orEmpty(), tags = "تحقیق", projectId = s.projectId,
    ))

    suspend fun editFinding(id: Long, title: String, detail: String, action: String) {
        val f = dao.finding(id) ?: return
        dao.updateFinding(f.copy(title = title.trim().take(200).ifBlank { f.title }, detail = detail.take(1200), action = action.take(300), edited = true))
    }

    suspend fun rejectFinding(id: Long, rejected: Boolean = true) {
        val f = dao.finding(id) ?: return
        dao.updateFinding(f.copy(status = if (rejected) FindingStatus.REJECTED else FindingStatus.NEW))
    }

    suspend fun setFollowed(id: Long, on: Boolean) {
        val r = dao.research(id) ?: return
        dao.updateResearch(r.copy(followed = on))
    }

    /** Weekly refresh of followed topics. Returns titles that had new sources (for notifications). */
    suspend fun refreshFollowed(): List<Pair<String, Int>> {
        val out = mutableListOf<Pair<String, Int>>()
        for (run in dao.followedRuns()) {
            val old = dao.sourcesFor(run.id).map { it.url }.toSet()
            when (val r = start(run.projectId, "quick", run.question, run.focus, force = true)) {
                is StartOutcome.Finished -> {
                    val nid = r.runId
                    val added = dao.sourcesFor(nid).map { it.url }.toSet() - old
                    dao.updateResearch(run.copy(followed = false))
                    dao.research(nid)?.let { dao.updateResearch(it.copy(followed = true)) }
                    if (added.isNotEmpty()) out += (run.question.ifBlank { run.focus }.ifBlank { "تحقیق" } to added.size)
                }
                else -> { /* quota or failure: leave the follow in place */ }
            }
        }
        return out
    }

    suspend fun toggleSaved(s: ResearchSource) = dao.updateSource(s.copy(saved = !s.saved))
    suspend fun toggleFavorite(s: ResearchSource) = dao.updateSource(s.copy(favorite = !s.favorite, saved = s.saved || !s.favorite))
    suspend fun askFollowup(runId: Long, question: String): Pair<ResearchQa?, String?> {
        val s = repo.settings.state.value
        if (!s.researchEnabled) return null to failText(RFail.DISABLED)
        val token = tokens.get()
        if (token.isNullOrBlank()) return null to failText(RFail.NEEDS_SETUP)
        val run = dao.research(runId) ?: return null to "این تحقیق پیدا نشد."
        val sources = dao.sourcesFor(runId)
        val findings = dao.findingsFor(runId)
        val history = dao.allQa().filter { it.researchId == runId }.takeLast(4)
        val req = RFollowupRequest(
            question = question.trim().take(500),
            report = RFollowupReport(
                title = run.question.ifBlank { run.focus }.take(160),
                summary = run.summary.take(1500),
                directAnswer = run.directAnswer.take(800),
                sources = sources.take(16).map { RFollowupSource(it.ref.ifBlank { "S${it.id}" }.take(8), it.title.take(200), it.takeaway.take(400), it.snippet.take(300)) },
                findings = findings.take(10).map { RFollowupFinding(it.title.take(200), it.detail.take(400)) },
                history = history.map { RFollowupTurn(it.question.take(400), it.answer.take(600)) },
            ),
        )
        return when (val r = client.followup(s.researchServer, token, req)) {
            is RResult.Fail -> null to r.message
            is RResult.Ok -> {
                val qa = ResearchQa(researchId = runId, question = question.trim().take(500), answer = r.value.answer.take(2000),
                    sourceRefsJson = ResearchRequestBuilder.encodeList(r.value.sourceIds), suggestionsJson = ResearchRequestBuilder.encodeList(r.value.suggestions), createdAt = now())
                val id = dao.insertQa(qa)
                dao.updateResearch(run.copy(syncUpdatedAt = now()))
                qa.copy(id = id) to null
            }
        }
    }
}


/** Swappable for tests (a fake client/box); production uses HTTPS + Android Keystore. */
object ResearchDeps {
    @Volatile var clientFactory: () -> ResearchClient = { HttpResearchClient() }
    @Volatile var boxFactory: () -> SecretBox = { com.kasbokar.radar.backup.KeystoreSecretBox("radar_research_v1") }
}
