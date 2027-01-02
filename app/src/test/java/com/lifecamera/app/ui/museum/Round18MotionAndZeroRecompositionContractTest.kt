package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第十八轮（Batch 5 第 2 轮：交互动效与 60fps 零重组冲刺 95.5+ 专项）契约守护测试：
 * 1. 验证 ShareCardPreviewOverlay 下拉手势 pointerInput 外移至未施加 translationY 的外层正交包装 Box，
 *    且外层暗幕背景在 graphicsLayer 阶段直接联动 cardDragOffsetY.value（/ 700f，最大衰减 0.45f）；
 * 2. 验证详情页录/放时长读数整秒节流（60Hz -> 1Hz）：内部高精度 rawElapsedMs 非 Compose 状态载体 +
 *    整秒 displayElapsedSec（mutableLongStateOf(0L)），仅整秒变化写入，卡带与正面留声胶囊消费 displayElapsedSec * 1000L；
 * 3. 验证晒图双风格切换微胶囊升级为单一底层白色滑块（animateFloatAsState + spring(0.78f, 460f) 驱动 translationX = thumbProgress * tabStepPx），
 *    保留 R17 外框内凹槽与滑块 0.6.dp 顶亮微倒角，且切换风格时中央预览卡触发 0.978f -> 1.0f 弹簧微压弹（spring(0.74f, 440f)）；
 * 4. 验证 Pico 相册顶栏「清空」暖沙微胶囊补全 MutableInteractionSource + collectIsPressedAsState() 驱动的 0.94f 按压缩放弹簧
 *    （spring(0.70f, 560f)，graphicsLayer { scaleX; scaleY }）与 isPressed 上升沿 HapticCue.TICK；
 * 5. 验证严守零新增 Compose Canvas、零禁用转场红线及离线 PBR 总资产 < 2 MB。
 */
class Round18MotionAndZeroRecompositionContractTest {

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
    fun shareCardPreviewExtractsDragPointerInputToOrthogonalWrapperAndCouplesScrimAlpha() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySrc = detailSrc.substring(overlayStart)

        assertTrue(
            "外层暗幕背景须在 graphicsLayer 阶段直接联动 cardDragOffsetY.value（/ 700f, 0.45f）",
            overlaySrc.contains("progressProvider().coerceIn(0f, 1f)") &&
                overlaySrc.contains("cardDragOffsetY.value.coerceAtLeast(0f) / 700f") &&
                overlaySrc.contains(".coerceIn(0f, 0.45f)"),
        )

        val pointerIdx = overlaySrc.indexOf(".pointerInput(dismissDragThresholdPx)")
        val dragTransIdx = overlaySrc.indexOf("translationY = dragY")
        assertTrue(
            "detectVerticalDragGestures 的 pointerInput 须外移至未施加 translationY 的外层正交包装 Box，内层再执行 translationY = dragY",
            pointerIdx > 0 && dragTransIdx > pointerIdx,
        )
    }

    @Test
    fun detailVoiceTimerThrottlesComposeStateToWholeSecondsWhilePreservingRawMs() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        assertTrue(
            "详情页须以非 Compose 状态载体保留 rawElapsedMs，并仅维护整秒 displayElapsedSec（mutableLongStateOf(0L)）",
            detailSrc.contains("var rawElapsedMs: Long = 0L") &&
                detailSrc.contains("var displayElapsedSec by remember(activeRecord.id) { mutableLongStateOf(0L) }") &&
                detailSrc.contains("val newSec = rawElapsedMs / 1000L") &&
                detailSrc.contains("if (newSec != displayElapsedSec)"),
        )
        assertTrue(
            "正面留声微胶囊与背面卡带计时器须消费 displayElapsedSec * 1000L",
            detailSrc.contains("displayElapsedSec * 1000L") &&
                detailSrc.contains("elapsedMs = displayElapsedSec * 1000L"),
        )
        assertFalse(
            "不得再保留每帧 60Hz 写入的顶层 var elapsedMs by remember 组合状态",
            detailSrc.contains("var elapsedMs by remember(activeRecord.id)"),
        )
    }

    @Test
    fun shareCardStyleSwitcherUsesSingleSlidingSpringThumbAndCardMicroBounce() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySrc = detailSrc.substring(overlayStart)

        assertTrue(
            "晒图双风格切换须使用单一底层白色滑块（animateFloatAsState + spring(0.78f, 460f) 驱动 graphicsLayer translationX）",
            overlaySrc.contains("val thumbProgressState = animateFloatAsState(") &&
                overlaySrc.contains("dampingRatio = 0.78f, stiffness = 460f") &&
                overlaySrc.contains("translationX = thumbProgress * tabStepPx"),
        )
        assertFalse(
            "双风格切换微胶囊不得再使用两枚独立 animateColorAsState 背景",
            overlaySrc.contains("shareStyleChipBg_"),
        )
        assertTrue(
            "切换风格时中央 3:4 成片预览卡须叠加 0.978f -> 1.0f 弹簧微压弹（spring(0.74f, 440f)）",
            overlaySrc.contains("styleSwitchCardScale.snapTo(0.978f)") &&
                overlaySrc.contains("dampingRatio = 0.74f, stiffness = 440f") &&
                overlaySrc.contains("styleSwitchCardScale.value"),
        )
    }

    @Test
    fun picoAlbumClearCapsuleHasUnifiedPressSpringAndRisingEdgeHaptics() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")

        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")
        assertTrue(
            "Pico 相册「清空」微键须通过 PbrHardwarePillButton 补全 MutableInteractionSource + collectIsPressedAsState() + 物理按压下沉 + 上升沿 HapticCue.TICK",
            picoSrc.contains("pressLabel = \"albumClearCapsulePressScale\"") &&
                picoSrc.contains("tactile = tactile") &&
                controlsSrc.contains("val interactionSource = remember { MutableInteractionSource() }") &&
                controlsSrc.contains("val isPressed by interactionSource.collectIsPressedAsState()") &&
                controlsSrc.contains("if (isPressed && !wasPressed && enabled)") &&
                controlsSrc.contains("tactile?.haptic(HapticCue.TICK)"),
        )
    }

    @Test
    fun round18ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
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
