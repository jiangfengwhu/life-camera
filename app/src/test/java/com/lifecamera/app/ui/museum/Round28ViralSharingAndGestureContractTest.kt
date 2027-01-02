package com.lifecamera.app.ui.museum

import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第二十八轮（Batch 7 第 4 轮：爆款传播与体验冲刺 98.6+ 专项）契约与单元测试：
 * 1. 新卡正面顶栏零噪音升级「翻面留声」引导：覆盖 `resolveDetailTopFaceLabel` 全部 8 种状态组合；
 * 2. 晒图卡无语音纯照片底栏左侧优雅对称收口：覆盖 `resolveShareCardFooterLeftText` 与紧凑 EXIF / `"XIANGSU · ARCHIVE"` 回落；
 * 3. 晒图预览一键「复制配文」小红书/朋友圈发帖助攻微胶囊：覆盖 `formatShareCaptionForClipboard` 与 `LocalClipboardManager` / `1400L` 自动复原 / `HapticCue.TICK`；
 * 4. 详情页单手「轻滑下拉放回架上」直觉手势：覆盖 `shouldTriggerDetailSwipeDownPutBack`（`84.dp` 与 `1.4f` 纵向主导比及编辑/预览/录音态隔离）；
 * 5. 守护工程与视觉红线：零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、离线 PBR 资产总体积 `< 2 MB`。
 */
class Round28ViralSharingAndGestureContractTest {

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
    fun resolveDetailTopFaceLabelCoversAllEightStateCombinations() {
        // 背面态无论是否有故事或语音均固定为「背面」
        assertEquals("背面", resolveDetailTopFaceLabel(isShowingBackFace = true, hasStory = false, hasVoiceMemo = false))
        assertEquals("背面", resolveDetailTopFaceLabel(isShowingBackFace = true, hasStory = true, hasVoiceMemo = false))
        assertEquals("背面", resolveDetailTopFaceLabel(isShowingBackFace = true, hasStory = false, hasVoiceMemo = true))
        assertEquals("背面", resolveDetailTopFaceLabel(isShowingBackFace = true, hasStory = true, hasVoiceMemo = true))

        // 正面态：既无故事也无语音时升级为「翻面留声」，任一存在即恢复克制的「正面」
        assertEquals("翻面留声", resolveDetailTopFaceLabel(isShowingBackFace = false, hasStory = false, hasVoiceMemo = false))
        assertEquals("正面", resolveDetailTopFaceLabel(isShowingBackFace = false, hasStory = true, hasVoiceMemo = false))
        assertEquals("正面", resolveDetailTopFaceLabel(isShowingBackFace = false, hasStory = false, hasVoiceMemo = true))
        assertEquals("正面", resolveDetailTopFaceLabel(isShowingBackFace = false, hasStory = true, hasVoiceMemo = true))

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "详情页顶部状态胶囊须调用 resolveDetailTopFaceLabel 绑定正面/翻面留声/背面副标签",
            detailSrc.contains("val topFaceLabel = resolveDetailTopFaceLabel(") &&
                detailSrc.contains("hasStory = storyDraft.isNotBlank()"),
        )
    }

    @Test
    fun resolveShareCardFooterLeftTextBalancesVoicelessFooterWithExifOrArchiveFallback() {
        // 有语音留声时由 SIDE A 卡带条占据，底栏左侧摄影志微标返回 null
        assertNull(
            EditorialShareCardRenderer.resolveShareCardFooterLeftText(
                hasVoiceMemo = true,
                exifSummary = "35mm · f/1.8",
            ),
        )
        assertNull(
            EditorialShareCardRenderer.resolveShareCardFooterLeftText(
                hasVoiceMemo = true,
                exifSummary = null,
            ),
        )

        // 无语音纯照片：优先展示紧凑 EXIF 摘要，空白或缺失时回落 XIANGSU · ARCHIVE
        assertEquals(
            "35mm · f/1.8",
            EditorialShareCardRenderer.resolveShareCardFooterLeftText(
                hasVoiceMemo = false,
                exifSummary = "  35mm · f/1.8  ",
            ),
        )
        assertEquals(
            "XIANGSU · ARCHIVE",
            EditorialShareCardRenderer.resolveShareCardFooterLeftText(
                hasVoiceMemo = false,
                exifSummary = null,
            ),
        )
        assertEquals(
            "XIANGSU · ARCHIVE",
            EditorialShareCardRenderer.resolveShareCardFooterLeftText(
                hasVoiceMemo = false,
                exifSummary = "   ",
            ),
        )

        // 紧凑 EXIF 摘要最多保留前 2 项真实光学参数，绝不回退分辨率
        val fullExif = PhotoExifSnapshot(
            focalLengthMm = "35mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
        )
        assertEquals(
            "35mm · f/1.8",
            EditorialShareCardRenderer.formatCompactFooterExifSummary(fullExif),
        )
        assertNull(
            EditorialShareCardRenderer.formatCompactFooterExifSummary(
                PhotoExifSnapshot(resolution = "4032 × 3024"),
            ),
        )

        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        assertTrue(
            "EditorialShareCardRenderer 须在无语音纯照片底栏左侧调用 resolveShareCardFooterLeftText 渲染摄影志微标",
            rendererSrc.contains("val footerLeftText = resolveShareCardFooterLeftText(") &&
                rendererSrc.contains("SHARE_CARD_FOOTER_ARCHIVE_FALLBACK"),
        )
    }

    @Test
    fun formatShareCaptionForClipboardAndPreviewOverlayCopyCapsuleContract() {
        assertEquals(
            "「傍晚的海风吹过防波堤」 · 青岛 · 八大关 #像诉",
            formatShareCaptionForClipboard(
                story = "  傍晚的海风吹过防波堤  ",
                location = "  青岛 · 八大关 ",
            ),
        )
        assertEquals(
            "「傍晚的海风吹过防波堤」 #像诉",
            formatShareCaptionForClipboard(
                story = "傍晚的海风吹过防波堤",
                location = null,
            ),
        )
        assertEquals(
            "「傍晚的海风吹过防波堤」 #像诉",
            formatShareCaptionForClipboard(
                story = "傍晚的海风吹过防波堤",
                location = "   ",
            ),
        )
        assertEquals("", formatShareCaptionForClipboard(story = null, location = "青岛"))
        assertEquals("", formatShareCaptionForClipboard(story = "   ", location = "青岛"))

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySrc = detailSrc.substring(overlayStart)

        assertTrue(
            "ShareCardPreviewOverlay 须在有故事时渲染「复制配文」微胶囊，支持 LocalClipboardManager、HapticCue.TICK 与 1.4s ✓ 已复制 自动复原",
            overlaySrc.contains("if (story.isNotBlank())") &&
                overlaySrc.contains("LocalClipboardManager.current") &&
                overlaySrc.contains("formatShareCaptionForClipboard(") &&
                overlaySrc.contains("tactile.haptic(HapticCue.TICK)") &&
                overlaySrc.contains("delay(1400L)") &&
                overlaySrc.contains("\"✓ 已复制\"") &&
                overlaySrc.contains("\"复制配文\""),
        )
    }

    @Test
    fun detailSwipeDownPutBackGestureRespectsThresholdDominanceAndGuardStates() {
        val thresholdPx = 220f

        // 纵向累计下滑 > 84.dp 且 abs(totalY) > abs(totalX) * 1.4f 时触发
        assertTrue(
            shouldTriggerDetailSwipeDownPutBack(
                totalX = 40f,
                totalY = 260f,
                thresholdPx = thresholdPx,
                canDismissBySwipeDown = true,
            ),
        )
        // 未超过阈值不触发
        assertFalse(
            shouldTriggerDetailSwipeDownPutBack(
                totalX = 0f,
                totalY = 220f,
                thresholdPx = thresholdPx,
                canDismissBySwipeDown = true,
            ),
        )
        // 上滑（负 Y）不触发
        assertFalse(
            shouldTriggerDetailSwipeDownPutBack(
                totalX = 0f,
                totalY = -300f,
                thresholdPx = thresholdPx,
                canDismissBySwipeDown = true,
            ),
        )
        // 横向主导（如 3D 翻面斜滑，abs(totalY) <= abs(totalX) * 1.4f）不触发
        assertFalse(
            shouldTriggerDetailSwipeDownPutBack(
                totalX = 200f,
                totalY = 260f,
                thresholdPx = thresholdPx,
                canDismissBySwipeDown = true,
            ),
        )
        // 编辑态 / 预览态 / 录音态禁用时不触发
        assertFalse(
            shouldTriggerDetailSwipeDownPutBack(
                totalX = 0f,
                totalY = 320f,
                thresholdPx = thresholdPx,
                canDismissBySwipeDown = false,
            ),
        )
        // 异常浮点输入安全兜底
        assertFalse(
            shouldTriggerDetailSwipeDownPutBack(
                totalX = Float.NaN,
                totalY = 320f,
                thresholdPx = thresholdPx,
                canDismissBySwipeDown = true,
            ),
        )

        assertEquals(84f, DETAIL_SWIPE_DOWN_PUT_BACK_THRESHOLD_DP, 0.001f)
        assertEquals(1.4f, DETAIL_SWIPE_DOWN_VERTICAL_DOMINANCE_RATIO, 0.001f)

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "详情页主容器须在 !isBackEditing && !isJournalEditing && !isSharePreviewOpen 且非录音态下检测纵向主导下滑放回手势并复用 triggerPutBackToRack()",
            detailSrc.contains("!isBackEditing &&") &&
                detailSrc.contains("!isJournalEditing &&") &&
                detailSrc.contains("!isSharePreviewOpen &&") &&
                detailSrc.contains("cassettePhase != CassetteDeckPhase.RECORDING") &&
                detailSrc.contains("shouldTriggerDetailSwipeDownPutBack(") &&
                detailSrc.contains("triggerPutBackToRack()"),
        )
    }

    @Test
    fun round28ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertFalse("MuseumExhibitDetailScreen.kt 严禁新增 Compose 绘制画布", detailSrc.contains(forbiddenCanvas))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用淡入转场", detailSrc.contains(forbiddenFadeIn))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用淡出转场", detailSrc.contains(forbiddenFadeOut))
        assertFalse("MuseumExhibitDetailScreen.kt 严禁使用交叉淡入淡出", detailSrc.contains(forbiddenCrossfade))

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
