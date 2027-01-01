package com.mobicart.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Monochrome light design tokens synced with the finalized MobiCart Web Application.
 * Existing color property names are preserved for backward compatibility across all screens.
 */
object MobiColors {
    val IndigoPrimary = Color(0xFF171717)      // Primary Charcoal
    val TealAccent = Color(0xFF23613D)         // Muted Emerald Accent
    val AmberWarning = Color(0xFF855500)       // Soft Amber Label
    val AmberBg = Color(0xFFFFF1D6)            // Soft Amber Pill Bg
    val EmeraldSuccess = Color(0xFF23613D)     // Muted Emerald Profit/Success
    val EmeraldBg = Color(0xFFDCF2E4)          // Soft Emerald Pill Bg
    val RoseDanger = Color(0xFFA52A2A)         // Muted Red Loss/Danger
    val RoseBg = Color(0xFFFDE3E3)             // Soft Red Pill Bg
    val SlateSurface = Color(0xFFF7F7F7)       // App Background Canvas
    val SurfaceCard = Color(0xFFFFFFFF)        // Primary Card Surface
    val SurfaceSubtle = Color(0xFFEFEFEF)      // Secondary / Table Shell Surface
    val SlateBorder = Color(0xFFDCDCDC)        // Crisp Hairline Border
    val TextPrimary = Color(0xFF171717)        // Primary Ink
    val TextMuted = Color(0xFF646464)          // Secondary Ink
}

private val LightColors = lightColorScheme(
    primary = MobiColors.IndigoPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5E5E5),
    onPrimaryContainer = Color(0xFF171717),
    secondary = Color(0xFF3B3B3B),
    onSecondary = Color.White,
    secondaryContainer = MobiColors.EmeraldBg,
    onSecondaryContainer = MobiColors.EmeraldSuccess,
    tertiary = MobiColors.AmberWarning,
    tertiaryContainer = MobiColors.AmberBg,
    onTertiaryContainer = MobiColors.AmberWarning,
    background = MobiColors.SlateSurface,
    onBackground = MobiColors.TextPrimary,
    surface = MobiColors.SurfaceCard,
    onSurface = MobiColors.TextPrimary,
    surfaceVariant = MobiColors.SurfaceSubtle,
    onSurfaceVariant = Color(0xFF525252),
    outline = MobiColors.SlateBorder,
    outlineVariant = Color(0xFFE8E8E8),
    error = MobiColors.RoseDanger,
    errorContainer = MobiColors.RoseBg,
    onErrorContainer = MobiColors.RoseDanger
)

private val MobiTypography = Typography(
    titleLarge = TextStyle(fontSize = 21.sp, lineHeight = 27.sp, fontWeight = FontWeight.ExtraBold, color = MobiColors.TextPrimary),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.Bold, color = MobiColors.TextPrimary),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, color = MobiColors.TextPrimary),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Medium, color = MobiColors.TextPrimary),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, color = MobiColors.TextPrimary),
    bodySmall = TextStyle(fontSize = 12.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal, color = MobiColors.TextMuted),
    labelLarge = TextStyle(fontSize = 13.5.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium, color = MobiColors.TextMuted)
)

@Composable
fun MobiCartTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightColors,
        typography = MobiTypography,
        content = content
    )
}
