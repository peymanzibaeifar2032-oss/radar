package com.kasbokar.radar.ui

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.kasbokar.radar.core.Fa
import com.kasbokar.radar.core.PinHasher
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

fun biometricAvailable(act: FragmentActivity) =
    BiometricManager.from(act).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

fun promptBiometric(act: FragmentActivity, onOk: () -> Unit) {
    val prompt = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onOk()
    })
    prompt.authenticate(
        BiometricPrompt.PromptInfo.Builder().setTitle("باز کردن RADAR").setSubtitle("با اثر انگشت یا چهره")
            .setNegativeButtonText("استفاده از PIN").setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK).build(),
    )
}

@Composable
fun LockScreen(vm: RadarViewModel, onUnlock: () -> Unit) {
    val s by vm.settings.collectAsState()
    val act = LocalContext.current as FragmentActivity
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val canBio = s.biometric && biometricAvailable(act)
    LaunchedEffect(Unit) { if (canBio) promptBiometric(act, onUnlock) }

    fun press(d: String) {
        if (pin.length >= 8) return
        pin += d; error = false
        if (pin.length >= 4 && PinHasher.verify(pin, s.pinSalt, s.pinHash)) onUnlock()
        else if (pin.length == 8) { error = true; pin = ""; scope.launch { repeat(3) { shake.animateTo(14f, tween(50)); shake.animateTo(-14f, tween(50)) }; shake.animateTo(0f) } }
    }

    RadarBackground {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Box(Modifier.size(80.dp).clip(CircleShape).background(P.brand), contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Lock, null, tint = Color.White, modifier = Modifier.size(38.dp)) }
            Spacer(Modifier.height(16.dp))
            Text("RADAR قفل است", style = MaterialTheme.typography.titleLarge, color = P.text)
            Text(if (error) "PIN اشتباه است" else "PIN خودت را وارد کن", color = if (error) P.coral else P.textDim, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(20.dp))
            Row(Modifier.offset { IntOffset(shake.value.roundToInt(), 0) }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                repeat(maxOf(4, pin.length)) { i -> Box(Modifier.size(14.dp).clip(CircleShape).background(if (i < pin.length) P.cyan else P.surface2)) }
            }
            Spacer(Modifier.height(28.dp))
            val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "bio", "0", "del")
            keys.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                    row.forEach { k ->
                        Box(
                            Modifier.size(72.dp).clip(CircleShape).background(if (k == "bio" && !canBio) Color.Transparent else P.surface2.copy(alpha = 0.8f))
                                .clickable(enabled = k != "bio" || canBio) {
                                    when (k) { "del" -> pin = pin.dropLast(1); "bio" -> promptBiometric(act, onUnlock); else -> press(k) }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            when (k) {
                                "del" -> Icon(Icons.AutoMirrored.Rounded.Backspace, "پاک کردن", tint = P.textDim)
                                "bio" -> if (canBio) Icon(Icons.Rounded.Fingerprint, "اثر انگشت", tint = P.cyan, modifier = Modifier.size(30.dp))
                                else -> Text(Fa.digits(k), style = MaterialTheme.typography.headlineSmall, color = P.text)
                            }
                        }
                    }
                }
            }
        }
    }
}
