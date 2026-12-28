package com.lifecamera.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * 阳光多巴胺设计工作室色板（Teenage Engineering × 彩色拍立得 × 珐琅潮玩）。
 */
object LifeColors {
    // 阳光画室底色
    val StudioCream = Color(0xFFFFF8EE)
    val SunlitIvory = Color(0xFFFCEFD9)
    val AlmondWood = Color(0xFFF4E3C9)
    val PeachGlow = Color(0xFFFFEAD8)
    val AnodizedCream = Color(0xFFF5F0E6)

    // 高饱和多巴胺功能色
    val ElectricOrange = Color(0xFFFF5A1F)
    val ElectricOrangeDeep = Color(0xFFD93E0A)
    val ElectricOrangeSoft = Color(0xFFFFE5DA)

    val KleinBlue = Color(0xFF2563EB)
    val KleinBlueDeep = Color(0xFF1D4ED8)
    val KleinBlueSoft = Color(0xFFE0ECFF)

    val SunflowerYellow = Color(0xFFFFB703)
    val SunflowerBright = Color(0xFFFFD166)
    val SunflowerDeep = Color(0xFFD98A00)
    val TangerineWheel = Color(0xFFFF9F1C)

    val MintEmerald = Color(0xFF10B981)
    val MintJade = Color(0xFF2EC4B6)
    val MintLight = Color(0xFF34D399)
    val MintSoft = Color(0xFFE2F9F4)

    val CoralCandy = Color(0xFFFF6B8B)
    val CoralSoft = Color(0xFFFFE4EC)

    // 高可读深墨文字与棉纸材质
    val InkNavy = Color(0xFF1E293B)
    val InkCharcoal = Color(0xFF262322)
    val InkMuted = Color(0xFF64748B)

    val CottonPaper = Color(0xFFFFFDF8)
    val CottonPaperEdge = Color(0xFFE7DAC6)
    val WarmShadow = Color(0xFFB58C63)

    // 兼容语义色槽（全部映射至明亮多巴胺阳光色阶）
    val WalnutDeep = StudioCream
    val WalnutMid = SunlitIvory
    val WalnutWarm = AlmondWood

    val BrassBright = SunflowerBright
    val BrassMid = SunflowerYellow
    val BrassDark = SunflowerDeep

    val ObsidianChassis = AnodizedCream
    val GunmetalSurface = Color(0xFFE9E2D6)
    val AmberWheel = TangerineWheel
    val AmberWheelDark = Color(0xFFD97706)

    val VelvetDeep = Color(0xFFFFFDF8)
    val VelvetRecess = Color(0xFFF3EDE2)
    val DarkroomRed = CoralCandy

    val WarmIvory = InkNavy
    val WarmIvoryMuted = InkMuted
}

private val LifeDopamineColorScheme = lightColorScheme(
    primary = LifeColors.KleinBlue,
    onPrimary = Color.White,
    secondary = LifeColors.ElectricOrange,
    onSecondary = Color.White,
    tertiary = LifeColors.MintJade,
    onTertiary = Color.White,
    background = LifeColors.StudioCream,
    onBackground = LifeColors.InkNavy,
    surface = LifeColors.CottonPaper,
    onSurface = LifeColors.InkNavy,
    surfaceVariant = LifeColors.SunlitIvory,
    onSurfaceVariant = LifeColors.InkMuted,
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
        colorScheme = LifeDopamineColorScheme,
        typography = LifeTypography,
        content = content,
    )
}
