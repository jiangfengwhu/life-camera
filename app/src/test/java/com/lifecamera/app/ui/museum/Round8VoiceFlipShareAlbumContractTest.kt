package com.lifecamera.app.ui.museum

import com.lifecamera.app.data.MediaStoreExifAndMigrationIntegrityContract
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.PersistedStore
import com.lifecamera.app.ui.detail.EditorialShareCardRenderer
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第八轮爆款晒图体验、有声时长真实回显与满格相册实渲闭环契约守护测试。
 */
class Round8VoiceFlipShareAlbumContractTest {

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
    fun memoryRecordPersistsAndMigratesVoiceMemoPathAndDurationMs() {
        val json = Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }
        val original = MemoryRecord(
            id = "voice_r8_01",
            photoPath = "/data/user/0/com.lifecamera.app/files/photos/p1.jpg",
            note = "海风与汽笛",
            location = "青岛 · 八大关",
            timestampMillis = 1_767_139_200_000L,
            voiceMemoPath = "/data/user/0/com.lifecamera.app/files/voice_memos/memo_voice_r8_01.m4a",
            voiceDurationMs = 14_000L,
        )
        val encoded = json.encodeToString(PersistedStore(memories = listOf(original)))
        val outcome = MediaStoreExifAndMigrationIntegrityContract.quarantineCorruptEntries(encoded)
        assertFalse("序列化结果不应被判定为损坏", outcome.report.isWholePayloadCorrupt)
        val restored = outcome.store.memories.single()
        assertEquals(original.voiceMemoPath, restored.voiceMemoPath)
        assertEquals(14_000L, restored.voiceDurationMs)
    }

    @Test
    fun detailHeaderStatusCapsuleIsClickable3dFlipEntryWithPressSpringAndMicroIcon() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        assertTrue(
            "PostcardRackEditorialHeader 须接入 0.94f 按压缩放弹簧与 11.dp 右侧矢量微图标",
            gallerySrc.contains("0.94f") &&
                gallerySrc.contains("collectIsPressedAsState") &&
                gallerySrc.contains("statusCapsuleTrailingIcon") &&
                gallerySrc.contains("Modifier.size(11.dp)"),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 顶栏状态胶囊须绑定点击 3D 翻面动作、翻页音效与 FlipCard 微图标",
            detailSrc.contains("onStatusCapsuleClick = {") &&
                detailSrc.contains("statusCapsuleTrailingIcon = MuseumVectorIcons.FlipCard") &&
                detailSrc.contains("MechanicalSound.PAPER_FLIP") &&
                detailSrc.contains("animateFlipTo(!isFlippedToBack)"),
        )
    }

    @Test
    fun cassetteDeckAvoidsZeroZeroPlaceholderAndDetailPersistsVoiceDuration() {
        val backSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        assertTrue(
            "PostcardCassetteTapeDeck 须对未知时长的已录状态使用 --:-- 兜底而非 00:00",
            backSrc.contains("\"--:--\""),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 须初始化并持久化 voiceDurationMs",
            detailSrc.contains("activeRecord.voiceDurationMs") &&
                detailSrc.contains("voiceDurationMs = fallbackDurationMs") &&
                detailSrc.contains("voiceDurationMs = exactDurationMs"),
        )
    }

    @Test
    fun editorialShareCardSupports3x4DoubleSidedCassetteFormat() {
        assertEquals(1080, EditorialShareCardRenderer.SHARE_CARD_3X4_WIDTH_PX)
        assertEquals(1440, EditorialShareCardRenderer.SHARE_CARD_3X4_HEIGHT_PX)
        assertEquals("SIDE A · 00:14", EditorialShareCardRenderer.formatCassetteShareDuration(14_000L))
        assertEquals("SIDE A · 01:05", EditorialShareCardRenderer.formatCassetteShareDuration(65_000L))
        assertEquals("SIDE A · 留声", EditorialShareCardRenderer.formatCassetteShareDuration(0L))
    }

    @Test
    fun picoAlbumPreviewOverrideDefaultsToNullAndPreservesWarmPaletteAndUnauthorizedState() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        assertTrue(
            "PicoEmbeddedAlbumPage 须提供默认 null 的 previewOverride 参数以保持生产路径 100% 不变",
            picoSrc.contains("previewOverride: PicoAlbumPreviewOverride? = null"),
        )
        assertTrue(
            "PicoEmbeddedAlbumPage 须保留原有未授权空态与奶白暖调配色",
            picoSrc.contains("val creamSurface = Color(0xFFFBF7F0)") &&
                picoSrc.contains("val accentTerracotta = Color(0xFFC25B3A)") &&
                picoSrc.contains("\"翻开你的相册\"") &&
                picoSrc.contains("\"允许访问\""),
        )
    }

    @Test
    fun round8ModifiedComposeFilesRespectEngineeringRedlines() {
        val composeTargets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
        )
        composeTargets.forEach { path ->
            val src = readSource(path)
            assertFalse("$path 严禁新增 Compose Canvas(", src.contains("Canvas("))
            assertFalse("$path 严禁使用 fadeIn(", src.contains("fadeIn("))
            assertFalse("$path 严禁使用 fadeOut(", src.contains("fadeOut("))
            assertFalse("$path 严禁使用 Crossfade(", src.contains("Crossfade("))
        }
    }
}
