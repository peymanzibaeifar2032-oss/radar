@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.kasbokar.radar.ui.screens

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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import com.kasbokar.radar.ui.*
import java.time.LocalDate

@Composable
fun TasksScreen(vm: RadarViewModel, nav: NavHostController, initial: String) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(initial) }
    var query by rememberSaveable { mutableStateOf("") }
    val today = LocalDate.now(Time.zone)
    val pm = projects.associateBy { it.id }
    fun due(t: Task) = t.dueDate?.let { Time.date(it) }
    val open = tasks.filter { it.status != TaskStatus.DONE && !it.archived }
    val shown = when (filter) {
        "today" -> open.filter { due(it)?.let { d -> !d.isAfter(today) } == true }
        "tomorrow" -> open.filter { due(it) == today.plusDays(1) }
        "week" -> open.filter { due(it)?.let { d -> !d.isBefore(today) && d.isBefore(Time.weekStart(today).plusDays(7)) } == true }
        "future" -> open.filter { due(it)?.isAfter(today.plusDays(7)) == true || it.dueDate == null }
        "overdue" -> open.filter { due(it)?.isBefore(today) == true }
        "done" -> tasks.filter { it.status == TaskStatus.DONE && !it.archived }.sortedByDescending { it.completedAt }
        "archived" -> tasks.filter { it.archived }
        else -> open
    }.filter { query.isBlank() || it.title.contains(query, true) || it.description.contains(query, true) || it.tags.contains(query, true) }
        .let { l -> if (filter == "done" || filter == "archived") l else l.sortedWith(compareBy<Task> { it.dueDate ?: Long.MAX_VALUE }.thenByDescending { it.priority }) }
    Column {
        RTopBar("کارها", { nav.popBackStack() }, subtitle = "${Fa.num(open.size)} کار باز") {
            IconButton(onClick = { nav.navigate("taskEdit/0") }) { Icon(Icons.Rounded.AddCircle, "کار جدید", tint = P.cyan, modifier = Modifier.size(30.dp)) }
        }
        Box(Modifier.padding(horizontal = 16.dp)) { RField("جست‌وجو در کارها", query, { query = it }, leading = Icons.Rounded.Search) }
        FilterRow(listOf("today" to "امروز", "tomorrow" to "فردا", "week" to "این هفته", "future" to "آینده", "overdue" to "عقب‌افتاده", "done" to "تکمیل‌شده", "archived" to "آرشیو", "all" to "همهٔ باز"), filter, { filter = it }, P.cyan)
        ScreenList {
            if (shown.isEmpty()) item { EmptyState(Icons.Rounded.TaskAlt, if (filter == "overdue") "هیچ کار عقب‌افتاده‌ای نداری" else "کاری اینجا نیست", "با دکمهٔ + یا ثبت سریع، کار جدید اضافه کن.", P.cyan) }
            items(shown, key = { it.id }) { t -> TaskRow(t, vm, t.projectId?.let { pm[it]?.name }, { nav.navigate("taskEdit/${t.id}") }) }
        }
    }
}

@Composable
fun TaskEditScreen(vm: RadarViewModel, nav: NavHostController, id: Long, projectId: Long) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val orig = remember(id) { tasks.firstOrNull { it.id == id } ?: Task(title = "", projectId = projectId.takeIf { it > 0 }, dueDate = Time.startOfDay(LocalDate.now(Time.zone)) + 18 * 3600_000L) }
    var t by remember(orig) { mutableStateOf(orig) }
    var checklist by remember(orig) { mutableStateOf(decodeChecklist(orig.checklistJson)) }
    var newItem by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var remind by remember(orig) { mutableStateOf(orig.reminderAt != null) }
    val notifLauncher = rememberNotificationPermission()
    Column(Modifier.fillMaxSize()) {
        RTopBar(if (id == 0L) "کار جدید" else "ویرایش کار", { nav.popBackStack() }) {
            if (id != 0L) IconButton(onClick = { vm.archiveTask(t); nav.popBackStack() }) { Icon(Icons.Rounded.Archive, "آرشیو", tint = P.textDim) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            RField("عنوان", t.title, { t = t.copy(title = it) })
            RField("توضیح", t.description, { t = t.copy(description = it) }, singleLine = false, minLines = 2)
            FieldLabel("اولویت"); PriorityPicker(t.priority) { t = t.copy(priority = it) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(t.important, { t = t.copy(important = it) }); Text("مهم است", color = P.text)
                Spacer(Modifier.width(16.dp))
                Checkbox(t.status == TaskStatus.DOING, { t = t.copy(status = if (it) TaskStatus.DOING else TaskStatus.TODO) }, enabled = t.status != TaskStatus.DONE); Text("در حال انجام", color = P.text)
            }
            DateField("موعد", t.dueDate, { t = t.copy(dueDate = it, reminderAt = if (remind) it else null, recurAnchor = if (t.recurAnchor == 1) 1 else 0) }, withTime = true)
            DateField("تاریخ شروع (اختیاری)", t.startDate, { t = t.copy(startDate = it) })
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                Switch(remind, { on -> remind = on; t = t.copy(reminderAt = if (on) (t.dueDate ?: (System.currentTimeMillis() + 3600_000L)) else null); if (on) notifLauncher() })
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("یادآوری با اعلان", color = P.text, style = MaterialTheme.typography.bodyMedium)
                    Text(t.reminderAt?.let { "در " + Jalali.shortDate(Time.date(it)) + " ساعت " + Time.clock(it) } ?: "خاموش", color = P.textDim, style = MaterialTheme.typography.labelSmall)
                }
            }
            if (remind) DateField("زمان یادآوری", t.reminderAt, { t = t.copy(reminderAt = it) }, withTime = true)
            SliderField("زمان تخمینی", t.estimateMinutes, 5..240, { if (it >= 60) Fa.digits("%.1f".format(it / 60f)).replace('.', '٫') + " ساعت" else Fa.num(it) + " دقیقه" }, P.cyan) { t = t.copy(estimateMinutes = (it / 5) * 5) }
            FieldLabel("تکرار")
            ChoiceChips(Recurrence.ALL, t.recurrence, Recurrence::label, { t = t.copy(recurrence = it, recurAnchor = 0) }, color = { P.blue })
            if (t.recurrence != Recurrence.NONE) RepeatEditor(t) { t = it }
            if (projects.isNotEmpty()) {
                FieldLabel("پروژهٔ مرتبط")
                ChoiceChips(listOf<Long?>(null) + projects.filter { it.status != ProjectStatus.ARCHIVED }.map { it.id }, t.projectId, { pid -> if (pid == null) "هیچ" else projects.first { it.id == pid }.name }, { t = t.copy(projectId = it) })
            }
            RField("دسته", t.category, { t = t.copy(category = it) })
            RField("برچسب‌ها", t.tags, { t = t.copy(tags = it) })
            FieldLabel("چک‌لیست")
            checklist.forEachIndexed { i, c ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(c.done, { checklist = checklist.toMutableList().also { l -> l[i] = c.copy(done = it) } })
                    Text(c.title, color = if (c.done) P.textFaint else P.text, modifier = Modifier.weight(1f))
                    IconButton(onClick = { checklist = checklist.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Rounded.Close, "حذف", tint = P.textFaint) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                RField("آیتم جدید", newItem, { newItem = it }, Modifier.weight(1f))
                IconButton(onClick = { if (newItem.isNotBlank()) { checklist = checklist + CheckItem(newItem.trim()); newItem = "" } }) { Icon(Icons.Rounded.AddCircle, "افزودن", tint = P.cyan) }
            }
            RField("یادداشت", t.notes, { t = t.copy(notes = it) }, singleLine = false, minLines = 2)
            if (t.postponeCount > 0) Text("این کار ${Fa.num(t.postponeCount)} بار عقب افتاده است.", color = P.amber, style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(20.dp))
        }
        SaveBar(onSave = { vm.saveTask(t.copy(title = t.title.trim(), checklistJson = encodeChecklist(checklist))); nav.popBackStack() }, enabled = t.title.isNotBlank(),
            onDelete = if (id != 0L) ({ confirm = true }) else null)
    }
    if (confirm) ConfirmDialog("حذف کار", "«${t.title}» برای همیشه حذف شود؟", onConfirm = { confirm = false; vm.deleteTask(orig); nav.popBackStack() }, onDismiss = { confirm = false })
}

/** Asks for POST_NOTIFICATIONS on Android 13+ only when the user turns a reminder on. */
@Composable
fun rememberNotificationPermission(): () -> Unit {
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    return {
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) launcher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
}


/** Details of a repeat rule: every N units, weekdays for weekly, and a live Persian description. */
@Composable
private fun RepeatEditor(t: Task, onChange: (Task) -> Unit) {
    val unit = when (t.recurrence) { Recurrence.DAILY -> "روز"; Recurrence.WEEKLY -> "هفته"; Recurrence.MONTHLY -> "ماه"; else -> "سال" }
    GlassCard(Modifier.fillMaxWidth().padding(top = 6.dp), accent = P.blue, padding = 12.dp) {
        SliderField("هر چند $unit یک بار؟", t.recurInterval.coerceIn(1, 12), 1..12, { if (it == 1) "هر $unit" else "هر ${Fa.num(it)} $unit" }, P.blue) { onChange(t.copy(recurInterval = it)) }
        if (t.recurrence == Recurrence.WEEKLY) {
            FieldLabel("کدام روزها؟ (اگر هیچ‌کدام را انتخاب نکنی، همان روزِ موعد)")
            val days = RecurrenceCalc.parseDays(t.recurDays)
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                RecurrenceCalc.PERSIAN_WEEK.forEach { d ->
                    FilterChip(selected = d in days, onClick = {
                        val n = if (d in days) days - d else days + d
                        onChange(t.copy(recurDays = RecurrenceCalc.encodeDays(n)))
                    }, label = { Text(RecurrenceCalc.dayShort(d)) })
                }
            }
        }
        if (t.recurrence == Recurrence.MONTHLY) {
            val dueDay = t.dueDate?.let { Jalali.fromGregorian(Time.date(it)).d } ?: 1
            val anchor = t.recurAnchor.takeIf { it in 1..31 } ?: dueDay
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(anchor == 1, { on ->
                    if (on) {
                        // Move the due date to the 1st of its Jalali month (or next month if that is already past).
                        val today = LocalDate.now(Time.zone)
                        val j = Jalali.fromGregorian(t.dueDate?.let { Time.date(it) } ?: today)
                        var first = Jalali.toGregorian(JDate(j.y, j.m, 1))
                        if (first.isBefore(today)) first = Jalali.toGregorian(if (j.m == 12) JDate(j.y + 1, 1, 1) else JDate(j.y, j.m + 1, 1))
                        val time = t.dueDate?.let { it - Time.startOfDay(Time.date(it)) } ?: (10 * 3600_000L)
                        val newDue = Time.startOfDay(first) + time
                        onChange(t.copy(recurAnchor = 1, dueDate = newDue, reminderAt = t.reminderAt?.let { newDue }))
                    } else onChange(t.copy(recurAnchor = 0))
                })
                Text("اول هر ماه شمسی", color = P.text)
            }
        }
        Text("خلاصه: " + RecurrenceCalc.describe(t), style = MaterialTheme.typography.labelMedium, color = P.blue)
        Text("وقتی این کار را «انجام شد» بزنی، نوبت بعدی خودکار ساخته می‌شود.", style = MaterialTheme.typography.labelSmall, color = P.textDim)
    }
}
