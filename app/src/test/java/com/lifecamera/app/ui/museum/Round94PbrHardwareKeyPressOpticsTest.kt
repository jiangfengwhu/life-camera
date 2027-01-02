package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Round 94/100（3D 工业设计与材质工艺精修：全站 PBR 硬件按键 `PbrHardwarePillButton` 5 大材质风格与
 * `PbrHardwareRoundButton` 按压顶光微倒角收敛 + 槽内暖暗影收紧）纯 Kotlin JVM 单测：
 * 1. 校验 [PbrHardwareKeyPressOpticsSpec] 全部色值、基准透明度、`0f -> 1f` 顶沿受光衰减至 `35%` 与槽内 `#140F0A` 暖暗影收紧单调性及精确数值；
 * 2. 校验越界输入（负值、`>1f`、`Float.NaN`、`±Infinity`）的安全钳位逻辑；
 * 3. 静态源码守卫：确认 `PbrAssetControls.kt` 零新增 Compose 绘制画布、零禁用淡入淡出过渡、零组合期 `by animate*AsState` 委托，
 *    完整保留 R84 `pbrControlsTransformProbe` 与减弱动效 `snap()` 契约，且全仓 PBR 资产体积未增。
 */
class Round94PbrHardwareKeyPressOpticsTest {

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readSource(relativePath: String): String {
        val file = File(resolveAppRoot(), relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun specConstantsAndStylePaletteMatchIndustrialOpticsContract() {
        assertEquals(0.6f, PbrHardwareKeyPressOpticsSpec.TOP_BEVEL_WIDTH_DP, 1e-6f)
        assertEquals(0.65f, PbrHardwareKeyPressOpticsSpec.TOP_BEVEL_PRESSED_ATTENUATION, 1e-6f)
        assertEquals(0.35f, PbrHardwareKeyPressOpticsSpec.TOP_BEVEL_PRESSED_MIN_FACTOR, 1e-6f)

        assertEquals(0xFFFFF8EEL, PbrHardwareKeyPressOpticsSpec.topBevelColorArgb(PbrHardwarePillStyle.OBSIDIAN))
        assertEquals(0xFFFFFFFFL, PbrHardwareKeyPressOpticsSpec.topBevelColorArgb(PbrHardwarePillStyle.IVORY))
        assertEquals(0xFFFFFFFFL, PbrHardwareKeyPressOpticsSpec.topBevelColorArgb(PbrHardwarePillStyle.IVORY_BAR))
        assertEquals(0xFFFFF3D6L, PbrHardwareKeyPressOpticsSpec.topBevelColorArgb(PbrHardwarePillStyle.BRASS))
        assertEquals(0xFFFFEDE0L, PbrHardwareKeyPressOpticsSpec.topBevelColorArgb(PbrHardwarePillStyle.TERRACOTTA_BAR))
        assertEquals(0xFFFFF8EEL, PbrHardwareKeyPressOpticsSpec.ROUND_TOP_BEVEL_ARGB)

        assertEquals(0.14f, PbrHardwareKeyPressOpticsSpec.baseTopBevelAlpha(PbrHardwarePillStyle.OBSIDIAN), 1e-6f)
        assertEquals(0.34f, PbrHardwareKeyPressOpticsSpec.baseTopBevelAlpha(PbrHardwarePillStyle.IVORY), 1e-6f)
        assertEquals(0.34f, PbrHardwareKeyPressOpticsSpec.baseTopBevelAlpha(PbrHardwarePillStyle.IVORY_BAR), 1e-6f)
        assertEquals(0.28f, PbrHardwareKeyPressOpticsSpec.baseTopBevelAlpha(PbrHardwarePillStyle.BRASS), 1e-6f)
        assertEquals(0.24f, PbrHardwareKeyPressOpticsSpec.baseTopBevelAlpha(PbrHardwarePillStyle.TERRACOTTA_BAR), 1e-6f)
        assertEquals(0.22f, PbrHardwareKeyPressOpticsSpec.ROUND_TOP_BEVEL_BASE_ALPHA, 1e-6f)

        assertEquals(0xFF140F0AL, PbrHardwareKeyPressOpticsSpec.RECESS_SHADOW_WARM_ARGB)
        assertEquals(0.09f, PbrHardwareKeyPressOpticsSpec.PILL_RECESS_SHADOW_MAX_ALPHA, 1e-6f)
        assertEquals(0.10f, PbrHardwareKeyPressOpticsSpec.ROUND_RECESS_SHADOW_MAX_ALPHA, 1e-6f)
    }

    @Test
    fun topBevelAlphaAttenuatesMonotonicallyTo35PercentAcrossAllFivePillStylesAndRoundKey() {
        val expectedBaseByStyle = mapOf(
            PbrHardwarePillStyle.OBSIDIAN to 0.14f,
            PbrHardwarePillStyle.IVORY to 0.34f,
            PbrHardwarePillStyle.IVORY_BAR to 0.34f,
            PbrHardwarePillStyle.BRASS to 0.28f,
            PbrHardwarePillStyle.TERRACOTTA_BAR to 0.24f,
        )
        assertEquals(
            "应覆盖全部 5 种 PbrHardwarePillStyle",
            PbrHardwarePillStyle.entries.size,
            expectedBaseByStyle.size,
        )

        val steps = (0..20).map { it / 20f }

        for ((style, baseAlpha) in expectedBaseByStyle) {
            var prev = Float.POSITIVE_INFINITY
            for (p in steps) {
                val alpha = PbrHardwareKeyPressOpticsSpec.resolveTopBevelAlpha(style, p)
                val expected = baseAlpha * (1f - 0.65f * p)
                assertEquals("style=$style, p=$p 顶沿微倒角透明度应精确匹配公式", expected, alpha, 1e-6f)
                assertTrue("style=$style 按压加深时顶沿高光必须严格单调递减（prev=$prev, curr=$alpha）", alpha < prev)
                prev = alpha
            }

            // 静止态 (0f)、中段 (0.5f)、完全按下态 (1f -> 35%)
            assertEquals(baseAlpha, PbrHardwareKeyPressOpticsSpec.resolveTopBevelAlpha(style, 0f), 1e-6f)
            assertEquals(baseAlpha * 0.675f, PbrHardwareKeyPressOpticsSpec.resolveTopBevelAlpha(style, 0.5f), 1e-6f)
            assertEquals(baseAlpha * 0.35f, PbrHardwareKeyPressOpticsSpec.resolveTopBevelAlpha(style, 1f), 1e-6f)

            // 边界与非有限值钳位
            assertEquals(baseAlpha, PbrHardwareKeyPressOpticsSpec.resolveTopBevelAlpha(style, -0.4f), 1e-6f)
            assertEquals(baseAlpha * 0.35f, PbrHardwareKeyPressOpticsSpec.resolveTopBevelAlpha(style, 1.8f), 1e-6f)
            assertEquals(baseAlpha, PbrHardwareKeyPressOpticsSpec.resolveTopBevelAlpha(style, Float.NaN), 1e-6f)
            assertEquals(baseAlpha, PbrHardwareKeyPressOpticsSpec.resolveTopBevelAlpha(style, Float.POSITIVE_INFINITY), 1e-6f)
            assertEquals(baseAlpha, PbrHardwareKeyPressOpticsSpec.resolveTopBevelAlpha(style, Float.NEGATIVE_INFINITY), 1e-6f)
        }

        // 圆形金属键 PbrHardwareRoundButton
        val roundBase = 0.22f
        var prevRound = Float.POSITIVE_INFINITY
        for (p in steps) {
            val alpha = PbrHardwareKeyPressOpticsSpec.resolveRoundTopBevelAlpha(p)
            val expected = roundBase * (1f - 0.65f * p)
            assertEquals("roundKey p=$p 顶沿微倒角透明度应精确匹配公式", expected, alpha, 1e-6f)
            assertTrue("roundKey 按压加深时顶沿高光必须严格单调递减", alpha < prevRound)
            prevRound = alpha
        }
        assertEquals(roundBase, PbrHardwareKeyPressOpticsSpec.resolveRoundTopBevelAlpha(0f), 1e-6f)
        assertEquals(roundBase * 0.675f, PbrHardwareKeyPressOpticsSpec.resolveRoundTopBevelAlpha(0.5f), 1e-6f)
        assertEquals(roundBase * 0.35f, PbrHardwareKeyPressOpticsSpec.resolveRoundTopBevelAlpha(1f), 1e-6f)
        assertEquals(roundBase, PbrHardwareKeyPressOpticsSpec.resolveRoundTopBevelAlpha(-1f), 1e-6f)
        assertEquals(roundBase * 0.35f, PbrHardwareKeyPressOpticsSpec.resolveRoundTopBevelAlpha(3.5f), 1e-6f)
        assertEquals(roundBase, PbrHardwareKeyPressOpticsSpec.resolveRoundTopBevelAlpha(Float.NaN), 1e-6f)
        assertEquals(roundBase, PbrHardwareKeyPressOpticsSpec.resolveRoundTopBevelAlpha(Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(roundBase, PbrHardwareKeyPressOpticsSpec.resolveRoundTopBevelAlpha(Float.NEGATIVE_INFINITY), 1e-6f)
    }

    @Test
    fun recessShadowAlphaTightensMonotonicallyAndClampsNonFiniteInputsSafely() {
        val steps = (0..20).map { it / 20f }

        // 1. 胶囊长键 (isRoundKey = false): 0f -> 0.09f
        var prevPill = -1f
        for (p in steps) {
            val alpha = PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(isRoundKey = false, pressProgress = p)
            assertEquals(0.09f * p, alpha, 1e-6f)
            assertTrue("胶囊长键槽内暖暗影必须严格单调递增", alpha > prevPill)
            prevPill = alpha
        }
        assertEquals(0f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(false, 0f), 1e-6f)
        assertEquals(0.045f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(false, 0.5f), 1e-6f)
        assertEquals(0.09f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(false, 1f), 1e-6f)
        assertEquals(0f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(false, -0.5f), 1e-6f)
        assertEquals(0.09f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(false, 2.2f), 1e-6f)
        assertEquals(0f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(false, Float.NaN), 1e-6f)
        assertEquals(0f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(false, Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(0f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(false, Float.NEGATIVE_INFINITY), 1e-6f)

        // 2. 圆形金属键 (isRoundKey = true): 0f -> 0.10f
        var prevRound = -1f
        for (p in steps) {
            val alpha = PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(isRoundKey = true, pressProgress = p)
            assertEquals(0.10f * p, alpha, 1e-6f)
            assertTrue("圆形金属键槽内暖暗影必须严格单调递增", alpha > prevRound)
            prevRound = alpha
        }
        assertEquals(0f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(true, 0f), 1e-6f)
        assertEquals(0.05f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(true, 0.5f), 1e-6f)
        assertEquals(0.10f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(true, 1f), 1e-6f)
        assertEquals(0f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(true, -0.25f), 1e-6f)
        assertEquals(0.10f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(true, 4.0f), 1e-6f)
        assertEquals(0f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(true, Float.NaN), 1e-6f)
        assertEquals(0f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(true, Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(0f, PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(true, Float.NEGATIVE_INFINITY), 1e-6f)
    }

    @Test
    fun sourceContractGuardsZeroCanvasZeroForbiddenTransitionsAndR84Invariants() {
        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")

        // 1. 工程红线：严禁新增 Compose 绘制画布与禁用过渡
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("PbrAssetControls.kt 严禁新增 Compose 绘制画布", controlsSrc.contains(forbiddenCanvas))
        assertFalse("PbrAssetControls.kt 严禁使用 fadeIn(", controlsSrc.contains(forbiddenFadeIn))
        assertFalse("PbrAssetControls.kt 严禁使用 fadeOut(", controlsSrc.contains(forbiddenFadeOut))
        assertFalse("PbrAssetControls.kt 严禁使用 Crossfade(", controlsSrc.contains(forbiddenCrossfade))

        // 2. 完整保留 R84 组合期零重组与减弱动效 snap() 契约
        val animateAsStateDelegateRegex = Regex("""by\s+animate(?:Float|Dp|Color|Int|Offset)AsState\s*\(""")
        assertEquals(
            "PbrAssetControls.kt 全文件须严格保持 0 处组合期 by animate*AsState 委托",
            0,
            animateAsStateDelegateRegex.findAll(controlsSrc).count(),
        )
        assertTrue(
            "PbrAssetControls.kt 须完整保留 R84 pbrControlsTransformProbe 探针与 rememberPbrControlsReducedMotion / snap()",
            controlsSrc.contains("internal var pbrControlsTransformProbe: ((String, Float) -> Unit)? = null") &&
                controlsSrc.contains("fun rememberPbrControlsReducedMotion(") &&
                Regex("""\bsnap\s*\(\s*\)""").findAll(controlsSrc).count() >= 7,
        )

        // 3. 校验 PbrHardwarePillButton 与 PbrHardwareRoundButton 接入 drawWithCache + onDrawWithContent、CircleShape 内沿与向后兼容参数
        val pillStart = controlsSrc.indexOf("fun PbrHardwarePillButton(")
        val roundStart = controlsSrc.indexOf("fun PbrHardwareRoundButton(")
        assertTrue("应定位到 PbrHardwarePillButton 与 PbrHardwareRoundButton 定义", pillStart > 0 && roundStart > pillStart)

        val pillBody = controlsSrc.substring(pillStart, roundStart)
        val roundBody = controlsSrc.substring(roundStart)

        assertTrue(
            "PbrHardwarePillButton 须提供 pressProgressOverrideForPreview 默认 null、保留 pbrControlsTransformProbe、在 CircleShape 内通过 drawWithCache + onDrawWithContent 绘制顶光微倒角与槽内暖暗影",
            pillBody.contains("pressProgressOverrideForPreview: Float? = null") &&
                pillBody.contains("pbrControlsTransformProbe?.invoke(pressLabel, effectiveP)") &&
                pillBody.contains(".clip(CircleShape)") &&
                pillBody.contains(".drawWithCache {") &&
                pillBody.contains("onDrawWithContent {") &&
                pillBody.contains("PbrHardwareKeyPressOpticsSpec.resolveTopBevelAlpha(") &&
                pillBody.contains("PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(") &&
                pillBody.contains("pressProgressState.value"),
        )

        assertTrue(
            "PbrHardwareRoundButton 须提供 pressProgressOverrideForPreview 默认 null、保留 pbrControlsTransformProbe、在 CircleShape 内通过 drawWithCache + onDrawWithContent 绘制顶光微倒角与槽内暖暗影",
            roundBody.contains("pressProgressOverrideForPreview: Float? = null") &&
                roundBody.contains("pbrControlsTransformProbe?.invoke(pressLabel, effectiveP)") &&
                roundBody.contains(".clip(CircleShape)") &&
                roundBody.contains(".drawWithCache {") &&
                roundBody.contains("onDrawWithContent {") &&
                roundBody.contains("PbrHardwareKeyPressOpticsSpec.resolveRoundTopBevelAlpha(") &&
                roundBody.contains("PbrHardwareKeyPressOpticsSpec.resolveRecessShadowAlpha(") &&
                roundBody.contains("pressProgressState.value"),
        )

        // 4. 校验全仓 PBR 资产包体严格 < 1.5 MB（0 KB 新增 PBR）
        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 资产总包体 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }
}
