package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第三十一轮（Batch 8 第 3 轮：日韩潮牌排版与视觉精雕冲刺 99.5+ 专项）契约与单元测试：
 * 1. 验证首页与详情页共享顶栏 `PostcardRackEditorialHeader` 状态胶囊文案同时启用
 *    `fontFeatureSettings = "tnum"` 等宽表格数字与 `PlatformTextStyle(includeFontPadding = false)`，
 *    并在首页与详情页复用同一顶栏组件；
 * 2. 验证 `ShareCardPreviewOverlay` 底部左侧「保存晒图卡 / ✓ 已存相册」与右侧「分享给好友」双主胶囊
 *    同步启用 `PlatformTextStyle(includeFontPadding = false)` 与 `letterSpacing = 0.4.sp`；
 * 3. 验证 `ShareCardPreviewOverlay` 双风格切换滑块标签（「暖棉纸 / 暗房黑胶」）与「复制配文 / ✓ 已复制」微胶囊
 *    同步启用 `PlatformTextStyle(includeFontPadding = false)` 与 `letterSpacing = 0.3.sp`，
 *    且双风格轨道与「复制配文」胶囊之间水平间距精确锁定为 `10.dp`；
 * 4. 守护工程红线：零新增 Compose 绘制画布、零禁用转场及离线 PBR 资产总体积 `< 2 MB`。
 */
class Round31EditorialOpticalBaselineContractTest {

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
    fun editorialHeaderStatusCapsuleEnablesTabularNumeralsAndOpticalBaseline() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        val headerStart = gallerySrc.indexOf("internal fun PostcardRackEditorialHeader(")
        val headerEnd = gallerySrc.indexOf("fun MuseumGalleryScreen(", startIndex = headerStart.coerceAtLeast(0))
        assertTrue("应存在 PostcardRackEditorialHeader 定义", headerStart > 0 && headerEnd > headerStart)
        val headerSrc = gallerySrc.substring(headerStart, headerEnd)

        val statusTextStart = headerSrc.indexOf("text = statusCapsuleText,")
        assertTrue("PostcardRackEditorialHeader 应包含 statusCapsuleText 渲染", statusTextStart > 0)
        val statusTextBlock = headerSrc.substring(statusTextStart, (statusTextStart + 650).coerceAtMost(headerSrc.length))

        assertTrue(
            "PostcardRackEditorialHeader 状态胶囊须启用 fontFeatureSettings = \"tnum\" 表格等宽数字防抖",
            statusTextBlock.contains("fontFeatureSettings = \"tnum\""),
        )
        assertTrue(
            "PostcardRackEditorialHeader 状态胶囊须启用 PlatformTextStyle(includeFontPadding = false) 光学居中",
            statusTextBlock.contains("platformStyle = PlatformTextStyle(includeFontPadding = false)"),
        )
        assertTrue(
            "详情页须复用共享顶栏 PostcardRackEditorialHeader 以同步继承 tnum 与光学居中基线",
            detailSrc.contains("PostcardRackEditorialHeader("),
        )
    }

    @Test
    fun shareCardPreviewBottomDualCtasUnifyOpticalBaselineAndLetterSpacing() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySrc = detailSrc.substring(overlayStart)

        val saveLabelIdx = overlaySrc.indexOf("isSavedSuccess -> \"✓ 已存相册\"")
        assertTrue("晒图预览层应包含左侧「保存晒图卡 / ✓ 已存相册」胶囊文案", saveLabelIdx > 0)
        val saveLabelBlock = overlaySrc.substring(saveLabelIdx, (saveLabelIdx + 650).coerceAtMost(overlaySrc.length))
        assertTrue(
            "左侧「保存晒图卡 / ✓ 已存相册」胶囊须启用 letterSpacing = 0.4.sp 与 includeFontPadding = false",
            saveLabelBlock.contains("letterSpacing = 0.4.sp") &&
                saveLabelBlock.contains("platformStyle = PlatformTextStyle(includeFontPadding = false)"),
        )

        val shareLabelIdx = overlaySrc.indexOf("text = if (isSharing) \"准备中…\" else \"分享给好友\"")
        assertTrue("晒图预览层应包含右侧「分享给好友」胶囊文案", shareLabelIdx > 0)
        val shareLabelBlock = overlaySrc.substring(shareLabelIdx, (shareLabelIdx + 650).coerceAtMost(overlaySrc.length))
        assertTrue(
            "右侧「分享给好友」胶囊须启用 letterSpacing = 0.4.sp 与 includeFontPadding = false",
            shareLabelBlock.contains("letterSpacing = 0.4.sp") &&
                shareLabelBlock.contains("platformStyle = PlatformTextStyle(includeFontPadding = false)"),
        )
    }

    @Test
    fun shareCardStyleTrackAndCopyCaptionPillShareOpticalBaselineAndTenDpGap() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySrc = detailSrc.substring(overlayStart)

        val thumbStart = overlaySrc.indexOf("label = \"shareStyleThumbProgress\"")
        val ctaStart = overlaySrc.indexOf("// 双枚实体感胶囊按钮：保存晒图卡 + 分享给好友")
        assertTrue("应存在双风格切换轨道与底部双 CTA 分区", thumbStart > 0 && ctaStart > thumbStart)
        val toolbarSrc = overlaySrc.substring(thumbStart, ctaStart)

        assertTrue(
            "双风格轨道与「复制配文」微胶囊所在 Row 须保留两模块 10.dp / 三模块紧凑 8.dp 间距契约",
            toolbarSrc.contains("horizontalArrangement = Arrangement.spacedBy(10.dp)") ||
                (overlaySrc.contains("val auxRowSpacingDp = if (hasCompactThreeWayAuxRow) 8.dp else 10.dp") &&
                    toolbarSrc.contains("horizontalArrangement = Arrangement.spacedBy(auxRowSpacingDp)")),
        )

        val styleLabelIdx = toolbarSrc.indexOf("text = style.displayLabel,")
        assertTrue("应存在双风格滑块标签 style.displayLabel", styleLabelIdx > 0)
        val styleLabelBlock = toolbarSrc.substring(styleLabelIdx, (styleLabelIdx + 650).coerceAtMost(toolbarSrc.length))
        assertTrue(
            "双风格滑块标签须启用 letterSpacing = 0.3.sp 与 PlatformTextStyle(includeFontPadding = false)",
            styleLabelBlock.contains("letterSpacing = 0.3.sp") &&
                styleLabelBlock.contains("platformStyle = PlatformTextStyle(includeFontPadding = false)"),
        )

        val copyLabelIdx = toolbarSrc.indexOf("text = if (isCaptionCopied) \"✓ 已复制\" else \"复制配文\"")
        assertTrue("应存在「复制配文 / ✓ 已复制」微胶囊文案", copyLabelIdx > 0)
        val copyLabelBlock = toolbarSrc.substring(copyLabelIdx, (copyLabelIdx + 650).coerceAtMost(toolbarSrc.length))
        assertTrue(
            "「复制配文 / ✓ 已复制」微胶囊须启用 letterSpacing = 0.3.sp 与 PlatformTextStyle(includeFontPadding = false)",
            copyLabelBlock.contains("letterSpacing = 0.3.sp") &&
                copyLabelBlock.contains("platformStyle = PlatformTextStyle(includeFontPadding = false)"),
        )
    }

    @Test
    fun round31ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        )
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        targets.forEach { relPath ->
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
