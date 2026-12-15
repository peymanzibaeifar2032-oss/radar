package com.kasbokar.radar.research

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** RADAR AI chat: talks only to <server>/api/radar-research?op=... with the research token. No keys in the app. */
@Serializable data class ChatSource(val url: String, val title: String = "")
@Serializable data class ChatMsg(
    val role: String,
    val content: String = "",
    val images: List<String> = emptyList(),      // local jpg paths (sent as base64)
    val fileNames: List<String> = emptyList(),
    val genImage: String? = null,                 // local png/jpg path of a generated design
    val provider: String? = null,
    val fileData: List<ChatFile> = emptyList(),
    val sources: List<ChatSource> = emptyList(),
    val err: Boolean = false,
)
@Serializable data class ChatThread(val id: Long, val title: String, val msgs: List<ChatMsg>)
@Serializable
data class ChatFile(val name: String, val mime: String, val b64: String)

class ChatException(message: String, val code: Int) : Exception(message)

object ChatStore {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    fun dir(ctx: Context) = File(ctx.filesDir, "chat").apply { mkdirs() }
    fun imgDir(ctx: Context) = File(dir(ctx), "img").apply { mkdirs() }
    fun load(ctx: Context): List<ChatThread> = runCatching { json.decodeFromString<List<ChatThread>>(File(dir(ctx), "threads.json").readText()) }.getOrDefault(emptyList())
    fun save(ctx: Context, list: List<ChatThread>) {
        val f = File(dir(ctx), "threads.json"); val tmp = File(dir(ctx), "threads.tmp")
        runCatching { tmp.writeText(json.encodeToString(list.take(50))); tmp.renameTo(f) }
    }
    /** Downscales a picked/captured image to max 1280px JPEG and stores it privately; returns the path. */
    fun importImage(ctx: Context, uri: Uri): String? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1; while (maxOf(o.outWidth, o.outHeight) / (s * 2) >= 1280) s *= 2
        val bmp = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) } ?: return null
        val k = minOf(1f, 1280f / maxOf(bmp.width, bmp.height))
        val sc = if (k < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt(), (bmp.height * k).toInt(), true) else bmp
        val f = File(imgDir(ctx), "u${System.currentTimeMillis()}.jpg")
        f.outputStream().use { sc.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        f.absolutePath
    }.getOrNull()
    fun importFile(ctx: Context, uri: Uri): ChatFile? = runCatching {
        val cr = ctx.contentResolver
        val name = cr.query(uri, null, null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(c.getColumnIndexOrThrow(android.provider.OpenableColumns.DISPLAY_NAME)) else null } ?: "file"
        val bytes = cr.openInputStream(uri)?.use { it.readBytes() } ?: return null
        if (bytes.size > 6_000_000) throw ChatException("فایل بزرگ‌تر از ۶ مگابایت است.", 413)
        ChatFile(name, cr.getType(uri) ?: "application/octet-stream", Base64.encodeToString(bytes, Base64.NO_WRAP))
    }.getOrNull()
    /** Grayscale pixels (max side 1000) for the server-side stencil: Triple(width, height, base64 bytes). */
    fun grayPayload(path: String): Triple<Int, Int, String>? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, o)
        var sm = 1; while (maxOf(o.outWidth, o.outHeight) / (sm * 2) >= 1000) sm *= 2
        val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sm }) ?: return null
        val k = minOf(1f, 1000f / maxOf(bmp.width, bmp.height))
        val sc = if (k < 1f) Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt().coerceAtLeast(32), (bmp.height * k).toInt().coerceAtLeast(32), true) else bmp
        val w = sc.width; val h = sc.height
        val px = IntArray(w * h); sc.getPixels(px, 0, w, 0, 0, w, h)
        val g = ByteArray(w * h)
        for (i in px.indices) {
            val p = px[i]; val a = (p ushr 24) and 255
            var r = (p shr 16) and 255; var gg = (p shr 8) and 255; var b = p and 255
            if (a < 255) { r = (r * a + 255 * (255 - a)) / 255; gg = (gg * a + 255 * (255 - a)) / 255; b = (b * a + 255 * (255 - a)) / 255 }
            g[i] = ((r * 299 + gg * 587 + b * 114) / 1000).toByte()
        }
        Triple(w, h, Base64.encodeToString(g, Base64.NO_WRAP))
    }.getOrNull()
    fun dataUrl(path: String): String? = runCatching {
        val b = File(path).readBytes(); val mime = if (path.endsWith(".png")) "image/png" else "image/jpeg"
        "data:$mime;base64," + Base64.encodeToString(b, Base64.NO_WRAP)
    }.getOrNull()
    fun saveDataUrl(ctx: Context, dataUrl: String, prefix: String): String? = runCatching {
        val m = Regex("^data:([a-z]+/[a-z0-9.+-]+);base64,(.+)$").find(dataUrl) ?: return null
        val ext = if (m.groupValues[1].contains("png")) "png" else if (m.groupValues[1].contains("wav")) "wav" else "jpg"
        val dir = if (ext == "wav") ctx.cacheDir else imgDir(ctx)
        val f = File(dir, "$prefix${System.currentTimeMillis()}.$ext")
        f.writeBytes(Base64.decode(m.groupValues[2], Base64.DEFAULT)); f.absolutePath
    }.getOrNull()
}

class ChatClient(private val server: String, private val token: String) {
    private fun open(op: String, readMs: Int = 120_000): HttpURLConnection {
        val base = server.trim().trimEnd('/')
        require(base.startsWith("https://")) { "server must be https" }
        return (URL("$base/api/radar-research?op=$op").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 15_000; readTimeout = readMs
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $token"); setRequestProperty("Accept-Encoding", "identity")
            setRequestProperty("Accept", if (op == "chat") "text/event-stream" else "application/json")
        }
    }
    private fun fail(c: HttpURLConnection): Nothing {
        val code = c.responseCode
        val msg = runCatching { Json.parseToJsonElement(c.errorStream.bufferedReader().readText()).jsonObject["message"]?.jsonPrimitive?.content }.getOrNull()
        throw ChatException(msg ?: when (code) { 401 -> "ورود نامعتبر است؛ دوباره با گوگل وارد شو."; 429 -> "سهم امروز پر شده؛ کمی بعد امتحان کن."; else -> "خطا در ارتباط با سرور ($code)" }, code)
    }
    /** Server-sent events of the chat answer: {p,s} meta, {d} text deltas, {e} cut, {done}. */
    fun stream(body: JsonObject): Flow<JsonObject> = flow {
        val c = open("chat", 30_000)
        try {
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode != 200) fail(c)
            c.inputStream.bufferedReader().useLines { lines ->
                for (line in lines) {
                    if (!line.startsWith("data:")) continue
                    val o = runCatching { Json.parseToJsonElement(line.substring(5).trim()).jsonObject }.getOrNull() ?: continue
                    emit(o)
                }
            }
        } finally { c.disconnect() }
    }.flowOn(Dispatchers.IO)

    /** Hard wall-clock limit: never waits longer than [hardMs], even if the socket stalls (the blocked IO thread ends at its read timeout). */
    suspend fun postHard(op: String, body: JsonObject, hardMs: Long, timeoutMsg: String): JsonObject {
        val d = CoroutineScope(Dispatchers.IO).async { post(op, body) }
        return withTimeoutOrNull(hardMs) { d.await() } ?: run { d.cancel(); throw ChatException(timeoutMsg, 0) }
    }

    suspend fun post(op: String, body: JsonObject): JsonObject = withContext(Dispatchers.IO) {
        val c = open(op, if (op == "chat") 50_000 else if (op == "stencil") 75_000 else 120_000)
        try {
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            if (c.responseCode != 200) fail(c)
            Json.parseToJsonElement(c.inputStream.bufferedReader().readText()).jsonObject
        } finally { c.disconnect() }
    }
}

fun stripForSpeech(s: String) = s.replace(Regex("[*#`_>]"), "").replace(Regex("\\[\\d+\\]"), "").replace(Regex("https?://\\S+"), "").take(1200)
