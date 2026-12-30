package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 第 91/100 轮 · 全链路 OKLab 光学与画框材质协调契约完备单元测试：
 * 1. OKLab 跨卡插值连续性（0%、50%、100% 混合点无脏灰塌陷、互补色中点彩度与明度保持）；
 * 2. 墙面漫反射混合权重硬上限 `<= 0.12f`（12% 红线）；
 * 3. 极端低饱和（纯白/纯黑/灰阶）与极端高饱和（荧光色）向干净暖炭灰基底收敛；
 * 4. `THERMAL_GUARD` 热降级档位下零插值抖动静态安全色行为；
 * 5. 三种画框材质（黑胡桃木/阳极黑曜石/拉丝青铜）× 3600K 顶光物理参数不变量与零分配复用；
 * 6. `NaN` / `Infinity` / 透明非法 ARGB / 空列表与越界索引全量防御。
 */
class GalleryAmbientOpticsCohesionContractTest {

    @Test
    fun oklabWallTintBlend_0_50_100_continuityWithoutMuddyGrayCollapse() {
        // 典型互补高对比照片主色：暖日落琥珀 ↔ 钴蓝暮色
        val warmAmber = 0xFFD97736.toInt()
        val cobaltBlue = 0xFF2858B8.toInt()

        val at0 = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
            currentDominantArgb = warmAmber,
            neighborDominantArgb = cobaltBlue,
            deckOffsetFraction = 0.0f,
        )
        val at50 = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
            currentDominantArgb = warmAmber,
            neighborDominantArgb = cobaltBlue,
            deckOffsetFraction = 0.5f,
        )
        val at100 = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
            currentDominantArgb = warmAmber,
            neighborDominantArgb = cobaltBlue,
            deckOffsetFraction = 1.0f,
        )

        assertEquals(0.0f, at0.effectiveBlendFraction, 1e-5f)
        assertEquals(0.5f, at50.effectiveBlendFraction, 1e-5f)
        assertEquals(1.0f, at100.effectiveBlendFraction, 1e-5f)

        // 0% 与 100% 端点应精确匹配单卡收敛色
        val soloCurrent = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
            currentDominantArgb = warmAmber,
            neighborDominantArgb = warmAmber,
            deckOffsetFraction = 0.0f,
        )
        val soloNeighbor = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
            currentDominantArgb = cobaltBlue,
            neighborDominantArgb = cobaltBlue,
            deckOffsetFraction = 0.0f,
        )
        assertEquals(soloCurrent.tintArgb, at0.tintArgb)
        assertEquals(soloNeighbor.tintArgb, at100.tintArgb)

        // 50% 中间点不得发生 sRGB 线性混色导致的脏灰塌陷：
        // OKLab 保纯度插值中点彩度应显著高于 0，且明显高于对两端点直接 sRGB 线性混色的脏灰中点彩度
        val naiveSrgbMid = naiveSrgbLerp(at0.tintArgb, at100.tintArgb, 0.5f)
        val naiveMidLab = AmbientAuraInterpolationContract.argbToOklab(naiveSrgbMid)
        val naiveMidChroma = hypot(naiveMidLab.a.toDouble(), naiveMidLab.b.toDouble()).toFloat()

        assertTrue(
            "50% OKLab 中间点彩度(${at50.blendedOklabChroma})应高于 sRGB 线性脏灰中点彩度($naiveMidChroma)",
            at50.blendedOklabChroma > naiveMidChroma + 0.01f,
        )
        assertTrue(
            "50% OKLab 中间点彩度(${at50.blendedOklabChroma})应保持两端点最小彩度的 85% 以上",
            at50.blendedOklabChroma >= min(at0.blendedOklabChroma, at100.blendedOklabChroma) * 0.85f,
        )

        // 感知明度 L 应平稳位于两端点之间，无发暗凹陷
        val minL = min(at0.blendedOklabL, at100.blendedOklabL)
        val maxL = max(at0.blendedOklabL, at100.blendedOklabL)
        assertTrue(
            "50% 中间点感知明度(${at50.blendedOklabL})应位于 [$minL, $maxL] 附近无发暗塌陷",
            at50.blendedOklabL in (minL - 0.01f)..(maxL + 0.01f),
        )

        // 连续 11 步步进验证：每步 OKLab 欧氏距离平稳，无突变跳色
        var prevLab = AmbientAuraInterpolationContract.argbToOklab(at0.tintArgb)
        for (step in 1..10) {
            val t = step / 10f
            val spec = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
                currentDominantArgb = warmAmber,
                neighborDominantArgb = cobaltBlue,
                deckOffsetFraction = t,
            )
            val currLab = AmbientAuraInterpolationContract.argbToOklab(spec.tintArgb)
            val deltaE = hypot(
                hypot((currLab.l - prevLab.l).toDouble(), (currLab.a - prevLab.a).toDouble()),
                (currLab.b - prevLab.b).toDouble(),
            )
            assertTrue("第 $step 步 OKLab 步长($deltaE)应保持平滑连续无跳变", deltaE < 0.045)
            prevLab = currLab
        }
    }

    @Test
    fun bounceWeightHardCap_neverExceeds12PercentRedline() {
        val requestedWeights = listOf(0.12f, 0.121f, 0.25f, 0.80f, 1.0f, 99.0f, Float.POSITIVE_INFINITY, Float.NaN)
        val vividColors = listOf(
            0xFFFF2244.toInt(),
            0xFF00FF66.toInt(),
            0xFF2255FF.toInt(),
            0xFFFFCC00.toInt(),
        )
        for (weight in requestedWeights) {
            for (c1 in vividColors) {
                for (c2 in vividColors) {
                    val spec = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
                        currentDominantArgb = c1,
                        neighborDominantArgb = c2,
                        deckOffsetFraction = 0.5f,
                        requestedBounceWeight = weight,
                    )
                    assertTrue(
                        "漫反射权重(${spec.bounceWeight})必须严格 <= 0.12f",
                        spec.bounceWeight <= GalleryAmbientOpticsCohesionContract.MAX_WALL_BOUNCE_WEIGHT + 1e-6f,
                    )
                    assertTrue("漫反射权重必须 >= 0f", spec.bounceWeight >= 0f)
                }
            }
        }

        // 零或负数请求权重应安全归零
        val zeroSpec = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
            currentDominantArgb = 0xFFD97736.toInt(),
            neighborDominantArgb = 0xFF2858B8.toInt(),
            deckOffsetFraction = 0.4f,
            requestedBounceWeight = -0.5f,
        )
        assertEquals(0f, zeroSpec.bounceWeight, 1e-6f)
    }

    @Test
    fun extremeLowAndHighSaturation_convergeCleanlyTowardWarmCharcoal() {
        val lowSatColors = listOf(
            0xFFFFFFFF.toInt(), // 纯白
            0xFF000000.toInt(), // 纯黑
            0xFF808080.toInt(), // 中灰
            0xFFCCCCCC.toInt(), // 亮灰
        )
        val warmBaseLab = AmbientAuraInterpolationContract.argbToOklab(
            GalleryAmbientOpticsCohesionContract.WARM_CHARCOAL_BASE_ARGB,
        )
        for (gray in lowSatColors) {
            val spec = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
                currentDominantArgb = gray,
                neighborDominantArgb = gray,
                deckOffsetFraction = 0.5f,
            )
            assertTrue(
                "极端低饱和照片(${Integer.toHexString(gray)})彩度应收敛至接近暖炭灰基底: ${spec.blendedOklabChroma}",
                spec.blendedOklabChroma <= 0.015f,
            )
            assertTrue(
                "极端低饱和照片明度应贴近暖炭灰基底(${warmBaseLab.l})，避免纯白泛灰发白: ${spec.blendedOklabL}",
                abs(spec.blendedOklabL - warmBaseLab.l) < 0.04f,
            )
            assertTrue(
                "极端低饱和照片漫反射权重应自动收敛至低权重: ${spec.bounceWeight}",
                spec.bounceWeight <= 0.055f,
            )
        }

        // 极端高饱和荧光色：彩度硬封顶且明度锁定在温润哑光区间
        val neonColors = listOf(
            0xFFFF00FF.toInt(),
            0xFF00FF00.toInt(),
            0xFF00FFFF.toInt(),
            0xFFFF0000.toInt(),
        )
        for (neon in neonColors) {
            val spec = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
                currentDominantArgb = neon,
                neighborDominantArgb = 0xFF00FFFF.toInt(),
                deckOffsetFraction = 0.5f,
            )
            assertTrue(
                "极端高饱和色漫反射彩度(${spec.blendedOklabChroma})必须 <= MAX_WALL_OKLAB_CHROMA",
                spec.blendedOklabChroma <= GalleryAmbientOpticsCohesionContract.MAX_WALL_OKLAB_CHROMA + 1e-4f,
            )
            assertTrue(
                "极端高饱和色明度(${spec.blendedOklabL})必须落在安全哑光区间",
                spec.blendedOklabL in GalleryAmbientOpticsCohesionContract.MIN_WALL_OKLAB_LIGHTNESS..
                    GalleryAmbientOpticsCohesionContract.MAX_WALL_OKLAB_LIGHTNESS,
            )
            assertTrue(spec.bounceWeight <= GalleryAmbientOpticsCohesionContract.MAX_WALL_BOUNCE_WEIGHT)
        }
    }

    @Test
    fun thermalGuard_returnsDeterministicZeroJitterStaticSafeSpec() {
        val fractions = listOf(-1.0f, -0.4f, 0.0f, 0.25f, 0.5f, 0.78f, 1.0f, Float.NaN)
        val first = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
            currentDominantArgb = 0xFFD97736.toInt(),
            neighborDominantArgb = 0xFF2858B8.toInt(),
            deckOffsetFraction = 0.0f,
            renderTier = CraftRenderTier.THERMAL_GUARD,
            requestedBounceWeight = 0.12f,
        )
        assertTrue(first.isThermalStaticFallback)
        assertEquals(0f, first.effectiveBlendFraction, 1e-6f)
        assertEquals(GalleryAmbientOpticsCohesionContract.WARM_CHARCOAL_BASE_ARGB, first.tintArgb)
        assertTrue(first.bounceWeight <= GalleryAmbientOpticsCohesionContract.MAX_WALL_BOUNCE_WEIGHT)
        assertSame(GalleryAmbientOpticsCohesionContract.THERMAL_GUARD_STATIC_WALL_SPEC, first)

        // 无论如何滑动偏移或更换邻卡，THERMAL_GUARD 下输出恒定零抖动
        for (f in fractions) {
            val next = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
                currentDominantArgb = 0xFFFF3366.toInt(),
                neighborDominantArgb = 0xFF11AAFF.toInt(),
                deckOffsetFraction = f,
                renderTier = CraftRenderTier.THERMAL_GUARD,
            )
            assertSame(GalleryAmbientOpticsCohesionContract.THERMAL_GUARD_STATIC_WALL_SPEC, next)
        }
    }

    @Test
    fun frameMaterialOpticalResponse_invariantsAcrossThreeMaterialsUnder3600K() {
        val walnut = GalleryAmbientOpticsCohesionContract.resolveFrameOpticalResponse(MuseumFrameStyle.WALNUT)
        val ebony = GalleryAmbientOpticsCohesionContract.resolveFrameOpticalResponse(MuseumFrameStyle.MATTE_EBONY)
        val bronze = GalleryAmbientOpticsCohesionContract.resolveFrameOpticalResponse(MuseumFrameStyle.BRUSHED_BRONZE)

        // 默认 1.0x 射灯直接复用预分配常量（零堆分配）
        assertSame(GalleryAmbientOpticsCohesionContract.WALNUT_OPTICAL_SPEC, walnut)
        assertSame(GalleryAmbientOpticsCohesionContract.EBONY_OPTICAL_SPEC, ebony)
        assertSame(GalleryAmbientOpticsCohesionContract.BRONZE_OPTICAL_SPEC, bronze)

        // 三种材质统一 3600K 顶光色温标定
        assertEquals(3600, walnut.lightTemperatureKelvin)
        assertEquals(3600, ebony.lightTemperatureKelvin)
        assertEquals(3600, bronze.lightTemperatureKelvin)

        // 物理镜面增益单调序：黑胡桃木（温润低反光） < 阳极黑曜石（克制掠射） < 拉丝青铜（柔金金属光泽）
        assertTrue(
            "镜面增益应满足 WALNUT(${walnut.specularGain}) < EBONY(${ebony.specularGain}) < BRONZE(${bronze.specularGain})",
            walnut.specularGain < ebony.specularGain && ebony.specularGain < bronze.specularGain,
        )

        // 物理粗糙度单调序：拉丝青铜 < 阳极黑曜石 < 黑胡桃木哑光木蜡油
        assertTrue(
            "粗糙度应满足 BRONZE(${bronze.roughness}) < EBONY(${ebony.roughness}) < WALNUT(${walnut.roughness})",
            bronze.roughness < ebony.roughness && ebony.roughness < walnut.roughness,
        )

        // 各向异性权重：拉丝青铜显著最高
        assertTrue(
            "拉丝青铜各向异性权重(${bronze.anisotropyWeight})应显著高于黑胡桃木与阳极黑曜石",
            bronze.anisotropyWeight > 0.50f &&
                bronze.anisotropyWeight > walnut.anisotropyWeight &&
                bronze.anisotropyWeight > ebony.anisotropyWeight,
        )

        // 掠射高光色温特征：黑胡桃木暖琥珀(R>G>B)、阳极黑曜石冷石墨(B>R)、拉丝青铜柔金(R>G>B)
        assertTrue("黑胡桃木高光应呈暖琥珀 R > G > B", isWarmTone(walnut.grazingHighlightArgb))
        assertTrue("阳极黑曜石高光应呈冷石墨 B > R", isCoolTone(ebony.grazingHighlightArgb))
        assertTrue("拉丝青铜高光应呈柔金 R > G > B", isWarmTone(bronze.grazingHighlightArgb))

        // 卡纸边缘提亮系数与防眩玻璃耦合系数均位于物理安全区间
        for (spec in listOf(walnut, ebony, bronze)) {
            assertTrue(spec.matBevelEdgeBoost in 0.85f..1.25f)
            assertTrue(spec.glassGlintCohesionScale in 0.80f..1.15f)
        }

        // THERMAL_GUARD 下同样保持单调序且镜面增益温和收低
        val walnutTh = GalleryAmbientOpticsCohesionContract.resolveFrameOpticalResponse(
            MuseumFrameStyle.WALNUT,
            CraftRenderTier.THERMAL_GUARD,
        )
        val ebonyTh = GalleryAmbientOpticsCohesionContract.resolveFrameOpticalResponse(
            MuseumFrameStyle.MATTE_EBONY,
            CraftRenderTier.THERMAL_GUARD,
        )
        val bronzeTh = GalleryAmbientOpticsCohesionContract.resolveFrameOpticalResponse(
            MuseumFrameStyle.BRUSHED_BRONZE,
            CraftRenderTier.THERMAL_GUARD,
        )
        assertTrue(walnutTh.specularGain < walnut.specularGain)
        assertTrue(walnutTh.specularGain < ebonyTh.specularGain && ebonyTh.specularGain < bronzeTh.specularGain)
    }

    @Test
    fun defenseAgainstNaNInfinityIllegalArgbAndOutOfBoundsIndices() {
        val badOffsets = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -100f, 100f)
        for (offset in badOffsets) {
            val spec = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
                currentDominantArgb = 0xFFD97736.toInt(),
                neighborDominantArgb = 0xFF2858B8.toInt(),
                deckOffsetFraction = offset,
            )
            assertTrue(spec.red.isFinite() && spec.red in 0f..1f)
            assertTrue(spec.green.isFinite() && spec.green in 0f..1f)
            assertTrue(spec.blue.isFinite() && spec.blue in 0f..1f)
            assertTrue(spec.bounceWeight.isFinite() && spec.bounceWeight in 0f..0.12f)
            assertTrue(spec.blendedOklabL.isFinite())
            assertTrue(spec.blendedOklabChroma.isFinite())
            assertTrue(spec.effectiveBlendFraction.isFinite() && spec.effectiveBlendFraction in 0f..1f)
        }

        // 非法透明 ARGB 与 null 安全回退至暖炭灰基底
        val transparentSpec = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
            currentDominantArgb = 0x00FF0000,
            neighborDominantArgb = 0x0800FF00,
            deckOffsetFraction = 0.5f,
        )
        assertSame(GalleryAmbientOpticsCohesionContract.NEUTRAL_WARM_CHARCOAL_SPEC, transparentSpec)

        val nullSpec = GalleryAmbientOpticsCohesionContract.computeBlendedWallTint(
            currentDominantArgb = null,
            neighborDominantArgb = null,
            deckOffsetFraction = 0.5f,
        )
        assertSame(GalleryAmbientOpticsCohesionContract.NEUTRAL_WARM_CHARCOAL_SPEC, nullSpec)

        // 空列表与越界索引全量防御
        val emptyDeck = GalleryAmbientOpticsCohesionContract.computeBlendedWallTintForDeck(
            dominantArgbList = emptyList(),
            activeIndex = -3,
            deckOffsetFraction = 0.5f,
        )
        assertSame(GalleryAmbientOpticsCohesionContract.NEUTRAL_WARM_CHARCOAL_SPEC, emptyDeck)

        val paletteList = listOf<Int?>(0xFFD97736.toInt(), 0xFF2858B8.toInt(), 0xFF2E8B57.toInt())
        val negativeIdx = GalleryAmbientOpticsCohesionContract.computeBlendedWallTintForDeck(
            dominantArgbList = paletteList,
            activeIndex = -10,
            deckOffsetFraction = -0.6f,
        )
        val overflowIdx = GalleryAmbientOpticsCohesionContract.computeBlendedWallTintForDeck(
            dominantArgbList = paletteList,
            activeIndex = 999,
            deckOffsetFraction = 0.6f,
        )
        assertTrue(negativeIdx.bounceWeight in 0f..0.12f)
        assertTrue(overflowIdx.bounceWeight in 0f..0.12f)
        assertEquals(0f, negativeIdx.effectiveBlendFraction, 1e-6f)
        assertEquals(0f, overflowIdx.effectiveBlendFraction, 1e-6f)

        // 画框光学响应对 NaN / Infinity / 负射灯强度防御
        for (badIntensity in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -5f, 100f)) {
            for (style in MuseumFrameStyle.entries) {
                val res = GalleryAmbientOpticsCohesionContract.resolveFrameOpticalResponse(
                    frameStyle = style,
                    spotlightIntensity = badIntensity,
                )
                assertTrue(res.specularGain.isFinite() && res.specularGain in 0.10f..0.85f)
                assertTrue(res.roughness.isFinite() && res.roughness in 0.20f..0.85f)
                assertTrue(res.matBevelEdgeBoost.isFinite() && res.matBevelEdgeBoost in 0.85f..1.25f)
                assertTrue(res.glassGlintCohesionScale.isFinite() && res.glassGlintCohesionScale in 0.80f..1.15f)
            }
        }
    }

    private fun isWarmTone(argb: Int): Boolean {
        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF
        return r > g && g > b
    }

    private fun isCoolTone(argb: Int): Boolean {
        val r = (argb ushr 16) and 0xFF
        val b = argb and 0xFF
        return b > r
    }

    private fun naiveSrgbLerp(c1: Int, c2: Int, t: Float): Int {
        val r1 = (c1 ushr 16) and 0xFF
        val g1 = (c1 ushr 8) and 0xFF
        val b1 = c1 and 0xFF
        val r2 = (c2 ushr 16) and 0xFF
        val g2 = (c2 ushr 8) and 0xFF
        val b2 = c2 and 0xFF
        val r = (r1 + (r2 - r1) * t).roundToInt().coerceIn(0, 255)
        val g = (g1 + (g2 - g1) * t).roundToInt().coerceIn(0, 255)
        val b = (b1 + (b2 - b1) * t).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
