package com.kasbokar.radar.ui

import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Turn-based voice conversation with a microphone mute toggle (1.7.10).
 *
 * Rules (Peyman, t86u/t89u/t90u): tapping «قطع میکروفن» only closes the MICROPHONE.
 *  - while recording: stop recording now, keep everything said so far and send it (STT -> chat -> spoken answer);
 *  - while thinking/speaking: nothing is cancelled; after the answer the mic simply stays closed;
 *  - «وصل میکروفن»: listen again (right away when idle, otherwise after the answer finishes).
 * A failure (no server, empty transcript) is shown and the recorded question is kept for «دوباره بفرست»;
 * it is never silently replaced by the muted screen.
 * Pure Kotlin (no Android types) so the state machine is covered by JVM unit tests.
 */
class VoiceSession<A : Any>(private val io: Io<A>) {
    interface Io<A> {
        /** Record one utterance until silence or until [stopNow] returns true. Returns the audio, or null if nothing was recorded. */
        suspend fun record(stopNow: () -> Boolean): A?
        suspend fun transcribe(audio: A): String
        /** Sends [text]; streams sentences to [onSentence]. Returns the answer, or null on failure. */
        suspend fun ask(text: String, onSentence: (String) -> Unit): String?
        /** Error text to show when [ask] returned null. */
        fun askError(): String = "⚠️ جواب نیامد؛ دوباره امتحان کن."
        suspend fun speak(sentence: String)
        fun status(text: String)
        fun mutedChanged(muted: Boolean) {}
    }

    enum class Phase { IDLE, LISTENING, TRANSCRIBING, THINKING, SPEAKING, MUTED }

    @Volatile var active = false; private set
    @Volatile var muted = false; private set
    @Volatile var phase = Phase.IDLE; private set
    @Volatile var lastError: String? = null; private set
    @Volatile var pending: A? = null; private set
    @Volatile private var finishNow = false
    @Volatile private var retryReq = false

    private fun mt() = if (muted) "  (میکروفن قطع است 🔇)" else ""

    fun toggleMute() {
        if (!muted) {
            muted = true
            // stop only the recording; the turn itself goes on (STT -> chat -> answer)
            if (phase == Phase.LISTENING) finishNow = true
        } else {
            muted = false; finishNow = false
        }
        io.mutedChanged(muted)
    }

    /** «دوباره بفرست»: send the kept question again. */
    fun retry() { if (pending != null) retryReq = true }

    fun stop() { active = false; finishNow = true }

    suspend fun run() {
        active = true; muted = false; finishNow = false; retryReq = false; lastError = null; pending = null
        io.mutedChanged(false)
        try {
            while (active) {
                if (muted || (pending != null && retryReq)) {
                    if (retryReq) { retryReq = false; val p = pending; if (p != null) { process(p, manual = true) }; continue }
                    phase = Phase.MUTED
                    val err = lastError
                    io.status((if (err != null) err + "\n\n" else "") + MUTED_TEXT)
                    while (active && muted && !retryReq) delay(50)
                    continue
                }
                phase = Phase.LISTENING
                io.status("گوش می‌دم… 🎧")
                finishNow = false
                val audio = runCatching { io.record { !active || finishNow } }.getOrNull()
                val manual = finishNow && active
                finishNow = false
                if (!active) break
                if (audio == null) {
                    if (manual) lastError = "صدایی ضبط نشد."
                    continue
                }
                lastError = null
                process(audio, manual)
            }
        } finally { phase = Phase.IDLE; active = false }
    }

    private suspend fun process(audio: A, manual: Boolean) {
        phase = Phase.TRANSCRIBING
        io.status("دارم می‌فهمم…" + mt())
        var err: Throwable? = null
        var heard = ""
        for (i in 0..1) {
            try { heard = io.transcribe(audio).trim(); err = null; break } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                err = e; if (i == 0) delay(700)
            }
        }
        if (!active) return
        if (err != null) {
            pending = audio
            fail("⚠️ سؤالت ضبط شد ولی به سرور نرسید (" + (err.message ?: "اینترنت/سرور") + ").\nبا «دوباره بفرست» همان سؤال فرستاده می‌شود.")
            return
        }
        if (heard.isBlank()) {
            pending = null
            if (manual || muted) fail("صدایت به متن تبدیل نشد؛ دوباره بپرس.")
            return
        }
        pending = null; lastError = null
        phase = Phase.THINKING
        io.status("تو: $heard\n\nدارم فکر می‌کنم… 💭" + mt())
        val ans = coroutineScope {
            val q = Channel<String>(Channel.UNLIMITED)
            val speaker = launch { for (sn in q) { phase = Phase.SPEAKING; runCatching { io.speak(sn) } } }
            val a = try { io.ask(heard) { sn -> q.trySend(sn); io.status(sn.take(300) + mt()) } }
                catch (e: Exception) { if (e is kotlinx.coroutines.CancellationException) throw e; null }
            q.close()
            if (a == null) speaker.cancel() else speaker.join()
            a
        }
        if (ans == null) fail(io.askError())
    }

    private suspend fun fail(msg: String) {
        lastError = msg
        if (!muted) { io.status(msg); delay(ERROR_SHOW_MS) }
        // muted: the muted screen shows lastError above the muted text
    }

    companion object {
        const val MUTED_TEXT = "میکروفن قطع است 🔇\nبرای صحبت دوباره «وصل میکروفن» را بزنید"
        var ERROR_SHOW_MS = 3000L
    }
}
