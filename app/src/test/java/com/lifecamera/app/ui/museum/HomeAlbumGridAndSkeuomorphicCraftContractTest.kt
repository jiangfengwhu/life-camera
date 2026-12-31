package com.lifecamera.app.ui.museum

import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.shaders.MuseumFramePbrShader
import com.lifecamera.app.shaders.PhysicalAlbumPageShader
import com.lifecamera.app.shaders.PostcardCottonPaperShader
import com.lifecamera.app.shaders.Tp7VoiceDeckShader
import com.lifecamera.app.ui.album.DarkroomCopyContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 首页 4×4（每页 16 张）实体插袋相册分页、翻页物理、新建 AGSL 着色器与实体拟物重做红线契约单元测试。
 */
class HomeAlbumGridAndSkeuomorphicCraftContractTest {

    private fun resolveProjectFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("..", relativePath),
        )
        return candidates.firstOrNull { it.exists() } ?: File(relativePath)
    }

    private fun sampleMemories(count: Int): List<MemoryRecord> = List(count) { idx ->
        MemoryRecord(
            id = "mem_$idx",
            photoPath = "/tmp/photo_$idx.jpg",
            timestampMillis = 1_735_000_000_000L + idx * 1000L,
            note = "",
            location = "",
            stampText = "2026.12.30 · 35MM",
        )
    }

    @Test
    fun albumGridPaginationMathIsExactFor16PhotosPerPage() {
        assertEquals(4, HomeAlbumGridContract.COLUMNS)
        assertEquals(4, HomeAlbumGridContract.ROWS)
        assertEquals(16, HomeAlbumGridContract.PHOTOS_PER_PAGE)

        assertEquals(0, HomeAlbumGridContract.computePageCount(-3))
        assertEquals(0, HomeAlbumGridContract.computePageCount(0))
        assertEquals(1, HomeAlbumGridContract.computePageCount(1))
        assertEquals(1, HomeAlbumGridContract.computePageCount(16))
        assertEquals(2, HomeAlbumGridContract.computePageCount(17))
        assertEquals(2, HomeAlbumGridContract.computePageCount(32))
        assertEquals(3, HomeAlbumGridContract.computePageCount(33))
    }

    @Test
    fun albumGridPageSlotsAlwaysContain16SlotsWithTrailingNullEmptyPockets() {
        val memories = sampleMemories(20)

        val page0 = HomeAlbumGridContract.buildPageSlots(memories, pageIndex = 0)
        assertEquals(16, page0.size)
        assertTrue(page0.all { it != null })
        assertEquals("mem_0", page0.first()?.id)
        assertEquals("mem_15", page0.last()?.id)

        val page1 = HomeAlbumGridContract.buildPageSlots(memories, pageIndex = 1)
        assertEquals(16, page1.size)
        for (i in 0 until 4) {
            assertNotNull("第 2 页前 4 槽应有照片", page1[i])
            assertEquals("mem_${16 + i}", page1[i]?.id)
        }
        for (i in 4 until 16) {
            assertNull("第 2 页尾部槽位 $i 应为 null 以渲染真实空 PP 插袋", page1[i])
        }
    }

    @Test
    fun viewModeToggleAndIndexMappingStayConsistent() {
        assertEquals(
            HomeGalleryViewMode.ALBUM_GRID_4X4,
            HomeAlbumGridContract.toggleViewMode(HomeGalleryViewMode.SINGLE_CARD),
        )
        assertEquals(
            HomeGalleryViewMode.SINGLE_CARD,
            HomeAlbumGridContract.toggleViewMode(HomeGalleryViewMode.ALBUM_GRID_4X4),
        )
        assertTrue(
            HomeAlbumGridContract.toggleButtonContentDescription(HomeGalleryViewMode.SINGLE_CARD)
                .contains("4×4"),
        )
        assertTrue(
            HomeAlbumGridContract.toggleButtonContentDescription(HomeGalleryViewMode.ALBUM_GRID_4X4)
                .contains("单卡"),
        )

        assertEquals(0, HomeAlbumGridContract.computePageIndexForPhoto(0, 35))
        assertEquals(0, HomeAlbumGridContract.computePageIndexForPhoto(15, 35))
        assertEquals(1, HomeAlbumGridContract.computePageIndexForPhoto(16, 35))
        assertEquals(2, HomeAlbumGridContract.computePageIndexForPhoto(34, 35))

        assertEquals(0, HomeAlbumGridContract.computeFirstPhotoIndexOfPage(0, 35))
        assertEquals(16, HomeAlbumGridContract.computeFirstPhotoIndexOfPage(1, 35))
        assertEquals(32, HomeAlbumGridContract.computeFirstPhotoIndexOfPage(2, 35))
    }

    @Test
    fun pageTurnTransformIsBoundedAndFinite() {
        val rest = HomeAlbumGridContract.computePageTurnTransform(0f)
        assertEquals(0f, rest.rotationYDeg, 0.0001f)
        assertEquals(1f, rest.scale, 0.0001f)

        val turned = HomeAlbumGridContract.computePageTurnTransform(0.6f)
        assertTrue(turned.rotationYDeg in -HomeAlbumGridContract.MAX_PAGE_ROTATION_Y_DEG..HomeAlbumGridContract.MAX_PAGE_ROTATION_Y_DEG)
        assertTrue(turned.scale in HomeAlbumGridContract.MIN_PAGE_SCALE..1f)
        assertTrue(turned.spineShadowAlpha in 0f..HomeAlbumGridContract.MAX_SPINE_SHADOW_ALPHA)

        val nanSafe = HomeAlbumGridContract.computePageTurnTransform(Float.NaN)
        assertTrue(nanSafe.rotationYDeg.isFinite())
        assertTrue(nanSafe.scale.isFinite())
    }

    @Test
    fun newAndUpdatedAgslShadersRespectZeroDerivativesAndPremulContracts() {
        val shaders = listOf(
            PhysicalAlbumPageShader.PAGE_SOURCE,
            PhysicalAlbumPageShader.POCKET_SHEEN_SOURCE,
            Tp7VoiceDeckShader.CHASSIS_SOURCE,
            Tp7VoiceDeckShader.TURNTABLE_SOURCE,
            MuseumFramePbrShader.SOURCE,
            PostcardCottonPaperShader.SOURCE,
        )
        for (src in shaders) {
            assertFalse("AGSL 严禁出现 dFdx", src.contains("dFdx"))
            assertFalse("AGSL 严禁出现 dFdy", src.contains("dFdy"))
            assertFalse("AGSL 严禁出现 fwidth", src.contains("fwidth"))
            assertTrue("AGSL 必须包含 0.018 TPDF 抖动", src.contains("0.018"))
            assertTrue("AGSL 必须严格 Premultiplied Alpha 输出", src.contains("premulRgb"))
        }
    }

    @Test
    fun skeuomorphicReworkRedlinesAreEnforcedInSource() {
        val frameSrc = resolveProjectFile("app/src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        assertFalse("首页相卡严禁保留和纸胶带色块", frameSrc.contains("washiAccentColor"))

        val gallerySrc = resolveProjectFile("app/src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertFalse("首页空态严禁保留黄油黄和纸胶带色块", gallerySrc.contains("0xBAFFE27A"))
        assertTrue("首页必须接入 4×4 实体插袋相册组件", gallerySrc.contains("HomePhysicalAlbumGrid("))
        assertTrue("首页必须接入右上角纯图标物理拨杆", gallerySrc.contains("HomeViewModeMachinedToggle("))

        val albumGridSrc = resolveProjectFile("app/src/main/java/com/lifecamera/app/ui/museum/HomePhysicalAlbumGrid.kt").readText()
        assertFalse("首页 4×4 实体相册视图必须 100% 零可见文字", albumGridSrc.contains("Text("))

        val drawerSrc = resolveProjectFile("app/src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()
        assertEquals("选片台", DarkroomCopyContract.DRAWER_TITLE)
        assertFalse("顶部选片台抽屉严禁保留旧版英文 CONTACT SHEET", drawerSrc.contains("CONTACT SHEET"))
        assertFalse("底部拉手严禁保留四颗马卡龙装饰圆点", drawerSrc.contains("SprocketMicroDot"))

        val postcardSrc = resolveProjectFile("app/src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt").readText()
        assertFalse("详情页背面严禁保留廉价蓝圈邮戳", postcardSrc.contains("PostmarkStampEmblem"))
        assertFalse("详情页背面严禁保留齿孔邮票框", postcardSrc.contains("PerforatedPostageStamp"))
        assertTrue("详情页背面必须接入 TP-7 阳极铝语音着色器", postcardSrc.contains("Tp7VoiceDeckShader"))
    }

    @Test
    fun siegeRound2_pixelPolishEnforcesDrawerStatusBarSafetyLocalizationAndCleanPolaroidCard() {
        val drawerSrc = resolveProjectFile("app/src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()
        assertTrue(
            "顶部下拉选片台标题栏必须显式应用 statusBarsPadding() 防止撞击状态栏",
            drawerSrc.contains(".statusBarsPadding()"),
        )
        assertTrue(
            "顶部下拉选片台必须使用动态高度 layout 锚定 y=0，严禁半展开时把标题栏顶出屏幕",
            drawerSrc.contains(".layout { measurable, constraints ->"),
        )

        val localAlbumSrc = resolveProjectFile("app/src/main/java/com/lifecamera/app/data/LocalAlbumRepository.kt").readText()
        assertFalse("选片台日期分组计数严禁残留英文 FRAMES", localAlbumSrc.contains("\"1 FRAME\""))
        assertTrue("选片台日期分组计数必须中文化为 张", localAlbumSrc.contains("\"\$safeCount 张\""))

        val postcardSrc = resolveProjectFile("app/src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt").readText()
        assertTrue("详情页背面语音模块必须展示品牌蚀刻「像诉 · VOICE」", postcardSrc.contains("\"像诉 · VOICE\""))
        assertFalse("详情页背面语音模块严禁残留硬编码英文 TP-7 VOICE", postcardSrc.contains("\"TP-7 VOICE\""))
        assertTrue("详情页背面语音状态必须中文化为「待机」", postcardSrc.contains("\"待机\""))
        assertTrue("详情页背面必须使用 BoxWithConstraints 按整卡高度均衡排版消除底部大空白", postcardSrc.contains("BoxWithConstraints"))

        val gallerySrc = resolveProjectFile("app/src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertFalse("首页单卡阴影正下方严禁悬浮孤立的 PhotoRarityMicroDot", gallerySrc.contains("PhotoRarityMicroDot("))

        val artworkFrameSrc = resolveProjectFile("app/src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        assertTrue("拍立得单卡必须加宽经典底部下巴留白", artworkFrameSrc.contains("POLAROID_EXTRA_CHIN_DP"))
        assertFalse("实体相卡外圈严禁叠加彩色稀有度描边导致左上角红棕脏边", artworkFrameSrc.contains("resolvedRarity?.innerLinerWidthDp"))
    }

    @Test
    fun siegeRound3_detailSoftShadowPrecisionFlipIconAndAlbumBinderRingsHold() {
        val detailSrc = resolveProjectFile("app/src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue(
            "详情页正面必须复用与首页同源的 MuseumFrameWallShadowShader 多层次摄影棚软影",
            detailSrc.contains("MuseumFrameWallShadowShader.createRuntimeShaderOrNull()"),
        )
        assertTrue(
            "详情页正面翻面键帽必须使用统一 1.75.dp 圆头描边高精度几何蚀刻翻面图标",
            detailSrc.contains("1.75.dp.toPx()") && detailSrc.contains("buildTangentArrowPath"),
        )

        val albumShaderSrc = PhysicalAlbumPageShader.PAGE_SOURCE
        assertTrue("实体相册着色器必须包含 3D 拉丝亮银活页金属环", albumShaderSrc.contains("ringEndX") && albumShaderSrc.contains("castRingShadow"))
        assertTrue("实体相册着色器必须包含右下角极克制物理翻页微翘光影", albumShaderSrc.contains("curlRidge") && albumShaderSrc.contains("curlHingeShade"))

        val albumGridSrc = resolveProjectFile("app/src/main/java/com/lifecamera/app/ui/museum/HomePhysicalAlbumGrid.kt").readText()
        assertFalse("首页 4×4 实体相册视图必须严格保持 100% 零可见文字", albumGridSrc.contains("Text("))
        assertTrue("实体相册页底影必须包含右下角微翘径向底影层次", albumGridSrc.contains("curlCenter"))
    }
}
