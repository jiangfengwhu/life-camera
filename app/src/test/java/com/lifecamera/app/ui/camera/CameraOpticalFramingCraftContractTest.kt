package com.lifecamera.app.ui.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CameraOpticalFramingCraftContractTest {

    @Test
    fun computePipBoundsForAspectRatio_keepsPipStrictlyInsideSafeFrameAcrossAllFourRatiosAndCorners() {
        val containerSizesPx = listOf(
            // 1:1 / 3:4 / 4:3 / 16:9 在主流手机密度（3x）下的典型取景框尺寸
            CameraAspectRatio.RATIO_1_1 to (960f to 960f),
            CameraAspectRatio.RATIO_3_4 to (1080f to 1440f),
            CameraAspectRatio.RATIO_4_3 to (1080f to 810f),
            CameraAspectRatio.RATIO_16_9 to (1080f to 607.5f),
            // 紧凑屏 Pico 16:9 极端宽矮取景框
            CameraAspectRatio.RATIO_16_9 to (660f to 371.25f),
        )
        val pipShapes = listOf(
            DualLayoutShape.CIRCLE,
            DualLayoutShape.SQUIRCLE,
            DualLayoutShape.CAPSULE,
        )
        val safeMarginPx = 36f

        for ((ratio, dims) in containerSizesPx) {
            val (vfW, vfH) = dims
            for (shape in pipShapes) {
                for (corner in PipCorner.entries) {
                    val framing = CameraOpticalFramingCraftContract.computePipBoundsForAspectRatio(
                        viewfinderWidthPx = vfW,
                        viewfinderHeightPx = vfH,
                        pipCorner = corner,
                        pipShape = shape,
                        safeMarginPx = safeMarginPx,
                    )
                    val rect = framing.safeRect
                    val bounds = framing.bounds

                    assertTrue(
                        "${ratio.id} / ${shape.name} / ${corner.name} 宽度应为正有限值",
                        framing.pipWidthPx.isFinite() && framing.pipWidthPx > 0f,
                    )
                    assertTrue(
                        "${ratio.id} / ${shape.name} / ${corner.name} 高度应为正有限值",
                        framing.pipHeightPx.isFinite() && framing.pipHeightPx > 0f,
                    )
                    assertTrue("安全包络 minX <= maxX", bounds.minX <= bounds.maxX + 0.001f)
                    assertTrue("安全包络 minY <= maxY", bounds.minY <= bounds.maxY + 0.001f)
                    assertTrue(
                        "${ratio.id} PiP 左边界不得越界: left=${rect.left}",
                        rect.left >= safeMarginPx - 0.01f,
                    )
                    assertTrue(
                        "${ratio.id} PiP 顶边界不得越界: top=${rect.top}",
                        rect.top >= safeMarginPx - 0.01f,
                    )
                    assertTrue(
                        "${ratio.id} PiP 右边界不得溢出取景框: right=${rect.right} <= ${vfW - safeMarginPx}",
                        rect.right <= vfW - safeMarginPx + 0.01f,
                    )
                    assertTrue(
                        "${ratio.id} PiP 底边界不得溢出取景框: bottom=${rect.bottom} <= ${vfH - safeMarginPx}",
                        rect.bottom <= vfH - safeMarginPx + 0.01f,
                    )
                    // 校验 PiP 不会占据超过 44% 的可用安全高度，杜绝遮挡中心对焦框
                    val usableH = vfH - safeMarginPx * 2f
                    assertTrue(
                        "${ratio.id} / ${shape.name} PiP 高度不得侵入中心对焦框: h=${rect.height}, usableH=$usableH",
                        rect.height <= usableH * CameraOpticalFramingCraftContract.PIP_MAX_SAFE_AXIS_FRACTION + 0.5f,
                    )
                }
            }
        }
    }

    @Test
    fun clampPipOffsetForNewAspect_clampsOverflowWhenSwitchingFrom3x4To16x9AndDefendsNonFiniteInputs() {
        // 模拟用户在 3:4 取景框（1080×1440）将 PiP 停靠在右下角
        val framing3x4 = CameraOpticalFramingCraftContract.computePipBoundsForAspectRatio(
            viewfinderWidthPx = 1080f,
            viewfinderHeightPx = 1440f,
            pipCorner = PipCorner.BOTTOM_END,
            pipShape = DualLayoutShape.SQUIRCLE,
            safeMarginPx = 36f,
        )
        // 切换至 16:9 取景框（1080×607.5），旧 3:4 的 anchorY（> 1000px）已严重超出新画幅底边
        val framing16x9 = CameraOpticalFramingCraftContract.computePipBoundsForAspectRatio(
            viewfinderWidthPx = 1080f,
            viewfinderHeightPx = 607.5f,
            pipCorner = PipCorner.BOTTOM_END,
            pipShape = DualLayoutShape.SQUIRCLE,
            safeMarginPx = 36f,
        )
        assertTrue(
            "3:4 右下角 Y 坐标必须高于 16:9 最大安全 Y 边界",
            framing3x4.anchorY > framing16x9.bounds.maxY,
        )

        val (clampedX, clampedY) = CameraOpticalFramingCraftContract.clampPipOffsetForNewAspect(
            currentOffsetX = framing3x4.anchorX,
            currentOffsetY = framing3x4.anchorY,
            newBounds = framing16x9.bounds,
        )
        assertTrue("钳位后 X 落在 16:9 安全包络内", clampedX in framing16x9.bounds.minX..framing16x9.bounds.maxX)
        assertTrue("钳位后 Y 落在 16:9 安全包络内", clampedY in framing16x9.bounds.minY..framing16x9.bounds.maxY)
        assertEquals(framing16x9.bounds.maxY, clampedY, 0.01f)

        // 便捷重载 & 非有限值 / 极端负值防御
        val (safeNanX, safeNanY) = CameraOpticalFramingCraftContract.clampPipOffsetForNewAspect(
            currentOffsetX = Float.NaN,
            currentOffsetY = Float.POSITIVE_INFINITY,
            viewfinderWidthPx = 1080f,
            viewfinderHeightPx = 607.5f,
            pipCorner = PipCorner.TOP_END,
            pipShape = DualLayoutShape.CIRCLE,
            safeMarginPx = 36f,
        )
        assertTrue(safeNanX.isFinite() && safeNanY.isFinite())

        val degenerate = CameraOpticalFramingCraftContract.computePipBoundsForAspectRatio(
            viewfinderWidthPx = -10f,
            viewfinderHeightPx = Float.NaN,
            pipCorner = PipCorner.TOP_START,
            pipShape = DualLayoutShape.CAPSULE,
            safeMarginPx = Float.POSITIVE_INFINITY,
        )
        assertEquals(0f, degenerate.pipWidthPx, 0.0001f)
        assertEquals(0f, degenerate.pipHeightPx, 0.0001f)
        assertEquals(0f, degenerate.anchorX, 0.0001f)
        assertEquals(0f, degenerate.anchorY, 0.0001f)
    }

    @Test
    fun opticalAeAfLockStateMachine_clampsCoordinatesLocksUnlocksAndAutoUnlocksCleanly() {
        val initial = OpticalAeAfLockState()
        assertFalse(initial.isLocked)
        assertEquals(0, initial.lockGeneration)

        // 1. 越界坐标严格钳位至 [0.06f, 0.94f]，并播报自然中文 TalkBack 语义
        val lockedEdge = CameraOpticalFramingCraftContract.lockAeAf(
            normalizedX = -0.35f,
            normalizedY = 1.42f,
            currentState = initial,
        )
        assertTrue(lockedEdge.isLocked)
        assertEquals(CameraOpticalFramingCraftContract.AE_AF_LOCK_ANCHOR_MIN, lockedEdge.normalizedX, 0.0001f)
        assertEquals(CameraOpticalFramingCraftContract.AE_AF_LOCK_ANCHOR_MAX, lockedEdge.normalizedY, 0.0001f)
        assertEquals(1, lockedEdge.lockGeneration)
        assertEquals(
            CameraOpticalFramingCraftContract.TALKBACK_AE_AF_LOCKED,
            lockedEdge.talkBackAnnouncement,
        )
        assertEquals(
            CameraOpticalFramingCraftContract.TALKBACK_AE_AF_LOCKED,
            CameraOpticalFramingCraftContract.buildAeAfLockTalkBackDescription(lockedEdge),
        )

        // 2. NaN / Infinity 防御回退至画幅中心 0.5f，世代继续递增
        val lockedNonFinite = CameraOpticalFramingCraftContract.lockAeAf(
            normalizedX = Float.NaN,
            normalizedY = Float.NEGATIVE_INFINITY,
            currentState = lockedEdge,
        )
        assertTrue(lockedNonFinite.isLocked)
        assertEquals(0.5f, lockedNonFinite.normalizedX, 0.0001f)
        assertEquals(0.5f, lockedNonFinite.normalizedY, 0.0001f)
        assertEquals(2, lockedNonFinite.lockGeneration)

        // 3. 自动解锁判定：切镜 / 切画幅 / 收起相机 / 开启 MF 必须触发自动解锁；无变化时保持锁定
        assertFalse(
            CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = lockedNonFinite,
            ),
        )
        assertTrue(
            CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = lockedNonFinite,
                lensChanged = true,
            ),
        )
        assertTrue(
            CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = lockedNonFinite,
                aspectChanged = true,
            ),
        )
        assertTrue(
            CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = lockedNonFinite,
                cameraClosedOrCollapsed = true,
            ),
        )
        assertTrue(
            CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = lockedNonFinite,
                manualFocusEnabled = true,
            ),
        )

        // 4. 解除锁定与重复解锁幂等
        val unlocked = CameraOpticalFramingCraftContract.unlockAeAf(lockedNonFinite)
        assertFalse(unlocked.isLocked)
        assertEquals(
            CameraOpticalFramingCraftContract.TALKBACK_AE_AF_UNLOCKED,
            unlocked.talkBackAnnouncement,
        )
        assertFalse(
            CameraOpticalFramingCraftContract.shouldAutoUnlockOnLensOrModeChange(
                state = unlocked,
                lensChanged = true,
                aspectChanged = true,
                cameraClosedOrCollapsed = true,
            ),
        )
        val unlockedAgain = CameraOpticalFramingCraftContract.unlockAeAf(unlocked)
        assertFalse(unlockedAgain.isLocked)
        assertEquals("", unlockedAgain.talkBackAnnouncement)
    }

    @Test
    fun cameraHardwareSession_locksAndAutoUnlocksAeAfOnLensAspectManualFocusAndReset() {
        val session = CameraHardwareSession(initialHasPermission = true)
        assertFalse(session.opticalAeAfLockState.isLocked)

        val locked = session.lockAeAf(
            normalizedX = 0.01f,
            normalizedY = 0.99f,
            meteringPointFactory = null,
        )
        assertTrue(locked.isLocked)
        assertEquals(CameraOpticalFramingCraftContract.AE_AF_LOCK_ANCHOR_MIN, locked.normalizedX, 0.0001f)
        assertEquals(CameraOpticalFramingCraftContract.AE_AF_LOCK_ANCHOR_MAX, locked.normalizedY, 0.0001f)

        // 切换画幅自动干净解锁
        session.cycleProAspectRatio()
        assertFalse("切换 Pro 画幅后必须自动解除 AE/AF 锁定", session.opticalAeAfLockState.isLocked)

        // 重新锁定后切镜自动解锁
        session.lockAeAf(0.4f, 0.6f, meteringPointFactory = null)
        assertTrue(session.opticalAeAfLockState.isLocked)
        session.toggleLens()
        assertFalse("切换前后镜头后必须自动解除 AE/AF 锁定", session.opticalAeAfLockState.isLocked)

        // 重新锁定后进入手动对焦自动解锁
        session.lockAeAf(0.5f, 0.5f, meteringPointFactory = null)
        assertTrue(session.opticalAeAfLockState.isLocked)
        session.toggleManualMode()
        assertFalse("进入 MF 手动对焦后必须自动解除 AE/AF 锁定", session.opticalAeAfLockState.isLocked)
    }

    @Test
    fun vignetteStrengthAndAspectSwitchHapticPattern_areContinuousBoundedAndDistinct() {
        val v1x1 = CameraOpticalFramingCraftContract.aspectRatioVignetteStrength(CameraAspectRatio.RATIO_1_1)
        val v3x4 = CameraOpticalFramingCraftContract.aspectRatioVignetteStrength(CameraAspectRatio.RATIO_3_4)
        val v4x3 = CameraOpticalFramingCraftContract.aspectRatioVignetteStrength(CameraAspectRatio.RATIO_4_3)
        val v16x9 = CameraOpticalFramingCraftContract.aspectRatioVignetteStrength(CameraAspectRatio.RATIO_16_9)

        for (v in listOf(v1x1, v3x4, v4x3, v16x9)) {
            assertTrue(
                "暗角系数必须落在通透安全区间 [${CameraOpticalFramingCraftContract.MIN_VIGNETTE_STRENGTH}, ${CameraOpticalFramingCraftContract.MAX_VIGNETTE_STRENGTH}]",
                v in CameraOpticalFramingCraftContract.MIN_VIGNETTE_STRENGTH..CameraOpticalFramingCraftContract.MAX_VIGNETTE_STRENGTH,
            )
        }
        // 宽画幅 16:9 暗角低于 1:1 方幅，且单调平滑过渡
        assertTrue("1:1 >= 3:4 >= 4:3 >= 16:9 保持视觉通透度均衡", v1x1 >= v3x4 && v3x4 >= v4x3 && v4x3 > v16x9)
        assertTrue("相邻档位过渡连续无突变（差值 <= 0.03）", (v1x1 - v3x4) <= 0.03f && (v4x3 - v16x9) <= 0.03f)

        // 4 档画幅切换机械棘轮触觉参数合法且音量/速率处于克制区间
        val rates = mutableSetOf<Float>()
        for (ratio in CameraAspectRatio.entries) {
            val pattern = CameraOpticalFramingCraftContract.aspectSwitchHapticPattern(ratio)
            assertEquals(ratio, pattern.targetRatio)
            assertTrue(pattern.ratchetVelocityNormalized in 0.3f..0.9f)
            assertTrue(pattern.soundVolume in 0.4f..0.85f)
            assertTrue(pattern.soundRate in 0.9f..1.25f)
            assertTrue(pattern.detentDurationMs in 8L..20L)
            assertTrue(pattern.detentAmplitude in 80..220)
            rates += pattern.soundRate
        }
        assertEquals("4 档画幅应具备细微可辨识机械档位音高差", 4, rates.size)
    }

    @Test
    fun staticRedlineAudit_zeroPicoTextZeroFadePrimitivesZeroSettingsEntryAndFullWiring() {
        val projectRoot = locateProjectRoot()
        val auditedFiles = listOf(
            "app/src/main/java/com/lifecamera/app/ui/camera/CameraOpticalFramingCraftContract.kt",
            "app/src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt",
            "app/src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt",
            "app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt",
            "app/src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt",
            "app/src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt",
        )
        val forbiddenFadeTokens = listOf("fadeIn(", "fadeOut(", "Crossfade(")
        val forbiddenSettingsTokens = listOf("SettingsScreen", "CameraSettingsSheet", "openCameraSettings(")

        for (relPath in auditedFiles) {
            val file = File(projectRoot, relPath)
            assertTrue("源码文件应存在: $relPath", file.exists())
            val src = file.readText()
            for (token in forbiddenFadeTokens) {
                assertFalse("$relPath 严禁引入禁用淡入淡出原语 $token", src.contains(token))
            }
            for (token in forbiddenSettingsTokens) {
                assertFalse("$relPath 严禁引入设置页入口 $token", src.contains(token))
            }
        }

        // 严格守卫 Pico 蓝宝石取景框内零文字红线
        val picoSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt").readText()
        val sapphireFnStart = picoSrc.indexOf("internal fun PicoSapphireViewfinderOverlay(")
        assertTrue("应存在 PicoSapphireViewfinderOverlay", sapphireFnStart >= 0)
        assertFalse(
            "PicoSapphireViewfinderOverlay 严禁渲染任何 Text(",
            picoSrc.substring(sapphireFnStart).contains("Text("),
        )

        // 校验全链路真实接入：CameraX disableAutoCancel()、PiP 画幅安全区钳位、Pro 长按锁定与 0.5dp 双角标脉冲
        val sessionSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt").readText()
        assertTrue("CameraHardwareSession 必须调用 disableAutoCancel()", sessionSrc.contains("disableAutoCancel()"))
        assertTrue("CameraHardwareSession 必须提供 lockAeAf 入口", sessionSrc.contains("fun lockAeAf("))

        val pipSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt").readText()
        assertTrue("DualSecondaryPipWindow 必须接入 computePipBoundsForAspectRatio", pipSrc.contains("computePipBoundsForAspectRatio("))
        assertTrue("DualSecondaryPipWindow 必须接入 clampPipOffsetForNewAspect", pipSrc.contains("clampPipOffsetForNewAspect("))

        val reticleSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        assertTrue("OpticalFocusReticle 必须接入 AE_AF_LOCK_BADGE_LABEL", reticleSrc.contains("AE_AF_LOCK_BADGE_LABEL"))
        assertTrue("OpticalFocusReticle 必须接入 AE_AF_LOCK_DOUBLE_BRACKET_STROKE_DP", reticleSrc.contains("AE_AF_LOCK_DOUBLE_BRACKET_STROKE_DP"))

        val hostSrc = File(projectRoot, "app/src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue("DualFormCameraHost 必须接入 Pro 长按 onLongPress AE/AF 锁定", hostSrc.contains("onLongPress ="))
        assertTrue("DualFormCameraHost 必须接入 aspectSwitchHapticPattern", hostSrc.contains("aspectSwitchHapticPattern("))
    }

    private fun locateProjectRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return if (File(cwd, "app/src/main/java").exists()) cwd else cwd.parentFile ?: cwd
    }
}
