@file:OptIn(ExperimentalLayoutApi::class)

package com.kasbokar.radar.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import com.kasbokar.radar.ui.*
import java.time.LocalDate
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun RadarSweep(points: List<Pair<Int, Color>>, modifier: Modifier = Modifier) {
    val inf = rememberInfiniteTransition(label = "sweep")
    val angle by inf.animateFloat(0f, 360f, infiniteRepeatable(tween(5000, easing = LinearEasing)), label = "a")
    val cyan = P.cyan; val violet = P.violet; val dim = P.textFaint
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = minOf(size.width, size.height) / 2 * 0.95f
        listOf(1f, 0.66f, 0.33f).forEach { f -> drawCircle(cyan.copy(alpha = 0.22f), r * f, c, style = Stroke(1.5f)) }
        drawLine(cyan.copy(alpha = 0.12f), Offset(c.x - r, c.y), Offset(c.x + r, c.y)); drawLine(cyan.copy(alpha = 0.12f), Offset(c.x, c.y - r), Offset(c.x, c.y + r))
        rotate(angle, c) {
            drawArc(Brush.sweepGradient(listOf(Color.Transparent, Color.Transparent, violet.copy(alpha = 0.05f), cyan.copy(alpha = 0.45f)), c), 270f, 90f, true, Offset(c.x - r, c.y - r), androidx.compose.ui.geometry.Size(r * 2, r * 2))
        }
        // Blip distance from centre = 100 - score (best opportunities sit closest to the centre).
        points.forEachIndexed { i, (score, col) ->
            val a = Math.toRadians((i * 137.5) % 360)
            val d = r * (0.12f + 0.85f * (100 - score) / 100f)
            val p = Offset(c.x + (d * cos(a)).toFloat(), c.y + (d * sin(a)).toFloat())
            drawCircle(col.copy(alpha = 0.25f), 11f, p); drawCircle(col, 5.5f, p)
        }
        drawCircle(Color.White, 4f, c)
    }
}

@Composable
fun RadarScreen(vm: RadarViewModel, nav: NavHostController) {
    val opps by vm.opportunities.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("top") }
    val scored = remember(opps, s.weights) { opps.map { it to OpportunityScorer.score(it, s.weights) }.sortedByDescending { it.second.total } }
    val liveOnes = scored.filter { it.first.status !in listOf(OppStatus.REJECTED, OppStatus.DONE) }
    val shown = when (filter) {
        "top" -> liveOnes
        "low" -> liveOnes.filter { OpportunityScorer.isLowCost(it.first) }
        "quick" -> liveOnes.filter { OpportunityScorer.isQuick(it.first) }
        "long" -> liveOnes.filter { OpportunityScorer.isLongTerm(it.first) }
        "waiting" -> scored.filter { it.first.status == OppStatus.WAITING }
        "active" -> scored.filter { it.first.status == OppStatus.ACTIVE }
        "rejected" -> scored.filter { it.first.status == OppStatus.REJECTED }
        else -> scored
    }
    val emerald = P.emerald; val cyan = P.cyan; val amber = P.amber; val coral = P.coral
    Column {
        RTopBar("رادار فرصت‌ها", subtitle = "امتیازها از داده‌های خودت محاسبه می‌شود") {
            IconButton(onClick = { nav.navigate("weights") }) { Icon(Icons.Rounded.Tune, "تنظیم وزن‌ها", tint = P.amber) }
            IconButton(onClick = { nav.navigate("oppEdit/0") }) { Icon(Icons.Rounded.AddCircle, "فرصت جدید", tint = P.amber, modifier = Modifier.size(30.dp)) }
        }
        ScreenList {
            item {
                GlassCard(Modifier.fillMaxWidth(), accent = P.amber) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RadarSweep(liveOnes.map { (o, sc) -> sc.total to when { sc.total >= 75 -> emerald; sc.total >= 60 -> cyan; sc.total >= 45 -> amber; else -> coral } }, Modifier.size(130.dp))
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("${Fa.num(liveOnes.size)} فرصت روی رادار", style = MaterialTheme.typography.titleMedium, color = P.text)
                            liveOnes.firstOrNull()?.let { (o, sc) -> Text("بهترین: ${o.name} (${Fa.num(sc.total)})", style = MaterialTheme.typography.bodySmall, color = P.emerald) }
                            Text("${Fa.num(scored.count { it.first.status == OppStatus.ACTIVE })} در حال اجرا · ${Fa.num(scored.count { it.first.status == OppStatus.REJECTED })} ردشده", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                            Text("نقطه‌های نزدیک‌تر به مرکز امتیاز بالاتری دارند.", style = MaterialTheme.typography.labelSmall, color = P.textFaint)
                        }
                    }
                }
            }
            item {
                FilterRow(listOf("top" to "برترها", "low" to "کم‌هزینه", "quick" to "سریع", "long" to "بلندمدت", "waiting" to "در انتظار", "active" to "در حال اجرا", "rejected" to "ردشده", "all" to "همه"), filter, { filter = it }, P.amber)
            }
            if (shown.isEmpty()) item { EmptyState(Icons.Rounded.Radar, "فرصتی اینجا نیست", "هر ایدهٔ درآمدی را ثبت کن؛ رادار با معیارهای خودت امتیازش می‌دهد.", P.amber, "ثبت فرصت") { nav.navigate("oppEdit/0") } }
            items(shown, key = { it.first.id }) { (o, sc) -> OpportunityRow(o, sc, s.currency) { nav.navigate("opp/${o.id}") } }
        }
    }
}

@Composable
fun OpportunityDetailScreen(vm: RadarViewModel, nav: NavHostController, id: Long) {
    val opps by vm.opportunities.collectAsStateWithLifecycle()
    val mem by vm.memory.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val o = opps.firstOrNull { it.id == id } ?: run { Column { RTopBar("فرصت", { nav.popBackStack() }) }; return }
    val sc = OpportunityScorer.score(o, s.weights)
    val today = LocalDate.now(Time.zone)
    Column {
        RTopBar(o.name, { nav.popBackStack() }, subtitle = OppStatus.label(o.status)) {
            IconButton(onClick = { nav.navigate("oppEdit/$id") }) { Icon(Icons.Rounded.Edit, "ویرایش", tint = P.text) }
        }
        ScreenList {
            item {
                GlassCard(Modifier.fillMaxWidth(), accent = P.amber) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ScoreBadge(sc.total, 84)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("امتیاز ${sc.grade}", style = MaterialTheme.typography.titleMedium, color = P.text)
                            Text("مجموع امتیاز وزن‌دار هفت عامل؛ با تغییر وزن‌ها یا داده‌ها فوراً عوض می‌شود.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    sc.factors.forEach { f ->
                        Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(f.label, style = MaterialTheme.typography.labelMedium, color = P.text, modifier = Modifier.width(118.dp))
                            LinearBar(f.value.toFloat(), if (f.value >= 0.66) P.emerald else if (f.value >= 0.33) P.amber else P.coral, Modifier.weight(1f))
                            Spacer(Modifier.width(8.dp))
                            Text("+" + Fa.digits("%.1f".format(f.points)).replace('.', '٫'), style = MaterialTheme.typography.labelMedium, color = P.textDim, modifier = Modifier.width(40.dp))
                        }
                    }
                    TextButton(onClick = { nav.navigate("weights") }) { Icon(Icons.Rounded.Tune, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("تنظیم وزن عوامل") }
                }
            }
            item { SectionHeader("وضعیت", Icons.Rounded.Flag, P.amber) }
            item { ChoiceChips(OppStatus.ALL, o.status, OppStatus::label, { vm.saveOpportunity(o.copy(status = it)) }, color = { oppStatusColor(it) }) }
            item { SectionHeader("مشخصات", Icons.Rounded.Info, P.cyan) }
            item {
                GlassCard(Modifier.fillMaxWidth()) {
                    if (o.description.isNotBlank()) Text(o.description, style = MaterialTheme.typography.bodyMedium, color = P.text, modifier = Modifier.padding(bottom = 8.dp))
                    KeyValue("درآمد تخمینی ماهانه", Fa.money(o.estIncome, s.currency), P.emerald)
                    KeyValue("هزینهٔ شروع", Fa.money(o.startCost, s.currency), P.coral)
                    KeyValue("زمان لازم", "${Fa.num(o.hoursPerWeek)} ساعت در هفته")
                    KeyValue("سختی", "${Fa.num(o.difficulty)} از ۵"); KeyValue("ریسک", "${Fa.num(o.risk)} از ۵")
                    KeyValue("احتمال موفقیت", Fa.percent(o.successChance)); KeyValue("تناسب با منابع", "${Fa.num(o.fit)} از ۵")
                    if (o.revenueModel.isNotBlank()) KeyValue("مدل درآمد", o.revenueModel)
                    if (o.source.isNotBlank()) KeyValue("منبع", o.source)
                    if (o.category.isNotBlank()) KeyValue("دسته", o.category)
                    if (o.skills.isNotBlank()) KeyValue("مهارت لازم", o.skills)
                    o.reviewDate?.let { KeyValue("موعد بررسی", Jalali.shortDate(Time.date(it), true) + " (" + Time.relative(it, today) + ")", P.amber) }
                    if (o.estIncome > 0 && o.startCost > 0) KeyValue("بازگشت سرمایه تقریبی", "${Fa.digits("%.1f".format(o.startCost.toDouble() / o.estIncome)).replace('.', '٫')} ماه")
                }
            }
            if (o.nextAction.isNotBlank()) item { SectionHeader("اقدام بعدی", Icons.Rounded.NearMe, P.emerald); GlassCard(Modifier.fillMaxWidth(), accent = P.emerald) { Text(o.nextAction, color = P.text) } }
            if (o.notes.isNotBlank()) item { SectionHeader("یادداشت", Icons.Rounded.Notes, P.textDim); GlassCard(Modifier.fillMaxWidth()) { Text(o.notes, color = P.text) } }
            val linked = mem.filter { it.opportunityId == id }
            item { SectionHeader("یادداشت‌های متصل", Icons.Rounded.Psychology, P.pink, "+ یادداشت", { nav.navigate("memEdit/0?type=NOTE") }) }
            items(linked, key = { it.id }) { m -> MemoryRow(m, vm) { nav.navigate("memEdit/${m.id}") } }
            item {
                OutlinedButton(onClick = {
                    vm.saveProject(Project(name = o.name, description = o.description, category = o.category, expectedIncome = o.estIncome, cost = o.startCost, nextAction = o.nextAction, status = ProjectStatus.PLANNING)) { pid ->
                        vm.saveOpportunity(o.copy(status = OppStatus.ACTIVE)); nav.navigate("project/$pid")
                    }
                }, modifier = Modifier.fillMaxWidth().padding(top = 14.dp)) { Icon(Icons.Rounded.RocketLaunch, null); Spacer(Modifier.width(6.dp)); Text("تبدیل به پروژه و شروع اجرا") }
            }
        }
    }
}

@Composable
fun OpportunityEditScreen(vm: RadarViewModel, nav: NavHostController, id: Long) {
    val opps by vm.opportunities.collectAsStateWithLifecycle()
    val s by vm.settings.collectAsStateWithLifecycle()
    val orig = remember(id) { opps.firstOrNull { it.id == id } ?: Opportunity(name = "") }
    var o by remember(orig) { mutableStateOf(orig) }
    var confirm by remember { mutableStateOf(false) }
    val live = OpportunityScorer.score(o, s.weights)
    Column(Modifier.fillMaxSize()) {
        RTopBar(if (id == 0L) "فرصت جدید" else "ویرایش فرصت", { nav.popBackStack() }) {
            Box(Modifier.padding(end = 8.dp)) { ScoreBadge(live.total, 42) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            RField("نام فرصت", o.name, { o = o.copy(name = it) })
            RField("شرح", o.description, { o = o.copy(description = it) }, singleLine = false, minLines = 2)
            RField("منبع (از کجا شنیدی؟)", o.source, { o = o.copy(source = it) })
            RField("دسته", o.category, { o = o.copy(category = it) })
            RField("مدل درآمد", o.revenueModel, { o = o.copy(revenueModel = it) }, placeholder = "مثلاً: اشتراک ماهانه، فروش کالا، پروژه‌ای")
            MoneyField("هزینهٔ شروع", o.startCost, s.currency) { o = o.copy(startCost = it) }
            MoneyField("درآمد تخمینی ماهانه", o.estIncome, s.currency) { o = o.copy(estIncome = it) }
            SliderField("زمان لازم در هفته", o.hoursPerWeek, 0..60, { "${Fa.num(it)} ساعت" }, P.cyan) { o = o.copy(hoursPerWeek = it) }
            SliderField("سختی اجرا", o.difficulty, 1..5, { listOf("", "خیلی آسان", "آسان", "متوسط", "سخت", "خیلی سخت")[it] }, P.orange) { o = o.copy(difficulty = it) }
            SliderField("ریسک", o.risk, 1..5, { listOf("", "خیلی کم", "کم", "متوسط", "زیاد", "خیلی زیاد")[it] }, P.coral) { o = o.copy(risk = it) }
            SliderField("احتمال موفقیت", o.successChance, 0..100, { Fa.percent(it) }, P.emerald) { o = o.copy(successChance = (it / 5) * 5) }
            SliderField("تناسب با منابع و مهارت‌هایم", o.fit, 1..5, { listOf("", "خیلی کم", "کم", "متوسط", "خوب", "عالی")[it] }, P.violetSoft) { o = o.copy(fit = it) }
            RField("مهارت‌های لازم", o.skills, { o = o.copy(skills = it) })
            FieldLabel("وضعیت")
            ChoiceChips(OppStatus.ALL, o.status, OppStatus::label, { o = o.copy(status = it) }, color = { oppStatusColor(it) })
            RField("اقدام بعدی", o.nextAction, { o = o.copy(nextAction = it) }, leading = Icons.Rounded.NearMe)
            DateField("موعد بررسی", o.reviewDate, { o = o.copy(reviewDate = it) })
            RField("یادداشت", o.notes, { o = o.copy(notes = it) }, singleLine = false, minLines = 2)
            Spacer(Modifier.height(20.dp))
        }
        SaveBar(onSave = { vm.saveOpportunity(o.copy(name = o.name.trim())); nav.popBackStack() }, enabled = o.name.isNotBlank(), onDelete = if (id != 0L) ({ confirm = true }) else null)
    }
    if (confirm) ConfirmDialog("حذف فرصت", "«${o.name}» حذف شود؟ (اگر فقط کنارش گذاشتی، وضعیت را «ردشده» کن)", onConfirm = { confirm = false; vm.deleteOpportunity(orig); nav.popBackStack(); nav.popBackStack() }, onDismiss = { confirm = false })
}

@Composable
fun WeightsScreen(vm: RadarViewModel, nav: NavHostController) {
    val s by vm.settings.collectAsStateWithLifecycle()
    var w by remember { mutableStateOf(s.weights) }
    Column(Modifier.fillMaxSize()) {
        RTopBar("وزن عوامل امتیاز", { nav.popBackStack() }, subtitle = "هر عامل چقدر برایت مهم است؟")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            GlassCard(Modifier.fillMaxWidth()) {
                Text("امتیاز هر فرصت = جمع (نمرهٔ عامل × وزن) ÷ جمع وزن‌ها × ۱۰۰. نمرهٔ هر عامل بین ۰ تا ۱ است و از داده‌ای که وارد کرده‌ای می‌آید؛ هیچ عدد تصادفی‌ای در کار نیست.", style = MaterialTheme.typography.bodySmall, color = P.textDim)
            }
            Spacer(Modifier.height(8.dp))
            fun pct(v: Int) = if (w.total == 0) "۰٪" else Fa.percent(v * 100 / w.total)
            SliderField("پتانسیل درآمد", w.income, 0..50, ::pct, P.emerald) { w = w.copy(income = it) }
            SliderField("هزینهٔ شروع کم", w.cost, 0..50, ::pct, P.coral) { w = w.copy(cost = it) }
            SliderField("زمان لازم کم", w.time, 0..50, ::pct, P.cyan) { w = w.copy(time = it) }
            SliderField("احتمال موفقیت", w.success, 0..50, ::pct, P.violetSoft) { w = w.copy(success = it) }
            SliderField("ریسک پایین", w.risk, 0..50, ::pct, P.orange) { w = w.copy(risk = it) }
            SliderField("سهولت اجرا", w.ease, 0..50, ::pct, P.lime) { w = w.copy(ease = it) }
            SliderField("تناسب با منابع من", w.fit, 0..50, ::pct, P.blue) { w = w.copy(fit = it) }
            TextButton(onClick = { w = ScoreWeights() }) { Text("بازگشت به وزن‌های پیش‌فرض") }
        }
        SaveBar(onSave = { vm.setWeights(w); vm.toast("وزن‌ها ذخیره شد"); nav.popBackStack() }, enabled = w.total > 0)
    }
}
