package com.lifecamera.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lifecamera.app.R

/**
 * 字体家族体系：
 * - ModernSans: 清爽年轻的现代无衬线字体，用于全 App 主标题、按钮、手记与卡片排版
 * - DisplaySerif: 霞鹜文楷（保留兼容引用）
 * - TechMono: JetBrains Mono 可变字体（wght 100..800），用于相机变焦 `1.0×`、曝光 `EV +0.0`、日期钢印 `2026.12.28`
 */
object LifeFonts {
    val ModernSans: FontFamily = FontFamily.SansSerif

    val DisplaySerif: FontFamily = FontFamily(
        Font(R.font.lxgw_wenkai, FontWeight.Normal),
        Font(R.font.lxgw_wenkai, FontWeight.Medium),
        Font(R.font.lxgw_wenkai, FontWeight.SemiBold),
        Font(R.font.lxgw_wenkai, FontWeight.Bold),
    )

    @OptIn(ExperimentalTextApi::class)
    val TechMono: FontFamily = FontFamily(
        Font(
            resId = R.font.jetbrains_mono,
            weight = FontWeight.Normal,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(FontWeight.Normal.weight),
            ),
        ),
        Font(
            resId = R.font.jetbrains_mono,
            weight = FontWeight.Medium,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(FontWeight.Medium.weight),
            ),
        ),
        Font(
            resId = R.font.jetbrains_mono,
            weight = FontWeight.SemiBold,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(FontWeight.SemiBold.weight),
            ),
        ),
        Font(
            resId = R.font.jetbrains_mono,
            weight = FontWeight.Bold,
            variationSettings = FontVariation.Settings(
                FontVariation.weight(FontWeight.Bold.weight),
            ),
        ),
    )

    val Handwriting: FontFamily = FontFamily(
        Font(R.font.yozai_handwriting, FontWeight.Normal),
        Font(R.font.yozai_handwriting, FontWeight.Medium),
        Font(R.font.yozai_handwriting, FontWeight.SemiBold),
        Font(R.font.yozai_handwriting, FontWeight.Bold),
    )
}

/**
 * 「像诉」轻盈明快暖奶油 · 韩系精致（Seongsu / Hannam）设计色板：
 * - 基底：暖奶油微水泥（#FAF7F2）、纯奶油纸白（#FFFDF9）、半透明亚克力白（rgba(255,253,249,0.86)）
 * - 元气点缀：奶黄（#FFE066）、柔和珊瑚橘（#FF7E6B）、克莱因/晴空蓝（#4A8CFF）、薄荷绿（#5CE1B8）、拉丝银（#E5E7EB）
 * - 墨水与边界：暖石墨深灰主墨（#1F1D1B）、温柔暖灰次墨（#6E6862）、浅奶油细线（#EAE3D7）
 */
object XiangsuChicPalette {
    // 首尔圣水洞暖香草奶油基底体系（#FBF8F1 -> #F5EFE4）
    val WarmCreamWall = Color(0xFFFBF8F1)
    val WarmCreamPaper = Color(0xFFFAF7F2)
    val WarmCreamMid = Color(0xFFF5EFE4)
    val PureCream = Color(0xFFFFFDF9)
    val SoftButterCream = Color(0xFFF9F4EA)
    val FrostedAcrylicWhite = Color(0xE6FFFDF9) // rgba(255, 253, 249, 0.90)
    val FrostedAcrylicElevated = Color(0xF2FFFDF9) // rgba(255, 253, 249, 0.95)
    val FrostedAcrylicCard = Color(0xFAFFFDF9)

    // 柔和轮廓与分界
    val CreamHairline = Color(0xFFEBE4D8)
    val CreamBorder = Color(0xFFE4DCCE)
    val WarmSandRecess = Color(0xFFF2ECE1)

    // 暖石墨墨水与高可读文字
    val WarmGraphite = Color(0xFF1F1D1B)
    val WarmGraphiteBody = Color(0xFF3E3A36)
    val WarmGraphiteMuted = Color(0xFF6E6862)
    val WarmGraphiteSubtle = Color(0xFF9A9289)

    // 韩系多巴胺糖果元气点缀色（黄油黄 / 软珊瑚 / 晴空蓝 / 薄荷绿）
    val ButterYellow = Color(0xFFFFDF6B)
    val ButterYellowSoft = Color(0xFFFFF6D1)
    val ButterYellowDeep = Color(0xFFE5B82A)

    val SoftCoral = Color(0xFFFF7D6B)
    val SoftCoralDeep = Color(0xFFE85E4B)
    val SoftCoralSoft = Color(0xFFFFECE8)

    val SkyKleinBlue = Color(0xFF569BFF)
    val SkyKleinBlueDeep = Color(0xFF2D6FE6)
    val SkyKleinBlueSoft = Color(0xFFEAF2FF)

    val MintFresh = Color(0xFF65DFB8)
    val MintFreshDeep = Color(0xFF2AB88D)
    val MintFreshSoft = Color(0xFFE6FAF3)

    // 首尔潮流实体载体专属材质令牌（和纸胶带 / 磨砂亚克力 / 糖果奶油搪瓷）
    val WashiButterTape = Color(0xBAFFE27A)
    val WashiMintTape = Color(0xB58EE8CA)
    val WashiCoralTape = Color(0xB5FF9E8D)
    val WashiSkyTape = Color(0xB58AC0FF)

    val AcrylicFrostBase = Color(0xCCF7F9FC)
    val AcrylicSpecularRim = Color(0xF5FFFFFF)
    val AcrylicPinSilver = Color(0xFFD5DAE3)
    val AcrylicPinCore = Color(0xFFF4F6FA)

    val EnamelButterGlaze = Color(0xFFFFEEAE)
    val EnamelPeachGlaze = Color(0xFFFFDCD3)
    val EnamelRimHighlight = Color(0xF2FFFFFF)

    // 精工硬件金属（拉丝银 / 奶油阳极铝）
    val BrushedSilver = Color(0xFFE5E7EB)
    val BrushedSilverBright = Color(0xFFF4F5F7)
    val BrushedSilverMid = Color(0xFFD5D8DF)
    val BrushedSilverDark = Color(0xFFB8BDC7)
    val CreamAnodizedChassis = Color(0xFFF6F2EA)

    // 午后自然光轻盈暖灰悬浮投影基色
    val AiryWarmShadow = Color(0xFF7B6F63)
}

/**
 * 兼容旧引用槽位的全仓色板（保留原有常量名，底色与点缀保持平滑兼容）。
 */
object LifeColors {
    // 兼容旧星空/暗色语义槽位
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
    val StarlightCoral = XiangsuChicPalette.SoftCoral
    val StarlightMint = XiangsuChicPalette.MintFresh
    val StarlightWarmStar = Color(0xFFFFF9EE)
    val StarlightIceBlue = Color(0xFFEEF4FF)
    val StarlightChampagne = XiangsuChicPalette.ButterYellow

    // 保留旧语义槽位以保持全仓组件兼容
    val StudioSunCream = XiangsuChicPalette.WarmCreamWall
    val StudioWarmApricot = XiangsuChicPalette.WarmCreamMid
    val StudioWarmHoney = XiangsuChicPalette.ButterYellowSoft
    val CeramicShell = XiangsuChicPalette.PureCream
    val MuseumTrayStone = XiangsuChicPalette.WarmCreamMid
    val MuseumWellBoard = XiangsuChicPalette.WarmCreamWall
    val PorcelainWhite = XiangsuChicPalette.PureCream
    val WarmLinen = XiangsuChicPalette.WarmCreamMid
    val PureGalleryWhite = XiangsuChicPalette.PureCream
    val StoneHairline = XiangsuChicPalette.CreamBorder
    val DockHairline = XiangsuChicPalette.CreamHairline
    val TrayRecess = XiangsuChicPalette.WarmSandRecess

    // 精密 CNC 硬件与浅色光学材质
    val IvoryChassis = XiangsuChicPalette.CreamAnodizedChassis
    val AnodizedSilverLight = XiangsuChicPalette.BrushedSilverBright
    val MatteAluminum = XiangsuChicPalette.BrushedSilver
    val AluminumRing = XiangsuChicPalette.BrushedSilverMid
    val HardwareBorder = XiangsuChicPalette.CreamBorder
    val OpticalBlack = Color(0xFF141517)
    val InkCharcoal = XiangsuChicPalette.WarmGraphite
    val DarkKeycap = Color(0xFF1E2434)
    val InkMuted = XiangsuChicPalette.WarmGraphiteMuted
    val WarmShadow = XiangsuChicPalette.AiryWarmShadow

    // 多巴胺高定实体器物色
    val ElectricOrange = XiangsuChicPalette.SoftCoral
    val ElectricOrangeDeep = XiangsuChicPalette.SoftCoralDeep
    val ElectricOrangeWall = Color(0xFFC94632)
    val ElectricOrangeSoft = XiangsuChicPalette.SoftCoralSoft

    val KleinBlue = XiangsuChicPalette.SkyKleinBlue
    val KleinBlueDeep = XiangsuChicPalette.SkyKleinBlueDeep
    val KleinBlueSoft = XiangsuChicPalette.SkyKleinBlueSoft

    val SunflowerYellow = XiangsuChicPalette.ButterYellow
    val SunflowerBright = Color(0xFFFFEA8A)
    val SunflowerDeep = XiangsuChicPalette.ButterYellowDeep
    val SunflowerWall = Color(0xFFCBA01E)
    val TangerineWheel = Color(0xFFF09D38)

    // 薄荷绿陶瓷键帽色
    val MintKeycapTop = XiangsuChicPalette.MintFresh
    val MintKeycapHighlight = Color(0xFF7BEBC9)
    val MintKeycapWall = XiangsuChicPalette.MintFreshDeep

    // 棉纸相纸材质
    val CottonPaper = XiangsuChicPalette.PureCream
    val CottonPaperEdge = XiangsuChicPalette.CreamHairline

    // 兼容语义色槽
    val StudioCream = XiangsuChicPalette.WarmCreamWall
    val SunlitIvory = XiangsuChicPalette.PureCream
    val AlmondWood = XiangsuChicPalette.WarmCreamMid
    val PeachGlow = XiangsuChicPalette.SoftCoralSoft
    val AnodizedCream = XiangsuChicPalette.CreamAnodizedChassis
    val InkNavy = XiangsuChicPalette.WarmGraphite

    val MintEmerald = XiangsuChicPalette.MintFreshDeep
    val MintJade = XiangsuChicPalette.MintFresh
    val MintLight = Color(0xFF7BEBC9)
    val MintSoft = XiangsuChicPalette.MintFreshSoft
    val CoralCandy = XiangsuChicPalette.SoftCoral
    val CoralSoft = XiangsuChicPalette.SoftCoralSoft

    val WalnutDeep = XiangsuChicPalette.WarmCreamWall
    val WalnutMid = XiangsuChicPalette.WarmCreamMid
    val WalnutWarm = XiangsuChicPalette.PureCream

    val BrassBright = XiangsuChicPalette.ButterYellow
    val BrassMid = XiangsuChicPalette.ButterYellowDeep
    val BrassDark = XiangsuChicPalette.WarmGraphite

    val ObsidianChassis = XiangsuChicPalette.CreamAnodizedChassis
    val GunmetalSurface = XiangsuChicPalette.BrushedSilver
    val AmberWheel = TangerineWheel
    val AmberWheelDark = Color(0xFFC2780A)

    val VelvetDeep = XiangsuChicPalette.WarmCreamWall
    val VelvetRecess = XiangsuChicPalette.WarmCreamMid
    val DarkroomRed = XiangsuChicPalette.SoftCoral

    val WarmIvory = XiangsuChicPalette.PureCream
    val WarmIvoryMuted = XiangsuChicPalette.WarmGraphiteMuted
}

private val XiangsuCreamLightColorScheme = lightColorScheme(
    primary = XiangsuChicPalette.SoftCoral,
    onPrimary = Color.White,
    primaryContainer = XiangsuChicPalette.SoftCoralSoft,
    onPrimaryContainer = XiangsuChicPalette.WarmGraphite,
    secondary = XiangsuChicPalette.SkyKleinBlue,
    onSecondary = Color.White,
    secondaryContainer = XiangsuChicPalette.SkyKleinBlueSoft,
    onSecondaryContainer = XiangsuChicPalette.WarmGraphite,
    tertiary = XiangsuChicPalette.ButterYellow,
    onTertiary = XiangsuChicPalette.WarmGraphite,
    tertiaryContainer = XiangsuChicPalette.ButterYellowSoft,
    onTertiaryContainer = XiangsuChicPalette.WarmGraphite,
    background = XiangsuChicPalette.WarmCreamWall,
    onBackground = XiangsuChicPalette.WarmGraphite,
    surface = XiangsuChicPalette.PureCream,
    onSurface = XiangsuChicPalette.WarmGraphite,
    surfaceVariant = XiangsuChicPalette.WarmCreamMid,
    onSurfaceVariant = XiangsuChicPalette.WarmGraphiteMuted,
    outline = XiangsuChicPalette.CreamBorder,
    outlineVariant = XiangsuChicPalette.CreamHairline,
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
        colorScheme = XiangsuCreamLightColorScheme,
        typography = LifeCameraTypography,
        content = content,
    )
}
