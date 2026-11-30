package com.kasbokar.radar

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.*
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kasbokar.radar.ui.RadarRoot
import com.kasbokar.radar.ui.RadarTheme
import com.kasbokar.radar.ui.RadarViewModel
import com.kasbokar.radar.widget.RadarWidget

class MainActivity : FragmentActivity() {
    private val vm: RadarViewModel by viewModels()
    private var stoppedAt = 0L
    private val locked = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) { locked.value = vm.settings.value.lockEnabled; handleWidget(intent) }
        setContent {
            val s by vm.settings.collectAsStateWithLifecycle()
            RadarTheme(s.theme) {
                RadarRoot(vm, locked.value && s.lockEnabled, onUnlock = { locked.value = false })
            }
        }
    }

    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleWidget(intent) }

    private fun handleWidget(i: Intent?) {
        val d = i?.data
        if (i?.action == Intent.ACTION_VIEW && d?.scheme == "radar" && d.host == "research-login") {
            d.getQueryParameter("token")?.let { vm.loginWithResearchToken(it.trim()) }
            i.data = null
            return
        }
        when (i?.action) {
            RadarWidget.ACTION_CAPTURE -> vm.pendingCapture.value = "capture"
            RadarWidget.ACTION_VOICE -> vm.pendingCapture.value = "voice"
        }
    }

    override fun onResume() { super.onResume(); vm.maybeAutoCheckUpdate() }

    override fun onStop() { super.onStop(); stoppedAt = SystemClock.elapsedRealtime() }

    override fun onStart() {
        super.onStart()
        // Re-lock after 30 s in background.
        if (stoppedAt > 0 && SystemClock.elapsedRealtime() - stoppedAt > 30_000 && vm.settings.value.lockEnabled) locked.value = true
    }
}
