package com.lifecamera.app.ui.museum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第十四轮（Round 14/100 · Batch 4 第 2 轮）交互动效、触觉物理与 60fps 零重组冲刺契约守护测试：
 * 1. 验证录/放态 VU 电平微条升级为固定容量 14 个独立 MutableFloatState + `vuLevelProvider: (Int) -> Float`，
 *    并在每根微条的 `graphicsLayer { scaleY = ...; transformOrigin = TransformOrigin(0.5f, 1f) }` 延迟读值，消除每帧 List 分配与重组；
 * 2. 验证 `DualFormCameraHost.kt` 相机 ↔ 相册横滑统一为单一 `Channel<Float>(Channel.CONFLATED)` 消费协程与显式 `pageFlingJob` 取消；
 * 3. 验证 `ShareCardPreviewOverlay` 支持物理跟手下滑收起（`detectVerticalDragGestures` + `110.dp` / `900f` 阈值 + `spring(0.78f, 420f)` 回正）、
 *    `isDismissingSharePreview` 防重入、`spring(0.92f, 520f)` 退场弹簧，以及关闭/保存/分享三枚按钮 `isPressed` 上升沿 `HapticCue.TICK`；
 * 4. 验证 `MuseumGalleryScreen.kt` 首页书架双轴惯性持有 `yawFlingJob` / `scrollFlingJob`，在 `awaitFirstDown` 瞬间先显式 cancel 再排空通道；
 * 5. 验证工程红线（零新增 Compose `Canvas(`、零 `fadeIn`/`fadeOut`/`Crossfade`、严禁改动 Pico 暖白配色）。
 */
class Round14ZeroRecompositionAndTactileContractTest {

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
    fun vuBarsUseFixedMutableFloatStatesAndDeferScaleYToGraphicsLayer() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val backSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")

        assertTrue(
            "MuseumExhibitDetailScreen 须采用固定容量 14 个独立 MutableFloatState 与稳定 vuLevelProvider",
            detailSrc.contains("Array(14) { mutableFloatStateOf(0.14f) }") &&
                detailSrc.contains("val vuLevelProvider: (Int) -> Float = remember(activeRecord.id)") &&
                detailSrc.contains("vuLevelProvider = vuLevelProvider"),
        )
        assertFalse(
            "MuseumExhibitDetailScreen 帧循环内不得再每帧重建 List（vuBars.drop(1)）",
            detailSrc.contains("vuBars.drop(1)"),
        )
        assertTrue(
            "PostcardRackVintageBackCard 与 PostcardCassetteTapeDeck 须接收 vuLevelProvider 并下沉至 graphicsLayer { scaleY; transformOrigin }",
            backSrc.contains("vuLevelProvider: (Int) -> Float = { 0.14f }") &&
                backSrc.contains("vuLevelProvider(sampleIndex)") &&
                backSrc.contains("transformOrigin = TransformOrigin(0.5f, 1f)"),
        )
        assertFalse(
            "PostcardCassetteTapeDeck 不得再使用 fillMaxHeight(animatedHeightFrac) 触发每帧重排重组",
            backSrc.contains("fillMaxHeight(animatedHeightFrac)"),
        )
    }

    @Test
    fun dualFormCameraHostUsesConflatedChannelAndExplicitPageFlingJobCancellation() {
        val hostSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt")

        assertTrue(
            "DualFormCameraHost 横滑手势须建立单一 Channel<Float>(Channel.CONFLATED) 消费协程并排空通道",
            hostSrc.contains("val pageSnapChannel = Channel<Float>(Channel.CONFLATED)") &&
                hostSrc.contains("pageSnapChannel.trySend(nextPage)") &&
                hostSrc.contains("pageSnapChannel.tryReceive()"),
        )
        assertTrue(
            "DualFormCameraHost 须维护 pageFlingJob 并在按下及拖拽接管瞬间显式 cancel",
            hostSrc.contains("var pageFlingJob by remember { mutableStateOf<Job?>(null) }") &&
                hostSrc.contains("pageFlingJob?.cancel()") &&
                hostSrc.contains("pageFlingJob = scope.launch"),
        )
        assertFalse(
            "DualFormCameraHost 横滑手势内不得再每帧 scope.launch { picoPageAnim.snapTo(nextPage) }",
            hostSrc.contains("scope.launch { picoPageAnim.snapTo(nextPage) }"),
        )
    }

    @Test
    fun shareCardPreviewOverlaySupportsPullDownDismissReentrancyGuardSpringExitAndRisingEdgeHaptics() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        assertTrue(
            "ShareCardPreviewOverlay 须支持 detectVerticalDragGestures 跟手下滑、900f 缩放阻尼、110.dp/900f 阈值与 0.78f/420f 回正弹簧",
            detailSrc.contains("detectVerticalDragGestures(") &&
                detailSrc.contains("110.dp.toPx()") &&
                detailSrc.contains("dragY / 900f") &&
                detailSrc.contains("vy > 900f") &&
                detailSrc.contains("dampingRatio = 0.78f, stiffness = 420f"),
        )
        assertTrue(
            "dismissShareCardPreview 须具备 isDismissingSharePreview 防重入与 spring(0.92f, 520f) 退场弹簧",
            detailSrc.contains("var isDismissingSharePreview by remember(activeRecord.id)") &&
                detailSrc.contains("if (!isSharePreviewOpen || isDismissingSharePreview) return") &&
                detailSrc.contains("dampingRatio = 0.92f, stiffness = 520f"),
        )
        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")
        assertTrue(
            "关闭圆钮与保存/分享双胶囊须通过 PBR 硬件按钮在 isPressed 上升沿统一补发 HapticCue.TICK",
            detailSrc.contains("PbrHardwareRoundButton(") &&
                detailSrc.contains("PbrHardwarePillButton(") &&
                detailSrc.contains("sharePreviewClosePress") &&
                detailSrc.contains("sharePreviewSavePress") &&
                detailSrc.contains("sharePreviewFriendPress") &&
                controlsSrc.contains("if (isPressed && !wasPressed && enabled)") &&
                controlsSrc.contains("tactile?.haptic(HapticCue.TICK)"),
        )
    }

    @Test
    fun galleryHomeTracksDualAxisFlingJobsAndCancelsBeforeChannelDrainOnTouchDown() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")

        assertTrue(
            "MuseumGalleryScreen 须显式持有 yawFlingJob 与 scrollFlingJob",
            gallerySrc.contains("var yawFlingJob: Job? = null") &&
                gallerySrc.contains("var scrollFlingJob: Job? = null") &&
                gallerySrc.contains("yawFlingJob = scope.launch") &&
                gallerySrc.contains("scrollFlingJob = scope.launch"),
        )

        val downIdx = gallerySrc.indexOf("awaitFirstDown(")
        assertTrue("首页须使用 awaitFirstDown", downIdx > 0)
        val snippet = gallerySrc.substring(downIdx, (downIdx + 420).coerceAtMost(gallerySrc.length))
        val yawCancelIdx = snippet.indexOf("yawFlingJob?.cancel()")
        val scrollCancelIdx = snippet.indexOf("scrollFlingJob?.cancel()")
        val yawDrainIdx = snippet.indexOf("yawSnapChannel.tryReceive()")
        val scrollDrainIdx = snippet.indexOf("scrollSnapChannel.tryReceive()")
        assertTrue(
            "awaitFirstDown 瞬间须先取消 yawFlingJob/scrollFlingJob 再排空通道",
            yawCancelIdx in 1 until yawDrainIdx &&
                scrollCancelIdx in 1 until scrollDrainIdx,
        )
    }

    @Test
    fun round14ModifiedFilesRespectEngineeringRedlines() {
        val noCanvasTargets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
        )
        noCanvasTargets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas(", src.contains("Canvas("))
            assertFalse("$relPath 严禁使用 fadeIn(", src.contains("fadeIn("))
            assertFalse("$relPath 严禁使用 fadeOut(", src.contains("fadeOut("))
            assertFalse("$relPath 严禁使用 Crossfade(", src.contains("Crossfade("))
        }

        val hostSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt")
        assertFalse("DualFormCameraHost 严禁使用 fadeIn(", hostSrc.contains("fadeIn("))
        assertFalse("DualFormCameraHost 严禁使用 fadeOut(", hostSrc.contains("fadeOut("))
        assertFalse("DualFormCameraHost 严禁使用 Crossfade(", hostSrc.contains("Crossfade("))
    }
}
