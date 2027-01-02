package com.lifecamera.app.ui.museum

import java.io.File
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第二十九轮（Batch 8 第 1 轮：3D 工业设计与材质工艺冲刺 98.7+ 专项）契约与单元测试：
 * 1. 验证 3D 明信片架后排背卡「深度空气透视连续压暗」纯函数 `computeBackFacingDepthShadeAlpha(zDepth)`
 *    的单调性、边界钳制（`0.10f..0.19f`）与非有限值安全，且由 `graphicsLayer` 零重组驱动；
 * 2. 验证首页与详情页共享左上角半透状态胶囊 `0.5.dp` 顶亮底暗微倒角（`#FFFFFF@0.42f -> #6E5A44@0.16f`）；
 * 3. 验证晒图预览「复制配文 / ✓ 已复制」微胶囊 `0.6.dp` 顶亮底暗微倒角（`#FFFFFF@0.22f -> #000000@0.36f`, `CircleShape`）；
 * 4. 守护工程与视觉红线：零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、离线 PBR 资产总体积 `< 2 MB`。
 */
class Round29MaterialDepthAndBevelContractTest {

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun readSource(relativePath: String): String {
        val appRoot = resolveAppRoot()
        val file = File(appRoot, relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun backFacingDepthShadeAlphaIsMonotonicClampedAndSafeForNonFiniteInputs() {
        // 关键边界值：正后方最远 zDepth = -1f -> 0.19f；侧面过渡 zDepth = 0f -> 0.10f；中点 -0.5f -> 0.145f
        assertEquals(0.19f, PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(-1f), 1e-6f)
        assertEquals(0.145f, PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(-0.5f), 1e-6f)
        assertEquals(0.10f, PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(0f), 1e-6f)

        // 越界输入严格钳制在 0.10f..0.19f
        assertEquals(0.19f, PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(-1.5f), 1e-6f)
        assertEquals(0.19f, PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(-10f), 1e-6f)
        assertEquals(0.10f, PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(0.25f), 1e-6f)
        assertEquals(0.10f, PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(1f), 1e-6f)

        // 非有限值安全回退（有限且落在 0.10f..0.19f 内）
        listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach { invalid ->
            val alpha = PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(invalid)
            assertTrue("非有限值 $invalid 须返回有限透明度", alpha.isFinite())
            assertTrue("非有限值 $invalid 返回值 $alpha 须落在 0.10f..0.19f", alpha in 0.10f..0.19f)
        }

        // [-1f, 0f] 区间严格单调递减（越靠后 zDepth 越小、压暗越深）且连续平滑
        var prevAlpha = PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(-1f)
        for (step in 1..100) {
            val z = -1f + step * 0.01f
            val curAlpha = PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(z)
            assertTrue("z=$z 透明度应落在 0.10f..0.19f，实际=$curAlpha", curAlpha in 0.10f..0.19f)
            assertTrue("z=$z 随 zDepth 增大透明度须严格单调递减（prev=$prevAlpha, cur=$curAlpha）", curAlpha < prevAlpha)
            assertTrue("z=$z 相邻步长变化须平滑连续", abs(curAlpha - prevAlpha) < 0.002f)
            prevAlpha = curAlpha
        }

        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        assertTrue(
            "PostcardRack3D 背面分支须通过 graphicsLayer 调用 PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(zDepthProvider())",
            rackSrc.contains("alpha = PostcardRack3DMetrics.computeBackFacingDepthShadeAlpha(zDepthProvider())") &&
                rackSrc.contains(".background(Color(0xFF5C4A36))"),
        )
        assertFalse(
            "PostcardRack3D 背面分支不应再硬编码固定 0.14f 压暗层",
            rackSrc.contains("Color(0xFF5C4A36).copy(alpha = 0.14f)"),
        )
    }

    @Test
    fun topLeftStatusCapsuleHasHalfDpVerticalMicroBevelOnHomeAndDetail() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        val headerStart = gallerySrc.indexOf("internal fun PostcardRackEditorialHeader(")
        val headerEnd = gallerySrc.indexOf("fun MuseumGalleryScreen(", startIndex = headerStart)
        assertTrue("应存在 PostcardRackEditorialHeader 定义", headerStart > 0 && headerEnd > headerStart)
        val headerSrc = gallerySrc.substring(headerStart, headerEnd)

        assertTrue(
            "PostcardRackEditorialHeader 左上角状态胶囊须叠加 0.5.dp 顶亮底暗微倒角（#FFFFFF@0.42f -> #6E5A44@0.16f）",
            headerSrc.contains("width = 0.5.dp") &&
                headerSrc.contains("Brush.verticalGradient") &&
                headerSrc.contains("Color(0xFFFFFFFF).copy(alpha = 0.42f)") &&
                headerSrc.contains("Color(0xFF6E5A44).copy(alpha = 0.16f)") &&
                headerSrc.contains("shape = capsuleShape"),
        )

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "详情页须复用 PostcardRackEditorialHeader 保证与首页左上角状态胶囊 100% 统一微倒角",
            detailSrc.contains("PostcardRackEditorialHeader("),
        )
    }

    @Test
    fun shareCardPreviewCopyCaptionCapsuleHasPointSixDpVerticalMicroBevel() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySrc = detailSrc.substring(overlayStart)

        assertTrue(
            "ShareCardPreviewOverlay 复制配文微胶囊须叠加 0.6.dp 顶亮底暗微倒角（#FFFFFF@0.22f -> #000000@0.36f, CircleShape）",
            overlaySrc.contains("width = 0.6.dp") &&
                overlaySrc.contains("Brush.verticalGradient") &&
                overlaySrc.contains("Color(0xFFFFFFFF).copy(alpha = 0.22f)") &&
                overlaySrc.contains("Color(0xFF000000).copy(alpha = 0.36f)") &&
                overlaySrc.contains("shape = CircleShape"),
        )
    }

    @Test
    fun round29ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val composeTargets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        )
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        composeTargets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose 绘制画布", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用淡入转场", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用淡出转场", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用交叉淡入淡出", src.contains(forbiddenCrossfade))
        }

        val drawableDir = File(resolveAppRoot(), "src/main/res/drawable-nodpi")
        val totalPbrBytes = drawableDir
            .listFiles { f -> f.isFile && f.name.startsWith("pbr_") && f.name.endsWith(".webp") }
            ?.sumOf { it.length() }
            ?: 0L
        assertTrue(
            "PBR 总资产体积 (${totalPbrBytes / 1024} KB) 须严格小于 2 MB",
            totalPbrBytes in 1L until 2_000_000L,
        )
    }
}
