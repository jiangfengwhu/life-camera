package com.lifecamera.app.ui.museum

import java.io.File
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第二十一轮（Batch 6 第 1 轮：3D 工业设计与材质工艺冲刺 97.8+ 专项）契约守护测试：
 * 1. 验证 3D 镀铬金属丝与立杆「随旋转角 yaw 动态流光高光」纯函数周期性、钳位边界及源码透传；
 * 2. 验证详情背面锯齿邮票 0.5.dp 内图纸窗微压边与 1.2.dp 暖棕胶贴接触微影；
 * 3. 验证 07 暗房黑胶晒图卡顶缘 0%..22% 微暖漫射光晕、预览外框 0.75.dp 暖金微亮边与加深投影层次；
 * 4. 验证严守零新增 Compose Canvas、零禁用转场红线及离线 PBR 总资产 < 2 MB。
 */
class Round21MaterialCraftContractTest {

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
    fun chromeSpecularHighlightCenterIsPeriodicAndClampedWithinBounds() {
        // 基准点与极值验证
        assertEquals(0.50f, PostcardRack3DMetrics.computeChromeSpecularHighlightCenter(0f), 1e-5f)
        assertEquals(0.66f, PostcardRack3DMetrics.computeChromeSpecularHighlightCenter(90f), 1e-5f)
        assertEquals(0.50f, PostcardRack3DMetrics.computeChromeSpecularHighlightCenter(180f), 1e-5f)
        assertEquals(0.34f, PostcardRack3DMetrics.computeChromeSpecularHighlightCenter(270f), 1e-5f)
        assertEquals(0.34f, PostcardRack3DMetrics.computeChromeSpecularHighlightCenter(-90f), 1e-5f)

        // 360° 周期性与 0.14f..0.86f 钳位边界全范围校验
        for (deg in -720..720 step 15) {
            val yaw = deg.toFloat()
            val center = PostcardRack3DMetrics.computeChromeSpecularHighlightCenter(yaw)
            val expected = (0.5f + sin(Math.toRadians(yaw.toDouble())).toFloat() * 0.16f).coerceIn(0.14f, 0.86f)
            assertEquals("yaw=$yaw° 应匹配 sin 漂移公式", expected, center, 1e-5f)
            assertTrue("yaw=$yaw° 须钳位在 0.14f..0.86f 区间内", center in 0.14f..0.86f)

            val periodic = PostcardRack3DMetrics.computeChromeSpecularHighlightCenter(yaw + 360f)
            assertEquals("yaw=$yaw° 须满足 360° 周期性", center, periodic, 1e-5f)
        }

        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        assertTrue(
            "drawChromeWireSegment 与 drawRackCornerRodsHalf 须透传 yawDegrees 并调用 computeChromeSpecularHighlightCenter",
            rackSrc.contains("fun computeChromeSpecularHighlightCenter(yawDegrees: Float): Float") &&
                rackSrc.contains("private fun DrawScope.drawChromeWireSegment(") &&
                rackSrc.contains("yawDegrees: Float,") &&
                rackSrc.contains("PostcardRack3DMetrics.computeChromeSpecularHighlightCenter(yawDegrees)"),
        )
    }

    @Test
    fun vintageBackPostageStampHasRecessedPhotoBorderAndWarmContactShadow() {
        val backSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        assertTrue(
            "背面锯齿邮票内嵌照片须叠加 0.5.dp 上暗下亮垂直渐变微压边（#2E2216 @ 0.18f → #FFFFFF @ 0.32f）",
            backSrc.contains("width = 0.5.dp") &&
                backSrc.contains("Color(0xFF2E2216).copy(alpha = 0.18f)") &&
                backSrc.contains("Color.White.copy(alpha = 0.32f)"),
        )
        assertTrue(
            "背面锯齿邮票外框容器须补加 1.2.dp 暖棕纸贴接触影（#3A2816 spot 0.26f / ambient 0.12f）",
            backSrc.contains("elevation = 1.2.dp") &&
                backSrc.contains("Color(0xFF3A2816).copy(alpha = 0.26f)") &&
                backSrc.contains("Color(0xFF3A2816).copy(alpha = 0.12f)"),
        )
    }

    @Test
    fun darkroomVinylShareCardHasTopDiffuseGlowWarmGoldRimAndDeepenedShadow() {
        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        assertTrue(
            "EditorialShareCardRenderer 暗房黑胶分支须在顶部 0%..22% 叠加 #F2DFC0（alpha 0.045f → 0f）顶光漫射渐变",
            rendererSrc.contains("val darkroomTopDiffuseHeight = h * 0.22f") &&
                rendererSrc.contains("0.045f") &&
                rendererSrc.contains("0xF2, 0xDF, 0xC0"),
        )

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "ShareCardPreviewOverlay 暗房黑胶外框须强化 0.75.dp 暖金微亮边（#D8BC8E @ 0.28f → #5A4936 @ 0.18f）并加深悬浮投影",
            detailSrc.contains("Color(0xFFD8BC8E).copy(alpha = 0.28f)") &&
                detailSrc.contains("Color(0xFF5A4936).copy(alpha = 0.18f)") &&
                detailSrc.contains("elevation = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) 26.dp else 20.dp") &&
                detailSrc.contains("alpha = if (selectedStyle == ShareCardStyle.DARKROOM_VINYL) 0.96f else 0.88f"),
        )
    }

    @Test
    fun round21ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val composeTargets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        )
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        composeTargets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用 fadeIn", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用 fadeOut", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用 Crossfade", src.contains(forbiddenCrossfade))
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
