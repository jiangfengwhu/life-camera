package com.lifecamera.app.ui.museum

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 第二十二轮（Batch 6 第 2 轮：交互动效与触觉物理冲刺 96.8+ 专项）契约与单元测试：
 * 1. 验证 Pico 相册顶栏「清空」微胶囊 onClick 升级为 HapticCue.CLICK，与按下上升沿 HapticCue.TICK 组成两段式机械键程反馈；
 * 2. 验证 ShareCardPreviewOverlay 左侧保存按钮在 isSavedSuccess 切为 true 瞬间触发 1.0f → 1.03f → 1.0f 确认微弹
 *    （Animatable(1f) + spring(0.62f, 540f)），下沉至 graphicsLayer 与按压缩放叠乘（零重组）；
 * 3. 验证详情页背面手写编辑态读取 WindowInsets.ime 底部高度并经 animateDpAsState(spring(0.84f, 380f)) 封顶折算，
 *    下沉至背面明信片容器 graphicsLayer { translationY = ... } 阶段（零重组）；
 * 4. 验证 PostcardRack3DMetrics.computeRackFaceTurnDepthScale(faceLocalAngleDeg) 在 0°/90° 严格回正 1.0f、
 *    45° 换面中点 ≈ 0.992f、正负对称与非有限边界兜底，并在 RackFacePrismLayer graphicsLayer 阶段零重组叠乘；
 * 5. 验证严守零新增 Compose Canvas、零禁用转场红线及离线 PBR 总资产 < 2 MB。
 */
class Round22MotionAndHapticPolishContractTest {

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
    fun picoAlbumClearCapsuleUsesTwoStagePressTickAndReleaseClickHaptics() {
        val picoSrc = readSource("src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt")
        val clearSectionStart = picoSrc.indexOf("val clearInteractionSource = remember { MutableInteractionSource() }")
        assertTrue("应存在清空微胶囊交互定义", clearSectionStart > 0)
        val clearSectionEnd = picoSrc.indexOf("selectedUris.clear()", clearSectionStart)
        assertTrue("应存在 selectedUris.clear() 回调", clearSectionEnd > clearSectionStart)
        val clearBlock = picoSrc.substring(clearSectionStart, clearSectionEnd + "selectedUris.clear()".length)

        assertTrue(
            "清空微胶囊按下上升沿须保持 HapticCue.TICK",
            clearBlock.contains("if (isClearPressed && !wasClearPressed)") &&
                clearBlock.contains("tactile.haptic(HapticCue.TICK)"),
        )
        assertTrue(
            "清空微胶囊 onClick 释放处须升级为 HapticCue.CLICK",
            clearBlock.contains("tactile.haptic(HapticCue.CLICK)\n                                selectedUris.clear()"),
        )
    }

    @Test
    fun shareCardSaveButtonOverlaysSuccessConfirmBounceInGraphicsLayer() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")
        val overlayStart = detailSrc.indexOf("private fun ShareCardPreviewOverlay(")
        assertTrue("应存在 ShareCardPreviewOverlay 定义", overlayStart > 0)
        val overlaySrc = detailSrc.substring(overlayStart)

        assertTrue(
            "保存按钮须通过 Animatable(1f) 在 isSavedSuccess 切为 true 时执行 1.0f -> 1.03f -> 1.0f 确认微弹（spring(0.62f, 540f)）",
            overlaySrc.contains("val saveSuccessBounceScale = remember { Animatable(1f) }") &&
                overlaySrc.contains("LaunchedEffect(isSavedSuccess)") &&
                overlaySrc.contains("targetValue = 1.03f") &&
                overlaySrc.contains("dampingRatio = 0.62f, stiffness = 540f"),
        )
        assertTrue(
            "保存按钮微弹缩放须在 graphicsLayer 阶段与 savePressScale 叠乘（零重组）",
            overlaySrc.contains("val combinedScale = savePressScale * saveSuccessBounceScale.value") &&
                overlaySrc.contains("scaleX = combinedScale") &&
                overlaySrc.contains("scaleY = combinedScale"),
        )
    }

    @Test
    fun backEditImeLiftUsesSpringAnimateDpAsStateInGraphicsLayer() {
        val detailSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt")

        assertTrue(
            "详情页须读取 WindowInsets.ime 底部高度并通过 animateDpAsState(spring(0.84f, 380f)) 封顶折算背面编辑态上移量",
            detailSrc.contains("WindowInsets.ime.getBottom(this).toDp()") &&
                detailSrc.contains("val backEditImeLiftDpState = animateDpAsState(") &&
                detailSrc.contains("isShowingBackFace && isBackEditing && imeBottomDp > 0.dp") &&
                detailSrc.contains("dampingRatio = 0.84f, stiffness = 380f"),
        )
        assertTrue(
            "背面明信片容器须在 graphicsLayer 阶段以 translationY 消费 backEditImeLiftDpState.value.toPx()（零重组）",
            detailSrc.contains("rotationY = 180f") &&
                detailSrc.contains("translationY = -backEditImeLiftDpState.value.toPx()"),
        )
    }

    @Test
    fun rackFaceTurnDepthScaleMatchesSpecSymmetryAndBounds() {
        // 0° / ±90° / ±180° / 360° 严格回正 1.0f
        assertEquals(1.0f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(0f), 1e-6f)
        assertEquals(1.0f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(90f), 1e-6f)
        assertEquals(1.0f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(-90f), 1e-6f)
        assertEquals(1.0f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(180f), 1e-6f)
        assertEquals(1.0f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(-180f), 1e-6f)
        assertEquals(1.0f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(360f), 1e-6f)

        // ±45° / ±135° / 405° 换面中点最低约 0.992f
        assertEquals(0.992f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(45f), 1e-5f)
        assertEquals(0.992f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(-45f), 1e-5f)
        assertEquals(0.992f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(135f), 1e-5f)
        assertEquals(0.992f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(-135f), 1e-5f)
        assertEquals(0.992f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(405f), 1e-5f)

        // 正负对称性、90° 周期性与区间边界
        for (deg in 0..360 step 5) {
            val pos = PostcardRack3DMetrics.computeRackFaceTurnDepthScale(deg.toFloat())
            val neg = PostcardRack3DMetrics.computeRackFaceTurnDepthScale(-deg.toFloat())
            val shifted = PostcardRack3DMetrics.computeRackFaceTurnDepthScale(deg.toFloat() + 90f)
            assertEquals("±$deg° 须严格对称", pos, neg, 1e-5f)
            assertEquals("$deg° 与 ${deg + 90}° 须满足 90° 周期性", pos, shifted, 1e-5f)
            assertTrue("$deg° 纵深呼吸缩放须钳位在 [0.992f, 1.0f]", pos in 0.992f..1.0f)
        }

        // 0° -> 45° 单调递减，45° -> 90° 单调递增
        assertTrue(
            PostcardRack3DMetrics.computeRackFaceTurnDepthScale(15f) >
                PostcardRack3DMetrics.computeRackFaceTurnDepthScale(30f),
        )
        assertTrue(
            PostcardRack3DMetrics.computeRackFaceTurnDepthScale(30f) >
                PostcardRack3DMetrics.computeRackFaceTurnDepthScale(45f),
        )
        assertTrue(
            PostcardRack3DMetrics.computeRackFaceTurnDepthScale(45f) <
                PostcardRack3DMetrics.computeRackFaceTurnDepthScale(60f),
        )

        // 非有限数值安全回退 1.0f
        assertEquals(1.0f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(Float.NaN), 1e-6f)
        assertEquals(1.0f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(Float.POSITIVE_INFINITY), 1e-6f)
        assertEquals(1.0f, PostcardRack3DMetrics.computeRackFaceTurnDepthScale(Float.NEGATIVE_INFINITY), 1e-6f)

        // 源码验证：RackFacePrismLayer 在 graphicsLayer 阶段零重组叠乘
        val rackSrc = readSource("src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt")
        assertTrue(
            "RackFacePrismLayer 须在 graphicsLayer 阶段调用 computeRackFaceTurnDepthScale 并与 perspScale 叠乘",
            rackSrc.contains("fun computeRackFaceTurnDepthScale(faceLocalAngleDeg: Float): Float") &&
                rackSrc.contains("PostcardRack3DMetrics.computeRackFaceTurnDepthScale(pose.relativeYawDeg)") &&
                rackSrc.contains("val finalScale = perspScale * turnDepthScale") &&
                rackSrc.contains("scaleX = finalScale") &&
                rackSrc.contains("scaleY = finalScale"),
        )
    }

    @Test
    fun round22ModifiedFilesRespectEngineeringRedlinesAndAssetBudget() {
        val composeTargets = listOf(
            "src/main/java/com/lifecamera/app/ui/camera/PicoEmbeddedAlbumPage.kt",
            "src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt",
            "src/main/java/com/lifecamera/app/ui/museum/PostcardRack3D.kt",
        )
        val forbiddenCanvas = "Can" + "vas("
        val forbiddenFadeIn = "fade" + "In("
        val forbiddenFadeOut = "fade" + "Out("
        val forbiddenCrossfade = "Cross" + "fade("
        composeTargets.forEach { relPath ->
            val src = readSource(relPath)
            assertFalse("$relPath 严禁新增 Compose Canvas", src.contains(forbiddenCanvas))
            assertFalse("$relPath 严禁使用 fadeIn", src.contains(forbiddenFadeIn))
            assertFalse("$relPath 严禁使用 fadeOut", src.contains(forbiddenFadeOut))
            assertFalse("$relPath 严禁使用 Crossfade", src.contains(forbiddenCrossfade))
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
