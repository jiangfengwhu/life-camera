package com.lifecamera.app.ui.museum

import com.lifecamera.app.data.PhotoNaturalDimensions
import com.lifecamera.app.data.PhotoStorage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs

class MuseumFrameAspectContractTest {

    private val contract = MuseumFrameAspectContract

    @Test
    fun resolveSafeAspectRatioGuardsInvalidInputsClampsExtremesAndHandlesExifRotation() {
        // 1. 常规比例精确直通
        assertEquals(1.0f, contract.resolveSafeAspectRatio(2048, 2048), 1e-4f)
        assertEquals(0.75f, contract.resolveSafeAspectRatio(1536, 2048), 1e-4f)
        assertEquals(4f / 3f, contract.resolveSafeAspectRatio(4032, 3024), 1e-4f)

        // 2. 零/负像素安全回退至 fallbackAspect，且非法 fallback 安全回退至 0.75f
        assertEquals(0.75f, contract.resolveSafeAspectRatio(0, 0), 1e-4f)
        assertEquals(0.75f, contract.resolveSafeAspectRatio(-100, 1000), 1e-4f)
        assertEquals(0.75f, contract.resolveSafeAspectRatio(1000, -50), 1e-4f)
        assertEquals(1.0f, contract.resolveSafeAspectRatio(0, 0, fallbackAspect = 1.0f), 1e-4f)
        assertEquals(0.75f, contract.resolveSafeAspectRatio(0, 0, fallbackAspect = Float.NaN), 1e-4f)
        assertEquals(0.75f, contract.resolveSafeAspectRatio(0, 0, fallbackAspect = Float.POSITIVE_INFINITY), 1e-4f)
        assertEquals(0.75f, contract.resolveSafeAspectRatio(0, 0, fallbackAspect = -2.0f), 1e-4f)

        // 3. 极端 10:1 与 1:10 严格钳制至 [MIN_DISPLAY_ASPECT, MAX_DISPLAY_ASPECT] (0.66f..1.45f)
        assertEquals(contract.MAX_DISPLAY_ASPECT, contract.resolveSafeAspectRatio(10_000, 1_000), 1e-4f)
        assertEquals(contract.MIN_DISPLAY_ASPECT, contract.resolveSafeAspectRatio(1_000, 10_000), 1e-4f)
        assertEquals(contract.MAX_DISPLAY_ASPECT, contract.resolveSafeAspectRatio(0, 0, fallbackAspect = 3.5f), 1e-4f)
        assertEquals(contract.MIN_DISPLAY_ASPECT, contract.resolveSafeAspectRatio(0, 0, fallbackAspect = 0.2f), 1e-4f)

        // 4. EXIF 90° / 270° / 转置旋转场景自动交换宽高
        // 原始 4032×3024 横图经 EXIF 90°/270° 旋转后应变为 3024×4032 (3:4 = 0.75f)
        assertEquals(
            0.75f,
            contract.resolveSafeAspectRatioWithExif(4032, 3024, contract.EXIF_ORIENTATION_ROTATE_90),
            1e-4f,
        )
        assertEquals(
            0.75f,
            contract.resolveSafeAspectRatioWithExif(4032, 3024, contract.EXIF_ORIENTATION_ROTATE_270),
            1e-4f,
        )
        assertEquals(
            0.75f,
            contract.resolveSafeAspectRatioWithExif(4032, 3024, contract.EXIF_ORIENTATION_TRANSPOSE),
            1e-4f,
        )
        assertEquals(
            0.75f,
            contract.resolveSafeAspectRatioWithExif(4032, 3024, contract.EXIF_ORIENTATION_TRANSVERSE),
            1e-4f,
        )
        // 正向 EXIF 保持原横图 4:3
        assertEquals(
            4f / 3f,
            contract.resolveSafeAspectRatioWithExif(4032, 3024, contract.EXIF_ORIENTATION_NORMAL),
            1e-4f,
        )
        // 原始 1920×1080 (16:9) 经 EXIF 90° 旋转后变为 9:16 竖图并钳制至 0.66f
        assertEquals(
            contract.MIN_DISPLAY_ASPECT,
            contract.resolveSafeAspectRatioWithExif(1920, 1080, contract.EXIF_ORIENTATION_ROTATE_90),
            1e-4f,
        )
    }

    @Test
    fun classifyAspectRatioAccuratelyIdentifiesAllCuratedClasses() {
        // 1:1 Pico 方幅
        assertEquals(CuratedAspectClass.SQUARE_1_1, contract.classifyAspectRatio(1.0f))
        assertEquals(CuratedAspectClass.SQUARE_1_1, contract.classifyAspectRatio(0.95f))
        assertEquals(CuratedAspectClass.SQUARE_1_1, contract.classifyAspectRatio(1.05f))

        // 3:4 Pro 竖幅与 4:5 竖幅
        assertEquals(CuratedAspectClass.PORTRAIT_3_4, contract.classifyAspectRatio(3f / 4f))
        assertEquals(CuratedAspectClass.PORTRAIT_3_4, contract.classifyAspectRatio(4f / 5f))

        // 9:16 长竖幅
        assertEquals(CuratedAspectClass.PORTRAIT_TALL, contract.classifyAspectRatio(9f / 16f))
        assertEquals(CuratedAspectClass.PORTRAIT_TALL, contract.classifyAspectRatio(0.66f))

        // 4:3 / 3:2 常规横幅
        assertEquals(CuratedAspectClass.LANDSCAPE_4_3, contract.classifyAspectRatio(4f / 3f))
        assertEquals(CuratedAspectClass.LANDSCAPE_4_3, contract.classifyAspectRatio(3f / 2f))

        // 16:9 / 21:9 宽幅横图
        assertEquals(CuratedAspectClass.LANDSCAPE_WIDE, contract.classifyAspectRatio(16f / 9f))
        assertEquals(CuratedAspectClass.LANDSCAPE_WIDE, contract.classifyAspectRatio(21f / 9f))

        // 非法输入安全兜底至 PORTRAIT_3_4
        assertEquals(CuratedAspectClass.PORTRAIT_3_4, contract.classifyAspectRatio(0f))
        assertEquals(CuratedAspectClass.PORTRAIT_3_4, contract.classifyAspectRatio(-1.5f))
        assertEquals(CuratedAspectClass.PORTRAIT_3_4, contract.classifyAspectRatio(Float.NaN))
        assertEquals(CuratedAspectClass.PORTRAIT_3_4, contract.classifyAspectRatio(Float.POSITIVE_INFINITY))
    }

    @Test
    fun computeFittedFrameGeometryRespectsBoundsPreservesShapeAndBalancesVisualMass() {
        val maxW = 330f
        val maxH = 420f

        val square = contract.computeFittedFrameGeometry(maxW, maxH, 2048, 2048)
        val portrait = contract.computeFittedFrameGeometry(maxW, maxH, 1536, 2048)
        val landscape = contract.computeFittedFrameGeometry(maxW, maxH, 4032, 3024)
        val wide = contract.computeFittedFrameGeometry(maxW, maxH, 1920, 1080)
        val tall = contract.computeFittedFrameGeometry(maxW, maxH, 1080, 1920)

        val allGeometries = listOf(square, portrait, landscape, wide, tall)
        for (geo in allGeometries) {
            assertTrue("宽度应有限且 > 0", geo.widthDp.isFinite() && geo.widthDp > 0f)
            assertTrue("高度应有限且 > 0", geo.heightDp.isFinite() && geo.heightDp > 0f)
            assertTrue("宽度不得超出容器上限 ($geo)", geo.widthDp <= maxW + 1e-3f)
            assertTrue("高度不得超出容器上限 ($geo)", geo.heightDp <= maxH + 1e-3f)
            assertEquals(
                "输出宽高比应与 contentAspectRatio 严格一致 ($geo)",
                geo.contentAspectRatio,
                geo.widthDp / geo.heightDp,
                1e-3f,
            )
            assertTrue(
                "展示比例应严格处于安全美学区间 [0.66, 1.45]",
                geo.contentAspectRatio in contract.MIN_DISPLAY_ASPECT..contract.MAX_DISPLAY_ASPECT,
            )
        }

        // 1:1 方图宽等于高
        assertEquals(square.widthDp, square.heightDp, 1e-3f)
        assertEquals(CuratedAspectClass.SQUARE_1_1, square.aspectClass)
        assertFalse(square.isClamped)

        // 横图宽大于高
        assertTrue("4:3 横图应宽大于高", landscape.widthDp > landscape.heightDp)
        assertEquals(CuratedAspectClass.LANDSCAPE_4_3, landscape.aspectClass)
        assertFalse(landscape.isClamped)

        assertTrue("16:9 宽幅横图应宽大于高且触发上限钳制", wide.widthDp > wide.heightDp)
        assertEquals(CuratedAspectClass.LANDSCAPE_WIDE, wide.aspectClass)
        assertTrue(wide.isClamped)
        assertEquals(contract.MAX_DISPLAY_ASPECT, wide.contentAspectRatio, 1e-4f)

        // 竖图高大于宽
        assertTrue("3:4 竖图应高大于宽", portrait.heightDp > portrait.widthDp)
        assertEquals(CuratedAspectClass.PORTRAIT_3_4, portrait.aspectClass)
        assertFalse(portrait.isClamped)

        assertTrue("9:16 长竖图应高大于宽且触发下限钳制", tall.heightDp > tall.widthDp)
        assertEquals(CuratedAspectClass.PORTRAIT_TALL, tall.aspectClass)
        assertTrue(tall.isClamped)
        assertEquals(contract.MIN_DISPLAY_ASPECT, tall.contentAspectRatio, 1e-4f)

        // 等面积视觉均衡校验：3:4 与 1:1 面积比应高度接近，且 3:4 与 4:3 面积比显著优于无均衡的 ~1.62
        val portraitArea = portrait.widthDp * portrait.heightDp
        val squareArea = square.widthDp * square.heightDp
        val landscapeArea = landscape.widthDp * landscape.heightDp
        val portraitToSquareRatio = portraitArea / squareArea
        val portraitToLandscapeRatio = portraitArea / landscapeArea
        assertTrue(
            "3:4 与 1:1 视觉面积比应均衡在 [0.85, 1.15]（实际=$portraitToSquareRatio）",
            portraitToSquareRatio in 0.85f..1.15f,
        )
        assertTrue(
            "3:4 与 4:3 视觉面积比应控制在 <= 1.45 避免横图显得矮小（实际=$portraitToLandscapeRatio）",
            portraitToLandscapeRatio <= 1.45f,
        )

        // 防御 NaN / Infinity / 负容器尺寸
        val invalidContainers = listOf(
            Float.NaN to 420f,
            330f to Float.NaN,
            -100f to 420f,
            330f to -50f,
            0f to 420f,
            Float.POSITIVE_INFINITY to 420f,
        )
        for ((w, h) in invalidContainers) {
            val safe = contract.computeFittedFrameGeometry(w, h, 2048, 2048)
            assertTrue("异常容器不应产生 NaN/Infinity 宽度", safe.widthDp.isFinite() && safe.widthDp >= 0f)
            assertTrue("异常容器不应产生 NaN/Infinity 高度", safe.heightDp.isFinite() && safe.heightDp >= 0f)
            assertTrue("异常容器仍应输出合法比例", safe.contentAspectRatio.isFinite())
        }
    }

    @Test
    fun formatAspectLabelsAndBoundedDimensionLruCacheMeetContract() {
        assertEquals("1:1", contract.formatAspectBadgeLabel(CuratedAspectClass.SQUARE_1_1))
        assertEquals("3:4", contract.formatAspectBadgeLabel(CuratedAspectClass.PORTRAIT_3_4))
        assertEquals("9:16", contract.formatAspectBadgeLabel(CuratedAspectClass.PORTRAIT_TALL))
        assertEquals("4:3", contract.formatAspectBadgeLabel(CuratedAspectClass.LANDSCAPE_4_3))
        assertEquals("16:9", contract.formatAspectBadgeLabel(CuratedAspectClass.LANDSCAPE_WIDE))

        for (aspectClass in CuratedAspectClass.entries) {
            val spoken = contract.formatAspectTalkBackLabel(aspectClass)
            assertTrue("TalkBack 中文画幅标签不应为空: $aspectClass", spoken.isNotBlank())
        }

        // Pico / Pro 默认比例推断
        assertEquals(1.0f, contract.inferDefaultAspectRatio("2026.12.29 · PICO · 28MM"), 1e-4f)
        assertEquals(0.75f, contract.inferDefaultAspectRatio("2026.12.29 · 35MM"), 1e-4f)

        // PhotoStorage 有界 LRU 尺寸缓存契约（上限 128 条）
        PhotoStorage.clearPhotoDimensionCache()
        try {
            assertEquals(128, PhotoStorage.MAX_DIMENSION_CACHE_ENTRIES)
            PhotoStorage.putCachedPhotoDimensions("/invalid/zero.jpg", PhotoNaturalDimensions(0, 100))
            assertNull(PhotoStorage.getCachedPhotoDimensions("/invalid/zero.jpg"))

            for (i in 0 until 150) {
                PhotoStorage.putCachedPhotoDimensions(
                    "/mock/photo_$i.jpg",
                    PhotoNaturalDimensions(1000 + i, 1000),
                )
            }
            assertEquals(
                "LRU 尺寸缓存必须严格有界不超过 128 条",
                PhotoStorage.MAX_DIMENSION_CACHE_ENTRIES,
                PhotoStorage.cachedPhotoDimensionCount(),
            )
            assertNull("最早条目应已被 LRU 淘汰", PhotoStorage.getCachedPhotoDimensions("/mock/photo_0.jpg"))
            val newest = PhotoStorage.getCachedPhotoDimensions("/mock/photo_149.jpg")
            assertNotNull("最新条目应命中缓存", newest)
            assertEquals(1149, newest!!.widthPx)
            assertEquals(1000, newest.heightPx)
        } finally {
            PhotoStorage.clearPhotoDimensionCache()
        }
    }

    @Test
    fun staticSourceAuditVerifiesDeckAndDetailWiringWithoutForbiddenTransitions() {
        val contractFile = File("src/main/java/com/lifecamera/app/ui/museum/MuseumFrameAspectContract.kt")
        val galleryFile = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        val detailFile = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val frameFile = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt")
        val storageFile = File("src/main/java/com/lifecamera/app/data/PhotoStorage.kt")

        val contractSrc = contractFile.readText()
        val gallerySrc = galleryFile.readText()
        val detailSrc = detailFile.readText()
        val frameSrc = frameFile.readText()
        val storageSrc = storageFile.readText()

        // 1. 首页 3D 扇形照片卡组已接入 MuseumFrameAspectContract 与异步尺寸探测
        assertTrue(
            "MuseumGalleryScreen 必须接入 MuseumFrameAspectContract.computeFittedFrameGeometry",
            gallerySrc.contains("MuseumFrameAspectContract.computeFittedFrameGeometry"),
        )
        assertTrue(
            "MuseumGalleryScreen 必须接入 rememberPhotoNaturalDimensions 或 PhotoStorage.probePhotoDimensions",
            gallerySrc.contains("rememberPhotoNaturalDimensions") && gallerySrc.contains("PhotoStorage.probePhotoDimensions"),
        )

        // 2. 展品详情页已接入 MuseumFrameAspectContract 与光学铭牌画幅标签
        assertTrue(
            "MuseumExhibitDetailScreen 必须接入 MuseumFrameAspectContract.computeFittedFrameGeometry",
            detailSrc.contains("MuseumFrameAspectContract.computeFittedFrameGeometry"),
        )
        assertTrue(
            "MuseumExhibitDetailScreen 必须在光学铭牌或无障碍描述中接入画幅标签契约",
            detailSrc.contains("MuseumFrameAspectContract.formatAspectBadgeLabel") &&
                detailSrc.contains("MuseumFrameAspectContract.formatAspectTalkBackLabel"),
        )

        // 3. MuseumArtworkFrame 与 PhotoStorage 零解码异步探测接线
        assertTrue(
            "MuseumArtworkFrame 必须支持 FittedFrameGeometry 并接入 MuseumFrameAspectContract",
            frameSrc.contains("fittedGeometry: FittedFrameGeometry?") &&
                frameSrc.contains("MuseumFrameAspectContract"),
        )
        assertTrue(
            "PhotoStorage 必须提供 inJustDecodeBounds + Dispatchers.IO 的 probePhotoDimensions 零解码探测",
            storageSrc.contains("suspend fun probePhotoDimensions(") &&
                storageSrc.contains("inJustDecodeBounds = true") &&
                storageSrc.contains("MAX_DIMENSION_CACHE_ENTRIES"),
        )

        // 4. 严禁引入任何 fadeIn / fadeOut / Crossfade
        val forbiddenTokens = listOf("fadeIn(", "fadeOut(", "Crossfade(")
        val auditedSources = listOf(
            "MuseumFrameAspectContract.kt" to contractSrc,
            "MuseumGalleryScreen.kt" to gallerySrc,
            "MuseumExhibitDetailScreen.kt" to detailSrc,
            "MuseumArtworkFrame.kt" to frameSrc,
        )
        for ((fileName, src) in auditedSources) {
            for (token in forbiddenTokens) {
                assertFalse(
                    "$fileName 严禁引入 $token 动效",
                    src.contains(token),
                )
            }
        }
    }
}
