@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package com.kasbokar.radar.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kasbokar.radar.core.*
import java.time.LocalDate
import java.time.LocalTime

val CardShape = RoundedCornerShape(22.dp)

@Composable
fun RadarBackground(content: @Composable BoxScope.() -> Unit) {
    val p = P
    Box(
        Modifier.fillMaxSize().background(p.bg).drawBehind {
            drawCircle(Brush.radialGradient(listOf(p.violet.copy(alpha = if (p.dark) 0.20f else 0.10f), Color.Transparent), center = Offset(size.width * 0.9f, 0f), radius = size.width * 0.9f))
            drawCircle(Brush.radialGradient(listOf(p.cyan.copy(alpha = if (p.dark) 0.10f else 0.06f), Color.Transparent), center = Offset(0f, size.height * 0.45f), radius = size.width * 0.8f))
        },
        content = content,
    )
}


@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    accent: Color? = null,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val p = P
    val bg = if (accent != null) Brush.linearGradient(listOf(accent.copy(alpha = if (p.dark) 0.16f else 0.10f), p.surface.copy(alpha = if (p.dark) 0.85f else 1f)))
    else Brush.linearGradient(listOf(p.surface2.copy(alpha = if (p.dark) 0.9f else 1f), p.surface.copy(alpha = if (p.dark) 0.85f else 1f)))
    Column(
        modifier
            .clip(CardShape)
            .background(bg)
            .border(1.dp, if (accent != null) accent.copy(alpha = 0.28f) else p.border, CardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

@Composable
fun HeroCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.clip(CardShape).background(P.hero).border(1.dp, Color.White.copy(alpha = 0.15f), CardShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(18.dp),
        content = content,
    )
}

@Composable
fun IconBadge(icon: ImageVector, color: Color, size: Dp = 40.dp, iconSize: Dp = 22.dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(color.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = color, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun Pill(text: String, color: Color, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.16f)).padding(horizontal = 10.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(13.dp)); Spacer(Modifier.width(4.dp)) }
        Text(text, color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
fun SectionHeader(title: String, icon: ImageVector? = null, color: Color = P.violetSoft, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) { Icon(icon, null, tint = color, modifier = Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)) }
        Text(title, style = MaterialTheme.typography.titleMedium, color = P.text, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) TextButton(onClick = onAction) { Text(action, color = P.cyan, style = MaterialTheme.typography.labelMedium) }
    }
}

@Composable
fun ProgressRing(
    progress: Float, size: Dp = 96.dp, stroke: Dp = 10.dp, track: Color = Color.White.copy(alpha = 0.12f),
    colors: List<Color> = listOf(P.violet, P.cyan, P.emerald), center: @Composable BoxScope.() -> Unit = {},
) {
    val anim by animateFloatAsState(progress.coerceIn(0f, 1f), tween(900, easing = FastOutSlowInEasing), label = "ring")
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val s = stroke.toPx()
            val arcSize = Size(this.size.width - s, this.size.height - s)
            drawArc(track, 0f, 360f, false, Offset(s / 2, s / 2), arcSize, style = Stroke(s, cap = StrokeCap.Round))
            if (anim > 0f) drawArc(Brush.sweepGradient(colors + colors.first()), -90f, 360f * anim, false, Offset(s / 2, s / 2), arcSize, style = Stroke(s, cap = StrokeCap.Round))
        }
        center()
    }
}

@Composable
fun LinearBar(progress: Float, color: Color, modifier: Modifier = Modifier, height: Dp = 8.dp) {
    val anim by animateFloatAsState(progress.coerceIn(0f, 1f), tween(800, easing = FastOutSlowInEasing), label = "bar")
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.15f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(anim).clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.7f), color))))
    }
}

/** Vertical bars (RTL aware: first value is drawn at the right side). */
@Composable
fun BarChart(values: List<Pair<String, Float>>, color: Color, modifier: Modifier = Modifier, highlightLast: Boolean = true) {
    val max = (values.maxOfOrNull { it.second } ?: 0f).coerceAtLeast(1f)
    val anim = remember { Animatable(0f) }
    LaunchedEffect(values) { anim.snapTo(0f); anim.animateTo(1f, tween(700)) }
    Row(modifier.fillMaxWidth().height(120.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
        values.forEachIndexed { i, (label, v) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                if (v > 0) Text(Fa.digits(v.toInt().toString()), style = MaterialTheme.typography.labelSmall, color = P.textDim)
                val h = (80 * (v / max) * anim.value).coerceAtLeast(4f)
                val c = if (highlightLast && i == values.lastIndex) color else color.copy(alpha = 0.55f)
                Box(Modifier.padding(horizontal = 6.dp).fillMaxWidth().height(h.dp).clip(RoundedCornerShape(8.dp)).background(Brush.verticalGradient(listOf(c, c.copy(alpha = 0.35f)))))
                Spacer(Modifier.height(4.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, color = P.textFaint, maxLines = 1)
            }
        }
    }
}

@Composable
fun DualBarChart(items: List<Triple<String, Long, Long>>, inColor: Color, outColor: Color, modifier: Modifier = Modifier) {
    val max = items.maxOfOrNull { maxOf(it.second, it.third) }?.toFloat()?.coerceAtLeast(1f) ?: 1f
    val anim = remember { Animatable(0f) }
    LaunchedEffect(items) { anim.snapTo(0f); anim.animateTo(1f, tween(700)) }
    Row(modifier.fillMaxWidth().height(130.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
        items.forEach { (label, a, b) ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.Center) {
                    Box(Modifier.width(10.dp).height((95 * a / max * anim.value).coerceAtLeast(3f).dp).clip(RoundedCornerShape(5.dp)).background(inColor))
                    Spacer(Modifier.width(3.dp))
                    Box(Modifier.width(10.dp).height((95 * b / max * anim.value).coerceAtLeast(3f).dp).clip(RoundedCornerShape(5.dp)).background(outColor))
                }
                Spacer(Modifier.height(4.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, color = P.textFaint, maxLines = 1, overflow = TextOverflow.Clip)
            }
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, subtitle: String, color: Color = P.violetSoft, action: String? = null, onAction: (() -> Unit)? = null) {
    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val pulse = rememberInfiniteTransition(label = "empty")
        val s by pulse.animateFloat(0.92f, 1.06f, infiniteRepeatable(tween(1600), RepeatMode.Reverse), label = "s")
        Box(Modifier.size((72 * s).dp).clip(CircleShape).background(color.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = color, modifier = Modifier.size(34.dp))
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, color = P.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = P.textDim, textAlign = TextAlign.Center)
        if (action != null && onAction != null) {
            Spacer(Modifier.height(12.dp))
            Button(onClick = onAction, shape = RoundedCornerShape(14.dp)) { Text(action) }
        }
    }
}

@Composable
fun RTopBar(title: String, onBack: (() -> Unit)? = null, subtitle: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "بازگشت", tint = P.text) }
        else Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = P.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = P.textDim)
        }
        actions()
    }
}

@Composable
fun RField(
    label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
    singleLine: Boolean = true, minLines: Int = 1, keyboard: KeyboardType = KeyboardType.Text, placeholder: String? = null,
    leading: ImageVector? = null,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = singleLine, minLines = minLines,
        placeholder = placeholder?.let { { Text(it, color = P.textFaint) } },
        leadingIcon = leading?.let { { Icon(it, null, tint = P.textDim) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        shape = RoundedCornerShape(16.dp), modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = P.violet, unfocusedBorderColor = P.border, focusedLabelColor = P.violetSoft,
            unfocusedContainerColor = P.surface.copy(alpha = 0.5f), focusedContainerColor = P.surface.copy(alpha = 0.7f),
        ),
    )
}

/** Money input that shows the grouped Persian number below the field. */
@Composable
fun MoneyField(label: String, amount: Long, currency: String, onChange: (Long) -> Unit) {
    var text by remember(amount == 0L) { mutableStateOf(if (amount == 0L) "" else amount.toString()) }
    Column {
        RField(label, text, { v -> val n = Fa.normalizeDigits(v).filter { it.isDigit() }.take(15); text = n; onChange(n.toLongOrNull() ?: 0) },
            keyboard = KeyboardType.Number, leading = Icons.Rounded.Payments)
        if (amount > 0) Text(Fa.money(amount, currency), style = MaterialTheme.typography.labelMedium, color = P.emerald, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
fun <T> ChoiceChips(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, color: @Composable (T) -> Color = { P.violet }) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 4.dp)) {
        options.forEach { o ->
            val sel = o == selected
            val c = color(o)
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(if (sel) c.copy(alpha = 0.9f) else P.surface2)
                    .border(1.dp, if (sel) c else P.border, RoundedCornerShape(50)).clickable { onSelect(o) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) { Text(label(o), style = MaterialTheme.typography.labelMedium, color = if (sel) Color.White else P.textDim) }
        }
    }
}

@Composable
fun FilterRow(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, color: Color = P.violet) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Spacer(Modifier.width(8.dp))
        options.forEach { (key, label) ->
            val sel = key == selected
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(if (sel) color else P.surface2.copy(alpha = 0.8f))
                    .border(1.dp, if (sel) color else P.border, RoundedCornerShape(50)).clickable { onSelect(key) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
            ) { Text(label, style = MaterialTheme.typography.labelMedium, color = if (sel) Color.White else P.textDim) }
        }
        Spacer(Modifier.width(8.dp))
    }
}

@Composable
fun SliderField(label: String, value: Int, range: IntRange, valueLabel: (Int) -> String, color: Color = P.violet, onChange: (Int) -> Unit) {
    Column(Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = P.text, modifier = Modifier.weight(1f))
            Text(valueLabel(value), style = MaterialTheme.typography.labelLarge, color = color)
        }
        Slider(
            value = value.toFloat(), onValueChange = { onChange(it.toInt()) }, valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first - 1).coerceIn(0, 100),
            colors = SliderDefaults.colors(thumbColor = color, activeTrackColor = color, inactiveTrackColor = color.copy(alpha = 0.2f), activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
        )
    }
}

val PRIORITY_LABELS = listOf("کم", "عادی", "بالا", "فوری")
@Composable fun priorityColor(p: Int) = when (p) { 3 -> P.coral; 2 -> P.amber; 1 -> P.cyan; else -> P.textFaint }

@Composable
fun PriorityPicker(value: Int, onChange: (Int) -> Unit) {
    ChoiceChips((0..3).toList(), value, { PRIORITY_LABELS[it] }, onChange, color = { priorityColor(it) })
}

@Composable
fun FieldLabel(text: String) { Text(text, style = MaterialTheme.typography.labelLarge, color = P.textDim, modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)) }

/** Date field using the Jalali picker; ms is epoch millis at local noon-ish of the chosen day (time preserved). */
@Composable
fun DateField(label: String, ms: Long?, onChange: (Long?) -> Unit, withTime: Boolean = false) {
    var showDate by remember { mutableStateOf(false) }
    var showTime by remember { mutableStateOf(false) }
    val today = LocalDate.now(Time.zone)
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(P.surface.copy(alpha = 0.5f)).border(1.dp, P.border, RoundedCornerShape(16.dp))
                .clickable { showDate = true }.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.CalendarMonth, null, tint = P.cyan, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.labelSmall, color = P.textDim)
                Text(ms?.let { Jalali.longDate(Time.date(it)) + if (withTime) " — " + Time.clock(it) else "" } ?: "بدون تاریخ", style = MaterialTheme.typography.bodyMedium, color = P.text)
            }
            if (ms != null) IconButton(onClick = { onChange(null) }, modifier = Modifier.size(28.dp)) { Icon(Icons.Rounded.Close, "حذف تاریخ", tint = P.textFaint, modifier = Modifier.size(18.dp)) }
        }
        if (withTime && ms != null) {
            Spacer(Modifier.width(8.dp))
            OutlinedButton(onClick = { showTime = true }, shape = RoundedCornerShape(14.dp)) { Icon(Icons.Rounded.Schedule, null, modifier = Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text(Time.clock(ms)) }
        }
    }
    if (showDate) JalaliDatePickerDialog(ms?.let { Time.date(it) } ?: today, onDismiss = { showDate = false }) { d ->
        showDate = false
        val t = ms?.let { Time.dateTime(it).toLocalTime() } ?: LocalTime.of(10, 0)
        onChange(d?.let { Time.ms(it.atTime(t)) })
    }
    if (showTime && ms != null) {
        val dt = Time.dateTime(ms)
        val st = rememberTimePickerState(dt.hour, dt.minute, true)
        AlertDialog(
            onDismissRequest = { showTime = false },
            confirmButton = { TextButton(onClick = { showTime = false; onChange(Time.ms(dt.toLocalDate().atTime(st.hour, st.minute))) }) { Text("تأیید") } },
            dismissButton = { TextButton(onClick = { showTime = false }) { Text("انصراف") } },
            text = { TimePicker(st) },
        )
    }
}

@Composable
fun JalaliDatePickerDialog(initial: LocalDate, onDismiss: () -> Unit, onPick: (LocalDate?) -> Unit) {
    val today = LocalDate.now(Time.zone)
    var month by remember { mutableStateOf(Jalali.fromGregorian(initial).let { JDate(it.y, it.m, 1) }) }
    var sel by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPick(sel) }) { Text("تأیید") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
        title = null,
        text = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { month = if (month.m == 1) JDate(month.y - 1, 12, 1) else JDate(month.y, month.m - 1, 1) }) { Icon(Icons.Rounded.ChevronRight, "ماه قبل") }
                    Text("${Jalali.MONTHS[month.m - 1]} ${Fa.digits(month.y.toString())}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), textAlign = TextAlign.Center)
                    IconButton(onClick = { month = if (month.m == 12) JDate(month.y + 1, 1, 1) else JDate(month.y, month.m + 1, 1) }) { Icon(Icons.Rounded.ChevronLeft, "ماه بعد") }
                }
                Row { listOf("ش", "ی", "د", "س", "چ", "پ", "ج").forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, color = P.textFaint, style = MaterialTheme.typography.labelMedium) } }
                val first = Jalali.toGregorian(month)
                val offset = (first.dayOfWeek.value - java.time.DayOfWeek.SATURDAY.value + 7) % 7
                val len = Jalali.monthLength(month.y, month.m)
                val cells = List(offset) { 0 } + (1..len).toList()
                cells.chunked(7).forEach { week ->
                    Row {
                        week.forEach { d ->
                            Box(Modifier.weight(1f).aspectRatio(1f).padding(2.dp), contentAlignment = Alignment.Center) {
                                if (d > 0) {
                                    val g = Jalali.toGregorian(JDate(month.y, month.m, d))
                                    val isSel = g == sel; val isToday = g == today
                                    Box(
                                        Modifier.fillMaxSize().clip(CircleShape).background(if (isSel) P.violet else Color.Transparent)
                                            .border(if (isToday && !isSel) 1.dp else 0.dp, if (isToday && !isSel) P.cyan else Color.Transparent, CircleShape)
                                            .clickable { sel = g }, contentAlignment = Alignment.Center,
                                    ) { Text(Fa.num(d), color = if (isSel) Color.White else P.text, style = MaterialTheme.typography.bodyMedium) }
                                }
                            }
                        }
                        repeat(7 - week.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Spacer(Modifier.height(6.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("امروز" to 0L, "فردا" to 1L, "هفتهٔ بعد" to 7L).forEach { (l, off) ->
                        AssistChip(onClick = { onPick(today.plusDays(off)) }, label = { Text(l) })
                    }
                    AssistChip(onClick = { onPick(null) }, label = { Text("بدون تاریخ") })
                }
            }
        },
    )
}

@Composable
fun ConfirmDialog(title: String, text: String, confirm: String = "حذف", danger: Boolean = true, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss, icon = { Icon(if (danger) Icons.Rounded.WarningAmber else Icons.Rounded.HelpOutline, null, tint = if (danger) P.coral else P.cyan) },
        title = { Text(title) }, text = { Text(text) },
        confirmButton = { Button(onClick = onConfirm, colors = ButtonDefaults.buttonColors(containerColor = if (danger) P.coral else P.violet)) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } },
    )
}

@Composable
fun SaveBar(onSave: () -> Unit, enabled: Boolean = true, label: String = "ذخیره", onDelete: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().background(P.bg.copy(alpha = 0.95f)).navigationBarsPadding().imePadding().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = onSave, enabled = enabled, modifier = Modifier.weight(1f).height(52.dp), shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = P.violet),
        ) { Icon(Icons.Rounded.Check, null); Spacer(Modifier.width(6.dp)); Text(label, style = MaterialTheme.typography.titleSmall) }
        if (onDelete != null) {
            Spacer(Modifier.width(10.dp))
            OutlinedButton(onClick = onDelete, modifier = Modifier.height(52.dp), shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, P.coral.copy(alpha = 0.6f))) {
                Icon(Icons.Rounded.DeleteOutline, "حذف", tint = P.coral)
            }
        }
    }
}

@Composable
fun StatTile(label: String, value: String, color: Color, icon: ImageVector, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    GlassCard(modifier, accent = color, onClick = onClick, padding = 12.dp) {
        IconBadge(icon, color, 34.dp, 18.dp)
        Spacer(Modifier.height(8.dp))
        // v1.1: never cut values with "…" — shrink the font until the whole value fits (wraps to 2 lines as a last resort).
        AutoSizeText(value, MaterialTheme.typography.titleMedium, P.text)
        Text(label, style = MaterialTheme.typography.labelSmall, color = P.textDim, maxLines = 1)
    }
}

/** Single-line text that shrinks (down to [minSize]) instead of being truncated; if still too long it wraps to two lines. */
@Composable
fun AutoSizeText(text: String, style: androidx.compose.ui.text.TextStyle, color: Color, modifier: Modifier = Modifier, minSize: Float = 9f) {
    val base = if (style.fontSize.isSp) style.fontSize.value else 16f
    var size by remember(text) { mutableFloatStateOf(base) }
    var wrap by remember(text) { mutableStateOf(false) }
    Text(
        text, modifier = modifier, color = color, softWrap = wrap, maxLines = if (wrap) 2 else 1,
        style = style.copy(fontSize = size.sp, lineHeight = (size * 1.3f).sp),
        onTextLayout = { r ->
            if (!wrap && (r.didOverflowWidth || r.hasVisualOverflow)) {
                if (size > minSize) size = (size - 1f).coerceAtLeast(minSize) else wrap = true
            }
        },
    )
}

@Composable
fun KeyValue(k: String, v: String, color: Color = P.text) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(k, style = MaterialTheme.typography.bodySmall, color = P.textDim, modifier = Modifier.weight(1f))
        Text(v, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = color)
    }
}

val PROJECT_ICONS: List<Pair<String, ImageVector>> = listOf(
    "rocket" to Icons.Rounded.RocketLaunch, "school" to Icons.Rounded.School, "web" to Icons.Rounded.Language,
    "work" to Icons.Rounded.Work, "code" to Icons.Rounded.Code, "brush" to Icons.Rounded.Palette,
    "money" to Icons.Rounded.Savings, "fitness" to Icons.Rounded.FitnessCenter, "home" to Icons.Rounded.Home,
    "camera" to Icons.Rounded.PhotoCamera, "store" to Icons.Rounded.Storefront, "heart" to Icons.Rounded.Favorite,
)
fun projectIcon(key: String): ImageVector = PROJECT_ICONS.firstOrNull { it.first == key }?.second ?: Icons.Rounded.RocketLaunch

@Composable fun fs(n: Int) = n.sp
