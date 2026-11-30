@file:OptIn(ExperimentalLayoutApi::class)

package com.kasbokar.radar.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import com.kasbokar.radar.ui.*
import java.time.LocalDate

@Composable
fun CheckCircle(done: Boolean, color: Color, onClick: () -> Unit) {
    val bg by animateColorAsState(if (done) color else Color.Transparent, label = "cc")
    val sc by animateFloatAsState(if (done) 1f else 0.9f, spring(dampingRatio = 0.4f), label = "s")
    Box(
        Modifier.size(28.dp).scale(sc).clip(CircleShape).background(bg).border(2.dp, color, CircleShape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { if (done) Icon(Icons.Rounded.Check, "انجام شد", tint = Color.White, modifier = Modifier.size(18.dp)) }
}

@Composable
fun TaskRow(t: Task, vm: RadarViewModel, projectName: String?, onOpen: () -> Unit, compact: Boolean = false) {
    val today = LocalDate.now(Time.zone)
    val done = t.status == TaskStatus.DONE
    val overdue = !done && t.dueDate != null && Time.date(t.dueDate).isBefore(today)
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val pc = priorityColor(t.priority)
    GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp), accent = if (overdue) P.coral else null, onClick = onOpen, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CheckCircle(done, if (overdue) P.coral else P.emerald) { vm.toggleTask(t) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    t.title, style = MaterialTheme.typography.bodyLarge, color = if (done) P.textFaint else P.text, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (done) TextDecoration.LineThrough else null,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Box(Modifier.padding(top = 5.dp).size(8.dp).clip(CircleShape).background(pc))
                    t.dueDate?.let { Pill(Time.relative(it, today) + if (t.reminderAt != null || t.category == "قرار") " " + Time.clock(it) else "", if (overdue) P.coral else P.cyan, icon = Icons.Rounded.Schedule) }
                    if (projectName != null && !compact) Pill(projectName, P.violetSoft, icon = Icons.Rounded.RocketLaunch)
                    if (t.recurrence != Recurrence.NONE) Pill(if (t.recurInterval > 1 || t.recurDays.isNotBlank() || t.recurAnchor == 1) RecurrenceCalc.describe(t) else Recurrence.label(t.recurrence), P.blue, icon = Icons.Rounded.Repeat)
                    if (t.reminderAt != null) Icon(Icons.Rounded.NotificationsActive, "یادآوری", tint = P.amber, modifier = Modifier.size(16.dp))
                    val cl = decodeChecklist(t.checklistJson)
                    if (cl.isNotEmpty()) Pill("${Fa.num(cl.count { it.done })}/${Fa.num(cl.size)}", P.textDim, icon = Icons.Rounded.Checklist)
                    if (t.archived) Pill("آرشیو", P.textFaint)
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Rounded.MoreVert, "گزینه‌ها", tint = P.textFaint) }
                DropdownMenu(menu, { menu = false }) {
                    if (!done) {
                        DropdownMenuItem({ Text("انتقال به فردا") }, { menu = false; vm.postpone(t, 1) }, leadingIcon = { Icon(Icons.Rounded.Today, null) })
                        DropdownMenuItem({ Text("انتقال به هفتهٔ بعد") }, { menu = false; vm.postpone(t, 7) }, leadingIcon = { Icon(Icons.Rounded.DateRange, null) })
                        DropdownMenuItem({ Text("اولویت: فوری") }, { menu = false; vm.saveTask(t.copy(priority = 3)) }, leadingIcon = { Icon(Icons.Rounded.PriorityHigh, null) })
                    }
                    DropdownMenuItem({ Text(if (t.archived) "خروج از آرشیو" else "آرشیو") }, { menu = false; vm.archiveTask(t) }, leadingIcon = { Icon(Icons.Rounded.Archive, null) })
                    DropdownMenuItem({ Text("حذف", color = P.coral) }, { menu = false; confirmDelete = true }, leadingIcon = { Icon(Icons.Rounded.DeleteOutline, null, tint = P.coral) })
                }
            }
        }
    }
    if (confirmDelete) ConfirmDialog("حذف کار", "«${t.title}» برای همیشه حذف شود؟", onConfirm = { confirmDelete = false; vm.deleteTask(t) }, onDismiss = { confirmDelete = false })
}

@Composable
fun ProjectCard(p: Project, progress: Int, openTasks: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val color = P.projectColors[p.color.mod(P.projectColors.size)]
    val today = LocalDate.now(Time.zone)
    GlassCard(modifier, accent = color, onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(projectIcon(p.icon), color)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.titleSmall, color = P.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(ProjectStatus.label(p.status) + (p.category.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelSmall, color = P.textDim)
            }
            ProgressRing(progress / 100f, 44.dp, 5.dp, track = color.copy(alpha = 0.15f), colors = listOf(color, color.copy(alpha = 0.6f))) {
                Text(Fa.num(progress), style = MaterialTheme.typography.labelMedium, color = P.text)
            }
        }
        Spacer(Modifier.height(10.dp))
        LinearBar(progress / 100f, color)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (p.nextAction.isNotBlank()) {
                Icon(Icons.Rounded.NearMe, null, tint = color, modifier = Modifier.size(14.dp)); Spacer(Modifier.width(4.dp))
                Text(p.nextAction, style = MaterialTheme.typography.labelSmall, color = P.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            } else Text("${Fa.num(openTasks)} کار باز", style = MaterialTheme.typography.labelSmall, color = P.textDim, modifier = Modifier.weight(1f))
            if (p.blocker.isNotBlank()) Pill("مانع", P.coral, icon = Icons.Rounded.Block)
            p.targetDate?.let { Spacer(Modifier.width(4.dp)); Pill(Time.relative(it, today), if (Time.date(it).isBefore(today)) P.coral else P.textDim, icon = Icons.Rounded.Flag) }
        }
    }
}

@Composable
fun ScoreBadge(score: Int, size: Int = 52) {
    val c = when { score >= 75 -> P.emerald; score >= 60 -> P.cyan; score >= 45 -> P.amber; else -> P.coral }
    ProgressRing(score / 100f, size.dp, 5.dp, track = c.copy(alpha = 0.15f), colors = listOf(c, c.copy(alpha = 0.6f))) {
        Text(Fa.num(score), style = MaterialTheme.typography.titleSmall, color = P.text)
    }
}

@Composable
fun OpportunityRow(o: Opportunity, score: OppScore, currency: String, onClick: () -> Unit) {
    GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp), accent = P.amber.takeIf { o.status == OppStatus.ACTIVE }, onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ScoreBadge(score.total)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(o.name, style = MaterialTheme.typography.titleSmall, color = P.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Pill(OppStatus.label(o.status), oppStatusColor(o.status))
                    if (o.estIncome > 0) Pill(Fa.moneyShort(o.estIncome, currency) + " /ماه", P.emerald, icon = Icons.Rounded.TrendingUp)
                    Pill("شروع: " + if (o.startCost == 0L) "رایگان" else Fa.moneyShort(o.startCost, currency), P.textDim)
                }
            }
        }
    }
}

@Composable
fun oppStatusColor(s: String) = when (s) {
    OppStatus.ACTIVE -> P.emerald; OppStatus.REVIEWING -> P.cyan; OppStatus.WAITING -> P.amber; OppStatus.REJECTED -> P.coral
    OppStatus.DONE -> P.violetSoft; else -> P.blue
}

@Composable
fun memColor(type: String) = when (type) {
    MemType.IDEA -> P.amber; MemType.LINK -> P.blue; MemType.CODE -> P.emerald; MemType.INFO -> P.coral; MemType.LEARN -> P.cyan
    MemType.CHECKLIST -> P.lime; MemType.FILE -> P.violetSoft; MemType.DOC -> P.orange; MemType.REF -> P.blue; else -> P.pink
}

fun memIcon(type: String) = when (type) {
    MemType.IDEA -> Icons.Rounded.Lightbulb; MemType.LINK -> Icons.Rounded.Link; MemType.CODE -> Icons.Rounded.Code; MemType.INFO -> Icons.Rounded.Key
    MemType.LEARN -> Icons.Rounded.School; MemType.CHECKLIST -> Icons.Rounded.Checklist; MemType.FILE -> Icons.Rounded.Image
    MemType.DOC -> Icons.Rounded.Description; MemType.REF -> Icons.Rounded.MenuBook; else -> Icons.Rounded.StickyNote2
}

@Composable
fun MemoryRow(m: MemoryItem, vm: RadarViewModel, onClick: () -> Unit) {
    val c = memColor(m.type)
    GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp), onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.Top) {
            IconBadge(memIcon(m.type), c, 38.dp, 20.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(m.title, style = MaterialTheme.typography.titleSmall, color = P.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val preview = m.body.ifBlank { m.url }
                if (preview.isNotBlank()) Text(preview, style = MaterialTheme.typography.bodySmall, color = P.textDim, maxLines = 2, overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Pill(MemType.label(m.type), c)
                    m.tags.split(',', '،').map { it.trim() }.filter { it.isNotEmpty() }.take(3).forEach { Pill("#$it", P.textDim) }
                    Text(Jalali.shortDate(Time.date(m.updatedAt)), style = MaterialTheme.typography.labelSmall, color = P.textFaint)
                }
            }
            IconButton(onClick = { vm.toggleFavorite(m) }, modifier = Modifier.size(32.dp)) {
                Icon(if (m.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder, "علاقه‌مندی", tint = if (m.favorite) P.amber else P.textFaint)
            }
        }
    }
}

@Composable
fun FinanceRow(f: FinanceRecord, currency: String, vm: RadarViewModel, onClick: () -> Unit) {
    val today = LocalDate.now(Time.zone)
    val (c, ic) = when (f.kind) {
        FinKind.INCOME -> P.emerald to Icons.Rounded.TrendingUp; FinKind.EXPENSE -> P.coral to Icons.Rounded.TrendingDown
        FinKind.RECEIVABLE -> P.lime to Icons.Rounded.CallReceived; else -> P.orange to Icons.Rounded.CallMade
    }
    val open = (f.kind == FinKind.RECEIVABLE || f.kind == FinKind.DEBT) && !f.settled
    val overdue = open && f.dueDate != null && Time.date(f.dueDate).isBefore(today)
    GlassCard(Modifier.fillMaxWidth().padding(vertical = 4.dp), accent = if (overdue) P.coral else null, onClick = onClick, padding = 12.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(ic, c, 38.dp, 20.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(f.title, style = MaterialTheme.typography.titleSmall, color = P.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(FinKind.label(f.kind) + (f.category.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), style = MaterialTheme.typography.labelSmall, color = P.textDim)
                    if (open) f.dueDate?.let { Pill("موعد " + Time.relative(it, today), if (overdue) P.coral else P.amber) }
                    else Text(Jalali.shortDate(Time.date(f.date)), style = MaterialTheme.typography.labelSmall, color = P.textFaint)
                    if (!open && (f.kind == FinKind.RECEIVABLE || f.kind == FinKind.DEBT)) Pill("تسویه", P.emerald)
                    if (f.sourceId.isNotBlank()) Pill("از سایت", P.cyan)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text((if (f.kind == FinKind.EXPENSE || f.kind == FinKind.DEBT) "−" else "+") + Fa.num(f.amount), style = MaterialTheme.typography.titleSmall, color = c)
                Text(currency, style = MaterialTheme.typography.labelSmall, color = P.textFaint)
                if (open) TextButton(onClick = { vm.settle(f) }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp), modifier = Modifier.height(28.dp)) {
                    Text(if (f.kind == FinKind.RECEIVABLE) "دریافت شد" else "پرداخت شد", style = MaterialTheme.typography.labelSmall, color = P.cyan)
                }
            }
        }
    }
}

@Composable
fun ScreenList(content: LazyListScopeContent) {
    androidx.compose.foundation.lazy.LazyColumn(
        Modifier.fillMaxSize().testTag("screenList"), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 120.dp),
        content = content,
    )
}
typealias LazyListScopeContent = androidx.compose.foundation.lazy.LazyListScope.() -> Unit
