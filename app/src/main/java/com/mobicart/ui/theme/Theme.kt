package com.mobicart.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object MobiColors {
    val IndigoPrimary = Color(0xFF1E3A8A)
    val TealAccent = Color(0xFF0D9488)
    val AmberWarning = Color(0xFFD97706)
    val EmeraldSuccess = Color(0xFF059669)
    val RoseDanger = Color(0xFFDC2626)
    val SlateSurface = Color(0xFFF8FAFC)
    val SlateBorder = Color(0xFFE2E8F0)
    val TextMuted = Color(0xFF64748B)
}

private val LightColors = lightColorScheme(
    primary = MobiColors.IndigoPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = MobiColors.TealAccent,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFCCFBF1),
    onSecondaryContainer = Color(0xFF115E59),
    tertiary = MobiColors.AmberWarning,
    background = MobiColors.SlateSurface,
    surface = Color.White,
    surfaceVariant = Color(0xFFF1F5F9),
    error = MobiColors.RoseDanger
)

@Composable
fun MobiCartTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        content = content
    )
}
