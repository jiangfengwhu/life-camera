package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第十二轮（Batch 3 收官轮）爆款晒图预览闭环、交互降噪与 60fps 性能专项契约守护测试：
 * 1. 详情页点击分享先浮现 3:4 双面明信片晒图成片预览浮层（暖调磨砂半透幕布 + graphicsLayer 过渡 + 保存晒图卡 & 分享给好友双胶囊）；
 * 2. Pico 相册「已在架上」照片柔化降噪（alpha = 0.72f + 暖霜遮罩 + ✓ 已在架上）与「清空」已选按钮；
 * 3. 首页一次性「翻面留声」微引导（持久化标记 + 3.5s graphicsLayer 淡出 + 点击明信片即永久消失）；
 * 4. Pico 相册 Coil 320px 精准解码 + 稳定 memoryCacheKey/diskCacheKey，以及 3:4 晒图卡按内容键控异步缓存；
 * 5. 严守工程红线（零 Compose Canvas、零 fadeIn/fadeOut/Crossfade 与 Pico 配色不变）。
 */
class Round12SharePreviewAlbumUxPerfContractTest {

    private fun readSource(relativePath: String): String {
        val candidates = listOf(
            File(relativePath),
            File("app/$relativePath"),
            File("../app/$relativePath"),
        )
        val file = candidates.firstOrNull { it.isFile }
            ?: error("Cannot locate source file: $relativePath (cwd=${File(".").absolutePath})")
        return file.readText()
    }

    @Test
    fun detailShareOpens3x4PreviewOverlayWithSaveAndShareCapsules() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "详情页分享按钮须先打开晒图成片预览浮层 openShareCardPreview()",
            detailSrc.contains("openShareCardPreview()") &&
                detailSrc.contains("ShareCardPreviewOverlay(") &&
                detailSrc.contains("aspectRatio(3f / 4f)"),
        )
        assertTrue(
            "晒图预览浮层须提供「保存晒图卡」与「分享给好友」双胶囊按钮与右上角关闭入口",
            detailSrc.contains("\"保存晒图卡\"") &&
                detailSrc.contains("\"分享给好友\"") &&
                detailSrc.contains("\"关闭晒图预览\""),
        )
    }

    @Test
    fun picoAlbumSoftensImportedPhotosAddsClearButtonAndLocks320pxCoilCache() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        assertTrue(
            "已入架照片须施加 alpha = 0.72f 柔化降噪并展示「✓ 已在架上」微胶囊",
            picoSrc.contains("alpha = if (isImported && !isSelected) 0.72f else 1f") &&
                picoSrc.contains("\"✓ 已在架上\""),
        )
        assertTrue(
            "已选数量大于 0 时须提供极简「清空」文本按钮并触发 HapticCue.TICK",
            picoSrc.contains("text = \"清空\"") &&
                picoSrc.contains("selectedUris.clear()") &&
                picoSrc.contains("fontSize = 12.sp"),
        )
        assertTrue(
            "Pico 相册 Coil ImageRequest 须锁定 320px、Precision.INEXACT 与稳定 memoryCacheKey/diskCacheKey",
            picoSrc.contains(".size(320)") &&
                picoSrc.contains(".precision(Precision.INEXACT)") &&
                picoSrc.contains(".memoryCacheKey(thumbCacheKey)") &&
                picoSrc.contains(".diskCacheKey(thumbCacheKey)"),
        )
    }

    @Test
    fun homeGalleryProvidesOneTimeFlipBackGuideWithPersistenceAnd3500msDelay() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "首页须实现持久化标记与「轻点明信片，翻到背面写信留声」微引导及 3.5s 淡出",
            gallerySrc.contains("PostcardFlipGuidePrefs") &&
                gallerySrc.contains("轻点明信片，翻到背面写信留声") &&
                gallerySrc.contains("delay(3500L)") &&
                gallerySrc.contains("PostcardFlipGuidePrefs.markFlippedPostcardBack(context)"),
        )
        assertTrue(
            "详情页翻至背面时须同步写入 PostcardFlipGuidePrefs 持久化标记",
            detailSrc.contains("PostcardFlipGuidePrefs.markFlippedPostcardBack(context)"),
        )
    }

    @Test
    fun shareCardCacheKeyInvalidatesWhenStoryLocationOrVoiceDurationChanges() {
        val baseKey = EditorialShareCardRenderer.buildCacheKey(
            recordId = "rec_01",
            photoPath = "/tmp/p1.jpg",
            story = "海风吹过防波堤",
            location = "青岛 · 八大关",
            hasVoiceMemo = true,
            voiceDurationMs = 14_000L,
        )
        val sameKey = EditorialShareCardRenderer.buildCacheKey(
            recordId = "rec_01",
            photoPath = "/tmp/p1.jpg",
            story = "  海风吹过防波堤  ",
            location = "青岛 · 八大关",
            hasVoiceMemo = true,
            voiceDurationMs = 14_000L,
        )
        val changedStoryKey = EditorialShareCardRenderer.buildCacheKey(
            recordId = "rec_01",
            photoPath = "/tmp/p1.jpg",
            story = "新的故事内容",
            location = "青岛 · 八大关",
            hasVoiceMemo = true,
            voiceDurationMs = 14_000L,
        )
        val changedLocationKey = EditorialShareCardRenderer.buildCacheKey(
            recordId = "rec_01",
            photoPath = "/tmp/p1.jpg",
            story = "海风吹过防波堤",
            location = "上海 · 安福路",
            hasVoiceMemo = true,
            voiceDurationMs = 14_000L,
        )
        val changedVoiceKey = EditorialShareCardRenderer.buildCacheKey(
            recordId = "rec_01",
            photoPath = "/tmp/p1.jpg",
            story = "海风吹过防波堤",
            location = "青岛 · 八大关",
            hasVoiceMemo = true,
            voiceDurationMs = 21_000L,
        )
        assertEquals("相同内容须命中同一缓存键", baseKey, sameKey)
        assertNotEquals("故事变动须自动失效缓存键", baseKey, changedStoryKey)
        assertNotEquals("地点变动须自动失效缓存键", baseKey, changedLocationKey)
        assertNotEquals("留声时长变动须自动失效缓存键", baseKey, changedVoiceKey)
    }

    @Test
    fun round12ModifiedFilesRespectEngineeringRedlines() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumVectorIcons.kt",
        )
        targets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas(", src.contains("Canvas("))
            assertFalse("$relPath 严禁使用 fadeIn(", src.contains("fadeIn("))
            assertFalse("$relPath 严禁使用 fadeOut(", src.contains("fadeOut("))
            assertFalse("$relPath 严禁使用 Crossfade(", src.contains("Crossfade("))
        }
    }
}
