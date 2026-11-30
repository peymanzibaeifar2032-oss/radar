@file:OptIn(ExperimentalLayoutApi::class)

package com.kasbokar.radar.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import com.kasbokar.radar.ui.*
import java.time.LocalDate

@Composable
fun FinanceScreen(vm: RadarViewModel, nav: NavHostController) {
    val fin by vm.finance.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("all") }
    val today = LocalDate.now(Time.zone)
    val sum = remember(fin) { FinanceCalc.summarize(fin, today) }
    val cur = s.currency
    val shown = when (filter) {
        "open" -> fin.filter { (it.kind == FinKind.RECEIVABLE || it.kind == FinKind.DEBT) && !it.settled }.sortedBy { it.dueDate ?: Long.MAX_VALUE }
        "all" -> fin
        else -> fin.filter { it.kind == filter }
    }
    Column {
        RTopBar("مالی شخصی", { nav.popBackStack() }) {
            IconButton(onClick = { nav.navigate("finEdit/0?kind=EXPENSE") }) { Icon(Icons.Rounded.AddCircle, "ثبت", tint = P.emerald, modifier = Modifier.size(30.dp)) }
        }
        ScreenList {
            item {
                HeroCard(Modifier.fillMaxWidth()) {
                    Text("موجودی محاسباتی", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.8f))
                    Text(Fa.money(sum.balance, cur), style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    Spacer(Modifier.height(10.dp))
                    Row {
                        Column(Modifier.weight(1f)) { Text("درآمد کل", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f)); Text(Fa.moneyShort(sum.income, cur), style = MaterialTheme.typography.titleSmall, color = Color(0xFF6EE7B7)) }
                        Column(Modifier.weight(1f)) { Text("هزینهٔ کل", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f)); Text(Fa.moneyShort(sum.expense, cur), style = MaterialTheme.typography.titleSmall, color = Color(0xFFFDA4AF)) }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("طلب‌های من", Fa.moneyShort(sum.receivables, cur), P.lime, Icons.Rounded.CallReceived, Modifier.weight(1f)) { filter = FinKind.RECEIVABLE }
                    StatTile("بدهی‌های من", Fa.moneyShort(sum.debts, cur), P.orange, Icons.Rounded.CallMade, Modifier.weight(1f)) { filter = FinKind.DEBT }
                }
            }
            if (sum.alerts.isNotEmpty()) item {
                GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp), accent = P.coral) {
                    Text("هشدارها", style = MaterialTheme.typography.titleSmall, color = P.coral)
                    sum.alerts.take(6).forEach { a ->
                        Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(if (a.severe) Icons.Rounded.Error else Icons.Rounded.Info, null, tint = if (a.severe) P.coral else P.amber, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp)); Text(a.text, style = MaterialTheme.typography.bodySmall, color = P.text)
                        }
                    }
                }
            }
            item { SectionHeader("درآمد و هزینهٔ شش ماه اخیر", Icons.Rounded.BarChart, P.emerald) }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    DualBarChart(sum.months.map { Triple(it.label, it.income, it.expense) }, P.emerald, P.coral)
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(P.emerald)); Text(" درآمد   ", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                        Box(Modifier.size(10.dp).clip(CircleShape).background(P.coral)); Text(" هزینه", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                        Spacer(Modifier.weight(1f))
                        val m = sum.months.last()
                        Text("این ماه: ${Fa.moneyShort(m.income - m.expense, cur)}", style = MaterialTheme.typography.labelMedium, color = if (m.income >= m.expense) P.emerald else P.coral)
                    }
                }
            }
            item { CategorySection(fin, cur, today) }
            item { BudgetSection(vm, fin, cur, today) }
            item { SiteImportSection(vm, cur) }
            if (sum.upcomingIn.isNotEmpty() || sum.upcomingOut.isNotEmpty()) {
                item { SectionHeader("موعدهای هفت روز آینده", Icons.Rounded.Event, P.amber) }
                items(sum.upcomingOut + sum.upcomingIn, key = { "u${it.id}" }) { f -> FinanceRow(f, cur, vm) { nav.navigate("finEdit/${f.id}") } }
            }
            item { FilterRow(listOf("all" to "همه", "open" to "تسویه‌نشده", FinKind.INCOME to "درآمد", FinKind.EXPENSE to "هزینه", FinKind.RECEIVABLE to "طلب", FinKind.DEBT to "بدهی"), filter, { filter = it }, P.emerald) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    FinKind.ALL.forEach { k -> OutlinedButton(onClick = { nav.navigate("finEdit/0?kind=$k") }, modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)) { Text("+" + FinKind.label(k), style = MaterialTheme.typography.labelMedium) } }
                }
            }
            if (shown.isEmpty()) item { EmptyState(Icons.Rounded.AccountBalanceWallet, "رکوردی نیست", "درآمد، هزینه، طلب و بدهی‌ات را ثبت کن تا تصویر روشنی داشته باشی.", P.emerald) }
            items(shown, key = { it.id }) { f -> FinanceRow(f, cur, vm) { nav.navigate("finEdit/${f.id}") } }
        }
    }
}

@Composable
fun FinanceEditScreen(vm: RadarViewModel, nav: NavHostController, id: Long, kind: String) {
    val fin by vm.finance.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val orig = remember(id) { fin.firstOrNull { it.id == id } ?: FinanceRecord(kind = kind, title = "", amount = 0, settled = kind == FinKind.INCOME || kind == FinKind.EXPENSE) }
    var f by remember(orig) { mutableStateOf(orig) }
    var confirm by remember { mutableStateOf(false) }
    val open = f.kind == FinKind.RECEIVABLE || f.kind == FinKind.DEBT
    val cats = remember(fin, f.kind) { fin.filter { it.kind == f.kind && it.category.isNotBlank() }.groupingBy { it.category }.eachCount().entries.sortedByDescending { it.value }.take(6).map { it.key } }
    Column(Modifier.fillMaxSize()) {
        RTopBar(if (id == 0L) "ثبت ${FinKind.label(f.kind)}" else "ویرایش رکورد مالی", { nav.popBackStack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            FieldLabel("نوع")
            ChoiceChips(FinKind.ALL, f.kind, FinKind::label, { k -> f = f.copy(kind = k, settled = if (k == FinKind.INCOME || k == FinKind.EXPENSE) true else f.settled && (f.kind == FinKind.RECEIVABLE || f.kind == FinKind.DEBT)) },
                color = { when (it) { FinKind.INCOME -> P.emerald; FinKind.EXPENSE -> P.coral; FinKind.RECEIVABLE -> P.lime; else -> P.orange } })
            RField(if (open) (if (f.kind == FinKind.RECEIVABLE) "از چه کسی / بابت چه؟" else "به چه کسی / بابت چه؟") else "عنوان", f.title, { f = f.copy(title = it) })
            MoneyField("مبلغ (${s.currency})", f.amount, s.currency) { f = f.copy(amount = it) }
            RField("دسته", f.category, { f = f.copy(category = it) })
            if (cats.isNotEmpty()) ChoiceChips(cats, f.category, { it }, { f = f.copy(category = it) }, color = { P.textDim })
            DateField("تاریخ", f.date, { f = f.copy(date = it ?: System.currentTimeMillis()) })
            if (open) {
                DateField(if (f.kind == FinKind.RECEIVABLE) "موعد دریافت" else "موعد پرداخت", f.dueDate, { f = f.copy(dueDate = it) })
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(f.settled, { f = f.copy(settled = it) }); Spacer(Modifier.width(8.dp))
                    Text(if (f.kind == FinKind.RECEIVABLE) "دریافت شده" else "پرداخت شده", color = P.text)
                }
            }
            if (projects.isNotEmpty()) {
                FieldLabel("پروژهٔ مرتبط")
                ChoiceChips(listOf<Long?>(null) + projects.map { it.id }, f.projectId, { pid -> if (pid == null) "هیچ" else projects.first { it.id == pid }.name }, { f = f.copy(projectId = it) })
            }
            RField("توضیح", f.note, { f = f.copy(note = it) }, singleLine = false, minLines = 2)
            if (f.sourceId.isNotBlank()) Pill("از سایت · ورود با فایل خروجی سایت", P.cyan, Modifier.padding(top = 8.dp), Icons.Rounded.CloudDownload)
            Spacer(Modifier.height(20.dp))
        }
        SaveBar(onSave = { vm.saveFinance(f.copy(title = f.title.trim())); nav.popBackStack() }, enabled = f.title.isNotBlank() && f.amount > 0, onDelete = if (id != 0L) ({ confirm = true }) else null)
    }
    if (confirm) ConfirmDialog("حذف رکورد", "«${f.title}» حذف شود؟", onConfirm = { confirm = false; vm.deleteFinance(orig); nav.popBackStack() }, onDismiss = { confirm = false })
}

// ------------------------------------------------------------------ v1.1: categories, month comparison, budgets

private val CHART_COLORS = listOf(0xFF7C4DFF, 0xFF22D3EE, 0xFFF59E0B, 0xFFF472B6, 0xFF34D399, 0xFF60A5FA, 0xFFFB7185, 0xFFA3E635).map { Color(it) }

@Composable
fun DonutChart(parts: List<Pair<Float, Color>>, modifier: Modifier = Modifier, center: @Composable () -> Unit = {}) {
    val track = P.surface2
    Box(modifier, contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
            val stroke = size.minDimension * 0.16f
            val inset = stroke / 2
            val arcSize = androidx.compose.ui.geometry.Size(size.minDimension - stroke, size.minDimension - stroke)
            val topLeft = androidx.compose.ui.geometry.Offset((size.width - arcSize.width) / 2, (size.height - arcSize.height) / 2)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            var start = -90f
            val total = parts.sumOf { it.first.toDouble() }.toFloat().coerceAtLeast(0.0001f)
            parts.forEach { (v, c) ->
                val sweep = v / total * 360f
                if (sweep > 0.5f) drawArc(c, start, (sweep - 1.2f).coerceAtLeast(0.5f), false, topLeft, arcSize, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Butt))
                start += sweep
            }
        }
        center()
    }
}

private fun changeText(pct: Int?): String = when {
    pct == null -> "ماه قبل: —"
    pct > 0 -> "▲ ${Fa.percent(pct)} بیشتر از ماه قبل"
    pct < 0 -> "▼ ${Fa.percent(-pct)} کمتر از ماه قبل"
    else -> "مثل ماه قبل"
}

@Composable
private fun CategorySection(fin: List<FinanceRecord>, cur: String, today: LocalDate) {
    var back by rememberSaveable { mutableIntStateOf(0) }
    val cats = remember(fin, back) { FinanceInsights.byCategory(fin, today, back) }
    val cmp = remember(fin, back) { FinanceInsights.compare(fin, today, back) }
    Column {
        SectionHeader("خرج‌ها به تفکیک دسته", Icons.Rounded.DonutLarge, P.violetSoft)
        FilterRow(listOf("0" to "این ماه", "1" to "ماه قبل", "2" to "دو ماه قبل"), back.toString(), { back = it.toInt() }, P.violet)
        GlassCard(Modifier.fillMaxWidth(), accent = P.violet) {
            Text("مقایسهٔ ${cmp.title} با ${cmp.prevTitle}", style = MaterialTheme.typography.titleSmall, color = P.text)
            Row(Modifier.padding(top = 6.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("هزینه", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                    AutoSizeText(Fa.money(cmp.expense, cur), MaterialTheme.typography.titleSmall, P.coral)
                    Text(changeText(cmp.expenseChangePct), style = MaterialTheme.typography.labelSmall, color = if ((cmp.expenseChangePct ?: 0) > 0) P.coral else P.emerald)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("درآمد", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                    AutoSizeText(Fa.money(cmp.income, cur), MaterialTheme.typography.titleSmall, P.emerald)
                    Text(changeText(cmp.incomeChangePct), style = MaterialTheme.typography.labelSmall, color = if ((cmp.incomeChangePct ?: 0) >= 0) P.emerald else P.coral)
                }
            }
            if (cats.isEmpty()) {
                Text("در این ماه هزینه‌ای ثبت نشده.", style = MaterialTheme.typography.bodySmall, color = P.textDim, modifier = Modifier.padding(top = 10.dp))
            } else {
                Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    DonutChart(cats.mapIndexed { i, c -> c.amount.toFloat() to CHART_COLORS[i % CHART_COLORS.size] }, Modifier.size(130.dp)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("جمع", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                            Text(Fa.moneyShort(cats.sumOf { it.amount }, ""), style = MaterialTheme.typography.titleSmall, color = P.text)
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        cats.take(6).forEachIndexed { i, c ->
                            Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(9.dp).clip(CircleShape).background(CHART_COLORS[i % CHART_COLORS.size])); Spacer(Modifier.width(6.dp))
                                Text(c.category, style = MaterialTheme.typography.labelMedium, color = P.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(Fa.percent((c.share * 100).toInt()), style = MaterialTheme.typography.labelMedium, color = P.textDim)
                            }
                        }
                    }
                }
                cats.forEachIndexed { i, c ->
                    Column(Modifier.padding(top = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(c.category, style = MaterialTheme.typography.bodyMedium, color = P.text, modifier = Modifier.weight(1f))
                            Text(Fa.money(c.amount, cur), style = MaterialTheme.typography.labelLarge, color = P.text)
                        }
                        LinearBar(c.share, CHART_COLORS[i % CHART_COLORS.size], Modifier.fillMaxWidth().padding(vertical = 3.dp), 6.dp)
                        Text(changeText(c.changePct), style = MaterialTheme.typography.labelSmall, color = when { (c.changePct ?: 0) > 0 -> P.coral; (c.changePct ?: 0) < 0 -> P.emerald; else -> P.textDim })
                    }
                }
            }
        }
    }
}

@Composable
private fun BudgetSection(vm: RadarViewModel, fin: List<FinanceRecord>, cur: String, today: LocalDate) {
    val budgets by vm.budgets.collectAsStateWithLifecycle()
    val st = remember(fin, budgets) { FinanceInsights.budgets(fin, budgets, today) }
    var edit by remember { mutableStateOf<Budget?>(null) }
    var adding by remember { mutableStateOf(false) }
    Column {
        SectionHeader("بودجهٔ ماهانه", Icons.Rounded.Savings, P.amber, "+ بودجه", { adding = true })
        GlassCard(Modifier.fillMaxWidth(), accent = P.amber) {
            if (st.isEmpty()) Text("برای هر دستهٔ هزینه یک سقف ماهانه بگذار؛ اگر به ۸۰٪ رسید یا رد شد، RADAR یک اعلان محلی می‌دهد.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
            st.forEach { b ->
                val color = when { b.exceeded -> P.coral; b.warning -> P.amber; else -> P.emerald }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { edit = b.budget }.padding(vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(b.budget.category, style = MaterialTheme.typography.bodyMedium, color = P.text, modifier = Modifier.weight(1f))
                        Text(Fa.percent((b.ratio * 100).toInt()), style = MaterialTheme.typography.labelLarge, color = color)
                    }
                    LinearBar(b.ratio.coerceAtMost(1f), color, Modifier.fillMaxWidth().padding(vertical = 3.dp), 8.dp)
                    Text(
                        "${Fa.money(b.spent, cur)} از ${Fa.money(b.budget.monthlyLimit, cur)}" +
                            if (b.exceeded) " · ${Fa.money(-b.remaining, cur)} بیشتر از سقف" else " · ${Fa.money(b.remaining, cur)} مانده",
                        style = MaterialTheme.typography.labelSmall, color = if (b.exceeded) P.coral else P.textDim,
                    )
                }
            }
        }
    }
    if (adding || edit != null) {
        val cats = remember(fin) { fin.filter { it.kind == FinKind.EXPENSE }.map { FinanceInsights.cat(it) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.take(8) }
        BudgetDialog(edit, cats, cur, onSave = { c, l -> vm.saveBudget(c, l); adding = false; edit = null },
            onDelete = edit?.let { b -> { vm.deleteBudget(b); edit = null } }, onDismiss = { adding = false; edit = null })
    }
}

@Composable
private fun BudgetDialog(b: Budget?, cats: List<String>, cur: String, onSave: (String, Long) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var cat by remember { mutableStateOf(b?.category ?: cats.firstOrNull() ?: "") }
    var limit by remember { mutableLongStateOf(b?.monthlyLimit ?: 0L) }
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = P.surface,
        title = { Text(if (b == null) "بودجهٔ جدید" else "ویرایش بودجه", color = P.text) },
        text = {
            Column {
                RField("دستهٔ هزینه", cat, { if (b == null) cat = it })
                if (b == null && cats.isNotEmpty()) ChoiceChips(cats, cat, { it }, { cat = it }, color = { P.amber })
                MoneyField("سقف ماهانه ($cur)", limit, cur) { limit = it }
                Text("ماه‌ها بر اساس تقویم شمسی حساب می‌شوند. این اطلاعات فقط روی گوشی می‌ماند.", style = MaterialTheme.typography.labelSmall, color = P.textDim)
            }
        },
        confirmButton = { TextButton(onClick = { onSave(cat, limit) }, enabled = cat.isNotBlank() && limit > 0) { Text("ذخیره") } },
        dismissButton = {
            Row {
                onDelete?.let { TextButton(onClick = it) { Text("حذف", color = P.coral) } }
                TextButton(onClick = onDismiss) { Text("انصراف") }
            }
        },
    )
}

// ------------------------------------------------------------------ Goals

@Composable
fun GoalsScreen(vm: RadarViewModel, nav: NavHostController) {
    val goals by vm.goals.collectAsStateWithLifecycle()
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val today = LocalDate.now(Time.zone)
    val active = goals.filter { !it.archived && it.completedAt == null }
    val done = goals.filter { it.completedAt != null && !it.archived }
    val completedTasks = tasks.count { it.status == TaskStatus.DONE }
    val best = goals.maxOfOrNull { it.bestStreak } ?: 0
    // Achievements are derived only from real progress.
    val achievements = listOf(
        Triple("اولین هدف محقق شد", done.isNotEmpty(), Icons.Rounded.EmojiEvents),
        Triple("۷ روز پیاپی", best >= 7, Icons.Rounded.LocalFireDepartment),
        Triple("۳۰ روز پیاپی", best >= 30, Icons.Rounded.Whatshot),
        Triple("۵۰ کار انجام‌شده", completedTasks >= 50, Icons.Rounded.TaskAlt),
        Triple("۲۰۰ کار انجام‌شده", completedTasks >= 200, Icons.Rounded.MilitaryTech),
        Triple("۵ هدف محقق", done.size >= 5, Icons.Rounded.WorkspacePremium),
    )
    Column {
        RTopBar("اهداف و رشد", { nav.popBackStack() }, subtitle = "${Fa.num(active.size)} هدف فعال · ${Fa.num(done.size)} محقق‌شده") {
            IconButton(onClick = { nav.navigate("goalEdit/0") }) { Icon(Icons.Rounded.AddCircle, "هدف جدید", tint = P.blue, modifier = Modifier.size(30.dp)) }
        }
        ScreenList {
            item {
                GlassCard(Modifier.fillMaxWidth(), accent = P.blue) {
                    Text("نشان‌های واقعی", style = MaterialTheme.typography.titleSmall, color = P.text)
                    Text("فقط با پیشرفت واقعی باز می‌شوند.", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                    Spacer(Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        achievements.forEach { (l, ok, ic) -> Pill(l, if (ok) P.amber else P.textFaint, icon = if (ok) ic else Icons.Rounded.Lock) }
                    }
                }
            }
            if (active.isEmpty()) item { EmptyState(Icons.Rounded.Flag, "هدفی تعریف نشده", "هدف مالی، یادگیری یا عادت روزانه بساز و پیشرفتش را ببین.", P.blue, "تعریف هدف") { nav.navigate("goalEdit/0") } }
            items(active, key = { it.id }) { g -> GoalCard(g, vm, today) { nav.navigate("goalEdit/${g.id}") } }
            if (done.isNotEmpty()) {
                item { SectionHeader("محقق‌شده‌ها", Icons.Rounded.EmojiEvents, P.amber) }
                items(done, key = { "d${it.id}" }) { g -> GoalCard(g, vm, today) { nav.navigate("goalEdit/${g.id}") } }
            }
        }
    }
}

@Composable
private fun GoalCard(g: Goal, vm: RadarViewModel, today: LocalDate, onClick: () -> Unit) {
    val habit = g.kind == GoalKind.DAILY || g.kind == GoalKind.WEEKLY
    val pr = GoalCalc.progress(g)
    val streak = GoalCalc.liveStreak(g, today)
    val checkedToday = g.lastCheckIn?.let { if (g.kind == GoalKind.WEEKLY) Time.weekStart(Time.date(it)) == Time.weekStart(today) else Time.date(it) == today } == true
    GlassCard(Modifier.fillMaxWidth().padding(vertical = 5.dp), accent = if (g.completedAt != null) P.amber else null, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProgressRing(pr / 100f, 58.dp, 7.dp, track = P.blue.copy(alpha = 0.15f), colors = listOf(P.blue, P.cyan)) { Text(Fa.percent(pr), style = MaterialTheme.typography.labelMedium, color = P.text) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(g.title, style = MaterialTheme.typography.titleSmall, color = P.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val numFmt = { d: Double -> if (g.kind == GoalKind.FINANCIAL) Fa.moneyShort(d.toLong(), "") else Fa.num(d.toLong()) }
                Text("${GoalKind.label(g.kind)} · ${numFmt(g.current)} از ${numFmt(g.target)} ${g.unit}", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    if (habit) Pill("${Fa.num(streak)} پیاپی · رکورد ${Fa.num(g.bestStreak)}", if (streak > 0) P.orange else P.textFaint, icon = Icons.Rounded.LocalFireDepartment)
                    g.deadline?.let { Pill("تا " + Jalali.shortDate(Time.date(it)), P.cyan) }
                }
            }
            if (habit && g.completedAt == null) {
                FilledTonalButton(onClick = { vm.checkIn(g) }, enabled = !checkedToday) { Text(if (checkedToday) "ثبت شد" else if (g.kind == GoalKind.WEEKLY) "این هفته ✓" else "امروز ✓") }
            }
        }
        val ms = decodeChecklist(g.milestonesJson)
        if (ms.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                ms.forEach { m -> Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(if (m.done) P.blue else P.blue.copy(alpha = 0.18f))) }
            }
            Text("${Fa.num(ms.count { it.done })} از ${Fa.num(ms.size)} نقطهٔ عطف", style = MaterialTheme.typography.labelSmall, color = P.textFaint, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

@Composable
fun GoalEditScreen(vm: RadarViewModel, nav: NavHostController, id: Long) {
    val goals by vm.goals.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val orig = remember(id) { goals.firstOrNull { it.id == id } ?: Goal(title = "") }
    var g by remember(orig) { mutableStateOf(orig) }
    var ms by remember(orig) { mutableStateOf(decodeChecklist(orig.milestonesJson)) }
    var newMs by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf(false) }
    var targetText by remember(orig) { mutableStateOf(if (orig.target == 0.0) "" else orig.target.toLong().toString()) }
    var currentText by remember(orig) { mutableStateOf(if (orig.current == 0.0) "" else orig.current.toLong().toString()) }
    Column(Modifier.fillMaxSize()) {
        RTopBar(if (id == 0L) "هدف جدید" else "هدف", { nav.popBackStack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            RField("عنوان هدف", g.title, { g = g.copy(title = it) })
            FieldLabel("نوع")
            ChoiceChips(GoalKind.ALL, g.kind, GoalKind::label, { g = g.copy(kind = it) }, color = { P.blue })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RField("مقدار فعلی", currentText, { v -> currentText = Fa.normalizeDigits(v).filter { it.isDigit() }; g = g.copy(current = currentText.toDoubleOrNull() ?: 0.0) }, Modifier.weight(1f), keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
                RField("هدف نهایی", targetText, { v -> targetText = Fa.normalizeDigits(v).filter { it.isDigit() }; g = g.copy(target = targetText.toDoubleOrNull() ?: 0.0) }, Modifier.weight(1f), keyboard = androidx.compose.ui.text.input.KeyboardType.Number)
            }
            RField("واحد (مثلاً تومان، کیلو، فصل، روز)", g.unit, { g = g.copy(unit = it) })
            if (g.target > 0) { Text("پیشرفت: " + Fa.percent(GoalCalc.progress(g)), color = P.blue, style = MaterialTheme.typography.labelLarge); LinearBar(GoalCalc.progress(g) / 100f, P.blue) }
            DateField("مهلت", g.deadline, { g = g.copy(deadline = it) })
            if (projects.isNotEmpty()) {
                FieldLabel("پروژهٔ مرتبط")
                ChoiceChips(listOf<Long?>(null) + projects.map { it.id }, g.projectId, { pid -> if (pid == null) "هیچ" else projects.first { it.id == pid }.name }, { g = g.copy(projectId = it) })
            }
            FieldLabel("نقاط عطف (Milestone)")
            ms.forEachIndexed { i, m ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(m.done, { ms = ms.toMutableList().also { l -> l[i] = m.copy(done = it) } })
                    Text(m.title, color = P.text, modifier = Modifier.weight(1f))
                    IconButton(onClick = { ms = ms.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Rounded.Close, "حذف", tint = P.textFaint) }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                RField("نقطهٔ عطف جدید", newMs, { newMs = it }, Modifier.weight(1f))
                IconButton(onClick = { if (newMs.isNotBlank()) { ms = ms + CheckItem(newMs.trim()); newMs = "" } }) { Icon(Icons.Rounded.AddCircle, "افزودن", tint = P.blue) }
            }
            if (id != 0L) Row(verticalAlignment = Alignment.CenterVertically) { Checkbox(g.archived, { g = g.copy(archived = it) }); Text("آرشیو", color = P.text) }
            Spacer(Modifier.height(20.dp))
        }
        SaveBar(onSave = { vm.saveGoal(g.copy(title = g.title.trim(), milestonesJson = encodeChecklist(ms))); nav.popBackStack() }, enabled = g.title.isNotBlank() && g.target > 0, onDelete = if (id != 0L) ({ confirm = true }) else null)
    }
    if (confirm) ConfirmDialog("حذف هدف", "«${g.title}» حذف شود؟", onConfirm = { confirm = false; vm.deleteGoal(orig); nav.popBackStack() }, onDismiss = { confirm = false })
}

// ------------------------------------------------------------------ Decisions

@Composable
fun DecisionsScreen(vm: RadarViewModel, nav: NavHostController) {
    val decs by vm.decisions.collectAsStateWithLifecycle()
    val today = LocalDate.now(Time.zone)
    Column {
        RTopBar("اتاق تصمیم", { nav.popBackStack() }, subtitle = "گزینه‌ها را کنار هم بسنج") {
            IconButton(onClick = { nav.navigate("decision/0") }) { Icon(Icons.Rounded.AddCircle, "تصمیم جدید", tint = P.violetSoft, modifier = Modifier.size(30.dp)) }
        }
        ScreenList {
            if (decs.isEmpty()) item { EmptyState(Icons.Rounded.Balance, "تصمیمی ثبت نشده", "برای تصمیم‌های مهم گزینه‌ها، مزایا، معایب، هزینه و ریسک را مقایسه کن.", P.violetSoft, "شروع") { nav.navigate("decision/0") } }
            items(decs, key = { it.id }) { d ->
                val opts = decodeOptions(d.optionsJson)
                val best = DecisionCalc.best(opts)
                GlassCard(Modifier.fillMaxWidth().padding(vertical = 5.dp), accent = if (d.chosen.isBlank()) P.violet else P.emerald, onClick = { nav.navigate("decision/${d.id}") }) {
                    Text(d.title, style = MaterialTheme.typography.titleSmall, color = P.text)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                        Pill("${Fa.num(opts.size)} گزینه", P.textDim)
                        if (d.chosen.isNotBlank()) Pill("انتخاب: ${d.chosen}", P.emerald, icon = Icons.Rounded.Check)
                        else best?.let { Pill("پیشتاز: ${it.name}", P.violetSoft) }
                        d.reviewAt?.let { Pill("بازبینی " + Time.relative(it, today), P.amber) }
                    }
                }
            }
        }
    }
}

@Composable
fun DecisionEditScreen(vm: RadarViewModel, nav: NavHostController, id: Long) {
    val decs by vm.decisions.collectAsStateWithLifecycle()
    val orig = remember(id) { decs.firstOrNull { it.id == id } ?: Decision(title = "") }
    var d by remember(orig) { mutableStateOf(orig) }
    var opts by remember(orig) { mutableStateOf(decodeOptions(orig.optionsJson).ifEmpty { listOf(DecisionOption("گزینهٔ اول"), DecisionOption("گزینهٔ دوم")) }) }
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        RTopBar(if (id == 0L) "تصمیم جدید" else "اتاق تصمیم", { nav.popBackStack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            RField("مسئله چیست؟", d.title, { d = d.copy(title = it) })
            RField("توضیحات", d.description, { d = d.copy(description = it) }, singleLine = false, minLines = 2)
            RField("هدف از این تصمیم", d.goal, { d = d.copy(goal = it) })
            SectionHeader("مقایسهٔ گزینه‌ها", Icons.Rounded.CompareArrows, P.violetSoft)
            // Comparison table
            GlassCard(Modifier.fillMaxWidth(), accent = P.violet, padding = 10.dp) {
                Row { listOf("گزینه", "فایده", "هزینه", "ریسک", "زمان", "امتیاز").forEachIndexed { i, h -> Text(h, Modifier.weight(if (i == 0) 2f else 1f), style = MaterialTheme.typography.labelSmall, color = P.textDim) } }
                val bestName = DecisionCalc.best(opts)?.name
                opts.forEach { o ->
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(o.name, Modifier.weight(2f), style = MaterialTheme.typography.bodySmall, color = if (o.name == bestName) P.emerald else P.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        listOf(o.benefit, o.costScore, o.riskScore, o.timeScore).forEach { Text(Fa.num(it), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = P.text) }
                        Text(Fa.num(DecisionCalc.optionScore(o)), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = if (o.name == bestName) P.emerald else P.violetSoft)
                    }
                }
                Text("فایده دو برابر حساب می‌شود؛ هزینه، ریسک و زمانِ بیشتر امتیاز را کم می‌کند.", style = MaterialTheme.typography.labelSmall, color = P.textFaint)
            }
            opts.forEachIndexed { i, o ->
                fun upd(n: DecisionOption) { opts = opts.toMutableList().also { it[i] = n } }
                GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RField("نام گزینه", o.name, { upd(o.copy(name = it)) }, Modifier.weight(1f))
                        if (opts.size > 1) IconButton(onClick = { opts = opts.filterIndexed { j, _ -> j != i } }) { Icon(Icons.Rounded.DeleteOutline, "حذف گزینه", tint = P.coral) }
                    }
                    RField("مزایا", o.pros, { upd(o.copy(pros = it)) }, singleLine = false)
                    RField("معایب", o.cons, { upd(o.copy(cons = it)) }, singleLine = false)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        RField("هزینه", o.cost, { upd(o.copy(cost = it)) }, Modifier.weight(1f)); RField("زمان", o.time, { upd(o.copy(time = it)) }, Modifier.weight(1f))
                    }
                    RField("نتیجهٔ احتمالی", o.outcome, { upd(o.copy(outcome = it)) })
                    SliderField("فایده", o.benefit, 1..10, { Fa.num(it) }, P.emerald) { upd(o.copy(benefit = it)) }
                    SliderField("هزینه (بیشتر = بدتر)", o.costScore, 1..10, { Fa.num(it) }, P.coral) { upd(o.copy(costScore = it)) }
                    SliderField("ریسک (بیشتر = بدتر)", o.riskScore, 1..10, { Fa.num(it) }, P.orange) { upd(o.copy(riskScore = it)) }
                    SliderField("زمان (بیشتر = بدتر)", o.timeScore, 1..10, { Fa.num(it) }, P.cyan) { upd(o.copy(timeScore = it)) }
                }
            }
            TextButton(onClick = { opts = opts + DecisionOption("گزینهٔ ${Fa.num(opts.size + 1)}") }) { Icon(Icons.Rounded.Add, null); Text("افزودن گزینه") }
            SectionHeader("نتیجه", Icons.Rounded.Gavel, P.emerald)
            ChoiceChips(listOf("") + opts.map { it.name }, d.chosen, { if (it.isBlank()) "هنوز تصمیم نگرفته‌ام" else it }, { d = d.copy(chosen = it, decidedAt = if (it.isBlank()) null else (d.decidedAt ?: System.currentTimeMillis())) }, color = { P.emerald })
            RField("علت انتخاب", d.reason, { d = d.copy(reason = it) }, singleLine = false, minLines = 2)
            DateField("تاریخ تصمیم", d.decidedAt, { d = d.copy(decidedAt = it) })
            DateField("تاریخ بازبینی", d.reviewAt, { d = d.copy(reviewAt = it) })
            Spacer(Modifier.height(20.dp))
        }
        SaveBar(onSave = { vm.saveDecision(d.copy(title = d.title.trim(), optionsJson = encodeOptions(opts.filter { it.name.isNotBlank() }))); nav.popBackStack() }, enabled = d.title.isNotBlank(), onDelete = if (id != 0L) ({ confirm = true }) else null)
    }
    if (confirm) ConfirmDialog("حذف تصمیم", "«${d.title}» حذف شود؟", onConfirm = { confirm = false; vm.deleteDecision(orig); nav.popBackStack() }, onDismiss = { confirm = false })
}

// ------------------------------------------------------------------ v1.2: import from the site export file (local file, no network)

@Composable
private fun SiteImportSection(vm: RadarViewModel, cur: String) {
    val lastBatch by vm.lastImportBatch.collectAsStateWithLifecycle()
    var preview by remember { mutableStateOf<Pair<SiteImport.Parsed, SiteImport.Plan>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmUndo by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            vm.readSiteFile(uri) { r ->
                busy = false
                r.onSuccess { preview = it }.onFailure { error = (it as? SiteImport.ImportException)?.message ?: "خواندن فایل ناموفق بود." }
            }
        }
    }
    GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CloudDownload, null, tint = P.cyan, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("ورود از فایل سایت", style = MaterialTheme.typography.titleSmall, color = P.text)
        }
        Text("فایل «radar-finance-…json» را از پنل سایت بگیر و این‌جا انتخاب کن. فقط تاریخ، مبلغ، نوع و دسته وارد می‌شود؛ ردیف‌های تکراری دوباره اضافه نمی‌شوند.",
            style = MaterialTheme.typography.bodySmall, color = P.textDim, modifier = Modifier.padding(top = 4.dp))
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) }, enabled = !busy) {
                Icon(Icons.Rounded.Upload, null); Spacer(Modifier.width(6.dp)); Text(if (busy) "در حال خواندن…" else "انتخاب فایل")
            }
            if (lastBatch != null) TextButton(onClick = { confirmUndo = true }) { Text("برگرداندن ورود آخر", color = P.coral) }
        }
    }
    preview?.let { (parsed, plan) ->
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("پیش‌نمایش ورود از سایت") },
            text = {
                Column {
                    Text("ردیف تازه: ${Fa.num(plan.fresh.size.toLong())}", color = P.text)
                    Text("درآمد: ${Fa.money(plan.incomeTotal, cur)}", color = P.emerald)
                    Text("هزینه: ${Fa.money(plan.expenseTotal, cur)}", color = P.coral)
                    if (plan.firstDate != null && plan.lastDate != null) Text("از ${Jalali.shortDate(plan.firstDate, true)} تا ${Jalali.shortDate(plan.lastDate, true)}", color = P.textDim)
                    if (plan.duplicates > 0) Text("تکراری (قبلاً وارد شده، رد می‌شود): ${Fa.num(plan.duplicates.toLong())}", color = P.textDim)
                    if (plan.skippedInvalid > 0) Text("ردیف نامعتبر (رد می‌شود): ${Fa.num(plan.skippedInvalid.toLong())}", color = P.amber)
                    Text("پیش از ورود یک نسخهٔ پشتیبان داخلی خودکار ساخته می‌شود.", style = MaterialTheme.typography.bodySmall, color = P.textFaint, modifier = Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = { vm.importSite(parsed); preview = null }, enabled = plan.fresh.isNotEmpty()) { Text("ورود ${Fa.num(plan.fresh.size.toLong())} ردیف") }
            },
            dismissButton = { TextButton(onClick = { preview = null }) { Text("انصراف") } },
        )
    }
    error?.let { msg ->
        AlertDialog(onDismissRequest = { error = null }, title = { Text("فایل قابل ورود نیست") }, text = { Text(msg) },
            confirmButton = { TextButton(onClick = { error = null }) { Text("باشه") } })
    }
    if (confirmUndo) ConfirmDialog("برگرداندن ورود آخر", "همهٔ ردیف‌هایی که در آخرین ورود از فایل سایت اضافه شدند حذف می‌شوند (حتی اگر بعداً ویرایششان کرده باشی). رکوردهایی که خودت در اپ ثبت کرده‌ای دست نمی‌خورند.",
        confirm = "برگرداندن", onConfirm = { confirmUndo = false; vm.undoLastImport() }, onDismiss = { confirmUndo = false })
}
