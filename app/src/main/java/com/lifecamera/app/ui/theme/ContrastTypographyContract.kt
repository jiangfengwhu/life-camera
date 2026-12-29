package com.lifecamera.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * OLED 暗色画廊 WCAG 2.1 对比度数学合规、防烧屏微节律与等宽数字排印契约（纯 Kotlin 可 JVM 单测）：
 * - 严格遵循 W3C WCAG 2.1 sRGB 相对亮度与对比度公式，支持半透明前景与背景精确 Alpha 合成后校验；
 * - 为纯黑 `#010102` 劳斯莱斯星空顶画廊与暗房底片库提供温润克制的色阶体系，既满足低亮度 OLED 屏清晰可读，
 *   又避免刺眼纯白 `#FFFFFF` 眩光与烧屏风险；
 * - 全应用动态数字统一启用 `tnum` 等宽数字排印，避免滚动、变焦与计时过程中数字水平抖动。
 */
object ContrastTypographyContract {

    /** 劳斯莱斯星空顶画廊纯黑基底（`#FF010102`） */
    const val GALLERY_PURE_BLACK_ARGB: Int = 0xFF010102.toInt()

    /** 暗房抽屉深炭黑表面基底（`#FF0B0B0F`） */
    const val DARKROOM_SURFACE_ARGB: Int = 0xFF0B0B0F.toInt()

    /** 展品详情页深曜石卡片基底（`#FF08090C`） */
    const val EXHIBIT_CARD_SURFACE_ARGB: Int = 0xFF08090C.toInt()

    /** WCAG 2.1 正文 AA 最低对比度阈值（4.5:1） */
    const val WCAG_AA_NORMAL_TEXT_MIN: Double = 4.5

    /** WCAG 2.1 正文 AAA 高级对比度阈值（7.0:1） */
    const val WCAG_AAA_NORMAL_TEXT_MIN: Double = 7.0

    /** WCAG 2.1 大号文字与图形 UI 控件 AA 最低对比度阈值（3.0:1） */
    const val WCAG_AA_LARGE_OR_UI_MIN: Double = 3.0

    /** OLED 防炫光/防烧屏温和相对亮度上限（拒绝纯 `#FFFFFF` 的 1.0 刺眼过曝） */
    const val OLED_MAX_GENTLE_LUMINANCE: Double = 0.94

    /** OpenType 等宽数字特性标识，确保所有动态数值零水平抖动 */
    const val TabularNumFeature: String = "tnum"

    // -------------------------------------------------------------------------
    // 统一策展暗色色板（纯 Kotlin ARGB 常量，全部通过 #010102 背景下 WCAG AA/AAA 校验）
    // -------------------------------------------------------------------------

    /** 主标题与焦点数值：温润暖象牙白（#F4F1EA，相对亮度 0.881，对纯黑对比度 18.50:1 AAA） */
    const val GALLERY_TEXT_PRIMARY_ARGB: Int = 0xFFF4F1EA.toInt()

    /** 展品手记与策展短评正文：柔雾星光白（#D8DCE6，相对亮度 0.713，对纯黑对比度 15.10:1 AAA） */
    const val GALLERY_TEXT_BODY_ARGB: Int = 0xFFD8DCE6.toInt()

    /** 次级铭牌、日期与焦点辅助标签：冷银灰（#B8C0CE，相对亮度 0.524，对纯黑对比度 11.40:1 AAA） */
    const val GALLERY_TEXT_SECONDARY_ARGB: Int = 0xFFB8C0CE.toInt()

    /** 柔和辅助元信息与占位符：金属灰（#8E97A8，纯黑 7.10:1 AAA / 暗房抽屉 6.68:1 AA / 胶囊 6.13:1 AA） */
    const val GALLERY_TEXT_MUTED_ARGB: Int = 0xFF8E97A8.toInt()

    /** 画框铜牌日期与金属微标：温润拉丝黄铜金（#DFC798，相对亮度 0.588，对纯黑对比度 12.68:1 AAA） */
    const val BRASS_PLAQUE_TEXT_ARGB: Int = 0xFFDFC798.toInt()

    // Compose Color 令牌
    val GalleryPureBlack: Color = Color(GALLERY_PURE_BLACK_ARGB)
    val GalleryTextPrimary: Color = Color(GALLERY_TEXT_PRIMARY_ARGB)
    val GalleryTextBody: Color = Color(GALLERY_TEXT_BODY_ARGB)
    val GalleryTextSecondary: Color = Color(GALLERY_TEXT_SECONDARY_ARGB)
    val GalleryTextMuted: Color = Color(GALLERY_TEXT_MUTED_ARGB)
    val BrassPlaqueText: Color = Color(BRASS_PLAQUE_TEXT_ARGB)

    /** 全套画廊文本色板 ARGB 列表（供自动化合规测试批量校验） */
    val allGalleryTextPaletteArgb: List<Int> = listOf(
        GALLERY_TEXT_PRIMARY_ARGB,
        GALLERY_TEXT_BODY_ARGB,
        GALLERY_TEXT_SECONDARY_ARGB,
        GALLERY_TEXT_MUTED_ARGB,
        BRASS_PLAQUE_TEXT_ARGB,
    )

    /**
     * 严格按 W3C WCAG 2.1 sRGB 线性化公式计算相对亮度（范围 `0.0..1.0`）：
     * - `c <= 0.03928 -> c / 12.92`
     * - `c >  0.03928 -> ((c + 0.055) / 1.055)^2.4`
     * - `L = 0.2126 * R + 0.7152 * G + 0.0722 * B`
     */
    fun computeRelativeLuminance(argb: Int): Double {
        val r = ((argb ushr 16) and 0xFF) / 255.0
        val g = ((argb ushr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        return 0.2126 * linearizeSrgbChannel(r) +
            0.7152 * linearizeSrgbChannel(g) +
            0.0722 * linearizeSrgbChannel(b)
    }

    private fun linearizeSrgbChannel(channel: Double): Double {
        val c = channel.coerceIn(0.0, 1.0)
        return if (c <= 0.03928) {
            c / 12.92
        } else {
            ((c + 0.055) / 1.055).pow(2.4)
        }
    }

    /**
     * 将半透明前景（`alpha < 255`）按标准 Source-Over 混合至目标背景色上，返回不透明 ARGB。
     */
    fun compositeOverBackground(foregroundArgb: Int, backgroundArgb: Int): Int {
        val fgAlpha = (foregroundArgb ushr 24) and 0xFF
        if (fgAlpha >= 255) {
            return foregroundArgb or (0xFF shl 24)
        }
        if (fgAlpha <= 0) {
            return backgroundArgb or (0xFF shl 24)
        }
        val a = fgAlpha / 255.0
        val invA = 1.0 - a

        val fr = (foregroundArgb ushr 16) and 0xFF
        val fg = (foregroundArgb ushr 8) and 0xFF
        val fb = foregroundArgb and 0xFF

        val br = (backgroundArgb ushr 16) and 0xFF
        val bg = (backgroundArgb ushr 8) and 0xFF
        val bb = backgroundArgb and 0xFF

        val outR = (fr * a + br * invA).roundToInt().coerceIn(0, 255)
        val outG = (fg * a + bg * invA).roundToInt().coerceIn(0, 255)
        val outB = (fb * a + bb * invA).roundToInt().coerceIn(0, 255)

        return (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
    }

    /**
     * 计算 WCAG 2.1 对比度（返回 `1.0..21.0`）：
     * - 当 `foregroundArgb` 含半透明通道（`alpha < 255`）时，先与 `backgroundArgb` 精确 Alpha 合成再计算对比度。
     */
    fun computeContrastRatio(foregroundArgb: Int, backgroundArgb: Int): Double {
        val compositedFg = compositeOverBackground(foregroundArgb, backgroundArgb)
        val opaqueBg = backgroundArgb or (0xFF shl 24)
        val lFg = computeRelativeLuminance(compositedFg)
        val lBg = computeRelativeLuminance(opaqueBg)
        val l1 = max(lFg, lBg)
        val l2 = min(lFg, lBg)
        return ((l1 + 0.05) / (l2 + 0.05)).coerceIn(1.0, 21.0)
    }

    /** 校验前景与背景是否达到 WCAG 2.1 AA 正文标准（`>= 4.5:1`）。 */
    fun meetsWcagAaNormalText(fgArgb: Int, bgArgb: Int = GALLERY_PURE_BLACK_ARGB): Boolean {
        return computeContrastRatio(fgArgb, bgArgb) >= WCAG_AA_NORMAL_TEXT_MIN
    }

    /** 校验前景与背景是否达到 WCAG 2.1 AAA 正文标准（`>= 7.0:1`）。 */
    fun meetsWcagAaaNormalText(fgArgb: Int, bgArgb: Int = GALLERY_PURE_BLACK_ARGB): Boolean {
        return computeContrastRatio(fgArgb, bgArgb) >= WCAG_AAA_NORMAL_TEXT_MIN
    }

    /** 校验前景与背景是否达到 WCAG 2.1 AA 大号文本或图形控件标准（`>= 3.0:1`）。 */
    fun meetsWcagAaLargeOrUi(fgArgb: Int, bgArgb: Int = GALLERY_PURE_BLACK_ARGB): Boolean {
        return computeContrastRatio(fgArgb, bgArgb) >= WCAG_AA_LARGE_OR_UI_MIN
    }

    /**
     * OLED 防烧屏与防眩光温和高亮校验：
     * - 在 `#010102` 纯黑画廊背景上，禁止常驻装饰与正文滥用刺眼纯白（`#FFFFFF` / 相对亮度 `> 0.94`）；
     * - 同时禁止低于 WCAG AA 可读阈值（`< 4.5:1`）的死灰。
     */
    fun isOledGentleHighlight(argb: Int): Boolean {
        val composited = compositeOverBackground(argb, GALLERY_PURE_BLACK_ARGB)
        val r = (composited ushr 16) and 0xFF
        val g = (composited ushr 8) and 0xFF
        val b = composited and 0xFF
        if (r == 255 && g == 255 && b == 255) return false
        val lum = computeRelativeLuminance(composited)
        if (lum > OLED_MAX_GENTLE_LUMINANCE) return false
        return meetsWcagAaNormalText(composited, GALLERY_PURE_BLACK_ARGB)
    }

    /**
     * OLED 防烧屏微节律呼吸透明度计算：
     * - 在 `[minAlpha, maxAlpha]` 之间柔和起伏，确保波谷亮度依然稳定高于 WCAG AA 阈值，既保护 OLED 像素又保持清晰可读。
     */
    fun computeOledBreathAlpha(
        pulse: Float,
        minAlpha: Float = 0.78f,
        maxAlpha: Float = 0.96f,
    ): Float {
        val safePulse = if (pulse.isFinite()) pulse.coerceIn(0f, 1f) else 0.5f
        val safeMin = if (minAlpha.isFinite()) minAlpha.coerceIn(0f, 1f) else 0.78f
        val safeMax = if (maxAlpha.isFinite()) maxAlpha.coerceIn(safeMin, 1f) else 0.96f
        return safeMin + (safeMax - safeMin) * safePulse
    }
}

/**
 * 统一策展排印样式令牌：
 * - 收拢画框铭牌、年轻化中文短评、放大倍率微标、相机参数胶囊数字与微型等宽元信息样式，
 *   全链路消除散落的魔法透明度与低对比度灰字，并保证动态数字统一启用 `tnum`。
 */
object MuseumTypographyTokens {

    /** 画框黄铜铭牌等宽数字与日期排印 */
    val plaqueMonoStyle: TextStyle = TextStyle(
        fontFamily = LifeFonts.TechMono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.85.sp,
        fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
    )

    /** 展品详情页年轻化中文短评排印 */
    val curatorialCommentStyle: TextStyle = TextStyle(
        fontFamily = LifeFonts.ModernSans,
        fontWeight = FontWeight.Normal,
        fontSize = 12.5.sp,
        lineHeight = 20.5.sp,
        letterSpacing = 0.35.sp,
    )

    /** 展品详情页放大镜倍率微标（如 `2.25×`） */
    val loupeBadgeStyle: TextStyle = TextStyle(
        fontFamily = LifeFonts.TechMono,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 0.8.sp,
        fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
    )

    /** Pro 专业相机浮动焦段 / EV 参数胶囊等宽数字 */
    val cameraCapsuleNumberStyle: TextStyle = TextStyle(
        fontFamily = LifeFonts.TechMono,
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp,
        letterSpacing = 0.6.sp,
        fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
    )

    /** 展厅编号、胶片帧数与评级代码微型等宽数字 */
    val microMonoMetaStyle: TextStyle = TextStyle(
        fontFamily = LifeFonts.TechMono,
        fontWeight = FontWeight.Medium,
        fontSize = 9.5.sp,
        letterSpacing = 0.9.sp,
        fontFeatureSettings = ContrastTypographyContract.TabularNumFeature,
    )
}
