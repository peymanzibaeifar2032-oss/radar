package com.kasbokar.radar.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

fun isYoutubeUrl(url: String): Boolean {
    val h = runCatching { Uri.parse(url).host?.lowercase()?.removePrefix("www.") }.getOrNull() ?: return false
    return h == "youtu.be" || h == "youtube.com" || h.endsWith(".youtube.com")
}

/** http(s) only. YouTube -> YouTube app (else browser). Other links -> Chrome, then any browser. Never a WebView. */
fun openResearchLink(ctx: Context, url: String): Boolean {
    if (!url.startsWith("https://") && !url.startsWith("http://")) return false
    val base = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    if (isYoutubeUrl(url)) {
        try { ctx.startActivity(Intent(base).setPackage("com.google.android.youtube")); return true }
        catch (_: ActivityNotFoundException) {} catch (_: SecurityException) {}
    }
    return openInChrome(ctx, url)
}

fun openInChrome(ctx: Context, url: String): Boolean {
    val base = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    for (pkg in listOf("com.android.chrome", "com.chrome.beta", null)) {
        try { ctx.startActivity(Intent(base).apply { if (pkg != null) setPackage(pkg) }); return true }
        catch (_: ActivityNotFoundException) {} catch (_: SecurityException) {}
    }
    return try { ctx.startActivity(Intent.createChooser(base, "باز کردن با مرورگر").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: Exception) { false }
}
