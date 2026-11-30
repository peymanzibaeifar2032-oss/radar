package com.kasbokar.radar.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import com.kasbokar.radar.ui.*

@Composable
fun MemoryScreen(vm: RadarViewModel, nav: NavHostController) {
    val mem by vm.memory.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("ALL") }
    var sort by rememberSaveable { mutableStateOf("new") }
    val shown = mem.filter {
        when (type) { "ALL" -> !it.archived; "FAV" -> it.favorite && !it.archived; "ARCHIVE" -> it.archived; else -> it.type == type && !it.archived }
    }.filter { q.isBlank() || it.title.contains(q, true) || it.body.contains(q, true) || it.tags.contains(q, true) || it.url.contains(q, true) || it.category.contains(q, true) }
        .let { l -> when (sort) { "old" -> l.sortedBy { it.createdAt }; "title" -> l.sortedBy { it.title }; else -> l.sortedByDescending { it.updatedAt } } }
    Column {
        RTopBar("حافظهٔ دیجیتال", subtitle = "${Fa.num(mem.count { !it.archived })} مورد ذخیره‌شده") {
            IconButton(onClick = { nav.navigate("search") }) { Icon(Icons.Rounded.TravelExplore, "جست‌وجوی سراسری", tint = P.cyan) }
            IconButton(onClick = { nav.navigate("memEdit/0?type=NOTE") }) { Icon(Icons.Rounded.AddCircle, "مورد جدید", tint = P.pink, modifier = Modifier.size(30.dp)) }
        }
        Box(Modifier.padding(horizontal = 16.dp)) { RField("جست‌وجو در عنوان، متن، برچسب…", q, { q = it }, leading = Icons.Rounded.Search) }
        FilterRow(listOf("ALL" to "همه", "FAV" to "★ علاقه‌مندی", MemType.IDEA to "ایده", MemType.NOTE to "یادداشت", MemType.LINK to "لینک", MemType.INFO to "اطلاعات مهم", MemType.CHECKLIST to "چک‌لیست", MemType.CODE to "کد", MemType.LEARN to "آموزش", MemType.REF to "مرجع", MemType.DOC to "سند", MemType.FILE to "فایل", "ARCHIVE" to "آرشیو"), type, { type = it }, P.pink)
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("مرتب‌سازی:", style = MaterialTheme.typography.labelMedium, color = P.textDim)
            listOf("new" to "جدیدترین", "old" to "قدیمی‌ترین", "title" to "عنوان").forEach { (k, l) ->
                TextButton(onClick = { sort = k }) { Text(l, color = if (sort == k) P.pink else P.textFaint, style = MaterialTheme.typography.labelMedium) }
            }
        }
        ScreenList {
            if (shown.isEmpty()) item { EmptyState(Icons.Rounded.Psychology, if (q.isBlank()) "حافظه خالی است" else "چیزی پیدا نشد", "ایده، لینک، رمز وای‌فای، کد، نکتهٔ آموزشی… هر چیزی که نباید فراموش شود.", P.pink, "افزودن") { nav.navigate("memEdit/0?type=NOTE") } }
            items(shown, key = { it.id }) { m -> MemoryRow(m, vm) { nav.navigate("memEdit/${m.id}") } }
        }
    }
}

@Composable
fun MemoryEditScreen(vm: RadarViewModel, nav: NavHostController, id: Long, type: String) {
    val mem by vm.memory.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val opps by vm.opportunities.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val orig = remember(id) { mem.firstOrNull { it.id == id } ?: MemoryItem(title = "", type = type) }
    var m by remember(orig) { mutableStateOf(orig) }
    var confirm by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            m = m.copy(fileUri = uri.toString(), title = m.title.ifBlank { uri.lastPathSegment?.substringAfterLast('/') ?: "فایل" })
        }
    }
    Column(Modifier.fillMaxSize()) {
        RTopBar(if (id == 0L) "مورد جدید در حافظه" else "حافظه", { nav.popBackStack() }) {
            IconButton(onClick = { m = m.copy(favorite = !m.favorite) }) { Icon(if (m.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, "علاقه‌مندی", tint = if (m.favorite) P.amber else P.textDim) }
            if (id != 0L) IconButton(onClick = { vm.archiveMemory(orig); nav.popBackStack() }) { Icon(Icons.Rounded.Archive, "آرشیو", tint = P.textDim) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            FieldLabel("نوع")
            ChoiceChips(MemType.ALL, m.type, MemType::label, { m = m.copy(type = it) }, color = { memColor(it) })
            RField("عنوان", m.title, { m = m.copy(title = it) })
            if (m.type == MemType.LINK || m.url.isNotBlank()) RField("آدرس لینک", m.url, { m = m.copy(url = it) }, keyboard = KeyboardType.Uri, leading = Icons.Rounded.Link)
            OutlinedTextField(
                m.body, { m = m.copy(body = it) }, label = { Text(if (m.type == MemType.CHECKLIST) "هر خط یک آیتم" else "متن") },
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), minLines = 5,
                textStyle = if (m.type == MemType.CODE) MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace) else MaterialTheme.typography.bodyLarge,
                shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            )
            RField("دسته", m.category, { m = m.copy(category = it) })
            RField("برچسب‌ها (با کاما)", m.tags, { m = m.copy(tags = it) }, leading = Icons.Rounded.Tag)
            if (m.type == MemType.FILE || m.fileUri.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                    OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }) { Icon(Icons.Rounded.AttachFile, null); Spacer(Modifier.width(4.dp)); Text(if (m.fileUri.isBlank()) "انتخاب فایل / عکس" else "تغییر فایل") }
                    if (m.fileUri.isNotBlank()) TextButton(onClick = {
                        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(m.fileUri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }.onFailure { vm.toast("فایل باز نشد") }
                    }) { Text("باز کردن فایل") }
                }
                Text("فایل در جای خودش روی گوشی می‌ماند و RADAR فقط پیوندش را نگه می‌دارد.", style = MaterialTheme.typography.labelSmall, color = P.textFaint)
            }
            if (m.url.isNotBlank()) TextButton(onClick = {
                val u = if (m.url.startsWith("http")) m.url else "https://${m.url}"
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(u))) }
            }) { Icon(Icons.Rounded.OpenInNew, null); Spacer(Modifier.width(4.dp)); Text("باز کردن لینک در مرورگر") }
            if (projects.isNotEmpty()) {
                FieldLabel("اتصال به پروژه")
                ChoiceChips(listOf<Long?>(null) + projects.map { it.id }, m.projectId, { pid -> if (pid == null) "هیچ" else projects.first { it.id == pid }.name }, { m = m.copy(projectId = it) })
            }
            if (opps.isNotEmpty()) {
                FieldLabel("اتصال به فرصت")
                ChoiceChips(listOf<Long?>(null) + opps.map { it.id }, m.opportunityId, { oid -> if (oid == null) "هیچ" else opps.first { it.id == oid }.name }, { m = m.copy(opportunityId = it) })
            }
            if (id != 0L) Text("ثبت: " + Jalali.longDate(Time.date(m.createdAt)) + " · آخرین ویرایش: " + Jalali.shortDate(Time.date(m.updatedAt)), style = MaterialTheme.typography.labelSmall, color = P.textFaint, modifier = Modifier.padding(top = 10.dp))
            Spacer(Modifier.height(20.dp))
        }
        SaveBar(onSave = { vm.saveMemory(m.copy(title = m.title.trim())); nav.popBackStack() }, enabled = m.title.isNotBlank(), onDelete = if (id != 0L) ({ confirm = true }) else null)
    }
    if (confirm) ConfirmDialog("حذف از حافظه", "«${m.title}» برای همیشه حذف شود؟", onConfirm = { confirm = false; vm.deleteMemory(orig); nav.popBackStack() }, onDismiss = { confirm = false })
}

private data class Hit(val kind: String, val title: String, val sub: String, val route: String, val icon: ImageVector)

@Composable
fun SearchScreen(vm: RadarViewModel, nav: NavHostController) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val opps by vm.opportunities.collectAsStateWithLifecycle()
    val mem by vm.memory.collectAsStateWithLifecycle()
    val fin by vm.finance.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val decs by vm.decisions.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf("") }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val needle = Fa.normalizeDigits(q.trim())
    fun has(vararg s: String) = needle.isNotEmpty() && s.any { Fa.normalizeDigits(it).contains(needle, true) }
    val hits = if (needle.length < 2) emptyList() else buildList {
        projects.filter { has(it.name, it.description, it.goal, it.notes, it.category) }.forEach { add(Hit("پروژه", it.name, ProjectStatus.label(it.status), "project/${it.id}", Icons.Rounded.RocketLaunch)) }
        tasks.filter { has(it.title, it.description, it.notes, it.tags, it.category) }.forEach { add(Hit("کار", it.title, if (it.status == TaskStatus.DONE) "انجام‌شده" else "باز", "taskEdit/${it.id}", Icons.Rounded.TaskAlt)) }
        opps.filter { has(it.name, it.description, it.notes, it.category, it.source) }.forEach { add(Hit("فرصت", it.name, OppStatus.label(it.status), "opp/${it.id}", Icons.Rounded.Radar)) }
        mem.filter { has(it.title, it.body, it.tags, it.url, it.category) }.forEach { add(Hit("حافظه", it.title, MemType.label(it.type), "memEdit/${it.id}", memIcon(it.type))) }
        fin.filter { has(it.title, it.note, it.category, it.amount.toString()) }.forEach { add(Hit("مالی", it.title, FinKind.label(it.kind) + " · " + Fa.num(it.amount), "finEdit/${it.id}", Icons.Rounded.Payments)) }
        goals.filter { has(it.title) }.forEach { add(Hit("هدف", it.title, GoalKind.label(it.kind), "goalEdit/${it.id}", Icons.Rounded.Flag)) }
        decs.filter { has(it.title, it.description, it.optionsJson) }.forEach { add(Hit("تصمیم", it.title, it.chosen.ifBlank { "باز" }, "decision/${it.id}", Icons.Rounded.Balance)) }
    }
    Column {
        RTopBar("جست‌وجوی سراسری", { nav.popBackStack() })
        Box(Modifier.padding(horizontal = 16.dp)) {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().focusRequester(focus), placeholder = { Text("در همهٔ بخش‌ها بگرد…") }, leadingIcon = { Icon(Icons.Rounded.Search, null) },
                singleLine = true, shape = androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
        }
        ScreenList {
            if (needle.length >= 2 && hits.isEmpty()) item { EmptyState(Icons.Rounded.SearchOff, "نتیجه‌ای پیدا نشد", "عبارت دیگری امتحان کن.", P.cyan) }
            if (needle.length < 2) item { Text("دست‌کم دو حرف بنویس. در پروژه‌ها، کارها، فرصت‌ها، حافظه، مالی، اهداف و تصمیم‌ها جست‌وجو می‌شود.", style = MaterialTheme.typography.bodySmall, color = P.textDim, modifier = Modifier.padding(16.dp)) }
            if (hits.isNotEmpty()) item { Text("${Fa.num(hits.size)} نتیجه", style = MaterialTheme.typography.labelMedium, color = P.textDim, modifier = Modifier.padding(vertical = 8.dp)) }
            items(hits) { h ->
                GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp), onClick = { nav.navigate(h.route) }, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(h.icon, P.cyan, 36.dp, 18.dp); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) { Text(h.title, style = MaterialTheme.typography.titleSmall, color = P.text); Text(h.sub, style = MaterialTheme.typography.labelSmall, color = P.textDim) }
                        Pill(h.kind, P.violetSoft)
                    }
                }
            }
        }
    }
}
