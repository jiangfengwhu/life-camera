package com.lifecamera.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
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
 * 劳斯莱斯星空顶（Rolls-Royce Starlight Headliner）旗舰纯黑暗色色板：
 * - 极深纯黑 / 黑曜石基底（#010102 → #040407）与克制炭黑玻璃面板（#0B0B0F / #101116）
 * - 高对比度清晰星光文字（主标题星光白 #F6F7FB，次级银灰 #A5AEBE）
 * - 点缀活力电光珊瑚橙（#FF6B3D）与星光薄荷青（#4BE3C1），与朱红 Pico Cam 及黑曜石专业相机天然融合
 */
object LifeColors {
    // 劳斯莱斯星空顶核心纯黑 / 黑曜石暗色体系
    val StarlightVoid = Color(0xFF010102)
    val StarlightMidnight = Color(0xFF040407)
    val StarlightSurface = Color(0xFF0B0B0F)
    val StarlightCard = Color(0xFF101116)
    val StarlightElevated = Color(0xFF16171E)
    val StarlightBorder = Color(0xFF23252E)
    val StarlightHairline = Color(0xFF1B1D24)
    val StarlightWhite = Color(0xFFF6F7FB)
    val StarlightBody = Color(0xFFD6DAE2)
    val StarlightSilver = Color(0xFFA5AEBE)
    val StarlightMuted = ContrastTypographyContract.GalleryTextMuted
    val StarlightCoral = Color(0xFFFF6B3D)
    val StarlightMint = Color(0xFF4BE3C1)
    val StarlightWarmStar = Color(0xFFFFF9EE)
    val StarlightIceBlue = Color(0xFFEEF4FF)
    val StarlightChampagne = Color(0xFFF6DFB0)

    // 保留旧语义槽位以保持全仓组件兼容
    val StudioSunCream = Color(0xFFFFF5E6)
    val StudioWarmApricot = Color(0xFFFBEAD2)
    val StudioWarmHoney = Color(0xFFF2D8B5)
    val CeramicShell = StarlightSurface
    val MuseumTrayStone = StarlightMidnight
    val MuseumWellBoard = StarlightVoid
    val PorcelainWhite = StarlightVoid
    val WarmLinen = StarlightMidnight
    val PureGalleryWhite = StarlightSurface
    val StoneHairline = StarlightBorder
    val DockHairline = StarlightHairline
    val TrayRecess = StarlightVoid

    // 精密 CNC 硬件与暗色光学材质
    val IvoryChassis = Color(0xFFF6F4EE)
    val AnodizedSilverLight = Color(0xFFF4F2ED)
    val MatteAluminum = Color(0xFFE2DFD8)
    val AluminumRing = Color(0xFFE8E5DE)
    val HardwareBorder = StarlightBorder
    val OpticalBlack = Color(0xFF141517)
    val InkCharcoal = StarlightWhite
    val DarkKeycap = Color(0xFF1E2434)
    val InkMuted = StarlightSilver
    val WarmShadow = Color(0xFF02040A)

    // 多巴胺高定实体器物色
    val ElectricOrange = Color(0xFFFF6B3D)
    val ElectricOrangeDeep = Color(0xFFE04819)
    val ElectricOrangeWall = Color(0xFFB62D04)
    val ElectricOrangeSoft = Color(0xFF2B1815)

    val KleinBlue = Color(0xFF2563EB)
    val KleinBlueDeep = Color(0xFF1D4ED8)
    val KleinBlueSoft = Color(0xFF14213D)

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

    // 兼容语义色槽
    val StudioCream = StarlightVoid
    val SunlitIvory = StarlightMidnight
    val AlmondWood = StarlightElevated
    val PeachGlow = Color(0xFF1E1A22)
    val AnodizedCream = StarlightSurface
    val InkNavy = StarlightWhite

    val MintEmerald = Color(0xFF10B981)
    val MintJade = StarlightMint
    val MintLight = Color(0xFF4BE3C1)
    val MintSoft = Color(0xFF112627)
    val CoralCandy = Color(0xFFFF6B8B)
    val CoralSoft = Color(0xFF2A1822)

    val WalnutDeep = StarlightVoid
    val WalnutMid = StarlightMidnight
    val WalnutWarm = StarlightSurface

    val BrassBright = SunflowerBright
    val BrassMid = SunflowerYellow
    val BrassDark = StarlightWhite

    val ObsidianChassis = StarlightSurface
    val GunmetalSurface = StarlightElevated
    val AmberWheel = TangerineWheel
    val AmberWheelDark = Color(0xFFC2780A)

    val VelvetDeep = StarlightVoid
    val VelvetRecess = StarlightMidnight
    val DarkroomRed = ElectricOrange

    val WarmIvory = StarlightWhite
    val WarmIvoryMuted = StarlightSilver
}

private val LifeStarlightColorScheme = darkColorScheme(
    primary = LifeColors.StarlightCoral,
    onPrimary = Color.White,
    secondary = LifeColors.StarlightMint,
    onSecondary = LifeColors.StarlightVoid,
    tertiary = LifeColors.StarlightChampagne,
    onTertiary = LifeColors.StarlightVoid,
    background = LifeColors.StarlightVoid,
    onBackground = LifeColors.StarlightWhite,
    surface = LifeColors.StarlightSurface,
    onSurface = LifeColors.StarlightWhite,
    surfaceVariant = LifeColors.StarlightMidnight,
    onSurfaceVariant = LifeColors.StarlightSilver,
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
        colorScheme = LifeStarlightColorScheme,
        typography = LifeCameraTypography,
        content = content,
    )
}
