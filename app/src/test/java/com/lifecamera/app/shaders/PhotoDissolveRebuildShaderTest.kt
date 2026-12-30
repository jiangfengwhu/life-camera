package com.lifecamera.app.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * 第 61 轮「高亮度 RGB 棱镜丝绸漏斗」着色器专项单元测试：
 * 全面验证漏斗收束几何、RGB 棱镜色散丝绸光纤束、底部光学汇聚光核包络、
 * 璀璨像素晶格结晶前沿、越界安全采样、1650ms 黄金显影时长与全部 AGSL/产品红线不变量。
 */
class PhotoDissolveRebuildShaderTest {

    @Test
    fun funnelGeometryConvergesAtBottomAnchorAndFlaresToFullWidthNearCrystallizationFront() {
        val shader = PhotoDissolveRebuildShader
        val src = shader.SOURCE

        // 1. 汇聚焦点严格锚定在画框内窗底部中央 float2(0.5, 0.96)
        assertEquals(0.5f, shader.FUNNEL_ANCHOR_X, 0.0001f)
        assertEquals(0.96f, shader.FUNNEL_ANCHOR_Y, 0.0001f)
        assertTrue("底颈半宽应在 0.04..0.07 紧束区间", shader.FUNNEL_NECK_HALF_WIDTH in 0.04f..0.07f)
        assertTrue("AGSL 必须锚定 anchor = float2(0.5, 0.96)", src.contains("float2 anchor = float2(0.5, 0.96);"))
        assertTrue("AGSL 必须定义漏斗包络函数 funnelHalfWidth", src.contains("float funnelHalfWidth("))
        assertTrue("AGSL 必须计算漏斗局部水平坐标 fx", src.contains("float fx = clamp("))
        assertTrue("AGSL 必须对漏斗外围施加柔和归零包络 funnelEnvelope", src.contains("funnelEnvelope"))

        // 2. 数学同构校验：底颈紧束 -> 中段舒展 -> 结晶前沿优雅展开至原图全宽
        val frontY = 0.28f
        val neckHalfW = shader.computeFunnelHalfWidth(uvY = 0.96f, frontY = frontY)
        val lowerMidHalfW = shader.computeFunnelHalfWidth(uvY = 0.72f, frontY = frontY)
        val upperMidHalfW = shader.computeFunnelHalfWidth(uvY = 0.48f, frontY = frontY)
        val frontHalfW = shader.computeFunnelHalfWidth(uvY = frontY, frontY = frontY)

        assertTrue("底颈处必须紧束在 0.04..0.07，实际=$neckHalfW", neckHalfW in 0.04f..0.07f)
        assertTrue(
            "漏斗宽度必须随高度由底颈向结晶前沿单调展开: $neckHalfW < $lowerMidHalfW < $upperMidHalfW < $frontHalfW",
            neckHalfW < lowerMidHalfW && lowerMidHalfW < upperMidHalfW && upperMidHalfW < frontHalfW,
        )
        assertTrue("接近结晶前沿时漏斗半宽必须覆盖原图全宽 (>= 0.50)，实际=$frontHalfW", frontHalfW >= 0.50f)
    }

    @Test
    fun luminousRgbPrismaticSilkFilamentsHaveThreeParallaxStrataAndHdrDispersion() {
        val shader = PhotoDissolveRebuildShader
        val src = shader.SOURCE

        // 1. 三层视差列数严格对标（远景 180 / 中景 95 / 前景 42）与 HDR 核心能量提亮区间（1.5x - 2.3x）
        assertEquals(180f, shader.FAR_STRATUM_COLUMNS, 0.001f)
        assertEquals(95f, shader.MID_STRATUM_COLUMNS, 0.001f)
        assertEquals(42f, shader.NEAR_STRATUM_COLUMNS, 0.001f)
        assertTrue("HDR 提亮下界应为 1.5x", shader.CORE_HDR_BOOST_MIN >= 1.5f)
        assertTrue("HDR 提亮上界应达 2.3x", shader.CORE_HDR_BOOST_MAX <= 2.3f && shader.NEAR_SPECULAR_TIP_BOOST in 1.5f..2.3f)

        // 2. AGSL 源码包含三层棱镜漏斗光纤层、RGB 切线/法线色散、宝石光谱增艳与暗底放射微芒
        assertTrue("必须定义 evalPrismaticFunnelStratum", src.contains("float4 evalPrismaticFunnelStratum("))
        assertTrue("必须包含远景 180 列微丝层", src.contains("180.0") && src.contains("farStratum"))
        assertTrue("必须包含中景 95 列主力彩针层", src.contains("95.0") && src.contains("midStratum"))
        assertTrue("必须包含前景 42 列高亮主丝层", src.contains("42.0") && src.contains("nearStratum"))
        assertTrue("必须包含 RGB 三通道微偏移色散 (hR/hG/hB 与 latDisp/tanDisp)", src.contains("latDisp") && src.contains("tanDisp") && src.contains("prismProfile"))
        assertTrue("必须包含宝石级彩针光谱增艳 prismJewelTint", src.contains("float3 prismJewelTint("))
        assertTrue("必须包含暗背景放射微光丝线 rayPattern", src.contains("rayPattern") && src.contains("rayColor"))
    }

    @Test
    fun bottomOpticalCoreIgnitesSustainsAndDecaysCleanlyToZeroBeforeSettle() {
        val shader = PhotoDissolveRebuildShader
        val src = shader.SOURCE

        // 1. 源码包含底部亮白椭圆核芯、香槟金内晕与左右微分离 RGB 棱镜光斑
        assertTrue("必须定义底部光学光核函数 evalBottomOpticalCoreAndRays", src.contains("float3 evalBottomOpticalCoreAndRays("))
        assertTrue("必须包含亮白椭圆核芯 whiteCore 与暖香槟金内晕 champagneHalo", src.contains("whiteCore") && src.contains("champagneHalo"))
        assertTrue("必须包含左右微分离 RGB 棱镜色散光斑", src.contains("prismLeftCyan") && src.contains("prismRightWarm"))

        // 2. 进度包络精确校验：0.0..0.16 平滑点燃 -> 0.16..0.72 持续璀璨 -> 0.72..0.92 干净回落归零
        assertEquals(0.16f, shader.OPTICAL_CORE_IGNITE_END, 0.0001f)
        assertEquals(0.72f, shader.OPTICAL_CORE_DECAY_START, 0.0001f)
        assertEquals(0.92f, shader.OPTICAL_CORE_DECAY_END, 0.0001f)

        assertEquals(0f, shader.computeOpticalCoreIntensity(0.0f), 0.0001f)
        assertEquals(0f, shader.computeOpticalCoreIntensity(0.001f), 0.0001f)

        val igniteMid = shader.computeOpticalCoreIntensity(0.08f)
        val sustainStart = shader.computeOpticalCoreIntensity(0.18f)
        val sustainMid = shader.computeOpticalCoreIntensity(0.45f)
        val sustainEnd = shader.computeOpticalCoreIntensity(0.70f)
        val decayMid = shader.computeOpticalCoreIntensity(0.82f)

        assertTrue("点燃段 0.08 应平滑上升: $igniteMid", igniteMid in 0.25f..0.75f)
        assertTrue("主流动段 0.18..0.70 应持续璀璨达峰: $sustainStart / $sustainMid / $sustainEnd", sustainStart >= 0.99f && sustainMid >= 0.99f && sustainEnd >= 0.99f)
        assertTrue("回落段 0.82 应平滑衰减: $decayMid", decayMid in 0.20f..0.80f)

        // 3. >= 0.92 必须绝对归零，绝不在成片留下光斑残影
        for (settledP in listOf(0.92f, 0.95f, 0.995f, 1.0f)) {
            assertEquals("进度 $settledP 时底部光核必须严格归零", 0f, shader.computeOpticalCoreIntensity(settledP), 0.0001f)
        }
    }

    @Test
    fun sparklingPixelMosaicCrystallizationFrontAndSafeSamplingPreserveInvariants() {
        val shader = PhotoDissolveRebuildShader
        val src = shader.SOURCE

        // 1. 4-7px 高密度像素晶格结晶前沿 + 1:1 零位移真实原图
        assertEquals(4.0f, shader.MOSAIC_CELL_MIN_PX, 0.001f)
        assertEquals(7.0f, shader.MOSAIC_CELL_MAX_PX, 0.001f)
        assertTrue("必须包含 4-7px 像素晶格量化 mosaicCellPx", src.contains("mosaicCellPx") && src.contains("4.0, 7.0"))
        assertTrue("必须包含活跃闪烁晶格带 crystalFrontSparkle", src.contains("crystalFrontSparkle") && src.contains("sparkleMask"))
        assertTrue("已结晶区域必须严格 1:1 原位采样真实原图", src.contains("uContent.eval(min(fragCoord, res - float2(1.0)))"))

        // 2. 越界安全采样 samplePhotoSafe 与 #010102 黑曜石负空间
        assertTrue("必须定义 samplePhotoSafe", src.contains("float4 samplePhotoSafe(float2 uvCoord, float2 res)"))
        assertTrue(
            "samplePhotoSafe 越界必须直接返回 float4(0.0)",
            src.contains("if (uvCoord.x < 0.0 || uvCoord.x > 1.0 || uvCoord.y < 0.0 || uvCoord.y > 1.0)") &&
                src.contains("return float4(0.0);"),
        )
        assertTrue("必须保留 #010102 黑曜石负空间基底", src.contains("obsidianBackdrop") && src.contains("0.00392"))

        assertFalse(shader.isSampleInBounds(-0.01f, 0.5f))
        assertFalse(shader.isSampleInBounds(1.01f, 0.5f))
        assertFalse(shader.isSampleInBounds(0.5f, -0.01f))
        assertFalse(shader.isSampleInBounds(0.5f, 1.01f))
        assertTrue(shader.isSampleInBounds(0.5f, 0.5f))

        // 3. 原位结晶前沿自上而下推进且具有横向波浪起伏
        val front0 = shader.computeRevealWaveFrontY(0.5f, 0.0f)
        val frontMid = shader.computeRevealWaveFrontY(0.5f, 0.50f)
        val front1 = shader.computeRevealWaveFrontY(0.5f, 1.0f)
        assertTrue("结晶前沿必须自上而下推进: $front0 -> $frontMid -> $front1", front0 < 0f && front0 < frontMid && frontMid < front1 && front1 > 1f)
        assertTrue(
            "结晶前沿应具柔和横向起伏",
            abs(shader.computeRevealWaveFrontY(0.2f, 0.45f) - shader.computeRevealWaveFrontY(0.75f, 0.45f)) > 0.01f,
        )
    }

    @Test
    fun goldenDuration1650msAndAllAgslProductRedlinesAreStrictlyEnforced() {
        val shader = PhotoDissolveRebuildShader
        val src = shader.SOURCE
        val lowerSrc = src.lowercase()

        // 1. 1650ms 黄金显影时长
        assertEquals(1650, shader.TOTAL_DURATION_MS)
        assertEquals(0.018f, shader.OLED_TPDF_DITHER_AMPLITUDE, 0.0001f)

        // 2. Android 13+ (minSdk = 33) 守卫与安全回退
        assertFalse(shader.isAgslSupported(sdkInt = 32))
        assertTrue(shader.isAgslSupported(sdkInt = 33))
        assertNull(shader.createRuntimeShaderOrNull(sdkInt = 32))
        assertNull(shader.createRenderEffectOrNull(null, 800f, 1000f, 0.5f, 0.5f, sdkInt = 33))

        // 3. 零偏导、Premultiplied Alpha、0.018 TPDF 抖动、首尾早退与越界透明守卫
        assertFalse("AGSL 严禁 dFdx", src.contains("dFdx"))
        assertFalse("AGSL 严禁 dFdy", src.contains("dFdy"))
        assertFalse("AGSL 严禁 fwidth", src.contains("fwidth"))
        assertTrue("必须输出 Premultiplied Alpha", src.contains("premulRgb"))
        assertTrue("必须保留 0.018 TPDF 抖动", src.contains("0.018"))
        assertTrue("必须首尾早退直出原图", src.contains("if (p <= 0.001 || p >= 0.995)"))
        assertTrue(
            "必须包含 fragCoord 越界透明守卫",
            src.contains("fragCoord.x < 0.0 || fragCoord.y < 0.0 || fragCoord.x >= res.x || fragCoord.y >= res.y") &&
                src.contains("return half4(0.0);"),
        )

        // 4. 严禁 35mm 胶片带、齿孔、散景等无关特效
        val forbidden = listOf("sprocket", "filmstrip", "bokeh", "sdhexagon", "sdroundedbox", "godray", "volumetric")
        for (keyword in forbidden) {
            assertFalse("严禁包含 $keyword", lowerSrc.contains(keyword))
        }
    }

    @Test
    fun midSectionRgbPrismJewelDispersionAndLowSaturationTensionMeetOpticalContract() {
        val shader = PhotoDissolveRebuildShader
        val src = shader.SOURCE

        // 1. 中段与前景主丝横/纵向 RGB 棱镜色散分离度契约常量
        assertTrue("中景主力彩针横向色散应较第 61 轮 (0.125) 显著增强", shader.MID_STRATUM_DISPERSION_STRENGTH >= 0.19f)
        assertTrue("前景高亮主丝横向色散应较第 61 轮 (0.165) 显著增强", shader.NEAR_STRATUM_DISPERSION_STRENGTH >= 0.24f)
        assertTrue("纵向切线色散系数应增强至 >= 0.07", shader.TANGENTIAL_DISPERSION_RATIO >= 0.07f)
        assertEquals(0.45f, shader.MIN_PRISM_DISPERSION_TENSION, 0.0001f)
        assertTrue("低饱和度场景棱镜张力应抬升至 >= 0.75", shader.LOW_SAT_PRISM_DISPERSION_TENSION >= 0.75f)

        // 2. AGSL 源码包含精确宝石光谱色值（电光青 #38D9FF / 炽琥珀金 #FFB347 / 宝石橙红 #FF5A36）与单丝双侧色散翼
        assertTrue("AGSL 必须包含电光青 #38D9FF (0.220, 0.851, 1.000)", src.contains("float3(0.220, 0.851, 1.000)"))
        assertTrue("AGSL 必须包含炽琥珀金 #FFB347 (1.000, 0.702, 0.278)", src.contains("float3(1.000, 0.702, 0.278)"))
        assertTrue("AGSL 必须包含宝石橙红 #FF5A36 (1.000, 0.353, 0.212)", src.contains("float3(1.000, 0.353, 0.212)"))
        assertTrue(
            "AGSL 必须包含单丝左右双侧棱镜色散翼与饱和度自适应张力",
            src.contains("leftCyanWing") && src.contains("rightWarmWing") && src.contains("bilateralPrism") && src.contains("jewelTension"),
        )
        assertTrue("AGSL 中段/前景必须注入增强色散强度 0.195 / 0.245 与纵向系数 0.072", src.contains("0.195") && src.contains("0.245") && src.contains("0.072"))

        // 3. 低饱和度场景保证 >= 45% 虹彩张力且高饱和场景平滑保留真实原图色彩呼应
        val grayTension = shader.computePrismDispersionTension(photoSaturation = 0.0f)
        val beigeIndoorTension = shader.computePrismDispersionTension(photoSaturation = 0.12f)
        val midSatTension = shader.computePrismDispersionTension(photoSaturation = 0.40f)
        val highSatTension = shader.computePrismDispersionTension(photoSaturation = 0.90f)

        assertTrue("极低饱和度灰景张力应 >= 0.75，实际=$grayTension", grayTension >= 0.75f)
        assertTrue("低饱和度米色室内景张力应显著高于高饱和景: $beigeIndoorTension > $midSatTension > $highSatTension", beigeIndoorTension > midSatTension && midSatTension > highSatTension)
        for (sat in listOf(0.0f, 0.1f, 0.25f, 0.5f, 0.75f, 1.0f)) {
            val tension = shader.computePrismDispersionTension(sat)
            assertTrue("饱和度 $sat 下棱镜色散张力必须 >= 0.45，实际=$tension", tension >= 0.45f)
        }
    }

    @Test
    fun bottomLateralPrismHaloRestrictedToLowerInnerWindowAndCrystallizationFrontHasBipolarContrast() {
        val shader = PhotoDissolveRebuildShader
        val src = shader.SOURCE

        // 1. 底部两侧冷青/暖琥珀棱镜微光晕严格限制在 y > 0.84 内窗区域，0.72..0.92 干净回落至 0.0
        assertEquals(0.84f, shader.BOTTOM_PRISM_HALO_MIN_Y, 0.0001f)
        assertTrue("AGSL 必须对底部两侧棱镜光晕施加 y > 0.84 门控 bottomPrismZone", src.contains("bottomPrismZone") && src.contains("smoothstep(0.84, 0.885, uv.y)"))

        for (upperY in listOf(0.10f, 0.50f, 0.80f, 0.84f)) {
            assertEquals("y=$upperY (<= 0.84) 区域绝不得出现底部两侧棱镜微光晕", 0f, shader.computeBottomPrismHaloMask(upperY, 0.45f), 0.0001f)
        }
        val activeBottomHalo = shader.computeBottomPrismHaloMask(uvY = 0.92f, progress = 0.45f)
        val decayingBottomHalo = shader.computeBottomPrismHaloMask(uvY = 0.92f, progress = 0.82f)
        val settledBottomHalo = shader.computeBottomPrismHaloMask(uvY = 0.92f, progress = 0.92f)
        assertTrue("中段主流动期 y > 0.84 底部棱镜微光晕应柔和显现，实际=$activeBottomHalo", activeBottomHalo >= 0.95f)
        assertTrue("进度 0.82 回落段底部棱镜微光晕应平滑衰减，实际=$decayingBottomHalo", decayingBottomHalo in 0.20f..0.80f)
        assertEquals("进度 >= 0.92 成片定格前底部棱镜微光晕必须严格归零", 0f, settledBottomHalo, 0.0001f)
        assertEquals("进度 1.0 成片绝无光晕残留", 0f, shader.computeBottomPrismHaloMask(0.95f, 1.0f), 0.0001f)

        // 2. 结晶前沿强化电光青白与暖金微闪烁双极对比，且不污染已结晶 1:1 原图
        assertTrue(
            "AGSL 结晶前沿应包含电光青白与暖金双极微闪烁对比",
            src.contains("frontCyanWhite") && src.contains("frontWarmGold") && src.contains("sparkleContrast"),
        )
    }
}
