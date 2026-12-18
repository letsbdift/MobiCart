package com.mobicart.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object MobiColors {
    val IndigoPrimary = Color(0xFF1E3A8A)
    val TealAccent = Color(0xFF0D9488)
    val AmberWarning = Color(0xFFD97706)
    val EmeraldSuccess = Color(0xFF059669)
    val RoseDanger = Color(0xFFDC2626)
    val SlateSurface = Color(0xFFF8FAFC)
    val SlateBorder = Color(0xFFCBD5E1)
    val TextPrimary = Color(0xFF0F172A)
    val TextMuted = Color(0xFF475569)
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
    onBackground = MobiColors.TextPrimary,
    surface = Color.White,
    onSurface = MobiColors.TextPrimary,
    surfaceVariant = Color(0xFFF1F5F9),
    onSurfaceVariant = Color(0xFF334155),
    outline = MobiColors.SlateBorder,
    error = MobiColors.RoseDanger
)

private val MobiTypography = Typography(
    titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.ExtraBold, color = MobiColors.TextPrimary),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, color = MobiColors.TextPrimary),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, color = MobiColors.TextPrimary),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, color = MobiColors.TextPrimary),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, color = MobiColors.TextPrimary),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal, color = MobiColors.TextMuted),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, color = MobiColors.TextMuted)
)

@Composable
fun MobiCartTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = MobiTypography,
        content = content
    )
}
