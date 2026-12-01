package com.kasbokar.radar.ui.screens

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import com.kasbokar.radar.ui.*
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.LocalTime

@Composable
fun RadarLogo(size: Int = 40) {
    val inf = rememberInfiniteTransition(label = "logo")
    val angle by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(4000, easing = LinearEasing)), label = "a")
    Box(Modifier.size(size.dp).clip(CircleShape).background(P.hero).border(1.dp, P.cyan.copy(alpha = 0.5f), CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size((size * 0.62).dp).clip(CircleShape).border(1.5.dp, P.cyan.copy(alpha = 0.6f), CircleShape))
        Box(Modifier.size(size.dp).rotate(angle)) {
            Box(Modifier.align(Alignment.TopCenter).padding(top = (size * 0.12).dp).width(2.dp).height((size * 0.38).dp).background(Brush.verticalGradient(listOf(P.cyan, Color.Transparent))))
        }
        Box(Modifier.size(5.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
fun HomeScreen(vm: RadarViewModel, nav: NavHostController) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val projects by vm.projects.collectAsStateWithLifecycle()
    val opps by vm.opportunities.collectAsStateWithLifecycle()
    val fin by vm.finance.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val activity by vm.activity.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(20_000) } }
    val today = Time.date(now)
    val pm = remember(projects) { projects.associateBy { it.id } }

    val live = tasks.filter { !it.archived }
    val todayTasks = live.filter { t -> t.dueDate != null && Time.date(t.dueDate) == today || (t.status == TaskStatus.DONE && t.completedAt != null && Time.date(t.completedAt) == today && t.dueDate != null && Time.date(t.dueDate) == today) }
    val doneToday = todayTasks.count { it.status == TaskStatus.DONE }
    val overdue = live.filter { it.status != TaskStatus.DONE && it.dueDate != null && Time.date(it.dueDate).isBefore(today) }
    val soon = live.filter { it.status != TaskStatus.DONE && it.dueDate != null && Time.date(it.dueDate).let { d -> d.isAfter(today) && !d.isAfter(today.plusDays(3)) } }
    val activeProjects = projects.filter { it.status == ProjectStatus.ACTIVE || it.status == ProjectStatus.PLANNING || it.status == ProjectStatus.WAITING }
    val suggestion = remember(tasks, projects, opps, fin, today) { NextStepEngine.suggest(tasks, projects, opps, fin, today) }
    val summary = remember(fin, today) { FinanceCalc.summarize(fin, today) }
    val isEmpty = tasks.isEmpty() && projects.isEmpty() && opps.isEmpty() && fin.isEmpty()
    val top = NextStepEngine.rank(todayTasks + overdue, projects, today).firstOrNull()

    ScreenList {
        item {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                RadarLogo()
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    val h = LocalTime.now(Time.zone).hour
                    val hello = when (h) { in 5..11 -> "صبح بخیر"; in 12..16 -> "ظهر بخیر"; in 17..20 -> "عصر بخیر"; else -> "شب بخیر" }
                    Text(hello + (s.name.takeIf { it.isNotBlank() }?.let { "، $it" } ?: ""), style = MaterialTheme.typography.titleLarge, color = P.text)
                    Text(Jalali.longDate(today) + "  ·  " + Time.clock(now), style = MaterialTheme.typography.bodySmall, color = P.textDim)
                }
                IconButton(onClick = { nav.navigate("calendar") }, modifier = Modifier.clip(CircleShape).background(P.surface2.copy(alpha = 0.7f))) { Icon(Icons.Rounded.CalendarMonth, "تقویم", tint = P.text) }
                Spacer(Modifier.width(6.dp))
                IconButton(onClick = { nav.navigate("search") }, modifier = Modifier.clip(CircleShape).background(P.surface2.copy(alpha = 0.7f))) { Icon(Icons.Rounded.Search, "جست‌وجو", tint = P.text) }
            }
        }
        if (!s.onboarded || isEmpty) item { WelcomeCard(vm, nav) }
        item {
            HeroCard(Modifier.fillMaxWidth().padding(top = 8.dp), onClick = { nav.navigate("tasks?filter=today") }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val pct = if (todayTasks.isEmpty()) 0f else doneToday.toFloat() / todayTasks.size
                    ProgressRing(pct, 100.dp, 11.dp, track = Color.White.copy(alpha = 0.15f), colors = listOf(Color(0xFFB388FF), Color(0xFF22D3EE), Color(0xFF34D399))) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(Fa.percent((pct * 100).toInt()), style = MaterialTheme.typography.titleLarge, color = Color.White)
                            Text("امروز", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f))
                        }
                    }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text("کار مهم امروز", style = MaterialTheme.typography.titleMedium, color = Color.White)
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            HeroStat(Fa.num(todayTasks.size), "کار امروز"); HeroStat(Fa.num(doneToday), "انجام‌شده"); HeroStat(Fa.num(todayTasks.size - doneToday), "باقی‌مانده")
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            top?.let { "مهم‌ترین: ${it.title}" } ?: if (todayTasks.isNotEmpty() && doneToday == todayTasks.size) "همهٔ کارهای امروز تمام شد 👏" else "برای امروز کاری ثبت نشده",
                            style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        item { NextStepCard(suggestion, vm, nav, tasks) }
        val todayList = (overdue + live.filter { it.status != TaskStatus.DONE && it.dueDate != null && Time.date(it.dueDate) == today })
            .let { l -> NextStepEngine.rank(l, projects, today).mapNotNull { sug -> l.firstOrNull { it.id == sug.taskId } } }
        item { SectionHeader("کارهای امروز", Icons.Rounded.TaskAlt, P.cyan, "همه", { nav.navigate("tasks?filter=today") }) }
        if (todayList.isEmpty()) item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("کار بازی برای امروز نداری. از دکمهٔ + یک کار ثبت کن یا برنامهٔ فردا را ببین.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
            }
        }
        items(todayList.take(5), key = { "t${it.id}" }) { t -> TaskRow(t, vm, t.projectId?.let { pm[it]?.name }, { nav.navigate("taskEdit/${t.id}") }) }

        item { HomeResearchCard(vm, nav) }

        item { SectionHeader("پروژه‌ها", Icons.Rounded.RocketLaunch, P.violetSoft, "همه", { nav.navigate("projects") }) }
        if (activeProjects.isEmpty()) item {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("هنوز پروژه‌ای نداری. یکی بساز تا کارها و تحقیق‌ها دور آن جمع شوند.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
                TextButton(onClick = { nav.navigate("projectEdit/0") }) { Text("پروژهٔ تازه") }
            }
        } else item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(activeProjects.take(8), key = { it.id }) { p ->
                    ProjectCard(p, ProjectCalc.progress(p, tasks), tasks.count { it.projectId == p.id && it.status != TaskStatus.DONE }, { nav.navigate("project/${p.id}") }, Modifier.width(250.dp))
                }
            }
        }

        item {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("عقب‌افتاده", Fa.num(overdue.size), if (overdue.isEmpty()) P.emerald else P.coral, Icons.Rounded.Alarm, Modifier.weight(1f)) { nav.navigate("tasks?filter=overdue") }
                StatTile("موعد نزدیک", Fa.num(soon.size), P.amber, Icons.Rounded.HourglassTop, Modifier.weight(1f)) { nav.navigate("tasks?filter=week") }
                StatTile("پروژهٔ فعال", Fa.num(activeProjects.size), P.violetSoft, Icons.Rounded.RocketLaunch, Modifier.weight(1f)) { nav.navigate("projects") }
                StatTile("موجودی", Fa.moneyShort(summary.balance, "").trim(), if (summary.balance >= 0) P.emerald else P.coral, Icons.Rounded.AccountBalanceWallet, Modifier.weight(1f)) { nav.navigate("finance") }
            }
        }
        val topOpps = opps.filter { it.status !in listOf(OppStatus.REJECTED, OppStatus.DONE) }.map { it to OpportunityScorer.score(it, s.weights) }.sortedByDescending { it.second.total }.take(3)
        if (topOpps.isNotEmpty()) {
            item { SectionHeader("فرصت‌های برتر", Icons.Rounded.Radar, P.amber, "رادار", { nav.navigate("radar") }) }
            items(topOpps, key = { "o${it.first.id}" }) { (o, sc) -> OpportunityRow(o, sc, s.currency) { nav.navigate("opp/${o.id}") } }
        }
        item { SectionHeader("پیشرفت هفت روز اخیر", Icons.Rounded.Insights, P.emerald, "گزارش", { nav.navigate("reports") }) }
        item {
            GlassCard(Modifier.fillMaxWidth()) {
                val week = ReportBuilder.last7(tasks, today)
                BarChart(week.map { (d, n) -> Jalali.weekdayName(d.dayOfWeek).take(1).let { if (d == today) "امروز" else Jalali.weekdayName(d.dayOfWeek) }.take(5) to n.toFloat() }, P.emerald)
                Text("${Fa.num(week.sumOf { it.second })} کار در هفت روز اخیر انجام دادی", style = MaterialTheme.typography.labelMedium, color = P.textDim, modifier = Modifier.padding(top = 6.dp))
            }
        }
        val activeGoals = goals.filter { !it.archived && it.completedAt == null }.take(3)
        if (activeGoals.isNotEmpty()) {
            item { SectionHeader("اهداف فعال", Icons.Rounded.Flag, P.blue, "همه", { nav.navigate("goals") }) }
            items(activeGoals, key = { "g${it.id}" }) { g ->
                GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp), onClick = { nav.navigate("goalEdit/${g.id}") }, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(g.title, style = MaterialTheme.typography.titleSmall, color = P.text, modifier = Modifier.weight(1f))
                        val st = GoalCalc.liveStreak(g, today)
                        if (st > 0) Pill("${Fa.num(st)} روز پیاپی", P.orange, icon = Icons.Rounded.LocalFireDepartment)
                        Spacer(Modifier.width(6.dp))
                        Text(Fa.percent(GoalCalc.progress(g)), style = MaterialTheme.typography.labelLarge, color = P.blue)
                    }
                    Spacer(Modifier.height(8.dp)); LinearBar(GoalCalc.progress(g) / 100f, P.blue)
                }
            }
        }
        if (activity.isNotEmpty()) {
            item { SectionHeader("فعالیت‌های اخیر", Icons.Rounded.History, P.textDim) }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    activity.take(6).forEach { a ->
                        Row(Modifier.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(when (a.kind) { "done", "settle", "goal" -> P.emerald; "delete" -> P.coral; "postpone" -> P.amber; else -> P.cyan }))
                            Spacer(Modifier.width(10.dp))
                            Text(a.text, style = MaterialTheme.typography.bodySmall, color = P.text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(Time.relative(a.at, today), style = MaterialTheme.typography.labelSmall, color = P.textFaint)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroStat(v: String, l: String) {
    Column { Text(v, style = MaterialTheme.typography.titleLarge, color = Color.White); Text(l, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.7f)) }
}

@Composable
private fun NextStepCard(sug: Suggestion?, vm: RadarViewModel, nav: NavHostController, tasks: List<Task>) {
    GlassCard(Modifier.fillMaxWidth().padding(top = 12.dp), accent = P.violet) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val inf = rememberInfiniteTransition(label = "ns")
            val a by inf.animateFloat(0.5f, 1f, infiniteRepeatable(tween(1200), RepeatMode.Reverse), label = "a")
            Box(Modifier.size(10.dp).clip(CircleShape).background(P.violetSoft.copy(alpha = a)))
            Spacer(Modifier.width(8.dp))
            Text("الان چه کاری انجام دهم؟", style = MaterialTheme.typography.titleSmall, color = P.violetSoft, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.AutoAwesome, null, tint = P.violetSoft, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(8.dp))
        AnimatedContent(sug, label = "sug", transitionSpec = { (fadeIn() + slideInVertically { it / 3 }) togetherWith fadeOut() }) { s ->
            if (s == null) {
                Text("همه چیز مرتب است. یک ایده یا کار جدید ثبت کن تا رادار برایت قدم بعدی را پیدا کند.", style = MaterialTheme.typography.bodyMedium, color = P.textDim)
            } else Column {
                Text(s.title, style = MaterialTheme.typography.titleLarge, color = P.text)
                if (s.reasons.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("چرا: " + s.reasons.take(3).joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = P.textDim)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val task = s.taskId?.let { id -> tasks.firstOrNull { it.id == id } }
                    if (task != null) {
                        Button(onClick = { vm.toggleTask(task) }, shape = RoundedCornerShape(14.dp), colors = ButtonDefaults.buttonColors(containerColor = P.emerald)) {
                            Icon(Icons.Rounded.Check, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("انجام شد")
                        }
                        OutlinedButton(onClick = { vm.postpone(task, 1) }, shape = RoundedCornerShape(14.dp)) { Text("فردا") }
                        TextButton(onClick = { nav.navigate("taskEdit/${task.id}") }) { Text("جزئیات") }
                    } else {
                        Button(onClick = {
                            when (s.kind) { "finance" -> nav.navigate("finance"); "opp" -> nav.navigate("opp/${s.refId}"); "project" -> nav.navigate("project/${s.refId}") }
                        }, shape = RoundedCornerShape(14.dp)) { Text("برو سراغش") }
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeCard(vm: RadarViewModel, nav: NavHostController) {
    val s by vm.settings.collectAsState()
    var name by remember { mutableStateOf(s.name) }
    GlassCard(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("welcome"), accent = P.cyan) {
        Text("به RADAR خوش آمدی", style = MaterialTheme.typography.titleLarge, color = P.text)
        Text("اپ خالی شروع می‌شود. همین سه قدم کافی است:", style = MaterialTheme.typography.bodyMedium, color = P.text, modifier = Modifier.padding(top = 6.dp))
        Text("۱. یک کار برای امروز بساز.", style = MaterialTheme.typography.bodySmall, color = P.textDim, modifier = Modifier.padding(top = 8.dp))
        Text("۲. اگر سؤالی داری، یک «تحقیق تازه» بزن.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
        Text("۳. برای کار بزرگ‌تر، یک پروژه باز کن.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
        RField("اسمت چیست؟ (اختیاری)", name, { name = it })
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            OutlinedButton(onClick = { nav.navigate("taskEdit/0") }, shape = RoundedCornerShape(14.dp)) { Text("کار امروز") }
            OutlinedButton(onClick = { nav.navigate("researchAll") }, shape = RoundedCornerShape(14.dp)) { Text("تحقیق تازه") }
            OutlinedButton(onClick = { nav.navigate("projectEdit/0") }, shape = RoundedCornerShape(14.dp)) { Text("پروژه") }
        }
        Button(onClick = { vm.updateSettings { it.copy(name = name.trim(), onboarded = true) } }, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text("شروع کردم") }
    }
}
