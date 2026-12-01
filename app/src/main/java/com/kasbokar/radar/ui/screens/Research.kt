@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.kasbokar.radar.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import com.kasbokar.radar.ui.openResearchLink
import com.kasbokar.radar.research.*
import com.kasbokar.radar.ui.*
import kotlinx.coroutines.launch

// ---------------------------------------------------------------- helpers

@Composable
private fun statusColor(s: String): Color = when (s) {
    ResearchStatus.DONE -> P.emerald; ResearchStatus.PARTIAL -> P.amber; ResearchStatus.RUNNING -> P.cyan
    ResearchStatus.CANCELLED -> P.textDim; else -> P.coral
}

@Composable
private fun catColor(c: String): Color = when (c) {
    "path", "actions" -> P.emerald; "learning" -> P.blue; "tools", "methods" -> P.cyan; "github" -> P.violetSoft
    "experience", "similar" -> P.pink; "risks" -> P.coral; "costs" -> P.amber; else -> P.lime
}

private fun whenText(ms: Long) = Jalali.shortDate(Time.date(ms), true) + " • " + Time.clock(ms)

private fun host(url: String) = runCatching { java.net.URI(url).host?.removePrefix("www.") }.getOrNull() ?: url

@Composable
private fun rememberOpenUrl(vm: RadarViewModel): (String) -> Unit {
    val ctx = LocalContext.current
    return { raw ->
        val safe = ResearchUrls.safeHttps(raw)
        if (safe == null) vm.toast("این لینک امن نیست و باز نمی‌شود")
        else if (!openResearchLink(ctx, safe)) vm.toast("مرورگری روی گوشی پیدا نشد")
    }
}

@Composable
private fun SmallAction(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color = P.cyan, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
        Icon(icon, null, tint = color, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp))
        Text(label, color = color, style = MaterialTheme.typography.labelMedium)
    }
}

/** Shown instead of any result when research is off or not paired — never fake results. */
@Composable
fun ResearchSetupBanner(vm: RadarViewModel, nav: NavHostController) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val paired by vm.researchPaired.collectAsStateWithLifecycle()
    if (s.researchEnabled && paired) return
    GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("researchSetup"), accent = P.amber, onClick = { nav.navigate("researchSettings") }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.SettingsSuggest, P.amber, 38.dp, 20.dp); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(if (!s.researchEnabled) "تحقیق خاموش است" else "تحقیق نیاز به راه‌اندازی دارد", style = MaterialTheme.typography.titleSmall, color = P.text)
                Text(if (!s.researchEnabled && paired) "از تنظیمات تحقیق روشنش کن." else "دکمهٔ «ورود با گوگل» پایین را بزن (یا کد اتصال را در تنظیمات تحقیق وارد کن). بار اول مدیر باید تأیید کند.",
                    style = MaterialTheme.typography.bodySmall, color = P.textDim)
            }
            Icon(Icons.Rounded.ChevronLeft, null, tint = P.textFaint)
        }
        if (!paired) {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            Button(onClick = { openGoogleLogin(ctx, vm, s.researchServer) }, shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("googleLoginBanner")) { Text("ورود با گوگل") }
        }
    }
}

/** 1.4.1: opens the site's Google sign-in in the browser; the site sends the person back with radar://research-login. */
fun openGoogleLogin(ctx: android.content.Context, vm: RadarViewModel, server: String?) {
    val safe = ResearchUrls.safeServer(server ?: "") ?: "https://kasbokarapp.com"
    vm.updateSettings { it.copy(researchServer = safe, researchEnabled = true) }
    if (!com.kasbokar.radar.ui.openInChrome(ctx, safe.trimEnd('/') + "/api/radar-login?app=android")) vm.toast("مرورگری برای ورود پیدا نشد.")
}

// ---------------------------------------------------------------- project card

@Composable
fun ProjectResearchCard(vm: RadarViewModel, nav: NavHostController, p: Project) {
    val runs by vm.researchRuns.collectAsStateWithLifecycle()
    val running by vm.researchRunning.collectAsStateWithLifecycle()
    val own = runs.filter { it.projectId == p.id }
    var showNew by remember { mutableStateOf(false) }
    val isRunning = p.id in running
    GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp).testTag("projectResearch"), accent = P.cyan) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.TravelExplore, P.cyan, 38.dp, 20.dp); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("تحقیق رادار", style = MaterialTheme.typography.titleSmall, color = P.text)
                Text(when {
                    isRunning -> "در حال جست‌وجو و تحلیل منابع…"
                    own.isEmpty() -> "منابع، نمونه‌ها، ابزارها و قدم‌های بعدی را از اینترنت پیدا کن"
                    else -> "${Fa.num(own.size)} تحقیق • آخرین: ${RType.label(own.first().type)} (${ResearchStatus.label(own.first().status)})"
                }, style = MaterialTheme.typography.bodySmall, color = P.textDim)
            }
            if (isRunning) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp, color = P.cyan)
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (isRunning) OutlinedButton(onClick = { vm.cancelResearch(p.id) }, shape = RoundedCornerShape(14.dp)) { Text("لغو") }
            else Button(onClick = { showNew = true }, shape = RoundedCornerShape(14.dp)) { Icon(Icons.Rounded.Search, null); Spacer(Modifier.width(6.dp)); Text("تحقیق کن") }
            if (own.isNotEmpty()) OutlinedButton(onClick = { nav.navigate("research/project/${p.id}") }, shape = RoundedCornerShape(14.dp)) { Text("نتیجه‌ها") }
        }
    }
    if (showNew) NewResearchDialog(vm, nav, p.id, onDismiss = { showNew = false })
}

// ---------------------------------------------------------------- new research + send preview

@Composable
fun NewResearchDialog(
    vm: RadarViewModel, nav: NavHostController, projectId: Long?, initialType: String = RType.INITIAL, initialFocus: String = "",
    onDismiss: () -> Unit,
) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val paired by vm.researchPaired.collectAsStateWithLifecycle()
    var type by remember { mutableStateOf(initialType) }
    var question by remember { mutableStateOf("") }
    var focus by remember { mutableStateOf(initialFocus) }
    var step by remember { mutableIntStateOf(0) }
    var preview by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var duplicateOf by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(step, type, question, focus, s.researchSendDescription, s.researchSendGoal, s.researchSendTasks, s.researchSendBlocker) {
        if (step == 1) preview = ResearchRequestBuilder.preview(vm.researchPreview(projectId, type, question, focus))
    }
    val free = projectId == null
    val needsText = free || RType.needsText(type)
    val ready = s.researchEnabled && paired
    fun go(force: Boolean) {
        vm.startResearch(projectId, type, question, focus, force = force,
            onDuplicate = { duplicateOf = it },
            onDone = { id -> if (id != null) nav.navigate("research/$id") })
    }
    if (duplicateOf != null) {
        AlertDialog(
            onDismissRequest = { duplicateOf = null; onDismiss() },
            title = { Text("تحقیق مشابه تازه داری") },
            text = { Text("همین تحقیق در ۲۴ ساعت گذشته انجام شده. برای صرفه‌جویی در سهمیهٔ روزانه، اول همان را ببین.") },
            confirmButton = { TextButton(onClick = { val id = duplicateOf!!; duplicateOf = null; onDismiss(); nav.navigate("research/$id") }) { Text("دیدن نتیجهٔ قبلی") } },
            dismissButton = { TextButton(onClick = { duplicateOf = null; onDismiss(); go(force = true) }) { Text("دوباره انجام بده") } },
        )
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("newResearch"),
        title = { Text(if (step == 0) "تحقیق تازه" else "پیش‌نمایش آنچه فرستاده می‌شود") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (!ready) {
                    Text(if (!s.researchEnabled) failText(RFail.DISABLED) else failText(RFail.NEEDS_SETUP), color = P.amber, style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { onDismiss(); nav.navigate("researchSettings") }) { Text("رفتن به تنظیمات تحقیق") }
                } else if (step == 0) {
                    FieldLabel("نوع تحقیق")
                    ChoiceChips(if (free) RType.ALL - RType.UPDATE else RType.ALL, type, { RType.label(it) }, { type = it }, color = { P.cyan })
                    Text(RType.hint(type), style = MaterialTheme.typography.labelSmall, color = P.textDim)
                    if (needsText) RField(when (type) { RType.PROBLEM -> "مشکل یا خطا چیست؟"; RType.COMPARE -> "چه چیزهایی را مقایسه کنم؟"; else -> if (free) "موضوع تحقیق (هر چیزی)" else "سؤالت را بنویس" },
                        question, { question = it.take(500) }, singleLine = false, minLines = 2)
                    RField("تمرکز (اختیاری)", focus, { focus = it.take(400) }, placeholder = "مثلاً: با بودجهٔ کم، مناسب ایران")
                } else {
                    preview.forEach { (k, v) -> KeyValue(k, v) }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp), color = P.border)
                    if (!free) {
                    Text("چه چیزهایی از پروژه فرستاده شود؟", style = MaterialTheme.typography.labelLarge, color = P.text)
                    SendToggle("توضیح پروژه", s.researchSendDescription) { v -> vm.updateSettings { it.copy(researchSendDescription = v) } }
                    SendToggle("هدف", s.researchSendGoal) { v -> vm.updateSettings { it.copy(researchSendGoal = v) } }
                    SendToggle("عنوان کارهای باز (حداکثر ۵)", s.researchSendTasks) { v -> vm.updateSettings { it.copy(researchSendTasks = v) } }
                    SendToggle("مانع/محدودیت", s.researchSendBlocker) { v -> vm.updateSettings { it.copy(researchSendBlocker = v) } }
                    }
                    Text("اطلاعات مالی، حافظه، تماس‌ها و هیچ اطلاعاتی از مشتریان سایت هرگز فرستاده نمی‌شود. متن فقط به سرور سایت خودت می‌رود و از آنجا برای جست‌وجو استفاده می‌شود.",
                        style = MaterialTheme.typography.labelSmall, color = P.textDim, modifier = Modifier.padding(top = 6.dp))
                }
            }
        },
        confirmButton = {
            if (ready) {
                if (step == 0) TextButton(enabled = !needsText || question.trim().length >= 3, onClick = { step = 1 }) { Text("ادامه") }
                else TextButton(onClick = {
                    scope.launch {
                        val dup = vm.researchDuplicate(projectId, type, question, focus)
                        if (dup != null) duplicateOf = dup else { go(force = false); onDismiss() }
                    }
                }, modifier = Modifier.testTag("sendResearch")) { Text("ارسال و شروع") }
            }
        },
        dismissButton = { TextButton(onClick = { if (step == 1) step = 0 else onDismiss() }) { Text(if (step == 1) "قبلی" else "بستن") } },
    )
}

@Composable
private fun SendToggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = P.text, modifier = Modifier.weight(1f)); Switch(value, onChange)
    }
}

// ---------------------------------------------------------------- list

@Composable
fun ResearchListScreen(vm: RadarViewModel, nav: NavHostController, projectId: Long) {
    val runs by vm.researchRuns.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val running by vm.researchRunning.collectAsStateWithLifecycle()
    val project = projects.firstOrNull { it.id == projectId }
    val list = if (projectId > 0) runs.filter { it.projectId == projectId } else runs
    var showNew by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<ResearchRun?>(null) }
    val syncNote by vm.researchSyncNote.collectAsStateWithLifecycle()
    val canSync by vm.researchCanSync.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.syncResearch() }
    Column {
        RTopBar(if (project != null) "تحقیق‌های ${project.name}" else "تحقیق رادار", { nav.popBackStack() }, subtitle = "${Fa.num(list.size)} تحقیق") {
            IconButton(onClick = { nav.navigate("researchSettings") }) { Icon(Icons.Rounded.Settings, "تنظیمات تحقیق", tint = P.text) }
        }
        ScreenList {
            item { ResearchSetupBanner(vm, nav) }
            if (syncNote != null) item {
                Text(syncNote!!, style = MaterialTheme.typography.bodySmall, color = P.amber, modifier = Modifier.padding(top = 8.dp).testTag("syncNote"))
            } else if (canSync) item {
                Text("تحقیق‌های این حساب بین گوشی‌ها همگام می‌شوند.", style = MaterialTheme.typography.labelSmall, color = P.textFaint, modifier = Modifier.padding(top = 6.dp))
            }
            item {
                val key = project?.id ?: 0L
                Button(onClick = { showNew = true }, enabled = key !in running, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 10.dp).testTag("newResearchBtn")) {
                    Icon(Icons.Rounded.TravelExplore, null); Spacer(Modifier.width(6.dp)); Text(if (key in running) "در حال تحقیق…" else if (project == null) "تحقیق تازه (هر موضوعی، بدون پروژه)" else "تحقیق تازه")
                }
            }
            if (list.isEmpty()) item {
                EmptyState(Icons.Rounded.TravelExplore, "هنوز تحقیقی نداری", if (project == null) "دکمهٔ «تحقیق تازه» بالا را بزن و موضوعت را بنویس." else "اولین تحقیق را برای این پروژه شروع کن.", P.cyan)
            }
            items(list, key = { it.id }) { r ->
                val pName = projects.firstOrNull { it.id == r.projectId }?.name
                GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp), onClick = { nav.navigate("research/${r.id}") }, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(RType.label(r.type) + (r.question.takeIf { it.isNotBlank() }?.let { ": $it" } ?: ""), style = MaterialTheme.typography.titleSmall, color = P.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(listOfNotNull(pName, whenText(r.createdAt), if (r.sourceCount > 0) "${Fa.num(r.sourceCount)} منبع" else null).joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall, color = P.textDim)
                        }
                        Pill(ResearchStatus.label(r.status), statusColor(r.status))
                        IconButton(onClick = { toDelete = r }) { Icon(Icons.Rounded.DeleteOutline, "حذف", tint = P.textFaint) }
                    }
                    if (r.summary.isNotBlank()) Text(r.summary, style = MaterialTheme.typography.bodySmall, color = P.textDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    else if (r.error.isNotBlank()) Text(r.error, style = MaterialTheme.typography.bodySmall, color = P.coral, maxLines = 2)
                }
            }
        }
    }
    if (showNew) NewResearchDialog(vm, nav, project?.id, initialType = if (project == null) RType.QUESTION else RType.INITIAL, onDismiss = { showNew = false })
    toDelete?.let { r ->
        ConfirmDialog("حذف تحقیق؟", "فقط همین تحقیق و منابعش حذف می‌شود. پروژه، کارها و یادداشت‌هایی که از آن ساخته‌ای دست نمی‌خورند.",
            onConfirm = { vm.deleteResearch(r.id); toDelete = null }, onDismiss = { toDelete = null })
    }
}

// ---------------------------------------------------------------- detail

@Composable
fun ResearchDetailScreen(vm: RadarViewModel, nav: NavHostController, id: Long) {
    val runs by vm.researchRuns.collectAsStateWithLifecycle()
    val allSources by vm.researchSources.collectAsStateWithLifecycle()
    val allFindings by vm.researchFindings.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val running by vm.researchRunning.collectAsStateWithLifecycle()
    val r = runs.firstOrNull { it.id == id } ?: run { Column { RTopBar("تحقیق", { nav.popBackStack() }); EmptyState(Icons.Rounded.SearchOff, "این تحقیق پیدا نشد", "شاید حذف شده باشد.") }; return }
    val sources = allSources.filter { it.researchId == id }.sortedByDescending { it.relevance }
    val findings = allFindings.filter { it.researchId == id }
    val allQa by vm.researchQa.collectAsStateWithLifecycle()
    val qa = allQa.filter { it.researchId == id }
    val project = projects.firstOrNull { it.id == r.projectId }
    val openUrl = rememberOpenUrl(vm)
    var filter by remember { mutableStateOf("all") }
    var query by remember { mutableStateOf("") }
    var showRejected by remember { mutableStateOf(false) }
    var selecting by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(setOf<Long>()) }
    var drafts by remember { mutableStateOf<List<TaskDraft>?>(null) }
    var editing by remember { mutableStateOf<ResearchFinding?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deleteFinding by remember { mutableStateOf<ResearchFinding?>(null) }
    var followUp by remember { mutableStateOf<Pair<String, String>?>(null) }
    val q = query.trim().lowercase()
    fun hit(vararg t: String) = q.isEmpty() || t.any { it.lowercase().contains(q) }
    val shownFindings = findings.filter { RCat.matches(filter, it.category) && hit(it.title, it.detail, it.action) && (showRejected || it.status != FindingStatus.REJECTED) }
    val shownSources = sources.filter { RCat.matches(filter, it.category) && hit(it.title, it.snippet, it.takeaway, it.url, it.why) }
    val path = ResearchRequestBuilder.decodeList(r.pathJson)
    val warnings = ResearchRequestBuilder.decodeList(r.warningsJson)
    val contradictions = ResearchRequestBuilder.decodeList(r.contradictionsJson)
    val isRunning = (r.projectId ?: 0L) in running && r.status == ResearchStatus.RUNNING

    Column {
        RTopBar(RType.label(r.type), { nav.popBackStack() }, subtitle = listOfNotNull(project?.name, whenText(r.createdAt)).joinToString(" • ")) {
            IconButton(onClick = { selecting = !selecting; selected = emptySet() }) { Icon(if (selecting) Icons.Rounded.Close else Icons.Rounded.Checklist, "انتخاب چندتایی", tint = P.text) }
            if (r.status == ResearchStatus.DONE || r.status == ResearchStatus.PARTIAL) IconButton(onClick = { vm.toggleFollow(r) }) {
                Icon(if (r.followed) Icons.Rounded.NotificationsActive else Icons.Rounded.NotificationsNone, if (r.followed) "دنبال می‌شود" else "دنبال کن", tint = if (r.followed) P.cyan else P.text)
            }
            IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Rounded.DeleteOutline, "حذف تحقیق", tint = P.text) }
        }
        ScreenList {
            if (r.directAnswer.isNotBlank()) item {
                val confColor = when (r.confidence) { "بالا" -> P.emerald; "پایین" -> P.coral; else -> P.amber }
                GlassCard(Modifier.fillMaxWidth().padding(top = 4.dp).testTag("directAnswer"), accent = confColor, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("جواب مستقیم", style = MaterialTheme.typography.titleSmall, color = P.text, modifier = Modifier.weight(1f))
                        if (r.confidence.isNotBlank()) Pill(r.confidence, confColor)
                    }
                    Text(r.directAnswer, style = MaterialTheme.typography.bodyMedium, color = P.text, modifier = Modifier.padding(top = 6.dp))
                    if (r.confidenceReason.isNotBlank()) Text(r.confidenceReason, style = MaterialTheme.typography.labelSmall, color = P.textDim, modifier = Modifier.padding(top = 4.dp))
                }
            }
            item {
                HeroCard(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(if (r.question.isNotBlank()) r.question else (project?.name ?: "تحقیق"), style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.weight(1f))
                        Pill(ResearchStatus.label(r.status), Color.White)
                    }
                    Text("${Fa.num(sources.size)} منبع • ${Fa.num(findings.size)} یافته", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
                    if (r.summary.isNotBlank()) Text(r.summary, style = MaterialTheme.typography.bodyMedium, color = Color.White, modifier = Modifier.padding(top = 6.dp))
                    if (isRunning) Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White); Spacer(Modifier.width(8.dp))
                        Text("در حال جست‌وجو…", color = Color.White, modifier = Modifier.weight(1f)); TextButton(onClick = { vm.cancelResearch(r.projectId) }) { Text("لغو", color = Color.White) }
                    }
                }
            }
            if (r.status == ResearchStatus.FAILED || r.status == ResearchStatus.CANCELLED || r.status == ResearchStatus.PARTIAL) item {
                GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp), accent = if (r.status == ResearchStatus.PARTIAL) P.amber else P.coral, padding = 12.dp) {
                    Text(when (r.status) { ResearchStatus.PARTIAL -> "نتیجه ناقص است: بعضی جست‌وجوها یا تحلیل انجام نشد. منابع واقعیِ پیداشده نگه داشته شد."; else -> r.error.ifBlank { "تحقیق کامل نشد." } },
                        style = MaterialTheme.typography.bodySmall, color = P.text)
                    TextButton(onClick = { vm.retryResearch(r) { nid -> if (nid != null && nid != r.id) nav.navigate("research/$nid") } }, enabled = (r.projectId ?: 0L) !in running) {
                        Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(4.dp)); Text("دوباره تلاش کن")
                    }
                }
            }
            if (path.isNotEmpty()) item {
                SectionHeader("مسیر پیشنهادی", Icons.Rounded.Route, P.emerald)
                GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                    path.forEachIndexed { i, step -> Text("${Fa.num(i + 1)}. $step", style = MaterialTheme.typography.bodyMedium, color = P.text, modifier = Modifier.padding(vertical = 2.dp)) }
                }
            }
            if (warnings.isNotEmpty() || contradictions.isNotEmpty()) item {
                GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp), accent = P.amber, padding = 12.dp) {
                    if (contradictions.isNotEmpty()) { Text("اختلاف بین منابع", style = MaterialTheme.typography.labelLarge, color = P.amber); contradictions.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = P.text) } }
                    if (warnings.isNotEmpty()) { Text("هشدار", style = MaterialTheme.typography.labelLarge, color = P.amber); warnings.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = P.text) } }
                }
            }
            if (sources.isNotEmpty() || findings.isNotEmpty()) item {
                RField("جست‌وجو در نتیجه‌ها", query, { query = it }, leading = Icons.Rounded.Search, modifier = Modifier.padding(top = 8.dp))
                FilterRow(RCat.FILTERS, filter, { filter = it }, color = P.cyan)
            }
            if (findings.isNotEmpty()) item {
                SectionHeader("یافته‌ها و اقدام‌ها", Icons.Rounded.Lightbulb, P.lime,
                    action = if (showRejected) "پنهان کردن ردشده‌ها" else "نمایش ردشده‌ها", onAction = { showRejected = !showRejected })
            }
            items(shownFindings, key = { "f" + it.id }) { f ->
                FindingCard(f, selecting, f.id in selected, openUrl,
                    onSelect = { selected = if (f.id in selected) selected - f.id else selected + f.id },
                    onTask = { vm.prepareResearchTasks(listOf(f.id)) { d -> if (d.isEmpty()) vm.toast("قبلاً کار ساخته شده یا رد شده") else drafts = d } },
                    onNote = { vm.findingToNotes(f.id) }, onEdit = { editing = f },
                    onReject = { vm.rejectFinding(f.id, f.status != FindingStatus.REJECTED) }, onDelete = { deleteFinding = f },
                    onOpenTask = { f.taskId?.let { nav.navigate("taskEdit/$it") } })
            }
            if (sources.isNotEmpty()) item { SectionHeader("منابع (${Fa.num(shownSources.size)})", Icons.Rounded.Link, P.cyan) }
            items(shownSources, key = { "s" + it.id }) { s -> SourceCard(s, openUrl, vm) }
            if (q.isNotEmpty() && shownFindings.isEmpty() && shownSources.isEmpty()) item { EmptyState(Icons.Rounded.SearchOff, "چیزی پیدا نشد", "کلمهٔ دیگری امتحان کن یا فیلتر را «همه» کن.") }
            if (r.status == ResearchStatus.DONE || r.status == ResearchStatus.PARTIAL) item {
                var qText by remember { mutableStateOf("") }
                var busy by remember { mutableStateOf(false) }
                val chips = (qa.lastOrNull()?.let { ResearchRequestBuilder.decodeList(it.suggestionsJson) } ?: ResearchRequestBuilder.decodeList(r.followUpsJson)).filter { it.isNotBlank() }.distinct().take(4)
                SectionHeader("سؤال بعدی بپرس", Icons.Rounded.Forum, P.cyan)
                GlassCard(Modifier.fillMaxWidth().padding(top = 4.dp).testTag("followup"), padding = 12.dp) {
                    qa.forEach { turn ->
                        Text("پرسیدی: ${turn.question}", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                        Text(turn.answer, style = MaterialTheme.typography.bodySmall, color = P.text, modifier = Modifier.padding(bottom = 8.dp, top = 2.dp))
                    }
                    RField("سؤال بعدی بپرس", qText, { qText = it.take(500) }, singleLine = false, minLines = 2)
                    chips.forEach { c -> TextButton(onClick = { qText = c }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) { Text(c, style = MaterialTheme.typography.labelSmall, color = P.cyan) } }
                    Button(onClick = {
                        val q = qText.trim(); if (q.length < 3 || busy) return@Button
                        busy = true
                        vm.askFollowup(r.id, q) { busy = false; if (it != null) qText = "" }
                    }, enabled = !busy && qText.trim().length >= 3, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) { Text(if (busy) "در حال پاسخ…" else "بپرس") }
                }
            }
            if (r.status == ResearchStatus.DONE || r.status == ResearchStatus.PARTIAL) item {
                SectionHeader("ادامهٔ تحقیق", Icons.Rounded.ManageSearch, P.violetSoft)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { vm.toggleFollow(r) }, shape = RoundedCornerShape(14.dp)) { Text(if (r.followed) "دنبال می‌شود ✓" else "دنبال کن") }
                    OutlinedButton(onClick = { followUp = RType.QUESTION to "" }, shape = RoundedCornerShape(14.dp)) { Text("سؤال تکمیلی") }
                    OutlinedButton(onClick = { followUp = RType.DEEP to (r.question.ifBlank { r.focus }) }, shape = RoundedCornerShape(14.dp)) { Text("عمیق‌تر") }
                    if (r.projectId != null) OutlinedButton(onClick = { followUp = RType.UPDATE to "" }, shape = RoundedCornerShape(14.dp)) { Text("تازه‌ها") }
                }
                val qs = ResearchRequestBuilder.decodeList(r.queriesJson)
                if (qs.isNotEmpty()) Text("جست‌وجوهای انجام‌شده: " + qs.joinToString(" | "), style = MaterialTheme.typography.labelSmall, color = P.textFaint, modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
    if (selecting && selected.isNotEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Button(onClick = { vm.prepareResearchTasks(selected.toList()) { d -> if (d.isEmpty()) vm.toast("موردی برای ساخت کار نیست") else drafts = d } },
                shape = RoundedCornerShape(18.dp), modifier = Modifier.padding(16.dp).navigationBarsPadding().testTag("bulkTasks")) {
                Icon(Icons.Rounded.AddTask, null); Spacer(Modifier.width(6.dp)); Text("ساخت ${Fa.num(selected.size)} کار (با تأیید)")
            }
        }
    }
    drafts?.let { d -> TaskConfirmDialog(d, onConfirm = { vm.commitResearchTasks(it); drafts = null; selecting = false; selected = emptySet() }, onDismiss = { drafts = null }) }
    editing?.let { f -> EditFindingDialog(f, onSave = { t, de, a -> vm.editFinding(f.id, t, de, a); editing = null }, onDismiss = { editing = null }) }
    deleteFinding?.let { f -> ConfirmDialog("حذف یافته؟", "فقط همین یافته حذف می‌شود؛ کاری که از آن ساخته‌ای می‌ماند.", onConfirm = { vm.deleteFinding(f.id); deleteFinding = null }, onDismiss = { deleteFinding = null }) }
    if (confirmDelete) ConfirmDialog("حذف کل تحقیق؟", "این تحقیق، منابع و یافته‌هایش حذف می‌شود. پروژه، کارها و یادداشت‌ها دست نمی‌خورند.",
        onConfirm = { vm.deleteResearch(r.id); confirmDelete = false; nav.popBackStack() }, onDismiss = { confirmDelete = false })
    followUp?.let { (t, fo) -> NewResearchDialog(vm, nav, r.projectId, initialType = t, initialFocus = fo, onDismiss = { followUp = null }) }
}

@Composable
private fun FindingCard(
    f: ResearchFinding, selecting: Boolean, isSelected: Boolean, openUrl: (String) -> Unit,
    onSelect: () -> Unit, onTask: () -> Unit, onNote: () -> Unit, onEdit: () -> Unit, onReject: () -> Unit, onDelete: () -> Unit, onOpenTask: () -> Unit,
) {
    val c = catColor(f.category)
    val rejected = f.status == FindingStatus.REJECTED
    GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp), accent = if (rejected) null else c, padding = 12.dp, onClick = if (selecting) onSelect else null) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selecting) Checkbox(isSelected, { onSelect() })
            Column(Modifier.weight(1f)) {
                Text(f.title, style = MaterialTheme.typography.titleSmall, color = if (rejected) P.textFaint else P.text, fontWeight = FontWeight.Bold)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(RCat.label(f.category), c)
                    if (f.status == FindingStatus.TASKED) Pill("کار شد", P.emerald, icon = Icons.Rounded.TaskAlt)
                    if (f.status == FindingStatus.NOTED) Pill("در یادداشت", P.blue)
                    if (rejected) Pill("رد شد", P.textDim)
                    if (f.edited) Pill("ویرایش‌شده", P.textDim)
                }
            }
        }
        if (f.detail.isNotBlank()) Text(f.detail, style = MaterialTheme.typography.bodySmall, color = P.textDim, modifier = Modifier.padding(top = 4.dp))
        if (f.action.isNotBlank()) Text("قدم: ${f.action}", style = MaterialTheme.typography.bodyMedium, color = P.emerald, modifier = Modifier.padding(top = 4.dp))
        val urls = ResearchRequestBuilder.decodeList(f.sourceUrlsJson)
        if (urls.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            urls.take(4).forEach { u -> TextButton(onClick = { openUrl(u) }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text("↗ " + host(u), style = MaterialTheme.typography.labelSmall, color = P.cyan) } }
        }
        if (!selecting) FlowRow {
            if (f.status == FindingStatus.TASKED) SmallAction("دیدن کار", Icons.Rounded.TaskAlt, P.emerald, onOpenTask)
            else if (!rejected) SmallAction("تبدیل به کار", Icons.Rounded.AddTask, P.emerald, onTask)
            if (!rejected) SmallAction("یادداشت", Icons.Rounded.NoteAdd, P.blue, onNote)
            SmallAction("ویرایش", Icons.Rounded.Edit, P.violetSoft, onEdit)
            SmallAction(if (rejected) "بازگردانی" else "رد", if (rejected) Icons.Rounded.Undo else Icons.Rounded.Block, P.amber, onReject)
            SmallAction("حذف", Icons.Rounded.DeleteOutline, P.coral, onDelete)
        }
    }
}

@Composable
private fun SourceCard(s: ResearchSource, openUrl: (String) -> Unit, vm: RadarViewModel) {
    GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp), padding = 12.dp) {
        Row(verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(s.title, style = MaterialTheme.typography.titleSmall, color = P.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(host(s.url), style = MaterialTheme.typography.labelSmall, color = P.cyan)
            }
            IconButton(onClick = { vm.toggleSourceFavorite(s) }) { Icon(if (s.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, "نشان‌دار", tint = if (s.favorite) P.amber else P.textFaint) }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Pill(SourceTypeLabel.label(s.sourceType), P.violetSoft)
            Pill(RCat.label(s.category), catColor(s.category))
            if (s.lang.isNotBlank()) Pill(if (s.lang.startsWith("fa")) "فارسی" else if (s.lang.startsWith("en")) "انگلیسی" else s.lang, P.blue)
            if (s.date.isNotBlank()) Pill(Fa.digits(s.date.take(10)), P.textDim)
            if (s.relevance > 0) Pill("ارتباط ${Fa.num(s.relevance)}٪", if (s.relevance >= 70) P.emerald else P.amber)
        }
        val translated = s.takeaway.isNotBlank() && !s.lang.startsWith("fa") && s.takeaway != s.snippet
        var showOrig by remember { mutableStateOf(false) }
        if (s.takeaway.isNotBlank()) Text(s.takeaway, style = MaterialTheme.typography.bodySmall, color = P.text, modifier = Modifier.padding(top = 6.dp))
        else if (s.snippet.isNotBlank()) Text(s.snippet, style = MaterialTheme.typography.bodySmall, color = P.textDim, maxLines = 4, modifier = Modifier.padding(top = 6.dp))
        if (translated) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                Pill("ترجمه‌شده", P.cyan)
                TextButton(onClick = { showOrig = !showOrig }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)) {
                    Text(if (showOrig) "پنهان کردن متن اصلی" else "نمایش متن اصلی", style = MaterialTheme.typography.labelSmall, color = P.cyan)
                }
            }
            if (showOrig && s.snippet.isNotBlank()) Text(s.snippet, style = MaterialTheme.typography.bodySmall, color = P.textDim, modifier = Modifier.padding(top = 2.dp))
        }
        if (s.why.isNotBlank()) Text("چرا مهم است: ${s.why}", style = MaterialTheme.typography.labelSmall, color = P.textDim, modifier = Modifier.padding(top = 4.dp))
        if (s.howToUse.isNotBlank()) Text("کاربرد برای پروژه: ${s.howToUse}", style = MaterialTheme.typography.labelSmall, color = P.emerald, modifier = Modifier.padding(top = 2.dp))
        FlowRow {
            SmallAction("باز کردن", Icons.Rounded.OpenInBrowser, P.cyan) { openUrl(s.url) }
            SmallAction(if (s.saved) "ذخیره شد" else "ذخیره", if (s.saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, P.violetSoft) { vm.toggleSourceSaved(s) }
            SmallAction("به حافظه", Icons.Rounded.NoteAdd, P.blue) { vm.sourceToNotes(s) }
        }
    }
}

@Composable
private fun TaskConfirmDialog(drafts: List<TaskDraft>, onConfirm: (List<TaskDraft>) -> Unit, onDismiss: () -> Unit) {
    val titles = remember(drafts) { mutableStateListOf(*drafts.map { it.title }.toTypedArray()) }
    val keep = remember(drafts) { mutableStateListOf(*drafts.map { true }.toTypedArray()) }
    AlertDialog(
        onDismissRequest = onDismiss, modifier = Modifier.testTag("confirmTasks"),
        title = { Text("ساخت ${Fa.num(keep.count { it })} کار؟") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("عنوان‌ها را اگر خواستی ویرایش کن. تا «تأیید» نزنی هیچ کاری ساخته نمی‌شود.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
                drafts.forEachIndexed { i, _ ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(keep[i], { keep[i] = it })
                        RField("کار ${Fa.num(i + 1)}", titles[i], { titles[i] = it.take(200) }, modifier = Modifier.weight(1f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = keep.any { it }, onClick = { onConfirm(drafts.mapIndexedNotNull { i, d -> if (keep[i]) d.copy(title = titles[i]) else null }) }) { Text("تأیید و ساخت") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}

@Composable
private fun EditFindingDialog(f: ResearchFinding, onSave: (String, String, String) -> Unit, onDismiss: () -> Unit) {
    var t by remember { mutableStateOf(f.title) }
    var d by remember { mutableStateOf(f.detail) }
    var a by remember { mutableStateOf(f.action) }
    AlertDialog(
        onDismissRequest = onDismiss, title = { Text("ویرایش یافته") },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            RField("عنوان", t, { t = it }); RField("توضیح", d, { d = it }, singleLine = false, minLines = 3); RField("قدم پیشنهادی", a, { a = it })
        } },
        confirmButton = { TextButton(onClick = { onSave(t, d, a) }, enabled = t.isNotBlank()) { Text("ذخیره") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}

// ---------------------------------------------------------------- settings

@Composable
fun ResearchSettingsScreen(vm: RadarViewModel, nav: NavHostController) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val paired by vm.researchPaired.collectAsStateWithLifecycle()
    var server by remember { mutableStateOf(s.researchServer) }
    var code by remember { mutableStateOf("") }
    var codeError by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        RTopBar("تنظیمات تحقیق", { nav.popBackStack() })
        Column(Modifier.padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("تحقیق رادار", color = P.text, style = MaterialTheme.typography.bodyLarge)
                    Text(if (s.researchEnabled) "روشن • فقط وقتی خودت «تحقیق کن» بزنی به اینترنت وصل می‌شود" else "خاموش • هیچ درخواستی فرستاده نمی‌شود", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                }
                Switch(s.researchEnabled, { v -> vm.updateSettings { it.copy(researchEnabled = v) } }, modifier = Modifier.testTag("researchEnabled"))
            }
            GlassCard(Modifier.fillMaxWidth().padding(top = 6.dp), accent = if (paired) P.emerald else P.amber) {
                Text(if (paired) "این گوشی وصل است" else "هنوز وصل نشده", style = MaterialTheme.typography.titleSmall, color = P.text)
                Text("کد اتصال را فقط از پنل مدیر سایت خودت (تب «مدیریت اهداف من» ← «کد اتصال تحقیق رادار») بگیر. کد در حافظهٔ امن گوشی نگه داشته می‌شود و داخل فایل پشتیبان نمی‌رود.",
                    style = MaterialTheme.typography.bodySmall, color = P.textDim)
                RField("آدرس سرور (https)", server, { server = it.trim() }, keyboard = KeyboardType.Uri)
                if (!paired) {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    Button(onClick = {
                        val safe = ResearchUrls.safeServer(server) ?: "https://kasbokarapp.com"
                        vm.updateSettings { it.copy(researchServer = safe, researchEnabled = true) }
                        if (!com.kasbokar.radar.ui.openInChrome(ctx, safe.trimEnd('/') + "/api/radar-login?app=android")) codeError = "مرورگری برای ورود پیدا نشد."
                    }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("googleLogin")) { Text("ورود با گوگل") }
                    Text("با حساب گوگل وارد شو؛ بار اول مدیر سایت باید دسترسی‌ات را تأیید کند. یا کد اتصال را از مدیر بگیر:", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                    RField("کد اتصال", code, { code = it.trim(); codeError = null }, placeholder = "rr1.…")
                    codeError?.let { Text(it, color = P.coral, style = MaterialTheme.typography.labelSmall) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    Button(onClick = {
                        val safe = ResearchUrls.safeServer(server)
                        if (safe == null) { codeError = "آدرس باید با https:// شروع شود."; return@Button }
                        vm.updateSettings { it.copy(researchServer = safe) }; server = safe
                        if (!paired && code.isNotBlank() && !vm.setResearchToken(code)) codeError = "این کد شبیه کد اتصال نیست. دوباره کپی کن."
                        else if (!paired && code.isBlank()) codeError = "کد اتصال را وارد کن."
                        else code = ""
                    }, shape = RoundedCornerShape(14.dp)) { Text("ذخیره") }
                    OutlinedButton(onClick = {
                        checking = true; status = null
                        vm.checkResearchServer { r ->
                            checking = false
                            status = when (r) {
                                is RResult.Fail -> r.message
                                is RResult.Ok -> with(r.value) {
                                    when {
                                        !configured -> failText(RFail.NOT_CONFIGURED)
                                        !paired -> "سرور آماده است، اما این گوشی وصل نیست یا کدش نامعتبر است."
                                        else -> "سرور آماده است" + (if (!analysis) " (بدون تحلیل هوشمند؛ فقط فهرست منابع)" else "") +
                                            (remainingToday?.let { " • سهمیهٔ امروز: ${Fa.num(it.researches)} تحقیق" } ?: "")
                                    }
                                }
                            }
                        }
                    }, enabled = !checking && s.researchEnabled, shape = RoundedCornerShape(14.dp)) {
                        if (checking) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text("بررسی اتصال")
                    }
                    if (paired) TextButton(onClick = { vm.clearResearchToken() }) { Text("قطع اتصال", color = P.coral) }
                }
                status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = P.text, modifier = Modifier.padding(top = 6.dp).testTag("researchStatus")) }
            }
            SectionHeader("چه چیزی فرستاده شود؟", Icons.Rounded.Shield, P.cyan)
            GlassCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                Text("همیشه: نام پروژه، مرحلهٔ فعلی، وضعیت و سؤالت.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
                SendToggle("توضیح پروژه", s.researchSendDescription) { v -> vm.updateSettings { it.copy(researchSendDescription = v) } }
                SendToggle("هدف", s.researchSendGoal) { v -> vm.updateSettings { it.copy(researchSendGoal = v) } }
                SendToggle("عنوان کارهای باز (حداکثر ۵)", s.researchSendTasks) { v -> vm.updateSettings { it.copy(researchSendTasks = v) } }
                SendToggle("مانع/محدودیت", s.researchSendBlocker) { v -> vm.updateSettings { it.copy(researchSendBlocker = v) } }
                Text("هرگز فرستاده نمی‌شود: اطلاعات مالی، حافظه و یادداشت‌ها، اطلاعات مشتریان سایت، نام و شماره‌ها. قبل از هر تحقیق پیش‌نمایش دقیقِ متن را می‌بینی.",
                    style = MaterialTheme.typography.labelSmall, color = P.textDim, modifier = Modifier.padding(top = 6.dp))
            }
            Spacer(Modifier.height(120.dp))
        }
    }
}


/** 1.4.2: big entry on Home — research any topic without making a project first. */
@Composable
fun HomeResearchCard(vm: RadarViewModel, nav: NavHostController) {
    var showNew by remember { mutableStateOf(false) }
    GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp).testTag("homeResearch"), accent = P.cyan) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.TravelExplore, P.cyan, 38.dp, 20.dp); Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text("تحقیق رادار", style = MaterialTheme.typography.titleSmall, color = P.text)
                Text("هر موضوعی را بنویس؛ رادار از اینترنت منبع و جواب پیدا می‌کند (پروژه لازم نیست).", style = MaterialTheme.typography.bodySmall, color = P.textDim)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { showNew = true }, shape = RoundedCornerShape(14.dp)) { Icon(Icons.Rounded.Search, null); Spacer(Modifier.width(6.dp)); Text("تحقیق تازه") }
            OutlinedButton(onClick = { nav.navigate("researchAll") }, shape = RoundedCornerShape(14.dp)) { Text("تحقیق‌های من") }
        }
    }
    if (showNew) NewResearchDialog(vm, nav, null, initialType = RType.QUESTION, onDismiss = { showNew = false })
}
