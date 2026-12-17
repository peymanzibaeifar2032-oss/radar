package com.kasbokar.radar.ui.screens

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.kasbokar.radar.research.*
import com.kasbokar.radar.ui.RadarViewModel
import kotlinx.coroutines.*
import kotlinx.serialization.json.*
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

private val Accent = Color(0xFF7C5CFF)
private val Pink = Color(0xFFE0457B)

/** Minimal markdown -> AnnotatedString (headings, bullets, numbered, **bold**, `code`). */
fun mdText(src: String): AnnotatedString = buildAnnotatedString {
    var code = false
    src.lines().forEachIndexed { i, raw ->
        if (raw.trim().startsWith("```")) { code = !code; return@forEachIndexed }
        if (i > 0) append("\n")
        if (code) { withStyle(SpanStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp)) { append(raw) }; return@forEachIndexed }
        var line = raw
        val h = Regex("^#{1,6}\\s+(.*)").find(line)
        val bullet = Regex("^\\s*[-*•]\\s+(.*)").find(line)
        if (h != null) { withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = 17.sp)) { append(h.groupValues[1].replace("**", "")) }; return@forEachIndexed }
        if (bullet != null) { append("•  "); line = bullet.groupValues[1] }
        var bold = false
        line.split("**").forEachIndexed { k, part ->
            if (k > 0) bold = !bold
            val segs = part.split("`")
            segs.forEachIndexed { q, seg ->
                val st = SpanStyle(fontWeight = if (bold) FontWeight.Bold else null, fontFamily = if (q % 2 == 1) FontFamily.Monospace else null, background = if (q % 2 == 1) Color(0x33000000) else Color.Unspecified)
                withStyle(st) { append(seg) }
            }
        }
    }
}

private class Recorder(private val ctx: Context) {
    private var mr: MediaRecorder? = null
    val file = File(ctx.cacheDir, "voice.m4a")
    fun start() {
        file.delete()
        mr = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()).apply {
            setAudioSource(MediaRecorder.AudioSource.MIC); setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setAudioEncoder(MediaRecorder.AudioEncoder.AAC); setAudioSamplingRate(16000); setAudioEncodingBitRate(48000)
            setOutputFile(file.absolutePath); prepare(); start()
        }
    }
    fun level(): Int = runCatching { mr?.maxAmplitude ?: 0 }.getOrDefault(0)
    fun stop(): File? { val ok = runCatching { mr?.stop() }.isSuccess; runCatching { mr?.release() }; mr = null; return if (ok && file.length() > 1500) file else null }
    val active get() = mr != null
}

private fun loadBmp(path: String) = runCatching { BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = if (File(path).length() > 800_000) 2 else 1 })?.asImageBitmap() }.getOrNull()

private fun saveToGallery(ctx: Context, path: String): Boolean = runCatching {
    if (Build.VERSION.SDK_INT < 29) return false
    val png = path.endsWith(".png")
    val v = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "radar-tattoo-${System.currentTimeMillis()}" + if (png) ".png" else ".jpg")
        put(MediaStore.Images.Media.MIME_TYPE, if (png) "image/png" else "image/jpeg")
        put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/RADAR")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return false
    ctx.contentResolver.openOutputStream(uri)?.use { o -> File(path).inputStream().use { it.copyTo(o) } }
    true
}.getOrDefault(false)

val STENCIL_RE = Regex("اسکیچ|اسکچ|استنسیل|استنسل|خط[\\s‌]?کشی|لاین[\\s‌]?آرت|طرح خطی|تریس|stencil|sketch|outline|line[\\s-]?art|trace", RegexOption.IGNORE_CASE)
val GEN_RE = Regex("(بساز|بکش|طراحی کن|طراحی بکن|draw|generate).{0,30}(طرح|تاتو|تصویر|عکس|لوگو|نقاشی)|(طرح|تاتو|تصویر|لوگو|نقاشی).{0,30}(بساز|بکش|طراحی کن|draw|generate)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
/** Prompt inside a fake tool call a model may print instead of an image ({"action":"dalle.text2im","action_input":"{\"prompt\":...}"}). */
fun toolPrompt(t: String): String? {
    if (!Regex("action_input|text2im|dall-?e|\"action\"\\s*:", RegexOption.IGNORE_CASE).containsMatchIn(t)) return null
    val m = Regex("prompt\\\\*\"\\s*:\\s*\\\\*\"([\\s\\S]*?)\\\\*\"\\s*[,}\\n]", RegexOption.IGNORE_CASE).find(t) ?: return null
    return m.groupValues[1].replace(Regex("\\\\+n"), " ").replace(Regex("\\\\+"), "").replace(Regex("\\s+"), " ").trim().take(1500).ifBlank { null }
}
const val NET_ERR = "⚠️ اینترنت قطع شد؛ دوباره امتحان کن"
const val NET_RETRY = "\u0000net"
const val STENCIL_SLOW = "ساخت استنسیل طول کشید؛ دوباره امتحان کن."
const val STOPPED = "⚠️ ساخت متوقف شد؛ دوباره امتحان کن."
/** Older versions could leave a "در حال ساخت…" bubble forever; turn it into an error with a retry button. */
fun repairStuck(ts: List<ChatThread>): List<ChatThread> = ts.map { th -> th.copy(msgs = th.msgs.map { m -> if (m.role == "assistant" && m.genImage == null && !m.err && m.content.startsWith("در حال ساخت")) m.copy(content = STOPPED, err = true) else m }) }
fun isNetErr(m: String?): Boolean = m != null && (m == NET_ERR || m.contains("server") && m.contains("تأخیر") || Regex("Unable to resolve|connection abort|failed to connect|timeout|timed out|ECONN|network|unreachable|reset by peer|Software caused|connection closed|stream was reset", RegexOption.IGNORE_CASE).containsMatchIn(m) || m.contains("سرور دیر جواب داد"))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: RadarViewModel, nav: NavHostController) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val s by vm.settings.collectAsStateWithLifecycle()
    val paired by vm.researchPaired.collectAsStateWithLifecycle()
    var threads by remember { mutableStateOf(repairStuck(ChatStore.load(ctx))) }
    var cur by remember { mutableStateOf(threads.firstOrNull() ?: ChatThread(System.currentTimeMillis(), "گفتگوی جدید", emptyList())) }
    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var imgMode by remember { mutableStateOf(false) }
    var stencilMode by remember { mutableStateOf(false) }
    var webMode by remember { mutableStateOf(false) }
    var pendingImgs by remember { mutableStateOf(listOf<String>()) }
    var pendingFiles by remember { mutableStateOf(listOf<ChatFile>()) }
    var showThreads by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf(false) }
    var voiceOn by remember { mutableStateOf(false) }
    var voiceImg by remember { mutableStateOf<String?>(null) }
    var voiceState by remember { mutableStateOf("") }
    var voiceLevel by remember { mutableFloatStateOf(0f) }
    // 1.7.8: mic mute toggle. muted = no new listening; finishNow = stop the current recording and send what was said.
    var micMuted by remember { mutableStateOf(false) }
    var finishNow by remember { mutableStateOf(false) }
    var lastManual by remember { mutableStateOf(false) }
    val recorder = remember { Recorder(ctx) }
    val list = rememberLazyListState()
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var ttsFa by remember { mutableStateOf(false) }
    var job by remember { mutableStateOf<Job?>(null) }
    var player by remember { mutableStateOf<MediaPlayer?>(null) }

    DisposableEffect(Unit) {
        var t: TextToSpeech? = null
        t = TextToSpeech(ctx) { st -> if (st == TextToSpeech.SUCCESS) { val r = t?.setLanguage(Locale("fa", "IR")) ?: -2; ttsFa = r >= 0 } }
        tts = t
        onDispose { runCatching { t?.shutdown() }; runCatching { recorder.stop() }; runCatching { player?.release() } }
    }
    fun persist(t: ChatThread) { cur = t; threads = listOf(t) + threads.filter { it.id != t.id }; ChatStore.save(ctx, threads) }
    fun client(): ChatClient? = vm.researchTokens.get()?.let { ChatClient(s.researchServer, it) }
    LaunchedEffect(cur.msgs.size) { if (cur.msgs.isNotEmpty()) list.animateScrollToItem(cur.msgs.size - 1) }

    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(4)) { uris ->
        scope.launch(Dispatchers.IO) { val p = uris.mapNotNull { ChatStore.importImage(ctx, it) }; withContext(Dispatchers.Main) { pendingImgs = (pendingImgs + p).take(4) } }
    }
    val camFile = remember { File(ctx.cacheDir, "share/cam.jpg").apply { parentFile?.mkdirs() } }
    val camUri = remember { FileProvider.getUriForFile(ctx, ctx.packageName + ".files", camFile) }
    val takePhoto = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) scope.launch(Dispatchers.IO) { ChatStore.importImage(ctx, Uri.fromFile(camFile))?.let { p -> withContext(Dispatchers.Main) { pendingImgs = (pendingImgs + p).take(4) } } }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch(Dispatchers.IO) {
            val type = ctx.contentResolver.getType(uri) ?: ""
            if (type.startsWith("image/")) ChatStore.importImage(ctx, uri)?.let { p -> withContext(Dispatchers.Main) { pendingImgs = (pendingImgs + p).take(4) } }
            else { val f = ChatStore.importFile(ctx, uri); withContext(Dispatchers.Main) { if (f != null) pendingFiles = (pendingFiles + f).take(3) else vm.toast("فایل خوانده نشد (حداکثر ۶ مگابایت).") } }
        }
    }

    fun historyJson(t: ChatThread, files: List<ChatFile>): JsonArray {
        val msgs = t.msgs.filter { !it.err && (it.content.isNotBlank() || it.images.isNotEmpty()) }.takeLast(20)
        return buildJsonArray {
            msgs.forEachIndexed { i, m ->
                addJsonObject {
                    put("role", m.role); put("content", m.content)
                    if (m.role == "user" && i >= msgs.size - 4 && m.images.isNotEmpty()) putJsonArray("images") { m.images.mapNotNull { ChatStore.dataUrl(it) }.forEach { add(it) } }
                    if (m.role == "user" && i == msgs.size - 1 && files.isNotEmpty()) putJsonArray("files") { files.forEach { f -> addJsonObject { put("name", f.name); put("mime", f.mime); put("data", f.b64) } } }
                }
            }
        }
    }

    /** Sends one turn; returns the answer text (null on error). */
    fun markNetFail() {
        val msgs = cur.msgs.toMutableList()
        val i = msgs.indexOfLast { it.role == "assistant" }
        if (i >= 0) { msgs[i] = msgs[i].copy(content = "⚠️ اینترنت قطع شد؛ دوباره امتحان کن", err = true, provider = "netfail"); persist(cur.copy(msgs = msgs)) }
    }

    suspend fun sendOnce(text: String, imgs: List<String>, files: List<ChatFile>, voice: Boolean, onSentence: ((String) -> Unit)?): String? {
        val c = client() ?: return null
        busy = true; input = ""; pendingImgs = emptyList(); pendingFiles = emptyList()
        val title = if (cur.msgs.isEmpty()) (text.ifBlank { "عکس" }).take(32) else cur.title
        var t = cur.copy(title = title, msgs = cur.msgs + ChatMsg("user", text, imgs, files.map { it.name }, fileData = files))
        val idx = t.msgs.size
        val sIntent = !voice && !imgMode && STENCIL_RE.containsMatchIn(text)
        val srcImg = if (!voice && (stencilMode || sIntent)) (imgs.firstOrNull() ?: cur.msgs.asReversed().firstNotNullOfOrNull { it.images.firstOrNull() ?: it.genImage }) else null
        val doStencil = srcImg != null
        val noImgForStencil = !voice && stencilMode && srcImg == null
        val doGen = !voice && !doStencil && !noImgForStencil && (imgMode || (imgs.isEmpty() && GEN_RE.containsMatchIn(text)))
        t = t.copy(msgs = t.msgs + ChatMsg("assistant", if (doStencil) "در حال ساخت استنسیل… ✏️" else if (doGen) "در حال ساخت طرح… 🎨" else "")); cur = t
        var answer: ChatMsg
        try {
            if (doStencil) {
                val gp = withContext(Dispatchers.IO) { ChatStore.grayPayload(srcImg!!) } ?: throw ChatException("عکس خوانده نشد؛ دوباره پیوستش کن.", 0)
                val r = c.postHard("stencil", buildJsonObject { put("w", gp.first); put("h", gp.second); put("gray", gp.third) }, 80_000, STENCIL_SLOW)
                val path = r["image"]?.jsonPrimitive?.contentOrNull?.let { withContext(Dispatchers.IO) { ChatStore.saveDataUrl(ctx, it, "st") } }
                val ai = r["provider"]?.jsonPrimitive?.contentOrNull == "ai-stencil"
                answer = if (path != null) ChatMsg("assistant", "استنسیل آماده است ✨\nخطوط تمیز، همه‌ی سایه‌ها نقطه‌چین (هرچه تیره‌تر، نقطه‌ها پرتراکم‌تر) و فقط تیره‌ترین جاها سیاه. می‌توانی ذخیره‌اش کنی و روی کاغذ استنسیل چاپ کنی.", genImage = path, provider = if (ai) "استنسیل نقطه‌ای (هوش مصنوعی)" else "استنسیل (بدون هوش مصنوعی)")
                         else ChatMsg("assistant", "⚠️ استنسیل ساخته نشد.", err = true)
            } else if (noImgForStencil) {
                answer = ChatMsg("assistant", "📎 اول عکس را پیوست کن (گالری یا دوربین)، بعد دوباره بفرست تا استنسیلش را بسازم.")
            } else if (doGen) {
                val body = buildJsonObject { put("prompt", text); put("mode", "tattoo"); if (imgs.isNotEmpty()) putJsonArray("images") { imgs.mapNotNull { ChatStore.dataUrl(it) }.forEach { add(it) } } }
                val r = c.postHard("image", body, 130_000, "ساخت طرح طول کشید؛ دوباره امتحان کن.")
                val path = r["image"]?.jsonPrimitive?.contentOrNull?.let { withContext(Dispatchers.IO) { ChatStore.saveDataUrl(ctx, it, "g") } }
                answer = if (path != null) ChatMsg("assistant", if (imgs.isNotEmpty()) "طرح اصلاح‌شده آماده است ✨" else "طرح آماده است ✨", genImage = path, provider = r["provider"]?.jsonPrimitive?.contentOrNull)
                         else ChatMsg("assistant", "⚠️ تصویر ساخته نشد.", err = true)
            } else {
                val body = buildJsonObject { put("messages", historyJson(t.copy(msgs = t.msgs.dropLast(1)), files)); put("voice", voice); if (webMode) put("web", true); putJsonArray("caps") { add("gen") } }
                var m = ChatMsg("assistant", ""); var gen: Triple<String, String, String?>? = null; var lastUi = 0L; var spoken = 0; var streamErr: Exception? = null
                fun emitSentences(final: Boolean) {
                    val cb = onSentence ?: return
                    while (spoken < m.content.length) {
                        val rest = m.content.substring(spoken); var from = 0; var cut = -1
                        while (true) { val k = rest.indexOfAny(charArrayOf('.', '!', '?', '؟', '\n'), from); if (k < 0) break; if (rest.substring(0, k + 1).trim().length >= 12) { cut = k + 1; break }; from = k + 1 }
                        if (cut < 0) { if (final && rest.isNotBlank()) { cb(rest); spoken = m.content.length }; break }
                        cb(rest.substring(0, cut)); spoken += cut
                    }
                }
                fun metaOf(ev: JsonObject, src: String) = ev[src]?.jsonArray?.mapNotNull { x -> val o = x.jsonObject; val u = o["url"]?.jsonPrimitive?.contentOrNull; if (u != null && (u.startsWith("https://") || u.startsWith("http://"))) ChatSource(u, o["title"]?.jsonPrimitive?.contentOrNull ?: u) else null } ?: emptyList()
                try {
                    withTimeout(90_000) {
                        c.stream(body).collect { ev ->
                            ev["p"]?.jsonPrimitive?.contentOrNull?.let { p -> m = m.copy(provider = p, sources = metaOf(ev, "s")) }
                            ev["gen"]?.jsonPrimitive?.contentOrNull?.let { g -> gen = Triple(g, ev["mode"]?.jsonPrimitive?.contentOrNull ?: "free", ev["say"]?.jsonPrimitive?.contentOrNull) }
                            ev["d"]?.jsonPrimitive?.contentOrNull?.let { d -> m = m.copy(content = m.content + d); emitSentences(false) }
                            if (ev["e"] != null) m = m.copy(content = m.content + "\n\n(پاسخ نیمه‌کاره ماند)")
                            val now = System.currentTimeMillis()
                            if (now - lastUi > 60) { lastUi = now; cur = cur.copy(msgs = cur.msgs.take(idx) + m) }
                        }
                    }
                } catch (e: TimeoutCancellationException) { streamErr = e } catch (e: CancellationException) { throw e } catch (e: Exception) { streamErr = e }
                val hard = streamErr.let { it is ChatException && it.code in listOf(401, 413, 429) }
                if (m.content.isBlank() && gen == null && !hard) {
                    try {
                        val r = withTimeout(60_000) { c.post("chat", JsonObject(body.toMutableMap().apply { put("stream", JsonPrimitive(false)) })) }
                        val txt = r["text"]?.jsonPrimitive?.contentOrNull
                        r["gen"]?.jsonPrimitive?.contentOrNull?.let { g -> gen = Triple(g, r["mode"]?.jsonPrimitive?.contentOrNull ?: "free", r["say"]?.jsonPrimitive?.contentOrNull) }
                        if (!txt.isNullOrBlank()) m = m.copy(content = txt, provider = r["provider"]?.jsonPrimitive?.contentOrNull, sources = metaOf(r, "s"))
                    } catch (e: TimeoutCancellationException) { streamErr = streamErr ?: e } catch (e: CancellationException) { throw e } catch (e: Exception) { streamErr = streamErr ?: e }
                }
                if (gen == null) toolPrompt(m.content)?.let { gen = Triple(it, "free", null) }
                val g = gen
                if (g != null) {
                    cur = cur.copy(msgs = cur.msgs.take(idx) + ChatMsg("assistant", "در حال ساخت تصویر… 🎨"))
                    onSentence?.invoke(g.third ?: "تصویر را دارم می‌سازم.")
                    val r = c.postHard("image", buildJsonObject { put("prompt", g.first); put("mode", if (g.second == "tattoo") "tattoo" else "free") }, 130_000, "ساخت تصویر طول کشید؛ دوباره امتحان کن.")
                    val path = r["image"]?.jsonPrimitive?.contentOrNull?.let { withContext(Dispatchers.IO) { ChatStore.saveDataUrl(ctx, it, "g") } }
                    if (path == null) throw ChatException("تصویر ساخته نشد؛ دوباره امتحان کن.", 0)
                    onSentence?.invoke("تصویر آماده شد؛ روی صفحه ببینش.")
                    m = ChatMsg("assistant", "تصویر آماده است ✨", genImage = path, provider = r["provider"]?.jsonPrimitive?.contentOrNull)
                    spoken = m.content.length
                }
                if (m.content.isBlank()) { val se = streamErr; throw if (se is ChatException) se else ChatException("سرور دیر جواب داد؛ دوباره امتحان کن.", 0) }
                emitSentences(true)
                answer = m
            }
        } catch (e: CancellationException) {
            // screen closed mid-request: never leave a stuck "در حال ساخت…" bubble behind
            if (doStencil || doGen) runCatching { persist(t.copy(msgs = t.msgs.take(idx) + ChatMsg("assistant", STOPPED, err = true))) }
            busy = false
            throw e
        } catch (e: Exception) {
            answer = ChatMsg("assistant", if (isNetErr(e.message) || e is java.io.IOException) NET_ERR else "⚠️ " + (e.message ?: "خطا در ارتباط"), err = true)
            if (e is ChatException && e.code == 401 && e.message?.contains("تأیید") != true) { /* token stays; user can re-login from research */ }
        }
        busy = false
        if (answer.err && isNetErr(answer.content)) {
            // keep the failed turn visible; caller decides retry or final message
            return NET_RETRY
        }
        persist(cur.copy(msgs = cur.msgs.take(idx) + answer))
        return if (answer.err) null else answer.content
    }

    suspend fun send(textIn: String, voice: Boolean = false, onSentence: ((String) -> Unit)? = null): String? {
        val c = client() ?: run { vm.toast("اول با گوگل وارد شو."); return null }
        val text = textIn.trim(); val imgs = pendingImgs; val files = pendingFiles
        if (text.isEmpty() && imgs.isEmpty() && files.isEmpty()) return null
        var out: String? = null
        for (attempt in 0..2) {
            val r = sendOnce(text, imgs, files, voice, onSentence)
            if (r !== NET_RETRY) { out = r; break }
            if (attempt < 2) { cur = cur.copy(msgs = cur.msgs.dropLast(2)); delay(1200L * (attempt + 1)) }
        }
        if (out === NET_RETRY) { markNetFail(); out = null }
        return out
    }

    /** Marks the last failed answer as a network failure (friendly text + retry button). */

    suspend fun transcribe(f: File): String {
        val c = client() ?: return ""
        val b64 = android.util.Base64.encodeToString(f.readBytes(), android.util.Base64.NO_WRAP)
        return c.post("stt", buildJsonObject { put("audio", "data:audio/mp4;base64,$b64"); put("lang", "fa") })["text"]?.jsonPrimitive?.contentOrNull ?: ""
    }
    suspend fun speak(text: String) {
        val plain = stripForSpeech(text); if (plain.isBlank()) return
        val path = if (ttsFa) null else runCatching { client()?.post("tts", buildJsonObject { put("text", plain) })?.get("audio")?.jsonPrimitive?.contentOrNull?.let { withContext(Dispatchers.IO) { ChatStore.saveDataUrl(ctx, it, "tts") } } }.getOrNull()
        if (path != null) {
            suspendCancellableCoroutine { cont ->
                val mp = MediaPlayer()
                runCatching { mp.setDataSource(path); mp.setOnCompletionListener { it.release(); File(path).delete(); if (cont.isActive) cont.resume(Unit) }; mp.setOnErrorListener { _, _, _ -> if (cont.isActive) cont.resume(Unit); true }; mp.prepare(); mp.start(); player = mp }
                    .onFailure { if (cont.isActive) cont.resume(Unit) }
                cont.invokeOnCancellation { runCatching { mp.stop(); mp.release() } }
            }
            return
        }
        val t = tts ?: return
        suspendCancellableCoroutine { cont ->
            t.setOnUtteranceProgressListener(object : android.speech.tts.UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { if (cont.isActive) cont.resume(Unit) }
                @Deprecated("old") override fun onError(id: String?) { if (cont.isActive) cont.resume(Unit) }
            })
            if (t.speak(plain, TextToSpeech.QUEUE_FLUSH, null, "r") != TextToSpeech.SUCCESS && cont.isActive) cont.resume(Unit)
            cont.invokeOnCancellation { t.stop() }
        }
    }
    suspend fun listenOnce(): File? {
        recorder.start(); val t0 = System.currentTimeMillis(); var last = 0L; var spoke = false
        while (voiceOn && !finishNow) {
            delay(100); val lv = recorder.level(); voiceLevel = (lv / 12000f).coerceIn(0f, 1f)
            val now = System.currentTimeMillis()
            if (lv > 2500) { spoke = true; last = now }
            if ((spoke && now - last > 1400) || now - t0 > 25_000 || (!spoke && now - t0 > 9000)) break
        }
        voiceLevel = 0f
        val manual = finishNow; finishNow = false
        val f = recorder.stop()
        // stopped by the mute button: keep what was said even if the silence detector hadn't marked speech yet
        lastManual = manual
        // 1.7.9: stopped by «قطع میکروفن» → always keep what was recorded up to the tap (never drop the question)
        return if (spoke || (manual && f != null)) f else null
    }
    fun startVoice() {
        voiceOn = true; micMuted = false; finishNow = false
        job = scope.launch {
            while (voiceOn && isActive) {
                if (micMuted) {
                    voiceState = "میکروفن قطع است 🔇\nبرای صحبت دوباره «وصل میکروفن» را بزنید"
                    while (voiceOn && micMuted && isActive) delay(100)
                    if (!voiceOn) break
                }
                voiceState = "گوش می‌دم… 🎧"
                lastManual = false
                val f = runCatching { listenOnce() }.getOrNull()
                val mt = { if (micMuted) " (میکروفن قطع است)" else "" }
                if (f == null) { if (lastManual && voiceOn) { voiceState = "صدایی ضبط نشد؛ دوباره «وصل میکروفن» را بزن و بپرس."; delay(2500) }; continue }
                voiceState = "دارم می‌فهمم…" + mt()
                // one retry: a single network hiccup must not lose the question
                val heard = runCatching { transcribe(f) }.recoverCatching { delay(700); transcribe(f) }.getOrDefault("")
                if (!voiceOn) break
                if (heard.isBlank()) { if (lastManual) { voiceState = "صدایت به متن تبدیل نشد؛ دوباره امتحان کن."; delay(2500) }; continue }
                voiceState = "تو: $heard\n\nدارم فکر می‌کنم… 💭" + mt(); voiceImg = null
                val q = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.UNLIMITED)
                val speaker = launch { for (sn in q) { runCatching { speak(sn) } } }
                val ans = send(heard, voice = true) { sn -> q.trySend(sn); voiceState = sn.take(300) }
                q.close()
                voiceImg = cur.msgs.lastOrNull()?.genImage
                if (ans == null) { speaker.cancel(); voiceState = cur.msgs.lastOrNull()?.content?.take(200) ?: "⚠️ خطا"; delay(2500); continue }
                speaker.join()
            }
        }
    }
    fun toggleMic() {
        if (!micMuted) { micMuted = true; if (recorder.active) finishNow = true }
        else { micMuted = false; finishNow = false }
    }
    fun stopVoice() { voiceOn = false; micMuted = false; finishNow = false; job?.cancel(); runCatching { recorder.stop() }; runCatching { player?.release() }; tts?.stop() }

    val micPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (!ok) vm.toast("برای صحبت، اجازه میکروفون لازم است.") }
    fun hasMic() = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("💬 چت با هوش مصنوعی", fontWeight = FontWeight.Bold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                IconButton(onClick = { showThreads = true }) { Icon(Icons.Rounded.History, "گفتگوها") }
                IconButton(onClick = { cur = ChatThread(System.currentTimeMillis(), "گفتگوی جدید", emptyList()) }) { Icon(Icons.Rounded.AddComment, "گفتگوی جدید") }
            }
            if (!paired) {
                Card(Modifier.fillMaxWidth().padding(12.dp)) {
                    Column(Modifier.padding(16.dp)) {
                        Text("برای چت با هوش مصنوعی یک بار با حساب گوگل وارد شو (همان ورود بخش تحقیق).", lineHeight = 26.sp)
                        Button(onClick = { openGoogleLogin(ctx, vm, s.researchServer) }, Modifier.padding(top = 10.dp).fillMaxWidth()) { Text("ورود با گوگل") }
                    }
                }
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (cur.msgs.isEmpty()) item {
                    Column(Modifier.fillMaxWidth().padding(top = 30.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("سلام 👋 من رادارم", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Text("هر سؤالی داری بپرس، عکس یا اسکیچ تاتو بفرست، فایل بده،\nبا «🎨 طرح تاتو» طرح بساز و اصلاح کن،\nیا با «🎙️ مکالمه صوتی» حرف بزن.", lineHeight = 26.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                itemsIndexed(cur.msgs) { i, m ->
                    val prev = cur.msgs.getOrNull(i - 1)
                    Bubble(m, ctx, vm, onRetry = if (m.err && prev?.role == "user" && !busy) ({ scope.launch { val keep = cur; persist(cur.copy(msgs = cur.msgs.filterIndexed { k, _ -> k != i && k != i - 1 })); pendingImgs = prev.images; pendingFiles = prev.fileData; input = prev.content; send(prev.content) } }) else null)
                }
            }
            if (pendingImgs.isNotEmpty() || pendingFiles.isNotEmpty()) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    pendingImgs.forEach { p ->
                        Box(Modifier.size(76.dp)) {
                            loadBmp(p)?.let { Image(it, null, Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) }
                            Box(Modifier.align(Alignment.TopEnd).padding(2.dp).size(24.dp).clip(CircleShape).background(Color(0xCC000000)).clickable { pendingImgs = pendingImgs - p }, contentAlignment = Alignment.Center) { Text("✕", color = Color.White, fontSize = 12.sp) }
                        }
                    }
                    pendingFiles.forEach { f -> AssistChip(onClick = { pendingFiles = pendingFiles - f }, label = { Text("📄 " + f.name.take(18) + " ✕") }) }
                }
            }
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(selected = stencilMode, onClick = { stencilMode = !stencilMode }, label = { Text("✏️ استنسیل / اسکیچ") })
                FilterChip(selected = imgMode, onClick = { imgMode = !imgMode }, label = { Text("🎨 طرح تاتو بساز / اصلاح کن") })
                FilterChip(selected = webMode, onClick = { webMode = !webMode }, label = { Text("🌐 جست‌وجوی وب") })
                AssistChip(onClick = { if (!hasMic()) micPerm.launch(Manifest.permission.RECORD_AUDIO) else if (paired) startVoice() }, label = { Text("🎙️ مکالمه صوتی") })
                AssistChip(onClick = { runCatching { takePhoto.launch(camUri) }.onFailure { vm.toast("دوربین در دسترس نیست.") } }, label = { Text("📷 دوربین") })
                AssistChip(onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, label = { Text("🖼️ گالری") })
                AssistChip(onClick = { pickFile.launch(arrayOf("*/*")) }, label = { Text("📎 فایل") })
            }
            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.Bottom) {
                var menu by remember { mutableStateOf(false) }
                Box {
                    FilledIconButton(onClick = { menu = true }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Accent, contentColor = Color.White)) { Icon(Icons.Rounded.AttachFile, "پیوست عکس یا فایل", tint = Color.White) }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem(text = { Text("عکس از گالری") }, onClick = { menu = false; pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                        DropdownMenuItem(text = { Text("عکس با دوربین") }, onClick = { menu = false; runCatching { takePhoto.launch(camUri) } })
                        DropdownMenuItem(text = { Text("فایل (PDF، متن، Word…)") }, onClick = { menu = false; pickFile.launch(arrayOf("*/*")) })
                    }
                }
                OutlinedTextField(input, { input = it }, Modifier.weight(1f), placeholder = { Text(if (stencilMode) "عکس را پیوست کن و بنویس چه استنسیلی می‌خواهی…" else if (imgMode) "طرح رو توصیف کن (برای اصلاح، اسکیچ رو پیوست کن)…" else if (pendingImgs.isNotEmpty() || pendingFiles.isNotEmpty()) "توضیح یا سؤالت درباره‌ی پیوست‌ها…" else "هر چی می‌خوای بپرس…") }, maxLines = 5, shape = RoundedCornerShape(22.dp))
                IconButton(onClick = {
                    if (!hasMic()) { micPerm.launch(Manifest.permission.RECORD_AUDIO); return@IconButton }
                    if (!recording) { runCatching { recorder.start(); recording = true }.onFailure { vm.toast("میکروفون در دسترس نیست.") } }
                    else { recording = false; val f = recorder.stop(); if (f != null) scope.launch { val t = runCatching { transcribe(f) }.getOrElse { vm.toast(it.message ?: "تبدیل صدا ناموفق بود"); "" }; if (t.isNotBlank()) input = (input + " " + t).trim() } }
                }) { Icon(if (recording) Icons.Rounded.Stop else Icons.Rounded.Mic, "صدا", tint = if (recording) Pink else Color.White) }
                FilledIconButton(onClick = { scope.launch { send(input) } }, enabled = !busy && paired) {
                    if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) else Icon(Icons.Rounded.Send, "ارسال", tint = Color.White)
                }
            }
        }
        if (voiceOn) {
            val pulse = rememberInfiniteTransition(label = "p").animateFloat(0.95f, 1.08f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "s")
            Column(Modifier.fillMaxSize().background(Color(0xF20B1026)).clickable(enabled = false) {}, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Box(Modifier.size(160.dp).scale(pulse.value + voiceLevel * 0.35f).clip(CircleShape).background(Brush.radialGradient(listOf(Color(0xFF9B84FF), Accent))))
                Text(voiceState, color = Color.White, fontSize = 17.sp, lineHeight = 28.sp, maxLines = 8, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(24.dp))
                voiceImg?.let { p -> loadBmp(p)?.let { Image(it, null, Modifier.padding(bottom = 16.dp).fillMaxWidth(0.8f).heightIn(max = 260.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit) } }
                if (micMuted) Text("🔇 میکروفن قطع است", color = Color(0xFFFF8FB1), fontSize = 15.sp, modifier = Modifier.padding(bottom = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { toggleMic() }, colors = ButtonDefaults.buttonColors(containerColor = if (micMuted) Color(0xFF3A3F6B) else Color(0xFF2E9E6B))) {
                        Icon(if (micMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic, null, tint = Color.White)
                        Spacer(Modifier.width(6.dp))
                        Text(if (micMuted) "وصل میکروفن" else "قطع میکروفن")
                    }
                    Button(onClick = { stopVoice() }, colors = ButtonDefaults.buttonColors(containerColor = Pink)) { Text("پایان مکالمه") }
                }
                if (!ttsFa) Text("(صدای جواب از سرور پخش می‌شود)", color = Color(0xFF9A9CC8), fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
            }
        }
    }
    if (showThreads) {
        ModalBottomSheet(onDismissRequest = { showThreads = false }) {
            Text("گفتگوهای قبلی", fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp))
            if (threads.isEmpty()) Text("هنوز گفتگویی نیست.", Modifier.padding(16.dp))
            LazyColumn(Modifier.heightIn(max = 480.dp)) {
                itemsIndexed(threads) { _, t ->
                    Row(Modifier.fillMaxWidth().clickable { cur = t; showThreads = false }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(t.title, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { threads = threads.filter { it.id != t.id }; ChatStore.save(ctx, threads); if (cur.id == t.id) cur = ChatThread(System.currentTimeMillis(), "گفتگوی جدید", emptyList()) }) { Icon(Icons.Rounded.DeleteOutline, "حذف") }
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun Bubble(m: ChatMsg, ctx: Context, vm: RadarViewModel, onRetry: (() -> Unit)? = null) {
    val user = m.role == "user"
    val uri = LocalUriHandler.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (user) Arrangement.Start else Arrangement.End) {
        Surface(
            color = if (user) Accent else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (user) Color.White else MaterialTheme.colorScheme.onSurface,
            shape = RoundedCornerShape(18.dp), modifier = Modifier.widthIn(max = 320.dp)
        ) {
            Column(Modifier.padding(horizontal = 13.dp, vertical = 9.dp)) {
                // 1.7.8: message text is selectable (long-press) and can be copied whole with «کپی»
                if (m.content.isNotEmpty() || !user) SelectionContainer { Text(if (user) AnnotatedString(m.content) else mdText(m.content.ifEmpty { "…" }), lineHeight = 25.sp) }
                m.images.forEach { p -> loadBmp(p)?.let { Image(it, null, Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.FillWidth) } }
                m.fileNames.forEach { Text("📄 $it", fontSize = 12.sp) }
                m.genImage?.let { p ->
                    loadBmp(p)?.let { Image(it, null, Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.FillWidth) }
                    TextButton(onClick = { vm.toast(if (saveToGallery(ctx, p)) "در گالری (Pictures/RADAR) ذخیره شد ✅" else "ذخیره در گالری روی این گوشی ممکن نشد.") }) { Text("⬇️ ذخیره در گالری") }
                }
                m.sources.forEachIndexed { i, src -> Text("[${i + 1}] " + src.title, fontSize = 12.sp, color = Color(0xFFA99BFF), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.clickable { runCatching { uri.openUri(src.url) } }.padding(top = 3.dp)) }
                if (onRetry != null) TextButton(onClick = onRetry) { Text("🔄 دوباره امتحان کن") }
                if (m.content.isNotBlank() && m.content != "…") TextButton(onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    runCatching { cm.setPrimaryClip(android.content.ClipData.newPlainText("RADAR", m.content)) }
                        .onSuccess { vm.toast("کپی شد ✅") }.onFailure { vm.toast("کپی نشد") }
                }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp), modifier = Modifier.height(30.dp)) {
                    Icon(Icons.Rounded.ContentCopy, null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp)); Text("کپی", fontSize = 12.sp)
                }
                m.provider?.takeIf { it != "netfail" }?.let { Text("⚡ $it", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp)) }
            }
        }
    }
}
