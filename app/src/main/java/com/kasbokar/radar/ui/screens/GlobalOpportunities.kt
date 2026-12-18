@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.kasbokar.radar.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasbokar.radar.core.*
import com.kasbokar.radar.data.*
import com.kasbokar.radar.research.GlobalOpp
import com.kasbokar.radar.research.GlobalOppList
import com.kasbokar.radar.research.GlobalOpportunities
import com.kasbokar.radar.research.OppContact
import com.kasbokar.radar.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Opens a validated link: web links in Google Chrome (fallback: default browser), mailto:/tel: via the Android chooser. */
fun openOpportunityLink(ctx: Context, raw: String): Boolean {
    val url = GlobalOpportunities.safeLink(raw) ?: return false
    if (url.startsWith("http://") || url.startsWith("https://")) return openInChrome(ctx, url)
    val i = Intent(if (url.startsWith("mailto:", true)) Intent.ACTION_SENDTO else Intent.ACTION_DIAL, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    return runCatching { ctx.startActivity(i); true }.getOrDefault(false)
}

@Composable
fun RadarHubScreen(vm: RadarViewModel, nav: NavHostController) {
    var tab by rememberSaveable { mutableStateOf("global") }
    Column {
        TabRow(selectedTabIndex = if (tab == "global") 0 else 1, containerColor = androidx.compose.ui.graphics.Color.Transparent, contentColor = P.amber) {
            Tab(selected = tab == "global", onClick = { tab = "global" }, text = { Text("فرصت‌های جهانی") }, icon = { Icon(Icons.Rounded.Public, null) })
            Tab(selected = tab == "mine", onClick = { tab = "mine" }, text = { Text("فرصت‌های من") }, icon = { Icon(Icons.Rounded.EditNote, null) })
        }
        if (tab == "global") GlobalOpportunitiesScreen(vm) else RadarScreen(vm, nav)
    }
}

@Composable
fun GlobalOpportunitiesScreen(vm: RadarViewModel) {
    val ctx = LocalContext.current
    val s by vm.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var data by remember { mutableStateOf<GlobalOppList?>(null) }
    var loading by remember { mutableStateOf(false) }
    var refreshing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf("all") }

    suspend fun load(refresh: Boolean) {
        val token = vm.researchTokens.get()
        if (token == null) { error = "برای دیدن فرصت‌های جهانی اول در بخش چت با گوگل وارد شو."; return }
        if (refresh) refreshing = true else loading = true
        error = null
        try {
            val r = withContext(Dispatchers.IO) { GlobalOpportunities.fetch(s.researchServer, token, refresh) }
            if (r.items.isNotEmpty() || data == null) { data = r; withContext(Dispatchers.IO) { GlobalOpportunities.saveLocal(ctx, r) } }
            if (r.message != null) vm.toast(r.message!!)
            else if (refresh) vm.toast("فرصت‌ها به‌روز شد")
        } catch (e: Exception) {
            error = (e as? GlobalOpportunities.OppException)?.message ?: "اتصال به سرور برقرار نشد؛ اینترنت را بررسی کن."
        } finally { loading = false; refreshing = false }
    }

    LaunchedEffect(Unit) {
        val local = withContext(Dispatchers.IO) { GlobalOpportunities.loadLocal(ctx) }
        if (local != null) data = local
        // Auto-check once a day: ask the server (which keeps a daily cache) when nothing is saved or it is older than 24 h.
        if (local == null || GlobalOpportunities.isStale(local.updatedAt, System.currentTimeMillis())) load(false)
    }

    val items = data?.items ?: emptyList()
    val shown = remember(items, filter) { GlobalOpportunities.filter(items, filter) }
    val busy = loading || refreshing

    ScreenList {
        item {
            GlassCard(Modifier.fillMaxWidth(), accent = P.amber) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadarSweep(items.take(12).map { it.score to when { it.score >= 75 -> P.emerald; it.score >= 60 -> P.cyan; it.score >= 45 -> P.amber; else -> P.coral } }, Modifier.size(110.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text("رادار فرصت‌های جهانی", style = MaterialTheme.typography.titleMedium, color = P.text)
                        Text("${Fa.num(items.size)} فرصت شغلی و همکاری تتو آرتیست", style = MaterialTheme.typography.bodyMedium, color = P.emerald)
                        Text(if ((data?.updatedAt ?: 0) > 0) "آخرین به‌روزرسانی: ${data?.updatedAtFa ?: ""}" else "هنوز به‌روز نشده", style = MaterialTheme.typography.labelSmall, color = P.textDim)
                        Text("هر روز خودکار به‌روز می‌شود.", style = MaterialTheme.typography.labelSmall, color = P.textFaint)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { scope.launch { load(true) } }, enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = P.amber),
                ) {
                    if (busy) { CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = P.text); Spacer(Modifier.width(8.dp)); Text(if (refreshing) "در حال جستجو و ترجمهٔ فرصت‌های جدید…" else "در حال دریافت فرصت‌ها…") }
                    else { Icon(Icons.Rounded.Refresh, null); Spacer(Modifier.width(8.dp)); Text("آپدیت فرصت‌ها", fontWeight = FontWeight.Bold, fontSize = 17.sp) }
                }
                if (refreshing) Text("جستجو در اینترنت و ترجمه با هوش مصنوعی ممکن است تا یکی دو دقیقه طول بکشد.", style = MaterialTheme.typography.labelSmall, color = P.textDim, modifier = Modifier.padding(top = 6.dp))
            }
        }
        error?.let { e -> item { GlassCard(Modifier.fillMaxWidth(), accent = P.coral) { Text(e, color = P.coral) } } }
        item {
            FilterRow(listOf("all" to "همه (برترین‌ها)", "pay" to "درآمد بالا", "perks" to "امکانات بیشتر", "country" to "مالیات کم / پرتقاضا"), filter, { filter = it }, P.amber)
        }
        if (shown.isEmpty() && !busy) item {
            EmptyState(Icons.Rounded.Public, "فرصتی برای نمایش نیست", if (filter == "pay") "در این فهرست آگهی‌ای که درآمد را نوشته باشد پیدا نشد." else "دکمهٔ «آپدیت فرصت‌ها» را بزن تا فرصت‌های جدید پیدا شوند.", P.amber)
        }
        items(shown, key = { it.id.ifBlank { it.sourceUrl } }) { o -> GlobalOppCard(o) { url -> if (!openOpportunityLink(ctx, url)) vm.toast("این لینک باز نشد") } }
    }
}

@Composable
private fun GlobalOppCard(o: GlobalOpp, open: (String) -> Unit) {
    val ctx = LocalContext.current
    var expanded by rememberSaveable(o.sourceUrl) { mutableStateOf(false) }
    val col = when { o.score >= 75 -> P.emerald; o.score >= 60 -> P.cyan; o.score >= 45 -> P.amber; else -> P.coral }
    GlassCard(Modifier.fillMaxWidth(), accent = col) {
        Row(verticalAlignment = Alignment.Top) {
            ScoreBadge(o.score, 56)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                SelectionContainer { Text(o.titleFa, style = MaterialTheme.typography.titleMedium, color = P.text, fontWeight = FontWeight.Bold) }
                if (o.studio.isNotBlank()) Text(o.studio, style = MaterialTheme.typography.bodyMedium, color = P.amber)
                val place = listOf(o.cityFa, o.countryFa).filter { it.isNotBlank() }.joinToString("، ")
                if (place.isNotBlank()) Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Rounded.Place, null, tint = P.textDim, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text(place, style = MaterialTheme.typography.bodySmall, color = P.textDim) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Payments, null, tint = if (o.payStated) P.emerald else P.textFaint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            SelectionContainer { Text("درآمد: " + o.payFa.ifBlank { "در آگهی ذکر نشده" }, color = if (o.payStated) P.emerald else P.textDim, style = MaterialTheme.typography.bodyMedium) }
        }
        if (o.perksFa.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { o.perksFa.forEach { Pill(it, P.cyan) } }
        }
        if (o.taxMarketFa.isNotBlank()) { Spacer(Modifier.height(6.dp)); Text("کشور: " + o.taxMarketFa, style = MaterialTheme.typography.bodySmall, color = P.textDim) }
        Spacer(Modifier.height(6.dp))
        SelectionContainer {
            Text(o.descriptionFa, style = MaterialTheme.typography.bodyMedium, color = P.text, maxLines = if (expanded) Int.MAX_VALUE else 4)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "بستن توضیحات" else "توضیحات کامل") }
            TextButton(onClick = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                runCatching { cm.setPrimaryClip(android.content.ClipData.newPlainText("RADAR", GlobalOpportunities.copyText(o))) }
            }) { Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("کپی", fontSize = 12.sp) }
        }
        if (o.reasonFa.isNotBlank()) Text("چرا این رتبه: " + o.reasonFa, style = MaterialTheme.typography.labelSmall, color = P.textFaint)
        Spacer(Modifier.height(6.dp))
        Text("راه‌های ارتباطی:", style = MaterialTheme.typography.labelMedium, color = P.textDim)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            o.contacts.forEach { c: OppContact ->
                OutlinedButton(onClick = { open(c.url) }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)) {
                    Icon(contactIcon(c.type), null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text(c.label.ifBlank { c.url }, fontSize = 13.sp)
                }
            }
        }
    }
}

private fun contactIcon(t: String) = when (t) {
    "email" -> Icons.Rounded.Email
    "phone" -> Icons.Rounded.Phone
    "instagram" -> Icons.Rounded.PhotoCamera
    "website" -> Icons.Rounded.Language
    "whatsapp", "telegram" -> Icons.Rounded.Chat
    else -> Icons.Rounded.OpenInBrowser
}
