package com.lifecamera.app.ui.museum

import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.ui.album.ContactSheetDrawerPhysics
import com.lifecamera.app.ui.museum.HomeAlbumGridContract.PHOTOS_PER_PAGE
import com.lifecamera.app.ui.museum.HomeAlbumGridContract.PHOTOS_PER_SPREAD
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3D 精装画册跨页（Popsa 实机态）与暗房端正居中写信详情页（Fomz 实机态）核心契约单测。
 */
class PhotobookAndLetterDetailContractTest {

    private fun sampleRecord(
        id: String,
        matTheme: String = "",
        timestampMillis: Long = 1_735_689_600_000L,
    ): MemoryRecord {
        return MemoryRecord(
            id = id,
            photoPath = "/tmp/sample_$id.jpg",
            note = "午后阳光洒在画册纸页上",
            location = "上海 · 法租界",
            timestampMillis = timestampMillis,
            matTheme = matTheme,
        )
    }

    @Test
    fun photobookSpreadUses2x2PerPageAnd8PerSpreadWithoutEmptyPlusHoles() {
        assertEquals(2, HomeAlbumGridContract.COLUMNS_PER_PAGE)
        assertEquals(2, HomeAlbumGridContract.ROWS_PER_PAGE)
        assertEquals(4, PHOTOS_PER_PAGE)
        assertEquals(8, PHOTOS_PER_SPREAD)

        assertEquals(1, HomeAlbumGridContract.computeSpreadCount(0))
        assertEquals(1, HomeAlbumGridContract.computeSpreadCount(1))
        assertEquals(1, HomeAlbumGridContract.computeSpreadCount(8))
        assertEquals(2, HomeAlbumGridContract.computeSpreadCount(9))
        assertEquals(3, HomeAlbumGridContract.computeSpreadCount(17))

        assertEquals(0, HomeAlbumGridContract.computeSpreadIndexForPhoto(0, 20))
        assertEquals(0, HomeAlbumGridContract.computeSpreadIndexForPhoto(7, 20))
        assertEquals(1, HomeAlbumGridContract.computeSpreadIndexForPhoto(8, 20))
        assertEquals(2, HomeAlbumGridContract.computeSpreadIndexForPhoto(16, 20))

        val records = (1..10).map { sampleRecord("rec_$it") }
        assertEquals(0, HomeAlbumGridContract.findSpreadIndexForRecordId(records, "rec_1"))
        assertEquals(0, HomeAlbumGridContract.findSpreadIndexForRecordId(records, "rec_8"))
        assertEquals(1, HomeAlbumGridContract.findSpreadIndexForRecordId(records, "rec_9"))
        assertEquals(0, HomeAlbumGridContract.findSpreadIndexForRecordId(records, "rec_999"))

        val leftSlots = HomeAlbumGridContract.buildHalfPageSlots(records, spreadIndex = 1, isRightPage = false)
        assertEquals(4, leftSlots.size)
        assertNotNull(leftSlots[0])
        assertNotNull(leftSlots[1])
        assertNull(leftSlots[2])
        assertNull(leftSlots[3])

        val rightSlots = HomeAlbumGridContract.buildHalfPageSlots(records, spreadIndex = 1, isRightPage = true)
        assertEquals(4, rightSlots.size)
        assertTrue(rightSlots.all { it == null })
    }

    @Test
    fun photobookPageTurnTransformRespects3dSpinePhysicsAndCoverCycle() {
        val neutral = HomeAlbumGridContract.computeSpreadPageTurnTransform(0f)
        assertEquals(0f, neutral.leafRotationYDeg, 1e-4f)
        assertEquals(1f, neutral.spreadScale, 1e-4f)
        assertFalse(neutral.isShowingBackFace)

        val halfTurnForward = HomeAlbumGridContract.computeSpreadPageTurnTransform(0.5f)
        assertTrue(halfTurnForward.leafRotationYDeg < 0f)
        assertTrue(halfTurnForward.castShadowAlpha > 0f)
        assertTrue(halfTurnForward.spreadScale < 1f)

        val deepTurn = HomeAlbumGridContract.computeSpreadPageTurnTransform(0.75f)
        assertTrue(deepTurn.isShowingBackFace)

        assertEquals(4, PhotobookCoverTheme.entries.size)
        assertEquals(PhotobookCoverTheme.PINE_CLOTH, PhotobookCoverTheme.PEARL_LINEN.next())
        assertEquals(PhotobookCoverTheme.DARKROOM_OBSIDIAN, PhotobookCoverTheme.PINE_CLOTH.next())
        assertEquals(PhotobookCoverTheme.DUSTY_ROSE, PhotobookCoverTheme.DARKROOM_OBSIDIAN.next())
        assertEquals(PhotobookCoverTheme.PEARL_LINEN, PhotobookCoverTheme.DUSTY_ROSE.next())
    }

    @Test
    fun batchImportStaggeredWaterfallAndDrawerScrimFollowWave1Contracts() {
        assertEquals(65L, HomeAlbumGridContract.BATCH_DEVELOP_STAGGER_MS)
        assertEquals(0f, HomeAlbumGridContract.computeStaggeredDevelopProgress(elapsedMs = 0L, itemIndex = 0, durationMs = 1000L), 1e-4f)
        assertEquals(1f, HomeAlbumGridContract.computeStaggeredDevelopProgress(elapsedMs = 1000L, itemIndex = 0, durationMs = 1000L), 1e-4f)
        val midSlot0 = HomeAlbumGridContract.computeStaggeredDevelopProgress(elapsedMs = 400L, itemIndex = 0, durationMs = 1000L)
        val midSlot3 = HomeAlbumGridContract.computeStaggeredDevelopProgress(elapsedMs = 400L, itemIndex = 3, durationMs = 1000L)
        assertTrue(
            "Batch staggered develop should progress earlier slots ahead of later slots: slot0=$midSlot0, slot3=$midSlot3",
            midSlot0 > midSlot3,
        )
        assertEquals(
            0.28f,
            ContactSheetDrawerPhysics.computeScrimAlpha(ContactSheetDrawerPhysics.FULL_SHEET_FRACTION),
            1e-4f,
        )
    }

    @Test
    fun fomzCardStyleAndLetterImprintContractsAreComplete() {
        assertEquals(5, FomzCardStyle.entries.size)
        assertEquals(FomzCardStyle.FILM_STRIP, FomzCardStyle.resolveForRecord(sampleRecord("1", "FOMZ_FILM_STRIP")))
        assertEquals(FomzCardStyle.POLAROID, FomzCardStyle.resolveForRecord(sampleRecord("2", MemoryRecord.MAT_THEME_CREAM_OAK)))
        assertEquals(FomzCardStyle.BLUSH_DREAM, FomzCardStyle.resolveForRecord(sampleRecord("3", "FOMZ_BLUSH_DREAM")))
        assertEquals(FomzCardStyle.POSTCARD, FomzCardStyle.resolveForRecord(sampleRecord("4", "FOMZ_POSTCARD")))
        assertEquals(FomzCardStyle.MAGAZINE_STORY, FomzCardStyle.resolveForRecord(sampleRecord("5", "FOMZ_MAGAZINE_STORY")))
        assertEquals(FomzCardStyle.POLAROID, FomzCardStyle.resolveForRecord(sampleRecord("6", "UNKNOWN_KEY")))

        val record = sampleRecord("42")
        val dateText = FomzLetterDetailContract.formatLetterDate(record.timestampMillis)
        assertTrue(
            "Letter date must match DATE: yyyy/MM/dd format, got $dateText",
            dateText.matches(Regex("DATE: \\d{4}/\\d{2}/\\d{2}")),
        )
        assertEquals("FILM: XIANGSU 400", FomzLetterDetailContract.formatLetterFilm(FomzCardStyle.FILM_STRIP))
        assertEquals("FILM: STORY", FomzLetterDetailContract.formatLetterFilm(FomzCardStyle.MAGAZINE_STORY))
        assertEquals(
            "真实 Fomz 背面写信卡必须完全端正居中（rotationZ = 0f），严禁营销海报斜放",
            0f,
            FomzLetterDetailContract.CARD_TILT_DEG,
            1e-5f,
        )
    }

    @Test
    fun photobookAndDetailScreensMeetArchitecturalRedlines() {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        val appRoot = if (File(cwd, "src/main/java").isDirectory) cwd else File(cwd, "app")

        val gridSrc = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum/HomePhysicalAlbumGrid.kt").readText()
        assertFalse("3D 精装画册必须彻底废除金属活页环资产", gridSrc.contains("pbr_album_chrome_rings"))
        assertFalse("3D 精装画册必须彻底废除空槽 + 占位符", gridSrc.contains("empty_slot_plus"))
        assertTrue("3D 精装画册必须接入原位像素瀑布显影着色器", gridSrc.contains("PhotoDissolveRebuildShader"))

        val gallerySrc = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertTrue("首页画廊必须使用暖阳地中海灰泥墙背景", gallerySrc.contains("PbrRackSunlitWallBackground"))
        assertTrue("首页画廊必须直接展示 3D 四面旋转明信片架组件", gallerySrc.contains("PostcardRack3D("))
        assertTrue("首页画廊必须接入三区零冲突手势路由契约", gallerySrc.contains("PostcardRackGestureContract"))

        val detailSrc = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue("详情页必须复用暖阳灰泥墙与共享 3D 明信片架背景", detailSrc.contains("PbrRackSunlitWallBackground") && detailSrc.contains("PostcardRack3D("))
        assertTrue("详情页必须接入复古邮票明信片背面卡片", detailSrc.contains("PostcardRackVintageBackCard("))
        assertTrue("详情页底部必须展示标志性「放回架上」胶囊", detailSrc.contains("放回架上"))
        assertTrue("详情页必须保持深色状态栏图标与暖光顶雾协调", detailSrc.contains("isAppearanceLightStatusBars = true"))

        val backCardSrc = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt").readText()
        assertTrue("背面明信片必须铺设复古再生微点纹米褐卡纸 PBR 纹理", backCardSrc.contains("pbr_postcard_kraft_back"))
        assertTrue("背面明信片必须叠印复古齿孔邮票与波浪邮戳 PBR 纹理", backCardSrc.contains("pbr_postcard_stamp_frame"))

        val drawerSrc = File(appRoot, "src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()
        assertTrue(
            "批量导入抽屉在收起期间必须锁定导入按钮防重复触发",
            drawerSrc.contains("isImportingClosing"),
        )
    }

    @Test
    fun round3TypographyAndVisualBreathingContractsArePreserved() {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        val appRoot = if (File(cwd, "src/main/java").isDirectory) cwd else File(cwd, "app")

        val backCardSrc = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt").readText()
        assertTrue("背面顶部区应保持紧凑释放故事区呼吸感（R36 极简留白升级至 min=80.dp）", backCardSrc.contains("heightIn(min = 80.dp)"))
        assertTrue("底部磁带条高度应在 R36 收敛至 46dp 极简精密细条", backCardSrc.contains("PbrAssetLayoutSpec.CASSETTE_STRIP_HEIGHT_DP.dp"))
        assertTrue("背面只读态空故事占位文案应为「留白给这一刻…」", backCardSrc.contains("留白给这一刻…"))
        assertFalse("背面只读态应移除旧版说明书引导口吻", backCardSrc.contains("轻点「编辑」记下这一刻…"))
        assertTrue("背面只读态空地点占位文案应为「未记地点」", backCardSrc.contains("未记地点"))
        assertTrue("背面编辑入口应在 R36 升级为无文字 PBR 物理微开关", backCardSrc.contains("PostcardPhysicalEditMicroSwitch("))

        val gallerySrc = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertTrue("首页编辑抬头眉标应统一为 PHOTO MEMORIES · XIANGSU", gallerySrc.contains("PHOTO MEMORIES · XIANGSU"))
        assertTrue("首页主标题应统一使用 LifeFonts.DisplaySerif 与 35.sp 行高", gallerySrc.contains("lineHeight = 35.sp") && gallerySrc.contains("fontFamily = LifeFonts.DisplaySerif"))
        assertTrue("首页状态胶囊应升级为 R37 PBR 金属铭牌（pbr_badge_brushed_plaque / height(31.dp)）", gallerySrc.contains("R.drawable.pbr_badge_brushed_plaque") && gallerySrc.contains(".height(31.dp)"))

        val detailSrc = File(appRoot, "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue("详情页应记录会话首次翻面状态 hasFlippedOnce 以回归蓝本 k09 留白", detailSrc.contains("hasFlippedOnce") && detailSrc.contains("!isShowingBackFace && !hasFlippedOnce"))
        assertTrue("详情页正面翻面提示应降噪至 11.sp / alpha 0.52f", detailSrc.contains("alpha = 0.52f") && detailSrc.contains("fontSize = 11.sp"))

        val picoAlbumSrc = File(appRoot, "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt").readText()
        assertTrue("Pico 嵌入式相册顶栏高度应为 44.dp 且标题使用 LifeFonts.DisplaySerif", picoAlbumSrc.contains(".height(44.dp)") && picoAlbumSrc.contains("fontFamily = LifeFonts.DisplaySerif"))
        assertTrue("Pico 嵌入式相册「已在架上」磨砂暖炭微胶囊字号应收敛至 9.sp", picoAlbumSrc.contains("fontSize = 9.sp"))
        assertTrue("Pico 嵌入式相册空态与底部按钮应补全行高与字距", picoAlbumSrc.contains("lineHeight = 18.sp") && picoAlbumSrc.contains("letterSpacing = 0.8.sp"))
    }
}
