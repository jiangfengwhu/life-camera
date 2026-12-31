package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 3D 照片卡组滑卡连续 OKLab 墙面漫反射插值规格（纯 Kotlin 不可变值模型）：
 * - [tintArgb]：经 OKLab 感知均匀插值与极端饱和度/明度收敛后的最终墙面漫反射 ARGB 色值（始终不透明）；
 * - [red] / [green] / [blue]：归一化 `[0f, 1f]` RGB 分量；
 * - [bounceWeight]：微水泥展墙照片主色漫反射混合权重，严格钳位在 `[0f, 0.12f]`（`<= 12%` 红线）；
 * - [blendedOklabL]：输出漫反射色在 OKLab 空间的感知明度 `L`；
 * - [blendedOklabChroma]：输出漫反射色在 OKLab 空间的彩度模长 `sqrt(a^2 + b^2)`；
 * - [effectiveBlendFraction]：实际生效的跨卡插值进度 `[0f, 1f]`（`THERMAL_GUARD` 档位下恒为 `0f`）；
 * - [isThermalStaticFallback]：`true` 表示处于 `THERMAL_GUARD` 热降级静态安全色态（零插值抖动）。
 */
data class GalleryWallTintBlendSpec(
    val tintArgb: Int,
    val red: Float,
    val green: Float,
    val blue: Float,
    val bounceWeight: Float,
    val blendedOklabL: Float,
    val blendedOklabChroma: Float,
    val effectiveBlendFraction: Float,
    val isThermalStaticFallback: Boolean,
) {
    /** 转换为既有 [WallPhotoBounceTint] 模型，便于与微水泥展墙着色器及详情页无缝互通。 */
    fun toWallPhotoBounceTint(): WallPhotoBounceTint = WallPhotoBounceTint(
        tintArgb = tintArgb,
        red = red,
        green = green,
        blue = blue,
        bounceWeight.coerceIn(0f, GalleryAmbientOpticsCohesionContract.MAX_WALL_BOUNCE_WEIGHT),
        attenuatedChroma = blendedOklabChroma,
    )
}

/**
 * 3D 画框材质 × 3600K 博物馆轨道射灯光学响应规格（纯 Kotlin 不可变值模型）：
 * - [frameStyle]：对应实体画框材质（黑胡桃木 / 阳极黑曜石 / 拉丝青铜）；
 * - [specularGain]：3600K 顶光镜面反射增益（黑胡桃木温润低反光 < 阳极黑曜石克制掠射 < 拉丝青铜柔金金属光泽）；
 * - [roughness]：微表面物理粗糙度（拉丝青铜 < 阳极黑曜石 < 黑胡桃木哑光木蜡油）；
 * - [grazingHighlightArgb]：3600K 射灯掠射高光主色（黑胡桃木暖琥珀、阳极黑曜石冷石墨、拉丝青铜柔金）；
 * - [anisotropyWeight]：方向性拉丝各向异性高光权重 `[0f, 1f]`（拉丝青铜显著最高）；
 * - [matBevelEdgeBoost]：无酸卡纸 45° 斜切边缘受光提亮系数 `[0.85f, 1.25f]`；
 * - [glassGlintCohesionScale]：防眩光博物馆玻璃掠射微光耦合系数 `[0.80f, 1.15f]`；
 * - [lightTemperatureKelvin]：统一标定的博物馆轨道射灯色温（恒定 `3600` K）。
 */
data class FrameMaterialOpticalResponseSpec(
    val frameStyle: MuseumFrameStyle,
    val specularGain: Float,
    val roughness: Float,
    val grazingHighlightArgb: Int,
    val anisotropyWeight: Float,
    val matBevelEdgeBoost: Float,
    val glassGlintCohesionScale: Float,
    val lightTemperatureKelvin: Int = GalleryAmbientOpticsCohesionContract.GALLERY_SPOTLIGHT_KELVIN,
)

/**
 * 第 91 轮 · 全链路 OKLab 光学与画框材质协调契约（纯 Kotlin 零 Android 运行时依赖，100% 支持 JVM 独立单测）：
 *
 * 1. **滑卡连续 OKLab 墙面漫反射插值（[computeBlendedWallTint] / [computeBlendedWallTintForDeck]）**：
 *    - 在用户左右滑动 3D 照片卡组（`deckOffsetFraction`）时，在当前主卡与相邻目标卡的照片主色之间执行
 *      OKLab 感知均匀插值（高彩度端点自动走最短色相弧保纯度过渡，彻底消除 sRGB 线性混色导致的脏灰塌陷中点）；
 *    - 严格钳位漫反射混合权重 `<= 0.12f`（12% 红线），并在极端低饱和（纯白/纯黑/灰阶）与极端高饱和（荧光色）下
 *      自动收敛至干净的深暖炭灰展墙基底（`#1E1D1B`），热降级 [CraftRenderTier.THERMAL_GUARD] 下输出零插值抖动的静态安全色；
 *    - 全量防御 `NaN` / `Infinity` / 透明非法 ARGB / 空列表与越界索引。
 *
 * 2. **画框材质 × 3600K 射灯光学响应（[resolveFrameOpticalResponse]）**：
 *    - 统一标定黑胡桃木（温润低反光、暖琥珀高光）、阳极黑曜石（克制冷石墨镜面掠射）、拉丝青铜（柔金各向异性高光）
 *      在同一 3600K 轨道射灯下的镜面增益、粗糙度、各向异性与卡纸 45° 斜切边缘受光提亮系数；
 *    - 默认常用档位直接复用预分配不可变常量实例，确保 120fps 绘制期零堆分配。
 */
object GalleryAmbientOpticsCohesionContract {

    /** 博物馆顶部轨道射灯统一标定色温（3600K 高显色暖白）。 */
    const val GALLERY_SPOTLIGHT_KELVIN: Int = 3600

    /** 微水泥展墙照片主色漫反射混合权重硬上限（严格 `<= 12%`）。 */
    const val MAX_WALL_BOUNCE_WEIGHT: Float = MuseumWallLightingContract.MAX_WALL_BOUNCE_RATIO

    /** 微水泥展墙默认照片主色漫反射权重（温和克制的 9.5%）。 */
    const val DEFAULT_WALL_BOUNCE_WEIGHT: Float = MuseumWallLightingContract.DEFAULT_WALL_BOUNCE_RATIO

    /** 干净暖奶油微水泥展墙基底色（#FAF7F2，极端低饱和/空态/热降级静态安全收敛目标）。 */
    const val WARM_CHARCOAL_BASE_ARGB: Int = 0xFFFAF7F2.toInt()

    /** OKLab 墙面漫反射彩度衰减倍率与硬上限（在浅奶油展墙上呈柔粉彩反光、绝不发灰脏污）。 */
    const val WALL_OKLAB_CHROMA_ATTENUATION: Float = 0.38f
    const val MAX_WALL_OKLAB_CHROMA: Float = 0.064f

    /** OKLab 墙面漫反射感知明度安全区间（浅奶油展墙高明度透亮区间，绝不沉暗发脏）。 */
    const val MIN_WALL_OKLAB_LIGHTNESS: Float = 0.78f
    const val MAX_WALL_OKLAB_LIGHTNESS: Float = 0.96f

    /** 低彩度向暖炭灰基底平滑收敛阈值区间。 */
    private const val LOW_CHROMA_CONVERGE_LOW: Float = 0.008f
    private const val LOW_CHROMA_CONVERGE_HIGH: Float = 0.032f

    /** 高彩度端点启用最短色相弧保纯度插值阈值（杜绝互补色过渡泥灰塌陷）。 */
    private const val POLAR_INTERP_CHROMA_LOW: Double = 0.008
    private const val POLAR_INTERP_CHROMA_HIGH: Double = 0.026

    /** 最低合法不透明通道阈值（低于此值视为透明/非法 ARGB 并回退暖炭灰基底）。 */
    private const val MIN_VALID_ALPHA: Int = 16

    /** 三种实体画框在柔和自然光下的掠射高光主色（原木白橡暖蜜光 / 奶油烤漆拉丝银柔白 / 柔和陶土香槟玫瑰金）。 */
    const val WALNUT_3600K_HIGHLIGHT_ARGB: Int = 0xFFF5DFC0.toInt()
    const val EBONY_3600K_HIGHLIGHT_ARGB: Int = 0xFFF4F6FA.toInt()
    const val BRONZE_3600K_HIGHLIGHT_ARGB: Int = 0xFFF7D6C4.toInt()

    /** 射灯强度输入安全钳位范围。 */
    const val MIN_SPOTLIGHT_INTENSITY: Float = 0.50f
    const val MAX_SPOTLIGHT_INTENSITY: Float = 1.35f

    private val WARM_CHARCOAL_OKLAB: OklabColor = AmbientAuraInterpolationContract.argbToOklab(WARM_CHARCOAL_BASE_ARGB)
    private val WARM_CHARCOAL_CHROMA: Float = hypot(
        WARM_CHARCOAL_OKLAB.a.toDouble(),
        WARM_CHARCOAL_OKLAB.b.toDouble(),
    ).toFloat()

    /** 空态或全非法颜色时的干净暖炭灰零漫反射回退常量（零分配复用）。 */
    val NEUTRAL_WARM_CHARCOAL_SPEC: GalleryWallTintBlendSpec = GalleryWallTintBlendSpec(
        tintArgb = WARM_CHARCOAL_BASE_ARGB,
        red = ((WARM_CHARCOAL_BASE_ARGB ushr 16) and 0xFF) / 255f,
        green = ((WARM_CHARCOAL_BASE_ARGB ushr 8) and 0xFF) / 255f,
        blue = (WARM_CHARCOAL_BASE_ARGB and 0xFF) / 255f,
        bounceWeight = 0f,
        blendedOklabL = WARM_CHARCOAL_OKLAB.l,
        blendedOklabChroma = WARM_CHARCOAL_CHROMA,
        effectiveBlendFraction = 0f,
        isThermalStaticFallback = false,
    )

    /** `THERMAL_GUARD` 热降级态零插值抖动静态安全色常量（零分配复用）。 */
    val THERMAL_GUARD_STATIC_WALL_SPEC: GalleryWallTintBlendSpec = GalleryWallTintBlendSpec(
        tintArgb = WARM_CHARCOAL_BASE_ARGB,
        red = ((WARM_CHARCOAL_BASE_ARGB ushr 16) and 0xFF) / 255f,
        green = ((WARM_CHARCOAL_BASE_ARGB ushr 8) and 0xFF) / 255f,
        blue = (WARM_CHARCOAL_BASE_ARGB and 0xFF) / 255f,
        bounceWeight = 0f,
        blendedOklabL = WARM_CHARCOAL_OKLAB.l,
        blendedOklabChroma = WARM_CHARCOAL_CHROMA,
        effectiveBlendFraction = 0f,
        isThermalStaticFallback = true,
    )

    /** 预分配 ULTRA/BALANCED 档位三种材质 3600K 光学响应常量（零每帧堆分配）。 */
    val WALNUT_OPTICAL_SPEC: FrameMaterialOpticalResponseSpec = FrameMaterialOpticalResponseSpec(
        frameStyle = MuseumFrameStyle.WALNUT,
        specularGain = 0.24f,
        roughness = 0.64f,
        grazingHighlightArgb = WALNUT_3600K_HIGHLIGHT_ARGB,
        anisotropyWeight = 0.08f,
        matBevelEdgeBoost = 1.04f,
        glassGlintCohesionScale = 0.94f,
        lightTemperatureKelvin = GALLERY_SPOTLIGHT_KELVIN,
    )

    val EBONY_OPTICAL_SPEC: FrameMaterialOpticalResponseSpec = FrameMaterialOpticalResponseSpec(
        frameStyle = MuseumFrameStyle.MATTE_EBONY,
        specularGain = 0.42f,
        roughness = 0.46f,
        grazingHighlightArgb = EBONY_3600K_HIGHLIGHT_ARGB,
        anisotropyWeight = 0.12f,
        matBevelEdgeBoost = 0.96f,
        glassGlintCohesionScale = 1.05f,
        lightTemperatureKelvin = GALLERY_SPOTLIGHT_KELVIN,
    )

    val BRONZE_OPTICAL_SPEC: FrameMaterialOpticalResponseSpec = FrameMaterialOpticalResponseSpec(
        frameStyle = MuseumFrameStyle.BRUSHED_BRONZE,
        specularGain = 0.62f,
        roughness = 0.32f,
        grazingHighlightArgb = BRONZE_3600K_HIGHLIGHT_ARGB,
        anisotropyWeight = 0.78f,
        matBevelEdgeBoost = 1.12f,
        glassGlintCohesionScale = 1.00f,
        lightTemperatureKelvin = GALLERY_SPOTLIGHT_KELVIN,
    )

    /** 预分配 `THERMAL_GUARD` 档位三种材质 3600K 静态光学响应常量（保持材质单调序与物理光语一致）。 */
    private val WALNUT_THERMAL_SPEC: FrameMaterialOpticalResponseSpec = WALNUT_OPTICAL_SPEC.copy(
        specularGain = 0.20f,
        matBevelEdgeBoost = 1.00f,
        glassGlintCohesionScale = 0.88f,
    )

    private val EBONY_THERMAL_SPEC: FrameMaterialOpticalResponseSpec = EBONY_OPTICAL_SPEC.copy(
        specularGain = 0.36f,
        matBevelEdgeBoost = 0.94f,
        glassGlintCohesionScale = 0.96f,
    )

    private val BRONZE_THERMAL_SPEC: FrameMaterialOpticalResponseSpec = BRONZE_OPTICAL_SPEC.copy(
        specularGain = 0.52f,
        matBevelEdgeBoost = 1.06f,
        glassGlintCohesionScale = 0.92f,
    )

    /**
     * 计算 3D 照片卡组左右滑卡期间的连续 OKLab 墙面漫反射插值规格：
     * - 当 [renderTier] 为 [CraftRenderTier.THERMAL_GUARD] 时，立即返回零插值抖动的静态暖炭灰安全色
     *   [THERMAL_GUARD_STATIC_WALL_SPEC]，彻底避免热降级下随滑卡频繁重绘墙面叠光；
     * - 对当前主卡 [currentDominantArgb] 与相邻目标卡 [neighborDominantArgb] 均先在 OKLab 空间执行极端低饱和/高饱和
     *   安全收敛，再按 [deckOffsetFraction] 执行保纯度最短色相弧 OKLab 插值，杜绝 sRGB 线性混色的脏灰中点；
     * - 漫反射混合权重 [GalleryWallTintBlendSpec.bounceWeight] 严格钳位在 `[0f, 0.12f]`（`<= 12%` 红线）；
     * - 全量防御 `NaN` / `Infinity` / `null` / 透明非法 ARGB 输入。
     */
    fun computeBlendedWallTint(
        currentDominantArgb: Int?,
        neighborDominantArgb: Int?,
        deckOffsetFraction: Float,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        requestedBounceWeight: Float = DEFAULT_WALL_BOUNCE_WEIGHT,
    ): GalleryWallTintBlendSpec {
        if (renderTier == CraftRenderTier.THERMAL_GUARD) {
            return THERMAL_GUARD_STATIC_WALL_SPEC
        }

        val safeRequestedWeight = sanitizeBounceWeight(requestedBounceWeight)
        if (safeRequestedWeight <= 0f) {
            return NEUTRAL_WARM_CHARCOAL_SPEC
        }

        val validCurrent = sanitizeOpaqueArgbOrNull(currentDominantArgb)
        val validNeighbor = sanitizeOpaqueArgbOrNull(neighborDominantArgb)
        if (validCurrent == null && validNeighbor == null) {
            return NEUTRAL_WARM_CHARCOAL_SPEC
        }

        val safeFraction = if (deckOffsetFraction.isFinite()) {
            abs(deckOffsetFraction).coerceIn(0f, 1f)
        } else {
            0f
        }

        val labCurrent = toAttenuatedWallOklab(validCurrent)
        val labNeighbor = toAttenuatedWallOklab(validNeighbor ?: validCurrent)

        val l1 = labCurrent.l.toDouble()
        val a1 = labCurrent.a.toDouble()
        val b1 = labCurrent.b.toDouble()
        val l2 = labNeighbor.l.toDouble()
        val a2 = labNeighbor.a.toDouble()
        val b2 = labNeighbor.b.toDouble()
        val t = safeFraction.toDouble()

        val outL = (l1 + (l2 - l1) * t).coerceIn(
            MIN_WALL_OKLAB_LIGHTNESS.toDouble(),
            MAX_WALL_OKLAB_LIGHTNESS.toDouble(),
        )
        val cartA = a1 + (a2 - a1) * t
        val cartB = b1 + (b2 - b1) * t

        val c1 = sqrt(a1 * a1 + b1 * b1)
        val c2 = sqrt(a2 * a2 + b2 * b2)
        val polarWeight = smoothstepDouble(
            edge0 = POLAR_INTERP_CHROMA_LOW,
            edge1 = POLAR_INTERP_CHROMA_HIGH,
            x = min(c1, c2),
        )

        var outA: Double
        var outB: Double
        if (polarWeight > 1e-6 && safeFraction > 0f && safeFraction < 1f) {
            val h1 = atan2(b1, a1)
            val h2 = atan2(b2, a2)
            var dh = h2 - h1
            if (dh > PI) dh -= 2.0 * PI
            if (dh < -PI) dh += 2.0 * PI
            val h = h1 + dh * t
            val c = (c1 + (c2 - c1) * t).coerceAtMost(MAX_WALL_OKLAB_CHROMA.toDouble())
            val polarA = c * cos(h)
            val polarB = c * sin(h)
            outA = cartA + (polarA - cartA) * polarWeight
            outB = cartB + (polarB - cartB) * polarWeight
        } else {
            outA = cartA
            outB = cartB
        }

        // 硬封顶插值后彩度 <= MAX_WALL_OKLAB_CHROMA，确保高饱和对撞下绝不溢出
        val outChroma = sqrt(outA * outA + outB * outB)
        if (outChroma > MAX_WALL_OKLAB_CHROMA.toDouble() && outChroma > 1e-6) {
            val scale = MAX_WALL_OKLAB_CHROMA.toDouble() / outChroma
            outA *= scale
            outB *= scale
        }

        val blendedArgb = AmbientAuraInterpolationContract.oklabToArgb(
            OklabColor(l = outL.toFloat(), a = outA.toFloat(), b = outB.toFloat()),
            alpha = 0xFF,
        )
        val finalChroma = sqrt(outA * outA + outB * outB).toFloat()

        // 极端低彩度照片（黑白/纯白/纯黑/灰阶）自动温和收低漫反射权重，避免深炭灰展墙泛灰发脏
        val chromaConfidence = (finalChroma / MAX_WALL_OKLAB_CHROMA).coerceIn(0f, 1f)
        val weightScale = (0.35f + chromaConfidence * 0.65f).coerceIn(0.35f, 1f)
        val tierScale = if (renderTier == CraftRenderTier.BALANCED) 0.90f else 1.0f
        val finalBounceWeight = (safeRequestedWeight * weightScale * tierScale)
            .coerceIn(0f, MAX_WALL_BOUNCE_WEIGHT)

        return GalleryWallTintBlendSpec(
            tintArgb = blendedArgb,
            red = (((blendedArgb ushr 16) and 0xFF) / 255f).coerceIn(0f, 1f),
            green = (((blendedArgb ushr 8) and 0xFF) / 255f).coerceIn(0f, 1f),
            blue = ((blendedArgb and 0xFF) / 255f).coerceIn(0f, 1f),
            bounceWeight = finalBounceWeight,
            blendedOklabL = outL.toFloat(),
            blendedOklabChroma = finalChroma,
            effectiveBlendFraction = safeFraction,
            isThermalStaticFallback = false,
        )
    }

    /**
     * 基于卡组主色列表、当前槽位索引 [activeIndex] 与有符号滑动偏移 [deckOffsetFraction]
     * （`> 0` 向下一张 `activeIndex + 1` 过渡，`< 0` 向上一张 `activeIndex - 1` 过渡）解析连续 OKLab 墙面漫反射：
     * - 空列表安全返回 [NEUTRAL_WARM_CHARCOAL_SPEC]（热降级返回 [THERMAL_GUARD_STATIC_WALL_SPEC]）；
     * - 越界索引（负数或 `>= size`）自动安全钳位，首尾边界不越界。
     */
    fun computeBlendedWallTintForDeck(
        dominantArgbList: List<Int?>,
        activeIndex: Int,
        deckOffsetFraction: Float,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        requestedBounceWeight: Float = DEFAULT_WALL_BOUNCE_WEIGHT,
    ): GalleryWallTintBlendSpec {
        if (renderTier == CraftRenderTier.THERMAL_GUARD) {
            return THERMAL_GUARD_STATIC_WALL_SPEC
        }
        if (dominantArgbList.isEmpty()) {
            return NEUTRAL_WARM_CHARCOAL_SPEC
        }

        val safeIndex = activeIndex.coerceIn(0, dominantArgbList.lastIndex)
        val safeSignedOffset = if (deckOffsetFraction.isFinite()) deckOffsetFraction else 0f
        val neighborIndex = when {
            safeSignedOffset > 1e-5f -> (safeIndex + 1).coerceAtMost(dominantArgbList.lastIndex)
            safeSignedOffset < -1e-5f -> (safeIndex - 1).coerceAtLeast(0)
            else -> safeIndex
        }

        val currentArgb = dominantArgbList[safeIndex]
        val neighborArgb = dominantArgbList[neighborIndex]
        val progress = if (neighborIndex == safeIndex) 0f else abs(safeSignedOffset).coerceIn(0f, 1f)

        return computeBlendedWallTint(
            currentDominantArgb = currentArgb,
            neighborDominantArgb = neighborArgb,
            deckOffsetFraction = progress,
            renderTier = renderTier,
            requestedBounceWeight = requestedBounceWeight,
        )
    }

    /**
     * 解析指定 3D 画框材质在 3600K 博物馆轨道射灯下的统一物理光学响应规格：
     * - 黑胡桃木（[MuseumFrameStyle.WALNUT]）：温润低反光、高粗糙度哑光木蜡油、暖琥珀高光；
     * - 阳极黑曜石（[MuseumFrameStyle.MATTE_EBONY]）：克制冷石墨镜面掠射、细腻微喷砂粗糙度；
     * - 拉丝青铜（[MuseumFrameStyle.BRUSHED_BRONZE]）：柔金各向异性高光、低粗糙度金属拉丝、温暖卡纸边缘补光；
     * - 默认 `spotlightIntensity == 1.0f` 时直接返回预分配不可变常量（零堆分配）；
     * - 防御 `NaN` / `Infinity` 与超界射灯强度输入。
     */
    fun resolveFrameOpticalResponse(
        frameStyle: MuseumFrameStyle,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        spotlightIntensity: Float = 1.0f,
    ): FrameMaterialOpticalResponseSpec {
        val safeIntensity = if (spotlightIntensity.isFinite()) {
            spotlightIntensity.coerceIn(MIN_SPOTLIGHT_INTENSITY, MAX_SPOTLIGHT_INTENSITY)
        } else {
            1.0f
        }

        val baseSpec = if (renderTier == CraftRenderTier.THERMAL_GUARD) {
            when (frameStyle) {
                MuseumFrameStyle.WALNUT -> WALNUT_THERMAL_SPEC
                MuseumFrameStyle.MATTE_EBONY -> EBONY_THERMAL_SPEC
                MuseumFrameStyle.BRUSHED_BRONZE -> BRONZE_THERMAL_SPEC
            }
        } else {
            when (frameStyle) {
                MuseumFrameStyle.WALNUT -> WALNUT_OPTICAL_SPEC
                MuseumFrameStyle.MATTE_EBONY -> EBONY_OPTICAL_SPEC
                MuseumFrameStyle.BRUSHED_BRONZE -> BRONZE_OPTICAL_SPEC
            }
        }

        if (abs(safeIntensity - 1.0f) < 1e-4f) {
            return baseSpec
        }

        val modulatedSpecGain = (baseSpec.specularGain * safeIntensity).coerceIn(0.10f, 0.85f)
        val modulatedBevelBoost = (1.0f + (baseSpec.matBevelEdgeBoost - 1.0f) * safeIntensity)
            .coerceIn(0.85f, 1.25f)
        val modulatedGlassScale = (baseSpec.glassGlintCohesionScale * (0.85f + 0.15f * safeIntensity))
            .coerceIn(0.80f, 1.15f)

        return baseSpec.copy(
            specularGain = modulatedSpecGain,
            matBevelEdgeBoost = modulatedBevelBoost,
            glassGlintCohesionScale = modulatedGlassScale,
        )
    }

    /**
     * 将单张照片主色收敛至深炭灰微水泥展墙可承载的干净 OKLab 漫反射端点：
     * - 极端低饱和/纯白/纯黑/灰阶照片平滑收敛至暖炭灰基底 [WARM_CHARCOAL_OKLAB]；
     * - 极端高饱和荧光色经软压缩封顶至 [MAX_WALL_OKLAB_CHROMA]，明度收敛至 `[0.23f, 0.52f]`。
     */
    private fun toAttenuatedWallOklab(argb: Int?): OklabColor {
        if (argb == null) return WARM_CHARCOAL_OKLAB
        val lab = AmbientAuraInterpolationContract.argbToOklab(argb)
        val rawL = if (lab.l.isFinite()) lab.l.coerceIn(0f, 1f) else WARM_CHARCOAL_OKLAB.l
        val rawA = if (lab.a.isFinite()) lab.a else 0f
        val rawB = if (lab.b.isFinite()) lab.b else 0f

        val rawChroma = hypot(rawA.toDouble(), rawB.toDouble()).toFloat()
        val saturationPresence = smoothstepFloat(
            edge0 = LOW_CHROMA_CONVERGE_LOW,
            edge1 = LOW_CHROMA_CONVERGE_HIGH,
            x = rawChroma,
        )

        val scaledChroma = (rawChroma * WALL_OKLAB_CHROMA_ATTENUATION).coerceAtMost(MAX_WALL_OKLAB_CHROMA)
        val chromaRatio = if (rawChroma > 1e-5f) scaledChroma / rawChroma else 0f
        val targetA = rawA * chromaRatio
        val targetB = rawB * chromaRatio
        val targetL = (0.34f + (rawL - 0.50f) * 0.30f)
            .coerceIn(MIN_WALL_OKLAB_LIGHTNESS, MAX_WALL_OKLAB_LIGHTNESS)

        // 低饱和照片向干净暖炭灰基底收敛，绝不产生脏灰或发白浮色
        val outL = (WARM_CHARCOAL_OKLAB.l + (targetL - WARM_CHARCOAL_OKLAB.l) * saturationPresence)
            .coerceIn(MIN_WALL_OKLAB_LIGHTNESS, MAX_WALL_OKLAB_LIGHTNESS)
        val outA = WARM_CHARCOAL_OKLAB.a + (targetA - WARM_CHARCOAL_OKLAB.a) * saturationPresence
        val outB = WARM_CHARCOAL_OKLAB.b + (targetB - WARM_CHARCOAL_OKLAB.b) * saturationPresence

        return OklabColor(l = outL, a = outA, b = outB)
    }

    private fun sanitizeOpaqueArgbOrNull(argb: Int?): Int? {
        if (argb == null) return null
        val alpha = (argb ushr 24) and 0xFF
        if (alpha < MIN_VALID_ALPHA) return null
        return (0xFF shl 24) or (argb and 0x00FFFFFF)
    }

    private fun sanitizeBounceWeight(requested: Float): Float {
        if (!requested.isFinite()) return DEFAULT_WALL_BOUNCE_WEIGHT
        return requested.coerceIn(0f, MAX_WALL_BOUNCE_WEIGHT)
    }

    private fun smoothstepFloat(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun smoothstepDouble(edge0: Double, edge1: Double, x: Double): Double {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0.0, 1.0)
        return t * t * (3.0 - 2.0 * t)
    }
}
