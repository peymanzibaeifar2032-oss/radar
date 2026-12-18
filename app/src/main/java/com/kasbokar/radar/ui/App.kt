package com.kasbokar.radar.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.*
import androidx.navigation.navArgument
import com.kasbokar.radar.ui.screens.*
import kotlinx.coroutines.delay

data class Tab(val route: String, val label: String, val icon: ImageVector, val iconSel: ImageVector)

val TABS = listOf(
    Tab("home", "خانه", Icons.Rounded.SpaceDashboard, Icons.Rounded.SpaceDashboard),
    Tab("chat", "چت", Icons.Rounded.Forum, Icons.Rounded.Forum),
    Tab("projects", "پروژه‌ها", Icons.Rounded.RocketLaunch, Icons.Rounded.RocketLaunch),
    Tab("radar", "رادار فرصت‌ها", Icons.Rounded.Radar, Icons.Rounded.Radar),
    Tab("researchAll", "تحقیق", Icons.Rounded.TravelExplore, Icons.Rounded.TravelExplore),
    Tab("more", "بیشتر", Icons.Rounded.GridView, Icons.Rounded.GridView),
)

@Composable
fun RadarRoot(vm: RadarViewModel, locked: Boolean, onUnlock: () -> Unit) {
    if (locked) { LockScreen(vm, onUnlock); return }
    val nav = rememberNavController()
    val back by nav.currentBackStackEntryAsState()
    val route = back?.destination?.route ?: "home"
    val topLevel = TABS.any { it.route == route }
    var capture by remember { mutableStateOf(false) }
    var captureVoice by remember { mutableStateOf(false) }
    val pending by vm.pendingCapture.collectAsState()
    LaunchedEffect(pending) { pending?.let { captureVoice = it == "voice"; capture = true; vm.pendingCapture.value = null } }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(it) } }

    RadarBackground {
        Scaffold(
            containerColor = Color.Transparent,
            snackbarHost = { SnackbarHost(snack) { Snackbar(it, containerColor = P.surface2, contentColor = P.text, shape = RoundedCornerShape(14.dp)) } },
            bottomBar = { if (topLevel) BottomBar(route) { r -> nav.navigate(r) { popUpTo("home") { saveState = true }; launchSingleTop = true; restoreState = true } } },
            floatingActionButton = { if (topLevel && route != "chat") CaptureFab { capture = true } },
            contentWindowInsets = WindowInsets(0),
        ) { pad ->
            Box(Modifier.padding(pad)) { RadarNavHost(nav, vm) }
        }
        CelebrationOverlay(vm)
    }
    if (capture) QuickCaptureSheet(vm, onDismiss = { capture = false; captureVoice = false }, startVoice = captureVoice)
    UpdateDialog(vm)
}

/** Shown when the update check found a newer version (or after a manual check). Opens the download link in the browser. */
@Composable
fun UpdateDialog(vm: RadarViewModel) {
    val r by vm.update.collectAsState()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    when (val u = r) {
        is com.kasbokar.radar.update.UpdateResult.Available -> AlertDialog(
            onDismissRequest = { vm.update.value = null },
            title = { Text("نسخهٔ جدید RADAR آماده است", color = P.text) },
            text = {
                Column {
                    Text("نسخهٔ ${com.kasbokar.radar.core.Fa.digits(u.info.versionName)} (نسخهٔ فعلی: ${com.kasbokar.radar.core.Fa.digits(com.kasbokar.radar.BuildConfig.VERSION_NAME)})", color = P.text)
                    if (u.info.notes.isNotBlank()) Text(u.info.notes, color = P.textDim, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                    Text("با زدن «دانلود»، لینک در مرورگر باز می‌شود. بعد از دانلود، فایل را نصب کن؛ اطلاعاتت حفظ می‌شود.", color = P.textDim, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 6.dp))
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.update.value = null
                    // Open the download page (not the bare .apk) in Chrome: a bare .apk link makes Chrome download and close, which looked like a black screen.
                    val page = u.info.apkUrl.substringBeforeLast('/') + "/?v=" + u.info.versionCode
                    if (!openInChrome(ctx, page)) vm.toast("مرورگری پیدا نشد. این لینک را در کروم باز کن: " + page)
                }) { Text("دانلود") }
            },
            dismissButton = { TextButton(onClick = { vm.update.value = null }) { Text("بعداً") } },
            containerColor = P.surface,
        )
        is com.kasbokar.radar.update.UpdateResult.UpToDate -> AlertDialog(
            onDismissRequest = { vm.update.value = null }, title = { Text("به‌روز هستی", color = P.text) },
            text = { Text("نسخهٔ ${com.kasbokar.radar.core.Fa.digits(com.kasbokar.radar.BuildConfig.VERSION_NAME)} آخرین نسخه است.", color = P.textDim) },
            confirmButton = { TextButton(onClick = { vm.update.value = null }) { Text("باشه") } }, containerColor = P.surface,
        )
        is com.kasbokar.radar.update.UpdateResult.Failed -> AlertDialog(
            onDismissRequest = { vm.update.value = null }, title = { Text("بررسی نسخه ممکن نشد", color = P.text) },
            text = { Text(u.reason, color = P.textDim) },
            confirmButton = { TextButton(onClick = { vm.update.value = null }) { Text("باشه") } }, containerColor = P.surface,
        )
        null -> {}
    }
}

@Composable
private fun BottomBar(current: String, onSelect: (String) -> Unit) {
    val p = P
    Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, p.bg.copy(alpha = 0.96f), p.bg))).navigationBarsPadding()) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp))
                .background(p.surface.copy(alpha = if (p.dark) 0.92f else 0.98f)).border(1.dp, p.border, RoundedCornerShape(26.dp))
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            TABS.forEach { t ->
                val sel = current == t.route
                val scale by animateFloatAsState(if (sel) 1.08f else 1f, spring(dampingRatio = 0.5f), label = "tab")
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).clickable(remember { MutableInteractionSource() }, null) { onSelect(t.route) }.padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        Modifier.scale(scale).clip(RoundedCornerShape(14.dp))
                            .background(if (sel) Brush.linearGradient(listOf(p.violet.copy(alpha = 0.35f), p.cyan.copy(alpha = 0.25f))) else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                            .padding(horizontal = 14.dp, vertical = 4.dp),
                    ) { Icon(if (sel) t.iconSel else t.icon, t.label, tint = if (sel) (if (p.dark) Color.White else p.violet) else p.textFaint, modifier = Modifier.size(22.dp)) }
                    Text(t.label, style = MaterialTheme.typography.labelSmall, color = if (sel) p.text else p.textFaint, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun CaptureFab(onClick: () -> Unit) {
    val t = rememberInfiniteTransition(label = "fab")
    val glow by t.animateFloat(0.35f, 0.7f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "g")
    Box(
        Modifier.padding(bottom = 4.dp).size(62.dp).shadow(18.dp, CircleShape, ambientColor = P.violet.copy(alpha = glow), spotColor = P.violet.copy(alpha = glow))
            .clip(CircleShape).background(P.brand).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Rounded.Add, "ثبت سریع", tint = Color.White, modifier = Modifier.size(32.dp)) }
}

@Composable
private fun CelebrationOverlay(vm: RadarViewModel) {
    var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { vm.celebrate.collect { text = it; delay(1500); text = null } }
    AnimatedVisibility(text != null, enter = fadeIn() + scaleIn(initialScale = 0.6f, animationSpec = spring(dampingRatio = 0.55f)), exit = fadeOut() + scaleOut(targetScale = 1.1f)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val inf = rememberInfiniteTransition(label = "c")
            val ring by inf.animateFloat(0.8f, 1.4f, infiniteRepeatable(tween(900)), label = "r")
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clip(RoundedCornerShape(28.dp)).background(P.surface.copy(alpha = 0.96f)).border(1.dp, P.emerald.copy(alpha = 0.4f), RoundedCornerShape(28.dp)).padding(horizontal = 28.dp, vertical = 22.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Box(Modifier.size(64.dp).scale(ring).clip(CircleShape).background(P.emerald.copy(alpha = (1.4f - ring) * 0.5f)))
                    Box(Modifier.size(56.dp).clip(CircleShape).background(Brush.linearGradient(listOf(P.emerald, P.cyan))), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(text ?: "", style = MaterialTheme.typography.titleMedium, color = P.text)
            }
        }
    }
}

@Composable
fun RadarNavHost(nav: NavHostController, vm: RadarViewModel) {
    val enter = fadeIn(tween(220)) + slideInHorizontally(tween(260)) { -it / 12 }
    val exit = fadeOut(tween(160))
    NavHost(nav, startDestination = "home", enterTransition = { enter }, exitTransition = { exit }, popEnterTransition = { fadeIn(tween(200)) }, popExitTransition = { fadeOut(tween(160)) + slideOutHorizontally(tween(220)) { -it / 12 } }) {
        composable("home") { HomeScreen(vm, nav) }
        composable("chat") { ChatScreen(vm, nav) }
        composable("projects") { ProjectsScreen(vm, nav) }
        composable("radar") { RadarHubScreen(vm, nav) }
        composable("memory") { MemoryScreen(vm, nav) }
        composable("more") { MoreScreen(vm, nav) }
        composable("search") { SearchScreen(vm, nav) }
        composable("project/{id}", listOf(navArgument("id") { type = NavType.LongType })) { ProjectDetailScreen(vm, nav, it.arguments!!.getLong("id")) }
        composable("projectEdit/{id}", listOf(navArgument("id") { type = NavType.LongType })) { ProjectEditScreen(vm, nav, it.arguments!!.getLong("id")) }
        composable("tasks?filter={filter}", listOf(navArgument("filter") { type = NavType.StringType; defaultValue = "today" })) { TasksScreen(vm, nav, it.arguments?.getString("filter") ?: "today") }
        composable("taskEdit/{id}?projectId={pid}", listOf(navArgument("id") { type = NavType.LongType }, navArgument("pid") { type = NavType.LongType; defaultValue = 0L })) {
            TaskEditScreen(vm, nav, it.arguments!!.getLong("id"), it.arguments!!.getLong("pid"))
        }
        composable("opp/{id}", listOf(navArgument("id") { type = NavType.LongType })) { OpportunityDetailScreen(vm, nav, it.arguments!!.getLong("id")) }
        composable("oppEdit/{id}", listOf(navArgument("id") { type = NavType.LongType })) { OpportunityEditScreen(vm, nav, it.arguments!!.getLong("id")) }
        composable("weights") { WeightsScreen(vm, nav) }
        composable("memEdit/{id}?type={type}", listOf(navArgument("id") { type = NavType.LongType }, navArgument("type") { type = NavType.StringType; defaultValue = "NOTE" })) {
            MemoryEditScreen(vm, nav, it.arguments!!.getLong("id"), it.arguments?.getString("type") ?: "NOTE")
        }
        composable("finance") { FinanceScreen(vm, nav) }
        composable("finEdit/{id}?kind={kind}", listOf(navArgument("id") { type = NavType.LongType }, navArgument("kind") { type = NavType.StringType; defaultValue = "EXPENSE" })) {
            FinanceEditScreen(vm, nav, it.arguments!!.getLong("id"), it.arguments?.getString("kind") ?: "EXPENSE")
        }
        composable("goals") { GoalsScreen(vm, nav) }
        composable("goalEdit/{id}", listOf(navArgument("id") { type = NavType.LongType })) { GoalEditScreen(vm, nav, it.arguments!!.getLong("id")) }
        composable("decisions") { DecisionsScreen(vm, nav) }
        composable("decision/{id}", listOf(navArgument("id") { type = NavType.LongType })) { DecisionEditScreen(vm, nav, it.arguments!!.getLong("id")) }
        composable("reports") { ReportsScreen(vm, nav) }
        composable("settings") { SettingsScreen(vm, nav) }
        composable("backup") { BackupScreen(vm, nav) }
        composable("notifSettings") { NotificationSettingsScreen(vm, nav) }
        composable("security") { SecurityScreen(vm, nav) }
        composable("calendar") { CalendarScreen(vm, nav) }
        composable("updates") { UpdateSettingsScreen(vm, nav) }
        composable("research/project/{pid}", listOf(navArgument("pid") { type = NavType.LongType })) { ResearchListScreen(vm, nav, it.arguments!!.getLong("pid")) }
        composable("research/{id}", listOf(navArgument("id") { type = NavType.LongType })) { ResearchDetailScreen(vm, nav, it.arguments!!.getLong("id")) }
        composable("researchAll") { ResearchListScreen(vm, nav, 0L) }
        composable("researchSettings") { ResearchSettingsScreen(vm, nav) }
    }
}
