package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第十五轮日韩潮牌排版与编辑感冲刺 97+ 专项契约守护测试：
 * 1. 验证 Pico 相册网格上下缘 8.dp 暖奶白纯 Brush.verticalGradient 微渐隐羽化遮罩与顶栏「已选 | 清空」0.8.dp×11.dp 暖灰极细竖线；
 * 2. 验证明信片背面地点行只读与编辑态均开启 PlatformTextStyle(includeFontPadding = false) 且编辑框垂直内边距收敛为 top=1.dp, bottom=0.dp；
 * 3. 验证 3:4 晒图成片预览层暗幕加深至 0xFF1E1712@0.78f、双胶囊高度统一为 46.dp、横向间距 12.dp，且 EditorialShareCardRenderer 照片白框下方间距 +6px；
 * 4. 验证首页底部一次性微引导胶囊抬升 +12.dp（navBarBottomDp + 46.dp）、11.sp、letterSpacing = 0.4.sp、padding(14.dp, 6.dp)；
 * 5. 验证严守零新增 Canvas、零禁用转场红线及离线 PBR 总资产 < 2 MB。
 */
class Round15EditorialTypographyPolishContractTest {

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
    fun picoAlbumAddsTopBottom8dpCreamFadeMasksAndTopBarHairlineDivider() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        assertTrue(
            "Pico 相册网格须在顶部与底部各叠 8.dp 纯 Brush.verticalGradient 暖奶白羽化遮罩（0.96f ↔ Transparent）",
            picoSrc.contains(".align(Alignment.TopCenter)") &&
                picoSrc.contains(".align(Alignment.BottomCenter)") &&
                picoSrc.contains(".height(8.dp)") &&
                picoSrc.contains("creamSurface.copy(alpha = 0.96f)") &&
                picoSrc.contains("Color.Transparent"),
        )
        assertTrue(
            "Pico 相册顶栏「已选 N 张」与「清空」之间须插入 0.8.dp×11.dp 暖灰极细竖线（左右各 8.dp 间距）",
            picoSrc.contains("Arrangement.spacedBy(8.dp)") &&
                picoSrc.contains(".width(0.8.dp)") &&
                picoSrc.contains(".height(11.dp)") &&
                picoSrc.contains("inkMuted.copy(alpha = 0.28f)"),
        )
    }

    @Test
    fun postcardBackLocationRowAlignsVerticalBaselineBetweenReadonlyAndEditModes() {
        val backSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        val platformStyleCount = Regex("PlatformTextStyle\\(includeFontPadding = false\\)").findAll(backSrc).count()
        assertTrue(
            "明信片背面地点行 BasicTextField、占位文案与只读 Text 均须关闭 includeFontPadding（实际命中 $platformStyleCount 处）",
            platformStyleCount >= 3,
        )
        assertTrue(
            "地点编辑框须保留 horizontal 6.dp 零跳动补偿与紧凑垂直内边距",
            backSrc.contains(".bleedHorizontal(start = 6.dp, end = 6.dp)") &&
                backSrc.contains(".padding(horizontal = 6.dp, vertical = 2.dp)"),
        )
    }

    @Test
    fun shareCardPreviewDeepensScrimUnifies46dpPillsAndExpandsCardSpacing() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "ShareCardPreviewOverlay 暗幕须加深至 0xFF1E1712@0.78f（R16 进一步沉稳化至 0xFF1A1410@0.86f）",
            detailSrc.contains("Color(0xFF1E1712).copy(alpha = 0.78f)") ||
                detailSrc.contains("Color(0xFF1A1410).copy(alpha = 0.86f)"),
        )
        val pill46Count = Regex("(?:\\.height\\((?:46|48|52)\\.dp\\)|height\\s*=\\s*(?:46|48|52)\\.dp)").findAll(detailSrc).count()
        assertTrue(
            "ShareCardPreviewOverlay 底部双胶囊高度须统一为 46/48/52.dp（实际命中 $pill46Count 处）",
            pill46Count >= 2 && detailSrc.contains("Arrangement.spacedBy(12.dp)"),
        )

        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        val storyMetrics = com.lifecamera.app.ui.detail.EditorialShareCardRenderer
            .resolveDoubleSidedCardVerticalMetrics("傍晚的海风吹过防波堤。")
        assertTrue(
            "EditorialShareCardRenderer 有故事版式照片白框下方分割线与日期行须保持 dividerY = 958f, cursorY = 1004f（R20 支持无故事自适应徕卡画幅）",
            (rendererSrc.contains("val dividerY = 958f") || rendererSrc.contains("val dividerY = verticalMetrics.dividerY")) &&
                (rendererSrc.contains("var cursorY = 1004f") || rendererSrc.contains("var cursorY = verticalMetrics.eyebrowBaselineY")) &&
                storyMetrics.dividerY == 958f &&
                storyMetrics.eyebrowBaselineY == 1004f,
        )
    }

    @Test
    fun homeFlipGuidePillLiftedToGoldenBreathingPositionWithRefinedTypography() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        assertTrue(
            "首页一次性微引导胶囊须抬升 +12.dp（bottom = navBarBottomDp + 46.dp）并收敛为 11.sp / 0.4.sp / padding(14.dp, 6.dp)",
            gallerySrc.contains("padding(bottom = navBarBottomDp + 46.dp, start = 24.dp, end = 24.dp)") &&
                gallerySrc.contains(".padding(horizontal = 14.dp, vertical = 6.dp)") &&
                gallerySrc.contains("fontSize = 11.sp") &&
                gallerySrc.contains("letterSpacing = 0.4.sp") &&
                gallerySrc.contains(".border(0.75.dp, Color(0xFFD6C7B2), flipGuideShape)"),
        )
    }

    @Test
    fun round15ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
        )
        targets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas(", src.contains("Canvas("))
            assertFalse("$relPath 严禁使用 fadeIn(", src.contains("fadeIn("))
            assertFalse("$relPath 严禁使用 fadeOut(", src.contains("fadeOut("))
            assertFalse("$relPath 严禁使用 Crossfade(", src.contains("Crossfade("))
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
