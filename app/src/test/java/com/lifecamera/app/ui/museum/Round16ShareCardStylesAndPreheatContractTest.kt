package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import com.lifecamera.app.ui.detail.ShareCardStyle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第十六轮（Round 16/100 · Batch 4 收官轮：爆款传播晒图、交互效率与性能冲刺 96+ 专项）契约守护测试：
 * 1. 验证 06 晒图成片预览层零穿透画廊聚光：底层顶栏与底部「放回架上」胶囊通过 graphicsLayer 淡出至 alpha=0f 并禁用点击，暗幕沉稳化至 0xFF1A1410@0.86f；
 * 2. 验证 3:4 晒图成片支持 WARM_COTTON（暖棉纸）与 DARKROOM_VINYL（暗房黑胶）双风格、1px 极细分隔线（#E5DAC8 / #4A3E33）、NO.%02d 编号与扩展 LRU 缓存键，
 *    并在预览层提供极简双风格切换微胶囊与 HapticCue.TICK；
 * 3. 验证 Pico 相册「清空」升级为暖沙触控微胶囊（RoundedCornerShape(999.dp)、#F0E6D8、horizontal=9.dp/vertical=3.dp、#6B5948、11.5.sp、minHeight=28.dp）；
 * 4. 验证详情页静止 350ms 后台静默预热默认 WARM_COTTON 3:4 晒图卡至 4-entry LRU 缓存；
 * 5. 验证严守零新增 Canvas、零禁用转场红线及离线 PBR 总资产 < 2 MB。
 */
class Round16ShareCardStylesAndPreheatContractTest {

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
    fun shareCardPreviewZeroBleedSpotlightAndDeepenedScrim() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "ShareCardPreviewOverlay 暗幕底色须沉稳化至 Color(0xFF1A1410).copy(alpha = 0.86f)",
            detailSrc.contains("Color(0xFF1A1410).copy(alpha = 0.86f)"),
        )
        assertTrue(
            "打开晒图预览层时须通过 graphicsLayer 淡出底层顶栏与底部「放回架上」胶囊并禁用底层点击",
            detailSrc.contains("statusCapsuleClickEnabled = !isJournalEditing && !isReturningToRack && !isSharePreviewOpen") &&
                detailSrc.contains("val sharePreviewHideAlpha = if (isSharePreviewOpen)") &&
                detailSrc.contains("enabled = !isSharePreviewOpen"),
        )
    }

    @Test
    fun editorialShareCardSupportsDualStylesHairlinePostcardIndexAndExtendedCacheKey() {
        val rendererSrc = readSource("src/main/java/com/lifecamera/app/ui/detail/EditorialShareCardRenderer.kt")
        assertTrue(
            "EditorialShareCardRenderer 须定义 WARM_COTTON 与 DARKROOM_VINYL 双风格及对应色票与 1px 细分隔线",
            rendererSrc.contains("enum class ShareCardStyle") &&
                rendererSrc.contains("WARM_COTTON(\"暖棉纸\")") &&
                rendererSrc.contains("DARKROOM_VINYL(\"暗房黑胶\")") &&
                rendererSrc.contains("#E5DAC8") &&
                rendererSrc.contains("#1E1A17") &&
                rendererSrc.contains("#F4EFE6") &&
                rendererSrc.contains("#4A3E33") &&
                rendererSrc.contains("NO.%02d"),
        )

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "ShareCardPreviewOverlay 须提供暖棉纸 / 暗房黑胶双风格切换微胶囊与 HapticCue.TICK",
            detailSrc.contains("ShareCardStyle.entries.forEach") &&
                detailSrc.contains("切换晒图风格：") &&
                detailSrc.contains("fun selectShareCardStyle(targetStyle: ShareCardStyle)"),
        )

        assertEquals("NO.01", EditorialShareCardRenderer.formatPostcardIndexNumber(1))
        assertEquals("NO.09", EditorialShareCardRenderer.formatPostcardIndexNumber(9))

        val warmKey = EditorialShareCardRenderer.buildCacheKey(
            recordId = "r16_rec",
            photoPath = "/tmp/r16.jpg",
            story = "测试故事",
            location = "青岛 · 八大关",
            hasVoiceMemo = true,
            voiceDurationMs = 14_000L,
            style = ShareCardStyle.WARM_COTTON,
            cardIndex = 1,
        )
        val darkKey = EditorialShareCardRenderer.buildCacheKey(
            recordId = "r16_rec",
            photoPath = "/tmp/r16.jpg",
            story = "测试故事",
            location = "青岛 · 八大关",
            hasVoiceMemo = true,
            voiceDurationMs = 14_000L,
            style = ShareCardStyle.DARKROOM_VINYL,
            cardIndex = 1,
        )
        val index2Key = EditorialShareCardRenderer.buildCacheKey(
            recordId = "r16_rec",
            photoPath = "/tmp/r16.jpg",
            story = "测试故事",
            location = "青岛 · 八大关",
            hasVoiceMemo = true,
            voiceDurationMs = 14_000L,
            style = ShareCardStyle.WARM_COTTON,
            cardIndex = 2,
        )
        assertNotEquals("双风格必须生成不同缓存键", warmKey, darkKey)
        assertNotEquals("不同 cardIndex 必须生成不同缓存键", warmKey, index2Key)
    }

    @Test
    fun picoAlbumUpgradesClearActionToWarmSandMicroCapsule() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        assertTrue(
            "Pico 相册「清空」须升级为暖沙触控微胶囊（RoundedCornerShape(999.dp)、#F0E6D8、26.dp 等高/10.dp 水平内边距、#6B5948、11.5.sp、minHeight=28.dp）",
            picoSrc.contains(".heightIn(min = 28.dp)") &&
                picoSrc.contains(".clip(RoundedCornerShape(999.dp))") &&
                picoSrc.contains(".background(Color(0xFFF0E6D8))") &&
                (picoSrc.contains(".padding(horizontal = 9.dp, vertical = 3.dp)") ||
                    (picoSrc.contains(".height(26.dp)") && picoSrc.contains(".padding(horizontal = 10.dp)"))) &&
                picoSrc.contains("color = Color(0xFF6B5948)") &&
                picoSrc.contains("fontSize = 11.5.sp"),
        )
    }

    @Test
    fun detailScreenSilentlyPreheatsDefaultShareCardAfter350ms() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "详情页须在 LaunchedEffect 中 delay(350L) 静默预热默认或偏爱皮肤的 3:4 晒图卡并命中跳过",
            detailSrc.contains("LaunchedEffect(activeRecord.id") &&
                detailSrc.contains("delay(350L)") &&
                detailSrc.contains("EditorialShareCardRenderer.peekCachedShareCardBitmap(") &&
                (detailSrc.contains("style = ShareCardStyle.WARM_COTTON") || detailSrc.contains("style = preheatStyle")),
        )
    }

    @Test
    fun round16ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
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
