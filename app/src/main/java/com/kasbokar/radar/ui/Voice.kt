package com.kasbokar.radar.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext

/**
 * Voice capture through the phone's own speech-to-text app (Android RecognizerIntent).
 * RADAR has no audio permission and no speech code of its own; it only receives the final text.
 * The speech app (e.g. Google) decides how it converts speech; it may use the internet.
 */
object Voice {
    fun intent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "fa-IR")
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_PROMPT, "بگو چه چیزی ثبت شود…")
    }

    fun available(ctx: Context): Boolean = runCatching { intent().resolveActivity(ctx.packageManager) != null }.getOrDefault(false)
}

/** Returns a function that starts dictation; [onText] gets the recognised text, [onError] a Persian message. */
@Composable
fun rememberVoiceInput(onText: (String) -> Unit, onError: (String) -> Unit): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) {
            val text = r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim().orEmpty()
            if (text.isNotEmpty()) onText(text) else onError("صدایی تشخیص داده نشد؛ دوباره امتحان کن")
        }
    }
    return {
        if (!Voice.available(ctx)) onError("روی این گوشی برنامهٔ تبدیل گفتار به متن پیدا نشد. می‌توانی «Google» یا «Speech Services by Google» را نصب کنی، یا تایپ کنی.")
        else try { launcher.launch(Voice.intent()) } catch (e: ActivityNotFoundException) { onError("برنامهٔ تبدیل گفتار به متن باز نشد") }
    }
}
