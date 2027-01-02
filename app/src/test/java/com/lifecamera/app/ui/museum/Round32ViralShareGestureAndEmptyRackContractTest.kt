package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.detail.ShareCardStyle
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第三十二轮（Batch 8 第 4 轮 / 收官轮：爆款增长与单手直觉体验冲刺 99.0+ 专项）契约与单元测试：
 * 1. 验证 `ShareCardPreviewOverlay` 外层暗幕空白区轻触触发 `HapticCue.TICK` 并复用受保护的 `onDismiss`
 *    单手极速收起，且 3:4 预览卡、双风格切换轨道与底部双 CTA 独立消费点击、不冲突不穿透；
 * 2. 验证纯 Kotlin 手势判定函数 `resolveSharePreviewHorizontalSwipeTargetStyle` 精准覆盖向左/向右轻滑双向瞬切、
 *    短距拦截、斜向非主导拦截及非有限值/非正阈值防御，并验证 3:4 预览卡外层正交容器同时承载纵向跟手下拉与横向轻滑切皮；
 * 3. 验证 `MuseumGalleryScreen` 0 照片冷启动空架底部行动卡片的高质感抛光：
 *    0.6.dp 顶亮底暗暖光微倒角、暖棕轻浮投影、温润主副文案、`PlatformTextStyle(includeFontPadding = false)`、
 *    `State<Float>` 延迟读取 `graphicsLayer` 缩放与 `TICK → CLICK` 两段式触觉；
 * 4. 守护工程红线：零新增 Compose 绘制画布、零禁用转场及离线 PBR 资产总体积 `< 2 MB`。
 */
class Round32ViralShareGestureAndEmptyRackContractTest {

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
    fun resolveSharePreviewHorizontalSwipeSwitchesBothDirectionsAndBlocksNoise() {
        val threshold = 100f

        // 向右主导轻滑：暖棉纸 -> 暗房黑胶，暗房黑胶 -> 暖棉纸
        assertEquals(
            ShareCardStyle.DARKROOM_VINYL,
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = 120f,
                totalDragY = 18f,
                thresholdPx = threshold,
                currentStyle = ShareCardStyle.WARM_COTTON,
            ),
        )
        assertEquals(
            ShareCardStyle.WARM_COTTON,
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = 120f,
                totalDragY = -15f,
                thresholdPx = threshold,
                currentStyle = ShareCardStyle.DARKROOM_VINYL,
            ),
        )

        // 向左主导轻滑：双向瞬切
        assertEquals(
            ShareCardStyle.DARKROOM_VINYL,
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = -115f,
                totalDragY = 20f,
                thresholdPx = threshold,
                currentStyle = ShareCardStyle.WARM_COTTON,
            ),
        )
        assertEquals(
            ShareCardStyle.WARM_COTTON,
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = -115f,
                totalDragY = -22f,
                thresholdPx = threshold,
                currentStyle = ShareCardStyle.DARKROOM_VINYL,
            ),
        )

        // 短距与边界值拦截（|dx| <= thresholdPx）
        assertNull(
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = 100f,
                totalDragY = 0f,
                thresholdPx = threshold,
                currentStyle = ShareCardStyle.WARM_COTTON,
            ),
        )
        assertNull(
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = -56f,
                totalDragY = 0f,
                thresholdPx = threshold,
                currentStyle = ShareCardStyle.DARKROOM_VINYL,
            ),
        )

        // 斜向非主导误触拦截（|dx| <= |dy| * 1.35f）
        assertNull(
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = 135f,
                totalDragY = 100f,
                thresholdPx = threshold,
                currentStyle = ShareCardStyle.WARM_COTTON,
            ),
        )
        assertNull(
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = -110f,
                totalDragY = 95f,
                thresholdPx = threshold,
                currentStyle = ShareCardStyle.DARKROOM_VINYL,
            ),
        )
        // 刚越过 1.35x 主导比时允许切换
        assertEquals(
            ShareCardStyle.DARKROOM_VINYL,
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = 136f,
                totalDragY = 100f,
                thresholdPx = threshold,
                currentStyle = ShareCardStyle.WARM_COTTON,
            ),
        )

        // 非有限输入与非正参数防御
        assertNull(
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = Float.NaN,
                totalDragY = 0f,
                thresholdPx = threshold,
                currentStyle = ShareCardStyle.WARM_COTTON,
            ),
        )
        assertNull(
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = Float.POSITIVE_INFINITY,
                totalDragY = 0f,
                thresholdPx = threshold,
                currentStyle = ShareCardStyle.WARM_COTTON,
            ),
        )
        assertNull(
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = 160f,
                totalDragY = 0f,
                thresholdPx = 0f,
                currentStyle = ShareCardStyle.WARM_COTTON,
            ),
        )
        assertNull(
            resolveSharePreviewHorizontalSwipeTargetStyle(
                totalDragX = 160f,
                totalDragY = 0f,
                thresholdPx = -10f,
                currentStyle = ShareCardStyle.WARM_COTTON,
            ),
        )
    }

    @Test
    fun shareCardPreviewScrimTapDismissesWithTickAndCardSupportsOrthogonalHorizontalSwipe() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySrc = detailSrc.substring(overlayStart)

        // 1. 暗幕空白区轻触触发 HapticCue.TICK 并调用受保护的 onDismiss
        val scrimDescIdx = overlaySrc.indexOf("contentDescription = \"轻触暗幕空白区收起晒图预览\"")
        assertTrue("外层暗幕须声明空白区收起语义描述", scrimDescIdx > 0)
        val scrimBlock = overlaySrc.substring(scrimDescIdx, (scrimDescIdx + 360).coerceAtMost(overlaySrc.length))
        assertTrue(
            "外层暗幕空白区点击须触发 HapticCue.TICK 并复用 onDismiss 收起",
            scrimBlock.contains("tactile.haptic(HapticCue.TICK)") &&
                scrimBlock.contains("onDismiss()"),
        )

        // 2. 外层正交包装容器同时承载纵向跟手下拉与横向轻滑切皮（均位于内层 translationY 之前）
        val verticalPointerIdx = overlaySrc.indexOf(".pointerInput(dismissDragThresholdPx)")
        val horizontalPointerIdx = overlaySrc.indexOf(".pointerInput(horizontalSwipeThresholdPx)")
        val innerTranslationIdx = overlaySrc.indexOf("translationY = dragY")
        assertTrue(
            "横向轻滑手势与纵向跟手下拉手势须共同挂载于未施加 translationY 的外层正交容器上",
            verticalPointerIdx > 0 &&
                horizontalPointerIdx > verticalPointerIdx &&
                innerTranslationIdx > horizontalPointerIdx,
        )
        val horizontalBlock = overlaySrc.substring(horizontalPointerIdx, innerTranslationIdx)
        assertTrue(
            "横向轻滑手势须使用 detectHorizontalDragGestures、resolveSharePreviewHorizontalSwipeTargetStyle 并经 latestOnSelectStyle 瞬切皮肤",
            horizontalBlock.contains("detectHorizontalDragGestures(") &&
                horizontalBlock.contains("resolveSharePreviewHorizontalSwipeTargetStyle(") &&
                horizontalBlock.contains("latestOnSelectStyle(targetStyle)") &&
                horizontalBlock.contains("hasSwitchedInGesture"),
        )
        assertTrue(
            "横向轻滑阈值与主导比常量须定义为 56f dp 与 1.35f",
            detailSrc.contains("SHARE_PREVIEW_HORIZONTAL_SWIPE_THRESHOLD_DP: Float = 56f") &&
                detailSrc.contains("SHARE_PREVIEW_HORIZONTAL_DOMINANCE_RATIO: Float = 1.35f"),
        )
    }

    @Test
    fun emptyRackColdStartActionCardHasWarmCottonBevelShadowTypographyAndTwoStageHaptics() {
        val gallerySrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt")
        val emptyStart = gallerySrc.indexOf("if (memories.isEmpty()) {")
        val nextSection = gallerySrc.indexOf("if (shouldShowFlipBackGuide) {", startIndex = emptyStart.coerceAtLeast(0))
        assertTrue("MuseumGalleryScreen 应包含 memories.isEmpty() 空架行动卡片区块", emptyStart > 0 && nextSection > emptyStart)
        val emptyBlock = gallerySrc.substring(emptyStart, nextSection)

        assertTrue(
            "空架行动卡片须使用 State<Float> 延迟读取 graphicsLayer 缩放（零重组）与上升沿 HapticCue.TICK -> 释放 HapticCue.CLICK 两段式触觉",
            emptyBlock.contains("val emptyCardPressScaleState = animateFloatAsState(") &&
                emptyBlock.contains("val emptyCardPressScale = emptyCardPressScaleState.value") &&
                emptyBlock.contains("scaleX = emptyCardPressScale") &&
                emptyBlock.contains("tactile.haptic(HapticCue.TICK)") &&
                emptyBlock.contains("HapticCue.CLICK"),
        )
        assertTrue(
            "空架行动卡片须具备暖棕轻浮投影与 0.6.dp 顶亮底暗暖光微倒角描边",
            emptyBlock.contains(".shadow(") &&
                emptyBlock.contains("width = 0.6.dp") &&
                emptyBlock.contains("Brush.verticalGradient("),
        )
        assertTrue(
            "空架行动卡片须呈现 R48 三层日系 NO.00 索引签（等宽眉标 + Yozai 手写主标题 + 暖陶土红微标引导），并启用 PlatformTextStyle(includeFontPadding = false) 与克制字距",
            emptyBlock.contains("text = \"POST CARD · NO.00\"") &&
                emptyBlock.contains("text = \"还没有明信片\"") &&
                emptyBlock.contains("text = \"轻点快门 · 或左滑挑片\"") &&
                emptyBlock.contains("Color(0xFFC25B3A)") &&
                emptyBlock.contains("letterSpacing = 0.5.sp") &&
                emptyBlock.contains("letterSpacing = 0.3.sp") &&
                emptyBlock.contains("platformStyle = PlatformTextStyle(includeFontPadding = false)") &&
                emptyBlock.contains("contentDescription = \"还没有明信片，轻点打开相机拍摄\""),
        )
    }

    @Test
    fun round32ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
        )
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("

        targets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose 绘制画布", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用淡入转场", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用淡出转场", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用交叉淡入淡出", src.contains(forbiddenCrossfade))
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
