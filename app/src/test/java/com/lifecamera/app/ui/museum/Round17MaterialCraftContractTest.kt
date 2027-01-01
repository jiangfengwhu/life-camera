package com.lifecamera.app.ui.museum

import java.io.File
import kotlin.math.cos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第十七轮（Batch 5 第 1 轮：3D 工业设计与材质工艺冲刺 96.5+ 专项）契约守护测试：
 * 1. 验证 3D 旋转侧面卡片连续兰伯特受光衰减（暖褐 #5A4632，消除 42° 阶跃跳变）与侧视态（absYaw > 18°）0.5.dp 暖白纸芯切面高光；
 * 2. 验证 06 暗房黑胶晒图卡轻叠 pbr_fomz_paper_surface（alpha = 0.08f）、0.75.dp 暖金阳极氧化倒角、
 *    SIDE A 铭牌暗房暖金微凹边（#D4B88C @ 0.32f）及双风格切换轨道 0.6.dp 内凹槽与选中项顶亮微倒角；
 * 3. 验证全界面微件 0.5~0.6.dp 工业微倒角全域收官（01 有声黑胶圆章、02/03 浅色顶栏分享/更多圆钮、06 深色关闭圆钮）；
 * 4. 验证 06 晒图卡内嵌拍立得照片 0.5.dp（1.5px）纸窗内陷微影（#2E2216 @ 0.18f → #FFFFFF @ 0.35f，双风格通用）；
 * 5. 验证零新增 Compose Canvas、零禁用转场红线及离线 PBR 总资产 < 2 MB。
 */
class Round17MaterialCraftContractTest {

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
    fun rackSideCardsUseContinuousLambertShadingAndSidePaperCoreHighlight() {
        // 数学公式契约验证：0° 无压暗，42° 与 43° 连续无跳变，90° 收敛上限 0.17f
        assertEquals(0f, PostcardRack3DMetrics.computeLambertShadeAlpha(0f), 1e-5f)
        val shade42 = PostcardRack3DMetrics.computeLambertShadeAlpha(42f)
        val shade43 = PostcardRack3DMetrics.computeLambertShadeAlpha(43f)
        val expected42 = ((1f - cos(Math.toRadians(42.0)).toFloat()) * 0.22f).coerceIn(0f, 0.17f)
        assertEquals(expected42, shade42, 1e-5f)
        assertTrue("跨 42° 阈值须连续平滑变化，不得阶跃跳变", (shade43 - shade42) in 0f..0.01f)
        assertEquals(0.17f, PostcardRack3DMetrics.computeLambertShadeAlpha(90f), 1e-5f)

        // 侧视纸芯切面高光公式验证：<= 18° 为 0，> 18° 按 absYaw / 90f 线性递增至 0.38f
        assertEquals(0f, PostcardRack3DMetrics.computeSidePaperCoreHighlightAlpha(0f), 1e-5f)
        assertEquals(0f, PostcardRack3DMetrics.computeSidePaperCoreHighlightAlpha(18f), 1e-5f)
        assertEquals(0.38f * (45f / 90f), PostcardRack3DMetrics.computeSidePaperCoreHighlightAlpha(45f), 1e-5f)
        assertEquals(0.38f, PostcardRack3DMetrics.computeSidePaperCoreHighlightAlpha(90f), 1e-5f)

        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        assertTrue(
            "PostcardRack3D 须使用连续兰伯特受光衰减与 0.5.dp 暖白纸芯切面高光且移除旧 0.12f 阶跃压暗",
            rackSrc.contains("PostcardRack3DMetrics.computeLambertShadeAlpha") &&
                rackSrc.contains("PostcardRack3DMetrics.computeSidePaperCoreHighlightAlpha") &&
                rackSrc.contains("Color(0xFF5A4632)") &&
                rackSrc.contains("Color(0xFFFFFDF7)") &&
                rackSrc.contains(".width(0.5.dp)") &&
                !rackSrc.contains("Color(0xFF5A4632).copy(alpha = 0.12f)"),
        )
    }

    @Test
    fun darkroomVinylShareCardAndDualStyleTrackHaveMatteGrainAndAnodizedBevels() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "06 暗房黑胶晒图卡须轻叠既有 pbr_fomz_paper_surface（alpha = 0.08f）与 0.75.dp 暖金方向微倒角",
            detailSrc.contains("alpha = 0.08f") &&
                detailSrc.contains("Color(0xFFE6D5B8).copy(alpha = 0.28f)") &&
                detailSrc.contains("Color(0xFF4A423A).copy(alpha = 0.22f)") &&
                detailSrc.contains("Color(0xFF0A0908).copy(alpha = 0.65f)"),
        )
        assertTrue(
            "双风格切换轨道须叠加 0.6.dp 内凹槽微边与选中项 0.6.dp 顶亮微倒角",
            detailSrc.contains("Color.Black.copy(alpha = 0.45f)") &&
                detailSrc.contains("Color.White.copy(alpha = 0.14f)") &&
                detailSrc.contains("Color.White.copy(alpha = 0.85f)") &&
                detailSrc.contains("Color(0xFFCBBBA4).copy(alpha = 0.45f)"),
        )

        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        assertTrue(
            "EditorialShareCardRenderer 暗房分支 SIDE A 铭牌须体现 #D4B88C @ 0.32f 极细暖金凹边",
            rendererSrc.contains("0xD4, 0xB8, 0x8C") &&
                rendererSrc.contains("0.32f"),
        )
    }

    @Test
    fun globalMicroWidgetsCompleteIndustrialMicroBevelSweep() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        assertTrue(
            "01 首页有声黑胶圆章须补齐 0.5.dp 顶亮底暗漆面微倒角",
            rackSrc.contains("width = 0.5.dp") &&
                rackSrc.contains("Color.White.copy(alpha = 0.32f)") &&
                rackSrc.contains("Color.Black.copy(alpha = 0.42f)"),
        )

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "02/03 详情页浅色顶栏分享/更多圆钮须补齐 0.6.dp 半透微倒角",
            detailSrc.contains("Color.White.copy(alpha = 0.65f)") &&
                detailSrc.contains("Color(0xFF7A6752).copy(alpha = 0.25f)"),
        )
        assertTrue(
            "06 晒图预览右上角深色关闭圆钮须补齐 0.6.dp 金属微倒角",
            detailSrc.contains("Color.White.copy(alpha = 0.24f)") &&
                detailSrc.contains("Color.White.copy(alpha = 0.06f)"),
        )
    }

    @Test
    fun shareCardEmbeddedPolaroidPhotoHasRecessedPaperWindowShadow() {
        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        assertTrue(
            "06 晒图卡内嵌拍立得照片视窗内沿须叠加 1.5px（0.5.dp）上暗下亮纸窗内陷微影（#2E2216 @ 0.18f → #FFFFFF @ 0.35f）",
            rendererSrc.contains("photoInsetRecessRect") &&
                rendererSrc.contains("strokeWidth = 1.5f") &&
                rendererSrc.contains("0x2E, 0x22, 0x16") &&
                rendererSrc.contains("0.18f") &&
                rendererSrc.contains("0.35f"),
        )
    }

    @Test
    fun round17ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        )
        targets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas", src.contains("Canvas("))
            assertFalse("$relPath 严禁使用 fadeIn", src.contains("fadeIn("))
            assertFalse("$relPath 严禁使用 fadeOut", src.contains("fadeOut("))
            assertFalse("$relPath 严禁使用 Crossfade", src.contains("Crossfade("))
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
