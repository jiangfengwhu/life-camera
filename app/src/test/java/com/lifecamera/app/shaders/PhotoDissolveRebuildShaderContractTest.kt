package com.lifecamera.app.shaders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第 54 轮「像素针瀑布」原生 AGSL 着色器契约与静态源码审计测试：
 * 1. 验证越界采样严格安全归零（彻底根除顶部第 0 行 clamp 拉伸造成的泥色拉丝竖条）；
 * 2. 验证 2D 离散光纤针束函数（独立 2D 单元、高斯横向锐化、非对称水滴/针尖包络、黑曜石呼吸负空间）；
 * 3. 验证三层视差深度（260 / 136 / 68 列、前景 1.28× 真实原图光能、柔和微曲流场振幅 <= 0.012）；
 * 4. 验证照片严格 1:1 原位光学结晶波与能量守恒融合、三段丝绸节奏与 easeOutCubic 收束；
 * 5. 验证 Android 13+ AGSL 生产红线与对外 API 全量向后兼容。
 */
class PhotoDissolveRebuildShaderContractTest {

    @Test
    fun agslSourceEnforcesSafeOutOfBoundsZeroingAndForbidsEdgeStretchClamp() {
        val src = PhotoDissolveRebuildShader.SOURCE

        // 1. 必须包含安全越界采样函数 samplePhotoSafe，并在坐标超出 [0, 1] 时直接返回 float4(0.0)
        assertTrue("AGSL 必须定义 samplePhotoSafe", src.contains("float4 samplePhotoSafe(float2 uvCoord, float2 res)"))
        assertTrue(
            "samplePhotoSafe 必须在 uvCoord 超出 [0, 1] 时立即归零",
            src.contains("if (uvCoord.x < 0.0 || uvCoord.x > 1.0 || uvCoord.y < 0.0 || uvCoord.y > 1.0)") &&
                src.contains("return float4(0.0);"),
        )
        assertFalse(
            "严禁保留旧版强行 clamp(coord, 0, res - 1) 导致顶部泥色拉丝的 samplePhotoRgb",
            src.contains("samplePhotoRgb"),
        )

        // 2. 必须使用深邃黑曜石基底 #010102 (≈ 0.00392, 0.00392, 0.00784)
        assertTrue("必须包含 #010102 深邃黑曜石负空间基底", src.contains("obsidianBackdrop") && src.contains("0.00392"))

        // 3. 保留第 53 轮 fragCoord 越界透明守卫
        assertTrue(
            "必须保留 fragCoord 越界返回透明 half4(0.0) 守卫",
            src.contains("fragCoord.x < 0.0 || fragCoord.y < 0.0 || fragCoord.x >= res.x || fragCoord.y >= res.y") &&
                src.contains("return half4(0.0);"),
        )

        // 4. Kotlin 侧越界判定契约一致
        assertFalse(PhotoDissolveRebuildShader.isSampleInBounds(0.5f, -0.01f))
        assertFalse(PhotoDissolveRebuildShader.isSampleInBounds(0.5f, 1.01f))
        assertFalse(PhotoDissolveRebuildShader.isSampleInBounds(-0.001f, 0.5f))
        assertFalse(PhotoDissolveRebuildShader.isSampleInBounds(1.001f, 0.5f))
        assertTrue(PhotoDissolveRebuildShader.isSampleInBounds(0.0f, 0.0f))
        assertTrue(PhotoDissolveRebuildShader.isSampleInBounds(0.5f, 0.5f))
        assertTrue(PhotoDissolveRebuildShader.isSampleInBounds(1.0f, 1.0f))
    }

    @Test
    fun agslSourceImplements2dDiscreteFilamentsThreeLayerParallaxSilkCurvatureAndInPlaceCrystallization() {
        val src = PhotoDissolveRebuildShader.SOURCE

        // 1. 2D 离散光纤针束函数：独立 (colId, cellRow) 单元、高斯横向锐化与非对称水滴针尖包络
        assertTrue("必须定义 2D 离散光纤针束函数 evalFilamentStratum", src.contains("float4 evalFilamentStratum("))
        assertTrue("必须基于 2D 网格单元 (colId, cellRow) 生成独立随机性", src.contains("float2(colId, cellRow)"))
        assertTrue("横向必须使用超细高斯核 exp(-dx * dx * sharpness) 抗锯齿锐化", src.contains("exp(-dx * dx * sharpness)"))
        assertTrue("纵向必须包含针尖快速亮起与尾迹平滑指数衰减", src.contains("headRise") && src.contains("tailExp") && src.contains("tailCutoff"))

        // 2. 三层视差深度（远景 ~260 列 / 中景 ~136 列 / 前景 ~68 列且针尖 1.28x 真实原图光能）
        assertEquals(260f, PhotoDissolveRebuildShader.FAR_STRATUM_COLUMNS, 0.001f)
        assertEquals(136f, PhotoDissolveRebuildShader.MID_STRATUM_COLUMNS, 0.001f)
        assertEquals(68f, PhotoDissolveRebuildShader.NEAR_STRATUM_COLUMNS, 0.001f)
        assertEquals(1.28f, PhotoDissolveRebuildShader.NEAR_SPECULAR_TIP_BOOST, 0.001f)
        assertTrue("应包含远景 260 列微丝层", src.contains("260.0") && src.contains("farStratum"))
        assertTrue("应包含中景 136 列主针层", src.contains("136.0") && src.contains("midStratum"))
        assertTrue("应包含前景 68 列 1.28x 精锐光针层", src.contains("68.0") && src.contains("1.28") && src.contains("nearStratum"))

        // 3. 柔和微曲流场（振幅 <= 0.012 且定格归零）
        assertTrue(
            "柔和微曲流场最大振幅必须严格 <= 0.012",
            PhotoDissolveRebuildShader.MAX_SILK_CURVATURE_AMPLITUDE <= 0.012f,
        )
        assertTrue("应包含柔和微曲流场 silkCurveAmp 与 silkUv", src.contains("silkCurveAmp") && src.contains("silkUv"))

        // 4. 真实照片 1:1 原位光学结晶波与能量守恒融合
        assertTrue("必须定义原位结晶波函数 revealWave", src.contains("float revealWave(float x, float p)"))
        assertTrue("真实原图必须在精确原位 fragCoord 零位移采样", src.contains("uContent.eval(min(fragCoord, res - float2(1.0)))"))
        assertTrue("必须使用能量守恒 screenBlend 柔和融合防过曝", src.contains("float3 screenBlend("))
        assertTrue("第三段定格必须使用 easeOutCubic 温柔减速收束", src.contains("settleEaseOutCubic"))
    }

    @Test
    fun agslSourceObeysAllProductionRedlinesAndForbidsExtraEffects() {
        val src = PhotoDissolveRebuildShader.SOURCE
        val lowerSrc = src.lowercase()

        // 1. Android 13+ AGSL 生产硬规范
        assertFalse("严禁使用 dFdx", src.contains("dFdx"))
        assertFalse("严禁使用 dFdy", src.contains("dFdy"))
        assertFalse("严禁使用 fwidth", src.contains("fwidth"))
        assertTrue("必须包含首尾零开销早退直出原图", src.contains("if (p <= 0.001 || p >= 0.995)"))
        assertTrue("必须严格输出 Premultiplied Alpha", src.contains("premulRgb"))
        assertTrue("必须保留 0.018 TPDF OLED 暗部微抖动", src.contains("0.018"))

        // 2. 严禁残留胶片带、齿孔、体积光束、散景、色散、彩虹或琥珀染色
        val forbiddenKeywords = listOf(
            "sprocket",
            "filmstrip",
            "godray",
            "volumetric",
            "bokeh",
            "sdhexagon",
            "sdroundedbox",
            "chromatic",
            "rainbow",
            "amber",
            "developwash",
            "halidegrain",
        )
        for (keyword in forbiddenKeywords) {
            assertFalse("纯净像素针瀑布严禁残留 $keyword", lowerSrc.contains(keyword))
        }
    }

    @Test
    fun publicApiAndMathematicalContractsStayCompatibleAndMonotonic() {
        val shader = PhotoDissolveRebuildShader

        // 1. 时长与分界常量兼容
        assertEquals(1350, shader.TOTAL_DURATION_MS)
        assertEquals(0.22f, shader.STAGE1_END_PROGRESS, 0.0001f)
        assertEquals(0.78f, shader.STAGE2_END_PROGRESS, 0.0001f)
        assertEquals(0.001f, shader.IDLE_START_THRESHOLD, 0.0001f)
        assertEquals(0.995f, shader.COMPLETION_ZERO_THRESHOLD, 0.0001f)
        assertEquals(0.018f, shader.OLED_TPDF_DITHER_AMPLITUDE, 0.0001f)

        // 2. 首尾零开销跳过与外围光晕恒归零
        assertTrue(shader.shouldSkipEffect(0f))
        assertTrue(shader.shouldSkipEffect(0.001f))
        assertFalse(shader.shouldSkipEffect(0.15f))
        assertFalse(shader.shouldSkipEffect(0.50f))
        assertFalse(shader.shouldSkipEffect(0.90f))
        assertTrue(shader.shouldSkipEffect(0.995f))
        assertTrue(shader.isCompleteAndZeroed(0.995f))
        assertFalse(shader.isCompleteAndZeroed(0.95f))
        assertEquals(0f, shader.computeOuterAuraHaloIntensity(0.0f), 0.0001f)
        assertEquals(0f, shader.computeOuterAuraHaloIntensity(0.5f), 0.0001f)
        assertEquals(0f, shader.computeOuterAuraHaloIntensity(1.0f), 0.0001f)

        // 3. API < 33 安全回退返回 null
        assertFalse(shader.isAgslSupported(sdkInt = 32))
        assertTrue(shader.isAgslSupported(sdkInt = 33))
        assertNull(shader.createRuntimeShaderOrNull(sdkInt = 32))
        assertNull(shader.createRenderEffectOrNull(null, 800f, 1000f, 0.5f, 0.5f, sdkInt = 33))

        // 4. easeOutCubic 温柔减速曲线单调递增且呈上凸减速特征
        val e0 = shader.computeSettleEaseOutCubic(0.78f)
        val eMid = shader.computeSettleEaseOutCubic(0.89f)
        val e1 = shader.computeSettleEaseOutCubic(1.0f)
        assertEquals(0f, e0, 0.0001f)
        assertTrue("easeOutCubic 中点应快启慢收 (> 0.80)，实际=$eMid", eMid > 0.80f && eMid < 0.95f)
        assertEquals(1f, e1, 0.0001f)

        // 5. 原位结晶波在第二段自上而下优雅扫过全画面，且在水平方向具备柔和波浪起伏
        val frontStart = shader.computeRevealWaveFrontY(0.5f, 0.0f)
        val frontStage1End = shader.computeRevealWaveFrontY(0.5f, 0.22f)
        val frontMid = shader.computeRevealWaveFrontY(0.5f, 0.50f)
        val frontStage2End = shader.computeRevealWaveFrontY(0.5f, 0.78f)
        val frontEnd = shader.computeRevealWaveFrontY(0.5f, 1.0f)
        assertTrue("启幕起点结晶前沿应位于顶沿上方: $frontStart", frontStart < 0.0f)
        assertTrue(
            "结晶前沿必须随进度自上而下推进: $frontStart -> $frontStage1End -> $frontMid -> $frontStage2End -> $frontEnd",
            frontStart < frontStage1End && frontStage1End < frontMid && frontMid < frontStage2End && frontStage2End < frontEnd,
        )
        assertTrue("第二段结束时结晶前沿应已扫过底沿: $frontStage2End", frontStage2End > 1.0f)

        val waveLeft = shader.computeRevealWaveFrontY(0.20f, 0.50f)
        val waveRight = shader.computeRevealWaveFrontY(0.75f, 0.50f)
        assertTrue("原位结晶波应具备柔和横向起伏（非死板水平直线）", kotlin.math.abs(waveLeft - waveRight) > 0.01f)
    }
}
