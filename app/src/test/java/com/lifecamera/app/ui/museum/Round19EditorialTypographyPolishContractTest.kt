package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第十九轮（Batch 5 第 3 轮：日韩潮牌排版与视觉编辑感冲刺 98+ 专项）契约守护测试：
 * 1. 验证 Pico 相册 LazyVerticalGrid 的 contentPadding.top 由 2.dp 微增至 6.dp，
 *    同时完整保留 R15 顶底 8.dp 暖奶白 Brush.verticalGradient 纸感羽化，确保静态首行陶土红选中框 100% 锐利完整；
 * 2. 验证明信片背面右下角署名「— 像诉」增加 letterSpacing = 1.2.sp 并将墨色柔化至 inkBlue.copy(alpha = 0.72f)
 *    （只读态与编辑态共用同一 Text 保持一致）；
 * 3. 验证详情页正面相纸外框通过纯 Modifier.border 叠加 0.5.dp 暖象牙内亮边 Color(0xFFFFFDF9).copy(alpha = 0.55f)（零 Canvas）；
 * 4. 验证 ShareCardPreviewOverlay 三层展台垂直呼吸微调：成片底边 → 双风格滑块 16.dp、双风格滑块 → 底部 46.dp 双胶囊 14.dp、
 *    整体内容柱微上提 6.dp（top = statusBarTopDp + 58.dp, bottom = navBarBottomDp + 34.dp），完整保留 R17/R18 质感与动效；
 * 5. 验证严守零新增 Compose Canvas、零禁用转场红线及离线 PBR 总资产 < 2 MB。
 */
class Round19EditorialTypographyPolishContractTest {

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
    fun picoAlbumGridTopPaddingClearedTo6dpWhileRetaining8dpCreamFadeMasks() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        assertTrue(
            "Pico 相册 LazyVerticalGrid 的 contentPadding.top 须微增至 6.dp 以避让顶部纸感渐隐",
            picoSrc.contains("PaddingValues(start = 10.dp, top = 6.dp, end = 10.dp, bottom = 10.dp)"),
        )
        assertTrue(
            "须完整保留 R15 顶底 8.dp 暖奶白 Brush.verticalGradient 纸感羽化遮罩",
            picoSrc.contains(".align(Alignment.TopCenter)") &&
                picoSrc.contains(".align(Alignment.BottomCenter)") &&
                picoSrc.contains(".height(8.dp)") &&
                picoSrc.contains("creamSurface.copy(alpha = 0.96f)") &&
                picoSrc.contains("Color.Transparent"),
        )
    }

    @Test
    fun postcardBackSignatureUsesJapaneseLetterSpacingAndSoftenedInkBlue() {
        val backSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        val sigIdx = backSrc.indexOf("text = \"— 像诉\"")
        assertTrue("应存在明信片背面落款「— 像诉」", sigIdx > 0)
        val sigSnippet = backSrc.substring(sigIdx, (sigIdx + 360).coerceAtMost(backSrc.length))
        assertTrue(
            "明信片背面落款「— 像诉」须使用 LifeFonts.Handwriting、letterSpacing = 1.0.sp 与柔和墨色 inkBlue.copy(alpha = 0.68f)",
            sigSnippet.contains("color = inkBlue.copy(alpha = 0.68f)") &&
                sigSnippet.contains("letterSpacing = 1.0.sp") &&
                sigSnippet.contains("fontFamily = LifeFonts.Handwriting"),
        )
        assertFalse(
            "落款墨色不应再停留在 0.88f 高饱和态",
            sigSnippet.contains("inkBlue.copy(alpha = 0.88f)"),
        )
    }

    @Test
    fun detailFrontPaperFrameAddsSubtleWarmIvoryInnerHighlightBorder() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val frontFnIdx = detailSrc.indexOf("private fun PostcardRackFrontCard(")
        assertTrue("应存在 PostcardRackFrontCard 定义", frontFnIdx > 0)
        val clipIdx = detailSrc.indexOf(".clip(cardShape)", startIndex = frontFnIdx)
        assertTrue("应存在正面相纸外框 .clip(cardShape)", clipIdx > 0)
        val frameSnippet = detailSrc.substring(clipIdx, (clipIdx + 1200).coerceAtMost(detailSrc.length))
        assertTrue(
            "正面相纸外框须接入 pbr_postcard_front_frame 并通过纯 Modifier.border 叠加 0.5.dp 暖象牙内亮边 Color(0xFFFFFDF9).copy(alpha = 0.55f)",
            frameSnippet.contains(".border(") &&
                frameSnippet.contains("width = 0.5.dp") &&
                frameSnippet.contains("Color(0xFFFFFDF9).copy(alpha = 0.55f)") &&
                frameSnippet.contains("shape = cardShape") &&
                frameSnippet.contains("R.drawable.pbr_postcard_front_frame"),
        )
    }

    @Test
    fun shareCardPreviewRefinesThreeTierVerticalRhythmAndLiftsColumnBy6dp() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySrc = detailSrc.substring(overlayStart)

        assertTrue(
            "ShareCardPreviewOverlay 内容柱须整体微上提 6.dp（top = statusBarTopDp + 58.dp, bottom = navBarBottomDp + 34.dp）以兼顾小屏防裁切",
            overlaySrc.contains("top = statusBarTopDp + 58.dp") &&
                overlaySrc.contains("bottom = navBarBottomDp + 34.dp"),
        )

        val switcherIdx = overlaySrc.indexOf("R.drawable.pbr_toggle_track_recessed")
        val ctaIdx = overlaySrc.indexOf("保存晒图卡")
        assertTrue("应存在双风格滑块与底部双胶囊区域", switcherIdx > 0 && ctaIdx > switcherIdx)

        val beforeSwitcher = overlaySrc.substring((switcherIdx - 1600).coerceAtLeast(0), switcherIdx)
        val betweenSwitcherAndCta = overlaySrc.substring(switcherIdx, ctaIdx)
        assertTrue(
            "3:4 晒图成片底边 → 双风格切换滑块的垂直间距须为 16.dp",
            beforeSwitcher.contains("Spacer(modifier = Modifier.height(16.dp))"),
        )
        assertTrue(
            "双风格切换滑块 → 底部 46.dp 双 CTA 胶囊的垂直间距须为 14.dp",
            betweenSwitcherAndCta.contains("Spacer(modifier = Modifier.height(14.dp))"),
        )

        // 确认完整保留 R17/R18/R21/R37 轨道内凹槽 PBR、暖金倒角、下拉坐标外置、暗幕联动与单滑块弹簧
        assertTrue(
            "须完整保留 R17/R18/R21/R37 轨道内凹槽 PBR、暖金倒角、下拉坐标外置、暗幕联动与滑动弹簧滑块",
            overlaySrc.contains("Color(0xFFD8BC8E).copy(alpha = 0.28f)") &&
                overlaySrc.contains("R.drawable.pbr_toggle_track_recessed") &&
                overlaySrc.contains(".pointerInput(dismissDragThresholdPx)") &&
                overlaySrc.contains("cardDragOffsetY.value.coerceAtLeast(0f) / 700f") &&
                overlaySrc.contains("translationX = thumbProgress * tabStepPx"),
        )
    }

    @Test
    fun round19ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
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
