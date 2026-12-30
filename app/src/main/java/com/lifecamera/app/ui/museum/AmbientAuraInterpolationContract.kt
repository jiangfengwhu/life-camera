package com.lifecamera.app.ui.museum

import androidx.compose.ui.graphics.Color
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PhotoAmbientColorExtractor
import com.lifecamera.app.data.PhotoAmbientPalette
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cbrt
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 不可变三点氛围色板（主氛围色 + 辅助光色 + 暖暗点缀反光色，均采用 32-bit ARGB 编码）。
 * 纯 Kotlin 不可变值模型，便于在 JVM 单元测试与 120fps 渲染管线中零副作用复用。
 */
data class AmbientAuraPalette(
    val primaryArgb: Int,
    val secondaryArgb: Int,
    val accentArgb: Int,
) {
    val primaryColor: Color get() = Color(primaryArgb)
    val secondaryColor: Color get() = Color(secondaryArgb)
    val accentColor: Color get() = Color(accentArgb)
}

/**
 * 3D 照片卡组实时拖拽氛围光插值帧结果：
 * - [palette]：经 OKLab 感知均匀插值与 OLED 安全钳制后的三点氛围色板；
 * - [parallaxShiftX]：随横向拖拽进度与方向联动的克制水平视差偏移（严格钳位至 `±0.14f`）；
 * - [breathingIntensity]：随拖拽进度柔和起伏的有机氛围光微呼吸强度。
 */
data class BlendedAuraFrame(
    val palette: AmbientAuraPalette,
    val parallaxShiftX: Float,
    val breathingIntensity: Float,
)

/**
 * OKLab 感知均匀色空间坐标（Björn Ottosson 标准定义）：
 * - [l]：感知明度 `0..1`
 * - [a]：绿-红感知色度轴
 * - [b]：蓝-黄感知色度轴
 */
data class OklabColor(
    val l: Float,
    val a: Float,
    val b: Float,
)

/**
 * 3D 扇形照片卡组当前焦点与目标邻卡氛围色板解析结果。
 */
data class AdjacentAuraPalettePair(
    val currentPalette: AmbientAuraPalette,
    val neighborPalette: AmbientAuraPalette,
    val dragProgressFraction: Float,
    val dragDirectionSign: Float,
    val currentIndex: Int,
    val neighborIndex: Int,
)

/**
 * 基于 OKLab 感知均匀色空间的首页 3D 照片卡组实时拖拽氛围光插值契约（纯 Kotlin，可 100% JVM 单元测试）：
 * - 对标 Apple Music 动态流体氛围光、Cosmos 与劳斯莱斯星空顶的环境色散物理：
 *   1. 通过精确的 `sRGB <-> Linear RGB <-> OKLab` 转换与保纯度最短色相弧插值，使互补色（如暖琥珀 ↔ 钴蓝、
 *      品红 ↔ 翡翠绿）过渡始终保持高明度与通透纯度，彻底消除直接 sRGB 线性插值发灰发暗的“泥色中点”；
 *   2. 输出端沿用 `PhotoAmbientColorExtractor` 的 OLED 防泛白与抗脏色理念，封顶最大亮度与饱和度，
 *      确保氛围光克制深邃、绝不抢占 `#010102` 纯黑劳斯莱斯星空顶的静谧感；
 *   3. 实时联动输出平滑视差偏移 `parallaxShiftX`（`±0.14f` 钳位）与微呼吸强度，全面防御 `NaN`/`Infinity`/越界与空色板。
 */
object AmbientAuraInterpolationContract {

    /** 拖拽联动水平视差偏移绝对值上限（克制不眩晕） */
    const val MAX_PARALLAX_SHIFT_X: Float = 0.14f

    /** 静止态默认氛围光强度（与首页 3D 卡组基线一致） */
    const val BASE_BREATHING_INTENSITY: Float = 0.88f

    /** 空态展厅默认深邃星海微光强度 */
    const val EMPTY_GALLERY_BREATHING_INTENSITY: Float = 0.48f

    /** 拖拽过渡中段呼吸增强幅度与强度上限 */
    const val DRAG_BREATHING_BOOST: Float = 0.10f
    const val MAX_BREATHING_INTENSITY: Float = 1.05f

    /** OLED 防泛白与抗脏色安全上限（与 PhotoAmbientColorExtractor 协同守护纯黑星空顶） */
    const val PRIMARY_MAX_LUMA: Float = PhotoAmbientColorExtractor.PRIMARY_MAX_LUMA
    const val SECONDARY_MAX_LUMA: Float = PhotoAmbientColorExtractor.SECONDARY_MAX_LUMA
    const val ACCENT_MAX_LUMA: Float = 0.58f
    const val MAX_AURA_SATURATION: Float = PhotoAmbientColorExtractor.MAX_AURA_SATURATION

    /** 空态展厅 / 未命中缓存时的星海默认深邃夜色三点氛围色板 */
    val FALLBACK_PALETTE: AmbientAuraPalette = fromPhotoAmbientPalette(PhotoAmbientColorExtractor.FALLBACK_PALETTE)

    private const val POLAR_CHROMA_LOW_THRESHOLD: Double = 0.008
    private const val POLAR_CHROMA_HIGH_THRESHOLD: Double = 0.030

    /**
     * 将 [PhotoAmbientPalette] 转换为纯 ARGB 编码的 [AmbientAuraPalette]（零 Android Runtime 依赖）。
     */
    fun fromPhotoAmbientPalette(palette: PhotoAmbientPalette): AmbientAuraPalette =
        AmbientAuraPalette(
            primaryArgb = composeColorToArgb(palette.primaryColor),
            secondaryArgb = composeColorToArgb(palette.secondaryColor),
            accentArgb = composeColorToArgb(palette.accentGlowColor),
        )

    /**
     * IEC 61966-2-1 标准 sRGB 分量 `[0, 1]` -> Linear RGB `[0, 1]`。
     */
    fun srgbChannelToLinear(channel: Float): Float {
        if (!channel.isFinite()) return 0f
        val c = channel.coerceIn(0f, 1f).toDouble()
        return if (c <= 0.04045) {
            (c / 12.92).toFloat()
        } else {
            ((c + 0.055) / 1.055).pow(2.4).toFloat()
        }
    }

    /**
     * IEC 61966-2-1 标准 Linear RGB `[0, 1]` -> sRGB 分量 `[0, 1]`。
     */
    fun linearChannelToSrgb(channel: Float): Float {
        if (!channel.isFinite()) return 0f
        val c = channel.coerceIn(0f, 1f).toDouble()
        return if (c <= 0.0031308) {
            (c * 12.92).toFloat()
        } else {
            (1.055 * c.pow(1.0 / 2.4) - 0.055).toFloat().coerceIn(0f, 1f)
        }
    }

    /**
     * 将 32-bit sRGB ARGB 转换为 OKLab 感知均匀色空间坐标。
     */
    fun argbToOklab(argb: Int): OklabColor {
        val sr = ((argb ushr 16) and 0xFF) / 255.0
        val sg = ((argb ushr 8) and 0xFF) / 255.0
        val sb = (argb and 0xFF) / 255.0

        val r = srgbToLinearDouble(sr)
        val g = srgbToLinearDouble(sg)
        val b = srgbToLinearDouble(sb)

        val l = 0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b
        val m = 0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b
        val s = 0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b

        val lRoot = cbrt(l)
        val mRoot = cbrt(m)
        val sRoot = cbrt(s)

        val okL = 0.2104542553 * lRoot + 0.7936177850 * mRoot - 0.0040720468 * sRoot
        val okA = 1.9779984951 * lRoot - 2.4285922050 * mRoot + 0.4505937099 * sRoot
        val okB = 0.0259040371 * lRoot + 0.7827717662 * mRoot - 0.8086757660 * sRoot

        return OklabColor(okL.toFloat(), okA.toFloat(), okB.toFloat())
    }

    /**
     * 将 OKLab 坐标安全映射回 32-bit sRGB ARGB：
     * 若中间插值色略微越出 sRGB 色域，采用保明度/保色相的柔和色度二分收敛（8 步零堆分配），避免生硬截断偏色。
     */
    fun oklabToArgb(oklab: OklabColor, alpha: Int = 0xFF): Int {
        val safeL = if (oklab.l.isFinite()) oklab.l.toDouble().coerceIn(0.0, 1.0) else 0.0
        val safeA = if (oklab.a.isFinite()) oklab.a.toDouble() else 0.0
        val safeB = if (oklab.b.isFinite()) oklab.b.toDouble() else 0.0
        return oklabDoublesToArgb(safeL, safeA, safeB, alpha.coerceIn(0, 255))
    }

    /**
     * 基于 OKLab 感知均匀色空间的颜色插值（纯原始数值运算，零堆分配）：
     * - `fraction <= 0f` 或非有限值时精确返回 `fromArgb`；
     * - `fraction >= 1f` 时精确返回 `toArgb`；
     * - `0f < fraction < 1f` 时，对高彩度端点自动沿最短色相弧保纯度过渡，对近中性灰端点平滑退回笛卡尔 OKLab，
     *   既避免互补色过渡发灰发暗的“泥色中点”，又杜绝灰阶色相抖动。
     */
    fun lerpColorOklab(fromArgb: Int, toArgb: Int, fraction: Float): Int {
        if (!fraction.isFinite() || fraction <= 0f) return fromArgb
        if (fraction >= 1f) return toArgb
        if (fromArgb == toArgb) return fromArgb

        val t = fraction.toDouble()

        val a1Alpha = (fromArgb ushr 24) and 0xFF
        val a2Alpha = (toArgb ushr 24) and 0xFF
        val outAlpha = (a1Alpha + (a2Alpha - a1Alpha) * t).roundToInt().coerceIn(0, 255)

        val r1 = srgbToLinearDouble(((fromArgb ushr 16) and 0xFF) / 255.0)
        val g1 = srgbToLinearDouble(((fromArgb ushr 8) and 0xFF) / 255.0)
        val b1 = srgbToLinearDouble((fromArgb and 0xFF) / 255.0)

        val l1Root = cbrt(0.4122214708 * r1 + 0.5363325363 * g1 + 0.0514459929 * b1)
        val m1Root = cbrt(0.2119034982 * r1 + 0.6806995451 * g1 + 0.1073969566 * b1)
        val s1Root = cbrt(0.0883024619 * r1 + 0.2817188376 * g1 + 0.6299787005 * b1)

        val okL1 = 0.2104542553 * l1Root + 0.7936177850 * m1Root - 0.0040720468 * s1Root
        val okA1 = 1.9779984951 * l1Root - 2.4285922050 * m1Root + 0.4505937099 * s1Root
        val okB1 = 0.0259040371 * l1Root + 0.7827717662 * m1Root - 0.8086757660 * s1Root

        val r2 = srgbToLinearDouble(((toArgb ushr 16) and 0xFF) / 255.0)
        val g2 = srgbToLinearDouble(((toArgb ushr 8) and 0xFF) / 255.0)
        val b2 = srgbToLinearDouble((toArgb and 0xFF) / 255.0)

        val l2Root = cbrt(0.4122214708 * r2 + 0.5363325363 * g2 + 0.0514459929 * b2)
        val m2Root = cbrt(0.2119034982 * r2 + 0.6806995451 * g2 + 0.1073969566 * b2)
        val s2Root = cbrt(0.0883024619 * r2 + 0.2817188376 * g2 + 0.6299787005 * b2)

        val okL2 = 0.2104542553 * l2Root + 0.7936177850 * m2Root - 0.0040720468 * s2Root
        val okA2 = 1.9779984951 * l2Root - 2.4285922050 * m2Root + 0.4505937099 * s2Root
        val okB2 = 0.0259040371 * l2Root + 0.7827717662 * m2Root - 0.8086757660 * s2Root

        val outL = okL1 + (okL2 - okL1) * t
        val cartA = okA1 + (okA2 - okA1) * t
        val cartB = okB1 + (okB2 - okB1) * t

        val c1 = sqrt(okA1 * okA1 + okB1 * okB1)
        val c2 = sqrt(okA2 * okA2 + okB2 * okB2)
        val minChroma = min(c1, c2)
        val polarWeight = smoothstepDouble(POLAR_CHROMA_LOW_THRESHOLD, POLAR_CHROMA_HIGH_THRESHOLD, minChroma)

        val outA: Double
        val outB: Double
        if (polarWeight > 1e-6) {
            val h1 = atan2(okB1, okA1)
            val h2 = atan2(okB2, okA2)
            var dh = h2 - h1
            if (dh > PI) dh -= 2.0 * PI
            if (dh < -PI) dh += 2.0 * PI
            val h = h1 + dh * t
            val c = c1 + (c2 - c1) * t
            val polarA = c * cos(h)
            val polarB = c * sin(h)
            outA = cartA + (polarA - cartA) * polarWeight
            outB = cartB + (polarB - cartB) * polarWeight
        } else {
            outA = cartA
            outB = cartB
        }

        return oklabDoublesToArgb(outL, outA, outB, outAlpha)
    }

    /**
     * OLED 防泛白与抗脏色输出安全钳制（沿用 `PhotoAmbientColorExtractor` 理念，零堆分配）：
     * - 若输入色已处于 `[0, maxLuma]` 与 `[0, maxSaturation]` 安全区间，保持原色零失真；
     * - 若超出安全上限，则按保持色相比例收敛饱和度与亮度，确保氛围光深邃克制、不抢占 `#010102` 纯黑星空顶。
     */
    fun clampOledSafeAuraArgb(
        argb: Int,
        maxLuma: Float = PRIMARY_MAX_LUMA,
        maxSaturation: Float = MAX_AURA_SATURATION,
    ): Int {
        val alpha = (argb ushr 24) and 0xFF
        var r = ((argb ushr 16) and 0xFF) / 255f
        var g = ((argb ushr 8) and 0xFF) / 255f
        var b = (argb and 0xFF) / 255f

        val safeMaxLuma = if (maxLuma.isFinite()) maxLuma.coerceIn(0.10f, 0.85f) else PRIMARY_MAX_LUMA
        val safeMaxSat = if (maxSaturation.isFinite()) maxSaturation.coerceIn(0.10f, 1.0f) else MAX_AURA_SATURATION

        var modified = false

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val sat = if (maxC > 0.001f) (maxC - minC) / maxC else 0f
        if (sat > safeMaxSat && sat > 0.001f) {
            val satScale = safeMaxSat / sat
            r = (maxC - (maxC - r) * satScale).coerceIn(0f, 1f)
            g = (maxC - (maxC - g) * satScale).coerceIn(0f, 1f)
            b = (maxC - (maxC - b) * satScale).coerceIn(0f, 1f)
            modified = true
        }

        val luma = 0.299f * r + 0.587f * g + 0.114f * b
        if (luma > safeMaxLuma && luma > 0.001f) {
            val lumaScale = safeMaxLuma / luma
            r = (r * lumaScale).coerceIn(0f, 1f)
            g = (g * lumaScale).coerceIn(0f, 1f)
            b = (b * lumaScale).coerceIn(0f, 1f)
            modified = true
        }

        if (!modified) return argb
        return packArgb(
            alpha = alpha,
            red = (r * 255f).roundToInt().coerceIn(0, 255),
            green = (g * 255f).roundToInt().coerceIn(0, 255),
            blue = (b * 255f).roundToInt().coerceIn(0, 255),
        )
    }

    /**
     * 根据 3D 卡组实时横向拖拽进度（`0f..1f`）与拖拽方向符号，计算三点 OKLab 氛围光插值色板、
     * 平滑视差偏移（严格钳位至 `±0.14f`）与微呼吸强度。
     * 全面防御 `NaN`/`Infinity`/越界进度与 `null` 空色板回落。
     */
    fun blendDeckAura(
        currentPalette: AmbientAuraPalette?,
        neighborPalette: AmbientAuraPalette?,
        dragProgressFraction: Float,
        dragDirectionSign: Float,
    ): BlendedAuraFrame {
        val safeCurrent = currentPalette ?: FALLBACK_PALETTE
        val safeNeighbor = neighborPalette ?: safeCurrent

        val progress = if (dragProgressFraction.isFinite()) {
            dragProgressFraction.coerceIn(0f, 1f)
        } else {
            0f
        }
        val dirSign = if (dragDirectionSign.isFinite()) {
            dragDirectionSign.coerceIn(-1f, 1f)
        } else {
            0f
        }

        val blendedPrimary = clampOledSafeAuraArgb(
            argb = lerpColorOklab(safeCurrent.primaryArgb, safeNeighbor.primaryArgb, progress),
            maxLuma = PRIMARY_MAX_LUMA,
            maxSaturation = MAX_AURA_SATURATION,
        )
        val blendedSecondary = clampOledSafeAuraArgb(
            argb = lerpColorOklab(safeCurrent.secondaryArgb, safeNeighbor.secondaryArgb, progress),
            maxLuma = SECONDARY_MAX_LUMA,
            maxSaturation = MAX_AURA_SATURATION,
        )
        val blendedAccent = clampOledSafeAuraArgb(
            argb = lerpColorOklab(safeCurrent.accentArgb, safeNeighbor.accentArgb, progress),
            maxLuma = ACCENT_MAX_LUMA,
            maxSaturation = MAX_AURA_SATURATION,
        )

        val parallaxShiftX = (sin(progress * PI * 0.5).toFloat() * MAX_PARALLAX_SHIFT_X * dirSign)
            .coerceIn(-MAX_PARALLAX_SHIFT_X, MAX_PARALLAX_SHIFT_X)

        val breathingIntensity = (BASE_BREATHING_INTENSITY + sin(progress * PI).toFloat() * DRAG_BREATHING_BOOST)
            .coerceIn(EMPTY_GALLERY_BREATHING_INTENSITY, MAX_BREATHING_INTENSITY)

        return BlendedAuraFrame(
            palette = AmbientAuraPalette(
                primaryArgb = blendedPrimary,
                secondaryArgb = blendedSecondary,
                accentArgb = blendedAccent,
            ),
            parallaxShiftX = parallaxShiftX,
            breathingIntensity = breathingIntensity,
        )
    }

    /**
     * 根据当前卡组索引与连续拖拽偏移进度（`dragOffsetFraction`：`> 0` 左滑看下一张、`< 0` 右滑看上一张）
     * 精准定位当前卡与目标邻卡色板；首尾边界与空列表优雅保持当前色板或回落星海默认夜色调，绝不越界。
     */
    fun resolveAdjacentPalettePair(
        records: List<MemoryRecord>,
        activeIndex: Int,
        dragOffsetFraction: Float,
        paletteProvider: (MemoryRecord) -> AmbientAuraPalette? = { record ->
            PhotoAmbientColorExtractor.getCached(record.id)?.let(::fromPhotoAmbientPalette)
        },
    ): AdjacentAuraPalettePair {
        if (records.isEmpty()) {
            return AdjacentAuraPalettePair(
                currentPalette = FALLBACK_PALETTE,
                neighborPalette = FALLBACK_PALETTE,
                dragProgressFraction = 0f,
                dragDirectionSign = 0f,
                currentIndex = -1,
                neighborIndex = -1,
            )
        }

        val safeIndex = activeIndex.coerceIn(0, records.lastIndex)
        val safeOffset = if (dragOffsetFraction.isFinite()) dragOffsetFraction else 0f
        val currentPalette = paletteProvider(records[safeIndex]) ?: FALLBACK_PALETTE

        val directionSign = when {
            safeOffset > 1e-5f -> 1f
            safeOffset < -1e-5f -> -1f
            else -> 0f
        }
        val progress = abs(safeOffset).coerceIn(0f, 1f)

        val neighborIndex = when {
            directionSign > 0f -> (safeIndex + 1).coerceAtMost(records.lastIndex)
            directionSign < 0f -> (safeIndex - 1).coerceAtLeast(0)
            else -> safeIndex
        }

        val neighborPalette = if (neighborIndex == safeIndex) {
            currentPalette
        } else {
            paletteProvider(records[neighborIndex]) ?: currentPalette
        }

        return AdjacentAuraPalettePair(
            currentPalette = currentPalette,
            neighborPalette = neighborPalette,
            dragProgressFraction = progress,
            dragDirectionSign = directionSign,
            currentIndex = safeIndex,
            neighborIndex = neighborIndex,
        )
    }

    private fun composeColorToArgb(color: Color): Int = packArgb(
        alpha = (color.alpha * 255f).roundToInt().coerceIn(0, 255),
        red = (color.red * 255f).roundToInt().coerceIn(0, 255),
        green = (color.green * 255f).roundToInt().coerceIn(0, 255),
        blue = (color.blue * 255f).roundToInt().coerceIn(0, 255),
    )

    private fun packArgb(alpha: Int, red: Int, green: Int, blue: Int): Int =
        ((alpha and 0xFF) shl 24) or
            ((red and 0xFF) shl 16) or
            ((green and 0xFF) shl 8) or
            (blue and 0xFF)

    private fun srgbToLinearDouble(c: Double): Double {
        val clamped = c.coerceIn(0.0, 1.0)
        return if (clamped <= 0.04045) {
            clamped / 12.92
        } else {
            ((clamped + 0.055) / 1.055).pow(2.4)
        }
    }

    private fun linearToSrgbDouble(c: Double): Double {
        val clamped = c.coerceIn(0.0, 1.0)
        return if (clamped <= 0.0031308) {
            clamped * 12.92
        } else {
            (1.055 * clamped.pow(1.0 / 2.4) - 0.055).coerceIn(0.0, 1.0)
        }
    }

    private fun smoothstepDouble(edge0: Double, edge1: Double, x: Double): Double {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0.0, 1.0)
        return t * t * (3.0 - 2.0 * t)
    }

    private fun oklabDoublesToArgb(okL: Double, okA: Double, okB: Double, alpha: Int): Int {
        val clampedL = okL.coerceIn(0.0, 1.0)

        var r = oklabToLinearR(clampedL, okA, okB)
        var g = oklabToLinearG(clampedL, okA, okB)
        var b = oklabToLinearB(clampedL, okA, okB)

        // 若色度略微越出 sRGB 立方体，沿等明度/等色相径向收缩色度直至落入 sRGB 色域
        if (r < -1e-4 || r > 1.0001 || g < -1e-4 || g > 1.0001 || b < -1e-4 || b > 1.0001) {
            var low = 0.0
            var high = 1.0
            for (step in 0 until 8) {
                val mid = (low + high) * 0.5
                val ma = okA * mid
                val mb = okB * mid
                val mr = oklabToLinearR(clampedL, ma, mb)
                val mg = oklabToLinearG(clampedL, ma, mb)
                val mbLin = oklabToLinearB(clampedL, ma, mb)
                if (mr in 0.0..1.0 && mg in 0.0..1.0 && mbLin in 0.0..1.0) {
                    low = mid
                } else {
                    high = mid
                }
            }
            val finalA = okA * low
            val finalB = okB * low
            r = oklabToLinearR(clampedL, finalA, finalB)
            g = oklabToLinearG(clampedL, finalA, finalB)
            b = oklabToLinearB(clampedL, finalA, finalB)
        }

        val sr = (linearToSrgbDouble(r) * 255.0).roundToInt().coerceIn(0, 255)
        val sg = (linearToSrgbDouble(g) * 255.0).roundToInt().coerceIn(0, 255)
        val sb = (linearToSrgbDouble(b) * 255.0).roundToInt().coerceIn(0, 255)
        return packArgb(alpha, sr, sg, sb)
    }

    private fun oklabToLinearR(okL: Double, okA: Double, okB: Double): Double {
        val lRoot = okL + 0.3963377774 * okA + 0.2158037573 * okB
        val mRoot = okL - 0.1055613458 * okA - 0.0638541728 * okB
        val sRoot = okL - 0.0894841775 * okA - 1.2914855480 * okB
        val l = lRoot * lRoot * lRoot
        val m = mRoot * mRoot * mRoot
        val s = sRoot * sRoot * sRoot
        return +4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s
    }

    private fun oklabToLinearG(okL: Double, okA: Double, okB: Double): Double {
        val lRoot = okL + 0.3963377774 * okA + 0.2158037573 * okB
        val mRoot = okL - 0.1055613458 * okA - 0.0638541728 * okB
        val sRoot = okL - 0.0894841775 * okA - 1.2914855480 * okB
        val l = lRoot * lRoot * lRoot
        val m = mRoot * mRoot * mRoot
        val s = sRoot * sRoot * sRoot
        return -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s
    }

    private fun oklabToLinearB(okL: Double, okA: Double, okB: Double): Double {
        val lRoot = okL + 0.3963377774 * okA + 0.2158037573 * okB
        val mRoot = okL - 0.1055613458 * okA - 0.0638541728 * okB
        val sRoot = okL - 0.0894841775 * okA - 1.2914855480 * okB
        val l = lRoot * lRoot * lRoot
        val m = mRoot * mRoot * mRoot
        val s = sRoot * sRoot * sRoot
        return -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
    }
}
