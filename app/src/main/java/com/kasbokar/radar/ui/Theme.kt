package com.kasbokar.radar.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import com.kasbokar.radar.R

val Vazir = FontFamily(
    Font(R.font.vazirmatn_regular, FontWeight.Normal),
    Font(R.font.vazirmatn_medium, FontWeight.Medium),
    Font(R.font.vazirmatn_bold, FontWeight.Bold),
    Font(R.font.vazirmatn_black, FontWeight.Black),
)

/** Semantic palette: every colour has a meaning (violet = focus/brand, cyan = projects/info, emerald = done/income,
 *  amber = opportunities, coral = warnings/overdue/expense, pink = memory, blue = goals). */
data class RadarPalette(
    val dark: Boolean,
    val bg: Color, val bg2: Color, val surface: Color, val surface2: Color, val border: Color,
    val text: Color, val textDim: Color, val textFaint: Color,
    val violet: Color = Color(0xFF7C4DFF), val violetSoft: Color = Color(0xFFB388FF),
    val cyan: Color = Color(0xFF22D3EE), val emerald: Color = Color(0xFF34D399), val lime: Color = Color(0xFFA3E635),
    val amber: Color = Color(0xFFFFB020), val orange: Color = Color(0xFFFF8A3D), val coral: Color = Color(0xFFFF5C7A),
    val pink: Color = Color(0xFFF472B6), val blue: Color = Color(0xFF60A5FA),
) {
    val brand get() = Brush.linearGradient(listOf(violet, Color(0xFF5B7CFF), cyan))
    val hero get() = Brush.linearGradient(if (dark) listOf(Color(0xFF2A1B6E), Color(0xFF14204F), Color(0xFF0B3A52)) else listOf(Color(0xFF7C4DFF), Color(0xFF5B7CFF), Color(0xFF22B8D8)))
    val projectColors get() = listOf(violet, cyan, emerald, amber, coral, pink, blue, lime)
}

val DarkPalette = RadarPalette(
    dark = true,
    bg = Color(0xFF070A18), bg2 = Color(0xFF0D1230), surface = Color(0xFF121834), surface2 = Color(0xFF1A2146),
    border = Color(0x26FFFFFF), text = Color(0xFFF2F4FF), textDim = Color(0xFFA9B0D6), textFaint = Color(0xFF6B729A),
)
val LightPalette = RadarPalette(
    dark = false,
    bg = Color(0xFFF3F4FB), bg2 = Color(0xFFE9E6FF), surface = Color(0xFFFFFFFF), surface2 = Color(0xFFF1F0FA),
    border = Color(0x1A1B1E4B), text = Color(0xFF14163A), textDim = Color(0xFF545A86), textFaint = Color(0xFF9097BE),
    cyan = Color(0xFF0891B2), emerald = Color(0xFF059669), amber = Color(0xFFD97706), coral = Color(0xFFE11D48),
)

val LocalPalette = staticCompositionLocalOf { DarkPalette }
val P: RadarPalette @Composable get() = LocalPalette.current

@Composable
fun RadarTheme(mode: String, content: @Composable () -> Unit) {
    val dark = when (mode) { "LIGHT" -> false; "SYSTEM" -> isSystemInDarkTheme(); else -> true }
    val p = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) darkColorScheme(
        primary = p.violet, onPrimary = Color.White, secondary = p.cyan, tertiary = p.amber, error = p.coral,
        background = p.bg, onBackground = p.text, surface = p.surface, onSurface = p.text, surfaceVariant = p.surface2,
        onSurfaceVariant = p.textDim, outline = p.border, surfaceContainerHigh = p.surface2, surfaceContainer = p.surface,
        surfaceContainerLow = p.surface, surfaceContainerHighest = p.surface2, primaryContainer = Color(0xFF3A2A8C), onPrimaryContainer = Color.White,
        secondaryContainer = Color(0xFF2A2F5E), onSecondaryContainer = p.text,
    ) else lightColorScheme(
        primary = p.violet, onPrimary = Color.White, secondary = p.cyan, tertiary = p.amber, error = p.coral,
        background = p.bg, onBackground = p.text, surface = p.surface, onSurface = p.text, surfaceVariant = p.surface2,
        onSurfaceVariant = p.textDim, outline = p.border, primaryContainer = Color(0xFFE6DDFF), onPrimaryContainer = Color(0xFF22105E),
        secondaryContainer = Color(0xFFE6E4F7), onSecondaryContainer = p.text, surfaceContainerHigh = Color(0xFFF7F6FD),
    )
    val base = TextStyle(fontFamily = Vazir)
    val typo = Typography(
        displaySmall = base.copy(fontSize = 30.sp, fontWeight = FontWeight.Black, lineHeight = 40.sp),
        headlineSmall = base.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold, lineHeight = 32.sp),
        titleLarge = base.copy(fontSize = 19.sp, fontWeight = FontWeight.Bold, lineHeight = 28.sp),
        titleMedium = base.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp),
        titleSmall = base.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium, lineHeight = 22.sp),
        bodyLarge = base.copy(fontSize = 15.sp, lineHeight = 25.sp),
        bodyMedium = base.copy(fontSize = 14.sp, lineHeight = 23.sp),
        bodySmall = base.copy(fontSize = 12.sp, lineHeight = 19.sp),
        labelLarge = base.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
        labelMedium = base.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
        labelSmall = base.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
    )
    CompositionLocalProvider(LocalPalette provides p, LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(colorScheme = scheme, typography = typo, content = content)
    }
}
