package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 双摄 PiP 悬浮光学镜框与 50/50 分屏 CNC 金属隔断条物理微工艺契约（[DualCameraOpticalBezelContract]）单元测试：
 * 覆盖 PiP 拖拽海拔双层投影平滑性、光学镜面掠射微光 `<= 0.07f` 上限、
 * 50/50 分屏 `1.5dp` 哑光枪灰 CNC 隔断条上/下微倒角捕光与互换按钮按压微缩反馈（`0.94f..1.0f`）、
 * `>= 48dp` 热区守卫与顶部画幅栏 / `AE/AF 锁定` 标 / 底部快门区防重叠、
 * `THERMAL_GUARD` 自动静态化与 `NaN`/`Infinity`/负值防御，以及源码静态接线与零 `fadeIn`/`fadeOut`/`Crossfade` 红线断言。
 */
class DualCameraOpticalBezelContractTest {

    @Test
    fun computePipFloatingOpticsSpec_interpolatesDualLayerShadowSmoothlyAcrossDragElevation() {
        val rest = DualCameraOpticalBezelContract.computePipFloatingOpticsSpec(
            isDragging = false,
            velocityPxPerSec = 0f,
            gyroTiltX = 0f,
            gyroTiltY = 0f,
            isThermalGuard = false,
        )
        val lifted = DualCameraOpticalBezelContract.computePipFloatingOpticsSpec(
            isDragging = true,
            velocityPxPerSec = 900f,
            gyroTiltX = 0.25f,
            gyroTiltY = -0.20f,
            isThermalGuard = false,
        )

        // 静止贴合短距接触影 vs 拖拽抬升扩散柔焦投射影：海拔/扩散半径/纵向偏置严格单调增大，近场接触影透明度柔和收敛
        assertTrue("拖拽抬升后环境投影海拔必须高于静止态", lifted.ambientShadowElevationDp > rest.ambientShadowElevationDp)
        assertTrue("拖拽抬升后环境投影扩散半径必须大于静止态", lifted.ambientShadowSpreadDp > rest.ambientShadowSpreadDp)
        assertTrue("拖拽抬升后环境投影纵向偏置必须大于静止态", lifted.ambientShadowOffsetYDp > rest.ambientShadowOffsetYDp)
        assertTrue("拖拽抬升后环境投影不透明度应增强以突出浮空感", lifted.ambientShadowAlpha > rest.ambientShadowAlpha)
        assertTrue("拖拽抬升后近场接触影海拔应同步抬升", lifted.contactShadowElevationDp > rest.contactShadowElevationDp)
        assertTrue("拖拽抬升后近场接触影应较静止贴合态柔和散开", lifted.contactShadowAlpha < rest.contactShadowAlpha)

        // 严格单调插值验证（0f -> 0.25f -> 0.5f -> 0.75f -> 1f）
        val steps = listOf(0f, 0.25f, 0.50f, 0.75f, 1.0f)
        var prevAmbientElevation = -1f
        var prevAmbientSpread = -1f
        var prevContactElevation = -1f
        var prevContactAlpha = Float.MAX_VALUE
        for (lift in steps) {
            val spec = DualCameraOpticalBezelContract.computePipFloatingOpticsSpec(
                isDragging = lift > 0f,
                velocityPxPerSec = 0f,
                gyroTiltX = 0f,
                gyroTiltY = 0f,
                isThermalGuard = false,
                dragLiftProgress = lift,
            )
            assertEquals(lift, spec.dragLiftProgress, 1e-5f)
            assertTrue("环境投影海拔必须随 lift 单调递增", spec.ambientShadowElevationDp >= prevAmbientElevation)
            assertTrue("环境投影扩散必须随 lift 单调递增", spec.ambientShadowSpreadDp >= prevAmbientSpread)
            assertTrue("接触影海拔必须随 lift 单调递增", spec.contactShadowElevationDp >= prevContactElevation)
            assertTrue("接触影紧凑度必须随 lift 单调柔化", spec.contactShadowAlpha <= prevContactAlpha)
            prevAmbientElevation = spec.ambientShadowElevationDp
            prevAmbientSpread = spec.ambientShadowSpreadDp
            prevContactElevation = spec.contactShadowElevationDp
            prevContactAlpha = spec.contactShadowAlpha
        }
    }

    @Test
    fun computePipFloatingOpticsSpec_enforcesGrazingSheenCapAtOrBelow0Point07AcrossAllStates() {
        val velocities = listOf(-500f, 0f, 600f, 2400f, 99999f, Float.NaN, Float.POSITIVE_INFINITY)
        val tilts = listOf(-99f, -1f, -0.5f, 0f, 0.5f, 1f, 99f, Float.NaN, Float.NEGATIVE_INFINITY)

        for (isDragging in listOf(false, true)) {
            for (isThermalGuard in listOf(false, true)) {
                for (vel in velocities) {
                    for (tx in tilts) {
                        for (ty in tilts) {
                            val spec = DualCameraOpticalBezelContract.computePipFloatingOpticsSpec(
                                isDragging = isDragging,
                                velocityPxPerSec = vel,
                                gyroTiltX = tx,
                                gyroTiltY = ty,
                                isThermalGuard = isThermalGuard,
                            )
                            assertTrue(
                                "光学镜面掠射微光必须有限且严格 <= 0.07f，实际=${spec.opticalGrazingSheenAlpha}",
                                spec.opticalGrazingSheenAlpha.isFinite() &&
                                    spec.opticalGrazingSheenAlpha in 0f..DualCameraOpticalBezelContract.MAX_OPTICAL_GRAZING_SHEEN_ALPHA,
                            )
                            assertTrue(
                                "外框微倒角高光透明度必须有限且处于 (0, 1]",
                                spec.bezelHighlightAlpha.isFinite() && spec.bezelHighlightAlpha in 0.1f..1.0f,
                            )
                            assertTrue("掠射中心偏移 X 必须钳位至 [-1, 1]", spec.sheenCenterOffsetX in -1f..1f)
                            assertTrue("掠射中心偏移 Y 必须钳位至 [-1, 1]", spec.sheenCenterOffsetY in -1f..1f)
                        }
                    }
                }
            }
        }
    }

    @Test
    fun computeSplitSeptumCraftSpec_validates1Point5DpSeptumChamferPressScaleAndRotationHighlight() {
        val rest = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(
            isPressed = false,
            pressProgress = 0f,
            swapRotationProgress = 1f,
            gyroTiltX = 0f,
            gyroTiltY = 0f,
            isThermalGuard = false,
        )
        assertEquals(
            "50/50 分屏 CNC 隔断条厚度必须为 1.5dp",
            1.5f,
            rest.septumThicknessDp,
            1e-5f,
        )
        assertEquals("静止未按压态互换按钮缩放必须为 1.0f", 1.0f, rest.swapButtonScale, 1e-5f)
        assertEquals("旋转终点 1.0f 耦合微高光必须严格归零", 0f, rest.swapCoupledHighlightAlpha, 1e-5f)
        assertEquals("旋转终点角度应为 180°", 180f, rest.swapRotationDegrees, 1e-4f)
        assertTrue("上沿微倒角捕光必须为正", rest.upperChamferHighlightAlpha in 0.14f..0.38f)
        assertTrue("下沿微倒角装配阴线必须为正", rest.lowerChamferShadowAlpha in 0.34f..0.54f)
        assertTrue("下沿二次微倒角反光必须克制为正", rest.lowerChamferMicroCatchAlpha in 0.04f..0.16f)

        // 按压微缩反馈严格处于 0.94f..1.0f 且单调递减
        val pressSteps = listOf(-0.5f, 0f, 0.25f, 0.5f, 0.75f, 1.0f, 2.0f)
        var prevScale = Float.MAX_VALUE
        for (p in pressSteps) {
            val spec = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(
                isPressed = p > 0f,
                pressProgress = p,
                swapRotationProgress = 1f,
            )
            assertTrue(
                "互换按钮按压缩放必须严格处于 0.94f..1.0f，实际=${spec.swapButtonScale}",
                spec.swapButtonScale in 0.94f..1.0f,
            )
            assertTrue("随按压加深按钮缩放应单调非递增", spec.swapButtonScale <= prevScale + 1e-6f)
            prevScale = spec.swapButtonScale
        }
        val fullPressed = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(isPressed = true)
        assertEquals("满按压态微缩应精准收敛至 0.94f", 0.94f, fullPressed.swapButtonScale, 1e-5f)

        // 互换旋转进度耦合微高光：0f 与 1f 严格归零，0.5f 达峰值，0.25f 与 0.75f 严格对称
        val rotStart = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(swapRotationProgress = 0f)
        val rotQ1 = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(swapRotationProgress = 0.25f)
        val rotMid = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(swapRotationProgress = 0.50f)
        val rotQ3 = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(swapRotationProgress = 0.75f)
        val rotEnd = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(swapRotationProgress = 1.0f)

        assertEquals(0f, rotStart.swapCoupledHighlightAlpha, 1e-5f)
        assertEquals(0f, rotEnd.swapCoupledHighlightAlpha, 1e-5f)
        assertEquals(
            DualCameraOpticalBezelContract.SWAP_COUPLED_HIGHLIGHT_MAX_ALPHA,
            rotMid.swapCoupledHighlightAlpha,
            1e-5f,
        )
        assertEquals("旋转耦合微高光 0.25 与 0.75 必须严格对称", rotQ1.swapCoupledHighlightAlpha, rotQ3.swapCoupledHighlightAlpha, 1e-5f)
        assertTrue("中点旋转耦合上沿捕光应高于静止态", rotMid.upperChamferHighlightAlpha > rest.upperChamferHighlightAlpha)
    }

    @Test
    fun resolvePipTouchTargetSizeDpAndSafeMarginsEnforce48DpAndZeroHudOverlap() {
        // 1. >= 48dp 热区硬红线（覆盖正常值、极小值、0、负数、NaN、Infinity）
        val invalidOrSmallInputs = listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -100f, 0f, 12f, 32f, 47.9f, 48f)
        for (input in invalidOrSmallInputs) {
            val resolved = DualCameraOpticalBezelContract.resolvePipTouchTargetSizeDp(input)
            assertTrue("触控热区必须有限且严格 >= 48dp ($input -> $resolved)", resolved.isFinite() && resolved >= 48f)
        }
        assertEquals(
            "视觉尺寸大于 48dp 时保留原尺寸",
            96f,
            DualCameraOpticalBezelContract.resolvePipTouchTargetSizeDp(96f),
            1e-5f,
        )
        assertTrue(
            "传入过小自定义下限时仍强制守卫 >= 48dp",
            DualCameraOpticalBezelContract.resolvePipTouchTargetSizeDp(visualSizeDp = 28f, minTouchTargetDp = 24f) >= 48f,
        )

        // 2. 安全区避让：PiP 在四角归位时绝不与顶部画幅栏、长按 AE/AF 锁定标或底部快门区重叠
        val vfWidth = 360f
        val vfHeight = 480f
        val proMargins = DualCameraOpticalBezelContract.resolvePipSafeMarginsDp(
            isProMode = true,
            isAeAfLocked = true,
        )
        assertTrue("开启 AE/AF 锁定时顶部安全边距应包含额外保护裕度", proMargins.topDp >= 60f)
        assertTrue("Pro 底部安全边距必须避让快门与形态条区", proMargins.bottomDp >= 86f)

        val topAspectBarZone = DualViewportRect(left = 0f, top = 0f, width = vfWidth, height = 44f)
        val aeAfLockBadgeZone = DualViewportRect(left = 120f, top = 12f, width = 120f, height = 40f)
        val bottomShutterZone = DualViewportRect(left = 0f, top = vfHeight - 80f, width = vfWidth, height = 80f)

        for (shape in listOf(DualLayoutShape.CIRCLE, DualLayoutShape.SQUIRCLE, DualLayoutShape.CAPSULE)) {
            for (corner in PipCorner.entries) {
                val framing = CameraOpticalFramingCraftContract.computePipBoundsForAspectRatio(
                    viewfinderWidthPx = vfWidth,
                    viewfinderHeightPx = vfHeight,
                    pipCorner = corner,
                    pipShape = shape,
                    safeStartPx = proMargins.sideDp,
                    safeEndPx = proMargins.sideDp,
                    safeTopPx = proMargins.topDp,
                    safeBottomPx = proMargins.bottomDp,
                )
                assertFalse(
                    "PiP ($shape @ $corner) 绝不可与顶部画幅栏重叠",
                    DualCameraOpticalBezelContract.doesRectOverlapProtectedZone(framing.safeRect, topAspectBarZone),
                )
                assertFalse(
                    "PiP ($shape @ $corner) 绝不可与顶部 AE/AF 锁定标重叠",
                    DualCameraOpticalBezelContract.doesRectOverlapProtectedZone(framing.safeRect, aeAfLockBadgeZone),
                )
                assertFalse(
                    "PiP ($shape @ $corner) 绝不可与底部快门/形态条区重叠",
                    DualCameraOpticalBezelContract.doesRectOverlapProtectedZone(framing.safeRect, bottomShutterZone),
                )
            }
        }
    }

    @Test
    fun thermalGuardAutoStaticizesAndDefendsAgainstNaNInfinityAndNegatives() {
        // 1. THERMAL_GUARD 自动静态化：不同陀螺仪倾角与瞬时拖拽速度下输出完全一致
        val thermalA = DualCameraOpticalBezelContract.computePipFloatingOpticsSpec(
            isDragging = true,
            velocityPxPerSec = 3200f,
            gyroTiltX = 0.9f,
            gyroTiltY = -0.8f,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        val thermalB = DualCameraOpticalBezelContract.computePipFloatingOpticsSpec(
            isDragging = true,
            velocityPxPerSec = 0f,
            gyroTiltX = -0.7f,
            gyroTiltY = 0.6f,
            renderTier = CraftRenderTier.THERMAL_GUARD,
        )
        assertTrue(thermalA.isThermalStatic)
        assertEquals("THERMAL_GUARD 下掠射角必须静态锁定", thermalA.bezelHighlightAngleDeg, thermalB.bezelHighlightAngleDeg, 1e-5f)
        assertEquals("THERMAL_GUARD 下掠射微光必须静态化", thermalA.opticalGrazingSheenAlpha, thermalB.opticalGrazingSheenAlpha, 1e-5f)
        assertEquals("THERMAL_GUARD 下环境投影必须忽略速度扰动", thermalA.ambientShadowElevationDp, thermalB.ambientShadowElevationDp, 1e-5f)
        assertEquals(0f, thermalA.sheenCenterOffsetX, 1e-5f)
        assertEquals(0f, thermalA.sheenCenterOffsetY, 1e-5f)

        val septumThermalA = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(
            isPressed = false,
            swapRotationProgress = 1f,
            gyroTiltX = 0.95f,
            gyroTiltY = -0.95f,
            isThermalGuard = true,
        )
        val septumThermalB = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(
            isPressed = false,
            swapRotationProgress = 1f,
            gyroTiltX = -0.95f,
            gyroTiltY = 0.95f,
            isThermalGuard = true,
        )
        assertTrue(septumThermalA.isThermalStatic)
        assertEquals(septumThermalA.upperChamferHighlightAlpha, septumThermalB.upperChamferHighlightAlpha, 1e-5f)
        assertEquals(septumThermalA.lowerChamferShadowAlpha, septumThermalB.lowerChamferShadowAlpha, 1e-5f)

        // 2. NaN / Infinity / 负值全面防御
        val badOptics = DualCameraOpticalBezelContract.computePipFloatingOpticsSpec(
            isDragging = true,
            velocityPxPerSec = Float.NaN,
            gyroTiltX = Float.POSITIVE_INFINITY,
            gyroTiltY = Float.NEGATIVE_INFINITY,
            isThermalGuard = false,
            dragLiftProgress = Float.NaN,
        )
        assertTrue(badOptics.contactShadowElevationDp.isFinite() && badOptics.contactShadowElevationDp > 0f)
        assertTrue(badOptics.ambientShadowElevationDp.isFinite() && badOptics.ambientShadowElevationDp > 0f)
        assertTrue(badOptics.opticalGrazingSheenAlpha.isFinite() && badOptics.opticalGrazingSheenAlpha in 0f..0.07f)
        assertTrue(badOptics.bezelHighlightAngleDeg.isFinite())

        val badSeptum = DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec(
            isPressed = true,
            pressProgress = Float.NaN,
            swapRotationProgress = Float.POSITIVE_INFINITY,
            gyroTiltX = Float.NaN,
            gyroTiltY = Float.NEGATIVE_INFINITY,
            isThermalGuard = false,
        )
        assertTrue(badSeptum.septumThicknessDp.isFinite() && badSeptum.septumThicknessDp == 1.5f)
        assertTrue(badSeptum.swapButtonScale.isFinite() && badSeptum.swapButtonScale in 0.94f..1.0f)
        assertTrue(badSeptum.swapCoupledHighlightAlpha.isFinite() && badSeptum.swapCoupledHighlightAlpha >= 0f)
        assertTrue(badSeptum.upperChamferHighlightAlpha.isFinite() && badSeptum.upperChamferHighlightAlpha > 0f)
    }

    @Test
    fun sourceCodeWiringDrawWithCacheAndZeroFadeCrossfadeRedlinesPass() {
        val files = listOf(
            "src/main/java/com/lifecamera/app/ui/camera/DualCameraOpticalBezelContract.kt",
            "src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt",
            "src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt",
            "src/main/java/com/lifecamera/app/data/DualPhotoCompositor.kt",
        )
        val bannedMotionTokens = listOf("fadeIn(", "fadeOut(", "Crossfade(")

        for (path in files) {
            val content = File(path).readText()
            for (token in bannedMotionTokens) {
                assertFalse("$path 严禁出现禁用淡入淡出原语 $token", content.contains(token))
            }
        }

        val overlaySrc = File("src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt").readText()
        assertTrue(
            "DualCameraViewfinderOverlay.kt 必须接入 DualCameraOpticalBezelContract.computePipFloatingOpticsSpec",
            overlaySrc.contains("DualCameraOpticalBezelContract.computePipFloatingOpticsSpec("),
        )
        assertTrue(
            "DualCameraViewfinderOverlay.kt 必须接入 DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec",
            overlaySrc.contains("DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec("),
        )
        assertTrue(
            "DualCameraViewfinderOverlay.kt 必须接入 DualCameraOpticalBezelContract.resolvePipTouchTargetSizeDp",
            overlaySrc.contains("DualCameraOpticalBezelContract.resolvePipTouchTargetSizeDp("),
        )
        assertTrue(
            "DualCameraViewfinderOverlay.kt 必须使用 drawWithCache 零每帧分配绘制双层投影与光学镜框",
            overlaySrc.contains("drawWithCache"),
        )

        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue(
            "DualFormCameraHost.kt 必须接入 DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec",
            hostSrc.contains("DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec("),
        )
        assertTrue(
            "DualFormCameraHost.kt 必须接入 DualCameraOpticalBezelContract.resolvePipSafeMarginsDp",
            hostSrc.contains("DualCameraOpticalBezelContract.resolvePipSafeMarginsDp("),
        )
        assertTrue(
            "DualFormCameraHost.kt 必须使用 1.5dp SEPTUM_THICKNESS_DP 哑光枪灰 CNC 隔断条",
            hostSrc.contains("DualCameraOpticalBezelContract.SEPTUM_THICKNESS_DP"),
        )

        val compositorSrc = File("src/main/java/com/lifecamera/app/data/DualPhotoCompositor.kt").readText()
        assertTrue(
            "DualPhotoCompositor.kt 必须与 DualCameraOpticalBezelContract 对齐所见即所得光学参数",
            compositorSrc.contains("DualCameraOpticalBezelContract.computePipFloatingOpticsSpec(") &&
                compositorSrc.contains("DualCameraOpticalBezelContract.computeSplitSeptumCraftSpec("),
        )
    }
}
