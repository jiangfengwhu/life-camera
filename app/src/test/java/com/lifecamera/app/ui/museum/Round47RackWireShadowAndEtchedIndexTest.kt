package com.lifecamera.app.ui.museum

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Round 47（Batch 13 3D 工业材质工艺 · 独立文件 PostcardRack3D.kt）纯 JVM 契约与数学单元测试：
 * 1. 验证前景挡丝压卡接触微影（Contact AO：`1.5.dp` 暖褐 `#2A1E12 @ 0.14f`）纵坐标对齐与边界保护；
 * 2. 验证镀铬托篮底部左右拐角焊点 `1.6.dp` 暖白镜面珠光与 `yaw` 动态流光（`±0.16f`）平滑对称联动；
 * 3. 验证空槽 / 抽卡（`isPulledOut`）金属蚀刻槽位序号 `01~06` 格式化、`tnum` + `includeFontPadding = false` + `alpha = 0.16f`；
 * 4. 验证零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、0 KB 新增 PBR 贴图（全仓 PBR `< 1.5 MB`）等工程红线。
 */
class Round47RackWireShadowAndEtchedIndexTest {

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
    fun frontWireContactAoConstantsAndVerticalAlignmentAreAccurate() {
        assertEquals(
            "前景挡丝压卡接触微影色须为暖褐 #2A1E12",
            Color(0xFF2A1E12),
            PostcardRack3DMetrics.FRONT_WIRE_CONTACT_AO_COLOR,
        )
        assertEquals(
            "前景挡丝压卡接触微影透明度须为 0.14f",
            0.14f,
            PostcardRack3DMetrics.FRONT_WIRE_CONTACT_AO_ALPHA,
            1e-6f,
        )
        assertEquals(
            "前景挡丝压卡接触微影高度须为 1.5.dp",
            1.5f,
            PostcardRack3DMetrics.FRONT_WIRE_CONTACT_AO_HEIGHT_DP,
            1e-6f,
        )

        val cardHeightPx = 300f
        val expectedTop = cardHeightPx * (1f - PostcardRack3DMetrics.FRONT_RETAIN_BAR_HEIGHT_RATIO)
        assertEquals(
            "接触微影起始纵坐标须精确对齐前景挡丝下缘（距底缘 18%）",
            expectedTop,
            PostcardRack3DMetrics.computeFrontWireContactAoTopPx(cardHeightPx),
            1e-4f,
        )

        // 零值、负值与非有限浮点输入安全归零
        assertEquals(0f, PostcardRack3DMetrics.computeFrontWireContactAoTopPx(0f), 1e-6f)
        assertEquals(0f, PostcardRack3DMetrics.computeFrontWireContactAoTopPx(-120f), 1e-6f)
        assertEquals(0f, PostcardRack3DMetrics.computeFrontWireContactAoTopPx(Float.NaN), 1e-6f)
        assertEquals(0f, PostcardRack3DMetrics.computeFrontWireContactAoTopPx(Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(0f, PostcardRack3DMetrics.computeFrontWireContactAoTopPx(Float.NEGATIVE_INFINITY), 1e-6f)
    }

    @Test
    fun basketCornerWeldPearlGlintCouplesSymmetricallyWithYawSpecularSweep() {
        assertEquals(
            "托篮底部拐角焊点镜面珠光半径须为 1.6.dp",
            1.6f,
            PostcardRack3DMetrics.BASKET_CORNER_WELD_GLINT_RADIUS_DP,
            1e-6f,
        )

        // 0° 归正态：左右拐角珠光完全对称且等于中性基准 0.72f
        val leftZero = PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(0f, isLeftCorner = true)
        val rightZero = PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(0f, isLeftCorner = false)
        assertEquals(0.72f, leftZero, 1e-5f)
        assertEquals(0.72f, rightZero, 1e-5f)

        // +45° 与 -45°：随 computeChromeSpecularHighlightCenter（±0.16f）平滑对称联动
        val leftPos45 = PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(45f, isLeftCorner = true)
        val rightPos45 = PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(45f, isLeftCorner = false)
        val leftNeg45 = PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(-45f, isLeftCorner = true)
        val rightNeg45 = PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(-45f, isLeftCorner = false)

        assertTrue("+45° 时右拐角珠光应高于 0° 基准", rightPos45 > rightZero)
        assertTrue("+45° 时左拐角珠光应低于 0° 基准", leftPos45 < leftZero)
        assertEquals("+45° 右拐角与 -45° 左拐角珠光须精确镜像对称", rightPos45, leftNeg45, 1e-5f)
        assertEquals("+45° 左拐角与 -45° 右拐角珠光须精确镜像对称", leftPos45, rightNeg45, 1e-5f)

        // 深度衰减按比例收敛且严格落在 [0f, 1f]
        val halfDepth = PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(0f, isLeftCorner = true, depthAlpha = 0.5f)
        assertEquals(0.36f, halfDepth, 1e-5f)

        // 极端角度与非有限浮点输入安全夹紧
        listOf(-720f, -90f, 90f, 360f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach { yaw ->
            val l = PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(yaw, isLeftCorner = true)
            val r = PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(yaw, isLeftCorner = false)
            assertTrue("左拐角珠光必须有限且在 [0, 1] (yaw=$yaw)", l.isFinite() && l in 0f..1f)
            assertTrue("右拐角珠光必须有限且在 [0, 1] (yaw=$yaw)", r.isFinite() && r in 0f..1f)
        }
        assertEquals(0.72f, PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(Float.NaN, isLeftCorner = true), 1e-5f)
        assertEquals(0.72f, PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(0f, isLeftCorner = false, depthAlpha = Float.NaN), 1e-5f)
    }

    @Test
    fun etchedSlotIndexFormatsZeroPaddedTwoDigitLabelsForDefaultAndExtendedTiers() {
        assertEquals(
            "空槽 / 抽卡金属蚀刻槽位序号透明度须维持 0.16f",
            0.16f,
            PostcardRack3DMetrics.ETCHED_SLOT_INDEX_ALPHA,
            1e-6f,
        )

        val expectedDefaultSix = listOf("01", "02", "03", "04", "05", "06")
        val actualDefaultSix = buildList {
            for (tier in 0 until PostcardRackContract.DEFAULT_TIERS) {
                for (col in 0 until PostcardRackContract.COLUMNS_PER_SIDE) {
                    add(PostcardRack3DMetrics.formatEtchedSlotIndex(tier, col))
                }
            }
        }
        assertEquals("默认 3×2 单面槽位须依次格式化为 01..06", expectedDefaultSix, actualDefaultSix)

        // 扩展层（第 4 层起）与越界输入安全夹紧
        assertEquals("07", PostcardRack3DMetrics.formatEtchedSlotIndex(3, 0))
        assertEquals("08", PostcardRack3DMetrics.formatEtchedSlotIndex(3, 1))
        assertEquals("10", PostcardRack3DMetrics.formatEtchedSlotIndex(4, 1))
        assertEquals("01", PostcardRack3DMetrics.formatEtchedSlotIndex(-2, -1))
        assertEquals("02", PostcardRack3DMetrics.formatEtchedSlotIndex(0, 99))
    }

    @Test
    fun postcardRack3DWiringAndEngineeringRedlinesHold() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")

        // 1. 前景挡丝接触微影接入 drawWithCache + onDrawBehind（零重组）
        assertTrue(
            "PostcardRack3D.kt 须在 drawWithCache/onDrawBehind 中绘制前景挡丝压卡接触微影",
            rackSrc.contains("PostcardRack3DMetrics.computeFrontWireContactAoTopPx(size.height)") &&
                rackSrc.contains("PostcardRack3DMetrics.FRONT_WIRE_CONTACT_AO_COLOR") &&
                rackSrc.contains("PostcardRack3DMetrics.FRONT_WIRE_CONTACT_AO_ALPHA") &&
                rackSrc.contains("PostcardRack3DMetrics.FRONT_WIRE_CONTACT_AO_HEIGHT_DP"),
        )

        // 2. 托篮底部左右拐角焊点镜面珠光接入既有 drawFaceWireBaskets
        assertTrue(
            "PostcardRack3D.kt 须在 drawFaceWireBaskets 中绘制 1.6.dp 托篮拐角焊点镜面珠光并联动 yaw",
            rackSrc.contains("PostcardRack3DMetrics.BASKET_CORNER_WELD_GLINT_RADIUS_DP") &&
                rackSrc.contains("PostcardRack3DMetrics.computeBasketCornerWeldGlintAlpha(") &&
                rackSrc.contains("PostcardRack3DMetrics.CHROME_WELD_PEARL_HIGHLIGHT"),
        )

        // 3. 空槽 / 抽卡金属蚀刻槽位序号启用 LifeFonts.TechMono + tnum + includeFontPadding = false + 0.16f
        assertTrue(
            "PostcardRack3D.kt 须为空槽与抽卡态绘制金属蚀刻槽位序号并启用 tnum 与 includeFontPadding = false",
            rackSrc.contains("PostcardRack3DMetrics.formatEtchedSlotIndex(tierIndex, columnIndex)") &&
                rackSrc.contains("PostcardRack3DMetrics.ETCHED_SLOT_INDEX_ALPHA") &&
                rackSrc.contains("fontFamily = LifeFonts.TechMono") &&
                rackSrc.contains("fontFeatureSettings = \"tnum\"") &&
                rackSrc.contains("PlatformTextStyle(includeFontPadding = false)"),
        )

        // 4. 工程红线：零 Compose Canvas(、零 fadeIn/fadeOut/Crossfade
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("PostcardRack3D.kt 严禁新增 Compose Canvas(", rackSrc.contains(forbiddenCanvas))
        assertFalse("PostcardRack3D.kt 严禁使用 fadeIn(", rackSrc.contains(forbiddenFadeIn))
        assertFalse("PostcardRack3D.kt 严禁使用 fadeOut(", rackSrc.contains(forbiddenFadeOut))
        assertFalse("PostcardRack3D.kt 严禁使用 Crossfade(", rackSrc.contains(forbiddenCrossfade))

        // 5. PBR 贴图总包体维持 < 1.5 MB 红线
        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "全仓 PBR 总包体 (${totalPbrBytes / 1024} KB) 须严格 < 1.5 MB",
            totalPbrBytes in 1L until 1_500_000L,
        )
    }
}
