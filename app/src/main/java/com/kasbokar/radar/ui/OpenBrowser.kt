package com.kasbokar.radar.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * 1.4.3: opens a web link in Chrome as its own task (never inside RADAR's task); falls back to any browser.
 * Returns false when nothing could open it.
 */
fun openInChrome(ctx: Context, url: String): Boolean {
    val base = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    for (pkg in listOf("com.android.chrome", "com.chrome.beta", null)) {
        try { ctx.startActivity(Intent(base).apply { if (pkg != null) setPackage(pkg) }); return true }
        catch (_: ActivityNotFoundException) {} catch (_: SecurityException) {}
    }
    return try { ctx.startActivity(Intent.createChooser(base, "باز کردن با مرورگر").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true } catch (_: Exception) { false }
}
