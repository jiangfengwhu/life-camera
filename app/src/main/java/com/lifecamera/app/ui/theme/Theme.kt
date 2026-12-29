package com.lifecamera.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lifecamera.app.R

/**
 * 字体家族体系：
 * - ModernSans: 清爽年轻的现代无衬线字体，用于全 App 主标题、按钮、手记与卡片排版
 * - DisplaySerif: 霞鹜文楷（保留兼容引用）
 * - EditorialSerif: Cormorant Garamond（保留兼容引用）
 * - TechMono: JetBrains Mono，用于相机变焦 `1.0×`、曝光 `EV +0.0`、日期钢印 `2026.12.28`
 */
object LifeFonts {
    val ModernSans: FontFamily = FontFamily.SansSerif

    val DisplaySerif: FontFamily = FontFamily(
        Font(R.font.lxgw_wenkai, FontWeight.Normal),
        Font(R.font.lxgw_wenkai, FontWeight.Medium),
        Font(R.font.lxgw_wenkai, FontWeight.SemiBold),
        Font(R.font.lxgw_wenkai, FontWeight.Bold),
    )

    val EditorialSerif: FontFamily = FontFamily(
        Font(R.font.cormorant_garamond, FontWeight.Normal),
        Font(R.font.cormorant_garamond, FontWeight.Medium),
        Font(R.font.cormorant_garamond, FontWeight.SemiBold),
        Font(R.font.cormorant_garamond, FontWeight.Bold),
    )

    val TechMono: FontFamily = FontFamily(
        Font(R.font.jetbrains_mono, FontWeight.Normal),
        Font(R.font.jetbrains_mono, FontWeight.Medium),
        Font(R.font.jetbrains_mono, FontWeight.SemiBold),
        Font(R.font.jetbrains_mono, FontWeight.Bold),
    )
}

/**
 * 高级 75-15-10 多巴胺克制法则色板：
 * - 75% 极净暖瓷白画布（#FAF8F4 / #F3EFE8 / #FFFFFF）
 * - 15% 精密哑光银铝与深墨光学硬件（#F4F2ED / #E5E2DC / #141413 / #141517）
 * - 10% 精准点睛的高饱和电光爱马仕橙（#FF4D1A）及克莱因蓝/向日葵黄微面积点缀
 */
object LifeColors {
    // 暖阳画室桌面与暖白陶瓷陈列画布
    val StudioSunCream = Color(0xFFFFF5E6)
    val StudioWarmApricot = Color(0xFFFBEAD2)
    val StudioWarmHoney = Color(0xFFF2D8B5)
    val CeramicShell = Color(0xFFFCFBF8)
    val MuseumTrayStone = Color(0xFFF6F4EF)
    val MuseumWellBoard = Color(0xFFF4F2EC)
    val PorcelainWhite = Color(0xFFFAF8F4)
    val WarmLinen = Color(0xFFF3EFE8)
    val PureGalleryWhite = Color(0xFFFFFFFF)
    val StoneHairline = Color(0xFFE5DFD4)
    val DockHairline = Color(0xFFE4DDD1)
    val TrayRecess = Color(0xFFF3F0E9)

    // 精密 CNC 暖象牙铝与光学深墨硬件
    val IvoryChassis = Color(0xFFF6F4EE)
    val AnodizedSilverLight = Color(0xFFF4F2ED)
    val MatteAluminum = Color(0xFFE2DFD8)
    val AluminumRing = Color(0xFFE8E5DE)
    val HardwareBorder = Color(0xFFDCD6CB)
    val OpticalBlack = Color(0xFF141517)
    val InkCharcoal = Color(0xFF161618)
    val DarkKeycap = Color(0xFF1E1F22)
    val InkMuted = Color(0xFF6E6A63)
    val WarmShadow = Color(0xFF6D5840)

    // 多巴胺高定实体器物色
    val ElectricOrange = Color(0xFFFF4F17)
    val ElectricOrangeDeep = Color(0xFFE03A08)
    val ElectricOrangeWall = Color(0xFFB62D04)
    val ElectricOrangeSoft = Color(0xFFFFEFEA)

    val KleinBlue = Color(0xFF2563EB)
    val KleinBlueDeep = Color(0xFF1D4ED8)
    val KleinBlueSoft = Color(0xFFEDF3FF)

    val SunflowerYellow = Color(0xFFFFB703)
    val SunflowerBright = Color(0xFFFFD166)
    val SunflowerDeep = Color(0xFFD98A00)
    val SunflowerWall = Color(0xFFC67A00)
    val TangerineWheel = Color(0xFFE69517)

    // 薄荷绿陶瓷键帽色
    val MintKeycapTop = Color(0xFF10B981)
    val MintKeycapHighlight = Color(0xFF34D399)
    val MintKeycapWall = Color(0xFF067A54)

    // 棉纸相纸材质
    val CottonPaper = Color(0xFFFFFEFB)
    val CottonPaperEdge = Color(0xFFE7E2D8)

    // 兼容语义色槽（统一映射至极净画廊克制体系）
    val StudioCream = PorcelainWhite
    val SunlitIvory = WarmLinen
    val AlmondWood = MatteAluminum
    val PeachGlow = Color(0xFFFFF2E6)
    val AnodizedCream = AnodizedSilverLight
    val InkNavy = InkCharcoal

    val MintEmerald = Color(0xFF10B981)
    val MintJade = Color(0xFF2EC4B6)
    val MintLight = Color(0xFF34D399)
    val MintSoft = Color(0xFFE6F7F4)
    val CoralCandy = Color(0xFFFF6B8B)
    val CoralSoft = Color(0xFFFFEEF2)

    val WalnutDeep = PorcelainWhite
    val WalnutMid = WarmLinen
    val WalnutWarm = MatteAluminum

    val BrassBright = SunflowerBright
    val BrassMid = SunflowerYellow
    val BrassDark = InkCharcoal

    val ObsidianChassis = AnodizedSilverLight
    val GunmetalSurface = MatteAluminum
    val AmberWheel = TangerineWheel
    val AmberWheelDark = Color(0xFFC2780A)

    val VelvetDeep = PureGalleryWhite
    val VelvetRecess = TrayRecess
    val DarkroomRed = ElectricOrange

    val WarmIvory = InkCharcoal
    val WarmIvoryMuted = InkMuted
}

private val LifeGalleryColorScheme = lightColorScheme(
    primary = LifeColors.ElectricOrange,
    onPrimary = Color.White,
    secondary = LifeColors.InkCharcoal,
    onSecondary = Color.White,
    tertiary = LifeColors.KleinBlue,
    onTertiary = Color.White,
    background = LifeColors.PorcelainWhite,
    onBackground = LifeColors.InkCharcoal,
    surface = LifeColors.PureGalleryWhite,
    onSurface = LifeColors.InkCharcoal,
    surfaceVariant = LifeColors.WarmLinen,
    onSurfaceVariant = LifeColors.InkMuted,
)

val LifeCameraTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = LifeFonts.ModernSans,
        fontWeight = FontWeight.Bold,
        fontSize = 30.sp,
        letterSpacing = 0.4.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = LifeFonts.ModernSans,
        fontWeight = FontWeight.Bold,
        fontSize = 23.sp,
        letterSpacing = 0.6.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = LifeFonts.ModernSans,
        fontWeight = FontWeight.SemiBold,
        fontSize = 17.sp,
        letterSpacing = 0.4.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = LifeFonts.ModernSans,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = LifeFonts.ModernSans,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = LifeFonts.ModernSans,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        letterSpacing = 0.4.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = LifeFonts.TechMono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.6.sp,
    ),
)

@Composable
fun LifeCameraTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LifeGalleryColorScheme,
        typography = LifeCameraTypography,
        content = content,
    )
}
