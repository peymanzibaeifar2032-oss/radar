@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.kasbokar.radar.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import java.time.LocalDate

@Composable
fun captureIcon(type: String): Pair<ImageVector, Color> = when (type) {
    CaptureType.TASK -> Icons.Rounded.TaskAlt to P.cyan
    CaptureType.IDEA -> Icons.Rounded.Lightbulb to P.amber
    CaptureType.NOTE -> Icons.Rounded.StickyNote2 to P.pink
    CaptureType.PROJECT -> Icons.Rounded.RocketLaunch to P.violetSoft
    CaptureType.OPPORTUNITY -> Icons.Rounded.Radar to P.orange
    CaptureType.EXPENSE -> Icons.Rounded.TrendingDown to P.coral
    CaptureType.INCOME -> Icons.Rounded.TrendingUp to P.emerald
    CaptureType.RECEIVABLE -> Icons.Rounded.CallReceived to P.lime
    CaptureType.DEBT -> Icons.Rounded.CallMade to P.coral
    CaptureType.REMINDER -> Icons.Rounded.NotificationsActive to P.blue
    CaptureType.APPOINTMENT -> Icons.Rounded.Event to P.cyan
    CaptureType.LINK -> Icons.Rounded.Link to P.blue
    CaptureType.FILE -> Icons.Rounded.AttachFile to P.violetSoft
    else -> Icons.Rounded.Info to P.amber
}

@Composable
fun QuickCaptureSheet(vm: RadarViewModel, onDismiss: () -> Unit, initialType: String? = null, startVoice: Boolean = false) {
    val ctx = LocalContext.current
    val settings by vm.settings.collectAsState()
    val projects by vm.projects.collectAsState()
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val today = LocalDate.now(Time.zone)
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var type by remember { mutableStateOf(initialType ?: CaptureType.TASK) }
    var userPicked by remember { mutableStateOf(initialType != null) }
    var amount by remember { mutableLongStateOf(0L) }
    var amountTouched by remember { mutableStateOf(false) }
    var date by remember { mutableStateOf<Long?>(null) }
    var dateTouched by remember { mutableStateOf(false) }
    var priority by remember { mutableIntStateOf(1) }
    var category by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var projectId by remember { mutableStateOf<Long?>(null) }
    var fileUri by remember { mutableStateOf("") }
    var showMore by remember { mutableStateOf(false) }
    val guess = remember(title) { TypeSuggester.guess(title) }
    val focus = remember { FocusRequester() }
    var voiceMsg by remember { mutableStateOf<String?>(null) }
    val voice = rememberVoiceInput(
        onText = { said -> title = if (title.isBlank()) said else title.trimEnd() + " " + said; voiceMsg = null },
        onError = { voiceMsg = it },
    )
    LaunchedEffect(Unit) { if (startVoice) voice() else runCatching { focus.requestFocus() } }

    // Auto-suggest: apply guessed type/amount/date until the user explicitly picks something.
    LaunchedEffect(guess) {
        if (!userPicked && guess.confidence >= 50) type = guess.type
        if (!amountTouched) guess.amount?.let { amount = it }
        if (!dateTouched) guess.dueOffsetDays?.let { date = Time.startOfDay(today.plusDays(it.toLong())) + 10 * 3600_000L }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            fileUri = uri.toString(); if (title.isBlank()) title = uri.lastPathSegment?.substringAfterLast('/') ?: "فایل"
        }
    }

    fun save() {
        val t = title.trim(); if (t.isEmpty()) return
        val tagList = tags.trim()
        when (type) {
            CaptureType.TASK, CaptureType.REMINDER, CaptureType.APPOINTMENT -> vm.saveTask(Task(
                title = t, description = desc, priority = priority, dueDate = date, projectId = projectId, tags = tagList,
                category = category.ifBlank { if (type == CaptureType.APPOINTMENT) "قرار" else if (type == CaptureType.REMINDER) "یادآوری" else "" },
                reminderAt = if (type != CaptureType.TASK) date else null, important = priority >= 2,
            ))
            CaptureType.PROJECT -> vm.saveProject(Project(name = t, description = desc, category = category, priority = priority, targetDate = date, status = ProjectStatus.IDEA))
            CaptureType.OPPORTUNITY -> vm.saveOpportunity(Opportunity(name = t, description = desc, category = category, estIncome = amount, reviewDate = date))
            CaptureType.EXPENSE, CaptureType.INCOME, CaptureType.RECEIVABLE, CaptureType.DEBT -> {
                val open = type == CaptureType.RECEIVABLE || type == CaptureType.DEBT
                vm.saveFinance(FinanceRecord(kind = type, title = t, amount = amount, category = category, note = desc,
                    settled = !open, date = if (open) System.currentTimeMillis() else (date ?: System.currentTimeMillis()), dueDate = if (open) date else null, projectId = projectId))
            }
            else -> vm.saveMemory(MemoryItem(
                title = t, body = desc, tags = tagList, category = category, projectId = projectId, fileUri = fileUri,
                type = when (type) { CaptureType.IDEA -> MemType.IDEA; CaptureType.LINK -> MemType.LINK; CaptureType.FILE -> MemType.FILE; CaptureType.INFO -> MemType.INFO; else -> MemType.NOTE },
                url = if (type == CaptureType.LINK) Regex("(https?://\\S+|www\\.\\S+)").find(t + " " + desc)?.value ?: "" else "",
            ))
        }
        onDismiss()
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheet, containerColor = P.bg2, dragHandle = { BottomSheetDefaults.DragHandle(color = P.textFaint) }) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 18.dp).imePadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Bolt, null, tint = P.amber)
                Spacer(Modifier.width(6.dp))
                Text("ثبت سریع", style = MaterialTheme.typography.titleLarge, color = P.text, modifier = Modifier.weight(1f))
                Text("هر چیزی در ذهنت هست بنویس", style = MaterialTheme.typography.bodySmall, color = P.textDim)
            }
            Spacer(Modifier.height(10.dp))
            val moneyType = CaptureType.isMoney(type)
            OutlinedTextField(
                value = title, onValueChange = { title = it }, modifier = Modifier.fillMaxWidth().focusRequester(focus),
                placeholder = { Text("مثلاً: خرید هاست ۲ میلیون، جلسه با علی فردا، ایدهٔ اپ…", color = P.textFaint) },
                shape = RoundedCornerShape(18.dp), minLines = 2,
                trailingIcon = {
                    // Voice is off for money entries so amounts are never spoken into a third-party speech service.
                    IconButton(onClick = { if (moneyType) voiceMsg = "برای موارد مالی، ثبت با صدا خاموش است تا مبلغ‌ها به سرویس گفتار نروند؛ لطفاً تایپ کن." else voice() }) {
                        Icon(Icons.Rounded.Mic, "ثبت با صدا", tint = if (moneyType) P.textFaint else P.violet)
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = P.violet, unfocusedBorderColor = P.border, focusedContainerColor = P.surface, unfocusedContainerColor = P.surface),
            )
            voiceMsg?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = P.amber, modifier = Modifier.padding(top = 4.dp)) }
            AnimatedVisibility(title.isNotBlank() && guess.confidence > 0) {
                val (ic, col) = captureIcon(guess.type)
                Row(
                    Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(col.copy(alpha = 0.12f))
                        .clickable { type = guess.type; userPicked = true }.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = col, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                    Text("پیشنهاد: ${CaptureType.label(guess.type)}" + (guess.amount?.let { " · " + Fa.moneyShort(it, settings.currency) } ?: "") +
                        (guess.dueOffsetDays?.let { " · " + Time.relative(Time.startOfDay(today.plusDays(it.toLong())), today) } ?: ""),
                        style = MaterialTheme.typography.labelLarge, color = P.text, modifier = Modifier.weight(1f))
                    Text("${guess.reason} · ${Fa.percent(guess.confidence)}", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                }
            }
            FieldLabel("نوع (قابل تغییر)")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CaptureType.ALL.forEach { ct ->
                    val (ic, col) = captureIcon(ct)
                    val sel = ct == type
                    Row(
                        Modifier.clip(RoundedCornerShape(14.dp)).background(if (sel) col.copy(alpha = 0.85f) else P.surface)
                            .border(1.dp, if (sel) col else P.border, RoundedCornerShape(14.dp))
                            .clickable { type = ct; userPicked = true }.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(ic, null, tint = if (sel) Color.White else col, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp))
                        Text(CaptureType.label(ct), style = MaterialTheme.typography.labelMedium, color = if (sel) Color.White else P.text)
                    }
                }
            }
            if (CaptureType.isMoney(type) || type == CaptureType.OPPORTUNITY) {
                MoneyField(if (type == CaptureType.OPPORTUNITY) "درآمد ماهانهٔ تخمینی" else "مبلغ", amount, settings.currency) { amount = it; amountTouched = true }
            }
            val dateLabel = when (type) {
                CaptureType.RECEIVABLE -> "موعد دریافت"; CaptureType.DEBT -> "موعد پرداخت"; CaptureType.EXPENSE, CaptureType.INCOME -> "تاریخ"
                CaptureType.REMINDER -> "زمان یادآوری"; CaptureType.APPOINTMENT -> "زمان قرار"; CaptureType.OPPORTUNITY -> "موعد بررسی"
                CaptureType.PROJECT -> "تاریخ هدف"; else -> "موعد"
            }
            if (type !in listOf(CaptureType.NOTE, CaptureType.IDEA, CaptureType.LINK, CaptureType.FILE, CaptureType.INFO)) {
                DateField(dateLabel, date, { date = it; dateTouched = true }, withTime = type == CaptureType.REMINDER || type == CaptureType.APPOINTMENT || type == CaptureType.TASK)
            }
            if (type in listOf(CaptureType.TASK, CaptureType.REMINDER, CaptureType.APPOINTMENT, CaptureType.PROJECT)) {
                FieldLabel("اولویت"); PriorityPicker(priority) { priority = it }
            }
            if (type == CaptureType.FILE) {
                OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, shape = RoundedCornerShape(14.dp), modifier = Modifier.padding(top = 6.dp)) {
                    Icon(Icons.Rounded.AttachFile, null); Spacer(Modifier.width(6.dp)); Text(if (fileUri.isBlank()) "انتخاب فایل یا عکس" else "فایل انتخاب شد ✓")
                }
            }
            TextButton(onClick = { showMore = !showMore }) {
                Icon(if (showMore) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null); Text(if (showMore) "جزئیات کمتر" else "توضیح، دسته، برچسب، پروژه")
            }
            AnimatedVisibility(showMore) {
                Column {
                    RField("توضیحات", desc, { desc = it }, singleLine = false, minLines = 2)
                    RField("دسته‌بندی", category, { category = it })
                    if (type !in listOf(CaptureType.PROJECT, CaptureType.OPPORTUNITY) && !CaptureType.isMoney(type)) RField("برچسب‌ها (با کاما جدا کن)", tags, { tags = it })
                    if (type != CaptureType.PROJECT && type != CaptureType.OPPORTUNITY && projects.isNotEmpty()) {
                        FieldLabel("اتصال به پروژه")
                        ChoiceChips(listOf<Long?>(null) + projects.filter { it.status != ProjectStatus.ARCHIVED }.map { it.id }, projectId,
                            { id -> if (id == null) "هیچ" else projects.first { it.id == id }.name }, { projectId = it })
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = ::save, enabled = title.isNotBlank() && (!CaptureType.isMoney(type) || amount > 0),
                modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(18.dp), colors = ButtonDefaults.buttonColors(containerColor = P.violet),
            ) { Icon(Icons.Rounded.Check, null); Spacer(Modifier.width(6.dp)); Text("ثبت ${CaptureType.label(type)}", style = MaterialTheme.typography.titleSmall) }
            if (CaptureType.isMoney(type) && amount <= 0 && title.isNotBlank()) Text("مبلغ را وارد کن", color = P.coral, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
