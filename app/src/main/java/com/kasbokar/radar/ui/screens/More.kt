package com.kasbokar.radar.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.kasbokar.radar.BuildConfig
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import com.kasbokar.radar.notify.Notifier
import com.kasbokar.radar.ui.*
import java.time.LocalDate

@Composable
private fun MoreTile(title: String, sub: String, icon: ImageVector, color: Color, modifier: Modifier, onClick: () -> Unit) {
    GlassCard(modifier, accent = color, onClick = onClick, padding = 14.dp) {
        IconBadge(icon, color, 42.dp, 22.dp)
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleSmall, color = P.text)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = P.textDim, maxLines = 1)
    }
}

@Composable
fun MoreScreen(vm: RadarViewModel, nav: NavHostController) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val fin by vm.finance.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val decs by vm.decisions.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val today = LocalDate.now(Time.zone)
    val bal = FinanceCalc.summarize(fin, today).balance
    Column {
        RTopBar("بیشتر", subtitle = if (s.name.isNotBlank()) "پروفایل ${s.name}" else "ابزارها و تنظیمات")
        ScreenList {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MoreTile("کارها", "${Fa.num(tasks.count { it.status != TaskStatus.DONE && !it.archived })} باز", Icons.Rounded.TaskAlt, P.cyan, Modifier.weight(1f)) { nav.navigate("tasks?filter=today") }
                    MoreTile("مالی شخصی", Fa.moneyShort(bal, s.currency), Icons.Rounded.AccountBalanceWallet, P.emerald, Modifier.weight(1f)) { nav.navigate("finance") }
                }
            }
            item {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MoreTile("اهداف و رشد", "${Fa.num(goals.count { !it.archived && it.completedAt == null })} فعال", Icons.Rounded.Flag, P.blue, Modifier.weight(1f)) { nav.navigate("goals") }
                    MoreTile("اتاق تصمیم", "${Fa.num(decs.count { it.chosen.isBlank() })} باز", Icons.Rounded.Balance, P.violetSoft, Modifier.weight(1f)) { nav.navigate("decisions") }
                }
            }
            item {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MoreTile("حافظه", "یادداشت‌ها و درس‌ها", Icons.Rounded.Psychology, P.violetSoft, Modifier.weight(1f)) { nav.navigate("memory") }
                }
            }
            item {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MoreTile("گزارش‌ها", "هفتگی و ماهانه", Icons.Rounded.Insights, P.amber, Modifier.weight(1f)) { nav.navigate("reports") }
                    MoreTile("جست‌وجو", "در همهٔ بخش‌ها", Icons.Rounded.TravelExplore, P.pink, Modifier.weight(1f)) { nav.navigate("search") }
                }
            }
            item {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MoreTile("تقویم شمسی", Jalali.monthTitle(today), Icons.Rounded.CalendarMonth, P.cyan, Modifier.weight(1f)) { nav.navigate("calendar") }
                    MoreTile("به‌روزرسانی", "نسخهٔ ${Fa.digits(BuildConfig.VERSION_NAME)}", Icons.Rounded.SystemUpdate, P.lime, Modifier.weight(1f)) { nav.navigate("updates") }
                }
            }
            item { SectionHeader("تنظیمات و امنیت", Icons.Rounded.Settings, P.textDim) }
            item { SettingRow("پشتیبان‌گیری و بازیابی", (if (s.lastBackupAt == 0L) "هنوز پشتیبان دستی نگرفته‌ای" else "آخرین: " + Jalali.shortDate(Time.date(s.lastBackupAt), true)) + if (s.autoBackup) " · خودکار روشن" else " · خودکار خاموش", Icons.Rounded.CloudUpload, P.emerald) { nav.navigate("backup") } }
            item { SettingRow("قفل اپ", if (s.lockEnabled) "فعال" + if (s.biometric) " + اثر انگشت" else "" else "خاموش", Icons.Rounded.Lock, P.coral) { nav.navigate("security") } }
            item { SettingRow("اعلان‌ها و یادآوری", "انتخاب نوع اعلان‌ها", Icons.Rounded.NotificationsActive, P.amber) { nav.navigate("notifSettings") } }
            item { SettingRow("ظاهر، نام و واحد پول", "تم، پروفایل، تومان/ریال", Icons.Rounded.Palette, P.violetSoft) { nav.navigate("settings") } }
            item { SettingRow("بررسی نسخهٔ جدید", if (s.updateCheck) "روشن" else "خاموش", Icons.Rounded.SystemUpdate, P.lime) { nav.navigate("updates") } }
            item { SettingRow("تحقیق رادار", if (s.researchEnabled) "تحقیق‌ها، اتصال و حریم خصوصی" else "خاموش", Icons.Rounded.TravelExplore, P.cyan) { nav.navigate("researchAll") } }
            item {
                GlassCard(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadarLogo(36); Spacer(Modifier.width(10.dp))
                        Column {
                            Text("RADAR — Personal Life & Project Intelligence", style = MaterialTheme.typography.labelLarge, color = P.text)
                            Text("نسخهٔ ${Fa.digits(BuildConfig.VERSION_NAME)} · داده‌ها فقط روی گوشی · بدون ارسال داده", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, sub: String, icon: ImageVector, color: Color, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp), onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, color, 38.dp, 20.dp); Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.titleSmall, color = P.text); Text(sub, style = MaterialTheme.typography.labelSmall, color = P.textDim) }
            Icon(Icons.Rounded.ChevronLeft, null, tint = P.textFaint)
        }
    }
}

@Composable
fun ReportsScreen(vm: RadarViewModel, nav: NavHostController) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val opps by vm.opportunities.collectAsStateWithLifecycle()
    val fin by vm.finance.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val act by vm.activity.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    var period by remember { mutableStateOf("week") }
    val today = LocalDate.now(Time.zone)
    val r = remember(period, tasks, projects, opps, fin, goals, act) {
        if (period == "week") ReportBuilder.weekly(today, tasks, projects, opps, fin, goals, act) else ReportBuilder.monthly(today, tasks, projects, opps, fin, goals, act)
    }
    Column {
        RTopBar("گزارش‌ها", { nav.popBackStack() }, subtitle = "همه از داده‌های واقعی خودت")
        FilterRow(listOf("week" to "این هفته", "month" to "این ماه"), period, { period = it }, P.amber)
        ScreenList {
            item {
                HeroCard(Modifier.fillMaxWidth()) {
                    Text(r.title, style = MaterialTheme.typography.titleMedium, color = Color.White)
                    Text("${Jalali.shortDate(r.from)} تا ${Jalali.shortDate(r.toExclusive.minusDays(1))}", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.75f))
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ProgressRing(r.completionRate / 100f, 80.dp, 9.dp, track = Color.White.copy(alpha = 0.15f)) { Text(Fa.percent(r.completionRate), color = Color.White, style = MaterialTheme.typography.titleSmall) }
                        Spacer(Modifier.width(14.dp))
                        Column {
                            Text("${Fa.num(r.completed.size)} کار انجام شد", color = Color.White, style = MaterialTheme.typography.bodyMedium)
                            Text("حدود ${Fa.num(r.focusMinutes / 60)} ساعت کار مفید", color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodySmall)
                            Text("${Fa.num(r.overdue.size)} کار عقب‌افتاده", color = Color(0xFFFDA4AF), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("درآمد", Fa.moneyShort(r.income, s.currency), P.emerald, Icons.Rounded.TrendingUp, Modifier.weight(1f))
                    StatTile("هزینه", Fa.moneyShort(r.expense, s.currency), P.coral, Icons.Rounded.TrendingDown, Modifier.weight(1f))
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("فرصت بررسی‌شده", Fa.num(r.oppsReviewed), P.amber, Icons.Rounded.Radar, Modifier.weight(1f))
                    StatTile("فرصت فعال", Fa.num(r.oppsActive), P.orange, Icons.Rounded.Bolt, Modifier.weight(1f))
                    StatTile("هدف محقق", Fa.num(r.goalsCompleted), P.blue, Icons.Rounded.EmojiEvents, Modifier.weight(1f))
                }
            }
            item { ReportBlock("چه کارهایی انجام دادم؟", Icons.Rounded.TaskAlt, P.emerald, r.completed.take(10).map { it.title }, "در این بازه کاری تمام نشده.") }
            item { ReportBlock("چه چیزهایی عقب افتاد؟", Icons.Rounded.Alarm, P.coral, r.overdue.take(8).map { it.title + " (" + Time.relative(it.dueDate!!, today) + ")" }, "هیچ کار عقب‌افتاده‌ای نداری.") }
            item { ReportBlock("کدام پروژه پیشرفت کرد؟", Icons.Rounded.RocketLaunch, P.violetSoft, r.progressed.take(6).map { "${it.project.name} — ${Fa.num(it.tasksDone)} کار، ${Fa.num(it.activity)} فعالیت" }, "پروژه‌ای در این بازه جلو نرفت.") }
            item { ReportBlock("کدام پروژه به تصمیم نیاز دارد؟", Icons.Rounded.Balance, P.amber, (r.needDecision.map { it.name + " — " + it.blocker.ifBlank { ProjectStatus.label(it.status) } } + r.stalled.map { it.name + " — دو هفته بی‌حرکت" }).distinct(), "همهٔ پروژه‌ها مسیر روشنی دارند.") }
            item { ReportBlock("مهم‌ترین کارهای هفتهٔ آینده", Icons.Rounded.NearMe, P.cyan, r.nextImportant.map { it.title + " (" + Time.relative(it.dueDate!!, today) + ")" }, "برای هفتهٔ آینده کار موعددار نداری.") }
            item { ReportBlock("کجا وقتم هدر رفت؟", Icons.Rounded.HourglassBottom, P.orange, r.timeSinks, "نشانهٔ هدر رفتن وقت دیده نشد.") }
            if (r.goals.isNotEmpty()) item { ReportBlock("وضعیت اهداف", Icons.Rounded.Flag, P.blue, r.goals.take(6).map { "${it.title}: ${Fa.percent(GoalCalc.progress(it))}" }, "") }
        }
    }
}

@Composable
private fun ReportBlock(title: String, icon: ImageVector, color: Color, lines: List<String>, empty: String) {
    GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Icon(icon, null, tint = color, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(title, style = MaterialTheme.typography.titleSmall, color = P.text) }
        Spacer(Modifier.height(6.dp))
        if (lines.isEmpty()) Text(empty, style = MaterialTheme.typography.bodySmall, color = P.textDim)
        lines.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall, color = P.text, modifier = Modifier.padding(vertical = 2.dp)) }
    }
}

@Composable
fun SettingsScreen(vm: RadarViewModel, nav: NavHostController) {
    val s by vm.settings.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf(s.name) }
    var confirmDemo by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        RTopBar("ظاهر و پروفایل", { nav.popBackStack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            RField("نام تو", name, { name = it; vm.updateSettings { st -> st.copy(name = it.trim()) } })
            FieldLabel("تم")
            ChoiceChips(listOf("DARK", "LIGHT", "SYSTEM"), s.theme, { mapOf("DARK" to "تیره", "LIGHT" to "روشن", "SYSTEM" to "مطابق گوشی")[it]!! }, { t -> vm.updateSettings { it.copy(theme = t) } })
            FieldLabel("واحد پول")
            ChoiceChips(listOf("تومان", "ریال", "دلار", "یورو", "درهم", "لیر"), s.currency, { it }, { c -> vm.updateSettings { it.copy(currency = c) } }, color = { P.emerald })
            SectionHeader("دادهٔ نمونه (فقط برای آشنایی)", Icons.Rounded.Science, P.amber)
            GlassCard(Modifier.fillMaxWidth()) {
                Text("دادهٔ نمونه با علامت جداگانه ذخیره می‌شود و با یک دکمه کامل پاک می‌شود؛ به داده‌های واقعی تو دست نمی‌زند.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    OutlinedButton(onClick = { vm.loadDemo() }, enabled = !s.demoLoaded) { Text("افزودن دادهٔ نمونه") }
                    OutlinedButton(onClick = { confirmDemo = true }) { Text("حذف داده‌های نمونه", color = P.coral) }
                }
            }
        }
    }
    if (confirmDemo) ConfirmDialog("حذف داده‌های نمونه", "فقط موارد نمونه (که برای آشنایی اضافه شده‌اند) حذف می‌شوند. داده‌های خودت می‌ماند.", onConfirm = { confirmDemo = false; vm.clearDemo() }, onDismiss = { confirmDemo = false })
}

@Composable
fun NotificationSettingsScreen(vm: RadarViewModel, nav: NavHostController) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val ask = rememberNotificationPermission()
    LaunchedEffect(Unit) { ask() }
    Column(Modifier.fillMaxSize()) {
        RTopBar("اعلان‌ها", { nav.popBackStack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (!Notifier.canNotify(ctx)) GlassCard(Modifier.fillMaxWidth(), accent = P.coral) {
                Text("اعلان‌های RADAR در تنظیمات گوشی خاموش است.", color = P.text, style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)) }) { Text("باز کردن تنظیمات اعلان") }
            }
            Text("RADAR حداکثر یک خلاصهٔ آرام در روز برای هر نوع می‌فرستد؛ یادآوری کارها سر وقت خودشان می‌آیند.", style = MaterialTheme.typography.bodySmall, color = P.textDim, modifier = Modifier.padding(vertical = 8.dp))
            ToggleRow("موعد کارها و یادآوری‌ها", s.notifyTasks) { v -> vm.updateSettings { it.copy(notifyTasks = v) } }
            ToggleRow("کارهای عقب‌افتاده", s.notifyOverdue) { v -> vm.updateSettings { it.copy(notifyOverdue = v) } }
            ToggleRow("پرداخت‌ها و دریافت‌ها", s.notifyFinance) { v -> vm.updateSettings { it.copy(notifyFinance = v) } }
            ToggleRow("پیگیری فرصت‌ها و تصمیم‌ها", s.notifyFollowUp) { v -> vm.updateSettings { it.copy(notifyFollowUp = v) } }
            ToggleRow("پروژه‌های بی‌حرکت (شنبه‌ها)", s.notifyProjects) { v -> vm.updateSettings { it.copy(notifyProjects = v) } }
            SliderField("ساعت خلاصهٔ روزانه", s.digestHour, 6..22, { Fa.digits("$it:00") }, P.amber) { h -> vm.updateSettings { it.copy(digestHour = h) } }
            GlassCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                Text("نکته برای بعضی گوشی‌ها (شیائومی، سامسونگ، هواوی): اگر یادآوری دیر رسید، در تنظیمات باتری، «بهینه‌سازی باتری» را برای RADAR خاموش کن.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
                TextButton(onClick = { runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }) { Text("تنظیمات باتری") }
                TextButton(onClick = { Notifier.post(ctx, Notifier.CH_TASKS, 99, "اعلان آزمایشی RADAR", "اعلان‌ها درست کار می‌کنند ✓") }) { Text("ارسال اعلان آزمایشی") }
            }
        }
    }
}

@Composable
private fun ToggleRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = P.text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f)); Switch(value, onChange)
    }
}

@Composable
fun SecurityScreen(vm: RadarViewModel, nav: NavHostController) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val act = LocalContext.current as FragmentActivity
    var pin1 by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var confirmOff by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        RTopBar("قفل اپ", { nav.popBackStack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            GlassCard(Modifier.fillMaxWidth(), accent = if (s.lockEnabled) P.emerald else null) {
                Text(if (s.lockEnabled) "قفل فعال است" else "قفل خاموش است", style = MaterialTheme.typography.titleMedium, color = P.text)
                Text("PIN فقط به صورت هش‌شده روی همین گوشی ذخیره می‌شود. اگر PIN را فراموش کنی، تنها راه، پاک کردن دادهٔ اپ و بازیابی از پشتیبان است؛ پس حتماً پشتیبان داشته باش.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
            }
            FieldLabel(if (s.lockEnabled) "تغییر PIN" else "تعیین PIN (۴ تا ۸ رقم)")
            RField("PIN جدید", pin1, { pin1 = Fa.normalizeDigits(it).filter(Char::isDigit).take(8) }, keyboard = KeyboardType.NumberPassword)
            RField("تکرار PIN", pin2, { pin2 = Fa.normalizeDigits(it).filter(Char::isDigit).take(8) }, keyboard = KeyboardType.NumberPassword)
            if (pin2.isNotEmpty() && pin1 != pin2) Text("دو PIN یکسان نیستند", color = P.coral, style = MaterialTheme.typography.labelSmall)
            Button(onClick = { vm.setPin(pin1); pin1 = ""; pin2 = ""; vm.toast("PIN ذخیره شد") }, enabled = pin1.length >= 4 && pin1 == pin2, modifier = Modifier.padding(top = 8.dp)) { Text("ذخیرهٔ PIN") }
            if (s.lockEnabled) {
                Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("باز کردن با اثر انگشت / چهره", color = P.text)
                        Text(if (biometricAvailable(act)) "روی این گوشی پشتیبانی می‌شود" else "روی این گوشی فعال نیست", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                    }
                    Switch(s.biometric, { v -> vm.updateSettings { it.copy(biometric = v) } }, enabled = biometricAvailable(act))
                }
                OutlinedButton(onClick = { confirmOff = true }, modifier = Modifier.padding(top = 14.dp)) { Text("خاموش کردن قفل", color = P.coral) }
            }
        }
    }
    if (confirmOff) ConfirmDialog("خاموش کردن قفل", "اپ بدون PIN باز خواهد شد.", confirm = "خاموش کن", onConfirm = { confirmOff = false; vm.setPin(null) }, onDismiss = { confirmOff = false })
}

@Composable
fun BackupScreen(vm: RadarViewModel, nav: NavHostController) {
    val s by vm.settings.collectAsStateWithLifecycle()
    var exportPass by remember { mutableStateOf("") }
    var importPass by remember { mutableStateOf("") }
    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var needPass by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<BackupData?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var locals by remember { mutableStateOf(vm.localBackups()) }
    var confirmLocal by remember { mutableStateOf<java.io.File?>(null) }
    val stamp = remember { val j = Jalali.fromGregorian(LocalDate.now(Time.zone)); "%04d-%02d-%02d".format(j.y, j.m, j.d) }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) vm.exportTo(uri, exportPass.ifBlank { null }) }
    fun read(uri: Uri, pass: String?) = vm.readBackup(uri, pass) { res, need ->
        if (need) { needPass = true; pendingUri = uri; return@readBackup }
        res.onSuccess { preview = it; error = null; needPass = false }.onFailure { error = it.message }
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) { pendingUri = uri; importPass = ""; read(uri, null) } }
    Column(Modifier.fillMaxSize()) {
        RTopBar("پشتیبان‌گیری و بازیابی", { nav.popBackStack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            GlassCard(Modifier.fillMaxWidth(), accent = P.emerald) {
                Text("گرفتن نسخهٔ پشتیبان", style = MaterialTheme.typography.titleMedium, color = P.text)
                Text("همهٔ پروژه‌ها، کارها، فرصت‌ها، حافظه، مالی، اهداف و تصمیم‌ها در یک فایل JSON. محل ذخیره را خودت انتخاب می‌کنی (حافظهٔ گوشی، گوگل‌درایو، تلگرام…).", style = MaterialTheme.typography.bodySmall, color = P.textDim)
                RField("رمز برای فایل (اختیاری ولی توصیه‌شده)", exportPass, { exportPass = it }, keyboard = KeyboardType.Password)
                Text(if (exportPass.isBlank()) "بدون رمز: هر کس فایل را داشته باشد می‌تواند بخواند." else "با رمز: فایل با AES-256 رمزگذاری می‌شود. رمز را فراموش نکن؛ قابل بازیابی نیست.", style = MaterialTheme.typography.labelSmall, color = if (exportPass.isBlank()) P.amber else P.emerald)
                Button(onClick = { create.launch("RADAR-backup-$stamp.json") }, modifier = Modifier.padding(top = 8.dp)) { Icon(Icons.Rounded.Download, null); Spacer(Modifier.width(6.dp)); Text("ذخیرهٔ فایل پشتیبان") }
                OutlinedButton(onClick = { vm.shareBackup(exportPass.ifBlank { null }) }, modifier = Modifier.padding(top = 8.dp)) { Icon(Icons.Rounded.Share, null); Spacer(Modifier.width(6.dp)); Text("اشتراک یا ذخیره در جای دیگر") }
                if (s.lastBackupAt > 0) Text("آخرین پشتیبان: " + Jalali.longDate(Time.date(s.lastBackupAt)) + " " + Time.clock(s.lastBackupAt), style = MaterialTheme.typography.labelSmall, color = P.textDim)
            }
            GlassCard(Modifier.fillMaxWidth().padding(top = 12.dp), accent = P.cyan) {
                Text("بازیابی از فایل", style = MaterialTheme.typography.titleMedium, color = P.text)
                Text("قبل از بازیابی، RADAR خودکار یک نسخه از اطلاعات فعلی ذخیره می‌کند تا چیزی از دست نرود.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
                OutlinedButton(onClick = { open.launch(arrayOf("application/json", "text/plain", "*/*")) }, modifier = Modifier.padding(top = 8.dp)) { Icon(Icons.Rounded.Upload, null); Spacer(Modifier.width(6.dp)); Text("انتخاب فایل پشتیبان") }
                if (needPass) {
                    RField("رمز فایل پشتیبان", importPass, { importPass = it }, keyboard = KeyboardType.Password)
                    Button(onClick = { pendingUri?.let { read(it, importPass) } }, enabled = importPass.isNotEmpty()) { Text("باز کردن") }
                }
                error?.takeIf { it != "NEED_PASSWORD" }?.let { Text(it, color = P.coral, style = MaterialTheme.typography.bodySmall) }
            }
            AutoBackupCard(vm, s) { preview = it }
            SectionHeader("نسخه‌های خودکار داخل گوشی", Icons.Rounded.History, P.textDim, "ساخت نسخه", { vm.manualLocalBackup(); locals = vm.localBackups() })
            if (locals.isEmpty()) Text("هنوز نسخه‌ای نیست. قبل از هر بازیابی یک نسخه خودکار ساخته می‌شود.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
            locals.take(10).forEach { f ->
                GlassCard(Modifier.fillMaxWidth().padding(vertical = 3.dp), padding = 10.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(if (f.name.contains("before-restore")) "پیش از بازیابی" else "دستی", style = MaterialTheme.typography.labelLarge, color = P.text)
                            Text(Jalali.shortDate(Time.date(f.lastModified()), true) + " " + Time.clock(f.lastModified()) + " · " + Fa.num(f.length() / 1024) + " KB", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                        }
                        TextButton(onClick = { confirmLocal = f }) { Text("بازیابی") }
                    }
                }
            }
            Text("این نسخه‌ها داخل حافظهٔ اپ هستند و با حذف اپ پاک می‌شوند؛ پشتیبان اصلی را بیرون از گوشی نگه دار.", style = MaterialTheme.typography.labelSmall, color = P.textFaint, modifier = Modifier.padding(vertical = 8.dp))
        }
    }
    preview?.let { d ->
        val summary = "این فایل شامل ${Fa.num(d.projects.size)} پروژه، ${Fa.num(d.tasks.size)} کار، ${Fa.num(d.opportunities.size)} فرصت، ${Fa.num(d.memory.size)} مورد حافظه، ${Fa.num(d.finance.size)} رکورد مالی، ${Fa.num(d.goals.size)} هدف و ${Fa.num(d.decisions.size)} تصمیم است (تاریخ ${Jalali.shortDate(Time.date(d.exportedAt), true)})."
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("ورود پشتیبان") },
            text = { Text(summary + "\n\n«افزودن» داده‌ها را به اطلاعات فعلی اضافه می‌کند و چیزی را پاک نمی‌کند. «جایگزینی» همه را با فایل عوض می‌کند (قبلش یک نسخهٔ خودکار ذخیره می‌شود).") },
            confirmButton = {
                Button(onClick = { vm.mergeBackup(d); preview = null; locals = vm.localBackups() }) { Text("افزودن به داده‌های فعلی") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { vm.restore(d); preview = null; locals = vm.localBackups() }) { Text("جایگزینی همه", color = P.coral) }
                    TextButton(onClick = { preview = null }) { Text("انصراف") }
                }
            },
        )
    }
    confirmLocal?.let { f ->
        ConfirmDialog("بازیابی از نسخهٔ داخلی؟", "اطلاعات فعلی جایگزین می‌شود (قبلش یک نسخهٔ خودکار دیگر ساخته می‌شود).", confirm = "بازیابی کن",
            onConfirm = { vm.restoreLocal(f); confirmLocal = null }, onDismiss = { confirmLocal = null })
    }
}


/** v1.1 automatic encrypted backup settings. The passphrase is wrapped by an Android Keystore key and never leaves the phone. */
@Composable
private fun AutoBackupCard(vm: RadarViewModel, s: AppSettings, onPreview: (BackupData) -> Unit) {
    val ctx = LocalContext.current
    var enabled by remember(s.autoBackup) { mutableStateOf(s.autoBackup) }
    var days by remember(s.autoBackupDays) { mutableIntStateOf(s.autoBackupDays) }
    var keep by remember(s.autoBackupKeep) { mutableIntStateOf(s.autoBackupKeep) }
    var tree by remember(s.autoBackupTree) { mutableStateOf(s.autoBackupTree) }
    var pass1 by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    val hasPass = remember(s) { vm.hasAutoPass() }
    var files by remember(s.autoBackupLastAt, s.autoBackupTree) { mutableStateOf(vm.autoBackups()) }
    var err by remember { mutableStateOf<String?>(null) }
    val pickTree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
            tree = uri.toString()
        }
    }
    val passOk = pass1.isEmpty() || (pass1.length >= 6 && pass1 == pass2)
    GlassCard(Modifier.fillMaxWidth().padding(top = 12.dp), accent = P.violet) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("پشتیبان خودکار رمزدار", style = MaterialTheme.typography.titleMedium, color = P.text)
                Text(
                    if (s.autoBackup) "روشن · هر ${Fa.num(s.autoBackupDays)} روز" + (if (s.autoBackupLastAt > 0) " · آخرین: " + Jalali.shortDate(Time.date(s.autoBackupLastAt)) + " " + Time.clock(s.autoBackupLastAt) else " · هنوز اجرا نشده") else "خاموش",
                    style = MaterialTheme.typography.labelSmall, color = if (s.autoBackup) P.emerald else P.textDim,
                )
            }
            Switch(enabled, { enabled = it })
        }
        if (s.autoBackupLastError.isNotBlank()) Text("آخرین خطا: " + s.autoBackupLastError, style = MaterialTheme.typography.labelSmall, color = P.coral)
        Text("RADAR خودش هر چند روز یک فایل پشتیبان رمزدار (همان قالب AES-256 پشتیبان دستی) می‌سازد و فقط چند نسخهٔ آخر را نگه می‌دارد.", style = MaterialTheme.typography.bodySmall, color = P.textDim, modifier = Modifier.padding(top = 6.dp))
        FieldLabel("هر چند روز؟")
        ChoiceChips(com.kasbokar.radar.backup.AutoBackup.DAY_OPTIONS, days, { if (it == 1) "هر روز" else "هر ${Fa.num(it)} روز" }, { days = it }, color = { P.violet })
        FieldLabel("چند نسخهٔ آخر نگه داشته شود؟")
        ChoiceChips(com.kasbokar.radar.backup.AutoBackup.KEEP_OPTIONS, keep, { "${Fa.num(it)} نسخه" }, { keep = it }, color = { P.violet })
        FieldLabel("محل ذخیره")
        Text(if (tree.isBlank()) "پوشهٔ مخصوص RADAR در حافظهٔ گوشی (با حذف اپ پاک می‌شود)" else "پوشه‌ای که خودت انتخاب کردی ✓", style = MaterialTheme.typography.bodySmall, color = P.text)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pickTree.launch(null) }) { Text("انتخاب پوشه") }
            if (tree.isNotBlank()) TextButton(onClick = { tree = "" }) { Text("پوشهٔ پیش‌فرض") }
        }
        Text("پیشنهاد: یک پوشه مثل Download/RADAR انتخاب کن تا با حذف اپ پاک نشود.", style = MaterialTheme.typography.labelSmall, color = P.textFaint)
        FieldLabel(if (hasPass) "رمز پشتیبان خودکار تعیین شده ✓ (برای تغییر، رمز جدید بنویس)" else "رمز پشتیبان خودکار (حداقل ۶ حرف)")
        RField("رمز", pass1, { pass1 = it }, keyboard = KeyboardType.Password)
        RField("تکرار رمز", pass2, { pass2 = it }, keyboard = KeyboardType.Password)
        if (pass1.isNotEmpty() && !passOk) Text(if (pass1.length < 6) "رمز حداقل ۶ حرف باشد" else "دو رمز یکسان نیستند", color = P.coral, style = MaterialTheme.typography.labelSmall)
        Text("این رمز را جایی امن یادداشت کن: برای باز کردن فایل‌ها روی گوشی دیگر لازم است. رمز روی همین گوشی با کلید امن اندروید (Keystore) قفل می‌شود و داخل هیچ فایلی نمی‌رود.", style = MaterialTheme.typography.labelSmall, color = P.amber)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            Button(onClick = {
                if (enabled && !hasPass && pass1.isEmpty()) { err = "اول رمز را تعیین کن"; return@Button }
                err = null; vm.setAutoBackup(enabled, days, keep, tree, pass1.ifEmpty { null }); pass1 = ""; pass2 = ""
            }, enabled = passOk) { Text("ذخیرهٔ تنظیمات") }
            OutlinedButton(onClick = { vm.autoBackupNow() }, enabled = s.autoBackup) { Text("الان بساز") }
        }
        err?.let { Text(it, color = P.coral, style = MaterialTheme.typography.labelSmall) }
        if (files.isNotEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                Text("فایل‌های خودکار", style = MaterialTheme.typography.labelLarge, color = P.text, modifier = Modifier.weight(1f))
                TextButton(onClick = { files = vm.autoBackups() }) { Text("تازه‌سازی") }
            }
            files.take(10).forEach { f ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(Fa.digits(f.name.removePrefix(com.kasbokar.radar.backup.AutoBackup.PREFIX).removeSuffix(".json")), style = MaterialTheme.typography.labelMedium, color = P.text)
                        Text(Fa.num(f.size / 1024) + " KB", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                    }
                    TextButton(onClick = { vm.readAutoBackup(f) { r -> r.onSuccess(onPreview).onFailure { err = it.message } } }) { Text("بازیابی") }
                }
            }
        }
    }
}

/** v1.1 update check settings. This is RADAR's only use of the internet. */
@Composable
fun UpdateSettingsScreen(vm: RadarViewModel, nav: NavHostController) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val checking by vm.updateChecking.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        RTopBar("بررسی نسخهٔ جدید", { nav.popBackStack() })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            GlassCard(Modifier.fillMaxWidth(), accent = P.lime) {
                Text("نسخهٔ فعلی: ${Fa.digits(BuildConfig.VERSION_NAME)}", style = MaterialTheme.typography.titleMedium, color = P.text)
                if (s.updateLastCheckAt > 0) Text("آخرین بررسی: " + Jalali.shortDate(Time.date(s.updateLastCheckAt), true) + " " + Time.clock(s.updateLastCheckAt), style = MaterialTheme.typography.labelSmall, color = P.textDim)
                Button(onClick = { vm.checkUpdate(manual = true) }, enabled = !checking, modifier = Modifier.padding(top = 8.dp)) {
                    if (checking) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.White) else Icon(Icons.Rounded.Refresh, null)
                    Spacer(Modifier.width(6.dp)); Text(if (checking) "در حال بررسی…" else "همین الان بررسی کن")
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("بررسی خودکار (حداکثر روزی یک بار)", color = P.text, style = MaterialTheme.typography.bodyLarge)
                    Text(if (s.updateCheck) "روشن" else "خاموش", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                }
                Switch(s.updateCheck, { v -> vm.updateSettings { it.copy(updateCheck = v) } })
            }
            GlassCard(Modifier.fillMaxWidth(), accent = P.cyan) {
                Text("حریم خصوصی", style = MaterialTheme.typography.titleSmall, color = P.text)
                Text(
                    "بررسی نسخه فقط یک فایل کوچک عمومی را می‌خواند (جدا از «تحقیق رادار» که فقط با زدن خودت اجرا می‌شود):\n" +
                        "kasbokarapp.com/radar/version.json\n\n" +
                        "• هیچ اطلاعاتی از تو (کارها، مالی، حافظه، نام، شماره، شناسهٔ گوشی) فرستاده نمی‌شود.\n" +
                        "• هیچ آمارگیر یا تبلیغی در کار نیست.\n" +
                        "• مثل باز کردن هر سایتی، سرور فقط آدرس IP اینترنتت را می‌بیند.\n" +
                        "• اگر نسخهٔ جدید باشد، فقط لینک دانلود در مرورگر باز می‌شود؛ نصب با تأیید خودت است.",
                    style = MaterialTheme.typography.bodySmall, color = P.textDim,
                )
            }
        }
    }
}
