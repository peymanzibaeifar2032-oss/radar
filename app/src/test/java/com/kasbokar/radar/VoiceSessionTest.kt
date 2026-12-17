package com.kasbokar.radar

import com.kasbokar.radar.ui.VoiceSession
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList

class VoiceSessionTest {
    /** Fake phone: a "user" who speaks for [speakMs] then (optionally) taps mute while still recording. */
    private class Fake(val speakMs: Long = 300, val sttFails: Int = 0, val askDelay: Long = 150) : VoiceSession.Io<String> {
        val log = CopyOnWriteArrayList<String>()
        val statuses = CopyOnWriteArrayList<String>()
        var records = 0; var sttCalls = 0
        var onRecordStart: (() -> Unit)? = null
        var onAsk: (() -> Unit)? = null
        var onSpeak: (() -> Unit)? = null
        override suspend fun record(stopNow: () -> Boolean): String? {
            records++; log += "record"
            onRecordStart?.invoke()
            val t0 = System.currentTimeMillis()
            // keeps recording (ambient noise, no silence) until stopNow() or 3 s
            while (!stopNow() && System.currentTimeMillis() - t0 < 3000) delay(10)
            val dur = System.currentTimeMillis() - t0
            log += if (stopNow()) "record-stopped-by-mute" else "record-timeout"
            return "audio(${minOf(dur, speakMs)}ms)"
        }
        override suspend fun transcribe(audio: String): String { sttCalls++; log += "stt:$audio"; if (sttCalls <= sttFails) throw RuntimeException("server down"); return "سلام رادار" }
        override suspend fun ask(text: String, onSentence: (String) -> Unit): String? {
            log += "ask:$text"; onAsk?.invoke(); delay(askDelay); onSentence("جواب اول."); onSentence("جواب دوم."); return "جواب اول. جواب دوم."
        }
        override suspend fun speak(sentence: String) { log += "speak:$sentence"; onSpeak?.invoke(); delay(60) }
        override fun status(text: String) { statuses += text }
    }

    private fun waitFor(ms: Long = 5000, c: () -> Boolean) = runBlocking { val t0 = System.currentTimeMillis(); while (!c()) { if (System.currentTimeMillis() - t0 > ms) fail("timeout"); delay(10) } }

    @Test fun muteWhileRecording_sendsQuestion_playsFullAnswer_thenStaysMuted() = runBlocking {
        val io = Fake(); val s = VoiceSession(io)
        val job = launch(Dispatchers.Default) { s.run() }
        waitFor { s.phase == VoiceSession.Phase.LISTENING }
        delay(300)                 // user asks the question
        s.toggleMute()             // «قطع میکروفن»
        waitFor { s.phase == VoiceSession.Phase.MUTED }
        delay(300)
        assertEquals("record", io.log[0]); assertEquals("record-stopped-by-mute", io.log[1])
        assertTrue(io.log.any { it.startsWith("stt:audio") })
        assertTrue(io.log.contains("ask:سلام رادار"))
        assertTrue(io.log.contains("speak:جواب اول.")); assertTrue(io.log.contains("speak:جواب دوم."))
        assertEquals("mic must not reopen while muted", 1, io.records)
        assertTrue(io.statuses.any { it.startsWith("دارم می‌فهمم") && it.contains("میکروفن قطع است") })
        assertTrue(io.statuses.any { it.contains("دارم فکر می‌کنم") })
        assertEquals(VoiceSession.MUTED_TEXT, io.statuses.last())
        assertNull(s.lastError)
        s.stop(); job.cancelAndJoin()
    }

    @Test fun muteWhileThinkingOrSpeaking_doesNotCancel_thenMutedIdle() = runBlocking {
        val io = Fake(); val s = VoiceSession(io)
        // the silence detector ends the recording by itself
        io.onRecordStart = null
        val io2 = object : VoiceSession.Io<String> by io {
            override suspend fun record(stopNow: () -> Boolean): String? { io.records++; io.log += "record"; if (io.records > 1) { while (!stopNow()) delay(10); return null }; delay(100); return "audio" }
        }
        val s2 = VoiceSession(io2)
        io.onAsk = { s2.toggleMute() }        // tap mute while thinking
        val job = launch(Dispatchers.Default) { s2.run() }
        waitFor { s2.phase == VoiceSession.Phase.MUTED }
        delay(200)
        assertTrue(io.log.contains("ask:سلام رادار"))
        assertTrue(io.log.contains("speak:جواب اول.")); assertTrue(io.log.contains("speak:جواب دوم."))
        assertEquals(1, io.records)
        s2.stop(); job.cancelAndJoin()
        // mute during speaking
        val io3 = Fake(); val s3 = VoiceSession(object : VoiceSession.Io<String> by io3 {
            override suspend fun record(stopNow: () -> Boolean): String? { io3.records++; if (io3.records > 1) { while (!stopNow()) delay(10); return null }; delay(100); return "audio" }
        })
        io3.onSpeak = { if (!s3.muted) s3.toggleMute() }
        val j3 = launch(Dispatchers.Default) { s3.run() }
        waitFor { s3.phase == VoiceSession.Phase.MUTED }
        assertTrue(io3.log.contains("speak:جواب اول.")); assertTrue(io3.log.contains("speak:جواب دوم."))
        assertEquals(1, io3.records)
        s3.stop(); j3.cancelAndJoin()
        assertNotNull(s)
    }

    @Test fun unmute_resumesListeningImmediately() = runBlocking {
        val io = Fake(); val s = VoiceSession(io)
        val job = launch(Dispatchers.Default) { s.run() }
        waitFor { s.phase == VoiceSession.Phase.LISTENING }
        delay(100); s.toggleMute()
        waitFor { s.phase == VoiceSession.Phase.MUTED }
        val t0 = System.currentTimeMillis()
        s.toggleMute()   // «وصل میکروفن»
        waitFor { io.records == 2 && s.phase == VoiceSession.Phase.LISTENING }
        assertTrue("listening should resume within 500 ms", System.currentTimeMillis() - t0 < 500)
        assertFalse(s.muted)
        s.stop(); job.cancelAndJoin()
    }

    @Test fun serverDown_questionKeptAndShown_retrySendsSameAudio() = runBlocking {
        VoiceSession.ERROR_SHOW_MS = 50
        val io = Fake(sttFails = 2); val s = VoiceSession(io)
        val job = launch(Dispatchers.Default) { s.run() }
        waitFor { s.phase == VoiceSession.Phase.LISTENING }
        delay(200); s.toggleMute()
        waitFor { s.phase == VoiceSession.Phase.MUTED && s.pending != null }
        assertTrue("error must be visible on the muted screen", io.statuses.last().contains("به سرور نرسید"))
        assertTrue(io.statuses.last().contains(VoiceSession.MUTED_TEXT))
        s.retry()            // «دوباره بفرست» (server is back)
        waitFor { io.log.contains("speak:جواب دوم.") && s.phase == VoiceSession.Phase.MUTED }
        assertNull(s.pending); assertEquals(1, io.records)
        assertEquals(VoiceSession.MUTED_TEXT, io.statuses.last())
        s.stop(); job.cancelAndJoin()
    }
}
