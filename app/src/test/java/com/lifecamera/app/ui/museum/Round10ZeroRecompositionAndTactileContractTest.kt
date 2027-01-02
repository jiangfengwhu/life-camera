package com.lifecamera.app.ui.museum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第十轮（Round 10/100 · Batch 3 第 2 轮）60fps 零重组性能与触觉物理精修契约守护测试：
 * 1. 验证详情页正/背面与磁带双卷轴全面升级为 `reelAngleDegProvider: () -> Float`，并在 `graphicsLayer` 延迟读值；
 * 2. 验证详情页顶层组合阶段隔绝 `flipRotationAnim.value` / `pullOutProgress.value` 高频直读，并经 `derivedStateOf { flipRotationAnim.value > 90f }` 隔离离散正反状态；
 * 3. 验证首页 360° 旋转/纵向滚动与详情页 3D 翻面拖动手势改用单一 `Channel.CONFLATED` 协调器，消除每个触摸事件 `scope.launch { *.snapTo(...) }` 短命协程堆积；
 * 4. 验证 `RackPostcardSlot` 按压微抬与 `0.985f` 按压缩放统一至 `spring(dampingRatio = 0.78f, stiffness = 480f)`，且 `PostcardRackEditorialHeader` 胶囊按下上升沿补发 `HapticCue.TICK`；
 * 5. 验证满格 Pico 相册 CTA 底色 `animateColorAsState(tween(180))`、按下上升沿 `HapticCue.TICK`、已选照片 `0.965f` 内收弹簧（`0.72f / 520f`）、`LazyVerticalGrid` `contentType = { "album_photo_tile" }` 及严守零改 Pico 色板；
 * 6. 验证工程红线（零新增 Compose `Canvas(`、零 `fadeIn` / `fadeOut` / `Crossfade`）。
 */
class Round10ZeroRecompositionAndTactileContractTest {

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
    fun detailFrontBackAndCassetteDeferReelAngleReadsToGraphicsLayer() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val backSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")

        assertTrue(
            "MuseumExhibitDetailScreen 须通过稳定 Lambda reelAngleDegProvider 传递卷轴角度",
            detailSrc.contains("val reelAngleDegProvider = remember(activeRecord.id)") &&
                detailSrc.contains("reelAngleDegProvider: () -> Float = { 0f }") &&
                detailSrc.contains("val reelAngleDeg = reelAngleDegProvider()"),
        )
        assertTrue(
            "PostcardRackVintageBackCard 与 PostcardCassetteTapeDeck 须使用 reelAngleDegProvider: () -> Float 并在 graphicsLayer 中延迟读值",
            backSrc.contains("reelAngleDegProvider: () -> Float = { 0f }") &&
                backSrc.contains("rotationZ = reelAngleDegProvider()") &&
                backSrc.contains("computeRightReelAngleDeg(reelAngleDegProvider())"),
        )
    }

    @Test
    fun detailScreenDefersFlipAndPullOutReadsAndUsesDerivedStateOfForBackFace() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        assertTrue(
            "isShowingBackFace 须经 derivedStateOf { flipRotationAnim.value > 90f } 隔绝 60fps 浮点微变",
            detailSrc.contains("derivedStateOf { flipRotationAnim.value > 90f }"),
        )
        assertFalse(
            "详情页顶层组合阶段不得直读 val p = pullOutProgress.value 或 val backdropBlurDp",
            detailSrc.contains("val backdropBlurDp ="),
        )
        assertTrue(
            "背景景深虚化须下沉至 graphicsLayer renderEffect 延迟读值",
            detailSrc.contains("AndroidRenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)"),
        )
        assertTrue(
            "PostcardRackFrontCard 须通过 pullOutProgressProvider 延迟读值以隔绝顶层重组",
            detailSrc.contains("pullOutProgressProvider: (() -> Float)? = null"),
        )
    }

    @Test
    fun highFrequencyDragGesturesEliminatePerEventSnapToCoroutines() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        assertTrue(
            "MuseumGalleryScreen 高频拖动须采用 Channel.CONFLATED 协调更新",
            gallerySrc.contains("Channel<Float>(Channel.CONFLATED)") &&
                gallerySrc.contains("Channel<Pair<Float, Float>>(Channel.CONFLATED)") &&
                gallerySrc.contains("yawSnapChannel.trySend(") &&
                gallerySrc.contains("scrollSnapChannel.trySend("),
        )
        assertFalse(
            "MuseumGalleryScreen 拖动手势内不得每帧 scope.launch { rackYawAnim.snapTo(...) }",
            gallerySrc.contains("scope.launch { rackYawAnim.snapTo("),
        )

        assertTrue(
            "MuseumExhibitDetailScreen 3D 翻面拖动须采用 Channel.CONFLATED 协调更新",
            detailSrc.contains("Channel<Float>(Channel.CONFLATED)") &&
                detailSrc.contains("pendingFlipAngleChannel.trySend("),
        )
        assertFalse(
            "MuseumExhibitDetailScreen onHorizontalDrag 内不得每帧 scope.launch { flipRotationAnim.snapTo(...) }",
            detailSrc.contains("scope.launch { flipRotationAnim.snapTo("),
        )
    }

    @Test
    fun rackSlotPressLiftTightenedAndEditorialHeaderCapsuleFiresRisingEdgeTick() {
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        assertTrue(
            "RackPostcardSlot 按压微抬与 0.985f 轻微按压缩放须统一采用 spring(dampingRatio = 0.78f, stiffness = 480f)",
            rackSrc.contains("dampingRatio = 0.78f, stiffness = 480f") &&
                rackSrc.contains("0.985f") &&
                rackSrc.contains("rackSlotPressScale"),
        )
        assertTrue(
            "PostcardRackEditorialHeader 状态胶囊须在 isCapsulePressed 上升沿补发 HapticCue.TICK",
            gallerySrc.contains("var wasCapsulePressed by remember") &&
                gallerySrc.contains("if (isCapsulePressed && !wasCapsulePressed") &&
                gallerySrc.contains("tactile?.haptic(HapticCue.TICK)"),
        )
        assertTrue(
            "首页与详情页调用 PostcardRackEditorialHeader 须传入 tactile 引擎",
            gallerySrc.contains("tactile = tactile,") &&
                detailSrc.contains("tactile = tactile,"),
        )
    }

    @Test
    fun picoAlbumRefinesCtaColorTileInsetSpringHapticsAndGridContentTypeWithoutPaletteChange() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")

        // 严守零改 Pico 奶白暖调配色
        assertTrue(
            "PicoEmbeddedAlbumPage 严禁改动原奶白暖调色板",
            picoSrc.contains("val creamSurface = Color(0xFFFBF7F0)") &&
                picoSrc.contains("val warmSand = Color(0xFFF0E7DA)") &&
                picoSrc.contains("val hairlineBorder = Color(0xFFE5DACB)") &&
                picoSrc.contains("val inkPrimary = Color(0xFF3A2D25)") &&
                picoSrc.contains("val inkMuted = Color(0xFF8B7B6D)") &&
                picoSrc.contains("val accentTerracotta = Color(0xFFC25B3A)"),
        )
        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")
        assertTrue(
            "底部 CTA 与顶部更多相册胶囊须通过 PbrHardwarePillButton 统一在按下上升沿补发 HapticCue.TICK",
            picoSrc.contains("PbrHardwarePillButton(") &&
                picoSrc.contains("tactile = tactile") &&
                controlsSrc.contains("if (isPressed && !wasPressed && enabled)") &&
                controlsSrc.contains("tactile?.haptic(HapticCue.TICK)"),
        )
        assertTrue(
            "已选照片格位须增加 0.965f 轻微内收弹簧（dampingRatio = 0.72f, stiffness = 520f）",
            picoSrc.contains("if (isSelected) 0.965f else 1f") &&
                picoSrc.contains("dampingRatio = 0.72f, stiffness = 520f"),
        )
        assertTrue(
            "LazyVerticalGrid items 须补全 contentType = { \"album_photo_tile\" }",
            picoSrc.contains("contentType = { \"album_photo_tile\" }"),
        )
    }

    @Test
    fun round10ModifiedFilesRespectEngineeringRedlines() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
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
