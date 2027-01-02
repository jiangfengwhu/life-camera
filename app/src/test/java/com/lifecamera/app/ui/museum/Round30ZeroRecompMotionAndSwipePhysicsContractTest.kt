package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第三十轮（Batch 8 第 2 轮：交互动效与触觉物理冲刺 98.3+ 专项）契约与单元测试：
 * 1. 验证 `MuseumExhibitDetailScreen.kt` 9 处 `by animateFloatAsState` 全部降阶为保留 `State<Float>` 引用，
 *    并在 `Modifier.graphicsLayer { ... }` 阶段延迟读取 `.value`（全文件零 `by animateFloatAsState`）；
 * 2. 验证 `PicoEmbeddedAlbumPage.kt` 5 处 `by animateFloatAsState` 全部降阶为保留 `State<Float>` 引用，
 *    并在 `Modifier.graphicsLayer { ... }` 阶段延迟读取 `.value`（全文件零 `by animateFloatAsState`）；
 * 3. 验证详情页单手下滑放回纯函数 `computeDetailSwipeDownTransform(rawDragY, thresholdPx)` 数学属性，
 *    以及 `detailSwipeDownOffsetY`、`84.dp` 跨线单次 `HapticCue.TICK` 防重复震动与 `spring(0.72f, 460f)` 回弹；
 * 4. 验证两段式触觉闭环归一化：「复制配文」升级为按下上升沿 `TICK` → 释放 `CONFIRM`，
 *    详情页顶栏「分享 / 更多」、正面留声胶囊与晒图预览「关闭 / 分享给好友」统一为按下上升沿 `TICK` → 释放 `CLICK`；
 * 5. 守护工程红线：零新增 Compose 绘制画布、零禁用转场及离线 PBR 资产总体积 `< 2 MB`。
 */
class Round30ZeroRecompMotionAndSwipePhysicsContractTest {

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
    fun detailScreenEliminatesAllNineAnimateFloatAsStateDelegatesInFavorOfGraphicsLayerDeferredReads() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        // 全文件清零组合期 by animateFloatAsState 委托
        assertFalse(
            "MuseumExhibitDetailScreen.kt 不得再残留任何 by animateFloatAsState 组合期委托",
            detailSrc.contains("by animateFloatAsState("),
        )

        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")
        val expectedStates = listOf(
            "val voiceCapsulePressScaleState = animateFloatAsState(" to "voiceCapsulePressScaleState.value",
            "val thumbProgressState = animateFloatAsState(" to "thumbProgressState.value",
        )
        expectedStates.forEach { (declaration, deferredRead) ->
            assertTrue("缺少 State 引用声明：$declaration", detailSrc.contains(declaration))
            assertTrue("缺少 graphicsLayer 延迟读值：$deferredRead", detailSrc.contains(deferredRead))
        }
        assertTrue(
            "PbrHardwarePillButton / PbrHardwareRoundButton 必须使用 val pressProgressState = animateFloatAsState( 并在 graphicsLayer 中延迟读值",
            controlsSrc.contains("val pressProgressState = animateFloatAsState(") &&
                controlsSrc.contains("val p = pressProgressState.value"),
        )
    }

    @Test
    fun picoAlbumPageEliminatesAllFiveAnimateFloatAsStateDelegatesInFavorOfGraphicsLayerDeferredReads() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")

        assertFalse(
            "PicoEmbeddedAlbumPage.kt 不得再残留任何 by animateFloatAsState 组合期委托",
            picoSrc.contains("by animateFloatAsState("),
        )

        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")
        val expectedStates = listOf(
            "val tilePressScaleState = animateFloatAsState(" to "tilePressScaleState.value",
            "val tileSelectedScaleState = animateFloatAsState(" to "tileSelectedScaleState.value",
        )
        expectedStates.forEach { (declaration, deferredRead) ->
            assertTrue("缺少 State 引用声明：$declaration", picoSrc.contains(declaration))
            assertTrue("缺少 graphicsLayer 延迟读值：$deferredRead", picoSrc.contains(deferredRead))
        }
        assertTrue(
            "PicoEmbeddedAlbumPage 顶底硬件按键须统一委托 PbrHardwarePillButton 的延迟读值 pressProgressState.value",
            picoSrc.contains("PbrHardwarePillButton(") &&
                controlsSrc.contains("val pressProgressState = animateFloatAsState(") &&
                controlsSrc.contains("val p = pressProgressState.value"),
        )
    }

    @Test
    fun computeDetailSwipeDownTransformSatisfiesMonotonicityDampingScaleAndEdgeSafety() {
        val threshold = 220f

        // 非正值与非有限值返回恒等变换
        listOf(0f, -10f, -200f, Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY).forEach { raw ->
            val t = computeDetailSwipeDownTransform(rawDragY = raw, thresholdPx = threshold)
            assertEquals(0f, t.translationYPx, 1e-6f)
            assertEquals(1f, t.scale, 1e-6f)
            assertEquals(0f, t.progress, 1e-6f)
        }
        val badThreshold = computeDetailSwipeDownTransform(rawDragY = 120f, thresholdPx = 0f)
        assertEquals(0f, badThreshold.translationYPx, 1e-6f)
        assertEquals(1f, badThreshold.scale, 1e-6f)

        // 中点与阈值点检查：缩放由 1.0f 平滑微缩至 0.96f
        val half = computeDetailSwipeDownTransform(rawDragY = threshold * 0.5f, thresholdPx = threshold)
        assertEquals(0.5f, half.progress, 1e-5f)
        assertEquals(0.98f, half.scale, 1e-5f)
        assertTrue("半程阻尼位移应为正且小于原始拖拽", half.translationYPx in 1f..(threshold * 0.5f))

        val atThreshold = computeDetailSwipeDownTransform(rawDragY = threshold, thresholdPx = threshold)
        assertEquals(1f, atThreshold.progress, 1e-5f)
        assertEquals(DETAIL_SWIPE_DOWN_MIN_SCALE, atThreshold.scale, 1e-5f)
        assertEquals(0.96f, atThreshold.scale, 1e-5f)

        // 越过阈值后阻尼递增且存在温和上限，缩放稳固在 0.96f
        val over1 = computeDetailSwipeDownTransform(rawDragY = threshold * 1.5f, thresholdPx = threshold)
        val over2 = computeDetailSwipeDownTransform(rawDragY = threshold * 3.0f, thresholdPx = threshold)
        assertTrue("越线后位移应继续单调递增", over1.translationYPx > atThreshold.translationYPx)
        assertTrue("持续下拉位移应继续递增但受阻尼收敛", over2.translationYPx > over1.translationYPx)
        assertTrue(
            "超阈值位移不得超过温和上限",
            over2.translationYPx < threshold * DETAIL_SWIPE_DOWN_MAX_OVERSHOOT_FACTOR,
        )
        assertEquals(0.96f, over1.scale, 1e-5f)
        assertEquals(0.96f, over2.scale, 1e-5f)

        // 源码契约：detailSwipeDownOffsetY、跨线防重 TICK、弹性回弹 spring(0.72f, 460f) 与主体/投影同步消费
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        assertTrue(
            "详情页须以 Animatable(0f) 驱动单手下滑跟手位移并在 graphicsLayer 消费 computeDetailSwipeDownTransform",
            detailSrc.contains("val detailSwipeDownOffsetY = remember(activeRecord.id) { Animatable(0f) }") &&
                detailSrc.contains("var crossedThresholdHapticFired = false") &&
                detailSrc.contains("if (!crossedThresholdHapticFired && totalY > swipeDownPutBackThresholdPx)") &&
                detailSrc.contains("dampingRatio = 0.72f,") &&
                detailSrc.contains("stiffness = 460f,") &&
                detailSrc.split("computeDetailSwipeDownTransform(").size >= 3,
        )
    }

    @Test
    fun twoStageHapticsAreNormalizedAcrossCopyCaptionTopButtonsFrontVoiceAndShareOverlay() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        val controlsSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PbrAssetControls.kt")
        // 1. 顶栏「分享 / 更多」圆钮：通过 PbrHardwareRoundButton 按下上升沿 TICK -> 释放执行 CLICK
        assertTrue(
            "详情页顶栏「分享 / 更多」圆钮须完成按下 TICK -> 释放 CLICK 两段式触觉闭环",
            detailSrc.contains("PbrHardwareRoundButton(") &&
                detailSrc.contains("detailSharePressScale") &&
                detailSrc.contains("detailMorePressScale") &&
                controlsSrc.contains("tactile?.haptic(HapticCue.TICK)") &&
                detailSrc.contains("tactile.haptic(HapticCue.CLICK)") &&
                detailSrc.contains("isMoreMenuOpen = true"),
        )

        // 2. 正面留声胶囊：按下上升沿 TICK -> 释放经 toggleVoicePlayback 触发 CLICK
        val frontCardStart = detailSrc.indexOf("private fun PostcardRackFrontCard(")
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 PostcardRackFrontCard 与 ShareCardPreviewOverlay", frontCardStart > 0 && overlayStart > frontCardStart)
        val frontCardSrc = detailSrc.substring(frontCardStart, overlayStart)
        assertTrue(
            "正面留声胶囊须在按下上升沿触发 HapticCue.TICK",
            frontCardSrc.contains("if (isVoiceCapsulePressed && !wasVoiceCapsulePressed)") &&
                frontCardSrc.contains("tactile?.haptic(HapticCue.TICK)"),
        )

        // 3. 晒图预览「复制配文」升级为按下上升沿 TICK -> 释放 CONFIRM，「关闭 / 分享给好友」为 TICK -> CLICK
        val overlaySrc = detailSrc.substring(overlayStart)
        assertTrue(
            "晒图预览「复制配文」须通过 PbrHardwarePillButton 具备按下上升沿 TICK 与释放确认 CONFIRM",
            overlaySrc.contains("pressLabel = \"sharePreviewCopyCaptionPressScale\"") &&
                controlsSrc.contains("tactile?.haptic(HapticCue.TICK)") &&
                overlaySrc.contains("tactile.haptic(HapticCue.CONFIRM)"),
        )
        assertTrue(
            "晒图预览「关闭」圆钮须通过 PbrHardwareRoundButton 具备按下上升沿 TICK 与释放执行 CLICK",
            overlaySrc.contains("pressLabel = \"sharePreviewClosePressScale\"") &&
                controlsSrc.contains("tactile?.haptic(HapticCue.TICK)") &&
                overlaySrc.contains("tactile.haptic(HapticCue.CLICK)") &&
                overlaySrc.contains("onDismiss()"),
        )
        assertTrue(
            "晒图预览「分享给好友」须通过 PbrHardwarePillButton 具备按下上升沿 TICK 与释放执行 sharePostcardNow(CLICK)",
            overlaySrc.contains("pressLabel = \"sharePreviewFriendPressScale\"") &&
                controlsSrc.contains("tactile?.haptic(HapticCue.TICK)") &&
                detailSrc.contains("fun sharePostcardNow()") &&
                detailSrc.contains("tactile.feedback(MechanicalSound.VELVET_LATCH, HapticCue.CLICK, volume = 0.75f)"),
        )
    }

    @Test
    fun round30ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val targets = listOf(
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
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
