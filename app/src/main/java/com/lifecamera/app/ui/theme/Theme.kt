package com.lifecamera.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object LifeColors {
    val WalnutDeep = Color(0xFF140E0A)
    val WalnutMid = Color(0xFF231811)
    val WalnutWarm = Color(0xFF362418)

    val CottonPaper = Color(0xFFF3EDE2)
    val CottonPaperEdge = Color(0xFFDED4C3)
    val InkCharcoal = Color(0xFF221D19)
    val InkMuted = Color(0xFF6B6056)

    val BrassBright = Color(0xFFD8B46E)
    val BrassMid = Color(0xFFB38B45)
    val BrassDark = Color(0xFF5D441D)

    val ObsidianChassis = Color(0xFF141518)
    val GunmetalSurface = Color(0xFF25282E)
    val AmberWheel = Color(0xFFD88B28)
    val AmberWheelDark = Color(0xFF7D480B)

    val VelvetDeep = Color(0xFF1A1014)
    val VelvetRecess = Color(0xFF0E080A)
    val DarkroomRed = Color(0xFFA62219)

    val WarmIvory = Color(0xFFEBE3D5)
    val WarmIvoryMuted = Color(0xFF9F9485)
}

private val LifeDarkColorScheme = darkColorScheme(
    primary = LifeColors.BrassBright,
    onPrimary = LifeColors.WalnutDeep,
    secondary = LifeColors.AmberWheel,
    onSecondary = LifeColors.ObsidianChassis,
    background = LifeColors.WalnutDeep,
    onBackground = LifeColors.WarmIvory,
    surface = LifeColors.ObsidianChassis,
    onSurface = LifeColors.WarmIvory,
    surfaceVariant = LifeColors.GunmetalSurface,
    onSurfaceVariant = LifeColors.WarmIvoryMuted,
)

private val LifeTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 22.sp,
        letterSpacing = 1.2.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Medium,
        fontSize = 17.sp,
        letterSpacing = 0.8.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.6.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.4.sp,
    ),
)

@Composable
fun LifeCameraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LifeDarkColorScheme,
        typography = LifeTypography,
        content = content,
    )
}
