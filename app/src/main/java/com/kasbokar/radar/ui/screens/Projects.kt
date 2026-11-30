@file:OptIn(ExperimentalLayoutApi::class)

package com.kasbokar.radar.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import com.kasbokar.radar.ui.*
import java.time.LocalDate

@Composable
fun ProjectsScreen(vm: RadarViewModel, nav: NavHostController) {
    val projects by vm.projects.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("live") }
    val shown = projects.filter {
        when (filter) {
            "live" -> it.status in listOf(ProjectStatus.ACTIVE, ProjectStatus.PLANNING, ProjectStatus.WAITING, ProjectStatus.IDEA, ProjectStatus.PAUSED)
            "all" -> true
            else -> it.status == filter
        }
    }.sortedWith(compareBy<Project> { ProjectStatus.ALL.indexOf(it.status).let { i -> if (it.status == ProjectStatus.ACTIVE) -1 else i } }.thenByDescending { it.priority }.thenByDescending { it.lastActivityAt })
    Column {
        RTopBar("پروژه‌ها", subtitle = "${Fa.num(projects.count { it.status == ProjectStatus.ACTIVE })} پروژهٔ فعال از ${Fa.num(projects.size)}") {
            IconButton(onClick = { nav.navigate("projectEdit/0") }) { Icon(Icons.Rounded.AddCircle, "پروژهٔ جدید", tint = P.violetSoft, modifier = Modifier.size(30.dp)) }
        }
        FilterRow(listOf("live" to "جاری", ProjectStatus.ACTIVE to "فعال", ProjectStatus.IDEA to "ایده", ProjectStatus.PLANNING to "برنامه‌ریزی", ProjectStatus.WAITING to "منتظر", ProjectStatus.PAUSED to "متوقف", ProjectStatus.DONE to "تکمیل", ProjectStatus.ARCHIVED to "آرشیو", "all" to "همه"), filter, { filter = it })
        ScreenList {
            if (shown.isEmpty()) item {
                EmptyState(Icons.Rounded.RocketLaunch, "پروژه‌ای اینجا نیست", "هر ایدهٔ بزرگ را به پروژه تبدیل کن؛ مرحله‌بندی کن و تا آخر پیش ببر.", P.violetSoft, "ساخت پروژه") { nav.navigate("projectEdit/0") }
            }
            items(shown, key = { it.id }) { p ->
                ProjectCard(p, ProjectCalc.progress(p, tasks), tasks.count { it.projectId == p.id && it.status != TaskStatus.DONE }, { nav.navigate("project/${p.id}") }, Modifier.fillMaxWidth().padding(vertical = 5.dp))
            }
        }
    }
}

@Composable
fun ProjectDetailScreen(vm: RadarViewModel, nav: NavHostController, id: Long) {
    val projects by vm.projects.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val fin by vm.finance.collectAsStateWithLifecycle()
    val mem by vm.memory.collectAsStateWithLifecycle()
    val act by vm.activity.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val p = projects.firstOrNull { it.id == id } ?: run { Column { RTopBar("پروژه", { nav.popBackStack() }) }; return }
    val color = P.projectColors[p.color.mod(P.projectColors.size)]
    val today = LocalDate.now(Time.zone)
    val own = tasks.filter { it.projectId == id }
    val progress = ProjectCalc.progress(p, tasks)
    val stages = decodeChecklist(p.stagesJson)
    var newStage by remember { mutableStateOf("") }
    var report by remember { mutableStateOf("") }
    var showDone by remember { mutableStateOf(false) }
    val pf = fin.filter { it.projectId == id }
    Column {
        RTopBar(p.name, { nav.popBackStack() }, subtitle = ProjectStatus.label(p.status)) {
            IconButton(onClick = { nav.navigate("projectEdit/$id") }) { Icon(Icons.Rounded.Edit, "ویرایش", tint = P.text) }
        }
        ScreenList {
            item {
                GlassCard(Modifier.fillMaxWidth(), accent = color) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProgressRing(progress / 100f, 92.dp, 10.dp, track = color.copy(alpha = 0.15f), colors = listOf(color, P.cyan)) {
                            Text(Fa.percent(progress), style = MaterialTheme.typography.titleMedium, color = P.text)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            if (p.goal.isNotBlank()) Text("هدف: ${p.goal}", style = MaterialTheme.typography.bodyMedium, color = P.text)
                            if (p.description.isNotBlank()) Text(p.description, style = MaterialTheme.typography.bodySmall, color = P.textDim, maxLines = 3)
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Pill("اولویت " + PRIORITY_LABELS[p.priority.coerceIn(0, 3)], priorityColor(p.priority))
                                p.targetDate?.let { Pill("هدف: " + Jalali.shortDate(Time.date(it), true), P.cyan, icon = Icons.Rounded.Flag) }
                                Pill("آخرین فعالیت: " + Time.relative(p.lastActivityAt, today), P.textDim)
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    GlassCard(Modifier.weight(1f), accent = P.emerald, padding = 12.dp) {
                        Text("قدم بعدی", style = MaterialTheme.typography.labelMedium, color = P.emerald)
                        Text(p.nextAction.ifBlank { "مشخص نشده" }, style = MaterialTheme.typography.bodyMedium, color = if (p.nextAction.isBlank()) P.textFaint else P.text)
                    }
                    GlassCard(Modifier.weight(1f), accent = if (p.blocker.isNotBlank()) P.coral else null, padding = 12.dp) {
                        Text("مانع", style = MaterialTheme.typography.labelMedium, color = P.coral)
                        Text(p.blocker.ifBlank { "مانعی ثبت نشده" }, style = MaterialTheme.typography.bodyMedium, color = if (p.blocker.isBlank()) P.textFaint else P.text)
                    }
                }
            }
            item { ProjectResearchCard(vm, nav, p) }
            if (p.status in listOf(ProjectStatus.PAUSED, ProjectStatus.WAITING) || Time.daysBetween(Time.date(p.lastActivityAt), today) >= 7) item {
                GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp), accent = P.amber) {
                    Text("ادامه از آخرین نقطه", style = MaterialTheme.typography.titleSmall, color = P.amber)
                    val lastLog = act.firstOrNull { it.projectId == id }
                    Text("آخرین کار: " + (lastLog?.text ?: "ثبت نشده") + "\nبعدی: " + (own.filter { it.status != TaskStatus.DONE }.minByOrNull { it.dueDate ?: Long.MAX_VALUE }?.title ?: p.nextAction.ifBlank { "یک کار برای ادامه اضافه کن" }),
                        style = MaterialTheme.typography.bodySmall, color = P.text)
                    if (p.status != ProjectStatus.ACTIVE) TextButton(onClick = { vm.saveProject(p.copy(status = ProjectStatus.ACTIVE)) }) { Text("فعالش کن") }
                }
            }
            item { SectionHeader("مراحل", Icons.Rounded.Timeline, color) }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    stages.forEachIndexed { i, st ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CheckCircle(st.done, color) { vm.toggleStage(p, i) }
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(st.title, style = MaterialTheme.typography.bodyMedium, color = if (st.done) P.textFaint else P.text, modifier = Modifier.weight(1f))
                            IconButton(onClick = { vm.saveProject(p.copy(stagesJson = encodeChecklist(stages.filterIndexed { j, _ -> j != i }))) }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Rounded.Close, "حذف مرحله", tint = P.textFaint, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RField("مرحلهٔ جدید", newStage, { newStage = it }, Modifier.weight(1f))
                        IconButton(onClick = { if (newStage.isNotBlank()) { vm.saveProject(p.copy(stagesJson = encodeChecklist(stages + CheckItem(newStage.trim())))); newStage = "" } }) {
                            Icon(Icons.Rounded.AddCircle, "افزودن مرحله", tint = color, modifier = Modifier.size(32.dp))
                        }
                    }
                }
            }
            val open = own.filter { it.status != TaskStatus.DONE && !it.archived }
            val done = own.filter { it.status == TaskStatus.DONE }
            item { SectionHeader("کارها (${Fa.num(open.size)} باز)", Icons.Rounded.TaskAlt, P.cyan, "+ کار جدید", { nav.navigate("taskEdit/0?projectId=$id") }) }
            if (own.isEmpty()) item { Text("هنوز کاری برای این پروژه ثبت نشده.", style = MaterialTheme.typography.bodySmall, color = P.textDim) }
            items(open, key = { "o${it.id}" }) { t -> TaskRow(t, vm, null, { nav.navigate("taskEdit/${t.id}") }, compact = true) }
            if (done.isNotEmpty()) item { TextButton(onClick = { showDone = !showDone }) { Text(if (showDone) "پنهان کردن انجام‌شده‌ها" else "نمایش ${Fa.num(done.size)} کار انجام‌شده") } }
            if (showDone) items(done, key = { "d${it.id}" }) { t -> TaskRow(t, vm, null, { nav.navigate("taskEdit/${t.id}") }, compact = true) }

            item { SectionHeader("مالی پروژه", Icons.Rounded.Payments, P.emerald, "+ ثبت", { nav.navigate("finEdit/0?kind=EXPENSE") }) }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    val spent = pf.filter { it.kind == FinKind.EXPENSE }.sumOf { it.amount }
                    val earned = pf.filter { it.kind == FinKind.INCOME }.sumOf { it.amount }
                    KeyValue("بودجه / هزینهٔ برآوردی", Fa.money(p.cost, s.currency))
                    KeyValue("هزینهٔ ثبت‌شده", Fa.money(spent, s.currency), P.coral)
                    KeyValue("درآمد احتمالی", Fa.money(p.expectedIncome, s.currency), P.amber)
                    KeyValue("درآمد ثبت‌شده", Fa.money(earned, s.currency), P.emerald)
                    if (p.cost > 0) { Spacer(Modifier.height(6.dp)); LinearBar((spent.toFloat() / p.cost), if (spent > p.cost) P.coral else P.emerald) }
                }
            }
            val links = mem.filter { it.projectId == id }
            if (links.isNotEmpty() || p.links.isNotBlank()) {
                item { SectionHeader("یادداشت‌ها و لینک‌ها", Icons.Rounded.Psychology, P.pink) }
                if (p.links.isNotBlank()) item { GlassCard(Modifier.fillMaxWidth()) { Text(p.links, style = MaterialTheme.typography.bodySmall, color = P.cyan) } }
                items(links, key = { "m${it.id}" }) { m -> MemoryRow(m, vm) { nav.navigate("memEdit/${m.id}") } }
            }
            item { SectionHeader("گزارش و تایم‌لاین", Icons.Rounded.History, P.textDim) }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RField("امروز روی پروژه چه کردی؟", report, { report = it }, Modifier.weight(1f))
                        IconButton(onClick = { if (report.isNotBlank()) { vm.projectNote(p, "گزارش: ${report.trim()}"); report = "" } }) { Icon(Icons.Rounded.Send, "ثبت گزارش", tint = P.cyan) }
                    }
                    act.filter { it.projectId == id }.take(12).forEach { a ->
                        Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.padding(top = 6.dp).size(9.dp).clip(CircleShape).background(color))
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(a.text, style = MaterialTheme.typography.bodySmall, color = P.text)
                                Text(Jalali.shortDate(Time.date(a.at)) + " · " + Time.clock(a.at), style = MaterialTheme.typography.labelSmall, color = P.textFaint)
                            }
                        }
                    }
                }
            }
            if (p.notes.isNotBlank()) item { SectionHeader("یادداشت", Icons.Rounded.Notes, P.textDim); GlassCard(Modifier.fillMaxWidth()) { Text(p.notes, style = MaterialTheme.typography.bodyMedium, color = P.text) } }
        }
    }
}

@Composable
fun ProjectEditScreen(vm: RadarViewModel, nav: NavHostController, id: Long) {
    val projects by vm.projects.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val orig = remember(id) { projects.firstOrNull { it.id == id } ?: Project(name = "") }
    var p by remember(orig) { mutableStateOf(orig) }
    var confirm by remember { mutableStateOf(false) }
    var manual by remember(orig) { mutableStateOf(orig.manualProgress != null) }
    Column(Modifier.fillMaxSize()) {
        RTopBar(if (id == 0L) "پروژهٔ جدید" else "ویرایش پروژه", { nav.popBackStack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            RField("نام پروژه", p.name, { p = p.copy(name = it) })
            RField("توضیحات", p.description, { p = p.copy(description = it) }, singleLine = false, minLines = 2)
            RField("هدف پروژه", p.goal, { p = p.copy(goal = it) })
            RField("دسته", p.category, { p = p.copy(category = it) })
            FieldLabel("وضعیت")
            ChoiceChips(ProjectStatus.ALL, p.status, ProjectStatus::label, { p = p.copy(status = it) })
            FieldLabel("اولویت"); PriorityPicker(p.priority) { p = p.copy(priority = it) }
            FieldLabel("رنگ")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                P.projectColors.forEachIndexed { i, c ->
                    Box(Modifier.size(34.dp).clip(CircleShape).background(c).border(3.dp, if (p.color == i) P.text else Color.Transparent, CircleShape).clickable { p = p.copy(color = i) })
                }
            }
            FieldLabel("آیکون")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val c = P.projectColors[p.color.mod(P.projectColors.size)]
                PROJECT_ICONS.forEach { (k, ic) ->
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(if (p.icon == k) c.copy(alpha = 0.3f) else P.surface2).border(1.dp, if (p.icon == k) c else P.border, RoundedCornerShape(14.dp)).clickable { p = p.copy(icon = k) }, contentAlignment = Alignment.Center) {
                        Icon(ic, k, tint = if (p.icon == k) c else P.textDim)
                    }
                }
            }
            DateField("تاریخ شروع", p.startDate, { p = p.copy(startDate = it) })
            DateField("تاریخ هدف", p.targetDate, { p = p.copy(targetDate = it) })
            RField("قدم بعدی", p.nextAction, { p = p.copy(nextAction = it) }, leading = Icons.Rounded.NearMe)
            RField("مانع فعلی", p.blocker, { p = p.copy(blocker = it) }, leading = Icons.Rounded.Block)
            MoneyField("هزینه / بودجه", p.cost, s.currency) { p = p.copy(cost = it) }
            MoneyField("درآمد احتمالی", p.expectedIncome, s.currency) { p = p.copy(expectedIncome = it) }
            RField("لینک‌ها", p.links, { p = p.copy(links = it) }, singleLine = false, keyboard = KeyboardType.Uri)
            RField("یادداشت", p.notes, { p = p.copy(notes = it) }, singleLine = false, minLines = 3)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(manual, { manual = it; p = p.copy(manualProgress = if (it) (p.manualProgress ?: 0) else null) })
                Spacer(Modifier.width(8.dp)); Text("درصد پیشرفت را دستی تعیین می‌کنم", color = P.text, style = MaterialTheme.typography.bodyMedium)
            }
            if (manual) SliderField("پیشرفت", p.manualProgress ?: 0, 0..100, { Fa.percent(it) }) { p = p.copy(manualProgress = it) }
            else Text("پیشرفت خودکار از مراحل و کارهای انجام‌شده محاسبه می‌شود.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
            Spacer(Modifier.height(20.dp))
        }
        SaveBar(onSave = { vm.saveProject(p.copy(name = p.name.trim())) { newId -> nav.popBackStack(); if (id == 0L) nav.navigate("project/$newId") } }, enabled = p.name.isNotBlank(),
            onDelete = if (id != 0L) ({ confirm = true }) else null)
    }
    if (confirm) ConfirmDialog("حذف پروژه", "پروژهٔ «${p.name}» حذف شود؟ کارهایش حذف نمی‌شوند و فقط از پروژه جدا می‌شوند.", onConfirm = {
        confirm = false; vm.deleteProject(orig); nav.popBackStack(); nav.popBackStack()
    }, onDismiss = { confirm = false })
}
