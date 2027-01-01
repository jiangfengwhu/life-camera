package com.lifecamera.app.ui.museum

import com.lifecamera.app.audio.HapticCue
import com.lifecamera.app.data.PhotoExifSnapshot
import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第二十轮（Batch 5 收官轮：爆款传播晒图与体验冲刺专项）契约守护测试：
 * 1. 验证无故事照片自适应「徕卡画幅」晒图卡（cardBottom = 1120f，有故事保持 908f，纵向坐标严格无重叠）；
 * 2. 验证晒图预览零重影终极净化（isSharePreviewOpen == true 时底层主明信片容器 graphicsLayer alpha 收敛至 0.12f）
 *    与第 7 屏暗房黑胶实渲测试入库及拼接脚本支持；
 * 3. 验证「保存晒图卡」原位多巴胺正反馈（✓ 已存相册、HapticCue.CONFIRM、1400ms 自动恢复、保持预览层打开）；
 * 4. 验证暗房黑胶风格「EXIF 摄影志微标」（暖香槟金等宽字体、无参数时优雅省略零占位）；
 * 5. 验证严守零新增 Compose Canvas、零禁用转场红线及离线 PBR 总资产 < 2 MB。
 */
class Round20ShareCardPolishContractTest {

    private fun resolveAppRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "src/main/java").isDirectory -> cwd
            File(cwd, "app/src/main/java").isDirectory -> File(cwd, "app")
            else -> cwd
        }
    }

    private fun resolveRepoRoot(): File {
        val appRoot = resolveAppRoot()
        return if (appRoot.name == "app") appRoot.parentFile ?: appRoot else appRoot
    }

    private fun readSource(relativePath: String): String {
        val appRoot = resolveAppRoot()
        val file = File(appRoot, relativePath)
        assertTrue("Expected source file to exist: ${file.absolutePath}", file.isFile)
        return file.readText()
    }

    @Test
    fun storylessShareCardExtendsToLeicaFrame1120fWithoutOverlap() {
        val storyMetrics = EditorialShareCardRenderer.resolveDoubleSidedCardVerticalMetrics("傍晚的海风吹过防波堤。")
        val storylessMetrics = EditorialShareCardRenderer.resolveDoubleSidedCardVerticalMetrics(null)

        assertFalse(storyMetrics.isStoryless)
        assertTrue(storylessMetrics.isStoryless)
        assertEquals(908f, storyMetrics.cardBottomY, 0.01f)
        assertEquals(1120f, storylessMetrics.cardBottomY, 0.01f)
        assertTrue(storylessMetrics.cardBottomY < storylessMetrics.exifBaselineY)
        assertTrue(storylessMetrics.exifBaselineY < storylessMetrics.dividerY)
        assertTrue(storylessMetrics.dividerY < storylessMetrics.eyebrowBaselineY)
        assertTrue(storylessMetrics.eyebrowBaselineY + 12f < storylessMetrics.footerRuleY)
        assertTrue(storylessMetrics.footerRuleY < storylessMetrics.cassetteStripTopY)
        assertTrue(storylessMetrics.cassetteStripTopY + 56f <= storylessMetrics.footerBaselineY)
    }

    @Test
    fun sharePreviewConvergesUnderlyingPostcardAlphaTo012AndCaptures7thDarkroomScreen() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "打开晒图预览层时须通过 graphicsLayer 将底层主明信片容器 alpha 收敛至 0.12f",
            detailSrc.contains("val sharePreviewCardAlpha = if (isSharePreviewOpen)") &&
                detailSrc.contains("1f - (1f - 0.12f) * sharePreviewProgress.value.coerceIn(0f, 1f)") &&
                detailSrc.contains("alpha = if (isSlotHandedOff) 0f else sharePreviewCardAlpha"),
        )

        val screenshotTestSrc = readSource("src/test/java/com/lifecamera/app/ui/UiBeforeAfterScreenshotTest.kt")
        assertTrue(
            "UiBeforeAfterScreenshotTest 须包含第 7 屏暗房黑胶实渲测试与 EXIF 注入",
            screenshotTestSrc.contains("fun capture_07_share_card_darkroom()") &&
                screenshotTestSrc.contains("07_share_card_darkroom.png") &&
                screenshotTestSrc.contains("TAG_FOCAL_LENGTH_IN_35MM_FILM"),
        )

        val stitchScript = File(resolveRepoRoot(), "scripts/stitch_before_after.py")
        assertTrue("Expected stitch_before_after.py to exist", stitchScript.isFile)
        val stitchSrc = stitchScript.readText()
        assertTrue(
            "stitch_before_after.py 须支持第 7 屏 07_share_card_darkroom.png 标头与缺失占位",
            stitchSrc.contains("07_share_card_darkroom.png") &&
                stitchSrc.contains("build_missing_before_placeholder"),
        )
    }

    @Test
    fun saveShareCardShowsInPlaceConfirmFeedbackFor1400msWithoutDismissingPreview() {
        assertTrue("HapticCue 须定义 CONFIRM 枚举项", HapticCue.entries.contains(HapticCue.CONFIRM))

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "保存晒图卡成功后须触发 HapticCue.CONFIRM、切换为「✓ 已存相册」、维持 1400ms 后自动恢复且保持预览层打开",
            detailSrc.contains("tactile.haptic(HapticCue.CONFIRM)") &&
                detailSrc.contains("isShareCardSavedSuccess = true") &&
                detailSrc.contains("delay(1400L)") &&
                detailSrc.contains("✓ 已存相册") &&
                detailSrc.contains("animateColorAsState"),
        )
    }

    @Test
    fun darkroomVinylSupportsRestrainedChampagneGoldExifMicroBadge() {
        val badge = EditorialShareCardRenderer.formatDarkroomExifBadge(
            PhotoExifSnapshot(
                focalLengthMm = "35mm",
                aperture = "f/1.8",
                shutterSpeed = "1/250s",
                iso = "ISO 100",
            ),
        )
        assertEquals("35mm · f/1.8 · 1/250s · ISO 100", badge)
        assertNull(EditorialShareCardRenderer.formatDarkroomExifBadge(null))
        assertNull(EditorialShareCardRenderer.formatDarkroomExifBadge(PhotoExifSnapshot(resolution = "4032 × 3024")))

        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        assertTrue(
            "EditorialShareCardRenderer 暗房黑胶分支须以暖香槟金等宽字体绘制 EXIF 摄影志微标",
            rendererSrc.contains("formatDarkroomExifBadge(exifSnapshot)") &&
                (rendererSrc.contains("Color.argb(212, 0xD4, 0xB8, 0x8C)") || rendererSrc.contains("0xDE, 0xC6, 0x9E")) &&
                rendererSrc.contains("verticalMetrics.exifBaselineY"),
        )
    }

    @Test
    fun round20ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        assertFalse("MuseumExhibitDetailScreen.kt 严禁新增 Compose Canvas", detailSrc.contains(forbiddenCanvas))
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
