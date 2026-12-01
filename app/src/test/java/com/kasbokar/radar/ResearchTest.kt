package com.kasbokar.radar

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kasbokar.radar.backup.SecretBox
import com.kasbokar.radar.core.BackupCodec
import com.kasbokar.radar.data.*
import com.kasbokar.radar.research.*
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** RADAR Research: persistence, project link, confirmation, URL safety, failures, duplicate guard and backup — with a fake client (no network). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ResearchTest {
    private val app = ApplicationProvider.getApplicationContext<RadarApp>()
    private lateinit var db: RadarDb
    private lateinit var repo: Repo
    private lateinit var tokens: ResearchTokenStore
    private val client = FakeClient()
    private lateinit var svc: ResearchService

    @OptIn(ExperimentalEncodingApi::class)
    private class FakeBox : SecretBox {
        override fun seal(plain: ByteArray) = Base64.encode(plain.map { (it.toInt() xor 0x33).toByte() }.toByteArray())
        override fun open(sealed: String) = Base64.decode(sealed).map { (it.toInt() xor 0x33).toByte() }.toByteArray()
    }

    class FakeClient : ResearchClient {
        val requests = mutableListOf<RRequest>()
        var next: suspend (RRequest) -> RResult<RResponse> = { RResult.Ok(sample()) }
        override suspend fun status(server: String, token: String?) = RResult.Ok(RStatus(configured = true, paired = token != null))
        override suspend fun run(server: String, token: String, request: RRequest): RResult<RResponse> { requests += request; return next(request) }
        override suspend fun followup(server: String, token: String, request: RFollowupRequest): RResult<RFollowupResponse> = RResult.Ok(RFollowupResponse(answer = "از منابع همین گزارش.", suggestions = listOf("قدم بعدی چیست؟")))
        override suspend fun syncGet(server: String, token: String) = RResult.Ok(RSyncList(sync = false))
        override suspend fun syncPush(server: String, token: String, request: RSyncPush) = RResult.Ok(RSyncPushResult(sync = false))
    }

    companion object {
        const val TOKEN = "rr1.eyJ2IjoxLCJhdWQiOiJyYWRhci1yZXNlYXJjaCJ9AAAA.c2lnbmF0dXJlLXNpZ25hdHVyZS0xMjM0NTY3OA"
        fun sample(status: String = "ok") = RResponse(
            status = status, queries = listOf("q1", "q2"), summary = "خلاصهٔ آزمایشی", path = listOf("قدم ۱", "قدم ۲"),
            sources = listOf(
                RSource(id = "S1", url = "https://example.com/guide", title = "Guide", category = "learning", relevance = 90, lang = "en"),
                RSource(id = "S2", url = "https://example.org/tool", title = "Tool", category = "tools", relevance = 70, lang = "fa"),
            ),
            findings = listOf(
                RFinding(category = "actions", title = "شروع با نسخهٔ ساده", detail = "جزئیات", action = "ساخت نمونهٔ اولیه", sourceIds = listOf("S1")),
                RFinding(category = "tools", title = "ابزار پیشنهادی", detail = "", action = "", sourceIds = listOf("S2")),
            ),
        )
    }

    @Before fun setUp() {
        db = Room.inMemoryDatabaseBuilder(app, RadarDb::class.java).allowMainThreadQueries().build()
        repo = Repo(app, db, app.repo.settings)
        app.repo.settings.update { it.copy(researchEnabled = true, researchSendDescription = true, researchSendGoal = true, researchSendTasks = true, researchSendBlocker = false) }
        tokens = ResearchTokenStore(app, FakeBox()).also { it.clear() }
        svc = ResearchService(repo, client, tokens)
    }
    @After fun tearDown() { db.close(); tokens.clear() }

    private suspend fun project(): Long {
        val pid = repo.saveProject(Project(name = "اپ نمونه", description = "توضیح پروژه", goal = "۱۰ کاربر", blocker = "مانع خصوصی"))
        repo.saveTask(Task(title = "کار باز", projectId = pid))
        repo.saveFinance(FinanceRecord(kind = FinKind.INCOME, title = "درآمد محرمانه", amount = 98_765_432, projectId = pid))
        return pid
    }

    @Test fun needsSetupWithoutPairingAndNoFakeResults() = runBlocking {
        val pid = project()
        val r = svc.start(pid, RType.INITIAL)
        assertTrue(r is StartOutcome.Failed && r.kind == RFail.NEEDS_SETUP)
        assertTrue(client.requests.isEmpty()); assertTrue(db.dao().allResearch().isEmpty())
    }

    @Test fun disabledSendsNothing() = runBlocking {
        tokens.set(TOKEN); app.repo.settings.update { it.copy(researchEnabled = false) }
        val r = svc.start(project(), RType.INITIAL)
        assertTrue(r is StartOutcome.Failed && r.kind == RFail.DISABLED); assertTrue(client.requests.isEmpty())
    }

    @Test fun successPersistsLinkedToProjectAndSendsMinimalText() = runBlocking {
        tokens.set(TOKEN); val pid = project()
        val r = svc.start(pid, RType.INITIAL)
        assertTrue(r is StartOutcome.Finished && r.status == ResearchStatus.DONE)
        val run = db.dao().allResearch().single()
        assertEquals(pid, run.projectId); assertEquals(2, run.sourceCount); assertEquals("خلاصهٔ آزمایشی", run.summary)
        assertTrue(db.dao().sourcesFor(run.id).all { it.projectId == pid })
        val f = db.dao().findingsFor(run.id)
        assertEquals(listOf("https://example.com/guide"), ResearchRequestBuilder.decodeList(f.first().sourceUrlsJson))
        // privacy: no finance, blocker off by default, nothing but project text
        val sent = ResearchJson.encodeToString(RRequest.serializer(), client.requests.single())
        assertFalse(sent.contains("درآمد محرمانه")); assertFalse(sent.contains("98765432")); assertFalse(sent.contains("مانع خصوصی"))
        assertTrue(sent.contains("اپ نمونه") && sent.contains("کار باز"))
        assertEquals(sent, run.sentJson)
        // token is never in the request body
        assertFalse(sent.contains(TOKEN))
    }

    @Test fun togglesRemoveFieldsFromRequest() = runBlocking {
        tokens.set(TOKEN); val pid = project()
        app.repo.settings.update { it.copy(researchSendDescription = false, researchSendGoal = false, researchSendTasks = false) }
        val req = svc.buildRequest(pid, RType.INITIAL, "", "")
        assertNull(req.context.description); assertNull(req.context.goal); assertNull(req.context.tasks); assertNull(req.context.constraints)
        assertEquals("اپ نمونه", req.context.title)
    }

    @Test fun duplicateGuardAndForce() = runBlocking {
        tokens.set(TOKEN); val pid = project()
        svc.start(pid, RType.INITIAL)
        val d = svc.start(pid, RType.INITIAL)
        assertTrue(d is StartOutcome.Duplicate)
        assertEquals(1, client.requests.size)
        val f = svc.start(pid, RType.INITIAL, force = true)
        assertTrue(f is StartOutcome.Finished); assertEquals(2, db.dao().allResearch().size)
        // a different question is not a duplicate
        assertTrue(svc.start(pid, RType.QUESTION, question = "چطور بازاریابی کنم؟") is StartOutcome.Finished)
    }

    @Test fun findingToTaskOnlyAfterConfirmation() = runBlocking {
        tokens.set(TOKEN); val pid = project()
        svc.start(pid, RType.INITIAL)
        val before = db.dao().allTasks().size
        val ids = db.dao().allResearchFindings().map { it.id }
        val drafts = svc.prepareTasks(ids)
        assertEquals(2, drafts.size)
        assertEquals("preparing writes nothing", before, db.dao().allTasks().size)
        assertEquals("ساخت نمونهٔ اولیه", drafts.first().title)
        val created = svc.commitTasks(listOf(drafts.first().copy(title = "عنوان ویرایش‌شده")))
        assertEquals(1, created.size); assertEquals(before + 1, db.dao().allTasks().size)
        val t = db.dao().task(created.single())!!
        assertEquals("عنوان ویرایش‌شده", t.title); assertEquals(pid, t.projectId); assertTrue(t.description.contains("https://example.com/guide"))
        assertEquals(FindingStatus.TASKED, db.dao().finding(ids.first())!!.status)
        assertEquals("no second task from the same finding", 1, svc.prepareTasks(ids).size)
    }

    @Test fun notesEditRejectSave() = runBlocking {
        tokens.set(TOKEN); val pid = project()
        svc.start(pid, RType.INITIAL)
        val f = db.dao().allResearchFindings().first()
        val memId = svc.addFindingToNotes(f.id)!!
        assertEquals(pid, db.dao().allMemory().first { it.id == memId }.projectId)
        svc.editFinding(f.id, "عنوان تازه", "متن", "قدم")
        assertTrue(db.dao().finding(f.id)!!.edited)
        svc.rejectFinding(f.id); assertEquals(FindingStatus.REJECTED, db.dao().finding(f.id)!!.status)
        assertTrue(svc.prepareTasks(listOf(f.id)).isEmpty())
        val s = db.dao().allResearchSources().first()
        svc.toggleFavorite(s); val s2 = db.dao().allResearchSources().first { it.id == s.id }
        assertTrue(s2.favorite && s2.saved)
    }

    @Test fun failuresAreStoredAndRetryable() = runBlocking {
        tokens.set(TOKEN); val pid = project()
        for (k in listOf(RFail.OFFLINE, RFail.TIMEOUT, RFail.SERVER, RFail.NOT_CONFIGURED, RFail.DAILY_CAP)) {
            client.next = { RResult.Fail(k, failText(k)) }
            val r = svc.start(pid, RType.INITIAL, force = true)
            assertTrue(r is StartOutcome.Failed && r.kind == k)
        }
        val runs = db.dao().allResearch()
        assertEquals(5, runs.size); assertTrue(runs.all { it.status == ResearchStatus.FAILED && it.error.isNotBlank() })
        assertTrue(db.dao().allResearchSources().isEmpty())
        client.next = { RResult.Ok(sample()) }
        assertTrue(svc.start(pid, RType.INITIAL) is StartOutcome.Finished) // failed runs don't count as duplicates
        assertEquals("projects/tasks untouched", 1, db.dao().allProjects().size)
    }

    @Test fun clientExceptionBecomesFailureNotCrash() = runBlocking {
        tokens.set(TOKEN); val pid = project()
        client.next = { throw IllegalStateException("boom") }
        val r = svc.start(pid, RType.INITIAL)
        assertTrue(r is StartOutcome.Failed); assertEquals(ResearchStatus.FAILED, db.dao().allResearch().single().status)
    }

    @Test fun partialResultIsKept() = runBlocking {
        tokens.set(TOKEN); val pid = project()
        client.next = { RResult.Ok(sample("partial").copy(findings = emptyList(), summary = "")) }
        val r = svc.start(pid, RType.DEEP)
        assertTrue(r is StartOutcome.Finished && r.status == ResearchStatus.PARTIAL)
        assertEquals(2, db.dao().allResearchSources().size)
    }

    @Test fun cancelMarksCancelled() = runBlocking {
        tokens.set(TOKEN); val pid = project()
        val gate = CompletableDeferred<Unit>()
        client.next = { gate.complete(Unit); awaitCancellation() }
        val job = launch(Dispatchers.IO) { svc.start(pid, RType.INITIAL) }
        gate.await(); delay(50); job.cancelAndJoin()
        assertEquals(ResearchStatus.CANCELLED, db.dao().allResearch().single().status)
    }

    @Test fun staleRunningRecoversToFailed() = runBlocking {
        db.dao().insertResearch(ResearchRun(type = "initial", createdAt = System.currentTimeMillis() - 3_600_000))
        assertEquals(1, svc.recoverStale())
        assertEquals(ResearchStatus.FAILED, db.dao().allResearch().single().status)
    }

    @Test fun deleteResearchKeepsProjectTasksAndNotes() = runBlocking {
        tokens.set(TOKEN); val pid = project()
        svc.start(pid, RType.INITIAL)
        val run = db.dao().allResearch().single()
        val drafts = svc.prepareTasks(db.dao().findingsFor(run.id).map { it.id }); svc.commitTasks(drafts)
        svc.addSourceToNotes(db.dao().sourcesFor(run.id).first())
        val tasks = db.dao().allTasks().size; val mem = db.dao().allMemory().size
        svc.deleteResearch(run.id)
        assertTrue(db.dao().allResearch().isEmpty() && db.dao().allResearchSources().isEmpty() && db.dao().allResearchFindings().isEmpty())
        assertEquals(1, db.dao().allProjects().size); assertEquals(tasks, db.dao().allTasks().size); assertEquals(mem, db.dao().allMemory().size)
        assertEquals(1, db.dao().allFinance().size)
    }

    @Test fun updateTypeSendsKnownUrls() = runBlocking {
        tokens.set(TOKEN); val pid = project()
        svc.start(pid, RType.INITIAL)
        svc.start(pid, RType.UPDATE)
        assertEquals(setOf("https://example.com/guide", "https://example.org/tool"), client.requests.last().context.knownUrls!!.toSet())
        assertNull(client.requests.first().context.knownUrls)
    }

    @Test fun backupRoundTripIncludesResearchButNotToken() = runBlocking {
        tokens.set(TOKEN); val pid = project()
        svc.start(pid, RType.INITIAL)
        val snap = repo.snapshot()
        val text = BackupCodec.encode(snap, "pass-1234")
        assertFalse(text.contains(TOKEN))
        val back = BackupCodec.decode(text, "pass-1234")
        assertEquals(1, back.research.size); assertEquals(2, back.researchSources.size); assertEquals(2, back.researchFindings.size)
        val db2 = Room.inMemoryDatabaseBuilder(app, RadarDb::class.java).allowMainThreadQueries().build()
        val repo2 = Repo(app, db2, app.repo.settings)
        repo2.restore(back)
        assertEquals(db.dao().allResearch(), db2.dao().allResearch())
        assertEquals(db.dao().allResearchSources(), db2.dao().allResearchSources())
        assertEquals(db.dao().allResearchFindings(), db2.dao().allResearchFindings())
        assertEquals(pid, db2.dao().allResearch().single().projectId)
        db2.close()
        // an old 1.2.0 backup (no research keys) still decodes
        val old = BackupCodec.decode(BackupCodec.encode(snap.copy(research = emptyList(), researchSources = emptyList(), researchFindings = emptyList())))
        assertTrue(old.research.isEmpty())
    }

    @Test fun tokenStoredEncrypted() {
        tokens.set(TOKEN)
        assertEquals(TOKEN, tokens.get())
        val raw = app.getSharedPreferences("radar_secure", 0).all.values.joinToString()
        assertFalse(raw.contains(TOKEN))
        assertFalse(app.repo.settings.exportMap().values.any { it.contains("rr1.") })
        assertTrue(ResearchTokenStore.looksValid(TOKEN)); assertFalse(ResearchTokenStore.looksValid("hello"))
    }
}

/** Pure parsing / URL validation (JVM). */
class ResearchParseTest {
    @Test fun onlySafeHttpsUrls() {
        assertNotNull(ResearchUrls.safeHttps("https://github.com/a/b"))
        for (bad in listOf("http://example.com", "javascript:alert(1)", "intent://x#Intent;end", "file:///sdcard/a", "https://127.0.0.1/a",
            "https://localhost/a", "https://user:pw@example.com/", "https://nodot/", "", "ftp://example.com"))
            assertNull(bad, ResearchUrls.safeHttps(bad))
        assertEquals("https://kasbokarapp.com", ResearchUrls.safeServer("https://kasbokarapp.com/"))
        assertNull(ResearchUrls.safeServer("http://kasbokarapp.com"))
        assertNull(ResearchUrls.safeServer("https://kasbokarapp.com/?x=1"))
    }

    @Test fun responseDropsUnsafeAndDuplicateSources() {
        val body = """{"v":1,"status":"ok","summary":"s","sources":[
            {"id":"S1","url":"https://example.com/a","title":"A"},
            {"id":"S2","url":"https://example.com/a","title":"dup"},
            {"id":"S3","url":"http://insecure.example.com","title":"B"},
            {"id":"S4","url":"javascript:alert(1)","title":"C"}],
            "findings":[{"title":"F","sourceIds":["S1","S3","S9"]}],"extra":"ignored"}"""
        val r = ResearchParse.response(200, body) as RResult.Ok
        assertEquals(listOf("https://example.com/a"), r.value.sources.map { it.url })
        assertEquals(listOf("S1"), r.value.findings.single().sourceIds)
        assertEquals("ok", r.value.status)
        assertTrue(r.value.warnings.isNotEmpty())
    }

    @Test fun errorMapping() {
        fun kind(code: Int, body: String) = (ResearchParse.httpStatus(code, body) as RResult.Fail).kind
        assertEquals(RFail.NOT_CONFIGURED, kind(503, """{"error":"not_configured"}"""))
        assertEquals(RFail.UNAUTHORIZED, kind(401, """{"error":"unauthorized"}"""))
        assertEquals(RFail.DAILY_CAP, kind(429, """{"error":"daily_cap"}"""))
        assertEquals(RFail.RATE_LIMIT, kind(429, """{"error":"rate_limited"}"""))
        assertEquals(RFail.TIMEOUT, kind(504, "{}"))
        assertEquals(RFail.SERVER, kind(502, "<html>"))
        assertEquals(RFail.NO_RESULTS, (ResearchParse.response(200, """{"v":1,"error":"no_results"}""") as RResult.Fail).kind)
        assertEquals(RFail.BAD_RESPONSE, (ResearchParse.response(200, "not json") as RResult.Fail).kind)
        assertEquals(RFail.NO_RESULTS, (ResearchParse.response(200, """{"v":1,"status":"ok","sources":[]}""") as RResult.Fail).kind)
    }
}
