package com.lifecamera.app

import android.content.SharedPreferences
import androidx.compose.ui.unit.dp
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.AppSettings
import com.lifecamera.app.data.CaptureSceneMeta
import com.lifecamera.app.data.ContactSheetContract
import com.lifecamera.app.data.IdempotentResourceGuard
import com.lifecamera.app.data.ImageFeatureExtractor
import com.lifecamera.app.data.LocalAlbumPhoto
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MemoryRepository
import com.lifecamera.app.data.PersistedStore
import com.lifecamera.app.data.PhotoRarity
import com.lifecamera.app.data.PhotoRating
import com.lifecamera.app.data.PhotoRatingDimensions
import com.lifecamera.app.data.PhotoRatingEngine
import com.lifecamera.app.data.ResourceLifecycleController
import com.lifecamera.app.data.ResourceLifecyclePhase
import com.lifecamera.app.data.SceneVisualFeatures
import com.lifecamera.app.data.StructuredConcurrencyContract
import com.lifecamera.app.data.runCancellableCatching
import com.lifecamera.app.data.runSuspendCatching
import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.album.ContactSheetDrawerPhysics
import com.lifecamera.app.shaders.BrushedMetalShader
import com.lifecamera.app.shaders.CeramicShutterDomeShader
import com.lifecamera.app.shaders.CncChassisShader
import com.lifecamera.app.shaders.CncWellChamferShader
import com.lifecamera.app.shaders.DarkroomDevelopShader
import com.lifecamera.app.shaders.FlameAcrylicFlashCavityShader
import com.lifecamera.app.shaders.FocusGearRingShader
import com.lifecamera.app.shaders.FocusOpticalScaleContract
import com.lifecamera.app.shaders.KnurledCylinderWheelShader
import com.lifecamera.app.shaders.MachinedGraphiteCapShader
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.OpticalLensTransitionShader
import com.lifecamera.app.ui.camera.motion.CameraMotionTokens
import com.lifecamera.app.ui.components.RiveMechanicalState
import com.lifecamera.app.ui.components.computeTriggersToFire
import com.lifecamera.app.ui.layout.EdgeToEdgeInsetsContract
import com.lifecamera.app.ui.layout.NavigationBarMode
import com.lifecamera.app.ui.motion.LifeCameraMotion
import com.lifecamera.app.ui.state.LifeCameraRootState
import com.lifecamera.app.ui.state.LifeCameraUiStateContract
import com.lifecamera.app.ui.state.RootOverlayStage
import com.lifecamera.app.ui.state.RootUiEvent
import com.lifecamera.app.ui.theme.ContrastTypographyContract
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LifeCameraUnitTest {

    @Test
    fun persistedStoreDefaultsToEmptyWithZeroBuiltInSamples() {
        val store = PersistedStore()
        assertTrue(store.memories.isEmpty())
        assertTrue(store.settings.soundEnabled)
        assertTrue(store.settings.hapticsEnabled)
        assertTrue(store.settings.gyroEnabled)
    }

    @Test
    fun persistedStoreSerializationRoundTrip() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val original = PersistedStore(
            memories = listOf(
                MemoryRecord(
                    id = "m1",
                    photoPath = "/tmp/shot_1.jpg",
                    note = "夏日街角雪糕",
                    location = "北京",
                    timestampMillis = 1_735_300_000_000L,
                    rating = PhotoRating(
                        rarityKey = PhotoRarity.RARE.englishCode,
                        rateScore = 0.68f,
                        dimensions = PhotoRatingDimensions(0.72f, 0.70f, 0.65f, 0.64f),
                        comment = "光影层次明快，画面情绪干净自然。",
                        ratedAtMillis = 1_735_300_001_000L,
                    ),
                    sourceMediaUri = "content://media/external/images/media/42",
                )
            ),
            settings = AppSettings(soundEnabled = false, hapticsEnabled = true, gyroEnabled = false),
        )

        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<PersistedStore>(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun riveMechanicalTriggerDiffFiresOnlyIncrementedTriggers() {
        val initial = RiveMechanicalState(
            booleans = mapOf("isOpen" to false),
            numbers = mapOf("closure" to 0f),
            triggers = mapOf("stamp" to 1, "click" to 0),
        )
        assertEquals(
            listOf("stamp"),
            computeTriggersToFire(emptyMap(), initial.triggers),
        )
        // Re-evaluating with same counters should not re-fire
        assertTrue(
            computeTriggersToFire(initial.triggers, initial.triggers).isEmpty(),
        )
        // Incrementing only 'click' fires only 'click'
        val nextTriggers = mapOf("stamp" to 1, "click" to 1)
        assertEquals(
            listOf("click"),
            computeTriggersToFire(initial.triggers, nextTriggers),
        )
    }

    @Test
    fun proguardRulesProtectRiveAndStartupRuntime() {
        val proguard = File("proguard-rules.pro")
        assertTrue("proguard-rules.pro should exist", proguard.exists())
        val content = proguard.readText()
        assertTrue(content.contains("app.rive.runtime.kotlin.**"))
        assertTrue(content.contains("androidx.startup.Initializer"))
    }

    @Test
    fun dopamineMetalFinishesHaveDistinctShaderModeValues() {
        val allFinishes = MetalFinish.entries
        val distinctModes = allFinishes.map { it.modeValue }.toSet()
        assertEquals(allFinishes.size, distinctModes.size)
        assertTrue(allFinishes.contains(MetalFinish.CREAM_ANODIZED))
        assertTrue(allFinishes.contains(MetalFinish.KLEIN_COBALT))
        assertTrue(allFinishes.contains(MetalFinish.MINT_ENAMEL))
        assertTrue(allFinishes.contains(MetalFinish.SUNFLOWER_GOLD))
        assertTrue(allFinishes.contains(MetalFinish.ELECTRIC_ORANGE))
    }

    @Test
    fun lifeCameraMotionPhysicalConstantsMatchFrameMeasuredSpecs() {
        // 交互 A：快门与拍立得吐片
        assertEquals(0.58f, LifeCameraMotion.ShutterReleaseSpring.dampingRatio, 0.0001f)
        assertEquals(700f, LifeCameraMotion.ShutterReleaseSpring.stiffness, 0.0001f)
        assertEquals(0.78f, LifeCameraMotion.SlotOpenSpring.dampingRatio, 0.0001f)
        assertEquals(500f, LifeCameraMotion.SlotOpenSpring.stiffness, 0.0001f)
        assertEquals(0.62f, LifeCameraMotion.PrintDetachSpring.dampingRatio, 0.0001f)
        assertEquals(360f, LifeCameraMotion.PrintDetachSpring.stiffness, 0.0001f)
        assertEquals(60, LifeCameraMotion.ShutterBlackoutMs)
        assertEquals(1750, LifeCameraMotion.PrintFeedMs)
        assertEquals(0f, LifeCameraMotion.PrintFeedEasing.transform(0f), 0.001f)
        assertEquals(1f, LifeCameraMotion.PrintFeedEasing.transform(1f), 0.001f)
        assertTrue(LifeCameraMotion.PrintFeedEasing.transform(0.5f) > 0.5f)

        // 交互 B：首页叠卡与 3D 翻页
        assertEquals(100L, LifeCameraMotion.CardStaggerMs)
        assertEquals(0.64f, LifeCameraMotion.CardScaleSpring.dampingRatio, 0.0001f)
        assertEquals(320f, LifeCameraMotion.CardScaleSpring.stiffness, 0.0001f)
        assertEquals(0.68f, LifeCameraMotion.CardOffsetSpring.dampingRatio, 0.0001f)
        assertEquals(300f, LifeCameraMotion.CardOffsetSpring.stiffness, 0.0001f)
        assertEquals(0.60f, LifeCameraMotion.CardTiltSpring.dampingRatio, 0.0001f)
        assertEquals(280f, LifeCameraMotion.CardTiltSpring.stiffness, 0.0001f)
        assertEquals(0.88f, LifeCameraMotion.PageCurlCommitSpring.dampingRatio, 0.0001f)
        assertEquals(260f, LifeCameraMotion.PageCurlCommitSpring.stiffness, 0.0001f)
        assertEquals(0.76f, LifeCameraMotion.PageCurlCancelSpring.dampingRatio, 0.0001f)
        assertEquals(380f, LifeCameraMotion.PageCurlCancelSpring.stiffness, 0.0001f)

        // 交互 C：3D 金属徽章翻转与甩转
        assertEquals(0.68f, LifeCameraMotion.BadgeRevealSpinSpring.dampingRatio, 0.0001f)
        assertEquals(135f, LifeCameraMotion.BadgeRevealSpinSpring.stiffness, 0.0001f)
        assertEquals(0.78f, LifeCameraMotion.BadgeHeroScaleSpring.dampingRatio, 0.0001f)
        assertEquals(240f, LifeCameraMotion.BadgeHeroScaleSpring.stiffness, 0.0001f)
        assertEquals(0.64f, LifeCameraMotion.BadgeFlingSnapSpring.dampingRatio, 0.0001f)
        assertEquals(180f, LifeCameraMotion.BadgeFlingSnapSpring.stiffness, 0.0001f)
    }

    @Test
    fun badgeMagneticAngleSnappingAndBackFaceDetectionWorkAcrossFullRotations() {
        assertEquals(0f, LifeCameraMotion.snapBadgeAngleToNearestFace(18f), 0.001f)
        assertEquals(0f, LifeCameraMotion.snapBadgeAngleToNearestFace(-42f), 0.001f)
        assertEquals(180f, LifeCameraMotion.snapBadgeAngleToNearestFace(112f), 0.001f)
        assertEquals(180f, LifeCameraMotion.snapBadgeAngleToNearestFace(245f), 0.001f)
        assertEquals(360f, LifeCameraMotion.snapBadgeAngleToNearestFace(355f), 0.001f)
        assertEquals(360f, LifeCameraMotion.snapBadgeAngleToNearestFace(366f), 0.001f)
        assertEquals(-180f, LifeCameraMotion.snapBadgeAngleToNearestFace(-135f), 0.001f)
        assertEquals(540f, LifeCameraMotion.snapBadgeAngleToNearestFace(510f), 0.001f)

        assertFalse(LifeCameraMotion.isBadgeBackFaceVisible(0f))
        assertFalse(LifeCameraMotion.isBadgeBackFaceVisible(360f))
        assertFalse(LifeCameraMotion.isBadgeBackFaceVisible(89f))
        assertTrue(LifeCameraMotion.isBadgeBackFaceVisible(91f))
        assertTrue(LifeCameraMotion.isBadgeBackFaceVisible(180f))
        assertTrue(LifeCameraMotion.isBadgeBackFaceVisible(-180f))
        assertFalse(LifeCameraMotion.isBadgeBackFaceVisible(271f))
    }

    @Test
    fun badgeOvershootSweepBoostPeaksAt364DegAndZeroesOutsideWindow() {
        assertEquals(0f, LifeCameraMotion.computeBadgeSweepBoost(350f), 0.0001f)
        assertEquals(0f, LifeCameraMotion.computeBadgeSweepBoost(370f), 0.0001f)
        val peak = LifeCameraMotion.computeBadgeSweepBoost(364f)
        assertEquals(1.0f, peak, 0.0001f)
        val edge = LifeCameraMotion.computeBadgeSweepBoost(358.5f)
        assertTrue("过冲窗口内应具有平滑高斯上升值", edge in 0.30f..0.45f)
    }

    @Test
    fun pageCurlCommitThresholdAndDynamicRadiusFollowSpec() {
        assertFalse(LifeCameraMotion.shouldCommitPageCurl(progress = 0.25f, velocityDpPerSec = 500f))
        assertTrue(LifeCameraMotion.shouldCommitPageCurl(progress = 0.36f, velocityDpPerSec = 100f))
        assertTrue(LifeCameraMotion.shouldCommitPageCurl(progress = 0.12f, velocityDpPerSec = 950f))

        // 水平拖拽（originY = 0.5）基准半径 0.11 * width
        assertEquals(110f, LifeCameraMotion.computeDynamicCurlRadius(1000f, originY = 0.5f, progress = 0.4f), 0.5f)
        // 对角拖角（originY = 1.0）随进度从 0.13 线性收紧至 0.08
        assertEquals(130f, LifeCameraMotion.computeDynamicCurlRadius(1000f, originY = 1.0f, progress = 0.0f), 0.5f)
        assertEquals(80f, LifeCameraMotion.computeDynamicCurlRadius(1000f, originY = 1.0f, progress = 1.0f), 0.5f)
    }

    @Test
    fun dualFormCameraStateMachineStepsBackSequentially() {
        assertEquals(
            com.lifecamera.app.ui.camera.CameraFormMode.PICO_PORTABLE,
            com.lifecamera.app.ui.camera.CameraHardwareSession.stepBackMode(
                com.lifecamera.app.ui.camera.CameraFormMode.PRO_FULLSCREEN
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.CameraFormMode.CLOSED,
            com.lifecamera.app.ui.camera.CameraHardwareSession.stepBackMode(
                com.lifecamera.app.ui.camera.CameraFormMode.PICO_PORTABLE
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.CameraFormMode.CLOSED,
            com.lifecamera.app.ui.camera.CameraHardwareSession.stepBackMode(
                com.lifecamera.app.ui.camera.CameraFormMode.CLOSED
            ),
        )
    }

    @Test
    fun cameraHardwareSessionPersistsParamsAndFormatsPurePhotoStamp() {
        val session = com.lifecamera.app.ui.camera.CameraHardwareSession(initialHasPermission = true)

        // 默认态：1× (35MM)、CLASSIC、闪光灯关、自动模式、后置镜头
        assertEquals("1×", session.currentZoomLabel())
        assertEquals(35, session.equivalentFocalLengthMm())
        assertEquals(com.lifecamera.app.ui.camera.FilmStyle.CLASSIC, session.currentStyle)
        assertFalse(session.flashEnabled)
        assertFalse(session.isManualMode)
        assertFalse(session.useFrontCamera)

        // 焦段档位切换：1× -> 2× -> 5× -> 0.5×
        session.cycleZoomPreset(1)
        assertEquals("2×", session.currentZoomLabel())
        assertEquals(50, session.equivalentFocalLengthMm())

        session.cycleZoomPreset(1)
        assertEquals("5×", session.currentZoomLabel())
        assertEquals(85, session.equivalentFocalLengthMm())

        session.cycleZoomPreset(1)
        assertEquals("0.5×", session.currentZoomLabel())
        assertEquals(18, session.equivalentFocalLengthMm())

        // 切回 1× 并验证纯摄影日期钢印格式
        session.cycleZoomPreset(1)
        val stamp = session.formatPhotoStamp(1_798_444_800_000L) // 2026-12-28 UTC
        assertTrue("钢印应包含日期与 35MM 焦段: $stamp", stamp.endsWith(" · 35MM"))

        // 切换胶片风格（CLASSIC -> WES -> FUJI -> B&W -> CLASSIC）
        session.stepStyle(1)
        assertEquals(com.lifecamera.app.ui.camera.FilmStyle.WES, session.currentStyle)
        assertTrue(session.formatPhotoStamp(1_798_444_800_000L).endsWith(" · 35MM · WES"))
        session.stepStyle(2)
        assertEquals(com.lifecamera.app.ui.camera.FilmStyle.BW, session.currentStyle)
        session.stepStyle(1)
        assertEquals(com.lifecamera.app.ui.camera.FilmStyle.CLASSIC, session.currentStyle)

        // 单活 Surface 门控与连拍保护
        session.updateActiveOwner(com.lifecamera.app.ui.camera.CameraSurfaceOwner.PICO)
        assertEquals(com.lifecamera.app.ui.camera.CameraSurfaceOwner.PICO, session.activeSurfaceOwner)
        session.updateActiveOwner(com.lifecamera.app.ui.camera.CameraSurfaceOwner.PRO)
        assertEquals(com.lifecamera.app.ui.camera.CameraSurfaceOwner.PRO, session.activeSurfaceOwner)

        assertTrue(session.tryBeginCapture())
        assertFalse("连拍保护应阻止并发拍照", session.tryBeginCapture())
        session.finishCapture()
        assertTrue(session.tryBeginCapture())
        session.finishCapture()

        // 第二阶段：单活 SHARED 共享取景器与手动对焦归一化钳位
        session.updateActiveOwner(com.lifecamera.app.ui.camera.CameraSurfaceOwner.SHARED)
        assertEquals(com.lifecamera.app.ui.camera.CameraSurfaceOwner.SHARED, session.activeSurfaceOwner)
        session.updateManualFocus(-0.4f)
        assertEquals(0f, session.manualFocusNormalized, 0.0001f)
        session.updateManualFocus(1.6f)
        assertEquals(1f, session.manualFocusNormalized, 0.0001f)
        session.updateManualFocus(0.42f)
        assertEquals(0.42f, session.manualFocusNormalized, 0.0001f)
    }

    @Test
    fun cameraMotionTokensMatchMeasuredPhase2SpringSpecs() {
        // Pico 进出场
        assertEquals(0.78f, CameraMotionTokens.PicoEntrySpring.dampingRatio, 0.0001f)
        assertEquals(340f, CameraMotionTokens.PicoEntrySpring.stiffness, 0.0001f)
        assertEquals(0.88f, CameraMotionTokens.PicoRetractSpring.dampingRatio, 0.0001f)
        assertEquals(780f, CameraMotionTokens.PicoRetractSpring.stiffness, 0.0001f)
        assertEquals(0.66f, CameraMotionTokens.PicoControlsPopSpring.dampingRatio, 0.0001f)
        assertEquals(560f, CameraMotionTokens.PicoControlsPopSpring.stiffness, 0.0001f)
        assertEquals(0.90f, CameraMotionTokens.PicoShutterPressSpring.dampingRatio, 0.0001f)
        assertEquals(1800f, CameraMotionTokens.PicoShutterPressSpring.stiffness, 0.0001f)
        assertEquals(0.58f, CameraMotionTokens.PicoShutterReboundSpring.dampingRatio, 0.0001f)
        assertEquals(900f, CameraMotionTokens.PicoShutterReboundSpring.stiffness, 0.0001f)
        assertEquals(0.62f, CameraMotionTokens.PolaroidReleaseSnapSpring.dampingRatio, 0.0001f)
        assertEquals(520f, CameraMotionTokens.PolaroidReleaseSnapSpring.stiffness, 0.0001f)

        // Pico ↔ (Not Boring) 连续实体形变
        assertEquals(0.78f, CameraMotionTokens.DualMorphExpandSpring.dampingRatio, 0.0001f)
        assertEquals(360f, CameraMotionTokens.DualMorphExpandSpring.stiffness, 0.0001f)
        assertEquals(0.82f, CameraMotionTokens.DualMorphCollapseSpring.dampingRatio, 0.0001f)
        assertEquals(440f, CameraMotionTokens.DualMorphCollapseSpring.stiffness, 0.0001f)
        assertEquals(0.72f, CameraMotionTokens.ProDeckSeatSpring.dampingRatio, 0.0001f)
        assertEquals(540f, CameraMotionTokens.ProDeckSeatSpring.stiffness, 0.0001f)

        // (Not Boring) Camera 逐控件弹簧
        assertEquals(0.72f, CameraMotionTokens.WheelDetentSnapSpring.dampingRatio, 0.0001f)
        assertEquals(700f, CameraMotionTokens.WheelDetentSnapSpring.stiffness, 0.0001f)
        assertEquals(0.68f, CameraMotionTokens.FlashToggleThrowSpring.dampingRatio, 0.0001f)
        assertEquals(950f, CameraMotionTokens.FlashToggleThrowSpring.stiffness, 0.0001f)
        assertEquals(0.70f, CameraMotionTokens.ZoomTrackSlideSpring.dampingRatio, 0.0001f)
        assertEquals(850f, CameraMotionTokens.ZoomTrackSlideSpring.stiffness, 0.0001f)
        assertEquals(0.62f, CameraMotionTokens.OpticalLensBounceSpring.dampingRatio, 0.0001f)
        assertEquals(600f, CameraMotionTokens.OpticalLensBounceSpring.stiffness, 0.0001f)
        assertEquals(0.92f, CameraMotionTokens.ProShutterPressSpring.dampingRatio, 0.0001f)
        assertEquals(1600f, CameraMotionTokens.ProShutterPressSpring.stiffness, 0.0001f)
        assertEquals(0.56f, CameraMotionTokens.ProShutterReboundSpring.dampingRatio, 0.0001f)
        assertEquals(880f, CameraMotionTokens.ProShutterReboundSpring.stiffness, 0.0001f)
        assertEquals(0.65f, CameraMotionTokens.FocusRingScaleSpring.dampingRatio, 0.0001f)
        assertEquals(800f, CameraMotionTokens.FocusRingScaleSpring.stiffness, 0.0001f)
        assertEquals(0.75f, CameraMotionTokens.FocusRingToothExtrudeSpring.dampingRatio, 0.0001f)
        assertEquals(900f, CameraMotionTokens.FocusRingToothExtrudeSpring.stiffness, 0.0001f)

        // 缓动边界值
        assertEquals(0f, CameraMotionTokens.PolaroidMotorFeedEasing.transform(0f), 0.001f)
        assertEquals(1f, CameraMotionTokens.PolaroidMotorFeedEasing.transform(1f), 0.001f)
        assertEquals(0f, CameraMotionTokens.HudSnapInEasing.transform(0f), 0.001f)
        assertEquals(1f, CameraMotionTokens.HudSnapInEasing.transform(1f), 0.001f)
        assertEquals(0f, CameraMotionTokens.HudFadeOutEasing.transform(0f), 0.001f)
        assertEquals(1f, CameraMotionTokens.HudFadeOutEasing.transform(1f), 0.001f)
    }

    @Test
    fun dualMorphSegmentAndShutterFlipMathAreContinuousAndReversible() {
        // 朱红壳体上下对开 [0, 0.72]
        assertEquals(0f, CameraMotionTokens.clamshellSplitProgress(0f), 0.0001f)
        assertEquals(0.5f, CameraMotionTokens.clamshellSplitProgress(0.36f), 0.001f)
        assertEquals(1f, CameraMotionTokens.clamshellSplitProgress(0.72f), 0.0001f)
        assertEquals(1f, CameraMotionTokens.clamshellSplitProgress(1f), 0.0001f)

        // 快门位移 [0.05, 0.85]
        assertEquals(0f, CameraMotionTokens.shutterMorphProgress(0.02f), 0.0001f)
        assertEquals(0.5f, CameraMotionTokens.shutterMorphProgress(0.45f), 0.001f)
        assertEquals(1f, CameraMotionTokens.shutterMorphProgress(0.85f), 0.0001f)

        // 快门 180° 翻转 [0.15, 0.75]，过 0.45f（90°）翻出陶瓷白背面
        assertEquals(0f, CameraMotionTokens.shutterFlipAngleDeg(0.15f), 0.001f)
        assertEquals(90f, CameraMotionTokens.shutterFlipAngleDeg(0.45f), 0.001f)
        assertEquals(180f, CameraMotionTokens.shutterFlipAngleDeg(0.75f), 0.001f)
        assertFalse(CameraMotionTokens.isProShutterBackVisible(0.44f))
        assertTrue(CameraMotionTokens.isProShutterBackVisible(0.45f))
        assertTrue(CameraMotionTokens.isProShutterBackVisible(0.90f))

        // 机械卡扣双向越界检测
        assertTrue(CameraMotionTokens.didCrossThreshold(0.42f, 0.46f, 0.45f))
        assertTrue(CameraMotionTokens.didCrossThreshold(0.48f, 0.43f, 0.45f))
        assertFalse(CameraMotionTokens.didCrossThreshold(0.20f, 0.40f, 0.45f))
        assertFalse(CameraMotionTokens.didCrossThreshold(0.50f, 0.80f, 0.45f))
    }

    @Test
    fun wheelDetentSnapZoomSquashFocusRingAndPolaroidMathFollowSpec() {
        // 滚轮棘轮吸附与档位索引
        val step = CameraMotionTokens.PURPLE_WHEEL_DETENT_RAD
        assertEquals(0, CameraMotionTokens.wheelAngleToDetentIndex(step * 0.3f, step))
        assertEquals(1, CameraMotionTokens.wheelAngleToDetentIndex(step * 0.6f, step))
        assertEquals(-2, CameraMotionTokens.wheelAngleToDetentIndex(-step * 1.8f, step))
        assertEquals(step * 2f, CameraMotionTokens.snapWheelAngleToDetent(step * 2.35f, step), 0.0001f)
        assertEquals(-step, CameraMotionTokens.snapWheelAngleToDetent(-step * 0.7f, step), 0.0001f)

        // 焦段滑帽速度挤压形变（scaleX = 1 - 0.04*v, scaleY = 1 + 0.04*v）
        val (sxIdle, syIdle) = CameraMotionTokens.computeZoomSquashScale(0f)
        assertEquals(1f, sxIdle, 0.0001f)
        assertEquals(1f, syIdle, 0.0001f)
        val (sxFast, syFast) = CameraMotionTokens.computeZoomSquashScale(1.0f)
        assertEquals(0.96f, sxFast, 0.0001f)
        assertEquals(1.04f, syFast, 0.0001f)

        // 3D 珊瑚红对焦环弧度 → 1.4m — ∞ 映射
        assertEquals(0f, CameraMotionTokens.focusAngleToDistanceNormalized(-0.5f), 0.0001f)
        assertEquals(0.5f, CameraMotionTokens.focusAngleToDistanceNormalized((2.0 * Math.PI / 3.0).toFloat()), 0.001f)
        assertEquals(1f, CameraMotionTokens.focusAngleToDistanceNormalized((4.0 * Math.PI / 3.0).toFloat()), 0.001f)
        assertEquals("1.4m", CameraMotionTokens.formatFocusDistanceLabel(0f))
        assertEquals("∞", CameraMotionTokens.formatFocusDistanceLabel(1f))

        // 拍立得 3D 梯形透视卷曲角：16° → 6°
        assertEquals(16f, CameraMotionTokens.polaroidFeedRotationX(0f), 0.001f)
        assertEquals(11f, CameraMotionTokens.polaroidFeedRotationX(0.5f), 0.001f)
        assertEquals(6f, CameraMotionTokens.polaroidFeedRotationX(1f), 0.001f)
    }

    @Test
    fun phase2CameraAgslShadersFollowUniformAndGeometryContracts() {
        val wheelSrc = KnurledCylinderWheelShader.SOURCE
        assertTrue(wheelSrc.contains("uniform float2 uResolution;"))
        assertTrue(wheelSrc.contains("uniform float uWheelAngleRad;"))
        assertTrue(wheelSrc.contains("uniform float uOrientation;"))
        assertTrue(wheelSrc.contains("uniform float uRibCount;"))
        assertTrue(wheelSrc.contains("uniform float uRecessDepth;"))
        assertTrue(wheelSrc.contains("uniform float uAmbientGlow;"))
        assertTrue(wheelSrc.contains("uniform float3 uColorRidge;"))
        assertTrue(wheelSrc.contains("uniform float3 uColorMid;"))
        assertTrue(wheelSrc.contains("uniform float3 uColorValley;"))
        assertTrue(wheelSrc.contains("asin(clampedAxis)"))
        assertTrue(wheelSrc.contains("cos(theta)"))
        assertTrue(wheelSrc.contains("* uRibCount * 2.0"))
        assertTrue(wheelSrc.contains("half4 main(float2"))

        val ringSrc = FocusGearRingShader.SOURCE
        assertTrue(ringSrc.contains("uniform float2 uResolution;"))
        assertTrue(ringSrc.contains("uniform float uRingAngleRad;"))
        assertTrue(ringSrc.contains("uniform float uToothExtrusion;"))
        assertTrue(ringSrc.contains("uniform float uRingScale;"))
        assertTrue(ringSrc.contains("* 24.0"))
        assertTrue(ringSrc.contains("half4 main(float2"))
    }

    @Test
    fun dualFormLayoutMetricsAlignPicoRowCoaxiallyAndKeepProTopDeckClear() {
        val configs = listOf(
            // Android 15 1080x2400 (420dpi, 带打孔状态栏)
            Triple(411.4f.dp to 914.3f.dp, 52.dp, 24.dp),
            // 标准 1080x2400 (480dpi)
            Triple(360.dp to 800.dp, 32.dp, 24.dp),
            // 紧凑 9:16 屏幕
            Triple(360.dp to 640.dp, 24.dp, 16.dp),
        )

        for ((sizePair, statusBarTop, navBarBottom) in configs) {
            val (screenW, screenH) = sizePair
            val m = com.lifecamera.app.ui.camera.computeDualFormLayoutMetrics(
                screenW = screenW,
                screenH = screenH,
                statusBarTopDp = statusBarTop,
                navBarBottomDp = navBarBottom,
            )

            // 1. 底部锚定 Pico 机身高度由 PicoChassisLayoutContract 精密计算，绝不超出 78% H
            val picoHeightRatio = m.picoBodyHeightDp.value / screenH.value
            assertTrue("底部锚定 Pico 机身高度占比应在 0.38..0.78，实际=$picoHeightRatio", picoHeightRatio in 0.38f..0.78f)

            // 2. Pico 三联按钮中心 Y 严格同轴共线（0dp 偏差），快门 48..58dp，左右功能键 34..42dp
            val sideButtonRowCenterY = m.picoChassisTopYDp + m.picoControlRowTopYDp + m.picoShutterDiameterDp * 0.5f
            assertEquals(m.picoShutterCenterYDp.value, sideButtonRowCenterY.value, 0.001f)
            assertTrue("迷你 Pico 快门直径应在 48..58dp，实际=${m.picoShutterDiameterDp}", m.picoShutterDiameterDp.value in 48f..58f)
            assertTrue("迷你 Pico 左右键直径应在 34..42dp，实际=${m.picoSideButtonDiameterDp}", m.picoSideButtonDiameterDp.value in 34f..42f)

            // 3. Pico 顶部紧贴底部机身内的顶拉手与铭牌栏（不贴状态栏），内活体玻璃严格锁定 1:1 正方形且四周均匀光学黑边，与 CNC 控台零重叠
            assertTrue("Pico 顶部内边距应包含拉手与铭牌高度 (>= 40dp)，实际=${m.picoTopPaddingDp}", m.picoTopPaddingDp >= 40.dp)
            assertTrue(
                "1:1 取景框底沿与 CNC 控台顶沿必须保持 >= 12dp 呼吸间距",
                m.picoControlWellTopDp - (m.picoTopPaddingDp + m.picoOuterBezelHeightDp) >= 12.dp - 0.01.dp,
            )
            assertEquals(
                "Pico 内玻璃必须严格 1:1 正方形",
                m.picoInnerGlassWidthDp.value,
                m.picoInnerGlassHeightDp.value,
                0.01f,
            )
            val bezelTotal = m.picoOuterBezelWidthDp.value - m.picoInnerGlassWidthDp.value
            assertTrue(
                "Pico 外黑框必须保持四周均匀 8..12dp 光学黑边（双边 16..24dp），实际=$bezelTotal",
                bezelTotal in 15.9f..24.1f,
            )
            assertEquals(
                "Pico 外黑框必须严格 1:1 正方形",
                m.picoOuterBezelWidthDp.value,
                m.picoOuterBezelHeightDp.value,
                0.01f,
            )
            assertTrue("迷你 Pico 内玻璃高度应 >= 96dp，实际=${m.picoInnerGlassHeightDp}", m.picoInnerGlassHeightDp >= 96.dp)
            assertEquals(
                "Pro 取景器必须严格 3:4 比例",
                com.lifecamera.app.camera.ViewfinderAspectContract.PRO_ASPECT_RATIO,
                m.proViewfinderActualWidthDp.value / m.proViewfinderHeightDp.value,
                0.005f,
            )

            // 4. Pro 顶部操控甲板底沿与 3:4 取景框顶沿恒定保留 12-16dp 黑曜石呼吸缝隙
            val topGap = (m.proViewfinderTopDp - m.proTopDeckBottomYDp).value
            assertTrue("顶部控件与取景框缝隙应在 12..16dp 内，实际=$topGap", topGap in 12f..16f)

            // 5. Pro 紫色 3D 滚轮饱满高度（82-92dp）与陶瓷白快门直径（39-41% W，上限 164dp）
            assertTrue(m.proPurpleWheelHeightDp.value in 82f..92f)
            assertTrue(m.proShutterDiameterDp.value <= 164f)
            assertEquals(
                (screenW.value * 0.40f).coerceIn(124f, 164f),
                m.proShutterDiameterDp.value,
                0.01f,
            )
        }
    }

    @Test
    fun cncHardwareAgslShaderSuiteFollowsProductionContracts() {
        val chassisSrc = CncChassisShader.SOURCE
        assertTrue(chassisSrc.contains("uniform float2 uResolution;"))
        assertTrue(chassisSrc.contains("uniform float4 uAmberWellRect;"))
        assertTrue(chassisSrc.contains("uniform float uAmberGlowIntensity;"))
        assertTrue(chassisSrc.contains("half4 main(float2"))
        assertTrue(chassisSrc.contains("beadGrain"))
        assertTrue(chassisSrc.contains("castShadow"))

        val wellSrc = CncWellChamferShader.SOURCE
        assertTrue(wellSrc.contains("uniform float2 uResolution;"))
        assertTrue(wellSrc.contains("uniform float uCornerRadius;"))
        assertTrue(wellSrc.contains("uniform float uDepth;"))
        assertTrue(wellSrc.contains("uniform float uWarmBounce;"))
        assertTrue(wellSrc.contains("half4 main(float2"))
        assertTrue(wellSrc.contains("sdRoundBox"))
        assertTrue(wellSrc.contains("premulRgb"))

        val wheelV2Src = KnurledCylinderWheelShader.SOURCE
        assertTrue(wheelV2Src.contains("cylZ"))
        assertTrue(wheelV2Src.contains("barrelCrownHalf"))
        assertTrue(wheelV2Src.contains("fluteMask"))
        assertTrue(wheelV2Src.contains("trapRib"))
        assertTrue(wheelV2Src.contains("serrationAmp"))
        assertTrue(wheelV2Src.contains("goldRim"))
        assertTrue(wheelV2Src.contains("premulRgb"))

        val graphiteSrc = MachinedGraphiteCapShader.SOURCE
        assertTrue(graphiteSrc.contains("uniform float2 uResolution;"))
        assertTrue(graphiteSrc.contains("uniform float uPressed;"))
        assertTrue(graphiteSrc.contains("uniform float uHighlighted;"))
        assertTrue(graphiteSrc.contains("latheRings"))
        assertTrue(graphiteSrc.contains("premulRgb"))
        assertTrue(graphiteSrc.contains("half4 main(float2"))

        val flashSrc = FlameAcrylicFlashCavityShader.SOURCE
        assertTrue(flashSrc.contains("uniform float2 uResolution;"))
        assertTrue(flashSrc.contains("uniform float uFlashOnProgress;"))
        assertTrue(flashSrc.contains("uniform float uPuckCenterY;"))
        assertTrue(flashSrc.contains("castShadow"))
        assertTrue(flashSrc.contains("premulRgb"))
        assertTrue(flashSrc.contains("half4 main(float2"))

        val ceramicSrc = CeramicShutterDomeShader.SOURCE
        assertTrue(ceramicSrc.contains("uniform float2 uResolution;"))
        assertTrue(ceramicSrc.contains("uniform float uPressed;"))
        assertTrue(ceramicSrc.contains("ceramicHighlight"))
        assertTrue(ceramicSrc.contains("amberBounceFacing"))
        assertTrue(ceramicSrc.contains("premulRgb"))
        assertTrue(ceramicSrc.contains("half4 main(float2"))

        // Android 13+ AGSL 生产红线：严禁使用 dFdx / dFdy
        val cncSuite = listOf(chassisSrc, wellSrc, wheelV2Src, graphiteSrc, flashSrc, ceramicSrc)
        for (src in cncSuite) {
            assertFalse("AGSL 生产着色器严禁 dFdx", src.contains("dFdx"))
            assertFalse("AGSL 生产着色器严禁 dFdy", src.contains("dFdy"))
        }
    }

    @Test
    fun memoryRecordTitleAndEditorialLayoutSerializationIsBackwardCompatible() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        // 1. 兼容旧版 JSON（缺少 title 与 editorialLayout 字段）
        val legacyJson = """
            {
              "id": "legacy_1",
              "photoPath": "/tmp/legacy.jpg",
              "note": "秋日银杏大道",
              "location": "北京",
              "timestampMillis": 1735300000000,
              "badgeId": "exp_001_first_steps",
              "stampText": "2026.12.28 · 35MM"
            }
        """.trimIndent()
        val decodedLegacy = json.decodeFromString<MemoryRecord>(legacyJson)
        assertEquals("", decodedLegacy.title)
        assertEquals(MemoryRecord.EDITORIAL_LAYOUT_HORIZONTAL, decodedLegacy.editorialLayout)
        assertEquals("秋日银杏大道", decodedLegacy.note)

        // 2. 新版横/竖排字段与题名往返序列化
        val verticalRecord = decodedLegacy.copy(
            title = "秋窗微澜",
            editorialLayout = MemoryRecord.EDITORIAL_LAYOUT_VERTICAL,
        )
        val encoded = json.encodeToString(verticalRecord)
        val decoded = json.decodeFromString<MemoryRecord>(encoded)
        assertEquals("秋窗微澜", decoded.title)
        assertEquals(MemoryRecord.EDITORIAL_LAYOUT_VERTICAL, decoded.editorialLayout)
        assertEquals(verticalRecord, decoded)
    }

    @Test
    fun memoryRepositoryUpdateMemoryPersistsEditedFieldsAndPreservesOrder() {
        val fakePrefs = InMemorySharedPreferences()
        val repo = MemoryRepository(fakePrefs)

        val first = MemoryRecord(
            id = "exhibit_1",
            photoPath = "/tmp/e1.jpg",
            note = "",
            location = "",
            timestampMillis = 1_798_444_800_000L,
            stampText = "2026.12.28 · 35MM",
        )
        val second = MemoryRecord(
            id = "exhibit_2",
            photoPath = "/tmp/e2.jpg",
            note = "",
            location = "",
            timestampMillis = 1_798_445_800_000L,
            stampText = "2026.12.29 · 50MM · FUJI",
        )

        repo.addMemory(first)
        repo.addMemory(second)

        // 更新第一条展品的题名、手记、落款与竖排偏好
        val editedFirst = first.copy(
            title = "冬日暖阳",
            note = "午后三点，窗棂投下细长的光影。",
            stampText = "2026.12.28 · 35MM · WES",
            editorialLayout = MemoryRecord.EDITORIAL_LAYOUT_VERTICAL,
        )
        val updatedStore = repo.updateMemory(editedFirst)

        // 验证列表顺序保持不变（second 在前，first 在后）且内容即时落盘
        assertEquals(2, updatedStore.memories.size)
        assertEquals("exhibit_2", updatedStore.memories[0].id)
        assertEquals("exhibit_1", updatedStore.memories[1].id)
        assertEquals("冬日暖阳", updatedStore.memories[1].title)
        assertEquals("午后三点，窗棂投下细长的光影。", updatedStore.memories[1].note)
        assertEquals("2026.12.28 · 35MM · WES", updatedStore.memories[1].stampText)
        assertEquals(MemoryRecord.EDITORIAL_LAYOUT_VERTICAL, updatedStore.memories[1].editorialLayout)

        // 重新从磁盘反序列化验证持久化生效
        val reloaded = repo.load()
        assertEquals(updatedStore, reloaded)
    }

    @Test
    fun photoRaritySevenTiersFollowRestrainedDarkroomMineralPaletteAndSpecs() {
        val tiers = PhotoRarity.entries
        assertEquals(7, tiers.size)
        assertEquals(
            listOf(
                PhotoRarity.COMMON,
                PhotoRarity.UNCOMMON,
                PhotoRarity.RARE,
                PhotoRarity.ARTIFACT,
                PhotoRarity.EPIC,
                PhotoRarity.LEGENDARY,
                PhotoRarity.MYTHIC,
            ),
            tiers,
        )

        // 段数 1..7、门槛严格递增、微标点 3..4dp、背光强度 <= 0.17f
        for (i in tiers.indices) {
            val tier = tiers[i]
            assertEquals(i + 1, tier.tierIndex)
            assertTrue("微标点尺寸应在 3..4dp: ${tier.dotDiameterDp}", tier.dotDiameterDp in 3.0f..4.0f)
            assertTrue("背光强度必须极克制 <= 0.17f: ${tier.ambientGlowAlpha}", tier.ambientGlowAlpha <= 0.17f)
            if (i < tiers.lastIndex) {
                assertTrue(
                    "${tiers[i]} 门槛应严格低于 ${tiers[i + 1]}",
                    tiers[i].minRateScore < tiers[i + 1].minRateScore,
                )
            }
        }
        assertTrue("神器应使用极细菱形微标点", PhotoRarity.ARTIFACT.isDiamondDot)
        assertFalse(PhotoRarity.COMMON.isDiamondDot)
        assertEquals(0f, PhotoRarity.COMMON.innerLinerWidthDp, 0.0001f)
        assertEquals(0.60f, PhotoRarity.UNCOMMON.innerLinerWidthDp, 0.0001f)
        assertEquals(1.0f, PhotoRarity.LEGENDARY.innerLinerWidthDp, 0.0001f)
        assertEquals(1.0f, PhotoRarity.MYTHIC.innerLinerWidthDp, 0.0001f)
        assertEquals(6.0f, PhotoRarity.LEGENDARY.sweepCycleSeconds, 0.0001f)
        assertEquals(8.0f, PhotoRarity.MYTHIC.sweepCycleSeconds, 0.0001f)
        assertTrue(PhotoRarity.MYTHIC.prismColors.size >= 4)

        // 分数映射覆盖全部 7 级
        assertEquals(PhotoRarity.COMMON, PhotoRarity.fromRateScore(0.20f))
        assertEquals(PhotoRarity.UNCOMMON, PhotoRarity.fromRateScore(0.45f))
        assertEquals(PhotoRarity.RARE, PhotoRarity.fromRateScore(0.58f))
        assertEquals(PhotoRarity.ARTIFACT, PhotoRarity.fromRateScore(0.70f))
        assertEquals(PhotoRarity.EPIC, PhotoRarity.fromRateScore(0.80f))
        assertEquals(PhotoRarity.LEGENDARY, PhotoRarity.fromRateScore(0.88f))
        assertEquals(PhotoRarity.MYTHIC, PhotoRarity.fromRateScore(0.95f))

        // 键值反查与空键回退
        assertEquals(PhotoRarity.MYTHIC, PhotoRarity.fromKey("mythic"))
        assertEquals(PhotoRarity.LEGENDARY, PhotoRarity.fromKey("LEGENDARY"))
        assertEquals(PhotoRarity.COMMON, PhotoRarity.fromKey(null))
    }

    @Test
    fun photoRatingEngineComputesFourDimensionsSevenTiersAndFreshCritique() {
        val noonMeta = CaptureSceneMeta(hourOfDay = 13, zoomRatio = 1f, filmStyleCode = "CLASSIC")

        // 1. 纯灰平墙 → COMMON，4 维指标严格落于 [0, 1]
        val flatGrayPixels = IntArray(64 * 64) { 0xFF8A8A8A.toInt() }
        val flatFeatures = ImageFeatureExtractor.extractFromArgb(flatGrayPixels, 64, 64)
        val flatRating = PhotoRatingEngine.rate(flatFeatures, noonMeta, ratedAtMillis = 1000L)
        assertEquals(PhotoRarity.COMMON, flatRating.resolvedRarity())
        assertTrue(flatRating.rateScore in 0f..1f)
        assertTrue(flatRating.dimensions.composition in 0f..1f)
        assertTrue(flatRating.dimensions.lighting in 0f..1f)
        assertTrue(flatRating.dimensions.mood in 0f..1f)
        assertTrue(flatRating.dimensions.narrative in 0f..1f)

        // 2. 日照金山 / 黄金时刻强层次画面 → 高阶稀有度
        val alpenglowFeatures = SceneVisualFeatures(
            snowCloudWhiteRatio = 0.48f,
            warmAmberRatio = 0.56f,
            upperBlueSkyRatio = 0.34f,
            edgeGradientDensity = 0.64f,
            contrastStdDev = 0.72f,
            localHighlightRatio = 0.32f,
            upperLumaMean = 0.64f,
            lowerLumaMean = 0.42f,
            globalLumaMean = 0.54f,
        )
        val alpenglowRating = PhotoRatingEngine.rate(
            alpenglowFeatures,
            CaptureSceneMeta(hourOfDay = 18, zoomRatio = 2f, filmStyleCode = "FUJI"),
            ratedAtMillis = 2000L,
        )
        assertTrue(
            "黄金时刻层次画面应显著高于普通级，实际=${alpenglowRating.resolvedRarity()} (${alpenglowRating.rateScore})",
            alpenglowRating.resolvedRarity().ordinal >= PhotoRarity.ARTIFACT.ordinal,
        )

        // 3. 日全食极端天象构图 → MYTHIC 或 LEGENDARY
        val eclipseFeatures = SceneVisualFeatures(
            darkNightRatio = 0.86f,
            localHighlightRatio = 0.65f,
            solarEclipseRingScore = 0.96f,
            upperLumaMean = 0.14f,
            lowerLumaMean = 0.14f,
            globalLumaMean = 0.16f,
            contrastStdDev = 0.88f,
            edgeGradientDensity = 0.48f,
        )
        val eclipseRating = PhotoRatingEngine.rate(
            eclipseFeatures,
            CaptureSceneMeta(hourOfDay = 15, zoomRatio = 5f, filmStyleCode = "CLASSIC"),
            ratedAtMillis = 3000L,
        )
        assertTrue(
            "极端天象光影应达到传说或神话级，实际=${eclipseRating.resolvedRarity()} (${eclipseRating.rateScore})",
            eclipseRating.resolvedRarity().ordinal >= PhotoRarity.LEGENDARY.ordinal,
        )

        // 4. 短评文案红线：绝不包含 /100、首次、第一次、老气古风词
        val forbiddenCritiqueTerms = listOf("/100", "首次", "第一次", "初次", "跋文", "展签", "入馆", "岁月", "拾光")
        for (rating in listOf(flatRating, alpenglowRating, eclipseRating)) {
            assertTrue("短评不能为空", rating.comment.isNotBlank())
            for (term in forbiddenCritiqueTerms) {
                assertFalse("短评不应包含 '$term': ${rating.comment}", rating.comment.contains(term))
            }
        }
    }

    @Test
    fun memoryRepositoryUpdateRatingPersistsSilentlyAndSupportsLegacyJsonWithoutRating() {
        val repo = MemoryRepository(InMemorySharedPreferences())
        val purePhoto = MemoryRecord(
            id = "pure_1",
            photoPath = "/tmp/pure.jpg",
            note = "",
            location = "",
            timestampMillis = 1_798_444_800_000L,
            stampText = "2026.12.28 · 35MM",
        )
        val afterAdd = repo.addMemory(purePhoto)
        assertEquals(1, afterAdd.memories.size)
        assertEquals(null, afterAdd.memories.first().rating)

        val rating = PhotoRating(
            rarityKey = PhotoRarity.EPIC.englishCode,
            rateScore = 0.84f,
            dimensions = PhotoRatingDimensions(0.82f, 0.86f, 0.84f, 0.80f),
            comment = "光影过渡细腻，情绪氛围极有电影感。",
            ratedAtMillis = 1_798_444_805_000L,
        )
        val afterRate = repo.updateRating("pure_1", rating)
        assertEquals(rating, afterRate.memories.first().rating)
        assertEquals(PhotoRarity.EPIC, afterRate.memories.first().rating?.resolvedRarity())
        assertEquals(rating, repo.load().memories.first().rating)
    }

    @Test
    fun contactSheetContractAndDrawerPhysicsEnforceGroupingDedupAndTwoStageSnap() {
        // 1. 抽屉弹簧参数与画廊退让微缩契约
        assertEquals(0.85f, ContactSheetDrawerPhysics.SPRING_DAMPING_RATIO, 0.0001f)
        assertEquals(380f, ContactSheetDrawerPhysics.SPRING_STIFFNESS, 0.0001f)
        assertEquals(0.80f, ContactSheetDrawerPhysics.HALF_SHEET_FRACTION, 0.0001f)
        assertEquals(0.92f, ContactSheetDrawerPhysics.FULL_SHEET_FRACTION, 0.0001f)
        assertEquals(1.0f, ContactSheetDrawerPhysics.computeGalleryYieldScale(0f), 0.0001f)
        assertEquals(0.94f, ContactSheetDrawerPhysics.computeGalleryYieldScale(0.80f), 0.0001f)
        assertEquals(0.94f, ContactSheetDrawerPhysics.computeGalleryYieldScale(0.92f), 0.0001f)

        // 2. 两段式吸附（顶部锚定暗房抽屉：向下快甩 +900 展开，向上快甩 -900 收起）：关闭 / 默认展开 0.80 / 全屏 0.92
        assertEquals(0f, ContactSheetDrawerPhysics.resolveSnapFraction(0.18f, 0f), 0.001f)
        assertEquals(0.80f, ContactSheetDrawerPhysics.resolveSnapFraction(0.52f, 0f), 0.001f)
        assertEquals(0.92f, ContactSheetDrawerPhysics.resolveSnapFraction(0.88f, 0f), 0.001f)
        assertEquals(0.80f, ContactSheetDrawerPhysics.resolveSnapFraction(0.20f, 900f), 0.001f)
        assertEquals(0.92f, ContactSheetDrawerPhysics.resolveSnapFraction(0.80f, 900f), 0.001f)
        assertEquals(0.80f, ContactSheetDrawerPhysics.resolveSnapFraction(0.90f, -900f), 0.001f)
        assertEquals(0f, ContactSheetDrawerPhysics.resolveSnapFraction(0.55f, -900f), 0.001f)

        // 3. 接触印相按日期分组、相册桶构建与去重判定
        val day1 = 1_798_444_800_000L // 2026-12-28
        val day2 = 1_798_531_200_000L // 2026-12-29
        val photos = listOf(
            LocalAlbumPhoto(1L, "content://media/1", day2, "Camera", "Camera", 3000, 4000),
            LocalAlbumPhoto(2L, "content://media/2", day2 - 60_000L, "Camera", "Camera", 3000, 4000),
            LocalAlbumPhoto(3L, "content://media/3", day1, "Screenshots", "Screenshots", 1080, 2400),
        )
        val buckets = ContactSheetContract.buildBuckets(photos)
        assertEquals(ContactSheetContract.BUCKET_ALL_ID, buckets.first().id)
        assertEquals("全部照片", buckets.first().displayName)
        assertEquals(3, buckets.first().count)
        assertEquals(2, ContactSheetContract.filterByBucket(photos, "Camera").size)

        val groups = ContactSheetContract.groupByDate(photos)
        assertEquals(2, groups.size)
        assertEquals("2 张", ContactSheetContract.formatFramesLabel(groups[0].photos.size))
        assertEquals("1 张", ContactSheetContract.formatFramesLabel(groups[1].photos.size))
        assertTrue(groups[0].filmEdgeHeader.contains(" · "))

        val imported = setOf("content://media/2")
        assertFalse(ContactSheetContract.isAlreadyImported(photos[0].contentUri, imported))
        assertTrue(ContactSheetContract.isAlreadyImported(photos[1].contentUri, imported))
    }

    @Test
    fun dualFormLayoutMetricsPreventsOverflowOnShortAndWideFoldableScreens() {
        val cases = listOf(
            // (screenW, screenH, statusBar, navBar) — 覆盖折叠屏展开态、宽短屏与小屏紧凑设备
            arrayOf(600.dp, 680.dp, 28.dp, 24.dp),
            arrayOf(480.dp, 560.dp, 24.dp, 20.dp),
            arrayOf(720.dp, 640.dp, 28.dp, 24.dp),
        )
        for (cfg in cases) {
            val m = com.lifecamera.app.ui.camera.computeDualFormLayoutMetrics(
                screenW = cfg[0],
                screenH = cfg[1],
                statusBarTopDp = cfg[2],
                navBarBottomDp = cfg[3],
            )
            val viewfinderBottomY = m.picoTopPaddingDp + m.picoOuterBezelHeightDp
            val controlWellBottomY = m.picoControlWellTopDp + m.picoControlWellHeightDp
            val navBarSafeBottomY = m.picoBodyHeightDp - cfg[3]
            assertTrue(
                "宽短屏/折叠屏 (${cfg[0]}×${cfg[1]}) Pico 取景框底沿($viewfinderBottomY)与 CNC 控台顶沿(${m.picoControlWellTopDp})必须保持 >= 12dp 零重叠",
                m.picoControlWellTopDp - viewfinderBottomY >= 12.dp - 0.01.dp,
            )
            assertTrue(
                "宽短屏/折叠屏 (${cfg[0]}×${cfg[1]}) Pico CNC 控台底沿($controlWellBottomY)不得溢出导航栏安全区($navBarSafeBottomY)",
                controlWellBottomY <= navBarSafeBottomY + 0.5.dp,
            )
            assertTrue(
                "宽短屏/折叠屏 (${cfg[0]}×${cfg[1]}) 瘦身胶囊控台宽度(${m.picoControlWellWidthDp})不得超过 72% 屏宽",
                m.picoControlWellWidthDp.value <= cfg[0].value * 0.72f + 0.5f,
            )
            assertTrue("Pico 外框宽度(${m.picoOuterBezelDp})不应小于 120dp", m.picoOuterBezelDp >= 120.dp)
            assertTrue("Pico 内玻璃(${m.picoInnerGlassDp})应小于外框(${m.picoOuterBezelDp})", m.picoInnerGlassDp < m.picoOuterBezelDp)
        }
    }

    @Test
    fun imageFeatureExtractorDetectsSolarEclipseRingOnWide16By9Frame() {
        // 构造 128×72（16:9 宽幅）日全食合成帧：中心暗盘 + 同心日冕亮环 + 深暗天空背景
        val w = 128
        val h = 72
        val pixels = IntArray(w * h)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val halfMin = minOf(w, h) * 0.5f
        for (y in 0 until h) {
            for (x in 0 until w) {
                val nx = (x - cx) / halfMin
                val ny = (y - cy) / halfMin
                val r = kotlin.math.sqrt(nx * nx + ny * ny)
                val argb = when {
                    r < 0.20f -> 0xFF060608.toInt() // 日全食本影暗核
                    r in 0.23f..0.42f -> 0xFFFFF4DC.toInt() // 日冕亮环
                    else -> 0xFF0B0D14.toInt() // 深暗天幕
                }
                pixels[y * w + x] = argb
            }
        }
        val features = ImageFeatureExtractor.extractFromArgb(pixels, w, h)
        assertTrue(
            "16:9 宽幅中心裁剪正方形应稳定识别日全食亮环，实际=${features.solarEclipseRingScore}",
            features.solarEclipseRingScore > 0.75f,
        )
    }

    @Test
    fun tactileSynthesizesAll7PhotoRarityChords() {
        // 7 级照片稀有度程序化金属谐波 PCM 合成均应生成非静音有效音频，且随稀有度余韵增长
        var prevLen = 0
        for (rarity in PhotoRarity.entries) {
            val pcm = TactileEngine.synthesizeMetallicChordPcm(rarity)
            assertTrue("${rarity.name} PCM 长度应大于 0", pcm.size > 2000)
            assertTrue("${rarity.name} 余韵应不短于上一级", pcm.size >= prevLen)
            assertTrue("${rarity.name} PCM 应包含非零波形", pcm.any { it != 0.toShort() })
            prevLen = pcm.size
        }
    }

    @Test
    fun memoryRepositoryClearAllRecordsDeletesReferencedAndOrphanedPhotoFiles() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "life_camera_clear_test_${System.nanoTime()}")
        tempDir.mkdirs()
        try {
            val trackedPhoto = File(tempDir, "shot_tracked.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val orphanPhoto = File(tempDir, "shot_orphan.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
            assertTrue(trackedPhoto.exists())
            assertTrue(orphanPhoto.exists())

            val repo = MemoryRepository(InMemorySharedPreferences(), photosDir = tempDir)
            repo.addMemory(
                MemoryRecord(
                    id = "m_clear",
                    photoPath = trackedPhoto.absolutePath,
                    note = "",
                    location = "",
                    timestampMillis = 1_798_444_800_000L,
                )
            )
            val cleared = repo.clearAllRecords()
            assertTrue(cleared.memories.isEmpty())
            assertFalse("已记录照片应被删除", trackedPhoto.exists())
            assertFalse("photosDir 中孤儿照片应被同步清理", orphanPhoto.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun darkroomDevelopShaderSilverHalideWaveFollowsPhysicalAndPremultipliedContract() {
        // 1. 标准 950ms 物理银盐显影时长与边界钳位
        assertEquals(950, DarkroomDevelopShader.SILVER_HALIDE_DEVELOP_DURATION_MS)
        assertEquals(0f, DarkroomDevelopShader.clampProgress(-0.35f), 0.0001f)
        assertEquals(0.45f, DarkroomDevelopShader.clampProgress(0.45f), 0.0001f)
        assertEquals(1f, DarkroomDevelopShader.clampProgress(1.8f), 0.0001f)

        // 2. 自上而下显影波前单调推进：-0.12f -> 0.50f -> 1.12f
        val yStart = DarkroomDevelopShader.computeWaveFrontY(0f)
        val yMid = DarkroomDevelopShader.computeWaveFrontY(0.5f)
        val yEnd = DarkroomDevelopShader.computeWaveFrontY(1f)
        assertEquals(DarkroomDevelopShader.WAVE_FRONT_START_Y, yStart, 0.0001f)
        assertEquals(0.50f, yMid, 0.0001f)
        assertEquals(1.12f, yEnd, 0.0001f)
        assertTrue("显影波前应随进度单调下移", yStart < yMid && yMid < yEnd)

        // 3. 暖琥珀潜影遮罩强度随显影单调衰减并在定影完成时严格归零
        val veil0 = DarkroomDevelopShader.computeLatentVeilOpacity(0f)
        val veil50 = DarkroomDevelopShader.computeLatentVeilOpacity(0.5f)
        val veilDone = DarkroomDevelopShader.computeLatentVeilOpacity(1f)
        val veilNearDone = DarkroomDevelopShader.computeLatentVeilOpacity(0.9995f)
        assertTrue("显影初段潜影应明显", veil0 > 0.85f)
        assertTrue("显影中段潜影应严格低于初段", veil50 < veil0 && veil50 > 0.35f)
        assertEquals(0f, veilDone, 0.0001f)
        assertEquals(0f, veilNearDone, 0.0001f)

        // 4. AGSL 契约：声明 uProgress、严格 Premultiplied Alpha、完成态早退、零 dFdx/dFdy
        val src = DarkroomDevelopShader.SOURCE
        assertTrue("DarkroomDevelopShader 必须声明 uProgress", src.contains("uniform float uProgress;"))
        assertTrue("DarkroomDevelopShader 必须严格使用 Premultiplied Alpha", src.contains("premulRgb"))
        assertTrue("DarkroomDevelopShader 必须在 p >= 0.999 时早退返回透明", src.contains("p >= 0.999"))
        assertFalse("DarkroomDevelopShader 严禁使用 dFdx", src.contains("dFdx"))
        assertFalse("DarkroomDevelopShader 严禁使用 dFdy", src.contains("dFdy"))
    }

    @Test
    fun exhibitMatThemeResolutionAndPersistenceSupportAllThreeThemesAndLegacyFallback() {
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        // 1. 旧版 JSON 缺少 matTheme 字段时默认为空字符串
        val legacyJson = """
            {
              "id": "mat_legacy",
              "photoPath": "/tmp/mat_legacy.jpg",
              "note": "晴天散步",
              "location": "上海",
              "timestampMillis": 1735300000000,
              "badgeId": "exp_001_first_steps"
            }
        """.trimIndent()
        val decodedLegacy = json.decodeFromString<MemoryRecord>(legacyJson)
        assertEquals("", decodedLegacy.matTheme)

        // 2. 3 种日韩画册装裱氛围色精确映射与空键回退
        assertEquals(
            com.lifecamera.app.ui.museum.ExhibitMatTheme.CREAM_OAK,
            com.lifecamera.app.ui.museum.ExhibitMatTheme.resolve(
                MemoryRecord.MAT_THEME_CREAM_OAK,
                com.lifecamera.app.ui.museum.MuseumFrameStyle.BRUSHED_BRONZE,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.museum.ExhibitMatTheme.PURE_MINIMAL,
            com.lifecamera.app.ui.museum.ExhibitMatTheme.resolve(
                MemoryRecord.MAT_THEME_PURE_MINIMAL,
                com.lifecamera.app.ui.museum.MuseumFrameStyle.WALNUT,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.museum.ExhibitMatTheme.MINT_SALT,
            com.lifecamera.app.ui.museum.ExhibitMatTheme.resolve(
                MemoryRecord.MAT_THEME_MINT_SALT,
                com.lifecamera.app.ui.museum.MuseumFrameStyle.WALNUT,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.museum.ExhibitMatTheme.MINT_SALT,
            com.lifecamera.app.ui.museum.ExhibitMatTheme.resolve(
                "",
                com.lifecamera.app.ui.museum.MuseumFrameStyle.BRUSHED_BRONZE,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.museum.ExhibitMatTheme.PURE_MINIMAL,
            com.lifecamera.app.ui.museum.ExhibitMatTheme.resolve(
                "",
                com.lifecamera.app.ui.museum.MuseumFrameStyle.MATTE_EBONY,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.museum.ExhibitMatTheme.CREAM_OAK,
            com.lifecamera.app.ui.museum.ExhibitMatTheme.resolve(
                "unknown_key",
                com.lifecamera.app.ui.museum.MuseumFrameStyle.WALNUT,
            ),
        )

        // 3. 通过 MemoryRepository 持久化保存 matTheme 并往返读取
        val repo = MemoryRepository(InMemorySharedPreferences())
        repo.addMemory(decodedLegacy)
        val updated = decodedLegacy.copy(matTheme = MemoryRecord.MAT_THEME_MINT_SALT)
        repo.updateMemory(updated)
        val reloaded = repo.load()
        assertEquals(MemoryRecord.MAT_THEME_MINT_SALT, reloaded.memories.first().matTheme)
    }

    @Test
    fun dualFormMorphChoreographyMaintainsMonotonicityAndStaggeredPhaseContracts() {
        val samples = listOf(0.0f, 0.2f, 0.4f, 0.6f, 0.8f, 1.0f)
        val picoHeightPx = 1248f
        val screenHeightPx = 2400f

        // 1. 整体统一机身扩张、圆角收敛与底色融合严格单调，无中段撕裂或回跳
        var prevExpand = -1f
        var prevColorBlend = -1f
        var prevHeight = 0f
        var prevCorner = Float.MAX_VALUE
        for (p in samples) {
            val expand = com.lifecamera.app.ui.camera.DualFormMorphChoreography.chassisExpandProgress(p)
            val colorBlend = com.lifecamera.app.ui.camera.DualFormMorphChoreography.chassisColorBlendProgress(p)
            val height = com.lifecamera.app.ui.camera.DualFormMorphChoreography.chassisHeightPx(
                picoBodyHeightPx = picoHeightPx,
                screenHeightPx = screenHeightPx,
                morphP = p,
            )
            val corner = com.lifecamera.app.ui.camera.DualFormMorphChoreography.chassisBottomCornerDp(p)

            assertTrue("expand 应单调不减 (p=$p)", expand >= prevExpand)
            assertTrue("colorBlend 应单调不减 (p=$p)", colorBlend >= prevColorBlend)
            assertTrue("chassisHeightPx 应单调不减 (p=$p)", height >= prevHeight)
            assertTrue("chassisBottomCornerDp 应单调不增 (p=$p)", corner <= prevCorner)
            assertTrue("机身高度应严格处于 [pico, screen] 闭区间 (p=$p)", height in picoHeightPx..screenHeightPx)
            assertTrue("底角圆角应严格处于 [0dp, 28dp] 闭区间 (p=$p)", corner in 0f..28f)

            prevExpand = expand
            prevColorBlend = colorBlend
            prevHeight = height
            prevCorner = corner
        }
        assertEquals(picoHeightPx, com.lifecamera.app.ui.camera.DualFormMorphChoreography.chassisHeightPx(picoHeightPx, screenHeightPx, 0f), 0.01f)
        assertEquals(screenHeightPx, com.lifecamera.app.ui.camera.DualFormMorphChoreography.chassisHeightPx(picoHeightPx, screenHeightPx, 1f), 0.01f)
        assertEquals(28f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.chassisBottomCornerDp(0f), 0.01f)
        assertEquals(0f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.chassisBottomCornerDp(1f), 0.01f)

        // 2. 第一阶段 0.00 -> 0.35：Pico 专属控件平滑微缩退场，0.35 起完全隐身
        assertEquals(1f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.picoControlsAlpha(0f), 0.0001f)
        assertEquals(1f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.picoControlsScale(0f), 0.0001f)
        val picoAlpha02 = com.lifecamera.app.ui.camera.DualFormMorphChoreography.picoControlsAlpha(0.20f)
        assertTrue("0.20 时 Pico 控件应处于退场中段: $picoAlpha02", picoAlpha02 in 0.10f..0.90f)
        assertEquals(0f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.picoControlsAlpha(0.35f), 0.0001f)
        assertEquals(0f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.picoControlsAlpha(0.40f), 0.0001f)
        assertEquals(0.82f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.picoControlsScale(0.35f), 0.0001f)

        // 3. 第二阶段 0.15 -> 0.85：单一活体取景器平滑扩展并落位
        assertEquals(0f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.viewfinderMorphProgress(0.15f), 0.0001f)
        var prevVf = -1f
        for (p in listOf(0.15f, 0.20f, 0.40f, 0.60f, 0.80f, 0.85f)) {
            val vf = com.lifecamera.app.ui.camera.DualFormMorphChoreography.viewfinderMorphProgress(p)
            assertTrue("viewfinderMorphProgress 应单调递增 (p=$p)", vf >= prevVf)
            prevVf = vf
        }
        assertEquals(1f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.viewfinderMorphProgress(0.85f), 0.0001f)
        assertEquals(1f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.viewfinderMorphProgress(1.00f), 0.0001f)

        // 4. 第三阶段 0.40 -> 1.00：专业机身 CNC 控件错峰浮现，与 Pico 控件在 [0.35, 0.40] 零重叠
        assertEquals(0f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.proControlsEnterProgress(0.35f), 0.0001f)
        assertEquals(0f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.proControlsEnterProgress(0.40f), 0.0001f)
        val proMid = com.lifecamera.app.ui.camera.DualFormMorphChoreography.proControlsEnterProgress(0.70f)
        assertTrue("0.70 时专业控件应平稳入场: $proMid", proMid in 0.40f..0.60f)
        assertEquals(1f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.proControlsEnterProgress(1.00f), 0.0001f)

        // 错峰延迟控件（staggerOffset > 0）在同一进度点应晚于主控件浮现，且在 1.00 同步完全就位
        val leadAt06 = com.lifecamera.app.ui.camera.DualFormMorphChoreography.proControlStaggeredProgress(0.60f, 0.00f)
        val lagAt06 = com.lifecamera.app.ui.camera.DualFormMorphChoreography.proControlStaggeredProgress(0.60f, 0.10f)
        assertTrue("错峰偏移控件应晚于首发控件 ($lagAt06 < $leadAt06)", lagAt06 < leadAt06)
        assertEquals(1f, com.lifecamera.app.ui.camera.DualFormMorphChoreography.proControlStaggeredProgress(1.00f, 0.10f), 0.0001f)
    }

    @Test
    fun twoStagePullDownContractEnforcesThresholdHapticCrossingAndMicroCopy() {
        val contract = com.lifecamera.app.ui.camera.TwoStagePullDownContract
        // 1. 第二段切换专业模式阈值精修为更轻快跟手的 80dp，且支持轻快下甩速度 > 750f
        assertEquals(80f, contract.STAGE2_PRO_THRESHOLD_DP, 0.001f)
        assertEquals(240f, contract.STAGE2_FULL_DRAG_RANGE_DP, 0.001f)
        assertEquals(750f, contract.STAGE2_FLICK_VELOCITY_THRESHOLD_PX, 0.001f)

        // 2. 底部仅保留极简短横条 indicator，绝不显示「继续下拉切专业相机 / 松手进入专业相机」文字提示
        assertFalse(contract.SHOW_PULL_HINT_TEXT)
        assertFalse(contract.hasReachedProThreshold(0f))
        assertFalse(contract.hasReachedProThreshold(79.5f))
        assertEquals(0.5f, contract.computeThresholdRatio(40f), 0.001f)

        assertTrue(contract.hasReachedProThreshold(80f))
        assertTrue(contract.hasReachedProThreshold(140f))
        assertEquals(1.0f, contract.computeThresholdRatio(120f), 0.001f)

        // 3. 跨阈值触觉阻尼咔哒仅在穿越 80dp 时双向触发
        assertFalse(contract.didCrossProThreshold(20f, 70f))
        assertTrue(contract.didCrossProThreshold(75f, 82f))
        assertTrue(contract.didCrossProThreshold(86f, 76f))
        assertFalse(contract.didCrossProThreshold(88f, 130f))

        // 4. 下拉距离到 proExpandAnim 进度严格单调递增且处于 [0f, 1f]
        var prev = -1f
        for (dp in listOf(0f, 30f, 60f, 80f, 160f, 240f, 320f)) {
            val p = contract.computeProProgressFromPullDp(dp)
            assertTrue("进度应单调不减 (dp=$dp)", p >= prev)
            assertTrue("进度应在 [0,1] (dp=$dp)", p in 0f..1f)
            prev = p
        }
        assertEquals(0f, contract.computeProProgressFromPullDp(0f), 0.0001f)
        assertEquals(1f, contract.computeProProgressFromPullDp(240f), 0.0001f)

        // 5. 松手决策：未达阈值且向上甩滑速度未超 -750f 不切 Pro，达 80dp 或向上甩滑 velocityY < -750f 切 Pro
        assertFalse(contract.shouldExpandToPro(extraPullDp = 40f, currentProProgress = 0.16f, velocityY = -400f))
        assertFalse(contract.shouldExpandToPro(extraPullDp = 60f, currentProProgress = 0.25f, velocityY = -750f))
        assertTrue(contract.shouldExpandToPro(extraPullDp = 80f, currentProProgress = 0.333f, velocityY = 0f))
        assertTrue(contract.shouldExpandToPro(extraPullDp = 24f, currentProProgress = 0.10f, velocityY = -760f))
    }

    @Test
    fun dualFormCollapsedContractGuaranteesZeroStatusBarPeekWhenCollapsed() {
        val contract = com.lifecamera.app.ui.camera.DualFormCollapsedContract
        assertEquals(0.002f, contract.COLLAPSED_HIDE_THRESHOLD, 0.00001f)
        assertEquals(48f, contract.COLLAPSED_SAFETY_MARGIN_DP, 0.001f)

        // 1. revealProgress <= 0.002f 且未处于下拉手势中时彻底隐藏机身
        assertTrue(contract.shouldHideCollapsedHost(revealProgress = 0f, proExpandProgress = 0f, isPullingDown = false))
        assertTrue(contract.shouldHideCollapsedHost(revealProgress = 0.002f, proExpandProgress = 0f, isPullingDown = false))
        assertFalse(contract.shouldHideCollapsedHost(revealProgress = 0.003f, proExpandProgress = 0f, isPullingDown = false))
        assertFalse(contract.shouldHideCollapsedHost(revealProgress = 0f, proExpandProgress = 0f, isPullingDown = true))
        assertFalse(contract.shouldHideCollapsedHost(revealProgress = 0f, proExpandProgress = 0.1f, isPullingDown = false))

        // 2. 底部锚定收起态平移量严格覆盖完整机身高度 + navBarHeight + 48dp 安全余量（正值完全藏于屏幕底缘下方）
        val picoH = 1296f
        val statusBarH = 136f
        val safetyMargin = 144f // 48dp @ 3x
        val collapsedY = contract.computeCollapsedSafeTranslationYPx(
            revealProgress = 0f,
            proExpandProgress = 0f,
            picoBodyHeightPx = picoH,
            statusBarHeightPx = statusBarH,
            safetyMarginPx = safetyMargin,
        )
        assertEquals(picoH + statusBarH + safetyMargin, collapsedY, 0.01f)
        assertTrue("收起态机身必须严格位于屏幕底缘下方安全余量外", collapsedY >= picoH + statusBarH + safetyMargin - 0.01f)

        // 3. 完全展开（Pico 或 Pro）时位移归零
        assertEquals(
            0f,
            contract.computeCollapsedSafeTranslationYPx(1f, 0f, picoH, statusBarH, safetyMargin),
            0.01f,
        )
        assertEquals(
            0f,
            contract.computeCollapsedSafeTranslationYPx(0f, 1f, picoH, statusBarH, safetyMargin),
            0.01f,
        )
    }

    @Test
    fun darkroomAutoMountContractAndRepositoryDeleteFollowZeroClickSpec() {
        val contract = com.lifecamera.app.ui.darkroom.DarkroomAutoMountContract
        // 1. 拍完 950ms 显影波 + 550ms 成品展示后自动挂墙，彻底无手动确认与重拍按钮
        assertEquals(950, contract.DEVELOP_WAVE_DURATION_MS)
        assertEquals(550L, contract.POST_DEVELOP_SHOWCASE_DELAY_MS)
        assertTrue(contract.AUTO_MOUNT_ENABLED)
        assertFalse(contract.SHOW_MANUAL_CONFIRM_BUTTON)
        assertFalse(contract.SHOW_RETAKE_BUTTON)
        assertEquals("正在显影…", contract.headerTitle(isReadyToMount = false))
        assertEquals("冲印好啦 ✨", contract.headerTitle(isReadyToMount = true))

        assertFalse(contract.shouldTriggerAutoMount(developProgress = 0.85f, elapsedAfterDevelopMs = 600L))
        assertFalse(contract.shouldTriggerAutoMount(developProgress = 1.0f, elapsedAfterDevelopMs = 300L))
        assertTrue(contract.shouldTriggerAutoMount(developProgress = 1.0f, elapsedAfterDevelopMs = 550L))

        // 2. 详情页单张移除照片能力：删除记录与磁盘文件
        val tempDir = File(System.getProperty("java.io.tmpdir"), "life_camera_delete_test_${System.nanoTime()}")
        tempDir.mkdirs()
        try {
            val photoA = File(tempDir, "a.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val photoB = File(tempDir, "b.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
            val repo = MemoryRepository(InMemorySharedPreferences(), photosDir = tempDir)
            repo.addMemory(
                MemoryRecord(
                    id = "mem_a",
                    photoPath = photoA.absolutePath,
                    note = "",
                    location = "",
                    timestampMillis = 1000L,
                ),
            )
            repo.addMemory(
                MemoryRecord(
                    id = "mem_b",
                    photoPath = photoB.absolutePath,
                    note = "",
                    location = "",
                    timestampMillis = 2000L,
                ),
            )
            val afterDelete = repo.deleteMemory("mem_a")
            assertEquals(1, afterDelete.memories.size)
            assertEquals("mem_b", afterDelete.memories.first().id)
            assertFalse("被移除照片文件应同步删除", photoA.exists())
            assertTrue("未移除照片文件应完好保留", photoB.exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun picoDismissGestureContractCoversFullScreenHotzoneAndThresholds() {
        val contract = com.lifecamera.app.ui.camera.PicoDismissGestureContract
        val screenH = 2400f

        // 1. 全屏任意纵向坐标（取景区、按钮区、拉手条、下方展厅区域）均处于向上收回热区内
        assertTrue(contract.isPointInDismissHotzone(touchY = 0f, screenHeightPx = screenH))
        assertTrue(contract.isPointInDismissHotzone(touchY = 260f, screenHeightPx = screenH))
        assertTrue(contract.isPointInDismissHotzone(touchY = 820f, screenHeightPx = screenH))
        assertTrue(contract.isPointInDismissHotzone(touchY = 1800f, screenHeightPx = screenH))
        assertTrue(contract.isPointInDismissHotzone(touchY = screenH, screenHeightPx = screenH))
        assertFalse(contract.isPointInDismissHotzone(touchY = -10f, screenHeightPx = screenH))

        // 2. 下滑过阈值或轻快下甩均可收回，轻微误触或向上取消则保持展开
        assertFalse(contract.shouldDismissPico(currentOpenProgress = 0.85f, velocityYPxPerSec = 120f))
        assertTrue(contract.shouldDismissPico(currentOpenProgress = 0.72f, velocityYPxPerSec = 0f))
        assertTrue(contract.shouldDismissPico(currentOpenProgress = 0.92f, velocityYPxPerSec = 500f))
        assertFalse(contract.shouldDismissPico(currentOpenProgress = 0.70f, velocityYPxPerSec = -320f))
    }

    @Test
    fun proZoomSliderContractAndSessionZoomClampingWorkContinuouslyAndSafely() {
        val slider = com.lifecamera.app.ui.camera.ProZoomSliderContract
        val minZ = 0.5f
        val maxZ = 5.0f

        // 1. 对数焦段映射可逆且严格单调递增
        assertEquals(0f, slider.progressFromRatio(minZ, minZ, maxZ), 0.001f)
        assertEquals(1f, slider.progressFromRatio(maxZ, minZ, maxZ), 0.001f)
        assertEquals(minZ, slider.ratioFromProgress(0f, minZ, maxZ), 0.001f)
        assertEquals(maxZ, slider.ratioFromProgress(1f, minZ, maxZ), 0.001f)
        val p2x = slider.progressFromRatio(2.0f, minZ, maxZ)
        assertEquals(2.0f, slider.ratioFromProgress(p2x, minZ, maxZ), 0.01f)

        // 2. 向上滑动（totalDeltaYPx < 0）放大变焦倍数，向下滑动缩小，并钳位在合法边界内
        val p1x = slider.progressFromRatio(1.0f, minZ, maxZ)
        val zoomedIn = slider.applyVerticalDrag(
            startProgress = p1x,
            totalDeltaYPx = -120f,
            travelPx = 240f,
            minZoom = minZ,
            maxZoom = maxZ,
        )
        assertTrue("向上拖拽应平滑增大变焦倍数: $zoomedIn", zoomedIn > 1.8f && zoomedIn <= maxZ)
        val zoomedOut = slider.applyVerticalDrag(
            startProgress = p2x,
            totalDeltaYPx = 120f,
            travelPx = 240f,
            minZoom = minZ,
            maxZoom = maxZ,
        )
        assertTrue("向下拖拽应平滑减小变焦倍数: $zoomedOut", zoomedOut < 1.2f && zoomedOut >= minZ)
        assertEquals(maxZ, slider.applyVerticalDrag(0.9f, -500f, 240f, minZ, maxZ), 0.001f)
        assertEquals(minZ, slider.applyVerticalDrag(0.1f, 500f, 240f, minZ, maxZ), 0.001f)

        // 3. 触觉刻度跨越检测（每 0.1× 桶或关键焦段档位）
        assertFalse(slider.didCrossTactileTick(1.00f, 1.02f))
        assertTrue(slider.didCrossTactileTick(1.02f, 1.14f))
        assertTrue(slider.didCrossTactileTick(1.96f, 2.02f))

        // 4. CameraHardwareSession 硬件变焦安全钳位与单摄/模拟器降级不卡死
        val singleLensSession = com.lifecamera.app.ui.camera.CameraHardwareSession(initialHasPermission = true)
        singleLensSession.configureHardwareZoomRange(minZoom = 1.0f, maxZoom = 1.0f)
        assertEquals(1.0f..5.0f, singleLensSession.zoomRange)
        assertEquals(1.0f..1.0f, singleLensSession.hardwareZoomRange)
        singleLensSession.updateZoom(2.4f)
        assertEquals(2.4f, singleLensSession.zoomRatio, 0.001f)
        assertEquals("2.4×", singleLensSession.currentZoomLabel())

        // 单摄仅支持 1×..4× 时，循环切档应在 [1×, 2×] 间正常切换，不会卡在 0.5×
        val teleSession = com.lifecamera.app.ui.camera.CameraHardwareSession(initialHasPermission = true)
        teleSession.configureHardwareZoomRange(minZoom = 1.0f, maxZoom = 4.0f)
        assertEquals("1×", teleSession.currentZoomLabel())
        teleSession.cycleZoomPreset(1)
        assertEquals("2×", teleSession.currentZoomLabel())
        teleSession.cycleZoomPreset(1)
        assertEquals("1×", teleSession.currentZoomLabel())
    }

    @Test
    fun photoDeckPhysicsEnforcesFanned3DDeckScaleTiltZOrderAndSnap() {
        val deck = com.lifecamera.app.ui.museum.PhotoDeckPhysics
        val screenW = 1080f

        // 1. 当前焦点画框（delta = 0）居中满尺寸、零倾角、零压暗、最高层级
        assertEquals(0f, deck.computeTranslationXPx(0f, screenW), 0.001f)
        assertEquals(0f, deck.computeTranslationYDp(0f), 0.001f)
        assertEquals(0f, deck.computeRotationZDeg(0f), 0.001f)
        assertEquals(1.0f, deck.computeScale(0f), 0.001f)
        assertEquals(0f, deck.computeDepthDimAlpha(0f), 0.001f)
        assertTrue(deck.computeZIndex(0f) > deck.computeZIndex(1f))
        assertTrue(deck.computeZIndex(0f) > deck.computeZIndex(-1f))

        // 2. 左右相邻画框（delta = ±1）落于立体扇形卡组区间：scale ∈ [0.87, 0.90]、|rotationZ| ∈ [4.5°, 6.5°]
        val rightScale = deck.computeScale(1f)
        val leftScale = deck.computeScale(-1f)
        assertTrue("后方邻卡缩放应在 0.87..0.90，实际=$rightScale", rightScale in 0.87f..0.90f)
        assertEquals(rightScale, leftScale, 0.0001f)

        val rightRotZ = deck.computeRotationZDeg(1f)
        val leftRotZ = deck.computeRotationZDeg(-1f)
        assertTrue("右邻卡扇形倾角应在 4.5..6.5°，实际=$rightRotZ", rightRotZ in 4.5f..6.5f)
        assertEquals(-rightRotZ, leftRotZ, 0.001f)
        assertTrue("邻卡应有适度水平错位露边", kotlin.math.abs(deck.computeTranslationXPx(1f, screenW)) in (screenW * 0.18f)..(screenW * 0.30f))
        assertTrue("邻卡应有柔和景深压层暗角", deck.computeDepthDimAlpha(1f) in 0.28f..0.48f)

        // 3. 拖拽中段（|delta| = 0.5）跟手扇形弧线滑离与实时越阈触觉检测
        val midArcX = kotlin.math.abs(deck.computeTranslationXPx(0.5f, screenW))
        assertTrue("拖拽中段应划出扇形滑离弧线: $midArcX", midArcX > screenW * 0.22f)
        assertFalse(deck.didCrossSwitchThreshold(0.10f, 0.42f, itemCount = 4))
        assertTrue(deck.didCrossSwitchThreshold(0.42f, 0.56f, itemCount = 4))
        assertTrue(deck.didCrossSwitchThreshold(1.58f, 1.44f, itemCount = 4))

        // 4. 目标索引落位解析：支持轻甩与过半吸附
        assertEquals(2, deck.resolveTargetIndex(currentPos = 1.6f, velocityPxPerSec = 0f, itemCount = 5))
        assertEquals(2, deck.resolveTargetIndex(currentPos = 1.20f, velocityPxPerSec = -900f, itemCount = 5))
        assertEquals(0, deck.resolveTargetIndex(currentPos = 0.80f, velocityPxPerSec = 900f, itemCount = 5))
        assertEquals(0, deck.resolveTargetIndex(currentPos = -0.4f, velocityPxPerSec = 900f, itemCount = 5))
        assertEquals(4, deck.resolveTargetIndex(currentPos = 4.3f, velocityPxPerSec = -900f, itemCount = 5))
    }

    @Test
    fun inFrameDevelopContractAndRepositoryAttachBadgeSupportZeroPopupDevelop() {
        val contract = com.lifecamera.app.InFrameDevelopContract
        assertFalse("拍完瞬间直回星空首页，禁止再弹出独立暗房弹窗", contract.shouldShowLegacyDarkroomOverlay)
        assertEquals(1650, contract.DEVELOP_DURATION_MS)
        assertEquals(80L, contract.DEVELOP_START_DELAY_MS)
        assertEquals(0f, contract.computeDevelopGlow(0f), 0.001f)
        assertEquals("纯净像素针瀑布模式不得附加外围光晕", 0f, contract.computeDevelopGlow(0.45f), 0.001f)
        assertEquals(0f, contract.computeDevelopGlow(0.995f), 0.001f)
        assertEquals(0f, contract.computeDevelopGlow(1f), 0.001f)
        assertTrue(contract.isComplete(0.995f))
        assertFalse(contract.isComplete(0.95f))

        // 校验 AGSL 纯净像素针瀑布显影着色器红线：真实原图采样、首尾早退、零多余特效、零 dFdx/dFdy 且严格 Premultiplied Alpha
        val dissolveSrc = com.lifecamera.app.shaders.PhotoDissolveRebuildShader.SOURCE
        val lowerSrc = dissolveSrc.lowercase()
        assertTrue("应声明真实照片输入 uniform shader uContent;", dissolveSrc.contains("uniform shader uContent;"))
        assertTrue("像素针必须从原图 uContent.eval 安全采样 RGB（越界归零）", dissolveSrc.contains("uContent.eval(") && dissolveSrc.contains("samplePhotoSafe"))
        assertTrue("应包含三层视差高亮度 RGB 棱镜漏斗光纤束结构", dissolveSrc.contains("evalPrismaticFunnelStratum") && dissolveSrc.contains("farStratum") && dissolveSrc.contains("midStratum") && dissolveSrc.contains("nearStratum"))
        assertTrue("应严格在 p <= 0.001 || p >= 0.995 早退直出原图", dissolveSrc.contains("if (p <= 0.001 || p >= 0.995)"))
        assertTrue("应严格采用 Premultiplied Alpha 输出", dissolveSrc.contains("premulRgb"))
        assertTrue("应保留 0.018 TPDF OLED 暗部微抖动", dissolveSrc.contains("0.018"))
        assertFalse("AGSL 严禁 dFdx", dissolveSrc.contains("dFdx"))
        assertFalse("AGSL 严禁 dFdy", dissolveSrc.contains("dFdy"))
        assertFalse("不得包含胶片齿孔 sprocket", lowerSrc.contains("sprocket"))
        assertFalse("不得包含胶片带 filmstrip", lowerSrc.contains("filmstrip"))
        assertFalse("不得包含体积光束 godray/volumetric", lowerSrc.contains("godray") || lowerSrc.contains("volumetric"))
        assertFalse("不得包含散景光斑 bokeh", lowerSrc.contains("bokeh"))
        assertFalse("不得包含彩虹伪色 rainbow", lowerSrc.contains("rainbow"))

        val tempDir = File(System.getProperty("java.io.tmpdir"), "life_camera_update_rating_${System.nanoTime()}")
        tempDir.mkdirs()
        try {
            val photo = File(tempDir, "fresh.jpg").apply { writeBytes(byteArrayOf(7, 8, 9)) }
            val repo = MemoryRepository(InMemorySharedPreferences(), photosDir = tempDir)
            val initial = repo.addMemory(
                MemoryRecord(
                    id = "mem_fresh",
                    photoPath = photo.absolutePath,
                    note = "",
                    location = "",
                    timestampMillis = 5000L,
                ),
            )
            assertEquals(1, initial.memories.size)
            assertEquals(null, initial.memories.first().rating)

            val rated = repo.updateRating(
                memoryId = "mem_fresh",
                rating = PhotoRating(
                    rarityKey = PhotoRarity.RARE.englishCode,
                    rateScore = 0.66f,
                    dimensions = PhotoRatingDimensions(0.68f, 0.65f, 0.67f, 0.64f),
                    comment = "画面层次舒展，质感克制耐看。",
                    ratedAtMillis = 5600L,
                ),
            )
            assertEquals(PhotoRarity.RARE, rated.memories.first().rating?.resolvedRarity())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun miniPicoCamFirstPixelEmergenceAndGalleryFollowHaveZeroGap() {
        val contract = com.lifecamera.app.ui.camera.DualFormCollapsedContract
        val picoH = 972f // 40.5% * 2400px
        val statusBarH = 136f
        val safetyMargin = 144f

        // 任意上滑进度 > 0.002f 时，底部锚定红相机升起高度 = picoH - hostTy 必须严格等于展墙上移距离（零留白无缝贴合）
        for (p in listOf(0.01f, 0.05f, 0.25f, 0.50f, 0.85f, 1.0f)) {
            val hostTy = contract.computeCollapsedSafeTranslationYPx(
                revealProgress = p,
                proExpandProgress = 0f,
                picoBodyHeightPx = picoH,
                statusBarHeightPx = statusBarH,
                safetyMarginPx = safetyMargin,
            )
            val picoRiseFromBottom = picoH - hostTy
            val galleryOffsetY = contract.computeGalleryFollowOffsetYPx(
                revealProgress = p,
                proExpandProgress = 0f,
                picoBodyHeightPx = picoH,
            )
            assertEquals("进度 $p 时底部红相机升起高度与展墙微让上移量必须严格同频", -picoRiseFromBottom * 0.38f, galleryOffsetY, 0.01f)
            assertEquals(p * picoH, picoRiseFromBottom, 0.01f)
        }
    }

    @Test
    fun galleryGestureLockContractPreventsTapAndDragConflicts() {
        val lock = com.lifecamera.app.ui.museum.GalleryGestureLockContract
        val slop = 24f

        // 1. 位移未超过 touchSlop（短按/轻微抖动）：绝不锁定或拦截，100% 穿透给画框与铭牌点击
        assertTrue(lock.shouldPassThroughTap(0f, 0f, slop))
        assertTrue(lock.shouldPassThroughTap(12f, -10f, slop))
        assertTrue(lock.shouldPassThroughTap(24f, 24f, slop))
        assertEquals(
            com.lifecamera.app.ui.museum.GalleryGestureAxis.NONE,
            lock.resolveAxis(totalDx = 18f, totalDy = 15f, touchSlopPx = slop),
        )

        // 2. 横向位移超过 touchSlop 且 |dx| > |dy|：锁定 3D 扇形照片卡组水平滑动
        assertEquals(
            com.lifecamera.app.ui.museum.GalleryGestureAxis.HORIZONTAL_DECK,
            lock.resolveAxis(totalDx = 36f, totalDy = 10f, touchSlopPx = slop, allowHorizontal = true),
        )
        assertEquals(
            com.lifecamera.app.ui.museum.GalleryGestureAxis.HORIZONTAL_DECK,
            lock.resolveAxis(totalDx = -42f, totalDy = -12f, touchSlopPx = slop, allowHorizontal = true),
        )
        // 顶栏区域（allowHorizontal = false）横向滑动忽略不消费
        assertEquals(
            com.lifecamera.app.ui.museum.GalleryGestureAxis.IGNORED,
            lock.resolveAxis(totalDx = 36f, totalDy = 8f, touchSlopPx = slop, allowHorizontal = false),
        )

        // 3. 向下位移超过 touchSlop 且 |dy| > |dx|：锁定纵向 1:1 下拉 Pico Cam
        assertEquals(
            com.lifecamera.app.ui.museum.GalleryGestureAxis.VERTICAL_PULL_DOWN,
            lock.resolveAxis(totalDx = 8f, totalDy = 32f, touchSlopPx = slop),
        )

        // 4. 向上滑动超过 touchSlop 且 |dy| > |dx|：锁定底部上滑暗房接触印相抽屉
        assertEquals(
            com.lifecamera.app.ui.museum.GalleryGestureAxis.VERTICAL_PULL_UP,
            lock.resolveAxis(totalDx = 4f, totalDy = -34f, touchSlopPx = slop),
        )
    }

    @Test
    fun stardustFixationSheenPeaksInFinalEightPercentAndZeroesCleanlyAtCompletion() {
        // 1. 最后 8% 区间（[0.92f, 1.0f)）之前严格为 0，绝不提前亮起
        assertEquals(0.92f, DarkroomDevelopShader.FIXATION_SHEEN_START, 0.0001f)
        assertEquals(0f, DarkroomDevelopShader.computeFixationSheenIntensity(0f), 0.0001f)
        assertEquals(0f, DarkroomDevelopShader.computeFixationSheenIntensity(0.50f), 0.0001f)
        assertEquals(0f, DarkroomDevelopShader.computeFixationSheenIntensity(0.919f), 0.0001f)
        assertEquals(0f, DarkroomDevelopShader.computeFixationSheenIntensity(0.92f), 0.0001f)

        // 2. 区间内柔和上升并在 p ≈ 0.95f 附近达到峰值，随后自然回落
        val early = DarkroomDevelopShader.computeFixationSheenIntensity(0.932f)
        val peak = DarkroomDevelopShader.computeFixationSheenIntensity(0.949f)
        val tail = DarkroomDevelopShader.computeFixationSheenIntensity(0.985f)
        assertTrue("0.932 处应温和升起: $early", early in 0.15f..0.95f)
        assertTrue("0.949 处应处于定影微闪高光峰值: $peak", peak > early && peak > tail && peak <= 1.0f)
        assertTrue("0.985 处应柔和回落: $tail", tail in 0.01f..0.45f)

        // 3. p >= 0.999f 及越界值严格归零，零残留
        assertEquals(0f, DarkroomDevelopShader.computeFixationSheenIntensity(0.999f), 0.0001f)
        assertEquals(0f, DarkroomDevelopShader.computeFixationSheenIntensity(1.0f), 0.0001f)
        assertEquals(0f, DarkroomDevelopShader.computeFixationSheenIntensity(1.25f), 0.0001f)

        // 4. AGSL 源码契约：包含星尘定影高光漫反射、严格 Premultiplied Alpha、零 dFdx/dFdy
        val src = DarkroomDevelopShader.SOURCE
        assertTrue(src.contains("fixationEnv"))
        assertTrue(src.contains("stardustSparkle"))
        assertTrue(src.contains("fixationAlpha"))
        assertTrue(src.contains("premulRgb"))
        assertTrue(src.contains("if (p >= 0.999)"))
        assertFalse(src.contains("dFdx"))
        assertFalse(src.contains("dFdy"))
    }

    @Test
    fun photoDeckEdgeRubberBandDampingAndNarrowMatProportionsStayBounded() {
        val deck = com.lifecamera.app.ui.museum.PhotoDeckPhysics

        // 1. 拍立得厚卡留白比例契约：左右/顶部紧凑精致 (4..7dp)，底部微宽留白 (10..18dp)，照片面积占比饱满 (>= 0.72)
        val props = com.lifecamera.app.ui.museum.ArtworkFrameProportions
        assertTrue("左右留白宽度应在 4..7dp，实际=${props.MAT_SIDE_DP}", props.MAT_SIDE_DP in 4.0f..7.0f)
        assertTrue("顶部留白宽度应在 4..7dp，实际=${props.MAT_TOP_DP}", props.MAT_TOP_DP in 4.0f..7.0f)
        assertTrue("底部拍立得微宽留白应在 10..18dp，实际=${props.MAT_BOTTOM_DP}", props.MAT_BOTTOM_DP in 10.0f..18.0f)
        assertTrue("照片面积占比应 >= 0.72，实际=${props.computePhotoAreaRatio()}", props.computePhotoAreaRatio() >= 0.72f)

        // 2. 边界橡皮筋阻尼：首尾越界时严格阻尼且绝不越过 MAX_OVERSCROLL_SLOTS
        assertEquals(0f, deck.applyDragDelta(0f, deltaX = 300f, dragStepPx = 600f, itemCount = 1), 0.0001f)
        val inRange = deck.applyDragDelta(1.0f, deltaX = -300f, dragStepPx = 600f, itemCount = 4)
        assertEquals(1.5f, inRange, 0.0001f)

        var overscrollStart = 0f
        repeat(12) {
            overscrollStart = deck.applyDragDelta(overscrollStart, deltaX = 250f, dragStepPx = 600f, itemCount = 4)
        }
        assertTrue("左端过拉必须严格收敛在 [-0.24, 0)", overscrollStart in -deck.MAX_OVERSCROLL_SLOTS..-0.01f)

        var overscrollEnd = 3f
        repeat(12) {
            overscrollEnd = deck.applyDragDelta(overscrollEnd, deltaX = -250f, dragStepPx = 600f, itemCount = 4)
        }
        assertTrue("右端过拉必须严格收敛在 (3, 3.24]", overscrollEnd in 3.01f..(3f + deck.MAX_OVERSCROLL_SLOTS))

        // 3. 边界回弹弹簧为无回弹阻尼，杜绝边缘抖动
        assertEquals(
            androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
            deck.BoundaryReturnSpring.dampingRatio,
            0.0001f,
        )
    }

    @Test
    fun proReturnGestureContractSeparatesPicoCollapseFromDirectHomeClose() {
        val contract = com.lifecamera.app.ui.camera.ProReturnGestureContract
        val h = 2400f

        // 1. 轻微误触松手保持全屏 Pro
        assertEquals(
            com.lifecamera.app.ui.camera.ProReturnAction.STAY_PRO,
            contract.resolveTopPullReturnAction(
                totalPullDownYPx = 60f,
                velocityYPxPerSec = 120f,
                currentProProgress = 0.92f,
                screenHeightPx = h,
            ),
        )

        // 2. 适度下拉或轻快下滑直接归约为 CLOSE_TO_GALLERY（一步到位关闭相机回画廊，不再停留 Pico Cam）
        assertEquals(
            com.lifecamera.app.ui.camera.ProReturnAction.CLOSE_TO_GALLERY,
            contract.resolveTopPullReturnAction(
                totalPullDownYPx = 240f,
                velocityYPxPerSec = 420f,
                currentProProgress = 0.85f,
                screenHeightPx = h,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.ProReturnAction.CLOSE_TO_GALLERY,
            contract.resolveTopPullReturnAction(
                totalPullDownYPx = 320f,
                velocityYPxPerSec = 0f,
                currentProProgress = 0.72f,
                screenHeightPx = h,
            ),
        )

        // 3. 深拉超过 42% H 或快速下甩直回星空首页
        assertEquals(
            com.lifecamera.app.ui.camera.ProReturnAction.CLOSE_TO_GALLERY,
            contract.resolveTopPullReturnAction(
                totalPullDownYPx = 1080f,
                velocityYPxPerSec = 100f,
                currentProProgress = 0.0f,
                screenHeightPx = h,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.ProReturnAction.CLOSE_TO_GALLERY,
            contract.resolveTopPullReturnAction(
                totalPullDownYPx = 180f,
                velocityYPxPerSec = 1350f,
                currentProProgress = 0.80f,
                screenHeightPx = h,
            ),
        )
    }

    @Test
    fun photoDissolveRebuildTwoActProgressAndZeroResidueContractsPass() {
        val shader = com.lifecamera.app.shaders.PhotoDissolveRebuildShader

        // 1. 纯净像素针漏斗总时长 1650ms、三段自然物理节奏分界 0.22f / 0.78f
        assertEquals(1650, shader.TOTAL_DURATION_MS)
        assertEquals(0.22f, shader.STAGE1_END_PROGRESS, 0.0001f)
        assertEquals(0.78f, shader.STAGE2_END_PROGRESS, 0.0001f)
        assertEquals(0f, shader.computeEmergeProgress(0f), 0.0001f)
        assertEquals(1f, shader.computeEmergeProgress(0.22f), 0.0001f)
        assertEquals(0f, shader.computeCascadeProgress(0.22f), 0.0001f)
        assertEquals(1f, shader.computeCascadeProgress(0.78f), 0.0001f)
        assertEquals(0f, shader.computeSettleProgress(0.78f), 0.0001f)
        assertEquals(1f, shader.computeSettleProgress(1f), 0.0001f)

        // 2. 像素针瀑布中段活跃，首尾严格归零且零外围光晕叠加
        assertTrue(shader.computeNeedleCascadeIntensity(0.45f) > 0.95f)
        assertEquals(0f, shader.computeNeedleCascadeIntensity(0.001f), 0.0001f)
        assertEquals(0f, shader.computeOuterAuraHaloIntensity(0.45f), 0.0001f)

        // 3. p <= 0.001f 与 p >= 0.995f 严格 100% 早退直出原图，零视觉残留
        for (idleP in listOf(-0.1f, 0f, 0.001f, 0.995f, 1.0f, 1.25f)) {
            assertTrue(shader.shouldSkipEffect(idleP))
            assertEquals(0f, shader.computeNeedleCascadeIntensity(idleP), 0.0001f)
            assertEquals(0f, shader.computeOuterAuraHaloIntensity(idleP), 0.0001f)
        }
        for (endP in listOf(0.995f, 1.0f, 1.25f)) {
            assertTrue(shader.isCompleteAndZeroed(endP))
        }

        // 4. 变焦滑块扩宽触摸热区与实时悬浮变焦胶囊（倍率 · 连续等效焦距）契约持续有效
        assertTrue(com.lifecamera.app.ui.camera.ProZoomSliderContract.TOUCH_HOTZONE_EXTRA_START_DP >= 12f)
        assertTrue(com.lifecamera.app.ui.camera.ProZoomSliderContract.TOUCH_HOTZONE_EXTRA_END_DP >= 12f)
        assertTrue(com.lifecamera.app.ui.camera.ProZoomSliderContract.TOUCH_HOTZONE_EXTRA_VERTICAL_DP >= 6f)
        assertEquals(12, com.lifecamera.app.ui.camera.ProZoomSliderContract.continuousFocalLengthMm(0.5f))
        assertEquals(24, com.lifecamera.app.ui.camera.ProZoomSliderContract.continuousFocalLengthMm(1.0f))
        assertEquals(58, com.lifecamera.app.ui.camera.ProZoomSliderContract.continuousFocalLengthMm(2.4f))
        assertEquals("2.4× · 58mm", com.lifecamera.app.ui.camera.ProZoomSliderContract.formatFloatingZoomCapsule(2.4f, "2.4×"))
        assertTrue(com.lifecamera.app.ui.camera.ProZoomSliderContract.didCrossKeyDetent(1.9f, 2.0f))
        assertFalse(com.lifecamera.app.ui.camera.ProZoomSliderContract.didCrossKeyDetent(1.4f, 1.5f))
    }

    @Test
    fun dualCameraContractFiveShapesGeometryAndMagneticInertiaSnapPass() {
        val shapes = com.lifecamera.app.ui.camera.DualLayoutShape.entries
        assertEquals(5, shapes.size)
        assertEquals(
            listOf(
                com.lifecamera.app.ui.camera.DualLayoutShape.CIRCLE,
                com.lifecamera.app.ui.camera.DualLayoutShape.SQUIRCLE,
                com.lifecamera.app.ui.camera.DualLayoutShape.CAPSULE,
                com.lifecamera.app.ui.camera.DualLayoutShape.SPLIT_VERTICAL,
                com.lifecamera.app.ui.camera.DualLayoutShape.SPLIT_HORIZONTAL,
            ),
            shapes,
        )
        // 双击循环切换覆盖全部 5 种形态并闭环
        var cur = com.lifecamera.app.ui.camera.DualLayoutShape.SQUIRCLE
        val visited = mutableListOf(cur)
        repeat(4) {
            cur = cur.next()
            visited += cur
        }
        assertEquals(5, visited.toSet().size)
        assertEquals(com.lifecamera.app.ui.camera.DualLayoutShape.SQUIRCLE, cur.next())

        // 弹簧与视觉规格常量契约
        val contract = com.lifecamera.app.ui.camera.DualCameraContract
        assertEquals(0.78f, contract.SWAP_SPRING_DAMPING, 0.0001f)
        assertEquals(420f, contract.SWAP_SPRING_STIFFNESS, 0.0001f)
        assertEquals(0.72f, contract.PIP_SNAP_SPRING_DAMPING, 0.0001f)
        assertEquals(380f, contract.PIP_SNAP_SPRING_STIFFNESS, 0.0001f)
        assertEquals(1.04f, contract.PIP_DRAG_SCALE, 0.0001f)
        assertEquals(1280, contract.CONCURRENT_MAX_WIDTH)
        assertEquals(960, contract.CONCURRENT_MAX_HEIGHT)

        // PiP 几何安全区校验（3:4 取景器 900x1200）
        val w = 900f
        val h = 1200f
        val safeTop = 120f
        val safeBottom = 210f
        val safeSide = 32f
        for (shape in listOf(
            com.lifecamera.app.ui.camera.DualLayoutShape.CIRCLE,
            com.lifecamera.app.ui.camera.DualLayoutShape.SQUIRCLE,
            com.lifecamera.app.ui.camera.DualLayoutShape.CAPSULE,
        )) {
            for (anchor in com.lifecamera.app.ui.camera.PipAnchor.entries) {
                val rect = contract.computePipRect(shape, anchor, w, h, safeTop, safeBottom, safeSide)
                assertTrue("PiP 左边应遵守安全距: $rect", rect.left >= safeSide - 0.5f)
                assertTrue("PiP 右边应遵守安全距: $rect", rect.right <= w - safeSide + 0.5f)
                assertTrue("PiP 顶边应遵守安全距: $rect", rect.top >= safeTop - 0.5f)
                assertTrue("PiP 底边应遵守安全距: $rect", rect.bottom <= h - safeBottom + 0.5f)
                assertEquals(
                    "PiP 纵横比应匹配 ${shape.code}",
                    shape.pipAspectRatio,
                    rect.width / rect.height,
                    0.02f,
                )
            }
        }

        // 50/50 分屏几何与 2dp 分隔线校验
        val (topHalf, botHalf) = contract.computeSplitRects(
            com.lifecamera.app.ui.camera.DualLayoutShape.SPLIT_VERTICAL,
            containerWidth = 900f,
            containerHeight = 1200f,
            dividerPx = 6f,
        )
        assertEquals(597f, topHalf.height, 0.01f)
        assertEquals(597f, botHalf.height, 0.01f)
        assertEquals(6f, botHalf.top - topHalf.bottom, 0.01f)

        val (leftHalf, rightHalf) = contract.computeSplitRects(
            com.lifecamera.app.ui.camera.DualLayoutShape.SPLIT_HORIZONTAL,
            containerWidth = 900f,
            containerHeight = 1200f,
            dividerPx = 6f,
        )
        assertEquals(447f, leftHalf.width, 0.01f)
        assertEquals(447f, rightHalf.width, 0.01f)
        assertEquals(6f, rightHalf.left - leftHalf.right, 0.01f)

        // 四角惯性磁吸落点预测
        val snapTopStart = contract.resolveNearestAnchorWithInertia(
            currentCenterX = 200f,
            currentCenterY = 250f,
            velocityXPxPerSec = 0f,
            velocityYPxPerSec = 0f,
            shape = com.lifecamera.app.ui.camera.DualLayoutShape.SQUIRCLE,
            containerWidth = w,
            containerHeight = h,
            safeTop = safeTop,
            safeBottom = safeBottom,
            safeSide = safeSide,
        )
        assertEquals(com.lifecamera.app.ui.camera.PipAnchor.TOP_START, snapTopStart)

        // 从左上角向右下方快速甩手 → 惯性预测磁吸至 BOTTOM_END
        val snapFlingBottomEnd = contract.resolveNearestAnchorWithInertia(
            currentCenterX = 360f,
            currentCenterY = 500f,
            velocityXPxPerSec = 2600f,
            velocityYPxPerSec = 3200f,
            shape = com.lifecamera.app.ui.camera.DualLayoutShape.SQUIRCLE,
            containerWidth = w,
            containerHeight = h,
            safeTop = safeTop,
            safeBottom = safeBottom,
            safeSide = safeSide,
        )
        assertEquals(com.lifecamera.app.ui.camera.PipAnchor.BOTTOM_END, snapFlingBottomEnd)
    }

    @Test
    fun dualCameraSessionAndCompositorContractsPass() {
        val session = com.lifecamera.app.ui.camera.CameraHardwareSession(initialHasPermission = true)
        assertFalse(session.dualCameraEnabled)
        assertEquals(com.lifecamera.app.ui.camera.DualLayoutShape.SQUIRCLE, session.dualLayoutShape)
        assertEquals(com.lifecamera.app.ui.camera.PipAnchor.TOP_END, session.dualPipAnchor)

        session.toggleDualCamera()
        assertTrue(session.dualCameraEnabled)
        session.updateDualLayoutShape(com.lifecamera.app.ui.camera.DualLayoutShape.CIRCLE)
        assertEquals(com.lifecamera.app.ui.camera.DualLayoutShape.CIRCLE, session.dualLayoutShape)
        session.updateDualPipAnchor(com.lifecamera.app.ui.camera.PipAnchor.BOTTOM_START)
        assertEquals(com.lifecamera.app.ui.camera.PipAnchor.BOTTOM_START, session.dualPipAnchor)

        // 主副互换同步翻转 useFrontCamera 并递增 swapGeneration
        val prevFront = session.useFrontCamera
        val prevGen = session.dualSwapGeneration
        session.swapDualPrimarySecondary()
        assertEquals(!prevFront, session.useFrontCamera)
        assertEquals(prevGen + 1, session.dualSwapGeneration)
        val uiState = session.dualUiState()
        assertTrue(uiState.enabled)
        assertEquals(!prevFront, uiState.primaryIsFront)

        // DualPhotoCompositorContract 输出分辨率、无拉伸 CenterCrop、前置水平镜像与等比描边校验
        val comp = com.lifecamera.app.data.DualPhotoCompositorContract
        val (outW, outH) = comp.computeOutputDimensions(3000, 4000, maxLongEdge = 2048)
        assertEquals(1536, outW)
        assertEquals(2048, outH)
        assertEquals(1200 to 1600, comp.computeOutputDimensions(1200, 1600, maxLongEdge = 2048))

        val crop = comp.computeCenterCropSourceRect(srcWidth = 1600, srcHeight = 1200, dstWidth = 300f, dstHeight = 400f)
        assertEquals(900, crop.width)
        assertEquals(1200, crop.height)
        assertEquals(350, crop.left)

        assertTrue(comp.shouldMirrorHorizontally(isFrontCamera = true))
        assertFalse(comp.shouldMirrorHorizontally(isFrontCamera = false))
        assertTrue(comp.computeProportionalStrokePx(1536, baseDp = 1.5f) > 5f)
    }

    @Test
    fun productionCodebaseRedlinesHaveZeroViolations() {
        val mainJavaDir = File("src/main/java")
        assertTrue("src/main/java 应存在", mainJavaDir.exists())
        val ktFiles = mainJavaDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("应包含生产 Kotlin 源码", ktFiles.isNotEmpty())

        val forbiddenTransitions = listOf("fadeIn(", "fadeOut(", "Crossfade(")
        val forbiddenTerms = listOf(
            "/100", "乌丝栏", "宣纸", "朱砂", "跋文", "展签", "入馆", "合匣", "徽章匣", "待发掘", "岁月", "拾光",
            "我的徽章", "图鉴",
        )
        val removedLegacySymbols = listOf(
            "CurvedGalleryWallShader",
            "curvedGalleryWallOverlay",
            "CylindricalWallPhysics",
            "RelicBoxOverlay",
            "SceneBadgeCeremonyOverlay",
            "MedallionCoin",
            "MuseumHeaderBrassBadgePill",
            "BadgeRarity",
            "SceneBadgeDecisionEngine",
            "MomentManifestLoader",
        )

        val deletedLegacyFiles = listOf(
            "src/main/java/com/lifecamera/app/shaders/CurvedGalleryWallShader.kt",
            "src/main/java/com/lifecamera/app/ui/relicbox/RelicBoxOverlay.kt",
            "src/main/java/com/lifecamera/app/ui/ceremony/SceneBadgeCeremonyOverlay.kt",
            "src/main/java/com/lifecamera/app/shaders/BadgeCeremonyAuraShader.kt",
            "src/main/java/com/lifecamera/app/ui/components/MedallionCoin.kt",
            "src/main/java/com/lifecamera/app/shaders/MedallionShader.kt",
            "src/main/java/com/lifecamera/app/data/MomentManifest.kt",
            "src/main/java/com/lifecamera/app/data/BadgeRarity.kt",
            "src/main/java/com/lifecamera/app/data/SceneBadgeDecisionEngine.kt",
        )
        for (path in deletedLegacyFiles) {
            assertFalse("已移除旧文件必须彻底删除: $path", File(path).exists())
        }

        for (file in ktFiles) {
            val content = file.readText()
            for (token in forbiddenTransitions) {
                assertFalse("生产代码严禁出现 $token: ${file.path}", content.contains(token))
            }
            for (term in forbiddenTerms) {
                assertFalse("生产代码严禁出现禁用词 '$term': ${file.path}", content.contains(term))
            }
            for (legacy in removedLegacySymbols) {
                assertFalse("生产代码严禁残留已废弃旧圆柱代码 '$legacy': ${file.path}", content.contains(legacy))
            }
            if (file.path.contains("/shaders/")) {
                // 精确提取文件内所有三引号 AGSL 着色器源码主体（排除 KDoc 注释中的说明文字）
                val agslBodies = Regex("\"\"\"(.*?)\"\"\"", RegexOption.DOT_MATCHES_ALL)
                    .findAll(content)
                    .map { it.groupValues[1] }
                    .toList()
                for (shaderBody in agslBodies) {
                    assertFalse("AGSL 着色器严禁 dFdx: ${file.path}", shaderBody.contains("dFdx"))
                    assertFalse("AGSL 着色器严禁 dFdy: ${file.path}", shaderBody.contains("dFdy"))
                }
            }
        }
    }

    @Test
    fun picoAnodizedChassisAndDomeButtonShadersFollowPbrContracts() {
        val shader = com.lifecamera.app.shaders.PicoAnodizedChassisShader
        val chassisSrc = shader.CHASSIS_SOURCE
        val domeSrc = shader.DOME_BUTTON_SOURCE

        // 1. CHASSIS_SOURCE 缎面朱红实体机身 PBR 契约：细珠喷砂、陀螺仪倾角、微倒角捕光、衔接槽暗影、防色带抖动与 Premultiplied Alpha
        assertTrue("CHASSIS_SOURCE 应声明 uResolution", chassisSrc.contains("uniform float2 uResolution;"))
        assertTrue("CHASSIS_SOURCE 应声明 uTiltX 与 uTiltY", chassisSrc.contains("uniform float uTiltX;") && chassisSrc.contains("uniform float uTiltY;"))
        assertTrue("CHASSIS_SOURCE 应包含微米级细珠喷砂 microBeadGrain", chassisSrc.contains("microBeadGrain"))
        assertTrue("CHASSIS_SOURCE 应包含外壳微倒角捕光 bevelRimLight", chassisSrc.contains("bevelRimLight"))
        assertTrue("CHASSIS_SOURCE 应包含底部托盘衔接槽接触暗影 seamAO", chassisSrc.contains("seamAO"))
        assertTrue("CHASSIS_SOURCE 应包含 0.018 OLED 三角形抖动防色带", chassisSrc.contains("0.018"))
        assertTrue("CHASSIS_SOURCE 应严格输出 Premultiplied Alpha", chassisSrc.contains("premulRgb"))
        assertTrue("CHASSIS_SOURCE 应定义 half4 main(float2", chassisSrc.contains("half4 main(float2"))

        // 2. DOME_BUTTON_SOURCE 3D 球冠微件 PBR 契约：半球法线、GGX Clearcoat、次表面暖光边缘与橄榄亚克力焦散
        assertTrue("DOME_BUTTON_SOURCE 应声明 uResolution", domeSrc.contains("uniform float2 uResolution;"))
        assertTrue("DOME_BUTTON_SOURCE 应声明 uButtonKind", domeSrc.contains("uniform float uButtonKind;"))
        assertTrue("DOME_BUTTON_SOURCE 应声明 uPressed 与 uActive", domeSrc.contains("uniform float uPressed;") && domeSrc.contains("uniform float uActive;"))
        assertTrue("DOME_BUTTON_SOURCE 应包含解析半球面 3D 法线 domeNormal", domeSrc.contains("domeNormal"))
        assertTrue("DOME_BUTTON_SOURCE 应包含 GGX 清漆高光 ggxSpecular 与 clearcoatSpec", domeSrc.contains("ggxSpecular") && domeSrc.contains("clearcoatSpec"))
        assertTrue("DOME_BUTTON_SOURCE 应包含次表面暖光边缘透射 subsurfaceRim", domeSrc.contains("subsurfaceRim"))
        assertTrue("DOME_BUTTON_SOURCE 应包含橄榄亚克力内部折射焦散 acrylicCaustic", domeSrc.contains("acrylicCaustic"))
        assertTrue("DOME_BUTTON_SOURCE 应包含 0.018 OLED 三角形抖动防色带", domeSrc.contains("0.018"))
        assertTrue("DOME_BUTTON_SOURCE 应严格输出 Premultiplied Alpha", domeSrc.contains("premulRgb"))
        assertTrue("DOME_BUTTON_SOURCE 应定义 half4 main(float2", domeSrc.contains("half4 main(float2"))

        // 3. 严格满足零 dFdx / dFdy 生产红线与纯 Kotlin 契约常量
        for (src in listOf(chassisSrc, domeSrc)) {
            assertFalse("AGSL 生产着色器严禁 dFdx", src.contains("dFdx"))
            assertFalse("AGSL 生产着色器严禁 dFdy", src.contains("dFdy"))
        }
        assertEquals(0f, shader.BUTTON_KIND_SHUTTER, 0.0001f)
        assertEquals(1f, shader.BUTTON_KIND_FLASH, 0.0001f)
        assertEquals(0.018f, shader.OLED_DITHER_AMPLITUDE, 0.0001f)
        assertFalse("API 32 应安全回退", shader.isAgslSupported(32))
        assertTrue("API 33+ 应启用 AGSL", shader.isAgslSupported(33))

        // 4. DualFormCameraHost.kt 与 PicoCamPortableOverlay.kt 接入验证及 1:1 比例契约保护
        val hostSource = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue("DualFormCameraHost.kt 必须接入 PicoAnodizedChassisShader", hostSource.contains("PicoAnodizedChassisShader"))
        assertTrue("DualFormCameraHost.kt 必须保持 1:1 取景比例契约", hostSource.contains("ViewfinderAspectContract.PICO_ASPECT_RATIO"))
        assertTrue("DualFormCameraHost.kt 应包含 1.dp 装配暗缝 AO 与 0.5.dp 蓝宝石/镀膜微高光", hostSource.contains("1.dp.toPx()") && hostSource.contains("0.5.dp.toPx()"))

        val overlaySource = File("src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt").readText()
        assertTrue("PicoCamPortableOverlay.kt 必须接入 PicoAnodizedChassisShader", overlaySource.contains("PicoAnodizedChassisShader"))
        assertTrue("PicoCamPortableOverlay.kt 必须分别驱动快门与闪光灯球冠模式", overlaySource.contains("BUTTON_KIND_SHUTTER") && overlaySource.contains("BUTTON_KIND_FLASH"))
    }

    @Test
    fun proCameraCncChassisAndKnurledWheelPbrUpgradesPassContracts() {
        val wheelSrc = KnurledCylinderWheelShader.SOURCE
        val chassisSrc = CncChassisShader.SOURCE

        // 1. KnurledCylinderWheelShader 跨级 PBR 契约：GGX 各向异性高光、拉丝微纹、槽口接触 AO、梯形截面法线与陀螺仪倾角
        assertTrue("KnurledCylinderWheelShader 应包含 Filament GGX 各向异性高光 ggxAnisotropic", wheelSrc.contains("ggxAnisotropic"))
        assertTrue("KnurledCylinderWheelShader 应包含齿脊拉丝微纹 brushedMicroGrain", wheelSrc.contains("brushedMicroGrain"))
        assertTrue("KnurledCylinderWheelShader 应包含深邃槽口接触 AO slotContactAO", wheelSrc.contains("slotContactAO"))
        assertTrue("KnurledCylinderWheelShader 应包含三段式铣削梯形截面 computeTrapezoidProfile", wheelSrc.contains("computeTrapezoidProfile"))
        assertTrue("KnurledCylinderWheelShader 应声明陀螺仪倾角 uniform float2 uTilt;", wheelSrc.contains("uniform float2 uTilt;"))
        assertTrue("KnurledCylinderWheelShader 应包含 0.018 OLED 暗部防色带抖动", wheelSrc.contains("0.018"))
        assertTrue("KnurledCylinderWheelShader 应严格输出 Premultiplied Alpha", wheelSrc.contains("premulRgb"))

        // 2. CncChassisShader 跨级 PBR 契约：双频喷砂微颗粒、45° 倒角捕光、0.018 防色带抖动与 Premultiplied Alpha
        assertTrue("CncChassisShader 应包含双频喷砂微颗粒 beadBlastedGrain", chassisSrc.contains("beadBlastedGrain"))
        assertTrue("CncChassisShader 应包含 45° 精密倒角捕光 chamferRim", chassisSrc.contains("chamferRim"))
        assertTrue("CncChassisShader 应包含 0.018 OLED 暗部防色带抖动", chassisSrc.contains("0.018"))
        assertTrue("CncChassisShader 应严格输出 Premultiplied Alpha", chassisSrc.contains("premulRgb"))

        // 3. 严格遵守零 dFdx / dFdy 与 API 33 安全回退红线
        for (src in listOf(wheelSrc, chassisSrc, CeramicShutterDomeShader.SOURCE, FlameAcrylicFlashCavityShader.SOURCE, MachinedGraphiteCapShader.SOURCE)) {
            assertFalse("AGSL 生产着色器严禁 dFdx", src.contains("dFdx"))
            assertFalse("AGSL 生产着色器严禁 dFdy", src.contains("dFdy"))
        }
        assertEquals(0.018f, KnurledCylinderWheelShader.OLED_DITHER_AMPLITUDE, 0.0001f)
        assertEquals(0.018f, CncChassisShader.OLED_DITHER_AMPLITUDE, 0.0001f)
        assertFalse("KnurledCylinderWheelShader 在 API 32 应安全回退", KnurledCylinderWheelShader.isAgslSupported(32))
        assertTrue("KnurledCylinderWheelShader 在 API 33+ 应启用 AGSL", KnurledCylinderWheelShader.isAgslSupported(33))
        assertFalse("CncChassisShader 在 API 32 应安全回退", CncChassisShader.isAgslSupported(32))
        assertTrue("CncChassisShader 在 API 33+ 应启用 AGSL", CncChassisShader.isAgslSupported(33))

        // 4. Pro 机身精雕材质与全部既有红线（无设置页、无专业模式按钮、变焦滑块与 900ms 焦段胶囊、Pico 1:1 比例、前后置双摄开关）
        val hostSource = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        val proScreenSource = File("src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        assertTrue("DualFormCameraHost 应向滚轮透传陀螺仪 tiltX / tiltY", hostSource.contains("tiltX = tiltX") && hostSource.contains("tiltY = tiltY"))
        assertTrue("DualFormCameraHost 应保留前后置双摄开关 DualViewfinderToggleButton", hostSource.contains("DualViewfinderToggleButton"))
        assertTrue("DualFormCameraHost 应保持 Pico 1:1 与 Pro 3:4 比例契约", hostSource.contains("ViewfinderAspectContract.PICO_ASPECT_RATIO") && hostSource.contains("ViewfinderAspectContract.PRO_ASPECT_RATIO"))
        assertTrue("NotBoringCameraScreen 陶瓷白快门应包含 0.5.dp 清漆捕光", proScreenSource.contains("0.5.dp.toPx()"))
        assertTrue("NotBoringCameraScreen 参数栏与变焦滑块应统一等宽数字 tnum", proScreenSource.contains("fontFeatureSettings = \"tnum\""))
        assertEquals(900L, com.lifecamera.app.ui.camera.ProZoomSliderContract.ZOOM_CAPSULE_HOLD_AFTER_STOP_MS)
        assertFalse("不得出现专业模式按钮文案", hostSource.contains("text = \"专业模式\"") || proScreenSource.contains("text = \"专业模式\""))
        assertFalse("不得出现设置页入口", hostSource.contains("SettingsScreen") || proScreenSource.contains("SettingsScreen"))
    }

    @Test
    fun round8OpticalLensIrisShutterAndTriStateMotionContractsPass() {
        // 1. 光学镀膜镜头转场 PBR v2（OpticalLensTransitionShader）AGSL 红线与 Zeiss T* 镀膜契约
        val lens = OpticalLensTransitionShader
        val lensSrc = lens.SOURCE
        assertEquals(0.018f, lens.OLED_TPDF_DITHER_AMPLITUDE, 0.0001f)
        assertEquals(0.001f, lens.IDLE_SKIP_THRESHOLD, 0.0001f)
        assertTrue("光学镀膜微光峰值透明度必须克制 <= 0.18f", lens.COATING_PEAK_OPACITY_MAX <= 0.18f)
        assertFalse("API 32 应安全回退", lens.isAgslSupported(32))
        assertTrue("API 33+ 应启用 AGSL", lens.isAgslSupported(33))
        assertTrue("静止态 progress=0 应跳过 GPU 合成", lens.shouldSkipEffect(0f))
        assertTrue("静止态 progress=0.001 应跳过 GPU 合成", lens.shouldSkipEffect(0.001f))
        assertTrue("静止态 progress=1.0 应跳过 GPU 合成", lens.shouldSkipEffect(1f))
        assertFalse("过渡态 progress=0.12 不应跳过", lens.shouldSkipEffect(0.12f))

        // Android 13+ AGSL 生产红线：零 dFdx/dFdy、Premultiplied Alpha、0.018 TPDF 抖动、Zeiss T* 镀膜、消光螺纹与球面曲率柔光晕
        assertFalse("OpticalLensTransitionShader 严禁 dFdx", lensSrc.contains("dFdx"))
        assertFalse("OpticalLensTransitionShader 严禁 dFdy", lensSrc.contains("dFdy"))
        assertTrue("OpticalLensTransitionShader 必须严格输出 Premultiplied Alpha", lensSrc.contains("bladePremul") && lensSrc.contains("min(clamp(finalPremul"))
        assertTrue("OpticalLensTransitionShader 必须包含 0.018 TPDF OLED 暗部防色带抖动", lensSrc.contains("0.018") && lensSrc.contains("tpdfA - tpdfB"))
        assertTrue("OpticalLensTransitionShader 必须包含 Zeiss T* 冷青/暗紫菲涅尔镀膜色散", lensSrc.contains("zeissCyan") && lensSrc.contains("zeissViolet") && lensSrc.contains("coatingFresnel") && lensSrc.contains("coatingGlint"))
        assertTrue("OpticalLensTransitionShader 必须包含镜头桶内壁消光螺纹微质感 baffleGrooves", lensSrc.contains("baffleGrooves"))
        assertTrue("OpticalLensTransitionShader 必须包含球面镜片曲率柔光晕 sphericalCurvatureHalo", lensSrc.contains("sphericalCurvatureHalo"))
        assertTrue("OpticalLensTransitionShader 必须包含相邻叶片重叠接触 AO bladeOverlapAO", lensSrc.contains("bladeOverlapAO"))

        // 2. 8 叶片枪灰阳极氧化机械光圈隔膜（IrisShutterContract & IrisShutterOverlay）契约
        val iris = com.lifecamera.app.ui.components.IrisShutterContract
        assertEquals(8, iris.BLADE_COUNT)
        assertEquals(0.005f, iris.IDLE_ZERO_RESIDUE_THRESHOLD, 0.0001f)
        assertEquals(0.5f, iris.INNER_BEVEL_STROKE_DP, 0.0001f)
        assertEquals(0xFF17191EL, iris.BLADE_GUNMETAL_DARK_HEX)
        assertEquals(0xFF242830L, iris.BLADE_GUNMETAL_LIGHT_HEX)
        assertFalse("完全张开态（0f）必须零残留跳过绘制", iris.shouldRender(0f))
        assertFalse("阈值内（0.005f）必须零残留跳过绘制", iris.shouldRender(0.005f))
        assertFalse("NaN 必须安全跳过绘制", iris.shouldRender(Float.NaN))
        assertTrue("闭合途中（0.5f）应正常渲染 8 叶片光圈", iris.shouldRender(0.5f))

        // 非对称机械节拍校验：闭合阶段凌厉迅捷（中段闭合度高于张开缓冲阶段），首尾边界严格归 0 / 1
        assertEquals(0f, iris.mapMechanicalClosure(0f, isOpening = false), 0.0001f)
        assertEquals(1f, iris.mapMechanicalClosure(1f, isOpening = false), 0.0001f)
        assertEquals(0f, iris.mapMechanicalClosure(0f, isOpening = true), 0.0001f)
        assertEquals(1f, iris.mapMechanicalClosure(1f, isOpening = true), 0.0001f)
        val closeMid = iris.mapMechanicalClosure(0.45f, isOpening = false)
        val openMid = iris.mapMechanicalClosure(0.45f, isOpening = true)
        assertTrue("闭合节拍应比张开缓冲更凌厉迅捷 (close=$closeMid, open=$openMid)", closeMid > openMid)
        assertTrue("机械光圈闭合旋转角应随闭合度单调增加", iris.computeBladeRotationRad(0.8f) > iris.computeBladeRotationRad(0.2f))

        val irisFileSrc = File("src/main/java/com/lifecamera/app/ui/components/IrisShutterOverlay.kt").readText()
        assertTrue("IrisShutterOverlay 必须复用 Path 避免每帧分配", irisFileSrc.contains("remember { Array(IrisShutterContract.BLADE_COUNT) { Path() } }"))
        assertTrue("IrisShutterOverlay 必须包含枪灰阳极氧化钢片、重叠 AO 与 0.5dp 内缘冷银倒角", irisFileSrc.contains("BLADE_GUNMETAL_DARK_HEX") && irisFileSrc.contains("OVERLAP_CONTACT_AO_HEX") && irisFileSrc.contains("INNER_BEVEL_STROKE_DP"))
        assertFalse("IrisShutterOverlay 不得拦截触摸事件", irisFileSrc.contains("pointerInput") || irisFileSrc.contains(".clickable"))

        // 3. CameraMotionTokens 第 8 轮物理弹簧参数边界与三态变形光学编排校验
        assertTrue("光圈闭合弹簧应为高刚度近临界阻尼", CameraMotionTokens.IrisShutterCloseSpring.dampingRatio in 0.85f..1.0f && CameraMotionTokens.IrisShutterCloseSpring.stiffness >= 1500f)
        assertTrue("光圈张开弹簧应为轻微欠阻尼物理缓冲", CameraMotionTokens.IrisShutterOpenSpring.dampingRatio in 0.65f..0.85f && CameraMotionTokens.IrisShutterOpenSpring.stiffness in 400f..900f)
        assertTrue("三态光学转场弹簧应在临界略欠阻尼安全区间", CameraMotionTokens.OpticalTransitionSpring.dampingRatio in 0.75f..0.95f && CameraMotionTokens.OpticalTransitionSpring.stiffness in 300f..600f)

        // 三处静止态（画廊 0/0、Pico 1/0、Pro 1/1）光学转场必须严格归零，过渡态克制升起
        assertEquals(0f, CameraMotionTokens.computeTriStateOpticalTransitionProgress(0f, 0f), 0.0001f)
        assertEquals(0f, CameraMotionTokens.computeTriStateOpticalTransitionProgress(1f, 0f), 0.0001f)
        assertEquals(0f, CameraMotionTokens.computeTriStateOpticalTransitionProgress(1f, 1f), 0.0001f)
        val entryMidOpt = CameraMotionTokens.computeTriStateOpticalTransitionProgress(0.5f, 0f)
        val morphMidOpt = CameraMotionTokens.computeTriStateOpticalTransitionProgress(1f, 0.5f)
        assertTrue("画廊下拉进入 Pico 过渡中段应浮现克制光学镀膜转场: $entryMidOpt", entryMidOpt in 0.05f..CameraMotionTokens.TRI_STATE_OPTICAL_PEAK_PROGRESS)
        assertTrue("Pico ↔ Pro 变形中段应浮现克制光学镀膜转场: $morphMidOpt", morphMidOpt in 0.08f..CameraMotionTokens.TRI_STATE_OPTICAL_PEAK_PROGRESS)

        // 1:1 ↔ 3:4 取景框比例插值单调连续且边界精准
        assertEquals(1.0f, CameraMotionTokens.computeInterpolatedViewfinderAspectRatio(0f), 0.0001f)
        assertEquals(1.0f, CameraMotionTokens.computeInterpolatedViewfinderAspectRatio(0.15f), 0.0001f)
        assertEquals(0.875f, CameraMotionTokens.computeInterpolatedViewfinderAspectRatio(0.50f), 0.005f)
        assertEquals(0.75f, CameraMotionTokens.computeInterpolatedViewfinderAspectRatio(0.85f), 0.0001f)
        assertEquals(0.75f, CameraMotionTokens.computeInterpolatedViewfinderAspectRatio(1.0f), 0.0001f)

        // 机械光圈静止态严格归零
        assertEquals(0f, CameraMotionTokens.computeMechanicalIrisClosure(1f, 0f), 0.0001f)
        assertTrue("拍照快门触发时应驱动机械光圈闭合", CameraMotionTokens.computeMechanicalIrisClosure(1f, 0.95f) >= 0.95f)

        // 4. DualFormCameraHost 集成、零分配 remember 缓存、静止态跳过与既有红线守护
        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue("DualFormCameraHost 必须 remember 缓存 OpticalLensTransitionShader", hostSrc.contains("val opticalLensShader = remember { OpticalLensTransitionShader.createRuntimeShaderOrNull() }"))
        assertTrue("DualFormCameraHost 必须在静止态跳过 OpticalLensTransitionShader GPU 合成", hostSrc.contains("OpticalLensTransitionShader.IDLE_SKIP_THRESHOLD"))
        assertTrue("DualFormCameraHost 必须集成 8 叶片机械光圈 IrisShutterOverlay", hostSrc.contains("IrisShutterOverlay("))
        assertFalse("DualFormCameraHost 严禁使用 fadeIn/fadeOut/Crossfade", hostSrc.contains("fadeIn(") || hostSrc.contains("fadeOut(") || hostSrc.contains("Crossfade("))
    }

    @Test
    fun round10DualPhotoOpticalFrameGeometryExifAndOomContractsPass() {
        val geom = com.lifecamera.app.data.DualCompositeGeometryContract
        val aspect = com.lifecamera.app.camera.ViewfinderAspectContract

        // 1. 主图按 1:1（Pico）与 3:4（Pro）居中无畸变裁剪几何精度校验
        val sensorDimensions = listOf(4000 to 3000, 3000 to 4000, 1920 to 1080, 1080 to 1920)
        for ((w, h) in sensorDimensions) {
            val picoCrop = geom.computePrimaryCropRect(w, h, aspect.PICO_ASPECT_RATIO)
            assertEquals("1:1 主图裁剪宽高比应精确为 1.0", 1.0f, picoCrop.aspectRatio, 0.005f)
            assertTrue("1:1 裁剪必须水平居中", kotlin.math.abs((w - picoCrop.right) - picoCrop.left) <= 1)
            assertTrue("1:1 裁剪必须垂直居中", kotlin.math.abs((h - picoCrop.bottom) - picoCrop.top) <= 1)

            val proCrop = geom.computePrimaryCropRect(w, h, aspect.PRO_ASPECT_RATIO)
            assertEquals("3:4 主图裁剪宽高比应精确为 0.75", 0.75f, proCrop.aspectRatio, 0.005f)
            assertTrue("3:4 裁剪必须水平居中", kotlin.math.abs((w - proCrop.right) - proCrop.left) <= 1)
            assertTrue("3:4 裁剪必须垂直居中", kotlin.math.abs((h - proCrop.bottom) - proCrop.top) <= 1)
        }

        // 2. 5 种双摄形态 × 四角锚点在不同分辨率（1080x1080 / 1536x2048 / 3000x4000）下的无越界、零拉伸与等比光学边框校验
        val outputResolutions = listOf(
            1080 to 1080,
            1536 to 2048,
            3000 to 4000,
        )
        for ((outW, outH) in outputResolutions) {
            val shortEdge = minOf(outW, outH).toFloat()
            val expectedOuterRatio = com.lifecamera.app.ui.camera.DualCameraContract.PIP_OUTER_RIM_DP / geom.REFERENCE_SHORT_EDGE_DP
            val expectedInnerRatio = com.lifecamera.app.ui.camera.DualCameraContract.PIP_INNER_SEAM_DP / geom.REFERENCE_SHORT_EDGE_DP
            val expectedSplitBarRatio = com.lifecamera.app.ui.camera.DualCameraContract.SPLIT_OPTICAL_BAR_DP / geom.REFERENCE_SHORT_EDGE_DP

            for (shape in com.lifecamera.app.ui.camera.DualLayoutShape.entries) {
                for (anchor in com.lifecamera.app.ui.camera.PipAnchor.entries) {
                    val layout = geom.computeLayoutForOutputSize(outW, outH, shape, anchor)
                    val opt = layout.opticalMetrics

                    // 光学边框线宽与输出短边保持恒定精致比例，绝不糊成粗黑边
                    assertEquals(
                        "外层冷银光学描边应与短边严格等比 (${outW}x${outH})",
                        expectedOuterRatio,
                        opt.outerRimPx / shortEdge,
                        0.0005f,
                    )
                    assertEquals(
                        "内层深暗装配缝应与短边严格等比 (${outW}x${outH})",
                        expectedInnerRatio,
                        opt.innerSeamPx / shortEdge,
                        0.0005f,
                    )
                    assertEquals(
                        "50/50 阳极氧化隔断条应与短边严格等比 (${outW}x${outH})",
                        expectedSplitBarRatio,
                        opt.splitOpticalBarPx / shortEdge,
                        0.0005f,
                    )
                    assertTrue(
                        "双层投影环境影扩散应严格大于近场接触影",
                        opt.ambientShadowExpandPx > opt.contactShadowExpandPx && opt.contactShadowExpandPx > 0f,
                    )
                    assertTrue("环境影分层应至少 4 阶以保证柔和扩散", opt.ambientShadowLayers >= 4)

                    if (shape.isSplit) {
                        val r1 = requireNotNull(layout.splitPrimaryRect)
                        val r2 = requireNotNull(layout.splitSecondaryRect)
                        val div = requireNotNull(layout.splitDividerRect)
                        assertTrue("分屏主半幅不越界", r1.left >= 0f && r1.top >= 0f && r1.right <= outW + 0.5f && r1.bottom <= outH + 0.5f)
                        assertTrue("分屏副半幅不越界", r2.left >= 0f && r2.top >= 0f && r2.right <= outW + 0.5f && r2.bottom <= outH + 0.5f)
                        assertTrue("分屏隔断条宽/高应为正值", div.width > 0f && div.height > 0f)
                        // 副图无畸变居中裁切纵横比与分屏副半幅严格一致
                        val secCrop = geom.computeSecondaryCropRect(secondaryWidth = 3000, secondaryHeight = 4000, layout = layout)
                        assertEquals(
                            "分屏副图裁切应与副半幅零拉伸一致",
                            r2.width / r2.height,
                            secCrop.width.toFloat() / secCrop.height.toFloat(),
                            0.01f,
                        )
                    } else {
                        val pip = requireNotNull(layout.pipRect)
                        assertTrue("PiP 左上不越界", pip.left >= 0f && pip.top >= 0f)
                        assertTrue("PiP 右下不越界", pip.right <= outW + 0.5f && pip.bottom <= outH + 0.5f)
                        assertEquals(
                            "PiP 形状比例应匹配 ${shape.code}",
                            shape.pipAspectRatio,
                            pip.width / pip.height,
                            0.02f,
                        )
                        // 副图无畸变居中裁切纵横比与 PiP 窗严格一致
                        val secCrop = geom.computeSecondaryCropRect(secondaryWidth = 4000, secondaryHeight = 3000, layout = layout)
                        assertEquals(
                            "PiP 副图裁切应与悬浮窗零拉伸一致",
                            pip.width / pip.height,
                            secCrop.width.toFloat() / secCrop.height.toFloat(),
                            0.01f,
                        )
                    }
                }
            }
        }

        // 高分辨率（3000px）边框像素线宽应严格大于低分辨率（1080px），保持跨分辨率视觉等比
        val opt1080 = geom.computeOpticalFrameMetrics(1080, 1080)
        val opt3000 = geom.computeOpticalFrameMetrics(3000, 4000)
        assertTrue("3000x4000 外层冷银描边像素应大于 1080x1080", opt3000.outerRimPx > opt1080.outerRimPx)
        assertTrue("3000x4000 内层装配缝像素应大于 1080x1080", opt3000.innerSeamPx > opt1080.innerSeamPx)
        assertTrue("3000x4000 分屏隔断条像素应大于 1080x1080", opt3000.splitOpticalBarPx > opt1080.splitOpticalBarPx)

        // 3. 双摄合成 EXIF 完整保真标签白名单与 ORIENTATION_NORMAL 规范化契约校验
        val preservedList = com.lifecamera.app.data.PhotoStorage.PRESERVED_EXIF_TAGS
        val requiredTags = listOf(
            androidx.exifinterface.media.ExifInterface.TAG_DATETIME_ORIGINAL,
            androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH,
            androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM,
            androidx.exifinterface.media.ExifInterface.TAG_F_NUMBER,
            androidx.exifinterface.media.ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY,
            androidx.exifinterface.media.ExifInterface.TAG_EXPOSURE_TIME,
            androidx.exifinterface.media.ExifInterface.TAG_MAKE,
            androidx.exifinterface.media.ExifInterface.TAG_MODEL,
            androidx.exifinterface.media.ExifInterface.TAG_GPS_LATITUDE,
            androidx.exifinterface.media.ExifInterface.TAG_GPS_LONGITUDE,
        )
        for (tag in requiredTags) {
            assertTrue("EXIF 保真白名单必须包含 $tag", preservedList.contains(tag))
        }

        val sampleSourceExif = mapOf(
            androidx.exifinterface.media.ExifInterface.TAG_DATETIME_ORIGINAL to "2026:12:29 10:30:00",
            androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH to "6800/1000",
            androidx.exifinterface.media.ExifInterface.TAG_F_NUMBER to "1.78",
            androidx.exifinterface.media.ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY to "200",
            androidx.exifinterface.media.ExifInterface.TAG_EXPOSURE_TIME to "0.008",
            androidx.exifinterface.media.ExifInterface.TAG_MAKE to "Google",
            androidx.exifinterface.media.ExifInterface.TAG_MODEL to "Pixel 9 Pro",
            androidx.exifinterface.media.ExifInterface.TAG_GPS_LATITUDE to "31/1,14/1,2400/100",
            androidx.exifinterface.media.ExifInterface.TAG_GPS_LONGITUDE to "121/1,28/1,1200/100",
            androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION to androidx.exifinterface.media.ExifInterface.ORIENTATION_ROTATE_90.toString(),
        )
        val normalizedExif = com.lifecamera.app.data.PhotoStorage.normalizePreservedExifAttributes(
            sourceAttributes = sampleSourceExif,
            fallbackFocalLengthMm = 35,
            fallbackTimestampMillis = 1_798_540_200_000L,
        )
        assertEquals("2026:12:29 10:30:00", normalizedExif[androidx.exifinterface.media.ExifInterface.TAG_DATETIME_ORIGINAL])
        assertEquals("6800/1000", normalizedExif[androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH])
        assertEquals("35", normalizedExif[androidx.exifinterface.media.ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM])
        assertEquals("1.78", normalizedExif[androidx.exifinterface.media.ExifInterface.TAG_F_NUMBER])
        assertEquals("200", normalizedExif[androidx.exifinterface.media.ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY])
        assertEquals("0.008", normalizedExif[androidx.exifinterface.media.ExifInterface.TAG_EXPOSURE_TIME])
        assertEquals("Google", normalizedExif[androidx.exifinterface.media.ExifInterface.TAG_MAKE])
        assertEquals("Pixel 9 Pro", normalizedExif[androidx.exifinterface.media.ExifInterface.TAG_MODEL])
        assertEquals("31/1,14/1,2400/100", normalizedExif[androidx.exifinterface.media.ExifInterface.TAG_GPS_LATITUDE])
        assertEquals(
            "成片已正向烘焙像素，EXIF Orientation 必须严格规范化为 ORIENTATION_NORMAL",
            androidx.exifinterface.media.ExifInterface.ORIENTATION_NORMAL.toString(),
            normalizedExif[androidx.exifinterface.media.ExifInterface.TAG_ORIENTATION],
        )

        // 4. DualPhotoCompositor 源码级防 OOM 资源回收、抗锯齿渲染、光学双层镜框与完整 EXIF 复制契约校验
        val compositorSrc = File("src/main/java/com/lifecamera/app/data/DualPhotoCompositor.kt").readText()
        assertTrue(
            "DualPhotoCompositor 必须启用高精度抗锯齿与位图滤波 Paint",
            compositorSrc.contains("Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG"),
        )
        assertTrue(
            "DualPhotoCompositor 必须实现双层投影、双层光学镜框与阳极氧化分屏隔断条",
            compositorSrc.contains("drawDualLayerOpticalShadow(") &&
                compositorSrc.contains("drawDualLayerOpticalFrame(") &&
                compositorSrc.contains("drawAnodizedSplitDivider("),
        )
        assertTrue(
            "DualPhotoCompositor 必须通过 PhotoStorage 完整读取并回写主摄 EXIF",
            compositorSrc.contains("PhotoStorage.readPreservedExifAttributes(") &&
                compositorSrc.contains("PhotoStorage.normalizePreservedExifAttributes(") &&
                compositorSrc.contains("PhotoStorage.writeExifAttributes("),
        )
        assertTrue(
            "DualPhotoCompositor 必须在 finally 块中检查 !isRecycled 并严格回收中间 Bitmap 防 OOM",
            compositorSrc.contains("finally {") &&
                compositorSrc.contains("!primaryBitmap.isRecycled") &&
                compositorSrc.contains("!composed.isRecycled") &&
                compositorSrc.contains(".recycle()"),
        )
    }

    @Test
    fun round11PhotoRatingEngineV2CritiqueAndAmbientAntiMuddyContractsPass() {
        val model = com.lifecamera.app.data.PhotoDecisionModel
        val w = 72
        val h = 72
        val noonMeta = CaptureSceneMeta(hourOfDay = 13, zoomRatio = 1f, filmStyleCode = "CLASSIC")
        val goldenCraftMeta = CaptureSceneMeta(
            hourOfDay = 18,
            zoomRatio = 1f,
            filmStyleCode = "FUJI",
            focalLengthMm = 35,
            apertureFNumber = 1.8f,
        )

        // 1. 构造退化合成像素矩阵：纯黑、纯白过曝、纯灰平板、低对比模糊图
        val pureBlack = IntArray(w * h) { 0xFF020202.toInt() }
        val pureWhite = IntArray(w * h) { 0xFFFCFCFC.toInt() }
        val flatGray = IntArray(w * h) { 0xFF848484.toInt() }
        val blurryLowContrast = IntArray(w * h) { idx ->
            val x = idx % w
            val y = idx / w
            val v = (118 + ((x + y) * 14 / (w + h))).coerceIn(0, 255)
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }

        // 2. 构造高水准摄影合成像素矩阵：深邃蓝调暗部 + 暖金通透高光（互补冷暖和谐）+ 位于 (2/3, 1/3) 三分交叉点的锐利微反差主体
        val highCraftPixels = IntArray(w * h)
        val focalX = w * 2f / 3f
        val focalY = h * 1f / 3f
        for (y in 0 until h) {
            for (x in 0 until w) {
                val ny = y.toFloat() / (h - 1)
                // 背景：上冷蓝暮色 → 中段柔暖金 → 下深邃蓝黑前景（完整 5%~95% 动态范围且不死黑不过曝）
                var r = (24f + ny * 18f + (1f - kotlin.math.abs(ny - 0.38f) * 2.2f).coerceIn(0f, 1f) * 175f)
                var g = (34f + (1f - ny) * 48f + (1f - kotlin.math.abs(ny - 0.38f) * 2.2f).coerceIn(0f, 1f) * 120f)
                var b = (62f + (1f - ny) * 112f - (1f - kotlin.math.abs(ny - 0.38f) * 2.2f).coerceIn(0f, 1f) * 35f)

                // 在三分线交叉点 (2/3, 1/3) 放置高微反差锐利纹理主体（模拟清晰合焦主体 + 周围留白呼吸感）
                val dx = x - focalX
                val dy = y - focalY
                val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                if (dist <= 11.5f) {
                    val checker = if (((x + y) and 1) == 0) 1f else -1f
                    val ringEdge = if (dist in 8.5f..11.5f) 1f else 0f
                    r = (210f + checker * 36f + ringEdge * 32f)
                    g = (152f + checker * 32f + ringEdge * 28f)
                    b = (78f - checker * 18f)
                }
                val ri = r.toInt().coerceIn(8, 246)
                val gi = g.toInt().coerceIn(8, 246)
                val bi = b.toInt().coerceIn(8, 246)
                highCraftPixels[y * w + x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
            }
        }

        val blackMetrics = model.analyzeMetrics(pureBlack, w, h)
        val whiteMetrics = model.analyzeMetrics(pureWhite, w, h)
        val blurryMetrics = model.analyzeMetrics(blurryLowContrast, w, h)
        val craftMetrics = model.analyzeMetrics(highCraftPixels, w, h)

        // 指标归一化与区分度校验
        assertTrue("高水准合成图三分法焦点应显著高于低对比糊图", craftMetrics.ruleOfThirdsFocus > blurryMetrics.ruleOfThirdsFocus + 0.35f)
        assertTrue("高水准合成图动态范围应显著高于纯黑与纯白过曝", craftMetrics.tonalDynamicRange > blackMetrics.tonalDynamicRange + 0.50f && craftMetrics.tonalDynamicRange > whiteMetrics.tonalDynamicRange + 0.50f)
        assertTrue("高水准合成图微反差锐度应显著高于糊图", craftMetrics.microContrastAcutance > blurryMetrics.microContrastAcutance + 0.35f)
        assertTrue("高水准合成图色彩和谐度应处于高区间", craftMetrics.colorHarmony >= 0.65f)

        val blackRating = PhotoRatingEngine.rateFromArgb(pureBlack, w, h, noonMeta, ratedAtMillis = 100L)
        val whiteRating = PhotoRatingEngine.rateFromArgb(pureWhite, w, h, noonMeta, ratedAtMillis = 100L)
        val grayRating = PhotoRatingEngine.rateFromArgb(flatGray, w, h, noonMeta, ratedAtMillis = 100L)
        val blurryRating = PhotoRatingEngine.rateFromArgb(blurryLowContrast, w, h, noonMeta, ratedAtMillis = 100L)
        val craftRating = PhotoRatingEngine.rateFromArgb(highCraftPixels, w, h, goldenCraftMeta, ratedAtMillis = 100L)

        // 退化图必须落在普通/高级，高质量合成图必须显著高于退化图并触达高阶稀有度
        assertTrue("纯黑图应落在普通/高级，实际=${blackRating.resolvedRarity()}", blackRating.resolvedRarity().ordinal <= PhotoRarity.UNCOMMON.ordinal)
        assertTrue("纯白过曝图应落在普通/高级，实际=${whiteRating.resolvedRarity()}", whiteRating.resolvedRarity().ordinal <= PhotoRarity.UNCOMMON.ordinal)
        assertEquals("纯灰平墙应为普通级", PhotoRarity.COMMON, grayRating.resolvedRarity())
        assertTrue("低对比糊图应落在普通/高级，实际=${blurryRating.resolvedRarity()}", blurryRating.resolvedRarity().ordinal <= PhotoRarity.UNCOMMON.ordinal)
        assertTrue(
            "高质量合成图应显著高于退化图并触达史诗/传说/神话，实际=${craftRating.resolvedRarity()} (${craftRating.rateScore})",
            craftRating.resolvedRarity().ordinal >= PhotoRarity.EPIC.ordinal &&
                craftRating.rateScore > blurryRating.rateScore + 0.45f,
        )

        // 3. 确定性复现校验：同一像素与元信息多次评分结果 100% 一致
        val craftRatingRepeat = PhotoRatingEngine.rateFromArgb(highCraftPixels, w, h, goldenCraftMeta, ratedAtMillis = 100L)
        assertEquals("同一照片多次评分结果必须完全确定可复现", craftRating, craftRatingRepeat)

        // 双摄语境加成与焦点轴识别校验
        val dualMeta = goldenCraftMeta.copy(isDualCamera = true)
        val dualCraftRating = PhotoRatingEngine.rateFromArgb(highCraftPixels, w, h, dualMeta, ratedAtMillis = 100L)
        assertTrue("双摄同框语境应带来克制正向加权", dualCraftRating.rateScore >= craftRating.rateScore)
        assertEquals(
            "双摄同框有效画面应匹配双摄瞬间主焦点轴",
            com.lifecamera.app.data.PhotoVisualFocusAxis.DUAL_CAMERA,
            model.resolvePrimaryFocusAxis(craftMetrics, dualMeta),
        )

        // 4. 7 级稀有度边界映射稳定性与非线性决策曲线单调性校验
        val boundaryScores = listOf(
            0.00f to PhotoRarity.COMMON,
            0.419f to PhotoRarity.COMMON,
            0.42f to PhotoRarity.UNCOMMON,
            0.539f to PhotoRarity.UNCOMMON,
            0.54f to PhotoRarity.RARE,
            0.659f to PhotoRarity.RARE,
            0.66f to PhotoRarity.ARTIFACT,
            0.759f to PhotoRarity.ARTIFACT,
            0.76f to PhotoRarity.EPIC,
            0.849f to PhotoRarity.EPIC,
            0.85f to PhotoRarity.LEGENDARY,
            0.929f to PhotoRarity.LEGENDARY,
            0.93f to PhotoRarity.MYTHIC,
            1.00f to PhotoRarity.MYTHIC,
        )
        for ((score, expectedTier) in boundaryScores) {
            assertEquals("分数 $score 应稳定映射到 $expectedTier", expectedTier, PhotoRarity.fromRateScore(score))
        }
        var prevCurved = -1f
        for (step in 0..20) {
            val raw = step / 20f
            val curved = model.applyNonlinearDecisionCurve(raw)
            assertTrue("非线性曲线应严格位于 [0, 1]", curved in 0f..1f)
            assertTrue("非线性曲线必须严格单调不减: $prevCurved -> $curved", curved >= prevCurved)
            prevCurved = curved
        }

        // 5. 全部策展评语库 100% 红线扫描（零 /100、零首次类词、零古风老人味禁用词、字数 12..26 字）
        val allCritiques = model.allCritiqueTemplates()
        assertTrue("评语库应覆盖 7 级 × 5 视觉特征维度且丰富多样（>= 70 句）", allCritiques.size >= 70)
        assertEquals("评语库不应存在重复文案", allCritiques.size, allCritiques.toSet().size)
        val extraForbiddenTerms = listOf(
            "/100", "第一次", "初次", "首次",
            "岁月静好", "岁月", "人间烟火", "光阴荏苒", "光阴", "乌丝栏", "宣纸",
            "藏印", "古韵", "沧桑", "朱砂", "跋文", "展签", "入馆", "合匣", "徽章匣", "待发掘", "拾光", "墨韵", "钤印", "雅鉴", "图鉴",
        )
        for (critique in allCritiques) {
            assertTrue(
                "每句评语字数应在 ${model.CRITIQUE_MIN_LENGTH}..${model.CRITIQUE_MAX_LENGTH} 内，实际=${critique.length}: $critique",
                critique.length in model.CRITIQUE_MIN_LENGTH..model.CRITIQUE_MAX_LENGTH,
            )
            assertFalse("内置禁用词守卫不应误报合规评语: $critique", model.containsForbiddenCritiqueTerm(critique))
            for (term in extraForbiddenTerms) {
                assertFalse("评语库严禁包含禁用词 '$term': $critique", critique.contains(term))
            }
        }
        // 验证运行时禁用词守卫对违规字符串生效并安全回退
        assertTrue(model.containsForbiddenCritiqueTerm("综合得分 92/100"))
        assertTrue(model.containsForbiddenCritiqueTerm("第一次拍出岁月静好的感觉"))
        assertFalse(model.containsForbiddenCritiqueTerm(model.sanitizeCritique("第一次拍出岁月静好 95/100")))

        // 6. PhotoAmbientColorExtractor 极暗 / 灰暗 / 脏色噪点抗脏色与保纯钳制契约校验
        val extractor = com.lifecamera.app.data.PhotoAmbientColorExtractor
        val darkNoisyPixels = IntArray(32 * 32) { idx ->
            // 97% 极暗近黑 + 3% 暗黄绿脏色传感器噪点
            if (idx % 33 == 0) 0xFF3E441A.toInt() else 0xFF0A0B0D.toInt()
        }
        val muddyGrayPixels = IntArray(32 * 32) { 0xFF4B4E38.toInt() }
        val pureGrayPixels = IntArray(32 * 32) { 0xFF6E6E6E.toInt() }

        for ((label, sample) in listOf(
            "极暗高噪图" to darkNoisyPixels,
            "暗黄绿脏灰图" to muddyGrayPixels,
            "中性灰图" to pureGrayPixels,
        )) {
            val palette = extractor.extractFromArgb(sample)
            val p = palette.primaryColor
            val s = palette.secondaryColor
            val pLuma = 0.299f * p.red + 0.587f * p.green + 0.114f * p.blue
            val sLuma = 0.299f * s.red + 0.587f * s.green + 0.114f * s.blue
            val pMax = maxOf(p.red, p.green, p.blue)
            val pMin = minOf(p.red, p.green, p.blue)
            val pSat = if (pMax > 0.001f) (pMax - pMin) / pMax else 0f

            assertTrue("$label 主光色明度应收敛在高级暗调区间，实际=$pLuma", pLuma in 0.14f..0.52f)
            assertTrue("$label 副光色明度应收敛在克制暗调区间，实际=$sLuma", sLuma in 0.09f..0.42f)
            assertTrue("$label 主光色饱和度应受控不过溢，实际=$pSat", pSat <= extractor.MAX_AURA_SATURATION + 0.05f)
            assertFalse(
                "$label 主光色不应出现刺眼脏绿偏移 (r=${p.red}, g=${p.green}, b=${p.blue})",
                p.green > p.red + 0.08f && p.green > p.blue + 0.08f,
            )
        }

        // 7. PhotoRatingEngine 防 OOM 解码与回收契约校验
        val ratingEngineSrc = File("src/main/java/com/lifecamera/app/data/PhotoRatingEngine.kt").readText()
        assertTrue(
            "PhotoRatingEngine 必须使用 inSampleSize 控制解码内存并在 finally 中安全 recycle()",
            ratingEngineSrc.contains("inSampleSize = sampleSize") &&
                ratingEngineSrc.contains("finally {") &&
                ratingEngineSrc.contains("!decoded.isRecycled") &&
                ratingEngineSrc.contains(".recycle()"),
        )
    }

    @Test
    fun focusGearRingAndMachinedGraphiteCapPbrV2PassContracts() {
        // 1. FocusGearRingShader PBR v2 AGSL 契约校验
        val gearSrc = FocusGearRingShader.SOURCE
        assertTrue("FocusGearRingShader 必须声明 uResolution", gearSrc.contains("uniform float2 uResolution;"))
        assertTrue("FocusGearRingShader 必须声明 uRingAngleRad", gearSrc.contains("uniform float uRingAngleRad;"))
        assertTrue("FocusGearRingShader 必须声明 uToothExtrusion", gearSrc.contains("uniform float uToothExtrusion;"))
        assertTrue("FocusGearRingShader 必须声明 uRingScale", gearSrc.contains("uniform float uRingScale;"))
        assertTrue("FocusGearRingShader 必须声明陀螺仪倾角 uniform float2 uTilt;", gearSrc.contains("uniform float2 uTilt;"))
        assertTrue("FocusGearRingShader 必须保留 24 齿径向周期", gearSrc.contains("* 24.0"))
        assertTrue("FocusGearRingShader 必须包含三段式 CNC 梯形截面法线 computeTrapezoidProfile", gearSrc.contains("computeTrapezoidProfile"))
        assertTrue("FocusGearRingShader 必须包含 Google Filament GGX 各向异性高光 ggxAnisotropic", gearSrc.contains("ggxAnisotropic"))
        assertTrue("FocusGearRingShader 必须包含阳极氧化喷砂微颗粒 microBeadGrain", gearSrc.contains("microBeadGrain"))
        assertTrue("FocusGearRingShader 必须包含嵌入式 CNC 槽口接触 AO slotContactAO", gearSrc.contains("slotContactAO"))
        assertTrue("FocusGearRingShader 必须包含 0.018 TPDF OLED 防色带抖动", gearSrc.contains("0.018"))
        assertTrue("FocusGearRingShader 必须严格输出 Premultiplied Alpha", gearSrc.contains("clamp(col, 0.0, 1.0) * ringAlpha"))
        assertTrue("FocusGearRingShader 必须定义 half4 main(float2", gearSrc.contains("half4 main(float2"))
        assertEquals(0.018f, FocusGearRingShader.OLED_DITHER_AMPLITUDE, 0.0001f)
        assertFalse("FocusGearRingShader 在 API 32 应安全回退", FocusGearRingShader.isAgslSupported(32))
        assertTrue("FocusGearRingShader 在 API 33+ 应启用 AGSL", FocusGearRingShader.isAgslSupported(33))
        assertEquals(null, FocusGearRingShader.createRuntimeShaderOrNull(32))

        // 2. MachinedGraphiteCapShader PBR v2 AGSL 契约校验
        val capSrc = MachinedGraphiteCapShader.SOURCE
        assertTrue("MachinedGraphiteCapShader 必须声明 uResolution", capSrc.contains("uniform float2 uResolution;"))
        assertTrue("MachinedGraphiteCapShader 必须声明 uPressed", capSrc.contains("uniform float uPressed;"))
        assertTrue("MachinedGraphiteCapShader 必须声明 uHighlighted", capSrc.contains("uniform float uHighlighted;"))
        assertTrue("MachinedGraphiteCapShader 必须声明陀螺仪倾角 uniform float2 uTilt;", capSrc.contains("uniform float2 uTilt;"))
        assertTrue("MachinedGraphiteCapShader 必须包含同心圆车削微刀纹 latheMicroGrooves", capSrc.contains("latheMicroGrooves"))
        assertTrue("MachinedGraphiteCapShader 必须保留物理像素车床微环 sin(r * 1.45)", capSrc.contains("sin(r * 1.45)"))
        assertTrue("MachinedGraphiteCapShader 必须包含 GGX 各向异性旋光高光 ggxAnisotropic 与 anisoRadialHighlight", capSrc.contains("ggxAnisotropic") && capSrc.contains("anisoRadialHighlight"))
        assertTrue("MachinedGraphiteCapShader 必须包含精密 45° 外沿倒角冷银捕光 chamferRim", capSrc.contains("chamferRim"))
        assertTrue("MachinedGraphiteCapShader 必须包含底部装配槽接触 AO slotContactAO", capSrc.contains("slotContactAO"))
        assertTrue("MachinedGraphiteCapShader 必须包含 0.018 TPDF OLED 防色带抖动", capSrc.contains("0.018"))
        assertTrue("MachinedGraphiteCapShader 必须严格输出 Premultiplied Alpha", capSrc.contains("premulRgb"))
        assertTrue("MachinedGraphiteCapShader 必须定义 half4 main(float2", capSrc.contains("half4 main(float2"))
        assertEquals(0.018f, MachinedGraphiteCapShader.OLED_DITHER_AMPLITUDE, 0.0001f)
        assertFalse("MachinedGraphiteCapShader 在 API 32 应安全回退", MachinedGraphiteCapShader.isAgslSupported(32))
        assertTrue("MachinedGraphiteCapShader 在 API 33+ 应启用 AGSL", MachinedGraphiteCapShader.isAgslSupported(33))
        assertEquals(null, MachinedGraphiteCapShader.createRuntimeShaderOrNull(32))

        // 3. 严守零 dFdx / dFdy 生产红线
        for (src in listOf(gearSrc, capSrc)) {
            assertFalse("AGSL 生产着色器严禁 dFdx", src.contains("dFdx"))
            assertFalse("AGSL 生产着色器严禁 dFdy", src.contains("dFdy"))
        }

        // 4. FocusOpticalScaleContract 光学对焦距离单调映射契约校验（0.15m / 0.3m / 0.6m / 1.2m / 3.0m / ∞）
        assertEquals("0.15m", FocusOpticalScaleContract.formatDistanceLabel(0.00f))
        assertEquals("0.3m", FocusOpticalScaleContract.formatDistanceLabel(0.20f))
        assertEquals("0.6m", FocusOpticalScaleContract.formatDistanceLabel(0.40f))
        assertEquals("1.2m", FocusOpticalScaleContract.formatDistanceLabel(0.60f))
        assertEquals("3.0m", FocusOpticalScaleContract.formatDistanceLabel(0.80f))
        assertEquals("∞", FocusOpticalScaleContract.formatDistanceLabel(1.00f))
        // 越界与 NaN 安全钳位
        assertEquals("0.15m", FocusOpticalScaleContract.formatDistanceLabel(-0.5f))
        assertEquals("0.15m", FocusOpticalScaleContract.formatDistanceLabel(Float.NaN))
        assertEquals("∞", FocusOpticalScaleContract.formatDistanceLabel(1.5f))

        // 验证全区间严格单调递增（含有限区间严格递增至无穷远）
        var prevDist = 0f
        for (step in 0..100) {
            val t = step / 100f
            val dist = FocusOpticalScaleContract.distanceMeters(t)
            assertTrue("对焦距离必须单调不减: t=$t, prev=$prevDist, dist=$dist", dist >= prevDist)
            if (t < FocusOpticalScaleContract.INFINITY_THRESHOLD && step > 0) {
                assertTrue("有限对焦区间必须严格递增: t=$t, prev=$prevDist, dist=$dist", dist > prevDist)
            }
            prevDist = dist
        }
        assertTrue(FocusOpticalScaleContract.distanceMeters(1f).isInfinite())

        // 5. NotBoringCameraScreen 与 DualFormCameraHost 零分配缓存复用、陀螺仪 uTilt 联调与等宽数字 tnum 校验
        val proScreenSrc = File("src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        val capFileSrc = File("src/main/java/com/lifecamera/app/shaders/MachinedHardwareCapShader.kt").readText()
        assertTrue("ProManualFocusGearOverlay 应通过 remember + createRuntimeShaderOrNull 零分配复用", proScreenSrc.contains("FocusGearRingShader.createRuntimeShaderOrNull()"))
        assertTrue("ProManualFocusGearOverlay 应传入实时陀螺仪 uTilt", proScreenSrc.contains("shader.setFloatUniform(\"uTilt\""))
        assertTrue("ProManualFocusGearOverlay 应接入 FocusOpticalScaleContract", proScreenSrc.contains("FocusOpticalScaleContract.formatDistanceLabel"))
        assertTrue("MachinedHardwareCapShader Modifier 应通过 remember + createRuntimeShaderOrNull 零分配复用", capFileSrc.contains("MachinedGraphiteCapShader.createRuntimeShaderOrNull()"))
        assertTrue("DualFormCameraHost 应向手动对焦环与石墨盖帽透传 tiltX / tiltY", hostSrc.contains("ProManualFocusGearOverlay(") && hostSrc.contains("tiltX = tiltX"))
    }

    @Test
    fun round16CameraXCaptureStateMachineFocalLengthGenerationGuardAndFocusReticleContractsPass() {
        // 1. CameraCaptureStateMachineContract：合法状态迁移、连点防重入、超时与异常安全复位
        val sm = com.lifecamera.app.ui.camera.CameraCaptureStateMachineContract
        val idle = com.lifecamera.app.ui.camera.CameraCaptureState.IDLE
        val capturing = com.lifecamera.app.ui.camera.CameraCaptureState.CAPTURING
        val processing = com.lifecamera.app.ui.camera.CameraCaptureState.PROCESSING

        assertTrue("IDLE 状态应允许快门点击", sm.canAcceptShutterTap(idle))
        assertFalse("CAPTURING 状态应拦截连点重入", sm.canAcceptShutterTap(capturing))
        assertFalse("PROCESSING 状态应拦截连点重入", sm.canAcceptShutterTap(processing))

        assertTrue(sm.canTransition(idle, capturing))
        assertTrue(sm.canTransition(capturing, processing))
        assertTrue(sm.canTransition(processing, idle))
        assertFalse("IDLE 不允许直接跳入 PROCESSING", sm.canTransition(idle, processing))
        assertFalse("PROCESSING 不允许直接跳回 CAPTURING", sm.canTransition(processing, capturing))

        val (s1, ok1) = sm.beginCapture(idle)
        assertTrue(ok1)
        assertEquals(capturing, s1)
        val (s1Retry, ok1Retry) = sm.beginCapture(s1)
        assertFalse("高频连点在 CAPTURING 阶段必须被拦截", ok1Retry)
        assertEquals(capturing, s1Retry)

        val (s2, ok2) = sm.beginProcessing(s1)
        assertTrue(ok2)
        assertEquals(processing, s2)
        val (s2Retry, ok2Retry) = sm.beginCapture(s2)
        assertFalse("高频连点在 PROCESSING 阶段必须被拦截", ok2Retry)
        assertEquals(processing, s2Retry)

        assertEquals(idle, sm.completeCapture(s2))
        assertEquals(idle, sm.resetOnErrorOrTimeout(capturing))
        assertEquals(idle, sm.resetOnErrorOrTimeout(processing))
        assertFalse(sm.isTimedOut(startedAtMs = 1_000L, nowMs = 5_000L))
        assertTrue(sm.isTimedOut(startedAtMs = 1_000L, nowMs = 1_000L + sm.CAPTURE_TIMEOUT_MS))

        // CameraHardwareSession 状态机联调与异常/释放复位
        val session = com.lifecamera.app.ui.camera.CameraHardwareSession(initialHasPermission = true)
        assertEquals(idle, session.captureState)
        assertTrue(session.canAcceptShutterTap())
        assertTrue(session.tryBeginCapture())
        assertEquals(capturing, session.captureState)
        assertFalse(session.canAcceptShutterTap())
        assertFalse(session.tryBeginCapture())
        assertTrue(session.markCaptureProcessing())
        assertEquals(processing, session.captureState)
        assertFalse(session.tryBeginCapture())
        session.releaseCurrentBinding()
        assertEquals("释放硬件绑定时应自动复位未完成的快门状态至 IDLE", idle, session.captureState)
        assertTrue(session.canAcceptShutterTap())

        // 2. OpticalFocalLengthContract：单调性、双向可逆映射、越界/NaN 钳位与格式化
        val focal = com.lifecamera.app.ui.camera.OpticalFocalLengthContract
        val mm05 = focal.zoomRatioToFocalLengthMm(0.5f)
        val mm10 = focal.zoomRatioToFocalLengthMm(1.0f)
        val mm20 = focal.zoomRatioToFocalLengthMm(2.0f)
        val mm50 = focal.zoomRatioToFocalLengthMm(5.0f)
        assertTrue("0.5× 应映射至 12~13mm: $mm05", mm05 in 12..13)
        assertEquals("1.0× 应精确映射至 24mm", 24, mm10)
        assertTrue("2.0× 应映射至 48~50mm: $mm20", mm20 in 48..50)
        assertEquals("5.0× 应精确映射至 120mm", 120, mm50)
        assertTrue("等效焦段必须随变焦倍率严格单调递增", mm05 < mm10 && mm10 < mm20 && mm20 < mm50)

        // 双向映射一致性
        assertEquals(0.5f, focal.focalLengthMmToZoomRatio(12f), 0.01f)
        assertEquals(1.0f, focal.focalLengthMmToZoomRatio(24f), 0.01f)
        assertEquals(2.0f, focal.focalLengthMmToZoomRatio(48f), 0.01f)
        assertEquals(5.0f, focal.focalLengthMmToZoomRatio(120f), 0.01f)

        // NaN / Infinity / 越界值安全钳位
        assertEquals(24, focal.zoomRatioToFocalLengthMm(Float.NaN))
        assertEquals(24, focal.zoomRatioToFocalLengthMm(Float.POSITIVE_INFINITY))
        assertEquals(24, focal.zoomRatioToFocalLengthMm(Float.NEGATIVE_INFINITY))
        assertEquals(focal.MIN_FOCAL_LENGTH_MM, focal.zoomRatioToFocalLengthMm(-3f))
        assertEquals(focal.MAX_FOCAL_LENGTH_MM, focal.zoomRatioToFocalLengthMm(99f))
        assertEquals(1.0f, focal.focalLengthMmToZoomRatio(Float.NaN), 0.001f)
        assertEquals(focal.MIN_ZOOM_RATIO, focal.focalLengthMmToZoomRatio(-50f), 0.001f)
        assertEquals(focal.MAX_ZOOM_RATIO, focal.focalLengthMmToZoomRatio(999f), 0.001f)

        // 格式化输出与会话联动
        assertEquals("24mm", focal.formatFocalLengthMm(24))
        assertEquals("35mm", focal.formatFocalLengthMm(35))
        assertEquals("50mm", focal.formatFocalLengthMm(50))
        assertEquals("120mm", focal.formatFocalLengthMm(120))
        session.updateZoom(2.0f)
        assertEquals(48, session.opticalFocalLengthMm())
        assertEquals("48mm", session.opticalFocalLengthLabel())

        // 3. CameraBindingGenerationGuard：过时异步回调拦截与 invalidate 校验
        val guard = com.lifecamera.app.ui.camera.CameraBindingGenerationGuard()
        val g1 = guard.nextGeneration()
        assertTrue(guard.isCurrent(g1))
        assertTrue(
            guard.shouldAcceptCallback(
                token = g1,
                expectedOwner = com.lifecamera.app.ui.camera.CameraSurfaceOwner.SHARED,
                activeOwner = com.lifecamera.app.ui.camera.CameraSurfaceOwner.SHARED,
            ),
        )
        val g2 = guard.nextGeneration()
        assertTrue("新一代产生后旧世代令牌应立即过时", guard.isStale(g1))
        assertFalse(
            "过时异步回调必须被拦截",
            guard.shouldAcceptCallback(
                token = g1,
                expectedOwner = com.lifecamera.app.ui.camera.CameraSurfaceOwner.SHARED,
                activeOwner = com.lifecamera.app.ui.camera.CameraSurfaceOwner.SHARED,
            ),
        )
        assertTrue(guard.isCurrent(g2))
        assertFalse(
            "owner 不匹配时必须拦截回调",
            guard.shouldAcceptCallback(
                token = g2,
                expectedOwner = com.lifecamera.app.ui.camera.CameraSurfaceOwner.SHARED,
                activeOwner = com.lifecamera.app.ui.camera.CameraSurfaceOwner.NONE,
            ),
        )
        guard.invalidate()
        assertTrue("invalidate 后当前在途世代回调必须全部失效", guard.isStale(g2))

        // 4. 光学对焦测光角标契约与 UI 源码级红线校验（零 fadeIn/fadeOut、Pico 零提示文字、快门防重入接入）
        val reticleContract = com.lifecamera.app.ui.camera.OpticalFocusReticleContract
        assertEquals(0.75f, reticleContract.STROKE_WIDTH_DP, 0.001f)
        assertEquals(1200L, reticleContract.HOLD_DURATION_MS)
        assertFalse("光学对焦角标严禁显示提示文字", reticleContract.SHOW_HINT_TEXT)

        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        val proSrc = File("src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        val sessionSrc = File("src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt").readText()

        assertTrue("DualFormCameraHost 必须接入 OpticalFocusReticle", hostSrc.contains("OpticalFocusReticle("))
        assertTrue("DualFormCameraHost 必须接入 session.tapToFocus(", hostSrc.contains("session.tapToFocus("))
        assertTrue("DualFormCameraHost 快门必须接入 session.canAcceptShutterTap() 防重入", hostSrc.contains("session.canAcceptShutterTap()"))
        assertTrue("DualFormCameraHost 必须监听 Lifecycle.Event.ON_STOP 安全释放", hostSrc.contains("Lifecycle.Event.ON_STOP"))
        assertTrue("NotBoringCameraScreen 必须将焦段映射统一接入 OpticalFocalLengthContract", proSrc.contains("OpticalFocalLengthContract.zoomRatioToFocalLengthMm("))
        assertTrue("CameraHardwareSession 必须接入 CameraBindingGenerationGuard", sessionSrc.contains("CameraBindingGenerationGuard()"))

        val forbiddenTransitions = listOf("fadeIn(", "fadeOut(", "Crossfade(")
        for (token in forbiddenTransitions) {
            assertFalse("DualFormCameraHost 严禁使用 $token", hostSrc.contains(token))
            assertFalse("NotBoringCameraScreen 严禁使用 $token", proSrc.contains(token))
        }
    }

    @Test
    fun round18GyroTiltFilterContractCoversFrameRateInvarianceDeadzoneAndLifecycle() {
        val filter = com.lifecamera.app.ui.motion.GyroTiltFilterContract

        assertEquals(0.004f, filter.DEADZONE, 0.00001f)

        // 1. 60Hz vs 90Hz vs 120Hz 帧率无关收敛一致性（相同 200ms 物理时长后应收敛到同一倾角）
        val target = com.lifecamera.app.ui.motion.GyroTiltFilterContract.TiltSample(x = 0.80f, y = -0.60f)
        var s60 = com.lifecamera.app.ui.motion.GyroTiltFilterContract.TiltSample(0f, 0f)
        repeat(12) { s60 = filter.step(s60, target, dtMs = 200f / 12f) }

        var s90 = com.lifecamera.app.ui.motion.GyroTiltFilterContract.TiltSample(0f, 0f)
        repeat(18) { s90 = filter.step(s90, target, dtMs = 200f / 18f) }

        var s120 = com.lifecamera.app.ui.motion.GyroTiltFilterContract.TiltSample(0f, 0f)
        repeat(24) { s120 = filter.step(s120, target, dtMs = 200f / 24f) }

        assertEquals("60Hz 与 120Hz X 轴收敛必须一致", s60.x, s120.x, 0.002f)
        assertEquals("60Hz 与 120Hz Y 轴收敛必须一致", s60.y, s120.y, 0.002f)
        assertEquals("90Hz 与 120Hz X 轴收敛必须一致", s90.x, s120.x, 0.002f)
        assertEquals("90Hz 与 120Hz Y 轴收敛必须一致", s90.y, s120.y, 0.002f)
        assertTrue("200ms 后应明显向目标收敛", s120.x > 0.65f && s120.y < -0.48f)

        // 2. 微小噪声死区过滤（平放微抖 < 0.004f 严格屏蔽不产生状态抖动）
        val resting = com.lifecamera.app.ui.motion.GyroTiltFilterContract.TiltSample(x = 0.25f, y = -0.15f)
        val jitterTarget = com.lifecamera.app.ui.motion.GyroTiltFilterContract.TiltSample(x = 0.252f, y = -0.149f)
        val afterJitter = filter.step(resting, jitterTarget, dtMs = 8.33f)
        assertEquals("死区内微抖必须被彻底抑制", resting, afterJitter)

        // 3. 越界钳位与 NaN/Infinity 安全归零
        assertEquals(-1f, filter.sanitizeAndClamp(-4.5f), 0.0001f)
        assertEquals(1f, filter.sanitizeAndClamp(3.8f), 0.0001f)
        assertEquals(0f, filter.sanitizeAndClamp(Float.NaN), 0.0001f)
        assertEquals(0f, filter.sanitizeAndClamp(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0f, filter.sanitizeAndClamp(Float.NEGATIVE_INFINITY), 0.0001f)

        val nanSample = filter.normalizeGravitySensor(Float.NaN, Float.POSITIVE_INFINITY)
        assertEquals(0f, nanSample.x, 0.0001f)
        assertEquals(0f, nanSample.y, 0.0001f)

        val clampedFromNan = filter.step(
            current = com.lifecamera.app.ui.motion.GyroTiltFilterContract.TiltSample(Float.NaN, Float.NEGATIVE_INFINITY),
            rawTarget = com.lifecamera.app.ui.motion.GyroTiltFilterContract.TiltSample(5.0f, -5.0f),
            dtMs = 16.67f,
        )
        assertTrue("异常态恢复后 X 必须落于 [-1, 1]", clampedFromNan.x in -1f..1f)
        assertTrue("异常态恢复后 Y 必须落于 [-1, 1]", clampedFromNan.y in -1f..1f)

        // 4. 生命周期暂停态复位与 TactileEngine 省电监听源码级校验
        val paused = filter.resetOnLifecyclePause()
        assertEquals(0f, paused.x, 0.0001f)
        assertEquals(0f, paused.y, 0.0001f)

        val tactileSrc = File("src/main/java/com/lifecamera/app/audio/TactileEngine.kt").readText()
        assertTrue("rememberGyroTilt 必须接入 GyroTiltFilterContract", tactileSrc.contains("GyroTiltFilterContract.step("))
        assertTrue("rememberGyroTilt 必须绑定 LocalLifecycleOwner", tactileSrc.contains("LocalLifecycleOwner.current"))
        assertTrue("rememberGyroTilt 必须在 ON_PAUSE 反注册", tactileSrc.contains("Lifecycle.Event.ON_PAUSE"))
        assertTrue("rememberGyroTilt 必须在 ON_STOP 反注册", tactileSrc.contains("Lifecycle.Event.ON_STOP"))
        assertTrue("rememberGyroTilt 必须在 ON_RESUME 重新注册", tactileSrc.contains("Lifecycle.Event.ON_RESUME"))
        assertTrue("rememberGyroTilt 必须调用 unregisterListener", tactileSrc.contains("unregisterListener(listener)"))
    }

    @Test
    fun round19PhotoPersistenceContractCoversAtomicBackupSelfHealingAndInvalidPruning() {
        val contract = com.lifecamera.app.data.PhotoPersistenceContract
        val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
        val tempDir = File(System.getProperty("java.io.tmpdir"), "life_camera_r19_persist_${System.nanoTime()}")
        tempDir.mkdirs()

        try {
            val primary = File(tempDir, "memories_index.json")
            val backup = File(tempDir, "memories_index.json.bak")

            // 1. 正常原子写 + .bak 滚动双备份（无残余 .tmp 文件）
            val v1Payload = """["rec_1"]"""
            val v2Payload = """["rec_1","rec_2"]"""
            assertTrue("第一版原子写入必须成功", contract.writeAtomicallyWithBackup(primary, backup, v1Payload))
            assertEquals(v1Payload, primary.readText(Charsets.UTF_8))
            assertFalse("初始写入后主文件尚未存在旧版，不应产生空 .bak", backup.exists())
            assertFalse("写入完成后不得残余 .tmp 文件", File(tempDir, "${primary.name}.tmp").exists())

            assertTrue("第二版原子写入必须成功并滚动更新 .bak", contract.writeAtomicallyWithBackup(primary, backup, v2Payload))
            assertEquals(v2Payload, primary.readText(Charsets.UTF_8))
            assertTrue(".bak 必须自动保留上一版合法内容", backup.exists())
            assertEquals(v1Payload, backup.readText(Charsets.UTF_8))
            assertFalse("滚动写入后不得残余 .tmp 文件", File(tempDir, "${primary.name}.tmp").exists())
            assertFalse("滚动写入后不得残余 .bak.tmp 文件", File(tempDir, "${backup.name}.tmp").exists())

            // 2. 主文件截断/乱码时自动回退 .bak 并自愈回写主文件
            primary.writeText("""["rec_1", CORRUPTED_TRUNCATED""", Charsets.UTF_8)
            val healed = contract.readWithBackupFallback(
                primaryFile = primary,
                backupFile = backup,
                parse = { raw -> json.decodeFromString<List<String>>(raw) },
            )
            assertEquals(listOf("rec_1"), healed.value)
            assertEquals(com.lifecamera.app.data.PersistenceRecoverySource.BACKUP_HEALED, healed.source)
            assertTrue("从 .bak 恢复后应自动自愈回写主文件", healed.healedPrimary)
            assertTrue("自愈读取应记录诊断信息", !healed.diagnostic.isNullOrBlank())
            assertEquals("主文件必须已被无损修复为 .bak 内容", v1Payload, primary.readText(Charsets.UTF_8))

            // 3. 主文件与 .bak 双损坏时安全降级返回空集合并记录诊断信息，绝不崩溃
            primary.writeText("{broken_primary", Charsets.UTF_8)
            backup.writeText("{broken_backup", Charsets.UTF_8)
            val degraded = contract.readWithBackupFallback(
                primaryFile = primary,
                backupFile = backup,
                parse = { raw -> json.decodeFromString<List<String>>(raw) },
            )
            assertTrue("双损坏应安全返回空集合", degraded.value.isEmpty())
            assertEquals(com.lifecamera.app.data.PersistenceRecoverySource.EMPTY_FALLBACK, degraded.source)
            assertFalse(degraded.healedPrimary)
            assertTrue("双损坏应记录诊断信息", !degraded.diagnostic.isNullOrBlank())

            // 4. 损坏/0 字节/路径穿越图片记录自动清理，严格保留合法记录原有顺序
            val validPhotoA = File(tempDir, "valid_a.jpg").apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2)) }
            val validPhotoB = File(tempDir, "valid_b.jpg").apply { writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 3, 4)) }
            val emptyPhoto = File(tempDir, "empty.jpg").apply { writeBytes(ByteArray(0)) }
            val missingPhoto = File(tempDir, "missing.jpg")

            val mixedRecords = listOf(
                MemoryRecord(id = "ok_1", photoPath = validPhotoA.absolutePath, note = "a", location = "", timestampMillis = 1000L),
                MemoryRecord(id = "blank_path", photoPath = "   ", note = "", location = "", timestampMillis = 1001L),
                MemoryRecord(id = "traversal_path", photoPath = "${tempDir.absolutePath}/../valid_a.jpg", note = "", location = "", timestampMillis = 1002L),
                MemoryRecord(id = "missing_file", photoPath = missingPhoto.absolutePath, note = "", location = "", timestampMillis = 1003L),
                MemoryRecord(id = "zero_byte", photoPath = emptyPhoto.absolutePath, note = "", location = "", timestampMillis = 1004L),
                MemoryRecord(id = "ok_2", photoPath = validPhotoB.absolutePath, note = "b", location = "", timestampMillis = 1005L),
            )
            val pruned = contract.pruneInvalidImageRecords(mixedRecords)
            assertEquals(listOf("ok_1", "ok_2"), pruned.map { it.id })

            // 5. MemoryRepository 接入原子写、.bak 断电自愈、旧数据迁移与全字段兼容（frameStyle/rating/title/note）
            val repoStoreFile = File(tempDir, "store/memories_index.json")
            val repoBackupFile = File(tempDir, "store/memories_index.json.bak")
            val legacyPrefs = InMemorySharedPreferences()
            val legacyRepo = MemoryRepository(legacyPrefs)
            val legacyRecord = MemoryRecord(
                id = "legacy_mig_1",
                photoPath = validPhotoA.absolutePath,
                note = "海边落日余晖",
                location = "厦门",
                timestampMillis = 1_798_500_000_000L,
                title = "晚风时刻",
                frameStyle = MemoryRecord.FRAME_STYLE_BRUSHED_BRONZE,
                matTheme = MemoryRecord.MAT_THEME_MINT_SALT,
            )
            val brokenLegacyRecord = MemoryRecord(
                id = "legacy_broken_zero",
                photoPath = emptyPhoto.absolutePath,
                note = "",
                location = "",
                timestampMillis = 1_798_499_000_000L,
            )
            legacyRepo.save(PersistedStore(memories = listOf(legacyRecord, brokenLegacyRecord)))

            val atomicRepo = MemoryRepository(
                prefs = legacyPrefs,
                photosDir = tempDir,
                storeFile = repoStoreFile,
                backupFile = repoBackupFile,
                pruneInvalidRecordsOnLoad = true,
            )
            val migratedStore = atomicRepo.load()
            assertEquals("迁移后应保留合法记录并清理 0 字节损坏条目", listOf("legacy_mig_1"), migratedStore.memories.map { it.id })
            assertEquals(MemoryRecord.FRAME_STYLE_BRUSHED_BRONZE, migratedStore.memories.first().frameStyle)
            assertTrue("迁移后应立即落盘主索引文件", repoStoreFile.exists() && repoStoreFile.length() > 0L)

            // 二次写入后应滚动产生 .bak，模拟主索引断电损坏后仍可无损恢复
            atomicRepo.addMemory(
                MemoryRecord(
                    id = "fresh_shot_2",
                    photoPath = validPhotoB.absolutePath,
                    note = "雨后霓虹",
                    location = "",
                    timestampMillis = 1_798_510_000_000L,
                    title = "夜色倒影",
                ),
            )
            assertTrue("二次写入后必须存在 .bak 备份文件", repoBackupFile.exists() && repoBackupFile.length() > 0L)

            repoStoreFile.writeText("{\"memories\":[{\"id\":\"corrupted", Charsets.UTF_8)
            val recoveredStore = atomicRepo.load()
            assertEquals("主文件损坏后应从 .bak 自动无损恢复", listOf("legacy_mig_1"), recoveredStore.memories.map { it.id })
            assertEquals("晚风时刻", recoveredStore.memories.first().title)
            assertEquals("海边落日余晖", recoveredStore.memories.first().note)
            assertEquals(MemoryRecord.FRAME_STYLE_BRUSHED_BRONZE, recoveredStore.memories.first().frameStyle)
            assertTrue("自愈后应保留诊断信息", !atomicRepo.lastRecoveryDiagnostic.isNullOrBlank())
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun round20PhotoDissolveRebuildShaderMicroRefinementContractPasses() {
        val shader = com.lifecamera.app.shaders.PhotoDissolveRebuildShader
        val src = shader.SOURCE

        // 1. 纯净像素针漏斗时长与三段分界常量契约
        assertEquals(1650, shader.TOTAL_DURATION_MS)
        assertEquals(0.22f, shader.STAGE1_END_PROGRESS, 0.0001f)
        assertEquals(0.78f, shader.STAGE2_END_PROGRESS, 0.0001f)
        assertEquals(0.001f, shader.IDLE_START_THRESHOLD, 0.0001f)
        assertEquals(0.995f, shader.COMPLETION_ZERO_THRESHOLD, 0.0001f)
        assertEquals(0.018f, shader.OLED_TPDF_DITHER_AMPLITUDE, 0.0001f)

        // 2. 棱镜丝绸漏斗核心语义：原图真实采样、漏斗收束、RGB 棱镜色散、0.018 TPDF 抖动、首尾早退与零偏导
        assertTrue("应包含真实照片像素采样 uContent.eval", src.contains("uniform shader uContent;") && src.contains("uContent.eval("))
        assertTrue("应包含漏斗收束几何与丝绸 S 形微曲", src.contains("funnelHalfWidth") && src.contains("silkArch"))
        assertTrue("应包含三层棱镜光纤针束与底部光学光核", src.contains("evalPrismaticFunnelStratum") && src.contains("evalBottomOpticalCoreAndRays"))
        assertTrue("应包含 0.018 TPDF OLED 防色带抖动", src.contains("0.018"))
        assertTrue("应严格包含 uProgress 边界安全钳位与首尾早退", src.contains("clamp(uProgress, 0.0, 1.0)") && src.contains("if (p <= 0.001 || p >= 0.995)"))
        assertTrue("应严格采用 Premultiplied Alpha 输出", src.contains("premulRgb"))
        assertFalse("AGSL 源码严禁包含 dFdx", src.contains("dFdx"))
        assertFalse("AGSL 源码严禁包含 dFdy", src.contains("dFdy"))

        // 3. Kotlin 侧像素针瀑布活跃强度边界与中段峰值校验
        assertEquals(0f, shader.computeNeedleCascadeIntensity(0f), 0.0001f)
        assertEquals(0f, shader.computeNeedleCascadeIntensity(0.001f), 0.0001f)
        assertTrue("中段瀑布倾泻期活跃强度应饱满", shader.computeNeedleCascadeIntensity(0.45f) > 0.95f)
        assertTrue("第三段定格期活跃强度应平滑回落", shader.computeNeedleCascadeIntensity(0.90f) in 0.1f..0.7f)
        assertEquals(0f, shader.computeNeedleCascadeIntensity(0.995f), 0.0001f)
        assertEquals(0f, shader.computeNeedleCascadeIntensity(1f), 0.0001f)

        // 4. DarkroomAutoMountContract 对齐校验
        val autoMount = com.lifecamera.app.ui.darkroom.DarkroomAutoMountContract
        assertEquals(shader.TOTAL_DURATION_MS, autoMount.IN_FRAME_DISSOLVE_DURATION_MS)
        assertFalse(autoMount.isInFrameDevelopSettled(0.85f))
        assertTrue(autoMount.isInFrameDevelopSettled(0.995f))
        assertTrue(autoMount.isInFrameDevelopSettled(1.0f))
    }

    // =========================================================================
    // 第 21 轮：Pro 相机胶片色彩科学管线重构（FilmColorScienceContract）
    // =========================================================================

    @Test
    fun round21FilmColorScienceContractProfilesMatricesAndMonotonicityAreValid() {
        val contract = com.lifecamera.app.ui.camera.FilmColorScienceContract
        val styles = com.lifecamera.app.ui.camera.FilmStyle.entries

        // 1. 向后兼容校验：保留全部既有 4 卷预设顺序与 code
        assertEquals(
            listOf("CLASSIC", "WES", "FUJI", "B&W"),
            styles.map { it.code },
        )

        val allProfiles = contract.allStyleProfiles() + contract.CINESTILL_800T_REFERENCE
        assertEquals(styles.size + 1, allProfiles.size)

        // 2. 所有胶片预设矩阵长度为 20、全部有限值、物理参数位于合法区间
        for (profile in allProfiles) {
            assertEquals("${profile.id} 矩阵必须为 20 元素", 20, profile.colorMatrix4x5.size)
            assertTrue(
                "${profile.id} 矩阵所有元素必须为有限值（零 NaN/Infinity）",
                profile.colorMatrix4x5.all { it.isFinite() },
            )
            assertTrue(
                "${profile.id} 颗粒强度必须位于 0f..0.18f",
                profile.grainStrength in 0f..0.18f,
            )
            assertTrue(
                "${profile.id} 应通过完整契约校验",
                contract.isValidProfile(profile),
            )
            // 拷贝防御校验：修改副本不影响原始配置
            val copy = profile.copyColorMatrix4x5()
            copy[0] = -999f
            assertTrue("${profile.id} 修改矩阵副本不应污染原始配置", profile.colorMatrix4x5[0] != -999f)
        }

        // 3. 标准样本校验（中灰、暖肤色、蓝天、暗部、高光）：输出严格位于 0f..1f 且无死黑/全白失真
        val midGray = com.lifecamera.app.ui.camera.FilmColorRgb(0.50f, 0.50f, 0.50f)
        val portraitSkin = com.lifecamera.app.ui.camera.FilmColorRgb(0.76f, 0.58f, 0.48f)
        val blueSky = com.lifecamera.app.ui.camera.FilmColorRgb(0.26f, 0.52f, 0.84f)
        val deepShadow = com.lifecamera.app.ui.camera.FilmColorRgb(0.08f, 0.08f, 0.08f)
        val brightHighlight = com.lifecamera.app.ui.camera.FilmColorRgb(0.94f, 0.92f, 0.88f)
        val samples = listOf(midGray, portraitSkin, blueSky, deepShadow, brightHighlight)

        for (profile in allProfiles) {
            for (sample in samples) {
                val out = contract.applyFilmColorToRgb(sample.r, sample.g, sample.b, profile)
                assertTrue("${profile.id} R 应有限且在 0..1", out.r.isFinite() && out.r in 0f..1f)
                assertTrue("${profile.id} G 应有限且在 0..1", out.g.isFinite() && out.g in 0f..1f)
                assertTrue("${profile.id} B 应有限且在 0..1", out.b.isFinite() && out.b in 0f..1f)
            }
            val midOut = contract.applyFilmColorToRgb(midGray.r, midGray.g, midGray.b, profile)
            val midLuma = contract.computeLuminance(midOut)
            assertTrue("${profile.id} 中灰亮度不应死黑或过曝: $midLuma", midLuma in 0.35f..0.65f)
        }

        // 4. CLASSIC 原片直出卷应为无损恒等映射
        val classic = contract.profileFor(com.lifecamera.app.ui.camera.FilmStyle.CLASSIC)
        assertTrue("CLASSIC 应标记为原片直出", classic.isOriginalBypass)
        assertEquals(0f, classic.grainStrength, 0.0001f)
        for (sample in samples) {
            val out = contract.applyFilmColorToRgb(sample.r, sample.g, sample.b, classic)
            assertEquals(sample.r, out.r, 0.0001f)
            assertEquals(sample.g, out.g, 0.0001f)
            assertEquals(sample.b, out.b, 0.0001f)
        }

        // 5. 不同胶片之间存在清晰可区分的光学色彩签名
        val wes = contract.profileFor(com.lifecamera.app.ui.camera.FilmStyle.WES)
        val fuji = contract.profileFor(com.lifecamera.app.ui.camera.FilmStyle.FUJI)
        val bw = contract.profileFor(com.lifecamera.app.ui.camera.FilmStyle.BW)

        val wesMid = contract.applyFilmColorToRgb(midGray.r, midGray.g, midGray.b, wes)
        val fujiMid = contract.applyFilmColorToRgb(midGray.r, midGray.g, midGray.b, fuji)
        val bwSkin = contract.applyFilmColorToRgb(portraitSkin.r, portraitSkin.g, portraitSkin.b, bw)
        val wesSkin = contract.applyFilmColorToRgb(portraitSkin.r, portraitSkin.g, portraitSkin.b, wes)
        val fujiSky = contract.applyFilmColorToRgb(blueSky.r, blueSky.g, blueSky.b, fuji)
        val wesSky = contract.applyFilmColorToRgb(blueSky.r, blueSky.g, blueSky.b, wes)

        assertTrue("WES 暖调胶彩在中灰上应偏暖（R > B）", wesMid.r > wesMid.b + 0.03f)
        assertTrue("FUJI 青绿日系在中灰上应偏冷青（B > R）", fujiMid.b > fujiMid.r + 0.03f)
        assertTrue("WES 与 FUJI 在中灰样本应有明确色差", contract.computeColorDelta(wesMid, fujiMid) > 0.05f)
        assertTrue("WES 与 CLASSIC 在肤色样本应有明确色差", contract.computeColorDelta(wesSkin, portraitSkin) > 0.04f)
        assertTrue("WES 与 FUJI 在蓝天样本应有明确色差", contract.computeColorDelta(wesSky, fujiSky) > 0.06f)
        assertTrue("B&W 与 WES 在肤色样本应有明确色差", contract.computeColorDelta(bwSkin, wesSkin) > 0.10f)
        assertTrue("电影夜景参考卷应具备显著红橙高光微晕", contract.CINESTILL_800T_REFERENCE.halationStrength >= 0.20f)

        // 6. 银盐黑白卷严格满足 R == G == B、BT.709 权重排序与全区间亮度单调递增
        assertTrue("B&W 应标记为单色黑白卷", bw.isMonochrome)
        val colorfulInputs = listOf(
            com.lifecamera.app.ui.camera.FilmColorRgb(1f, 0f, 0f),
            com.lifecamera.app.ui.camera.FilmColorRgb(0f, 1f, 0f),
            com.lifecamera.app.ui.camera.FilmColorRgb(0f, 0f, 1f),
            portraitSkin,
            blueSky,
            midGray,
        )
        for (rgb in colorfulInputs) {
            val out = contract.applyFilmColorToRgb(rgb.r, rgb.g, rgb.b, bw)
            assertEquals("黑白卷必须满足 R == G", out.r, out.g, 0.00001f)
            assertEquals("黑白卷必须满足 G == B", out.g, out.b, 0.00001f)
        }
        val bwRed = contract.applyFilmColorToRgb(1f, 0f, 0f, bw).r
        val bwGreen = contract.applyFilmColorToRgb(0f, 1f, 0f, bw).r
        val bwBlue = contract.applyFilmColorToRgb(0f, 0f, 1f, bw).r
        assertTrue("BT.709 亮度权重应满足 绿 > 红 > 蓝", bwGreen > bwRed && bwRed > bwBlue)

        val rampSteps = listOf(0.00f, 0.05f, 0.15f, 0.30f, 0.50f, 0.70f, 0.85f, 0.95f, 1.00f)
        var prevLuma = -1f
        for (step in rampSteps) {
            val out = contract.applyFilmColorToRgb(step, step, step, bw)
            assertEquals(out.r, out.g, 0.00001f)
            assertEquals(out.g, out.b, 0.00001f)
            assertTrue("黑白卷亮度应在 $step 处严格单调递增: prev=$prevLuma cur=${out.r}", out.r > prevLuma)
            prevLuma = out.r
        }

        // 7. 异常输入（NaN / Infinity / 越界值）安全容错校验
        val sanitized = contract.applyFilmColorToRgb(Float.NaN, Float.POSITIVE_INFINITY, -0.5f, wes)
        assertTrue(sanitized.r.isFinite() && sanitized.r in 0f..1f)
        assertTrue(sanitized.g.isFinite() && sanitized.g in 0f..1f)
        assertTrue(sanitized.b.isFinite() && sanitized.b in 0f..1f)
        assertEquals(classic, contract.profileForCode("UNKNOWN_CODE"))
        assertEquals(contract.CINESTILL_800T_REFERENCE, contract.profileForCode("CINESTILL_800T"))
    }

    @Test
    fun round22ExposureCompensationContractAndOpticalGridPass() {
        val contract = com.lifecamera.app.ui.camera.ExposureCompensationContract

        // 1. 基础常量契约校验
        assertEquals(-2.0f, contract.DEFAULT_MIN_EV, 0.0001f)
        assertEquals(2.0f, contract.DEFAULT_MAX_EV, 0.0001f)
        assertEquals(0.08f, contract.ZERO_SNAP_THRESHOLD_EV, 0.0001f)
        assertEquals(900L, contract.EV_CAPSULE_HOLD_AFTER_STOP_MS)
        assertEquals(0.5f, contract.GRID_HAIRLINE_STROKE_DP, 0.0001f)

        // 2. 1/3 EV 与 1/6 EV 硬件步进双向精准映射
        val oneThirdRange = com.lifecamera.app.ui.camera.ExposureHardwareRange(-6, 6, 1f / 3f)
        val oneSixthRange = com.lifecamera.app.ui.camera.ExposureHardwareRange(-12, 12, 1f / 6f)
        assertTrue(oneThirdRange.isSupported)
        assertTrue(oneSixthRange.isSupported)

        for (idx in -6..6) {
            val ev = contract.hardwareIndexToEv(idx, oneThirdRange)
            assertEquals("1/3 EV 双向映射索引 $idx 应无损还原", idx, contract.evToHardwareIndex(ev, oneThirdRange))
        }
        for (idx in -12..12) {
            val ev = contract.hardwareIndexToEv(idx, oneSixthRange)
            assertEquals("1/6 EV 双向映射索引 $idx 应无损还原", idx, contract.evToHardwareIndex(ev, oneSixthRange))
        }
        assertEquals(2, contract.evToHardwareIndex(0.7f, oneThirdRange))
        assertEquals(-4, contract.evToHardwareIndex(-1.3f, oneThirdRange))
        assertEquals(4, contract.evToHardwareIndex(0.67f, oneSixthRange))
        assertEquals(-8, contract.evToHardwareIndex(-1.33f, oneSixthRange))

        // 3. 越界、NaN/Infinity 与无效硬件范围零崩溃兜底
        assertEquals(6, contract.evToHardwareIndex(9.5f, oneThirdRange))
        assertEquals(-6, contract.evToHardwareIndex(-9.5f, oneThirdRange))
        assertEquals(0, contract.evToHardwareIndex(Float.NaN, oneThirdRange))
        assertEquals(0, contract.evToHardwareIndex(Float.POSITIVE_INFINITY, oneThirdRange))
        assertEquals(0, contract.evToHardwareIndex(Float.NEGATIVE_INFINITY, oneThirdRange))
        assertEquals(2.0f, contract.hardwareIndexToEv(99, oneThirdRange), 0.001f)
        assertEquals(-2.0f, contract.hardwareIndexToEv(-99, oneThirdRange), 0.001f)

        val unsupportedRanges = listOf(
            com.lifecamera.app.ui.camera.ExposureHardwareRange(0, 0, 1f / 3f),
            com.lifecamera.app.ui.camera.ExposureHardwareRange(6, -6, 1f / 3f),
            com.lifecamera.app.ui.camera.ExposureHardwareRange(-6, 6, 0f),
            com.lifecamera.app.ui.camera.ExposureHardwareRange(-6, 6, -0.33f),
            com.lifecamera.app.ui.camera.ExposureHardwareRange(-6, 6, Float.NaN),
        )
        for (bad in unsupportedRanges) {
            assertFalse("异常硬件范围不应判定为支持: $bad", bad.isSupported)
            assertEquals(0, contract.evToHardwareIndex(1.0f, bad))
            assertEquals(0f, contract.hardwareIndexToEv(3, bad), 0.0001f)
        }

        // 4. 0.0 EV 中心机械磁吸零点区间与命中检测
        assertEquals(0f, contract.applyZeroDetent(0f), 0.0001f)
        assertEquals(0f, contract.applyZeroDetent(-0.08f), 0.0001f)
        assertEquals(0f, contract.applyZeroDetent(0.08f), 0.0001f)
        assertEquals(0f, contract.applyZeroDetent(-0.03f), 0.0001f)
        assertEquals(0f, contract.applyZeroDetent(Float.NaN), 0.0001f)
        assertEquals(0.17f, contract.applyZeroDetent(0.17f), 0.0001f)
        assertEquals(-0.33f, contract.applyZeroDetent(-0.33f), 0.0001f)
        assertTrue(contract.didHitZeroDetent(prevIndex = 1, currentIndex = 0))
        assertTrue(contract.didHitZeroDetent(prevIndex = -1, currentIndex = 0))
        assertFalse(contract.didHitZeroDetent(prevIndex = 0, currentIndex = 0))
        assertFalse(contract.didHitZeroDetent(prevIndex = 0, currentIndex = 1))

        // 5. tnum 专业 EV 读数格式化（杜绝 -0.0 EV 符号抖动，正负号精准对齐）
        assertEquals("0.0 EV", contract.formatEvLabel(0f))
        assertEquals("0.0 EV", contract.formatEvLabel(-0.0f))
        assertEquals("0.0 EV", contract.formatEvLabel(-0.04f))
        assertEquals("0.0 EV", contract.formatEvLabel(0.04f))
        assertEquals("0.0 EV", contract.formatEvLabel(Float.NaN))
        assertEquals("+0.7 EV", contract.formatEvLabel(2f / 3f))
        assertEquals("-1.3 EV", contract.formatEvLabel(-4f / 3f))
        assertEquals("+2.0 EV", contract.formatEvLabel(2.0f))
        assertEquals("-2.0 EV", contract.formatEvLabel(-2.0f))
        assertEquals("0.0", contract.formatCompactEv(-0.02f))
        assertEquals("+0.7", contract.formatCompactEv(2f / 3f))
        assertEquals("-1.3", contract.formatCompactEv(-4f / 3f))

        // 6. ViewfinderGridMode 三态循环状态机
        var gridMode = com.lifecamera.app.ui.camera.ViewfinderGridMode.OFF
        gridMode = gridMode.next()
        assertEquals(com.lifecamera.app.ui.camera.ViewfinderGridMode.RULE_OF_THIRDS, gridMode)
        gridMode = gridMode.next()
        assertEquals(com.lifecamera.app.ui.camera.ViewfinderGridMode.CENTER_CROSSHAIR, gridMode)
        gridMode = gridMode.next()
        assertEquals(com.lifecamera.app.ui.camera.ViewfinderGridMode.OFF, gridMode)

        // 7. CameraHardwareSession 曝光步进、磁吸归零与构图线状态联调
        val session = com.lifecamera.app.ui.camera.CameraHardwareSession(initialHasPermission = true)
        assertEquals(com.lifecamera.app.ui.camera.ViewfinderGridMode.OFF, session.viewfinderGridMode)
        assertEquals(com.lifecamera.app.ui.camera.ViewfinderGridMode.RULE_OF_THIRDS, session.cycleViewfinderGridMode())
        assertEquals(com.lifecamera.app.ui.camera.ViewfinderGridMode.CENTER_CROSSHAIR, session.cycleViewfinderGridMode())
        assertEquals(com.lifecamera.app.ui.camera.ViewfinderGridMode.OFF, session.cycleViewfinderGridMode())

        session.configureHardwareExposureRange(-12, 12, 1f / 6f, supported = true)
        assertTrue(session.updateExposureByEv(1.0f))
        assertEquals(6, session.exposureIndex)
        assertEquals("+1.0 EV", session.formattedExposureEvLabel())
        assertTrue(session.updateExposureByEv(-0.05f))
        assertEquals(0, session.exposureIndex)
        assertEquals("0.0 EV", session.formattedExposureEvLabel())
        session.configureHardwareExposureRange(0, 0, 0f, supported = false)
        assertFalse(session.exposureSupported)
        assertFalse(session.stepExposure(1))
        assertEquals(0, session.exposureIndex)

        // 8. 源码与零分配热路径审计
        val proScreenSrc = File("src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue("ProOpticalGridOverlay 必须使用 drawWithCache 零每帧分配绘制", proScreenSrc.contains("fun ProOpticalGridOverlay") && proScreenSrc.contains(".drawWithCache {"))
        assertTrue("NotBoringCameraScreen 必须包含 ProFloatingEvCapsuleHud 与 ProGridModeToggleButton", proScreenSrc.contains("fun ProFloatingEvCapsuleHud") && proScreenSrc.contains("fun ProGridModeToggleButton"))
        assertTrue("DualFormCameraHost 必须接入 ProOpticalGridOverlay 与 ProFloatingEvCapsuleHud", hostSrc.contains("ProOpticalGridOverlay(") && hostSrc.contains("ProFloatingEvCapsuleHud("))
        assertTrue("DualFormCameraHost 必须接入 ProGridModeToggleButton 与对焦曝光联动", hostSrc.contains("ProGridModeToggleButton(") && hostSrc.contains("evAdjustGeneration = evAdjustGeneration"))
    }

    // =========================================================================
    // 第 23 轮：Pico Cam 物理微交互、快门压感行程、闪光灯充能脉冲与全区域上滑收起手势仲裁
    // =========================================================================

    @Test
    fun round23PicoCameraPhysicsContractShutterFlashAndFullAreaDismissPass() {
        val contract = com.lifecamera.app.ui.camera.PicoCameraPhysicsContract
        val bodyH = 1000f
        val slop = 24f

        // 1. 全区域上滑收起仲裁：点击死区绝不误触，严格放行给取景窗对焦/快门/功能键
        assertEquals(
            com.lifecamera.app.ui.camera.PicoDismissGestureDecision.TAP_PASSTHROUGH,
            contract.evaluateFullAreaSwipeUpDismiss(dragUpPx = 0f, velocityUpPxPerSec = 0f, containerHeightPx = bodyH, touchSlopPx = slop),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.PicoDismissGestureDecision.TAP_PASSTHROUGH,
            contract.evaluateFullAreaSwipeUpDismiss(dragUpPx = 24f, velocityUpPxPerSec = 900f, containerHeightPx = bodyH, touchSlopPx = slop),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.PicoDismissGestureDecision.TAP_PASSTHROUGH,
            contract.evaluateFullAreaSwipeUpDismiss(dragUpPx = -50f, velocityUpPxPerSec = 600f, containerHeightPx = bodyH, touchSlopPx = slop),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.PicoDismissGestureDecision.TAP_PASSTHROUGH,
            contract.evaluateFullAreaSwipeUpDismiss(dragUpPx = Float.NaN, velocityUpPxPerSec = Float.NaN, containerHeightPx = bodyH, touchSlopPx = slop),
        )

        // 2. 短促上甩：超过死区且向上速度 >= 420px/s 即触发 DISMISS_FLICK
        assertEquals(
            com.lifecamera.app.ui.camera.PicoDismissGestureDecision.DISMISS_FLICK,
            contract.evaluateFullAreaSwipeUpDismiss(dragUpPx = 40f, velocityUpPxPerSec = 420f, containerHeightPx = bodyH, touchSlopPx = slop),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.PicoDismissGestureDecision.DISMISS_FLICK,
            contract.evaluateFullAreaSwipeUpDismiss(dragUpPx = 60f, velocityUpPxPerSec = 1100f, containerHeightPx = bodyH, touchSlopPx = slop),
        )

        // 3. 慢速上拖：行程达到 0.18f 机身高度即触发 DISMISS_DRAG，未达阈值或明显反向下滑则 SNAP_BACK
        assertEquals(0.18f, contract.DISMISS_HEIGHT_RATIO_THRESHOLD, 0.0001f)
        assertEquals(
            com.lifecamera.app.ui.camera.PicoDismissGestureDecision.DISMISS_DRAG,
            contract.evaluateFullAreaSwipeUpDismiss(dragUpPx = 180f, velocityUpPxPerSec = 30f, containerHeightPx = bodyH, touchSlopPx = slop),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.PicoDismissGestureDecision.SNAP_BACK,
            contract.evaluateFullAreaSwipeUpDismiss(dragUpPx = 120f, velocityUpPxPerSec = 50f, containerHeightPx = bodyH, touchSlopPx = slop),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.PicoDismissGestureDecision.SNAP_BACK,
            contract.evaluateFullAreaSwipeUpDismiss(dragUpPx = 260f, velocityUpPxPerSec = -320f, containerHeightPx = bodyH, touchSlopPx = slop),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.PicoDismissGestureDecision.SNAP_BACK,
            contract.evaluateFullAreaSwipeUpDismiss(dragUpPx = 220f, velocityUpPxPerSec = 0f, containerHeightPx = 0f, touchSlopPx = slop),
        )

        // 4. tanh 上滑橡皮筋阻尼映射：严格单调、位于 0f..1f，NaN/负值/非法高度安全归零
        assertEquals(0f, contract.computeSwipeUpRubberBandProgress(0f, bodyH), 0.0001f)
        assertEquals(0f, contract.computeSwipeUpRubberBandProgress(-120f, bodyH), 0.0001f)
        assertEquals(0f, contract.computeSwipeUpRubberBandProgress(Float.NaN, bodyH), 0.0001f)
        assertEquals(0f, contract.computeSwipeUpRubberBandProgress(Float.POSITIVE_INFINITY, bodyH), 0.0001f)
        assertEquals(0f, contract.computeSwipeUpRubberBandProgress(200f, 0f), 0.0001f)
        assertEquals(0f, contract.computeSwipeUpRubberBandProgress(200f, Float.NaN), 0.0001f)

        var prevRubber = -1f
        for (drag in listOf(0f, 60f, 180f, 400f, 800f, 2000f)) {
            val r = contract.computeSwipeUpRubberBandProgress(drag, bodyH)
            assertTrue("橡皮筋进度必须有限且在 0..1: $r", r.isFinite() && r in 0f..1f)
            assertTrue("橡皮筋进度应随上滑位移严格单调递增: prev=$prevRubber cur=$r", r > prevRubber)
            prevRubber = r
        }

        // 5. 双段快门压感行程：2.5dp 满行程下陷、单调阴影压缩与高光偏移、NaN 安全归零
        val rest = contract.computeShutterTravelMetrics(0f)
        val full = contract.computeShutterTravelMetrics(1f)
        val nanMetrics = contract.computeShutterTravelMetrics(Float.NaN)
        assertEquals(0f, rest.travelRatio, 0.0001f)
        assertEquals(0f, rest.sinkDp, 0.0001f)
        assertEquals(1f, rest.scale, 0.0001f)
        assertEquals(1f, rest.shadowCompression, 0.0001f)
        assertEquals(0f, rest.specularShiftX, 0.0001f)
        assertEquals(0f, rest.specularShiftY, 0.0001f)
        assertEquals(rest, nanMetrics)

        assertEquals(1f, full.travelRatio, 0.0001f)
        assertEquals(2.5f, full.sinkDp, 0.0001f)
        assertEquals(contract.MIN_SHUTTER_PRESS_SCALE, full.scale, 0.0001f)
        assertEquals(contract.MIN_SHADOW_COMPRESSION, full.shadowCompression, 0.0001f)
        assertEquals(contract.MAX_SPECULAR_SHIFT_X, full.specularShiftX, 0.0001f)
        assertEquals(contract.MAX_SPECULAR_SHIFT_Y, full.specularShiftY, 0.0001f)

        var prevTravel = contract.computeShutterTravelMetrics(0f)
        for (step in listOf(0.15f, 0.35f, 0.55f, 0.80f, 1.0f)) {
            val cur = contract.computeShutterTravelMetrics(step)
            assertTrue("travelRatio 必须严格单调递增", cur.travelRatio > prevTravel.travelRatio)
            assertTrue("sinkDp 必须严格单调递增", cur.sinkDp > prevTravel.sinkDp)
            assertTrue("scale 必须严格单调递减", cur.scale < prevTravel.scale)
            assertTrue("shadowCompression 必须严格单调递减", cur.shadowCompression < prevTravel.shadowCompression)
            assertTrue("specularShiftX 必须严格单调递增", cur.specularShiftX > prevTravel.specularShiftX)
            assertTrue("specularShiftY 必须严格单调递增", cur.specularShiftY > prevTravel.specularShiftY)
            prevTravel = cur
        }

        // 6. 橄榄亚克力闪光灯电容充能微脉冲：快起缓落、边界精确归零与异常输入安全
        assertEquals(0f, contract.computeFlashChargePulse(0f), 0.0001f)
        assertEquals(0f, contract.computeFlashChargePulse(320f), 0.0001f)
        assertEquals(0f, contract.computeFlashChargePulse(-15f), 0.0001f)
        assertEquals(0f, contract.computeFlashChargePulse(500f), 0.0001f)
        assertEquals(0f, contract.computeFlashChargePulse(Float.NaN), 0.0001f)
        assertEquals(0f, contract.computeFlashChargePulse(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0f, contract.computeFlashChargePulse(100f, durationMs = 0f), 0.0001f)
        assertEquals(0f, contract.computeFlashChargePulse(100f, durationMs = -50f), 0.0001f)

        val peakMs = contract.FLASH_CHARGE_DURATION_MS * contract.FLASH_CHARGE_PEAK_FRACTION
        val earlyRise = contract.computeFlashChargePulse(peakMs * 0.5f)
        val peakVal = contract.computeFlashChargePulse(peakMs)
        val midFall = contract.computeFlashChargePulse(160f)
        val lateFall = contract.computeFlashChargePulse(260f)
        assertTrue("充能脉冲前半程应迅速抬升: early=$earlyRise peak=$peakVal", earlyRise in 0.5f..0.85f && peakVal >= 0.99f)
        assertTrue("充能脉冲后半程应单调缓落: peak=$peakVal mid=$midFall late=$lateFall", peakVal > midFall && midFall > lateFall && lateFall > 0f)

        // 7. Rive 状态机安全兜底：清洗空白键名与 NaN/Infinity 数值输入
        val dirtyRive = RiveMechanicalState(
            booleans = mapOf("isOpen" to true, "  " to false),
            numbers = mapOf("closure" to 0.5f, "badNaN" to Float.NaN, "badInf" to Float.POSITIVE_INFINITY, "" to 1f),
            triggers = mapOf("snap" to 2, "" to 1),
        )
        val cleanRive = com.lifecamera.app.ui.components.sanitizeRiveMechanicalState(dirtyRive)
        assertEquals(mapOf("isOpen" to true), cleanRive.booleans)
        assertEquals(mapOf("closure" to 0.5f, "badNaN" to 0f, "badInf" to 0f), cleanRive.numbers)
        assertEquals(mapOf("snap" to 2), cleanRive.triggers)
    }

    @Test
    fun round23PicoCamStaticRedlinesZeroFadeZeroHintTextAndContractWiringPass() {
        val overlayFile = File("src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt")
        val hostFile = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt")
        val overlaySrc = overlayFile.readText()
        val hostSrc = hostFile.readText()
        val domeSrc = com.lifecamera.app.shaders.PicoAnodizedChassisShader.DOME_BUTTON_SOURCE

        // 1. PicoCamPortableOverlay.kt 零 fadeIn/fadeOut/Crossfade 与零提示文案污染
        for (forbidden in listOf("fadeIn(", "fadeOut(", "Crossfade(")) {
            assertFalse("PicoCamPortableOverlay.kt 严禁出现 $forbidden", overlaySrc.contains(forbidden))
        }
        assertFalse("PicoCamPortableOverlay.kt 严禁出现任何 Text( 提示文案", overlaySrc.contains("Text("))
        for (hint in listOf("闪光灯已开启", "闪光灯已关闭", "点击对焦", "上滑收起", "下拉展开", "专业模式")) {
            assertFalse("PicoCamPortableOverlay.kt 严禁包含提示文案 '$hint'", overlaySrc.contains(hint))
        }

        // 2. 全链路接入 PicoCameraPhysicsContract 与着色器高光位移/充能脉冲
        assertTrue("PicoCamPortableOverlay.kt 必须接入 PicoCameraPhysicsContract.computeShutterTravelMetrics", overlaySrc.contains("PicoCameraPhysicsContract.computeShutterTravelMetrics"))
        assertTrue("PicoCamPortableOverlay.kt 必须支持 chargePulseProvider 闪光灯充能脉冲", overlaySrc.contains("chargePulseProvider"))
        assertTrue("DualFormCameraHost.kt 必须接入 evaluateFullAreaSwipeDownDismiss", hostSrc.contains("PicoCameraPhysicsContract.evaluateFullAreaSwipeDownDismiss"))
        assertTrue("DualFormCameraHost.kt 必须接入 computeSwipeDownRubberBandProgress", hostSrc.contains("PicoCameraPhysicsContract.computeSwipeDownRubberBandProgress"))
        assertTrue("DualFormCameraHost.kt 必须接入 computeFlashChargePulse", hostSrc.contains("PicoCameraPhysicsContract.computeFlashChargePulse"))

        assertTrue("DOME_BUTTON_SOURCE 必须声明 uChargePulse 与 uSpecularShift", domeSrc.contains("uniform float uChargePulse;") && domeSrc.contains("uniform float2 uSpecularShift;"))
        assertFalse("DOME_BUTTON_SOURCE 严禁 dFdx", domeSrc.contains("dFdx"))
        assertFalse("DOME_BUTTON_SOURCE 严禁 dFdy", domeSrc.contains("dFdy"))
    }

    @Test
    fun round24CaptureOrientationContractQuantizesWithHysteresisAndMapsSurfaceRotation() {
        val contract = com.lifecamera.app.ui.camera.CaptureOrientationContract

        // 1. 0° / 90° / 180° / 270° 精准量化
        assertEquals(0, contract.quantizeOrientationWithHysteresis(rawDegrees = 0, currentRotationDegrees = 90))
        assertEquals(90, contract.quantizeOrientationWithHysteresis(rawDegrees = 90, currentRotationDegrees = 0))
        assertEquals(180, contract.quantizeOrientationWithHysteresis(rawDegrees = 180, currentRotationDegrees = 0))
        assertEquals(270, contract.quantizeOrientationWithHysteresis(rawDegrees = 270, currentRotationDegrees = 0))

        // 2. 四边界（45°/135°/225°/315°）±15° 滞回死区防抖验证
        // 当前 0°：45° 与 60° 仍在 ±15° 滞回内保持 0°，越过 60°（61°）才切至 90°
        assertEquals(0, contract.quantizeOrientationWithHysteresis(rawDegrees = 45, currentRotationDegrees = 0))
        assertEquals(0, contract.quantizeOrientationWithHysteresis(rawDegrees = 60, currentRotationDegrees = 0))
        assertEquals(90, contract.quantizeOrientationWithHysteresis(rawDegrees = 61, currentRotationDegrees = 0))
        // 反向回切：当前 90°，45° 与 30° 保持 90°，29° 切回 0°
        assertEquals(90, contract.quantizeOrientationWithHysteresis(rawDegrees = 45, currentRotationDegrees = 90))
        assertEquals(90, contract.quantizeOrientationWithHysteresis(rawDegrees = 30, currentRotationDegrees = 90))
        assertEquals(0, contract.quantizeOrientationWithHysteresis(rawDegrees = 29, currentRotationDegrees = 90))
        // 135° 边界（90° <-> 180°）
        assertEquals(90, contract.quantizeOrientationWithHysteresis(rawDegrees = 150, currentRotationDegrees = 90))
        assertEquals(180, contract.quantizeOrientationWithHysteresis(rawDegrees = 151, currentRotationDegrees = 90))
        assertEquals(180, contract.quantizeOrientationWithHysteresis(rawDegrees = 120, currentRotationDegrees = 180))
        assertEquals(90, contract.quantizeOrientationWithHysteresis(rawDegrees = 119, currentRotationDegrees = 180))
        // 225° 边界（180° <-> 270°）
        assertEquals(180, contract.quantizeOrientationWithHysteresis(rawDegrees = 240, currentRotationDegrees = 180))
        assertEquals(270, contract.quantizeOrientationWithHysteresis(rawDegrees = 241, currentRotationDegrees = 180))
        // 315° 边界（270° <-> 0° 跨零点圆周角距）
        assertEquals(0, contract.quantizeOrientationWithHysteresis(rawDegrees = 300, currentRotationDegrees = 0))
        assertEquals(270, contract.quantizeOrientationWithHysteresis(rawDegrees = 299, currentRotationDegrees = 0))
        assertEquals(270, contract.quantizeOrientationWithHysteresis(rawDegrees = 330, currentRotationDegrees = 270))
        assertEquals(0, contract.quantizeOrientationWithHysteresis(rawDegrees = 331, currentRotationDegrees = 270))

        // 3. 异常角度兜底（-1 / -90 / 360 / 720 保持上一次稳定方向）
        for (invalid in listOf(-1, -90, 360, 720, Int.MIN_VALUE, Int.MAX_VALUE)) {
            assertEquals("异常角度 $invalid 应保持 90°", 90, contract.quantizeOrientationWithHysteresis(invalid, 90))
            assertEquals("异常角度 $invalid 应保持 270°", 270, contract.quantizeOrientationWithHysteresis(invalid, 270))
        }

        // 4. Surface.ROTATION_* 精确映射（0 -> 0, 90 -> 3, 180 -> 2, 270 -> 1）
        assertEquals(0, contract.degreesToSurfaceRotation(0))
        assertEquals(3, contract.degreesToSurfaceRotation(90))
        assertEquals(2, contract.degreesToSurfaceRotation(180))
        assertEquals(1, contract.degreesToSurfaceRotation(270))
        assertEquals(0, contract.degreesToSurfaceRotation(45))

        assertEquals(0, contract.surfaceRotationToDegrees(0))
        assertEquals(270, contract.surfaceRotationToDegrees(1))
        assertEquals(180, contract.surfaceRotationToDegrees(2))
        assertEquals(90, contract.surfaceRotationToDegrees(3))
    }

    @Test
    fun round24DualCameraResilienceAndPermissionRecoveryContractsPassFullMatrix() {
        val contract = com.lifecamera.app.ui.camera.DualCameraResilienceContract

        // 1. 双摄三态降级矩阵（CONCURRENT_LIVE / DUAL_STAGE_SMART_CAPTURE / SINGLE_FALLBACK）
        assertEquals(
            com.lifecamera.app.ui.camera.DualCaptureCapability.CONCURRENT_LIVE,
            contract.resolveDualCaptureStrategy(
                hasFrontCamera = true,
                hasBackCamera = true,
                supportsConcurrent = true,
                lastBindFailed = false,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.DualCaptureCapability.DUAL_STAGE_SMART_CAPTURE,
            contract.resolveDualCaptureStrategy(
                hasFrontCamera = true,
                hasBackCamera = true,
                supportsConcurrent = true,
                lastBindFailed = true,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.DualCaptureCapability.DUAL_STAGE_SMART_CAPTURE,
            contract.resolveDualCaptureStrategy(
                hasFrontCamera = true,
                hasBackCamera = true,
                supportsConcurrent = false,
                lastBindFailed = false,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.DualCaptureCapability.SINGLE_FALLBACK,
            contract.resolveDualCaptureStrategy(
                hasFrontCamera = false,
                hasBackCamera = true,
                supportsConcurrent = true,
                lastBindFailed = false,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.DualCaptureCapability.SINGLE_FALLBACK,
            contract.resolveDualCaptureStrategy(
                hasFrontCamera = true,
                hasBackCamera = false,
                supportsConcurrent = false,
                lastBindFailed = false,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.DualCaptureCapability.SINGLE_FALLBACK,
            contract.resolveDualCaptureStrategy(
                hasFrontCamera = false,
                hasBackCamera = false,
                supportsConcurrent = false,
                lastBindFailed = true,
            ),
        )

        // 2. 权限 4 态机（含 Android 14+ 部分照片授权与永久拒授跳系统设置）
        assertEquals(
            com.lifecamera.app.ui.camera.PermissionUiState.GRANTED,
            contract.resolvePermissionUiState(
                isGranted = true,
                isPartialVisualGranted = false,
                hasRequestedOnce = true,
                shouldShowRationale = false,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.PermissionUiState.PARTIAL_VISUAL,
            contract.resolvePermissionUiState(
                isGranted = false,
                isPartialVisualGranted = true,
                hasRequestedOnce = true,
                shouldShowRationale = false,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.PermissionUiState.RATIONALE_NEEDED,
            contract.resolvePermissionUiState(
                isGranted = false,
                isPartialVisualGranted = false,
                hasRequestedOnce = false,
                shouldShowRationale = false,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.PermissionUiState.RATIONALE_NEEDED,
            contract.resolvePermissionUiState(
                isGranted = false,
                isPartialVisualGranted = false,
                hasRequestedOnce = true,
                shouldShowRationale = true,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.PermissionUiState.PERMANENTLY_DENIED,
            contract.resolvePermissionUiState(
                isGranted = false,
                isPartialVisualGranted = false,
                hasRequestedOnce = true,
                shouldShowRationale = false,
            ),
        )

        // 3. 系统应用权限设置页 URI 规范构建
        assertEquals("package:com.lifecamera.app", contract.buildAppSettingsUriSpec("com.lifecamera.app"))
        assertEquals("package:com.example.cam", contract.buildAppSettingsUriSpec("  com.example.cam  "))
        assertEquals("package:com.lifecamera.app", contract.buildAppSettingsUriSpec("package:com.lifecamera.app"))
        assertEquals("package:com.lifecamera.app", contract.buildAppSettingsUriSpec("   "))

        // 4. 双摄残留临时缓冲文件安全清理（不误删其他文件）
        val tempDir = kotlin.io.path.createTempDirectory("dual_resilience_test").toFile()
        try {
            val primaryBuf = File(tempDir, "dual_primary_1001.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            val secondaryBuf = File(tempDir, "dual_secondary_1002.jpg").apply { writeBytes(byteArrayOf(4, 5, 6)) }
            val userPhoto = File(tempDir, "shot_keep.jpg").apply { writeBytes(byteArrayOf(7, 8, 9)) }

            assertTrue(contract.isDualTempBufferFileName(primaryBuf.name))
            assertTrue(contract.isDualTempBufferFileName(secondaryBuf.name))
            assertFalse(contract.isDualTempBufferFileName(userPhoto.name))

            val removed = contract.cleanupOrphanDualTempBuffers(tempDir)
            assertEquals(2, removed)
            assertFalse(primaryBuf.exists())
            assertFalse(secondaryBuf.exists())
            assertTrue("非双摄临时缓冲文件严禁被误删", userPhoto.exists())
        } finally {
            tempDir.deleteRecursively()
        }

        // 5. 纯黑画廊级权限引导文案红线扫描（零禁用词、零 /100、零古风词）
        val forbiddenTerms = listOf(
            "/100", "第一次", "初次", "首次",
            "乌丝栏", "宣纸", "朱砂", "跋文", "展签", "入馆", "合匣", "徽章匣", "待发掘", "岁月", "拾光",
        )
        for (text in com.lifecamera.app.ui.camera.DualCameraResilienceContract.PermissionRecoveryCopy.allTexts()) {
            assertTrue("权限引导文案不得为空", text.isNotBlank())
            for (term in forbiddenTerms) {
                assertFalse("权限引导文案 '$text' 严禁包含禁用词 '$term'", text.contains(term))
            }
        }
    }

    @Test
    fun round25ImageCacheBudgetAndPrefetchContractCoversTiersBoundariesAndTrimLevels() {
        val contract = com.lifecamera.app.data.ImageCacheBudgetContract

        // 1. 低内存设备（isLowRamDevice = true 或 memoryClassMb <= 192）自动收紧至 0.15 / 32MB / 1440px
        val lowRamByFlag = contract.computeCacheBudget(memoryClassMb = 512, isLowRamDevice = true)
        assertEquals(0.15, lowRamByFlag.memoryCachePercent, 1e-6)
        assertEquals(32L * 1024L * 1024L, lowRamByFlag.diskCacheMaxBytes)
        assertEquals(1440, lowRamByFlag.maxDisplayDecodePx)

        val lowRamByClass = contract.computeCacheBudget(memoryClassMb = 192, isLowRamDevice = false)
        assertEquals(lowRamByFlag, lowRamByClass)

        // 2. 异常 / 零 / 负数 memoryClassMb 安全兜底至低内存保守档位
        for (invalidMb in listOf(0, -1, -256, Int.MIN_VALUE)) {
            val fallback = contract.computeCacheBudget(memoryClassMb = invalidMb, isLowRamDevice = false)
            assertEquals("异常 memoryClassMb=$invalidMb 必须兜底至低内存预算", lowRamByFlag, fallback)
        }

        // 3. 标准内存档位（193..383MB）介于低内存与旗舰之间
        val standard = contract.computeCacheBudget(memoryClassMb = 256, isLowRamDevice = false)
        assertTrue(standard.memoryCachePercent in 0.15..0.22)
        assertTrue(standard.diskCacheMaxBytes in (32L * 1024L * 1024L)..(64L * 1024L * 1024L))
        assertTrue(standard.maxDisplayDecodePx in 1440..2048)

        // 4. 旗舰设备（>= 384MB）开放至 0.22 / 64MB / 2048px
        val flagship384 = contract.computeCacheBudget(memoryClassMb = 384, isLowRamDevice = false)
        assertEquals(0.22, flagship384.memoryCachePercent, 1e-6)
        assertEquals(64L * 1024L * 1024L, flagship384.diskCacheMaxBytes)
        assertEquals(2048, flagship384.maxDisplayDecodePx)
        assertEquals(flagship384, contract.computeCacheBudget(memoryClassMb = 1024, isLowRamDevice = false))

        // 5. 3D 星海卡组 ±2 邻近预取顺序（+1, -1, +2, -2）与全边界覆盖
        assertEquals(listOf(4, 2, 5, 1), contract.computeDeckPrefetchIndices(currentIndex = 3, totalCount = 10))
        assertEquals(listOf(1, 2), contract.computeDeckPrefetchIndices(currentIndex = 0, totalCount = 5))
        assertEquals(listOf(3, 2), contract.computeDeckPrefetchIndices(currentIndex = 4, totalCount = 5))
        assertEquals(listOf(2, 0), contract.computeDeckPrefetchIndices(currentIndex = 1, totalCount = 3))
        assertTrue(contract.computeDeckPrefetchIndices(currentIndex = 0, totalCount = 1).isEmpty())
        assertTrue(contract.computeDeckPrefetchIndices(currentIndex = 0, totalCount = 0).isEmpty())
        assertTrue(contract.computeDeckPrefetchIndices(currentIndex = -1, totalCount = 5).isEmpty())
        assertTrue(contract.computeDeckPrefetchIndices(currentIndex = 5, totalCount = 5).isEmpty())
        assertTrue(contract.computeDeckPrefetchIndices(currentIndex = 2, totalCount = 5, radius = 0).isEmpty())
        assertTrue(contract.computeDeckPrefetchIndices(currentIndex = 2, totalCount = 5, radius = -2).isEmpty())

        // 6. onTrimMemory 分级释放动作映射
        val trimNone = com.lifecamera.app.data.CacheTrimAction.NONE
        val trimHalf = com.lifecamera.app.data.CacheTrimAction.TRIM_HALF
        val trimClear = com.lifecamera.app.data.CacheTrimAction.CLEAR_MEMORY_CACHE
        assertEquals(trimNone, contract.resolveTrimMemoryAction(-1))
        assertEquals(trimNone, contract.resolveTrimMemoryAction(0))
        assertEquals(trimNone, contract.resolveTrimMemoryAction(contract.TRIM_MEMORY_RUNNING_MODERATE))
        assertEquals(trimHalf, contract.resolveTrimMemoryAction(contract.TRIM_MEMORY_RUNNING_LOW))
        assertEquals(trimHalf, contract.resolveTrimMemoryAction(contract.TRIM_MEMORY_UI_HIDDEN))
        assertEquals(trimHalf, contract.resolveTrimMemoryAction(contract.TRIM_MEMORY_BACKGROUND))
        assertEquals(trimClear, contract.resolveTrimMemoryAction(contract.TRIM_MEMORY_RUNNING_CRITICAL))
        assertEquals(trimClear, contract.resolveTrimMemoryAction(contract.TRIM_MEMORY_MODERATE))
        assertEquals(trimClear, contract.resolveTrimMemoryAction(contract.TRIM_MEMORY_COMPLETE))
    }

    @Test
    fun round25ColdStartManifestThemeAndDeckPrefetchWiringAudit() {
        val manifestSrc = File("src/main/AndroidManifest.xml").readText()
        val themesSrc = File("src/main/res/values/themes.xml").readText()
        val appSrc = File("src/main/java/com/lifecamera/app/LifeCameraApplication.kt").readText()
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val frameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()

        assertTrue(
            "AndroidManifest.xml 必须注册 .LifeCameraApplication",
            manifestSrc.contains("android:name=\".LifeCameraApplication\""),
        )
        assertTrue(
            "themes.xml 冷启动 windowBackground 必须为亮暖奶油色 #FAF7F2 防闪屏",
            themesSrc.contains("android:windowBackground") && themesSrc.contains("#FAF7F2"),
        )
        assertTrue(
            "LifeCameraApplication 必须实现 ImageLoaderFactory 并接入 ImageCacheBudgetContract、onTrimMemory 与 onLowMemory",
            appSrc.contains("ImageLoaderFactory") &&
                appSrc.contains("ImageCacheBudgetContract.computeCacheBudget") &&
                appSrc.contains("ImageCacheBudgetContract.DISK_CACHE_DIR_NAME") &&
                appSrc.contains("respectCacheHeaders(false)") &&
                appSrc.contains("override fun onTrimMemory") &&
                appSrc.contains("override fun onLowMemory"),
        )
        assertTrue(
            "MuseumGalleryScreen.kt 必须接入 3D 卡组 ±2 静默预取与 imageLoader.enqueue",
            gallerySrc.contains("ImageCacheBudgetContract.computeDeckPrefetchIndices") &&
                gallerySrc.contains("imageLoader.enqueue("),
        )
        assertTrue(
            "MuseumArtworkFrame.kt 必须与预取管线对齐 maxDisplayDecodePx",
            frameSrc.contains("LifeCameraApplication.activeCacheBudget.maxDisplayDecodePx"),
        )
        for (src in listOf(appSrc, gallerySrc, frameSrc)) {
            for (forbidden in listOf("fadeIn(", "fadeOut(", "Crossfade(")) {
                assertFalse("严禁出现 $forbidden", src.contains(forbidden))
            }
        }
    }

    @Test
    fun round26AccessibilityTouchTargetExpansionAndCompliance() {
        assertEquals(48f, AccessibilitySemanticsContract.MIN_TOUCH_TARGET_DP, 1e-4f)
        assertEquals("上一张", AccessibilitySemanticsContract.ACTION_PREVIOUS_CARD)
        assertEquals("下一张", AccessibilitySemanticsContract.ACTION_NEXT_CARD)
        assertEquals("查看展品详情", AccessibilitySemanticsContract.ACTION_OPEN_EXHIBIT_DETAIL)

        // 24x20dp 网格微钮 -> 每侧水平扩 12dp、垂直扩 14dp
        val (hGrid, vGrid) = AccessibilitySemanticsContract.computeTouchTargetExpansionDp(24f, 20f)
        assertEquals(12f, hGrid, 1e-4f)
        assertEquals(14f, vGrid, 1e-4f)

        // 28x28dp 画框色票 -> 每侧扩 10dp
        val (hSwatch, vSwatch) = AccessibilitySemanticsContract.computeTouchTargetExpansionDp(28f, 28f)
        assertEquals(10f, hSwatch, 1e-4f)
        assertEquals(10f, vSwatch, 1e-4f)

        // 35x35dp Pico 侧键 -> 每侧扩 6.5dp
        val (hPico, vPico) = AccessibilitySemanticsContract.computeTouchTargetExpansionDp(35f, 35f)
        assertEquals(6.5f, hPico, 1e-4f)
        assertEquals(6.5f, vPico, 1e-4f)

        // >= 48dp 无需再扩张
        assertEquals(0f to 0f, AccessibilitySemanticsContract.computeTouchTargetExpansionDp(48f, 48f))
        assertEquals(0f to 0f, AccessibilitySemanticsContract.computeTouchTargetExpansionDp(60f, 52f))

        // 非有限/负值异常边界安全兜底为 0 视觉尺寸（单侧扩展 24dp）
        assertEquals(24f to 24f, AccessibilitySemanticsContract.computeTouchTargetExpansionDp(-10f, Float.NaN))
        assertEquals(24f to 24f, AccessibilitySemanticsContract.computeTouchTargetExpansionDp(Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY))

        // 合规判定
        assertTrue(AccessibilitySemanticsContract.isCompliantTouchTarget(48f, 48f))
        assertTrue(AccessibilitySemanticsContract.isCompliantTouchTarget(56f, 48f))
        assertFalse(AccessibilitySemanticsContract.isCompliantTouchTarget(47.5f, 48f))
        assertFalse(AccessibilitySemanticsContract.isCompliantTouchTarget(28f, 28f))
        assertFalse(AccessibilitySemanticsContract.isCompliantTouchTarget(Float.NaN, 48f))
        assertFalse(AccessibilitySemanticsContract.isCompliantTouchTarget(48f, Float.POSITIVE_INFINITY))
    }

    @Test
    fun round26AccessibilitySemanticsContractChineseDescriptions() {
        // 3D 卡组朗读文案
        val deckDesc = AccessibilitySemanticsContract.buildDeckCardDescription(
            index = 2,
            totalCount = 12,
            title = "黄昏海风",
            rarityLabel = "卓越",
            dateLabel = "2026-12-29",
        )
        assertEquals("第 3 张，共 12 张，黄昏海风，稀有度：卓越，2026-12-29", deckDesc)

        // 空标题与越界索引安全兜底
        val clampedLow = AccessibilitySemanticsContract.buildDeckCardDescription(
            index = -5,
            totalCount = 3,
            title = "   ",
            rarityLabel = "典雅",
            dateLabel = "",
        )
        assertTrue(clampedLow.startsWith("第 1 张，共 3 张，未命名照片"))
        assertTrue(clampedLow.contains("稀有度：典雅"))

        val clampedHigh = AccessibilitySemanticsContract.buildDeckCardDescription(
            index = 99,
            totalCount = 0,
            title = "晚霞",
            rarityLabel = "",
            dateLabel = "",
        )
        assertEquals("第 1 张，共 1 张，晚霞", clampedHigh)

        // 相机控件朗读文案
        assertEquals(
            "闪光灯，已开启",
            AccessibilitySemanticsContract.buildCameraControlDescription("闪光灯", "已开启"),
        )
        assertEquals(
            "焦距滑块，当前倍率，2.0x",
            AccessibilitySemanticsContract.buildCameraControlDescription("焦距滑块", "当前倍率", "2.0x"),
        )
        assertEquals(
            "相机控件",
            AccessibilitySemanticsContract.buildCameraControlDescription("  ", "", null),
        )

        // 画框材质色票朗读文案
        assertEquals(
            "黑胡桃木画框，当前已选中",
            AccessibilitySemanticsContract.buildFrameSwatchDescription("黑胡桃木", isSelected = true),
        )
        assertEquals(
            "拉丝青铜画框，点击切换",
            AccessibilitySemanticsContract.buildFrameSwatchDescription("拉丝青铜", isSelected = false),
        )
        assertEquals(
            "哑光黑曜石画框，当前已选中",
            AccessibilitySemanticsContract.buildFrameSwatchDescription("哑光黑曜石画框", isSelected = true),
        )

        // 7 阶评级与白话评语合并朗读（并自动过滤意外传入的百分制斜杠分数）
        assertEquals(
            "珍藏档，色彩层次极具胶片呼吸感",
            AccessibilitySemanticsContract.buildRatingSummaryDescription("珍藏", "色彩层次极具胶片呼吸感"),
        )
        val sanitizedRating = AccessibilitySemanticsContract.buildRatingSummaryDescription(
            rarityLabel = "卓越",
            comment = "光影通透 92/100 富有层次",
        )
        assertFalse("朗读文案绝不可暴露 /100 分制", sanitizedRating.contains("/100"))
        assertTrue(sanitizedRating.startsWith("卓越档，"))
        assertEquals("照片评级", AccessibilitySemanticsContract.buildRatingSummaryDescription("", "  "))
    }

    @Test
    fun round27ContrastTypographyContractMathAndWcagCompliance() {
        val pureWhite = 0xFFFFFFFF.toInt()
        val pureBlack = 0xFF000000.toInt()
        val galleryBg = ContrastTypographyContract.GALLERY_PURE_BLACK_ARGB

        // 1. 相对亮度边界校验
        assertEquals(1.0, ContrastTypographyContract.computeRelativeLuminance(pureWhite), 1e-6)
        assertEquals(0.0, ContrastTypographyContract.computeRelativeLuminance(pureBlack), 1e-6)

        // 2. 纯白/纯黑对比度 21.0:1，同色对比度 1.0:1，且不透明色满足对称性
        assertEquals(21.0, ContrastTypographyContract.computeContrastRatio(pureWhite, pureBlack), 0.01)
        assertEquals(1.0, ContrastTypographyContract.computeContrastRatio(galleryBg, galleryBg), 1e-6)
        assertEquals(
            ContrastTypographyContract.computeContrastRatio(ContrastTypographyContract.GALLERY_TEXT_PRIMARY_ARGB, galleryBg),
            ContrastTypographyContract.computeContrastRatio(galleryBg, ContrastTypographyContract.GALLERY_TEXT_PRIMARY_ARGB),
            1e-6,
        )

        // 3. 半透明前景精确 Alpha 合成校验
        val transparentWhite = 0x00FFFFFF
        assertEquals(1.0, ContrastTypographyContract.computeContrastRatio(transparentWhite, galleryBg), 1e-6)

        val halfAlphaWhite = 0x80FFFFFF.toInt()
        val compositedHalfWhite = ContrastTypographyContract.compositeOverBackground(halfAlphaWhite, galleryBg)
        assertEquals(
            ContrastTypographyContract.computeContrastRatio(compositedHalfWhite, galleryBg),
            ContrastTypographyContract.computeContrastRatio(halfAlphaWhite, galleryBg),
            1e-6,
        )
        assertTrue(
            "50% 白叠加纯黑的对比度应严格低于不透明纯白且高于 4.5:1",
            ContrastTypographyContract.computeContrastRatio(halfAlphaWhite, galleryBg) in 4.5..7.5,
        )

        // 4. OLED 防炫光/防烧屏温和亮度校验：拒绝刺眼纯白与低于 AA 阈值的死灰
        assertFalse("纯白 #FFFFFF 过于刺眼，不应通过 isOledGentleHighlight", ContrastTypographyContract.isOledGentleHighlight(pureWhite))
        val deadGray = 0xFF555963.toInt()
        assertFalse("死灰 #555963 低于 WCAG AA，不应通过 isOledGentleHighlight", ContrastTypographyContract.isOledGentleHighlight(deadGray))
        assertFalse("死灰 #555963 不应满足 WCAG AA 正文标准", ContrastTypographyContract.meetsWcagAaNormalText(deadGray, galleryBg))
        assertTrue("次级图形 3.0 阈值校验应准确区分大号 UI 可读性", ContrastTypographyContract.meetsWcagAaLargeOrUi(0xFF6B7280.toInt(), galleryBg))

        // 5. 全套画廊色板在 #010102、暗房抽屉与展品卡片基底下全部通过 WCAG AA，且通过 OLED 温和高亮校验
        assertTrue("主标题必须满足 WCAG AAA (>= 7.0:1)", ContrastTypographyContract.meetsWcagAaaNormalText(ContrastTypographyContract.GALLERY_TEXT_PRIMARY_ARGB, galleryBg))
        assertTrue("黄铜铭牌文字必须满足 WCAG AAA (>= 7.0:1)", ContrastTypographyContract.meetsWcagAaaNormalText(ContrastTypographyContract.BRASS_PLAQUE_TEXT_ARGB, galleryBg))
        for (colorArgb in ContrastTypographyContract.allGalleryTextPaletteArgb) {
            assertTrue(
                "画廊色板 0x${colorArgb.toUInt().toString(16)} 在 #010102 上必须通过 WCAG AA",
                ContrastTypographyContract.meetsWcagAaNormalText(colorArgb, galleryBg),
            )
            assertTrue(
                "画廊色板 0x${colorArgb.toUInt().toString(16)} 在暗房基底 #0B0B0F 上必须通过 WCAG AA",
                ContrastTypographyContract.meetsWcagAaNormalText(colorArgb, ContrastTypographyContract.DARKROOM_SURFACE_ARGB),
            )
            assertTrue(
                "画廊色板 0x${colorArgb.toUInt().toString(16)} 在展品卡片基底 #08090C 上必须通过 WCAG AA",
                ContrastTypographyContract.meetsWcagAaNormalText(colorArgb, ContrastTypographyContract.EXHIBIT_CARD_SURFACE_ARGB),
            )
            assertTrue(
                "画廊色板 0x${colorArgb.toUInt().toString(16)} 必须符合 OLED 防烧屏温和高亮合约",
                ContrastTypographyContract.isOledGentleHighlight(colorArgb),
            )
        }

        // 6. OLED 呼吸微节律波谷依然满足 WCAG AA 且防 NaN/越界
        val minBreathAlpha = ContrastTypographyContract.computeOledBreathAlpha(-1f)
        val maxBreathAlpha = ContrastTypographyContract.computeOledBreathAlpha(2f)
        val nanBreathAlpha = ContrastTypographyContract.computeOledBreathAlpha(Float.NaN)
        assertEquals(0.78f, minBreathAlpha, 1e-4f)
        assertEquals(0.96f, maxBreathAlpha, 1e-4f)
        assertTrue(nanBreathAlpha in 0.78f..0.96f)
        val valleyAlphaByte = (minBreathAlpha * 255f).toInt().coerceIn(0, 255)
        val valleyGuideArgb = (valleyAlphaByte shl 24) or (ContrastTypographyContract.GALLERY_TEXT_SECONDARY_ARGB and 0x00FFFFFF)
        assertTrue(
            "呼吸引导文字在最低波谷透明度下仍须满足 WCAG AA",
            ContrastTypographyContract.meetsWcagAaNormalText(valleyGuideArgb, galleryBg),
        )
        assertEquals("tnum", ContrastTypographyContract.TabularNumFeature)
    }

    @Test
    fun round28EdgeToEdgeInsetsContractMathAndSystemBarLock() {
        // 1. 顶部安全区：精确取 max(statusBar, displayCutout) + 合法余量，且防御负数/NaN/Infinity/异常大值
        assertEquals(36f, EdgeToEdgeInsetsContract.computeSafeTopInsetDp(28f, 36f), 1e-4f)
        assertEquals(32f, EdgeToEdgeInsetsContract.computeSafeTopInsetDp(32f, 24f), 1e-4f)
        assertEquals(44f, EdgeToEdgeInsetsContract.computeSafeTopInsetDp(28f, 36f, extraClearanceDp = 8f), 1e-4f)
        assertEquals(0f, EdgeToEdgeInsetsContract.computeSafeTopInsetDp(-10f, Float.NaN, Float.NEGATIVE_INFINITY), 1e-4f)
        assertEquals(
            EdgeToEdgeInsetsContract.MAX_TOP_INSET_DP,
            EdgeToEdgeInsetsContract.computeSafeTopInsetDp(500f, 36f, 20f),
            1e-4f,
        )

        // 2. 导航栏模式分类：<= 2dp 无底栏，(2dp, 34dp] 手势小白条，> 34dp 经典三键导航栏
        assertEquals(NavigationBarMode.NONE, EdgeToEdgeInsetsContract.classifyNavigationBarMode(0f))
        assertEquals(NavigationBarMode.NONE, EdgeToEdgeInsetsContract.classifyNavigationBarMode(2f))
        assertEquals(NavigationBarMode.NONE, EdgeToEdgeInsetsContract.classifyNavigationBarMode(-4f))
        assertEquals(NavigationBarMode.NONE, EdgeToEdgeInsetsContract.classifyNavigationBarMode(Float.NaN))
        assertEquals(NavigationBarMode.GESTURE_BAR, EdgeToEdgeInsetsContract.classifyNavigationBarMode(16f))
        assertEquals(NavigationBarMode.GESTURE_BAR, EdgeToEdgeInsetsContract.classifyNavigationBarMode(24f))
        assertEquals(NavigationBarMode.GESTURE_BAR, EdgeToEdgeInsetsContract.classifyNavigationBarMode(34f))
        assertEquals(NavigationBarMode.THREE_BUTTON, EdgeToEdgeInsetsContract.classifyNavigationBarMode(48f))

        // 3. 底部安全区：精确取 max(navBar, ime) 杜绝键盘弹出时与三键导航栏双倍叠加留白
        assertEquals(48f, EdgeToEdgeInsetsContract.computeSafeBottomInsetDp(navigationBarBottomDp = 48f, imeBottomDp = 0f), 1e-4f)
        assertEquals(310f, EdgeToEdgeInsetsContract.computeSafeBottomInsetDp(navigationBarBottomDp = 48f, imeBottomDp = 310f), 1e-4f)
        assertEquals(322f, EdgeToEdgeInsetsContract.computeSafeBottomInsetDp(navigationBarBottomDp = 48f, imeBottomDp = 310f, extraClearanceDp = 12f), 1e-4f)
        assertEquals(0f, EdgeToEdgeInsetsContract.computeSafeBottomInsetDp(Float.NaN, -20f, Float.POSITIVE_INFINITY), 1e-4f)
        assertEquals(
            EdgeToEdgeInsetsContract.MAX_BOTTOM_INSET_DP,
            EdgeToEdgeInsetsContract.computeSafeBottomInsetDp(48f, 999f, 16f),
            1e-4f,
        )

        // 4. 左右安全边距：兼顾竖屏零挖孔与横屏/侧边打孔曲面屏
        val portraitHorizontal = EdgeToEdgeInsetsContract.computeSafeHorizontalInsetsDp(0f, 0f, 20f)
        assertEquals(20f, portraitHorizontal.first, 1e-4f)
        assertEquals(20f, portraitHorizontal.second, 1e-4f)
        val landscapeCutout = EdgeToEdgeInsetsContract.computeSafeHorizontalInsetsDp(36f, 12f, 16f)
        assertEquals(52f, landscapeCutout.first, 1e-4f)
        assertEquals(28f, landscapeCutout.second, 1e-4f)
        val sanitizedHorizontal = EdgeToEdgeInsetsContract.computeSafeHorizontalInsetsDp(Float.NaN, -8f, Float.NEGATIVE_INFINITY)
        assertEquals(0f, sanitizedHorizontal.first, 1e-4f)
        assertEquals(0f, sanitizedHorizontal.second, 1e-4f)

        // 5. 四边组合 SafeAreaInsetsDp
        val combined = EdgeToEdgeInsetsContract.computeSafeAreaInsetsDp(
            statusBarTopDp = 28f,
            displayCutoutTopDp = 42f,
            navigationBarBottomDp = 48f,
            imeBottomDp = 280f,
            cutoutStartDp = 24f,
            cutoutEndDp = 0f,
            extraTopClearanceDp = 4f,
            extraBottomClearanceDp = 8f,
            baseHorizontalPaddingDp = 12f,
        )
        assertEquals(46f, combined.topDp, 1e-4f)
        assertEquals(288f, combined.bottomDp, 1e-4f)
        assertEquals(36f, combined.startDp, 1e-4f)
        assertEquals(12f, combined.endDp, 1e-4f)

        // 6. 系统栏外观锁定：纯黑画廊始终锁定浅色状态栏/导航栏图标并关闭导航栏对比度遮罩
        val darkAppearance = EdgeToEdgeInsetsContract.resolveSystemBarAppearance()
        assertTrue("深色画廊必须锁定浅色状态栏图标", darkAppearance.useLightStatusBarIcons)
        assertTrue("深色画廊必须锁定浅色导航栏图标", darkAppearance.useLightNavigationBarIcons)
        assertFalse("必须禁用系统三键导航栏对比度遮罩", darkAppearance.isNavigationBarContrastEnforced)
    }

    @Test
    fun round29StructuredConcurrencyContractRethrowsCancellationAndGuardsIdempotentRelease() {
        // 1. 普通异常安全包装为 Result.failure，绝不崩溃
        val businessFailure = kotlinx.coroutines.runBlocking {
            runSuspendCatching<String> {
                throw IllegalStateException("模拟磁盘临时错误")
            }
        }
        assertTrue("普通异常应返回 Result.failure", businessFailure.isFailure)
        assertTrue(
            "失败异常类型应保持原样",
            businessFailure.exceptionOrNull() is IllegalStateException,
        )

        val successVal = kotlinx.coroutines.runBlocking {
            runCancellableCatching { "ok-29" }
        }
        assertEquals("ok-29", successVal.getOrNull())

        // 2. CancellationException 必须严格重新抛出，绝不可被吞掉
        var caughtCancellation = false
        try {
            kotlinx.coroutines.runBlocking {
                runSuspendCatching {
                    throw kotlinx.coroutines.CancellationException("页面已退出取消任务")
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            caughtCancellation = true
            assertTrue(StructuredConcurrencyContract.isCancellationThrowable(e))
        }
        assertTrue("runSuspendCatching 必须严格重新抛出 CancellationException", caughtCancellation)

        // 3. IdempotentResourceGuard 串行多次与 100 线程并发调用 releaseOnce 精确仅执行一次
        val serialGuard = IdempotentResourceGuard()
        assertFalse(serialGuard.isReleased)
        var serialCount = 0
        assertTrue(serialGuard.releaseOnce { serialCount++ })
        assertTrue(serialGuard.isReleased)
        repeat(10) {
            assertFalse("重复释放必须短路返回 false", serialGuard.releaseOnce { serialCount++ })
        }
        assertEquals("串行重复释放回调必须精确只执行 1 次", 1, serialCount)

        val concurrentGuard = IdempotentResourceGuard()
        val executionCounter = java.util.concurrent.atomic.AtomicInteger(0)
        val successCounter = java.util.concurrent.atomic.AtomicInteger(0)
        val threadCount = 100
        val startLatch = java.util.concurrent.CountDownLatch(1)
        val doneLatch = java.util.concurrent.CountDownLatch(threadCount)
        val pool = java.util.concurrent.Executors.newFixedThreadPool(16)
        try {
            repeat(threadCount) {
                pool.execute {
                    try {
                        startLatch.await()
                        if (concurrentGuard.releaseOnce { executionCounter.incrementAndGet() }) {
                            successCounter.incrementAndGet()
                        }
                    } finally {
                        doneLatch.countDown()
                    }
                }
            }
            startLatch.countDown()
            assertTrue("并发幂等释放测试应在 5 秒内完成", doneLatch.await(5, java.util.concurrent.TimeUnit.SECONDS))
        } finally {
            pool.shutdownNow()
        }
        assertTrue(concurrentGuard.isReleased)
        assertEquals("100 线程并发调用 releaseOnce 底层清理回调必须精确仅执行 1 次", 1, executionCounter.get())
        assertEquals("100 线程并发调用 releaseOnce 仅能有 1 个线程返回 true", 1, successCounter.get())

        // 4. ResourceLifecycleController 状态机：ACTIVE <-> PAUSED -> DISPOSED 幂等防重入且终态不可逆
        val controller = ResourceLifecycleController()
        assertEquals(ResourceLifecyclePhase.ACTIVE, controller.phase)
        assertTrue(StructuredConcurrencyContract.canTransition(ResourceLifecyclePhase.ACTIVE, ResourceLifecyclePhase.PAUSED))
        assertTrue(StructuredConcurrencyContract.canTransition(ResourceLifecyclePhase.PAUSED, ResourceLifecyclePhase.ACTIVE))
        assertFalse(StructuredConcurrencyContract.canTransition(ResourceLifecyclePhase.DISPOSED, ResourceLifecyclePhase.ACTIVE))

        var transientReleases = 0
        var restores = 0
        var fullReleases = 0
        assertTrue(controller.onPause { transientReleases++ })
        assertFalse("重复 onPause 必须幂等防重入", controller.onPause { transientReleases++ })
        assertEquals(ResourceLifecyclePhase.PAUSED, controller.phase)
        assertEquals(1, transientReleases)

        assertTrue(controller.onResume { restores++ })
        assertFalse("重复 onResume 必须幂等防重入", controller.onResume { restores++ })
        assertEquals(ResourceLifecyclePhase.ACTIVE, controller.phase)
        assertEquals(1, restores)

        assertTrue(controller.onDispose { fullReleases++ })
        assertFalse("重复 onDispose 必须幂等防重入", controller.onDispose { fullReleases++ })
        assertFalse("DISPOSED 终态严禁再 onPause", controller.onPause { transientReleases++ })
        assertFalse("DISPOSED 终态严禁再 onResume 复活", controller.onResume { restores++ })
        assertTrue(controller.isDisposed)
        assertEquals(ResourceLifecyclePhase.DISPOSED, controller.phase)
        assertEquals(1, fullReleases)
    }

    @Test
    fun round30RootStateMachineMutualExclusionAndProcessDeathSnapshot() {
        val contract = LifeCameraUiStateContract

        // 1. 初始默认态满足不变量
        val initial = LifeCameraRootState()
        assertEquals(RootOverlayStage.GALLERY, initial.stage)
        assertEquals(0, initial.activeDeckIndex)
        assertEquals(null, initial.selectedExhibitId)
        assertEquals(null, initial.developingPhotoId)
        assertFalse(initial.isDualCameraEnabled)
        assertFalse(initial.isProModePreferred)
        assertTrue(contract.isInvariantSatisfied(initial))

        // 2. 卡组索引选择与负数安全钳位
        val atDeck2 = contract.reduce(initial, RootUiEvent.SelectDeckIndex(2))
        assertEquals(2, atDeck2.activeDeckIndex)
        assertEquals(0, contract.reduce(atDeck2, RootUiEvent.SelectDeckIndex(-7)).activeDeckIndex)

        // 3. 打开暗房抽屉 -> 打开 Pico/Pro 相机必收起暗房且满足互斥
        val inDarkroom = contract.reduce(atDeck2, RootUiEvent.OpenDarkroom)
        assertEquals(RootOverlayStage.DARKROOM_DRAWER, inDarkroom.stage)
        assertTrue(inDarkroom.isDarkroomOpen)
        assertTrue(contract.isInvariantSatisfied(inDarkroom))

        val inPicoFromDarkroom = contract.reduce(inDarkroom, RootUiEvent.OpenPicoCamera)
        assertEquals(RootOverlayStage.CAMERA_PICO, inPicoFromDarkroom.stage)
        assertFalse(inPicoFromDarkroom.isDarkroomOpen)
        assertFalse(inPicoFromDarkroom.isProModePreferred)
        assertTrue(contract.isInvariantSatisfied(inPicoFromDarkroom))

        // 相机打开期间严禁叠加开启暗房或展品详情
        assertEquals(inPicoFromDarkroom, contract.reduce(inPicoFromDarkroom, RootUiEvent.OpenDarkroom))
        assertEquals(inPicoFromDarkroom, contract.reduce(inPicoFromDarkroom, RootUiEvent.OpenExhibit("m1")))

        // Pico -> Pro -> Pico -> CloseCamera 状态转移与偏好记录
        val inPro = contract.reduce(inPicoFromDarkroom, RootUiEvent.OpenProCamera)
        assertEquals(RootOverlayStage.CAMERA_PRO, inPro.stage)
        assertTrue(inPro.isProModePreferred)
        assertEquals(inPro, contract.reduce(inPro, RootUiEvent.OpenDarkroom))
        assertEquals(inPro, contract.reduce(inPro, RootUiEvent.OpenExhibit("m1")))

        val closedCamera = contract.reduce(inPro, RootUiEvent.CloseCamera)
        assertEquals(RootOverlayStage.GALLERY, closedCamera.stage)
        assertTrue("关闭 Pro 相机后仍保留用户 Pro 形态偏好", closedCamera.isProModePreferred)
        assertTrue(contract.isInvariantSatisfied(closedCamera))

        // 4. 展品详情页打开、互斥拦截与打开相机强制收起详情
        val inExhibit = contract.reduce(closedCamera, RootUiEvent.OpenExhibit("photo_42"))
        assertEquals(RootOverlayStage.EXHIBIT_DETAIL, inExhibit.stage)
        assertEquals("photo_42", inExhibit.selectedExhibitId)
        assertTrue(inExhibit.isExhibitDetailOpen)
        assertEquals(inExhibit, contract.reduce(inExhibit, RootUiEvent.OpenDarkroom))
        assertEquals(inExhibit, contract.reduce(inExhibit, RootUiEvent.OpenExhibit("photo_99")))

        val picoFromExhibit = contract.reduce(inExhibit, RootUiEvent.OpenPicoCamera)
        assertEquals(RootOverlayStage.CAMERA_PICO, picoFromExhibit.stage)
        assertEquals("打开相机必清空当前展品详情", null, picoFromExhibit.selectedExhibitId)
        assertTrue(contract.isInvariantSatisfied(picoFromExhibit))

        val closedExhibit = contract.reduce(inExhibit, RootUiEvent.CloseExhibit)
        assertEquals(RootOverlayStage.GALLERY, closedExhibit.stage)
        assertEquals(null, closedExhibit.selectedExhibitId)

        // 5. 两幕式显影仪式：强制聚焦 index 0，且进行中严格拦截暗房与展品详情误触
        val developing = contract.reduce(inDarkroom, RootUiEvent.StartDeveloping("fresh_shot_1"))
        assertEquals(RootOverlayStage.DEVELOPING_CEREMONY, developing.stage)
        assertEquals("fresh_shot_1", developing.developingPhotoId)
        assertEquals(0, developing.activeDeckIndex)
        assertEquals(null, developing.selectedExhibitId)
        assertTrue(developing.isDeveloping)
        assertEquals("显影中必须拦截开启暗房抽屉", developing, contract.reduce(developing, RootUiEvent.OpenDarkroom))
        assertEquals("显影中必须拦截开启展品详情", developing, contract.reduce(developing, RootUiEvent.OpenExhibit("fresh_shot_1")))

        val finishedDevelop = contract.reduce(developing, RootUiEvent.FinishDeveloping)
        assertEquals(RootOverlayStage.GALLERY, finishedDevelop.stage)
        assertEquals(null, finishedDevelop.developingPhotoId)
        assertTrue(contract.isInvariantSatisfied(finishedDevelop))

        // 6. 删除当前展品与图库变空时自动安全钳位并优雅退回 GALLERY
        val exhibitAtIndex3 = contract.reduce(
            contract.reduce(initial, RootUiEvent.SelectDeckIndex(3)),
            RootUiEvent.OpenExhibit("m3"),
        )
        val afterKeepingM3 = contract.reduce(
            exhibitAtIndex3,
            RootUiEvent.SyncMemoriesCount(count = 2, existingIds = setOf("m1", "m3")),
        )
        assertEquals(RootOverlayStage.EXHIBIT_DETAIL, afterKeepingM3.stage)
        assertEquals("m3", afterKeepingM3.selectedExhibitId)
        assertEquals("索引应从 3 安全钳位至 count-1=1", 1, afterKeepingM3.activeDeckIndex)

        val afterDeletingM3 = contract.reduce(
            afterKeepingM3,
            RootUiEvent.SyncMemoriesCount(count = 1, existingIds = setOf("m1")),
        )
        assertEquals("删除当前浏览展品必退回 GALLERY", RootOverlayStage.GALLERY, afterDeletingM3.stage)
        assertEquals(null, afterDeletingM3.selectedExhibitId)
        assertEquals(0, afterDeletingM3.activeDeckIndex)

        val afterEmptyGallery = contract.reduce(
            developing.copy(activeDeckIndex = 4),
            RootUiEvent.SyncMemoriesCount(count = 0, existingIds = emptySet()),
        )
        assertEquals(RootOverlayStage.GALLERY, afterEmptyGallery.stage)
        assertEquals(0, afterEmptyGallery.activeDeckIndex)
        assertEquals(null, afterEmptyGallery.selectedExhibitId)
        assertEquals(null, afterEmptyGallery.developingPhotoId)

        // 7. 进程重建/配置变更安全快照序列化与恢复
        val exhibitSnapshot = contract.serializeRestoreSnapshot(
            LifeCameraRootState(
                stage = RootOverlayStage.EXHIBIT_DETAIL,
                activeDeckIndex = 2,
                selectedExhibitId = "exhibit|id=42",
                isDualCameraEnabled = true,
                isProModePreferred = true,
            ),
        )
        val restoredExhibit = contract.restoreFromSnapshot(
            raw = exhibitSnapshot,
            availableRecordIds = setOf("a", "b", "exhibit|id=42"),
        )
        assertEquals(RootOverlayStage.EXHIBIT_DETAIL, restoredExhibit.stage)
        assertEquals("exhibit|id=42", restoredExhibit.selectedExhibitId)
        assertEquals(2, restoredExhibit.activeDeckIndex)
        assertTrue(restoredExhibit.isProModePreferred)
        assertFalse("瞬态双摄硬件态在进程重启后必须安全复位为 false", restoredExhibit.isDualCameraEnabled)
        assertEquals(null, restoredExhibit.developingPhotoId)

        // 原展品在重启前已被外部删除时，安全回落至 GALLERY 并钳位索引
        val restoredDeletedExhibit = contract.restoreFromSnapshot(
            raw = exhibitSnapshot,
            availableRecordIds = setOf("only_one"),
        )
        assertEquals(RootOverlayStage.GALLERY, restoredDeletedExhibit.stage)
        assertEquals(null, restoredDeletedExhibit.selectedExhibitId)
        assertEquals(0, restoredDeletedExhibit.activeDeckIndex)
        assertTrue(restoredDeletedExhibit.isProModePreferred)

        // 瞬态阶段（相机 / 暗房 / 显影仪式）重启后一律安全回落至 GALLERY，杜绝僵尸弹窗
        for (transientStage in listOf(
            RootOverlayStage.CAMERA_PICO,
            RootOverlayStage.CAMERA_PRO,
            RootOverlayStage.DARKROOM_DRAWER,
            RootOverlayStage.DEVELOPING_CEREMONY,
        )) {
            val raw = contract.serializeRestoreSnapshot(
                LifeCameraRootState(
                    stage = transientStage,
                    activeDeckIndex = 1,
                    developingPhotoId = if (transientStage == RootOverlayStage.DEVELOPING_CEREMONY) "d1" else null,
                    isDualCameraEnabled = true,
                    isProModePreferred = transientStage == RootOverlayStage.CAMERA_PRO,
                ),
            )
            val restored = contract.restoreFromSnapshot(raw, availableRecordIds = setOf("p0", "p1"))
            assertEquals("瞬态 $transientStage 重建后必回落 GALLERY", RootOverlayStage.GALLERY, restored.stage)
            assertEquals(1, restored.activeDeckIndex)
            assertEquals(null, restored.selectedExhibitId)
            assertEquals(null, restored.developingPhotoId)
            assertFalse(restored.isDualCameraEnabled)
        }

        // 空串、损坏格式或空图库安全兜底
        assertEquals(LifeCameraRootState(), contract.restoreFromSnapshot(null, setOf("a")))
        assertEquals(LifeCameraRootState(), contract.restoreFromSnapshot("", setOf("a")))
        assertEquals(LifeCameraRootState(), contract.restoreFromSnapshot("corrupted_payload", setOf("a")))
        val restoredEmpty = contract.restoreFromSnapshot(exhibitSnapshot, emptySet())
        assertEquals(RootOverlayStage.GALLERY, restoredEmpty.stage)
        assertEquals(0, restoredEmpty.activeDeckIndex)
        assertEquals(null, restoredEmpty.selectedExhibitId)
    }

    @Test
    fun round30MilestoneFullAppRedlineRegressionSuite() {
        val mainJavaDir = File("src/main/java")
        assertTrue("src/main/java 目录必须存在", mainJavaDir.exists())
        val allKotlinFiles = mainJavaDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("应扫描到全部生产 Kotlin 源码", allKotlinFiles.isNotEmpty())

        // 1. 全仓 AGSL 着色器零 dFdx / dFdy
        val shaderDir = File("src/main/java/com/lifecamera/app/shaders")
        val shaderFiles = shaderDir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        assertTrue("应扫描到全仓 AGSL 着色器源码", shaderFiles.isNotEmpty())
        val tripleQuotedRegex = Regex("\"\"\"(.*?)\"\"\"", RegexOption.DOT_MATCHES_ALL)
        for (shaderFile in shaderFiles) {
            val content = shaderFile.readText()
            val agslBodies = tripleQuotedRegex.findAll(content).map { it.groupValues[1] }.toList()
            for (body in agslBodies) {
                assertFalse("第 30 轮红线：AGSL 着色器严禁 dFdx（${shaderFile.name}）", body.contains("dFdx"))
                assertFalse("第 30 轮红线：AGSL 着色器严禁 dFdy（${shaderFile.name}）", body.contains("dFdy"))
            }
        }

        // 2. 全仓 UI 零 fadeIn/fadeOut/Crossfade、零底部 NavigationBar、零 GlobalScope
        val forbiddenTransitions = listOf("fadeIn(", "fadeOut(", "Crossfade(")
        val forbiddenBottomBars = listOf(
            "NavigationBar(",
            "NavigationBarItem(",
            "BottomAppBar(",
            "import androidx.compose.material3.NavigationBar",
        )
        val forbiddenUserCopy = listOf(
            "/100",
            "第一次",
            "初次",
            "首次",
            "乌丝栏",
            "宣纸",
            "朱砂",
            "跋文",
            "展签",
            "入馆",
            "合匣",
            "徽章匣",
            "待发掘",
            "岁月",
            "拾光",
            "我的徽章",
            "图鉴",
        )
        val blockCommentRegex = Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL)
        val lineCommentRegex = Regex("//[^\\n]*")
        val stringLiteralRegex = Regex("\"([^\"\\\\]|\\\\.)*\"")

        for (file in allKotlinFiles) {
            val raw = file.readText()
            for (token in forbiddenTransitions) {
                assertFalse("第 30 轮红线：严禁出现渐隐转场 $token（${file.name}）", raw.contains(token))
            }
            for (barToken in forbiddenBottomBars) {
                assertFalse("第 30 轮红线：严禁出现底部导航栏 $barToken（${file.name}）", raw.contains(barToken))
            }
            assertFalse("第 30 轮红线：全仓业务代码严禁 GlobalScope（${file.name}）", raw.contains("GlobalScope"))
            assertFalse("第 30 轮红线：严禁孤立 CoroutineScope(Dispatchers.*)（${file.name}）", raw.contains("CoroutineScope(Dispatchers."))

            // 剥离三引号着色器与注释后，检查全部用户可见字符串字面量
            val withoutTripleQuotes = tripleQuotedRegex.replace(raw, "")
            val withoutComments = lineCommentRegex.replace(blockCommentRegex.replace(withoutTripleQuotes, ""), "")
            for (match in stringLiteralRegex.findAll(withoutComments)) {
                val literal = match.value
                for (term in forbiddenUserCopy) {
                    assertFalse(
                        "第 30 轮红线：用户文案字面量严禁包含 '$term'（${file.name}: $literal）",
                        literal.contains(term),
                    )
                }
            }
        }

        // 检查 strings.xml 文案红线
        val stringsXml = File("src/main/res/values/strings.xml").readText()
        for (term in forbiddenUserCopy) {
            assertFalse("strings.xml 严禁包含禁用词 '$term'", stringsXml.contains(term))
        }

        // 3. 亮暖奶油主题 #FAF7F2、LifeCameraApplication 注册、Edge-to-Edge 亮色系统栏锁定与 MainActivity 状态机接线
        val themeSrc = File("src/main/java/com/lifecamera/app/ui/theme/Theme.kt").readText()
        val themesXml = File("src/main/res/values/themes.xml").readText()
        val manifestXml = File("src/main/AndroidManifest.xml").readText()
        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()

        assertTrue("Theme.kt 必须定义亮暖奶油主墙色 WarmCreamWall = Color(0xFFFAF7F2)", themeSrc.contains("0xFFFAF7F2"))
        assertTrue("themes.xml 必须锁定冷启动亮暖奶油窗口背景 #FAF7F2", themesXml.contains("#FAF7F2"))
        assertTrue("themes.xml 必须锁定亮色状态栏（深色图标）", themesXml.contains("windowLightStatusBar\">true"))
        assertTrue("themes.xml 必须锁定亮色导航栏（深色图标）", themesXml.contains("windowLightNavigationBar\">true"))
        assertTrue("themes.xml 必须禁用三键导航栏对比度遮罩", themesXml.contains("enforceNavigationBarContrast\">false"))
        assertTrue("AndroidManifest.xml 必须注册 LifeCameraApplication", manifestXml.contains("android:name=\".LifeCameraApplication\""))
        assertTrue("MainActivity 必须锁定 SystemBarStyle.light Edge-to-Edge", mainActivitySrc.contains("SystemBarStyle.light("))
        assertTrue("MainActivity 必须禁用导航栏对比度遮罩", mainActivitySrc.contains("isNavigationBarContrastEnforced"))
        assertTrue("MainActivity 必须开启 SHORT_EDGES 挖孔屏延展", mainActivitySrc.contains("LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES"))
        assertTrue("MainActivity 必须接入 LifeCameraUiStateContract", mainActivitySrc.contains("LifeCameraUiStateContract"))
        assertTrue("MainActivity 必须接入 rememberSaveable 快照持久化", mainActivitySrc.contains("rememberSaveable"))
    }

    /** 提取以指定 `{` 索引开始的配对大括号代码块，用于静态审计绘制热路径零分配。 */
    private fun extractBraceBlock(source: String, openBraceIndex: Int): String {
        var depth = 0
        var i = openBraceIndex
        while (i < source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(openBraceIndex, i + 1)
                }
            }
            i++
        }
        return source.substring(openBraceIndex)
    }
}

/**
 * JVM 单元测试用内存 SharedPreferences 桩实现。
 */
private class InMemorySharedPreferences : SharedPreferences {
    private val map = linkedMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = map.toMutableMap()
    override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? = defValues
    override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = map.containsKey(key)
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        private val pending = linkedMapOf<String, Any?>()
        private var clearAll = false

        override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }
        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = this
        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }
        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }
        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }
        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = value
        }
        override fun remove(key: String?): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = null
        }
        override fun clear(): SharedPreferences.Editor = apply { clearAll = true }
        override fun commit(): Boolean {
            apply()
            return true
        }
        override fun apply() {
            if (clearAll) map.clear()
            for ((k, v) in pending) {
                if (v == null) map.remove(k) else map[k] = v
            }
        }
    }
}
