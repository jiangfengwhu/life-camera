package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.camera.PicoAlbumPaginationContract
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Round 4/100 留声可见性、一键分享与暖棉纸菜单、冷启动触控与 60fps 零重组性能契约守护测试。
 */
class Round4GrowthAndPerformanceContractTest {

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
    fun voicedMemoryRackBadgeAndFrontMicroCapsuleContractsArePreserved() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        assertTrue(
            "3D 架体正面明信片须基于 voiceMemoPath 渲染极克制黑胶角标",
            rackSrc.contains("voiceMemoPath") && rackSrc.contains("MuseumVectorIcons.MiniVinyl"),
        )
        assertTrue(
            "3D 架体留声角标须采用 11.5.dp 轻量化圆形微章且零 Canvas",
            rackSrc.contains("11.5.dp") && rackSrc.contains("CircleShape"),
        )

        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "详情页正面须升级为可点击暖纸质声波微胶囊并支持播控回调",
            detailSrc.contains("onTapVoiceCapsule") &&
                detailSrc.contains("formatFrontVoiceCapsuleDuration") &&
                detailSrc.contains("播放明信片留声"),
        )
    }

    @Test
    fun warmCottonPaperShareMenuAndOneTapShareContractsArePreserved() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "详情页顶栏须在更多按钮左侧提供 34.dp 一键分享圆钮",
            detailSrc.contains("MuseumVectorIcons.Share") &&
                detailSrc.contains("sharePostcardNow()") &&
                detailSrc.contains("contentDescription = \"分享明信片\""),
        )
        assertTrue(
            "更多菜单须重绘为暖棉纸底色 #F6EFE4 与 #D9CCBC 描边",
            detailSrc.contains("0xFFF6EFE4") &&
                detailSrc.contains("0xFFD9CCBC") &&
                detailSrc.contains("0xFF2B221A") &&
                detailSrc.contains("0xFFA63D2E"),
        )
        assertFalse(
            "更多菜单不得残留生硬深黑 #25211D 底色",
            detailSrc.contains("0xFF25211D"),
        )
    }

    @Test
    fun coldStartEmptyStateAndBottomCameraHitZoneContractsArePreserved() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        assertTrue(
            "底部红把手须包裹在 56.dp × 32.dp 透明热区并可直接唤起相机",
            gallerySrc.contains("width = 56.dp, height = 32.dp") &&
                gallerySrc.contains("onTriggerPullDownCamera()"),
        )
        assertTrue(
            "空架引导胶囊须可点击直达相机拍摄",
            gallerySrc.contains("还没有明信片，轻点打开相机拍摄") &&
                gallerySrc.contains("clickable"),
        )
    }

    @Test
    fun tapToWriteAndZeroRecompositionRackRotationContractsArePreserved() {
        val backSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        assertTrue(
            "R36 升级：背面仅允许左下角独立物理编辑微开关触发编辑，只读态轻点文字不再误触编辑",
            !backSrc.contains("轻点书写明信片故事") && backSrc.contains("PostcardPhysicalEditMicroSwitch("),
        )

        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        assertTrue(
            "PostcardRack3D 须采用 Lambda Provider 推迟旋转与滚动状态读取至绘制/图层阶段",
            rackSrc.contains("rackYawDegreesProvider: () -> Float") &&
                rackSrc.contains("scrollOffsetPxProvider: () -> Float") &&
                rackSrc.contains("derivedStateOf"),
        )

        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        assertTrue(
            "MuseumGalleryScreen 须通过 Lambda Provider 传参并利用 derivedStateOf 收敛重组",
            gallerySrc.contains("rackYawDegreesProvider =") &&
                gallerySrc.contains("scrollOffsetPxProvider =") &&
                gallerySrc.contains("derivedStateOf"),
        )
    }

    @Test
    fun picoAlbumProgressivePaginationMathWorks() {
        assertFalse(
            "初始未接近底部时不触发翻页",
            PicoAlbumPaginationContract.shouldLoadNextPage(
                lastVisibleIndex = 60,
                totalItemsCount = 180,
                hasMorePages = true,
                isLoading = false,
                isLoadingMore = false,
            ),
        )
        assertTrue(
            "滚至底部预取阈值内时触发追加下一页",
            PicoAlbumPaginationContract.shouldLoadNextPage(
                lastVisibleIndex = 160,
                totalItemsCount = 180,
                hasMorePages = true,
                isLoading = false,
                isLoadingMore = false,
            ),
        )
        assertFalse(
            "已无更多页或正在加载时不得重复触发",
            PicoAlbumPaginationContract.shouldLoadNextPage(
                lastVisibleIndex = 179,
                totalItemsCount = 180,
                hasMorePages = false,
                isLoading = false,
                isLoadingMore = false,
            ),
        )
        assertFalse(
            "加载中不得重入",
            PicoAlbumPaginationContract.shouldLoadNextPage(
                lastVisibleIndex = 179,
                totalItemsCount = 180,
                hasMorePages = true,
                isLoading = false,
                isLoadingMore = true,
            ),
        )
    }

    @Test
    fun round4FilesRespectZeroCanvasAndZeroCrossfadeRedlines() {
        val modifiedFiles = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
        )
        modifiedFiles.forEach { path ->
            val src = readSource(path)
            assertFalse("$path 严禁引入 Compose Canvas(", src.contains("Canvas("))
            assertFalse("$path 严禁使用 fadeIn(", src.contains("fadeIn("))
            assertFalse("$path 严禁使用 fadeOut(", src.contains("fadeOut("))
            assertFalse("$path 严禁使用 Crossfade(", src.contains("Crossfade("))
        }
    }
}
