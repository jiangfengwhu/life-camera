package com.lifecamera.app.ui.museum

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 第六轮物理动效、触觉闭环与零重组性能契约守护测试。
 */
class Round6PhysicsAndTactileContractTest {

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
    fun detail3dFlipDecouplesPointerInputFromRotationYIsolatesBackEditAndDeduplicatesHaptics() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        val pointerIdx = detailSrc.indexOf("detectHorizontalDragGestures")
        val rotYIdx = detailSrc.indexOf("rotationY = flipRotationY")
        assertTrue("详情页必须保留水平跟手翻面手势与 3D rotationY 渲染", pointerIdx > 0 && rotYIdx > 0)
        assertTrue(
            "3D 翻面 pointerInput 必须外移至未施加 rotationY 的父级包装 Box（源码顺序先于 rotationY = flipRotationY）",
            pointerIdx < rotYIdx,
        )

        assertTrue(
            "3D 翻面手势门控必须补全 !isBackEditing 防止背面编辑误触翻面",
            detailSrc.contains("if (!isJournalEditing && !isReturningToRack && !isBackEditing)"),
        )

        assertTrue(
            "3D 翻面必须追踪 dragCrossedMidline 并在越过 90° 后落位仅播 PAPER_FLIP 去重双震",
            detailSrc.contains("dragCrossedMidline") &&
                detailSrc.contains("tactile.play(MechanicalSound.PAPER_FLIP"),
        )
    }

    @Test
    fun detailAndBackHighFrequencyControlsUseUnifiedPressSpringsAndVinylSpin() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "正面留声微胶囊必须接入 0.94f 按压弹簧、animateColorAsState 与复用 reelAngleDeg 的 MiniVinyl 旋转",
            detailSrc.contains("0.94f") &&
                detailSrc.contains("dampingRatio = 0.68f, stiffness = 580f") &&
                detailSrc.contains("animateColorAsState(") &&
                (detailSrc.contains("rotationZ = reelAngleDeg") ||
                    detailSrc.contains("rotationZ = computeFrontMiniVinylRotationDeg(reelAngleDeg)")),
        )
        assertTrue(
            "详情页顶栏分享与更多圆钮必须接入 0.92f 按压弹簧与按下 HapticCue.TICK",
            detailSrc.contains("detailSharePressScale") &&
                detailSrc.contains("detailMorePressScale") &&
                detailSrc.contains("dampingRatio = 0.70f, stiffness = 560f") &&
                detailSrc.contains("if (isSharePressed) tactile.haptic(HapticCue.TICK)") &&
                detailSrc.contains("if (isMorePressed) tactile.haptic(HapticCue.TICK)"),
        )

        val backSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardBackAndCassetteDeck.kt")
        assertTrue(
            "背面编辑/完成胶囊必须接入 0.92f 按压弹簧与按下 HapticCue.TICK",
            backSrc.contains("back_edit_pill_press_scale") &&
                backSrc.contains("dampingRatio = 0.70f, stiffness = 560f") &&
                backSrc.contains("if (isEditPillPressed) tactile?.haptic(HapticCue.TICK)"),
        )
        assertTrue(
            "背面只读故事区轻点进入编辑态须补发 HapticCue.TICK",
            backSrc.contains("tactile?.haptic(HapticCue.TICK)"),
        )
    }

    @Test
    fun galleryHomeTouchDownStopsBothHorizontalAndVerticalInertia() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        val downIdx = gallerySrc.indexOf("awaitFirstDown(")
        assertTrue("首页必须使用 awaitFirstDown 截停惯性", downIdx > 0)
        val snippet = gallerySrc.substring(downIdx, (downIdx + 360).coerceAtMost(gallerySrc.length))
        assertTrue(
            "awaitFirstDown 瞬间必须双轴同步截停 rackYawAnim.stop() 与 rackScrollAnim.stop()",
            snippet.contains("rackYawAnim.stop()") && snippet.contains("rackScrollAnim.stop()"),
        )
    }

    @Test
    fun dualFormCameraTopSwitcherDefersPicoPageAnimReadsFromComposition() {
        val hostSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt")
        assertFalse(
            "顶部切换条不得在组合阶段直接读取 val activePage = picoPageAnim.value",
            hostSrc.contains("val activePage = picoPageAnim.value"),
        )
        assertTrue(
            "顶部滑块位移必须下沉至 graphicsLayer 读取 picoPageAnim.value",
            hostSrc.contains("translationX = picoPageAnim.value.coerceIn(0f, 1f)"),
        )
        assertTrue(
            "选中态文本高亮必须经 derivedStateOf { picoPageAnim.value < 0.5f } 隔绝 60fps 浮点微变",
            hostSrc.contains("derivedStateOf { picoPageAnim.value < 0.5f }"),
        )
    }
}
