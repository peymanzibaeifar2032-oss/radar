package com.kasbokar.radar.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.kasbokar.radar.core.*
import com.kasbokar.radar.ui.*
import java.time.LocalDate

@Composable
private fun kindColor(kind: String): Color = when (kind) {
    "TASK" -> P.cyan; "REPEAT" -> P.blue; "REMINDER" -> P.amber; "GOAL" -> P.emerald; else -> P.coral
}

private fun kindLabel(kind: String) = when (kind) {
    "TASK" -> "کار"; "REPEAT" -> "تکرار"; "REMINDER" -> "یادآوری"; "GOAL" -> "مهلت هدف"; else -> "موعد مالی"
}

/** Jalali (Shamsi) month view: dots per day for tasks, repeats, reminders, goal deadlines and money due dates. */
@Composable
fun CalendarScreen(vm: RadarViewModel, nav: NavHostController) {
    val tasks by vm.tasks.collectAsStateWithLifecycle()
    val goals by vm.goals.collectAsStateWithLifecycle()
    val fin by vm.finance.collectAsStateWithLifecycle()
    val today = LocalDate.now(Time.zone)
    val tj = Jalali.fromGregorian(today)
    var ym by rememberSaveable { mutableStateOf(tj.y * 100 + tj.m) }
    val jy = ym / 100; val jm = ym % 100
    var selected by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val sel = LocalDate.ofEpochDay(selected)
    val cells = remember(jy, jm) { CalendarCalc.grid(jy, jm) }
    val from = Jalali.toGregorian(JDate(jy, jm, 1))
    val to = from.plusDays(Jalali.monthLength(jy, jm).toLong())
    val byDay = remember(tasks, goals, fin, jy, jm) { CalendarCalc.items(from, to, tasks, goals, fin) }
    val selItems = remember(tasks, goals, fin, selected) {
        if (!sel.isBefore(from) && sel.isBefore(to)) byDay[sel].orEmpty() else CalendarCalc.items(sel, sel.plusDays(1), tasks, goals, fin)[sel].orEmpty()
    }
    fun go(by: Int) { val (y, m) = CalendarCalc.shift(jy, jm, by); ym = y * 100 + m; selected = Jalali.toGregorian(JDate(y, m, 1)).let { if (y == tj.y && m == tj.m) today else it }.toEpochDay() }

    Column {
        RTopBar("تقویم شمسی", { nav.popBackStack() }, subtitle = "کارها، یادآوری‌ها و اهداف روی تقویم") {
            TextButton(onClick = { ym = tj.y * 100 + tj.m; selected = today.toEpochDay() }) { Text("امروز") }
        }
        ScreenList {
            item {
                GlassCard(Modifier.fillMaxWidth(), accent = P.violet, padding = 12.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { go(-1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "ماه قبل", tint = P.text) }
                        Text("${Jalali.MONTHS[jm - 1]} ${Fa.digits(jy.toString())}", style = MaterialTheme.typography.titleLarge, color = P.text, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                        IconButton(onClick = { go(1) }) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "ماه بعد", tint = P.text) }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        listOf("ش", "ی", "د", "س", "چ", "پ", "ج").forEachIndexed { i, d ->
                            Text(d, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium, color = if (i == 6) P.coral else P.textDim)
                        }
                    }
                    cells.chunked(7).forEach { week ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            (0 until 7).forEach { i ->
                                val d = week.getOrNull(i)
                                Box(Modifier.weight(1f).aspectRatio(0.9f).padding(2.dp)) {
                                    if (d != null) DayCell(d, byDay[d].orEmpty(), d == today, d.toEpochDay() == selected, i == 6) { selected = d.toEpochDay() }
                                }
                            }
                        }
                    }
                    Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("TASK", "REPEAT", "REMINDER", "GOAL", "MONEY").forEach { k ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(7.dp).clip(CircleShape).background(kindColor(k))); Spacer(Modifier.width(3.dp))
                                Text(kindLabel(k), style = MaterialTheme.typography.labelSmall, color = P.textDim)
                            }
                        }
                    }
                }
            }
            item { SectionHeader(Jalali.longDate(sel), Icons.Rounded.EventNote, P.cyan, "کار برای این روز", { nav.navigate("taskEdit/0") }) }
            if (selItems.isEmpty()) item {
                GlassCard(Modifier.fillMaxWidth()) { Text("برای این روز چیزی ثبت نشده.", style = MaterialTheme.typography.bodySmall, color = P.textDim) }
            }
            items(selItems, key = { it.kind + it.refId + it.title }) { it2 ->
                GlassCard(Modifier.fillMaxWidth().padding(vertical = 3.dp), accent = kindColor(it2.kind), padding = 12.dp, onClick = {
                    when (it2.kind) { "TASK", "REPEAT", "REMINDER" -> nav.navigate("taskEdit/${it2.refId}"); "GOAL" -> nav.navigate("goalEdit/${it2.refId}"); else -> nav.navigate("finEdit/${it2.refId}") }
                }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(kindColor(it2.kind))); Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(it2.title, style = MaterialTheme.typography.bodyMedium, color = if (it2.done) P.textFaint else P.text, textDecoration = if (it2.done) TextDecoration.LineThrough else null)
                            Text(kindLabel(it2.kind) + (it2.time?.let { " · ساعت " + Time.clock(it) } ?: "") + if (it2.kind == "REPEAT") " (نوبت‌های بعدی)" else "", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                        }
                        if (it2.done) Icon(Icons.Rounded.CheckCircle, null, tint = P.emerald, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(d: LocalDate, items: List<CalItem>, isToday: Boolean, isSelected: Boolean, friday: Boolean, onClick: () -> Unit) {
    val j = Jalali.fromGregorian(d)
    val bg = when { isSelected -> P.violet.copy(alpha = 0.85f); isToday -> P.cyan.copy(alpha = 0.18f); else -> P.surface2.copy(alpha = 0.45f) }
    Column(
        Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(bg)
            .then(if (isToday && !isSelected) Modifier.border(1.dp, P.cyan, RoundedCornerShape(12.dp)) else Modifier)
            .clickable(onClick = onClick).padding(top = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(Fa.num(j.d), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal),
            color = when { isSelected -> Color.White; friday -> P.coral; else -> P.text })
        Spacer(Modifier.height(2.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            items.map { it.kind }.distinct().take(4).forEach { k -> Box(Modifier.size(5.dp).clip(CircleShape).background(if (isSelected) Color.White else kindColor(k))) }
        }
        if (items.size > 1) Text(Fa.num(items.size), style = MaterialTheme.typography.labelSmall, color = if (isSelected) Color.White.copy(alpha = 0.85f) else P.textFaint)
    }
}
