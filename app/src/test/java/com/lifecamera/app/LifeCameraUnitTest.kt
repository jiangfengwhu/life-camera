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
import com.lifecamera.app.ui.museum.VerticalCuratorialLayout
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
import com.lifecamera.app.shaders.MuseumSpotlightShader
import com.lifecamera.app.shaders.OpticalLensTransitionShader
import com.lifecamera.app.shaders.PaperFiberShader
import com.lifecamera.app.shaders.WalnutDeskShader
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
    fun agslShaderSourcesFollowAndroidRuntimeShaderContract() {
        val shaders = listOf(
            WalnutDeskShader.SOURCE,
            BrushedMetalShader.SOURCE,
            DarkroomDevelopShader.SOURCE,
            PaperFiberShader.SOURCE,
        )
        for (src in shaders) {
            assertTrue("Shader must declare uResolution", src.contains("uniform float2 uResolution;"))
            assertTrue("Shader must define half4 main(float2", src.contains("half4 main(float2"))
        }
        assertTrue(
            "PaperFiberShader must declare uDeboss uniform",
            PaperFiberShader.SOURCE.contains("uniform float uDeboss;"),
        )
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
    fun museumSpotlightAndOpticalLensAgslShadersFollowContracts() {
        val spotlightSrc = MuseumSpotlightShader.SOURCE
        assertTrue(spotlightSrc.contains("uniform float2 uResolution;"))
        assertTrue(spotlightSrc.contains("uniform float uTime;"))
        assertTrue(spotlightSrc.contains("uniform float2 uTilt;"))
        assertTrue(spotlightSrc.contains("uniform float uDimAmount;"))
        assertTrue(spotlightSrc.contains("half4 main(float2"))
        // 石灰泥基底、挂画轨、护墙板与浮尘逻辑均应存在
        assertTrue(spotlightSrc.contains("dustLayer"))
        assertTrue(spotlightSrc.contains("conicalBeam"))

        val lensSrc = OpticalLensTransitionShader.SOURCE
        assertTrue(lensSrc.contains("uniform shader uContent;"))
        assertTrue(lensSrc.contains("uniform float2 uResolution;"))
        assertTrue(lensSrc.contains("uniform float uProgress;"))
        assertTrue(lensSrc.contains("uniform float uDirection;"))
        assertTrue(lensSrc.contains("half4 main(float2"))
        // 桶形畸变、横向色散、八角光圈叶片契约
        assertTrue(lensSrc.contains("octagonalIrisRadius"))
        assertTrue(lensSrc.contains("barrelK"))
        assertTrue(lensSrc.contains("caOffset"))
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
    fun verticalCuratorialLayoutSplitsColumnsAndMapsPunctuation() {
        // 1. 空文本返回空列集合
        assertTrue(VerticalCuratorialLayout.splitColumns("   \n  ").isEmpty())

        // 2. 显式换行拆分为独立列（索引 0 为最右侧首列）
        val multiLine = VerticalCuratorialLayout.splitColumns("山色空蒙\n雨亦奇", maxCharsPerColumn = 10)
        assertEquals(2, multiLine.size)
        assertEquals(listOf("山", "色", "空", "蒙"), multiLine[0])
        assertEquals(listOf("雨", "亦", "奇"), multiLine[1])

        // 3. 长段落自动按列上限折行，并正确转换竖排标点
        val longText = "一二三四五六《七八》"
        val wrapped = VerticalCuratorialLayout.splitColumns(longText, maxCharsPerColumn = 4)
        assertEquals(3, wrapped.size)
        assertEquals(listOf("一", "二", "三", "四"), wrapped[0])
        assertEquals(listOf("五", "六", "︽", "七"), wrapped[1])
        assertEquals(listOf("八", "︾"), wrapped[2])

        // 4. 胶片编号行格式化
        val plate = VerticalCuratorialLayout.formatPlateHeader(
            exhibitNumber = 3,
            stampText = "2026.12.29 · 35MM · FUJI",
            timestampMillis = 1_798_444_800_000L,
        )
        assertEquals("NO.03 · 2026.12.29 · 35MM · FUJI", plate)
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
        assertEquals(0.88f, ContactSheetDrawerPhysics.SPRING_DAMPING_RATIO, 0.0001f)
        assertEquals(380f, ContactSheetDrawerPhysics.SPRING_STIFFNESS, 0.0001f)
        assertEquals(0.58f, ContactSheetDrawerPhysics.HALF_SHEET_FRACTION, 0.0001f)
        assertEquals(0.92f, ContactSheetDrawerPhysics.FULL_SHEET_FRACTION, 0.0001f)
        assertEquals(1.0f, ContactSheetDrawerPhysics.computeGalleryYieldScale(0f), 0.0001f)
        assertEquals(0.94f, ContactSheetDrawerPhysics.computeGalleryYieldScale(0.58f), 0.0001f)
        assertEquals(0.94f, ContactSheetDrawerPhysics.computeGalleryYieldScale(0.92f), 0.0001f)

        // 2. 两段式吸附（顶部锚定暗房抽屉：向下快甩 +900 展开，向上快甩 -900 收起）：关闭 / 半屏 0.58 / 全屏 0.92
        assertEquals(0f, ContactSheetDrawerPhysics.resolveSnapFraction(0.18f, 0f), 0.001f)
        assertEquals(0.58f, ContactSheetDrawerPhysics.resolveSnapFraction(0.52f, 0f), 0.001f)
        assertEquals(0.92f, ContactSheetDrawerPhysics.resolveSnapFraction(0.82f, 0f), 0.001f)
        assertEquals(0.58f, ContactSheetDrawerPhysics.resolveSnapFraction(0.20f, 900f), 0.001f)
        assertEquals(0.92f, ContactSheetDrawerPhysics.resolveSnapFraction(0.58f, 900f), 0.001f)
        assertEquals(0.58f, ContactSheetDrawerPhysics.resolveSnapFraction(0.88f, -900f), 0.001f)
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
        assertEquals("2 FRAMES", ContactSheetContract.formatFramesLabel(groups[0].photos.size))
        assertEquals("1 FRAME", ContactSheetContract.formatFramesLabel(groups[1].photos.size))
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
    fun verticalCuratorialLayoutEnforcesChineseKinsokuAndCompactColophon() {
        // 1. 中文竖排行首禁则（避头尾）：`，` 与 `。` 不得落在下一列首位，应自动吸附至上一列末尾
        val cols = VerticalCuratorialLayout.splitColumns("一二三四，五六七八。", maxCharsPerColumn = 4)
        assertEquals(2, cols.size)
        assertEquals(listOf("一", "二", "三", "四", "︐"), cols[0])
        assertEquals(listOf("五", "六", "七", "八", "︒"), cols[1])

        // 2. 连续行首禁则标点（如 `。”`）也应一并吸附，不单独留在新列首
        val consecutive = VerticalCuratorialLayout.splitColumns("一二三四。”五六", maxCharsPerColumn = 4)
        assertEquals(2, consecutive.size)
        assertEquals(listOf("一", "二", "三", "四", "︒", "﹂"), consecutive[0])
        assertEquals(listOf("五", "六"), consecutive[1])

        // 3. 竖排标点字形映射与右上光学偏移集合
        assertEquals('︐', VerticalCuratorialLayout.mapVerticalPunctuation('，'))
        assertEquals('︒', VerticalCuratorialLayout.mapVerticalPunctuation('。'))
        assertEquals('︑', VerticalCuratorialLayout.mapVerticalPunctuation('、'))
        assertEquals('︔', VerticalCuratorialLayout.mapVerticalPunctuation('；'))
        assertEquals('︓', VerticalCuratorialLayout.mapVerticalPunctuation('：'))
        assertEquals('︕', VerticalCuratorialLayout.mapVerticalPunctuation('！'))
        assertEquals('︖', VerticalCuratorialLayout.mapVerticalPunctuation('？'))
        assertEquals('﹁', VerticalCuratorialLayout.mapVerticalPunctuation('“'))
        assertEquals('﹂', VerticalCuratorialLayout.mapVerticalPunctuation('”'))
        assertEquals('﹃', VerticalCuratorialLayout.mapVerticalPunctuation('‘'))
        assertEquals('﹄', VerticalCuratorialLayout.mapVerticalPunctuation('’'))
        assertEquals('︻', VerticalCuratorialLayout.mapVerticalPunctuation('【'))
        assertEquals('︼', VerticalCuratorialLayout.mapVerticalPunctuation('】'))
        assertTrue(VerticalCuratorialLayout.needsTopRightOpticalOffset("︐"))
        assertTrue(VerticalCuratorialLayout.needsTopRightOpticalOffset("︒"))
        assertFalse(VerticalCuratorialLayout.needsTopRightOpticalOffset("中"))

        // 4. 现代数字日期落款（ASCII 默认钢印转标准 yyyy.MM.dd；中文自定义落款完整保留不截断）
        val asciiColophon = VerticalCuratorialLayout.formatVerticalColophon("2026.12.28 · 35MM", 1_798_444_800_000L)
        assertTrue(
            "ASCII 默认钢印应转为现代数字日期 yyyy.MM.dd: $asciiColophon",
            Regex("^\\d{4}\\.\\d{2}\\.\\d{2}$").matches(asciiColophon),
        )
        assertFalse("ASCII 钢印不应原样拉成超长字母列: $asciiColophon", asciiColophon.contains("MM"))

        val longCjkStamp = "丙午冬月二十八日午后记于西子湖畔孤山南麓晴雪初霁时"
        assertEquals(
            "中文落款应完整保留不做粗暴 18 字截断",
            longCjkStamp,
            VerticalCuratorialLayout.formatVerticalColophon(longCjkStamp, 1_798_444_800_000L),
        )
    }

    @Test
    fun polishedAgslShadersEnforcePremultipliedAlphaAnalyticalGradientAndContracts() {
        val lensSrc = OpticalLensTransitionShader.SOURCE
        assertTrue("OpticalLensTransitionShader 必须严格输出 Premultiplied Alpha", lensSrc.contains("bladePremul"))
        assertTrue("OpticalLensTransitionShader 必须保护 rgb <= alpha", lensSrc.contains("min(clamp(finalPremul"))
        assertTrue("OpticalLensTransitionShader 应采用双环 12 点黄金角散景采样", lensSrc.contains("innerR = blurPx * 0.45"))
        assertTrue("OpticalLensTransitionShader 应包含内环 22.5° 错位相位", lensSrc.contains("0.39269908"))
        assertTrue("OpticalLensTransitionShader 应包含 1.5px 金属叶片刀口高光", lensSrc.contains("bladeEdgeRim"))

        val gearSrc = FocusGearRingShader.SOURCE
        assertTrue("FocusGearRingShader 必须以 ringAlpha 预乘输出", gearSrc.contains("clamp(col, 0.0, 1.0) * ringAlpha"))

        val wellSrc = CncWellChamferShader.SOURCE
        assertTrue("CncWellChamferShader 必须使用解析圆角矩形梯度分支", wellSrc.contains("q.x > q.y"))
        assertTrue("CncWellChamferShader 必须使用外部圆角径向解析梯度", wellSrc.contains("(radial / rLen) * signP"))
        assertFalse("CncWellChamferShader 不应残留近似中心径向梯度", wellSrc.contains("normalize(p +"))

        val chassisSrc = CncChassisShader.SOURCE
        assertTrue("CncChassisShader 应支持陀螺仪 uTilt 微扫光", chassisSrc.contains("uniform float2 uTilt;"))
        assertTrue("CncChassisShader 应包含呼吸高光项", chassisSrc.contains("tiltBreath"))

        val spotlightSrc = MuseumSpotlightShader.SOURCE
        assertTrue("MuseumSpotlightShader 应接收动态状态栏占比", spotlightSrc.contains("uniform float uStatusBarFraction;"))
        assertTrue("MuseumSpotlightShader 细砂颗粒应与陀螺仪解耦", spotlightSrc.contains("valueNoise(wallUv * 110.0)"))
        assertTrue("MuseumSpotlightShader 应加入 8-bit 有序抖动消除色带", spotlightSrc.contains("1.0 / 255.0"))

        val wheelSrc = KnurledCylinderWheelShader.SOURCE
        assertTrue("KnurledCylinderWheelShader 应按物理像素计算抗锯齿带宽", wheelSrc.contains("1.3 / max(res.x, 1.0)"))

        val capSrc = MachinedGraphiteCapShader.SOURCE
        assertTrue("MachinedGraphiteCapShader 应基于物理半径计算车床微环频率", capSrc.contains("sin(r * 1.45)"))

        val shutterSrc = CeramicShutterDomeShader.SOURCE
        assertTrue("CeramicShutterDomeShader 应支持 uAmberGlow 琥珀轮反光联动", shutterSrc.contains("uniform float uAmberGlow;"))

        val allSources = listOf(
            lensSrc,
            gearSrc,
            wellSrc,
            chassisSrc,
            spotlightSrc,
            wheelSrc,
            capSrc,
            shutterSrc,
            PaperFiberShader.SOURCE,
        )
        allSources.forEach { src ->
            assertFalse("AGSL 着色器严禁 dFdx", src.contains("dFdx"))
            assertFalse("AGSL 着色器严禁 dFdy", src.contains("dFdy"))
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
    fun museumSpotlightPictureRailStaysBelowHeaderAndAboveFrame() {
        // 1. AGSL 契约：支持 uPictureRailFraction 且无 dFdx/dFdy
        val src = MuseumSpotlightShader.SOURCE
        assertTrue(
            "MuseumSpotlightShader 必须声明 uniform float uPictureRailFraction;",
            src.contains("uniform float uPictureRailFraction;"),
        )
        assertFalse("MuseumSpotlightShader 严禁使用 dFdx", src.contains("dFdx"))
        assertFalse("MuseumSpotlightShader 严禁使用 dFdy", src.contains("dFdy"))

        // 2. 常规 2400px 屏高：顶栏底 336px，下移 32px（~12dp），画框顶 520px -> 精确落在 368/2400
        val normalFrac = MuseumSpotlightShader.computePictureRailFraction(
            headerBottomPx = 336f,
            frameTopPx = 520f,
            rootHeightPx = 2400f,
            offsetBelowHeaderPx = 32f,
        )
        assertEquals(368f / 2400f, normalFrac, 0.0001f)
        assertTrue("挂画轨必须严格位于顶栏底部之下", normalFrac * 2400f > 336f)
        assertTrue("挂画轨必须严格位于画框顶部之上", normalFrac * 2400f < 520f)

        // 3. 紧凑空间：画框顶边靠近顶栏时，挂画轨自动收缩在两者安全留白内
        val tightFrac = MuseumSpotlightShader.computePictureRailFraction(
            headerBottomPx = 360f,
            frameTopPx = 382f,
            rootHeightPx = 2400f,
            offsetBelowHeaderPx = 48f,
        )
        assertEquals(374f / 2400f, tightFrac, 0.0001f)
        assertTrue("紧凑空间挂画轨仍不得切割顶栏", tightFrac * 2400f > 360f)
        assertTrue("紧凑空间挂画轨仍不得侵入画框", tightFrac * 2400f < 382f)

        // 4. 边界钳位与首帧未测量回退
        val clampedLow = MuseumSpotlightShader.computePictureRailFraction(
            headerBottomPx = 80f,
            frameTopPx = 500f,
            rootHeightPx = 2400f,
            offsetBelowHeaderPx = 10f,
        )
        assertEquals(MuseumSpotlightShader.MIN_PICTURE_RAIL_FRACTION, clampedLow, 0.0001f)

        val clampedHigh = MuseumSpotlightShader.computePictureRailFraction(
            headerBottomPx = 1100f,
            frameTopPx = 1500f,
            rootHeightPx = 2400f,
            offsetBelowHeaderPx = 32f,
        )
        assertEquals(MuseumSpotlightShader.MAX_PICTURE_RAIL_FRACTION, clampedHigh, 0.0001f)

        val fallback = MuseumSpotlightShader.computePictureRailFraction(
            headerBottomPx = 0f,
            frameTopPx = 0f,
            rootHeightPx = 0f,
            offsetBelowHeaderPx = 32f,
            fallbackStatusBarFraction = 0.045f,
        )
        assertEquals(0.18f, fallback, 0.0001f)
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
    fun round5VisualMicroCraftSpecsEnforceSmoothShadowAndModernSansPostcard() {
        // 1. 画框外围柔和阴影：多段高斯衰减单调递减，且在触达绘制边界（1.0f）之前（<= 0.94f）即完全归零透明
        val stops = com.lifecamera.app.ui.museum.ArtworkFrameShadowSpec.ambientAlphaStops
        assertTrue("环境柔影色标至少应包含 5 段平滑衰减", stops.size >= 5)
        assertEquals(0.00f, stops.first().first, 0.0001f)
        assertEquals(1.00f, stops.last().first, 0.0001f)
        assertEquals(0.0f, stops.last().second, 0.0001f)
        for (i in 0 until stops.lastIndex) {
            assertTrue("色标位置应严格递增", stops[i].first < stops[i + 1].first)
            assertTrue("色标透明度应单调递减", stops[i].second >= stops[i + 1].second)
        }
        val firstZeroPos = stops.first { it.second <= 0f }.first
        assertTrue("环境柔影应在到达边界前（<= 0.95f）彻底归零，避免椭圆轮廓线: $firstZeroPos", firstZeroPos <= 0.95f)
        val colorStops = com.lifecamera.app.ui.museum.ArtworkFrameShadowSpec.buildAmbientColorStops()
        assertEquals(stops.size, colorStops.size)
        assertEquals(0f, colorStops.last().second.alpha, 0.0001f)

        // 2. 全 App 主标题与默认排版字体统一为年轻现代无衬线（FontFamily.SansSerif）
        assertEquals(androidx.compose.ui.text.font.FontFamily.SansSerif, com.lifecamera.app.ui.theme.LifeFonts.ModernSans)
        assertEquals(
            androidx.compose.ui.text.font.FontFamily.SansSerif,
            com.lifecamera.app.ui.theme.LifeCameraTypography.titleLarge.fontFamily,
        )
        assertEquals(
            androidx.compose.ui.text.font.FontFamily.SansSerif,
            com.lifecamera.app.ui.theme.LifeCameraTypography.bodyLarge.fontFamily,
        )

        // 3. 竖版「首尔咖啡馆明信片」贴纸日期与焦段格式化
        assertEquals(
            "2026.12.29 · 35MM",
            VerticalCuratorialLayout.formatPostcardStamp("2026.12.29"),
        )
        assertEquals(
            "2026.12.29 · 35MM",
            VerticalCuratorialLayout.formatPostcardStamp("2026.12.29 · 35MM"),
        )
        assertEquals(
            "首尔林荫道午后",
            VerticalCuratorialLayout.formatPostcardStamp("首尔林荫道午后"),
        )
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
    fun daylightParallaxGlidePhysicsStayBrightBoundedAndSmoothWithoutBlackCurtain() {
        val glide = com.lifecamera.app.ui.museum.DaylightParallaxGlide

        // 1. 入场物理弹簧严格符合 DampingRatioNoBouncy / StiffnessMediumLow
        assertEquals(androidx.compose.animation.core.Spring.DampingRatioNoBouncy, glide.EntrySpring.dampingRatio, 0.0001f)
        assertEquals(androidx.compose.animation.core.Spring.StiffnessMediumLow, glide.EntrySpring.stiffness, 0.0001f)

        // 2. 3D 景深微倾严格收敛在 ±6° 内，微缩严格位于 [0.93f, 1.0f]
        assertEquals(0f, glide.computeRotationYDeg(0f), 0.0001f)
        assertEquals(6f, glide.computeRotationYDeg(1f), 0.0001f)
        assertEquals(-6f, glide.computeRotationYDeg(-1f), 0.0001f)
        assertEquals(6f, glide.computeRotationYDeg(2.5f), 0.0001f)

        assertEquals(1.0f, glide.computeScale(0f), 0.0001f)
        assertEquals(0.93f, glide.computeScale(1f), 0.0001f)
        assertEquals(0.93f, glide.computeScale(-1f), 0.0001f)
        assertTrue(glide.computeScale(0.5f) in 0.93f..1.0f)

        // 3. 奶油白空气透视雾色（#F6F4EF）绝不发黑，且雾感从中心 0 单调上升
        assertEquals(androidx.compose.ui.graphics.Color(0xFFF6F4EF), glide.CREAM_MIST_COLOR)
        assertEquals(0f, glide.computeCreamMistAlpha(0f), 0.0001f)
        assertTrue(glide.computeCreamMistAlpha(0.5f) > 0f)
        assertTrue(glide.computeCreamMistAlpha(1f) > glide.computeCreamMistAlpha(0.5f))

        // 4. 画框、展签与页码胶囊视差位移方向一致且展签具轻盈视差错速
        val widthPx = 1080f
        val frameDx = glide.computeTranslationXPx(-0.5f, widthPx)
        val plaqueDx = glide.computePlaqueTranslationXPx(-0.5f, widthPx)
        val pillDx = glide.computePaginationTranslationXPx(-0.5f, 36f)
        assertTrue(frameDx < 0f && plaqueDx < frameDx)
        assertEquals(-18f, pillDx, 0.01f)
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
    fun starlightHeadlinerShaderContractEnforcesPremultipliedAlphaAndZeroDerivatives() {
        val src = com.lifecamera.app.shaders.StarlightHeadlinerShader.SOURCE
        assertTrue(src.contains("uniform float2 uResolution;"))
        assertTrue(src.contains("uniform float uTime;"))
        assertTrue(src.contains("uniform float2 uTilt;"))
        assertTrue(src.contains("uniform float uDimAmount;"))
        assertTrue(src.contains("uniform float uDevelopGlow;"))
        assertTrue(src.contains("half4 main(float2 fragCoord)"))
        assertTrue("应包含 8-bit 抖动防色带处理", src.contains("dither"))
        assertFalse("严禁出现 dFdx 导数函数", src.contains("dFdx"))
        assertFalse("严禁出现 dFdy 导数函数", src.contains("dFdy"))
    }

    @Test
    fun photoAmbientAuraShaderAndColorExtractorFollowAgslAndCacheContracts() {
        val src = com.lifecamera.app.shaders.PhotoAmbientAuraShader.SOURCE
        assertTrue(src.contains("uniform float2 uResolution;"))
        assertTrue(src.contains("uniform float uTime;"))
        assertTrue(src.contains("uniform float2 uTilt;"))
        assertTrue(src.contains("uniform float3 uPrimaryColor;"))
        assertTrue(src.contains("uniform float3 uSecondaryColor;"))
        assertTrue(src.contains("uniform float uDimAmount;"))
        assertTrue(src.contains("uniform float uDevelopGlow;"))
        assertTrue(src.contains("uniform float uAuraIntensity;"))
        assertTrue(src.contains("half4 main(float2 fragCoord)"))
        assertTrue("应包含顶栏星空顶保护遮罩", src.contains("topStarlightGuard"))
        assertTrue("应包含 Premultiplied Alpha 输出", src.contains("premulRgb"))
        assertTrue("应包含 8-bit 抖动防色带处理", src.contains("dither"))
        assertFalse("严禁出现 dFdx 导数函数", src.contains("dFdx"))
        assertFalse("严禁出现 dFdy 导数函数", src.contains("dFdy"))

        // 照片主色提取器：空数组回退至克制极暗香槟金/深夜微光
        val extractor = com.lifecamera.app.data.PhotoAmbientColorExtractor
        extractor.clearCache()
        assertEquals(extractor.FALLBACK_PALETTE, extractor.extractFromArgb(IntArray(0)))

        // 暖橙日落主色图片：提取结果主色偏暖红/琥珀且明度收敛在暗色画廊高级区间
        val sunsetPixels = IntArray(64) { 0xFF_E86A28.toInt() }
        val sunsetPalette = extractor.extractFromArgb(sunsetPixels)
        assertTrue("暖橙照片主色红通道应显著高于蓝通道", sunsetPalette.primaryColor.red > sunsetPalette.primaryColor.blue)
        assertTrue("主色明度应克制在暗色光晕区间", sunsetPalette.primaryColor.red <= 0.86f)

        // 按 memoryId 缓存命中校验
        extractor.putCached("mem_sunset_1", sunsetPalette)
        assertEquals(sunsetPalette, extractor.getCached("mem_sunset_1"))
        extractor.clearCache()
        assertEquals(null, extractor.getCached("mem_sunset_1"))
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

        // 1. 窄卡纸留白比例契约：左右/上/下卡纸均严格收窄在 4.dp..7.dp 紧凑精致区间，照片面积占比饱满 (>= 0.72)
        val props = com.lifecamera.app.ui.museum.ArtworkFrameProportions
        assertTrue("左右卡纸宽度应在 4..7dp，实际=${props.MAT_SIDE_DP}", props.MAT_SIDE_DP in 4.0f..7.0f)
        assertTrue("顶部卡纸宽度应在 4..7dp，实际=${props.MAT_TOP_DP}", props.MAT_TOP_DP in 4.0f..7.0f)
        assertTrue("底部卡纸宽度应在 4..7dp，实际=${props.MAT_BOTTOM_DP}", props.MAT_BOTTOM_DP in 4.0f..7.0f)
        assertTrue("收窄卡纸后照片面积占比应 >= 0.72，实际=${props.computePhotoAreaRatio()}", props.computePhotoAreaRatio() >= 0.72f)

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

        // 2. 适度下拉或轻快下滑返回半屏迷你 Pico Cam
        assertEquals(
            com.lifecamera.app.ui.camera.ProReturnAction.COLLAPSE_TO_PICO,
            contract.resolveTopPullReturnAction(
                totalPullDownYPx = 240f,
                velocityYPxPerSec = 420f,
                currentProProgress = 0.85f,
                screenHeightPx = h,
            ),
        )
        assertEquals(
            com.lifecamera.app.ui.camera.ProReturnAction.COLLAPSE_TO_PICO,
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
    fun round2AndRound3StarlightMaskZoomHoldAndBadgeInspectorContractsPass() {
        // 1. 3D 扇形照片卡组景深层级与缩放连续性校验
        val deck = com.lifecamera.app.ui.museum.PhotoDeckPhysics
        assertEquals(1f, deck.computeScale(0f), 0.0001f)
        assertEquals(deck.SIDE_SCALE, deck.computeScale(1f), 0.0001f)
        assertEquals(0f, deck.computeTranslationYDp(0f), 0.0001f)
        assertEquals(deck.SIDE_VERTICAL_DROP_DP, deck.computeTranslationYDp(-1f), 0.0001f)
        assertTrue(deck.computeZIndex(0.4f) > deck.computeZIndex(0.6f))

        // 2. 顶部星空顶标题/胶囊安全柔光遮罩（保留纯黑 #010102 底色，零 dFdx/dFdy）
        val starlightSrc = com.lifecamera.app.shaders.StarlightHeadlinerShader.SOURCE
        assertTrue(starlightSrc.contains("headerStarSafeMask"))
        assertFalse(starlightSrc.contains("dFdx"))
        assertFalse(starlightSrc.contains("dFdy"))

        // 3. Pro 悬浮变焦胶囊 900ms 停驻与相机硬件变焦节流防闪烁契约
        assertEquals(900L, com.lifecamera.app.ui.camera.ProZoomSliderContract.ZOOM_CAPSULE_HOLD_AFTER_STOP_MS)
        assertTrue(com.lifecamera.app.ui.camera.ProZoomSliderContract.ZOOM_CAPSULE_HIDE_DURATION_MS in 160..280)
        assertFalse(
            "微幅抖动(< epsilon)不应触发硬件变焦派发",
            com.lifecamera.app.ui.camera.ProZoomSliderContract.shouldDispatchHardwareZoom(
                lastDispatchedRatio = 2.0f,
                targetRatio = 2.001f,
                elapsedMs = 100L,
                force = false,
            ),
        )
        assertFalse(
            "节流窗口内的小步进应延后派发，防止高频重配置黑闪",
            com.lifecamera.app.ui.camera.ProZoomSliderContract.shouldDispatchHardwareZoom(
                lastDispatchedRatio = 2.0f,
                targetRatio = 2.02f,
                elapsedMs = 10L,
                force = false,
            ),
        )
        assertTrue(
            "超过节流窗口(>=24ms)应正常派发硬件变焦",
            com.lifecamera.app.ui.camera.ProZoomSliderContract.shouldDispatchHardwareZoom(
                lastDispatchedRatio = 2.0f,
                targetRatio = 2.02f,
                elapsedMs = 24L,
                force = false,
            ),
        )
        assertTrue(
            "半节流窗(>=12ms)内的大跨度跳跃(>=0.06x)应即时派发保证跟手性",
            com.lifecamera.app.ui.camera.ProZoomSliderContract.shouldDispatchHardwareZoom(
                lastDispatchedRatio = 2.0f,
                targetRatio = 2.08f,
                elapsedMs = 12L,
                force = false,
            ),
        )
        assertTrue(
            "松手强制同步(force=true)应立即落定精确焦段",
            com.lifecamera.app.ui.camera.ProZoomSliderContract.shouldDispatchHardwareZoom(
                lastDispatchedRatio = 2.0f,
                targetRatio = 2.02f,
                elapsedMs = 2L,
                force = true,
            ),
        )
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
    fun thinFilmIridescenceHexBokehAndOledDitheringContractsPass() {
        // 1. Lv.7 神话级薄膜干涉珍珠母贝虹彩（380nm–520nm 极低饱和度不刺眼）
        assertEquals(380f, PhotoRarity.THIN_FILM_MIN_NM, 0.001f)
        assertEquals(520f, PhotoRarity.THIN_FILM_MAX_NM, 0.001f)
        for (i in 0..16) {
            val phase = i / 16f
            val c = PhotoRarity.sampleThinFilmIridescence(phase)
            val maxCh = maxOf(c.red, c.green, c.blue)
            val minCh = minOf(c.red, c.green, c.blue)
            val chroma = maxCh - minCh
            assertTrue("珍珠母贝虹彩必须保持高亮度冷月白基调: $c", minCh >= 0.72f)
            assertTrue(
                "珍珠母贝饱和度必须极克制 <= ${PhotoRarity.THIN_FILM_MAX_SATURATION}，实际=$chroma",
                chroma <= PhotoRarity.THIN_FILM_MAX_SATURATION,
            )
        }

        // 2. PhotoDissolveRebuildShader 严格纯净像素针瀑布红线：彻底清除六边形/圆形散景，保留 0.018 OLED 暗部抖动
        val dissolveSrc = com.lifecamera.app.shaders.PhotoDissolveRebuildShader.SOURCE
        assertFalse("纯净像素针瀑布严禁包含六边形散景 sdHexagon", dissolveSrc.contains("sdHexagon"))
        assertFalse("纯净像素针瀑布严禁包含散景光斑 bokeh", dissolveSrc.lowercase().contains("bokeh"))
        assertTrue("应保留 0.018 OLED 暗部抖动系数", dissolveSrc.contains("0.018"))
        assertFalse(dissolveSrc.contains("dFdx"))
        assertFalse(dissolveSrc.contains("dFdy"))

        // 3. PhotoAmbientAuraShader 与 DarkroomContactSheetDrawer 均含 0.018 高频消色带抖动与 Premultiplied Alpha
        val auraSrc = com.lifecamera.app.shaders.PhotoAmbientAuraShader.SOURCE
        assertTrue(auraSrc.contains("0.018"))
        assertTrue(auraSrc.contains("premulRgb"))
        assertFalse(auraSrc.contains("dFdx"))
        assertFalse(auraSrc.contains("dFdy"))

        val drawerDitherSrc = com.lifecamera.app.ui.album.DarkroomSurfaceDitherShader.SOURCE
        assertEquals(0.018f, com.lifecamera.app.ui.album.DarkroomSurfaceDitherShader.DITHER_AMPLITUDE, 0.0001f)
        assertTrue(drawerDitherSrc.contains("0.018"))
        assertTrue(drawerDitherSrc.contains("premulRgb"))
        assertFalse(drawerDitherSrc.contains("dFdx"))
        assertFalse(drawerDitherSrc.contains("dFdy"))
    }

    @Test
    fun cycle2Round6GalleryExifHeaderSpacingDarkroomSafeTopAndShaderAct1ContractsPass() {
        // 1. 首页左上角副标真实 EXIF 焦段实时同步与优雅回退 35MM
        val header = com.lifecamera.app.ui.museum.GalleryHeaderContract
        assertEquals("85MM", header.resolveFocalLengthLabel("2026.12.29 · 85MM"))
        assertEquals("28MM", header.resolveFocalLengthLabel("2026.12.29 · 28MM · FUJI"))
        assertEquals("50MM", header.resolveFocalLengthLabel("2026.12.29 · 50mm · WES"))
        assertEquals("18MM", header.resolveFocalLengthLabel("2026.12.29 · 18MM"))
        assertEquals("35MM", header.resolveFocalLengthLabel(""))
        assertEquals("35MM", header.resolveFocalLengthLabel(null))
        assertEquals("35MM", header.resolveFocalLengthLabel("2026.12.29"))
        assertEquals("35MM", header.resolveFocalLengthLabel("2026.12.29 · 999MM"))

        val shot85 = MemoryRecord(
            id = "r6_1",
            photoPath = "/tmp/r6_1.jpg",
            note = "",
            location = "",
            timestampMillis = 1_798_531_200_000L,
            stampText = "2026.12.29 · 85MM",
        )
        val shot28 = MemoryRecord(
            id = "r6_2",
            photoPath = "/tmp/r6_2.jpg",
            note = "",
            location = "",
            timestampMillis = 1_798_531_260_000L,
            stampText = "2026.12.29 · 28MM · CLASSIC",
        )
        val shotNoExif = MemoryRecord(
            id = "r6_3",
            photoPath = "/tmp/r6_3.jpg",
            note = "",
            location = "",
            timestampMillis = 1_798_531_320_000L,
            stampText = "",
        )
        assertEquals("NO.01 · 85MM", header.formatHeaderSubLabel(0, shot85, isEmpty = false))
        assertEquals("NO.02 · 28MM", header.formatHeaderSubLabel(1, shot28, isEmpty = false))
        assertEquals("NO.03 · 35MM", header.formatHeaderSubLabel(2, shotNoExif, isEmpty = false))
        assertEquals("今天还没拍照哦 ✨", header.formatHeaderSubLabel(0, null, isEmpty = true))

        // 2. 首页底部页码胶囊与暗房胶片光轨把手呼吸间距（较旧版 8.dp 拉开 12..16dp）
        val addedGapDp = header.PAGINATION_TO_RAIL_GAP_DP - 8f
        assertTrue("底部页码胶囊与光轨把手净增留白应在 12..16dp 区间，实际=$addedGapDp", addedGapDp in 12f..16f)
        assertTrue("中央画框舞台底部应适度抬升（>= 20.dp）", header.STAGE_BOTTOM_LIFT_DP >= 20f)

        // 3. 暗房底片库全屏灯箱态（92%）顶部安全区动态留白平滑补足
        assertEquals(0f, ContactSheetDrawerPhysics.computeFullExpandProgress(0.58f), 0.0001f)
        assertEquals(0.5f, ContactSheetDrawerPhysics.computeFullExpandProgress(0.75f), 0.001f)
        assertEquals(1f, ContactSheetDrawerPhysics.computeFullExpandProgress(0.92f), 0.0001f)
        val halfTopPad = ContactSheetDrawerPhysics.computeHeaderTopPaddingDp(0.58f, statusBarTopDp = 48f)
        val fullTopPadNoStatus = ContactSheetDrawerPhysics.computeHeaderTopPaddingDp(0.92f, statusBarTopDp = 0f)
        val fullTopPadWithStatus = ContactSheetDrawerPhysics.computeHeaderTopPaddingDp(0.92f, statusBarTopDp = 48f)
        assertEquals(10f, halfTopPad, 0.001f)
        assertEquals(20f, fullTopPadNoStatus, 0.001f)
        assertTrue(
            "全屏灯箱态应叠加约 10dp 呼吸距与状态栏安全距，实际=$fullTopPadWithStatus",
            fullTopPadWithStatus > fullTopPadNoStatus && fullTopPadWithStatus >= 34f,
        )
        assertTrue(
            ContactSheetDrawerPhysics.computeHandleToTitleGapDp(0.92f) >
                ContactSheetDrawerPhysics.computeHandleToTitleGapDp(0.58f),
        )

        // 4. PhotoDissolveRebuildShader 纯净像素针漏斗三段物理节奏校验（总时长 1650ms，0.22 / 0.78 分界）
        val shader = com.lifecamera.app.shaders.PhotoDissolveRebuildShader
        val stage1Ms = shader.TOTAL_DURATION_MS * shader.STAGE1_END_PROGRESS
        val stage2Ms = shader.TOTAL_DURATION_MS * (shader.STAGE2_END_PROGRESS - shader.STAGE1_END_PROGRESS)
        val stage3Ms = shader.TOTAL_DURATION_MS * (1f - shader.STAGE2_END_PROGRESS)
        assertTrue("光核点燃与漏斗涌现时长应在 340..390ms 左右，实际=$stage1Ms", stage1Ms in 340f..390f)
        assertTrue("棱镜彩针漏斗流与结晶时长应在 890..960ms 左右，实际=$stage2Ms", stage2Ms in 890f..960f)
        assertTrue("精密定格成片时长应在 340..390ms 左右，实际=$stage3Ms", stage3Ms in 340f..390f)
        val src = shader.SOURCE
        assertTrue("必须从真实照片 uContent 采样像素针色彩", src.contains("uniform shader uContent;") && src.contains("uContent.eval("))
        assertTrue("应严格包含首尾零开销早退直出原图", src.contains("if (p <= 0.001 || p >= 0.995)"))
        assertTrue("应严格采用 Premultiplied Alpha 输出", src.contains("premulRgb"))
        assertFalse(src.contains("dFdx"))
        assertFalse(src.contains("dFdy"))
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
    fun photoDeckLastAndSecondToLastSwitchingHasZeroSnapBackBugs() {
        val deck = com.lifecamera.app.ui.museum.PhotoDeckPhysics

        // 覆盖 2 张、3 张、5 张照片的全部边界切换场景
        for (count in listOf(2, 3, 5)) {
            val lastIndex = count - 1
            val secondToLast = lastIndex - 1

            // 1. lastIndex - 1 -> lastIndex：短距离快速左滑必达 lastIndex（彻底根治旧版 floor(3.10+0.85)=3 回弹 Bug）
            assertEquals(
                "count=$count: 在倒数第二张($secondToLast)短距离快左滑必达最后一张($lastIndex)",
                lastIndex,
                deck.resolveTargetIndex(
                    currentPos = secondToLast + 0.10f,
                    velocityPxPerSec = -620f,
                    itemCount = count,
                    dragStartIndex = secondToLast,
                ),
            )

            // 2. lastIndex -> lastIndex - 1：短距离快速右滑必达 lastIndex - 1（彻底根治旧版 ceil(3.90-0.85)=4 回弹 Bug）
            assertEquals(
                "count=$count: 在最后一张($lastIndex)短距离快右滑必达倒数第二张($secondToLast)",
                secondToLast,
                deck.resolveTargetIndex(
                    currentPos = lastIndex - 0.10f,
                    velocityPxPerSec = 620f,
                    itemCount = count,
                    dragStartIndex = lastIndex,
                ),
            )

            // 3. 0 -> 1 与 1 -> 0：首端短距离快滑零回弹
            assertEquals(
                "count=$count: 在第 0 张短距离快左滑必达第 1 张",
                1,
                deck.resolveTargetIndex(
                    currentPos = 0.08f,
                    velocityPxPerSec = -600f,
                    itemCount = count,
                    dragStartIndex = 0,
                ),
            )
            assertEquals(
                "count=$count: 在第 1 张短距离快右滑必达第 0 张",
                0,
                deck.resolveTargetIndex(
                    currentPos = 0.92f,
                    velocityPxPerSec = 600f,
                    itemCount = count,
                    dragStartIndex = 1,
                ),
            )

            // 4. 慢速拖拽过阈值（>= 0.35f）平稳切入相邻卡，未过阈值回弹至起点
            assertEquals(
                lastIndex,
                deck.resolveTargetIndex(
                    currentPos = secondToLast + 0.38f,
                    velocityPxPerSec = 0f,
                    itemCount = count,
                    dragStartIndex = secondToLast,
                ),
            )
            assertEquals(
                secondToLast,
                deck.resolveTargetIndex(
                    currentPos = lastIndex - 0.38f,
                    velocityPxPerSec = 0f,
                    itemCount = count,
                    dragStartIndex = lastIndex,
                ),
            )
            assertEquals(
                secondToLast,
                deck.resolveTargetIndex(
                    currentPos = secondToLast + 0.22f,
                    velocityPxPerSec = 0f,
                    itemCount = count,
                    dragStartIndex = secondToLast,
                ),
            )

            // 5. 超界橡皮筋回弹后反手甩动：在 lastIndex 超界至 lastIndex + 0.18 后反手右甩必达 lastIndex - 1
            assertEquals(
                "count=$count: 末张超界后反手右甩必须切至倒数第二张",
                secondToLast,
                deck.resolveTargetIndex(
                    currentPos = lastIndex + 0.18f,
                    velocityPxPerSec = 650f,
                    itemCount = count,
                    dragStartIndex = lastIndex,
                ),
            )
            // 首张超界至 -0.18 后反手左甩必达第 1 张
            assertEquals(
                "count=$count: 首张超界后反手左甩必须切至第 1 张",
                1,
                deck.resolveTargetIndex(
                    currentPos = -0.18f,
                    velocityPxPerSec = -650f,
                    itemCount = count,
                    dragStartIndex = 0,
                ),
            )
        }

        // 6. 验证 MuseumGalleryScreen.kt 严格使用 key(record.id) 锚定节点身份并扩展可见槽位至 center±2
        val gallerySource = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertTrue("MuseumGalleryScreen.kt 必须用 key(record.id) 严格锚定卡片身份", gallerySource.contains("key(record.id)"))
        assertTrue(
            "MuseumGalleryScreen.kt 可见槽位应扩展至 (centerSlot - 2)..(centerSlot + 2)",
            gallerySource.contains("(centerSlot - 2)..(centerSlot + 2)"),
        )
    }

    @Test
    fun picoAndProViewfinderAspectRatioMatchesOutputCropExactly() {
        val contract = com.lifecamera.app.camera.ViewfinderAspectContract
        assertEquals(1.0f, contract.PICO_ASPECT_RATIO, 0.0001f)
        assertEquals(0.75f, contract.PRO_ASPECT_RATIO, 0.0001f)
        assertEquals(1.0f, contract.aspectRatioForMode(inProMode = false), 0.0001f)
        assertEquals(0.75f, contract.aspectRatioForMode(inProMode = true), 0.0001f)

        val sensorSizes = listOf(
            4000 to 3000,
            3000 to 4000,
            1920 to 1080,
            1080 to 1920,
            1280 to 960,
        )

        for ((w, h) in sensorSizes) {
            // 1. Pico 1:1 中心裁剪误差严格 < 0.005f 且严格居中
            val picoCrop = contract.computeCenterCropRect(w, h, contract.PICO_ASPECT_RATIO)
            assertTrue("Pico 裁剪边界合法: $picoCrop", picoCrop.left >= 0 && picoCrop.top >= 0 && picoCrop.right <= w && picoCrop.bottom <= h)
            assertEquals(
                "传感器 ${w}x${h} 裁剪至 Pico 1:1 后宽高比误差必须 < 0.005f，实际=${picoCrop.aspectRatio}",
                contract.PICO_ASPECT_RATIO,
                picoCrop.aspectRatio,
                0.005f,
            )
            assertTrue("Pico 裁剪应水平居中", kotlin.math.abs((w - picoCrop.right) - picoCrop.left) <= 1)
            assertTrue("Pico 裁剪应垂直居中", kotlin.math.abs((h - picoCrop.bottom) - picoCrop.top) <= 1)

            // 2. Pro 3:4 中心裁剪误差严格 < 0.005f 且严格居中
            val proCrop = contract.computeCenterCropRect(w, h, contract.PRO_ASPECT_RATIO)
            assertTrue("Pro 裁剪边界合法: $proCrop", proCrop.left >= 0 && proCrop.top >= 0 && proCrop.right <= w && proCrop.bottom <= h)
            assertEquals(
                "传感器 ${w}x${h} 裁剪至 Pro 3:4 后宽高比误差必须 < 0.005f，实际=${proCrop.aspectRatio}",
                contract.PRO_ASPECT_RATIO,
                proCrop.aspectRatio,
                0.005f,
            )
            assertTrue("Pro 裁剪应水平居中", kotlin.math.abs((w - proCrop.right) - proCrop.left) <= 1)
            assertTrue("Pro 裁剪应垂直居中", kotlin.math.abs((h - proCrop.bottom) - proCrop.top) <= 1)

            // 3. 双摄合成管线输出分辨率同样严格遵循 1:1 / 3:4 比例误差 < 0.005f
            val (dualPicoW, dualPicoH) = com.lifecamera.app.data.DualPhotoCompositorContract.computeOutputDimensions(
                primaryWidth = w,
                primaryHeight = h,
                targetAspectRatio = contract.PICO_ASPECT_RATIO,
            )
            assertEquals(
                contract.PICO_ASPECT_RATIO,
                dualPicoW.toFloat() / dualPicoH.toFloat(),
                0.005f,
            )
            val (dualProW, dualProH) = com.lifecamera.app.data.DualPhotoCompositorContract.computeOutputDimensions(
                primaryWidth = w,
                primaryHeight = h,
                targetAspectRatio = contract.PRO_ASPECT_RATIO,
            )
            assertEquals(
                contract.PRO_ASPECT_RATIO,
                dualProW.toFloat() / dualProH.toFloat(),
                0.005f,
            )
        }

        // 4. MuseumArtworkFrame 动态比例映射与安全夹紧区间校验（0.72f..1.35f）
        assertEquals(1.0f, contract.clampFrameAspectRatio(2048, 2048), 0.0001f)
        assertEquals(0.75f, contract.clampFrameAspectRatio(1536, 2048), 0.0001f)
        assertEquals(0.72f, contract.clampFrameAspectRatio(900, 2000), 0.0001f)
        assertEquals(1.35f, contract.clampFrameAspectRatio(2100, 900), 0.0001f)
        assertEquals(contract.DEFAULT_EMPTY_FRAME_ASPECT_RATIO, contract.clampFrameAspectRatio(0, 0), 0.0001f)
        assertEquals(contract.DEFAULT_EMPTY_FRAME_ASPECT_RATIO, com.lifecamera.app.ui.museum.resolveArtworkFrameAspectRatio(null), 0.0001f)

        val frameSource = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        assertFalse("MuseumArtworkFrame 不得再硬编码 .aspectRatio(0.79f)", frameSource.contains(".aspectRatio(0.79f)"))
        assertTrue("MuseumArtworkFrame 应使用动态比例 .aspectRatio(frameAspectRatio)", frameSource.contains(".aspectRatio(frameAspectRatio)"))
    }

    @Test
    fun photoDissolveRebuildShaderMatchesReferenceVideoTwoActFilmstripArchitecture() {
        val shader = com.lifecamera.app.shaders.PhotoDissolveRebuildShader
        val src = shader.SOURCE
        val lowerSrc = src.lowercase()

        // 1. 纯净像素针漏斗时长与三段物理节奏契约：1650ms，0.00->0.22 光核点燃涌现，0.22->0.78 棱镜漏斗流与晶格结晶，0.78->1.00 精密定格
        assertEquals(1650, shader.TOTAL_DURATION_MS)
        assertEquals(0.22f, shader.STAGE1_END_PROGRESS, 0.0001f)
        assertEquals(0.78f, shader.STAGE2_END_PROGRESS, 0.0001f)
        assertEquals(0.001f, shader.IDLE_START_THRESHOLD, 0.0001f)
        assertEquals(0.995f, shader.COMPLETION_ZERO_THRESHOLD, 0.0001f)
        assertEquals(1650, com.lifecamera.app.InFrameDevelopContract.DEVELOP_DURATION_MS)

        // 2. AGSL 源码核心 RGB 棱镜丝绸漏斗架构契约
        assertTrue("必须声明 uniform shader uContent;", src.contains("uniform shader uContent;"))
        assertTrue("必须通过 uContent.eval 与 samplePhotoSafe 安全采样真实照片像素", src.contains("uContent.eval(") && src.contains("samplePhotoSafe"))
        assertTrue("必须包含漏斗几何、三层棱镜光纤针束与底部光学光核", src.contains("funnelHalfWidth") && src.contains("evalPrismaticFunnelStratum") && src.contains("farStratum") && src.contains("midStratum") && src.contains("nearStratum") && src.contains("evalBottomOpticalCoreAndRays"))
        assertTrue("必须包含像素晶格结晶前沿、原位结晶波与能量守恒融合", src.contains("mosaicCellPx") && src.contains("revealWave") && src.contains("screenBlend") && src.contains("settleEaseOutCubic"))

        // 3. 严苛负向红线：彻底禁止胶片带、齿孔、体积光束、散景光斑、彩虹伪色与暗房洗印逻辑
        val forbiddenEffectKeywords = listOf(
            "sprocket",
            "filmstrip",
            "godray",
            "volumetric",
            "bokeh",
            "sdhexagon",
            "sdroundedbox",
            "rainbow",
            "amberfilmcolor",
            "developwash",
            "halidegrain",
            "amberignition",
            "corebright",
            "prismcrimson",
            "prismamber",
        )
        for (keyword in forbiddenEffectKeywords) {
            assertFalse("纯净像素针瀑布着色器严禁残留非瀑布特效关键词: $keyword", lowerSrc.contains(keyword))
        }

        // 4. Android 13+ AGSL 生产红线：零 dFdx/dFdy、首尾早退直出原图、严格 Premultiplied Alpha、0.018 暗部抖动
        assertFalse("AGSL 严禁 dFdx", src.contains("dFdx"))
        assertFalse("AGSL 严禁 dFdy", src.contains("dFdy"))
        assertTrue("必须包含 p <= 0.001 || p >= 0.995 早退直出原图", src.contains("if (p <= 0.001 || p >= 0.995)"))
        assertTrue("必须严格输出 Premultiplied Alpha", src.contains("premulRgb"))
        assertTrue("必须保留 0.018 OLED 暗部抖动防色带", src.contains("0.018"))

        // 5. Kotlin 侧三段进度单调性与首尾零开销边界验证
        val stage1Samples = listOf(0.0f, 0.06f, 0.12f, 0.18f, 0.22f).map { shader.computeEmergeProgress(it) }
        for (i in 0 until stage1Samples.lastIndex) {
            assertTrue("启幕涌现进度必须单调递增: $stage1Samples", stage1Samples[i] < stage1Samples[i + 1])
        }
        assertEquals(0f, stage1Samples.first(), 0.0001f)
        assertEquals(1f, stage1Samples.last(), 0.0001f)

        val stage2Samples = listOf(0.22f, 0.36f, 0.50f, 0.64f, 0.78f).map { shader.computeCascadeProgress(it) }
        for (i in 0 until stage2Samples.lastIndex) {
            assertTrue("瀑布倾泻沉降进度必须单调递增: $stage2Samples", stage2Samples[i] < stage2Samples[i + 1])
        }
        assertEquals(0f, stage2Samples.first(), 0.0001f)
        assertEquals(1f, stage2Samples.last(), 0.0001f)

        val stage3Samples = listOf(0.78f, 0.84f, 0.90f, 0.96f, 1.0f).map { shader.computeSettleProgress(it) }
        for (i in 0 until stage3Samples.lastIndex) {
            assertTrue("精密定格进度必须单调递增: $stage3Samples", stage3Samples[i] < stage3Samples[i + 1])
        }
        assertEquals(0f, stage3Samples.first(), 0.0001f)
        assertEquals(1f, stage3Samples.last(), 0.0001f)

        // 6. 首尾零开销跳过与调用方纯净渲染校验
        assertTrue(shader.shouldSkipEffect(0f))
        assertTrue(shader.shouldSkipEffect(0.001f))
        assertFalse(shader.shouldSkipEffect(0.50f))
        assertTrue(shader.shouldSkipEffect(0.995f))
        assertTrue(shader.isCompleteAndZeroed(0.995f))
        assertEquals(0f, shader.computeNeedleCascadeIntensity(0.001f), 0.0001f)
        assertEquals(0f, shader.computeNeedleCascadeIntensity(0.995f), 0.0001f)
        assertEquals(0f, shader.computeOuterAuraHaloIntensity(0.50f), 0.0001f)

        val frameSource = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        assertTrue("MuseumArtworkFrame 应通过 RenderEffect 直接对真实照片执行像素针瀑布显影", frameSource.contains("PhotoDissolveRebuildShader.createRenderEffectOrNull("))
        assertFalse("MuseumArtworkFrame 不得残留暗琥珀负片 ColorFilter", frameSource.contains("developColorFilter"))
        assertFalse("MuseumArtworkFrame 不得残留画框外围琥珀光晕", frameSource.contains("developHaloStrength"))
        assertFalse("MuseumArtworkFrame 不得残留玻璃琥珀高光", frameSource.contains("rebuildSheenStrength"))
    }

    @Test
    fun museumFramePbrShaderAndMaterialCraftContractsPass() {
        val pbr = com.lifecamera.app.shaders.MuseumFramePbrShader
        val src = pbr.SOURCE

        // 1. 必备 Uniform 与入口契约
        assertTrue("应声明 uResolution", src.contains("uniform float2 uResolution;"))
        assertTrue("应声明 uFrameWidth", src.contains("uniform float uFrameWidth;"))
        assertTrue("应声明 uTilt", src.contains("uniform float2 uTilt;"))
        assertTrue("应声明 uMaterialMode", src.contains("uniform float uMaterialMode;"))
        assertTrue("应声明 uRabbetShadowWidth", src.contains("uniform float uRabbetShadowWidth;"))
        assertTrue("应定义 AGSL half4 main(float2", src.contains("half4 main(float2"))

        // 2. 45° 斜接拼角、3D 铣削截面法线、GGX 微表面高光、三种 PBR 材质、物理内槽 AO 与防色带抖动
        assertTrue("应包含 45° 斜接拼角逻辑 miter / miterSeam", src.contains("miter") && src.contains("miterSeam"))
        assertTrue("应包含解析 3D 铣削截面法线 profileNormal", src.contains("profileNormal"))
        assertTrue("应包含 GGX 微表面高光 ggx / ggxSpecular", src.contains("ggx") && src.contains("ggxSpecular"))
        assertTrue("应包含黑胡桃实木程序化 PBR walnut", src.contains("walnut"))
        assertTrue("应包含拉丝香槟青铜 PBR brushed", src.contains("brushed"))
        assertTrue("应包含喷砂阳极氧化黑曜石 PBR anodized", src.contains("anodized"))
        assertTrue("应包含物理内槽环境光遮蔽 rabbetAO", src.contains("rabbetAO"))
        assertTrue("应包含 0.018 OLED 暗部三角形抖动防色带", src.contains("0.018"))

        // 3. 严格遵守 Android 13+ AGSL 红线：零 dFdx/dFdy、严格 Premultiplied Alpha
        assertFalse("AGSL 严禁 dFdx", src.contains("dFdx"))
        assertFalse("AGSL 严禁 dFdy", src.contains("dFdy"))
        assertTrue("AGSL 必须严格 Premultiplied Alpha 输出 premulRgb", src.contains("premulRgb"))

        // 4. 三种材质预设与 MuseumFrameStyle 精准一一映射
        assertEquals(0f, pbr.MATERIAL_WALNUT, 0.0001f)
        assertEquals(1f, pbr.MATERIAL_EBONY, 0.0001f)
        assertEquals(2f, pbr.MATERIAL_BRONZE, 0.0001f)
        val styles = com.lifecamera.app.ui.museum.MuseumFrameStyle.entries
        assertEquals(3, styles.size)
        assertEquals(3, styles.map { it.pbrMaterialMode }.toSet().size)
        assertEquals(pbr.MATERIAL_WALNUT, com.lifecamera.app.ui.museum.MuseumFrameStyle.WALNUT.pbrMaterialMode, 0.0001f)
        assertEquals(pbr.MATERIAL_EBONY, com.lifecamera.app.ui.museum.MuseumFrameStyle.MATTE_EBONY.pbrMaterialMode, 0.0001f)
        assertEquals(pbr.MATERIAL_BRONZE, com.lifecamera.app.ui.museum.MuseumFrameStyle.BRUSHED_BRONZE.pbrMaterialMode, 0.0001f)

        // 5. MuseumArtworkFrame 源码接入 PBR 着色器并保留动态宽高比、0.5dp 精密倒角/铭牌描边、等宽数字与 7 级微标点
        val frameSource = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        assertTrue("MuseumArtworkFrame 必须接入 MuseumFramePbrShader", frameSource.contains("MuseumFramePbrShader"))
        assertTrue("MuseumArtworkFrame 必须保留动态宽高比 .aspectRatio(frameAspectRatio)", frameSource.contains(".aspectRatio(frameAspectRatio)"))
        assertFalse("MuseumArtworkFrame 不得退回硬编码 .aspectRatio(0.79f)", frameSource.contains(".aspectRatio(0.79f)"))
        assertTrue("光学玻璃与铭牌应包含 0.5.dp 精密描边与内唇捕光", frameSource.contains("0.5.dp.toPx()"))
        assertTrue("MuseumBrassPlaque 应启用等宽数字排印 fontFeatureSettings = \"tnum\"", frameSource.contains("fontFeatureSettings = \"tnum\""))
        assertTrue("MuseumArtworkFrame 应保留 7 级克制微标点 PhotoRarityMicroDot 与菱形微标点", frameSource.contains("fun PhotoRarityMicroDot") && frameSource.contains("isDiamondDot"))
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
    fun dualCameraGlassCraftDarkroomDrawerAndDetailTypographyPassContracts() {
        // 1. 双摄光学镜框与分屏隔断契约（AndroidLiquidGlass / DoubleTake / BeReal / haze）
        val dualContract = com.lifecamera.app.ui.camera.DualCameraContract
        assertEquals(0.75f, dualContract.PIP_OUTER_RIM_DP, 0.0001f)
        assertEquals(1.0f, dualContract.PIP_INNER_SEAM_DP, 0.0001f)
        assertEquals(1.0f, dualContract.SPLIT_OPTICAL_BAR_DP, 0.0001f)
        assertEquals(1.04f, dualContract.PIP_DRAG_SCALE, 0.0001f)
        assertTrue(
            "拖起 PiP 时投影海拔必须高于静止态",
            dualContract.PIP_DRAG_ELEVATION_DP > dualContract.PIP_REST_ELEVATION_DP,
        )

        val dualOverlaySrc = File("src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt").readText()
        assertTrue("PiP 应包含外层 0.75dp 冷银镜框契约引用", dualOverlaySrc.contains("DualCameraContract.PIP_OUTER_RIM_DP"))
        assertTrue("PiP 应包含内层 1dp 深暗装配缝契约引用", dualOverlaySrc.contains("DualCameraContract.PIP_INNER_SEAM_DP"))
        assertTrue("PiP 应包含拖起海拔抬升与顶部边缘微光", dualOverlaySrc.contains("dragLiftProgress") && dualOverlaySrc.contains("ambientElevationDp") && dualOverlaySrc.contains("contactElevationDp"))
        assertTrue("分屏互换圆钮应具备 0.5.dp 上沿高光与微投影", dualOverlaySrc.contains("0.5.dp") && dualOverlaySrc.contains("drawArc"))
        assertTrue("双摄底部形态条应具备平滑弹簧位移高亮滑块", dualOverlaySrc.contains("dual_shape_capsule_spring_indicator") && dualOverlaySrc.contains("animatedSlotIndex"))

        val dualHostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue("分屏分割线应升级为 1dp 阳极氧化暗金/黑曜石隔断条", dualHostSrc.contains("DualCameraContract.SPLIT_OPTICAL_BAR_DP.dp"))

        // 2. 暗房接触印相抽屉材质、顶沿高光、底片微描边与等宽数字排印契约（Darkroom / Apple Photos / Lapse）
        val drawerShader = com.lifecamera.app.ui.album.DarkroomSurfaceDitherShader
        assertEquals(0.018f, drawerShader.DITHER_AMPLITUDE, 0.0001f)
        assertEquals(0.5f, drawerShader.TOP_RIM_HIGHLIGHT_DP, 0.0001f)
        assertEquals(0.5f, drawerShader.FILM_TILE_BORDER_DP, 0.0001f)
        assertEquals(0.08f, drawerShader.FILM_TILE_BORDER_ALPHA, 0.0001f)
        assertTrue("暗房着色器应包含顶缘自上而下漫射衰减 topDiffuseGlow", drawerShader.SOURCE.contains("topDiffuseGlow"))
        assertTrue("暗房着色器应包含暗房微颗粒质感 darkroomMicroGrain", drawerShader.SOURCE.contains("darkroomMicroGrain"))
        assertTrue("暗房着色器应严格输出 Premultiplied Alpha", drawerShader.SOURCE.contains("premulRgb"))
        assertFalse("暗房着色器严禁 dFdx", drawerShader.SOURCE.contains("dFdx"))
        assertFalse("暗房着色器严禁 dFdy", drawerShader.SOURCE.contains("dFdy"))

        val drawerPhysics = com.lifecamera.app.ui.album.ContactSheetDrawerPhysics
        assertEquals(0.58f, drawerPhysics.HALF_SHEET_FRACTION, 0.0001f)
        assertEquals(0.92f, drawerPhysics.FULL_SHEET_FRACTION, 0.0001f)
        assertEquals(0.94f, drawerPhysics.GALLERY_MIN_SCALE, 0.0001f)

        val drawerSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()
        assertTrue("暗房抽屉顶沿应使用 0.5dp 冷白高光渐变", drawerSrc.contains("SheetTopRimHighlight") && drawerSrc.contains("TOP_RIM_HIGHLIGHT_DP"))
        assertTrue("底片网格单元应叠加 0.5dp rgba(255,255,255,0.08) 暗房胶片框描边", drawerSrc.contains("ContactSheetFilmFrameBorder") && drawerSrc.contains("Color.White.copy(alpha = 0.08f)"))
        assertTrue("暗房日期分组与计数应启用等宽数字 tnum", drawerSrc.contains("fontFeatureSettings = \"tnum\""))

        // 3. 展品详情页画框 PBR / 动态比例与 7 级策展排印红线校验（Glass / Mubi / Marathon Ratings）
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val artworkFrameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        assertTrue("展品详情页应接入 MuseumArtworkFrame（内置 MuseumFramePbrShader 与动态真实宽高比）", detailSrc.contains("MuseumArtworkFrame("))
        assertTrue("MuseumArtworkFrame 应接入 MuseumFramePbrShader 与动态宽高比解析", artworkFrameSrc.contains("MuseumFramePbrShader") && artworkFrameSrc.contains("resolveArtworkFrameAspectRatio"))
        assertEquals(7, PhotoRarity.SCALE_SEGMENT_COUNT)
        assertEquals("普通", PhotoRarity.COMMON.displayName)
        assertEquals("神话", PhotoRarity.MYTHIC.displayName)
        assertTrue("详情页 7 级评级标尺与 4 维卡片应使用 0.5.dp 冷金属边线", detailSrc.contains("GalleryCoolMetalRim") && detailSrc.contains("width = 0.5.dp"))
        assertTrue("详情页 4 维指标应完整覆盖构图/光影/情绪/叙事", detailSrc.contains("\"构图\"") && detailSrc.contains("\"光影\"") && detailSrc.contains("\"情绪\"") && detailSrc.contains("\"叙事\""))
        assertTrue("详情页评级标尺与胶片编号应启用等宽数字 tnum", detailSrc.contains("fontFeatureSettings = \"tnum\""))

        // 严格守住零 /100、零古风文案、零徽章图鉴红线
        assertFalse("展品详情页严禁出现 /100 机械打分", detailSrc.contains("/100") || detailSrc.contains("分/100"))
        for (archaic in listOf("墨韵", "钤印", "雅鉴", "藏品图鉴", "徽章图鉴")) {
            assertFalse("展品详情页严禁出现老气古风或徽章图鉴文案: $archaic", detailSrc.contains(archaic))
        }
    }

    @Test
    fun round7StarlightDiffractionAndAuraParallaxContractsPass() {
        // 1. 劳斯莱斯星空顶物理光纤衍射微光 v2（StarlightHeadlinerShader）契约校验
        val starlight = com.lifecamera.app.shaders.StarlightHeadlinerShader
        val starSrc = starlight.SOURCE
        assertEquals(0.018f, starlight.OLED_TPDF_DITHER_AMPLITUDE, 0.0001f)
        assertTrue(
            "主星密度应严格落在 4%~6% 区间（阈值 0.94..0.96）",
            starlight.HERO_STAR_DENSITY_THRESHOLD in 0.94f..0.96f,
        )
        assertFalse("星空顶 AGSL 严禁出现 dFdx", starSrc.contains("dFdx"))
        assertFalse("星空顶 AGSL 严禁出现 dFdy", starSrc.contains("dFdy"))
        assertTrue("星空顶 AGSL 必须保留纯黑丝绒基底 #010102", starSrc.contains("float3(0.0039, 0.0039, 0.0078)"))
        assertTrue("星空顶 AGSL 必须包含 Premultiplied Alpha 输出", starSrc.contains("premulRgb"))
        assertTrue("星空顶 AGSL 必须升级为 0.018 三角形 OLED 抖动（TPDF）", starSrc.contains("0.018") && starSrc.contains("tpdfA - tpdfB"))
        assertFalse("星空顶 AGSL 不应残留旧版均匀 1.0 / 255.0 抖动", starSrc.contains("1.0 / 255.0"))
        assertTrue("星空顶 AGSL 应包含普朗克黑体 4 档色温映射", starSrc.contains("samplePlanckStarColor") && starSrc.contains("planck9000K") && starSrc.contains("planck3800K"))
        assertTrue("星空顶 AGSL 应包含双频非周期呼吸闪烁", starSrc.contains("aperiodicTwinkle") && starSrc.contains("1.6180339"))
        assertTrue("星空顶 AGSL 应包含 Airy 核心与 4 芒光学光纤衍射微光", starSrc.contains("airyCore") && starSrc.contains("diffractionCross") && starSrc.contains("heroDiffractionStarLayer"))
        assertTrue("星空顶 AGSL 应保留顶栏安全星光衰减遮罩", starSrc.contains("headerStarSafeMask"))

        // 2. 光色氛围视差散射 v2（PhotoAmbientAuraShader）契约校验
        val aura = com.lifecamera.app.shaders.PhotoAmbientAuraShader
        val auraSrc = aura.SOURCE
        assertEquals(0.24f, aura.TOP_STARLIGHT_GUARD_CUTOFF_Y, 0.0001f)
        assertEquals(0.018f, aura.OLED_TPDF_DITHER_AMPLITUDE, 0.0001f)
        assertFalse("光色氛围 AGSL 严禁出现 dFdx", auraSrc.contains("dFdx"))
        assertFalse("光色氛围 AGSL 严禁出现 dFdy", auraSrc.contains("dFdy"))
        assertTrue("光色氛围 AGSL 必须包含视差位移 uniform uParallaxOffset", auraSrc.contains("uniform float uParallaxOffset;"))
        assertTrue("光色氛围 AGSL 必须包含滑动速度 uniform uSwipeVelocity", auraSrc.contains("uniform float uSwipeVelocity;"))
        assertTrue("光色氛围 AGSL 必须在顶部 y < 0.24 严格衰减归零保护星空顶", auraSrc.contains("smoothstep(0.24, 0.44, uv.y)"))
        assertTrue("光色氛围 AGSL 必须包含三点非对称散射光瓣与暖暗微反光", auraSrc.contains("mainLobe") && auraSrc.contains("subLobeA") && auraSrc.contains("subLobeB") && auraSrc.contains("warmDarkBounce"))
        assertTrue("光色氛围 AGSL 必须包含 0.018 三角形 OLED 抖动（TPDF）", auraSrc.contains("0.018") && auraSrc.contains("tpdfA - tpdfB"))
        assertTrue("光色氛围 AGSL 必须包含 Premultiplied Alpha 输出", auraSrc.contains("premulRgb"))

        // 视差与速度限幅函数边界校验
        assertEquals(0f, aura.computeClampedParallaxOffset(0f), 0.0001f)
        assertEquals(0f, aura.computeClampedParallaxOffset(Float.NaN), 0.0001f)
        assertEquals(1f, aura.computeClampedParallaxOffset(10f), 0.0001f)
        assertEquals(-1f, aura.computeClampedParallaxOffset(-10f), 0.0001f)
        assertTrue("小幅滑动视差应保持克制且与方向一致", aura.computeClampedParallaxOffset(0.5f) in 0.25f..0.45f)

        assertEquals(0f, aura.computeClampedSwipeVelocity(0f), 0.0001f)
        assertEquals(0f, aura.computeClampedSwipeVelocity(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(1f, aura.computeClampedSwipeVelocity(40f), 0.0001f)
        assertEquals(-1f, aura.computeClampedSwipeVelocity(-40f), 0.0001f)

        // 3. 画廊主页联调与零分配缓存契约校验（MuseumGalleryScreen）
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val starlightIdx = gallerySrc.indexOf(".starlightHeadlinerBackground(")
        val auraIdx = gallerySrc.indexOf(".photoAmbientAuraOverlay(")
        assertTrue("星空顶必须叠放于光色氛围层之下（先绘制星空顶再叠加氛围层）", starlightIdx > 0 && auraIdx > starlightIdx)
        assertTrue("画廊主页应将平滑视差位移与速度传递给 photoAmbientAuraOverlay", gallerySrc.contains("parallaxOffset = smoothAuraParallaxOffset") && gallerySrc.contains("swipeVelocity = smoothAuraSwipeVelocity"))

        val starlightFileSrc = File("src/main/java/com/lifecamera/app/shaders/StarlightHeadlinerShader.kt").readText()
        val auraFileSrc = File("src/main/java/com/lifecamera/app/shaders/PhotoAmbientAuraShader.kt").readText()
        assertTrue("StarlightHeadlinerShader 必须通过 remember 缓存 RuntimeShader 与 ShaderBrush", starlightFileSrc.contains("val shader = remember") && starlightFileSrc.contains("val brush = remember(shader)"))
        assertTrue("PhotoAmbientAuraShader 必须通过 remember 缓存 RuntimeShader 与 ShaderBrush", auraFileSrc.contains("val shader = remember") && auraFileSrc.contains("val brush = remember(shader)"))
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
    fun round9TactileSoundscapeSynthesisVelocityMappingThrottleAndUiWiringContractsPass() {
        val contract = com.lifecamera.app.audio.TactileAcousticContract

        // 1. 速度归一化与映射音高/振幅单调性及安全上下界
        assertEquals(0f, contract.normalizeDragVelocity(Float.NaN), 0.0001f)
        assertEquals(0f, contract.normalizeDragVelocity(Float.POSITIVE_INFINITY), 0.0001f)
        assertEquals(0f, contract.normalizeDragVelocity(0f), 0.0001f)
        assertEquals(1f, contract.normalizeDragVelocity(99999f, referenceMax = 2000f), 0.0001f)
        assertEquals(0.5f, contract.normalizeDragVelocity(-1000f, referenceMax = 2000f), 0.0001f)

        val nanParams = contract.mapWheelVelocity(Float.NaN)
        assertEquals(contract.WHEEL_PITCH_MIN_HZ, nanParams.pitchHz, 0.01f)
        assertEquals(contract.WHEEL_GAIN_MIN, nanParams.gain, 0.001f)
        assertEquals(0, nanParams.bucketIndex)
        assertFalse(nanParams.useCrispTick)

        val velocities = floatArrayOf(0f, 0.15f, 0.35f, 0.55f, 0.78f, 1.0f)
        var prevPitch = -1f
        var prevGain = -1f
        var prevBucket = -1
        for (v in velocities) {
            val p = contract.mapWheelVelocity(v)
            assertTrue("音高应位于安全上下界内: ${p.pitchHz}", p.pitchHz in contract.WHEEL_PITCH_MIN_HZ..contract.WHEEL_PITCH_MAX_HZ)
            assertTrue("增益应位于安全上下界内: ${p.gain}", p.gain in contract.WHEEL_GAIN_MIN..contract.WHEEL_GAIN_MAX)
            assertTrue("分桶索引应合法: ${p.bucketIndex}", p.bucketIndex in 0 until contract.WHEEL_VELOCITY_BUCKET_COUNT)
            if (prevPitch >= 0f) {
                assertTrue("音高应随速度严格单调递增: $prevPitch -> ${p.pitchHz}", p.pitchHz > prevPitch)
                assertTrue("振幅增益应随速度严格单调递增: $prevGain -> ${p.gain}", p.gain > prevGain)
                assertTrue("分桶索引应随速度单调不减: $prevBucket -> ${p.bucketIndex}", p.bucketIndex >= prevBucket)
            }
            prevPitch = p.pitchHz
            prevGain = p.gain
            prevBucket = p.bucketIndex
        }
        val maxParams = contract.mapWheelVelocity(2.5f)
        assertEquals(contract.WHEEL_PITCH_MAX_HZ, maxParams.pitchHz, 0.01f)
        assertEquals(contract.WHEEL_GAIN_MAX, maxParams.gain, 0.001f)
        assertEquals(contract.WHEEL_VELOCITY_BUCKET_COUNT - 1, maxParams.bucketIndex)
        assertTrue(maxParams.useCrispTick)

        // 2. 节流窗口防爆音逻辑校验
        assertTrue("首次触发必须放行", contract.shouldEmitThrottledTick(nowMs = 100L, lastEmitMs = 0L))
        assertFalse("节流窗口内连续触发应被抑制防爆音", contract.shouldEmitThrottledTick(nowMs = 115L, lastEmitMs = 100L, minIntervalMs = 22L))
        assertFalse("临界前 1ms 仍应抑制", contract.shouldEmitThrottledTick(nowMs = 121L, lastEmitMs = 100L, minIntervalMs = 22L))
        assertTrue("到达最小间隔边界应放行", contract.shouldEmitThrottledTick(nowMs = 122L, lastEmitMs = 100L, minIntervalMs = 22L))
        assertTrue("时钟回拨安全放行避免永久锁死", contract.shouldEmitThrottledTick(nowMs = 80L, lastEmitMs = 100L, minIntervalMs = 22L))

        // 3. 全部物理声景 PCM 波形质量校验：无 NaN/Infinity、严格 [-1f, 1f]、非静音、首尾零交叉防爆音
        val waveforms = linkedMapOf(
            "picoShutter" to contract.synthesizePicoShutterFloatPcm(),
            "proLeafShutter" to contract.synthesizeProLeafShutterFloatPcm(),
            "wheelSlow" to contract.synthesizeKnurledWheelTickFloatPcm(0.1f),
            "wheelFast" to contract.synthesizeKnurledWheelTickFloatPcm(0.95f),
            "magneticCornerSnap" to contract.synthesizeMagneticCornerSnapFloatPcm(),
            "deckCardDetent" to contract.synthesizeDeckCardDetentFloatPcm(),
            "drawerLatchExpand" to contract.synthesizeDarkroomDrawerLatchFloatPcm(expanded = true),
            "drawerLatchCollapse" to contract.synthesizeDarkroomDrawerLatchFloatPcm(expanded = false),
            "developCompleteChime" to contract.synthesizeDevelopCompleteChimeFloatPcm(),
        )

        for ((name, samples) in waveforms) {
            assertTrue("$name 波形长度应有效 (> 400 samples)", samples.size > 400)
            assertEquals("$name 首采样必须零交叉防爆音", 0f, samples.first(), 0.00001f)
            assertEquals("$name 尾采样必须零交叉防爆音", 0f, samples.last(), 0.00001f)
            var peak = 0f
            for (s in samples) {
                assertTrue("$name 不得包含 NaN 或 Infinity", s.isFinite())
                assertTrue("$name 采样幅值必须严格在 [-1f, 1f] 内: $s", s in -1f..1f)
                val a = kotlin.math.abs(s)
                if (a > peak) peak = a
            }
            assertTrue("$name 不应为静音波形: peak=$peak", peak > 0.02f)

            val pcm16 = contract.floatPcmToShortArray(samples)
            assertEquals("$name 16-bit PCM 长度应与浮点一致", samples.size, pcm16.size)
            assertEquals("$name 16-bit PCM 首采样应归零", 0.toShort(), pcm16.first())
            assertEquals("$name 16-bit PCM 尾采样应归零", 0.toShort(), pcm16.last())
        }

        // Pro 镜间叶片两段式快门应比 Pico 轻脆单段快门更长且更具物理余韵
        assertTrue(
            "Pro 两段式镜间叶片快门时长应大于 Pico 轻脆弹簧快门",
            waveforms.getValue("proLeafShutter").size > waveforms.getValue("picoShutter").size,
        )

        // 4. TactileEngine 多段触觉原语支持度检查与全链路 UI 接入验证
        val engineSrc = File("src/main/java/com/lifecamera/app/audio/TactileEngine.kt").readText()
        assertTrue("TactileEngine 必须校验 vibrator.areAllPrimitivesSupported 自动降级", engineSrc.contains("areAllPrimitivesSupported"))
        assertTrue("TactileEngine 必须使用 VibrationEffect.startComposition()", engineSrc.contains("VibrationEffect.startComposition()"))
        assertTrue("TactileEngine 必须预合成缓存复用 PCM 缓冲", engineSrc.contains("TactilePcmBank") && engineSrc.contains("wheelTickBuckets"))

        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        assertTrue("DualFormCameraHost 必须为 Pico 快门接入 playPicoShutter()", hostSrc.contains("tactile.playPicoShutter()"))
        assertTrue("DualFormCameraHost 必须为 Pro 快门接入 playProLeafShutter()", hostSrc.contains("tactile.playProLeafShutter()"))

        val proScreenSrc = File("src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        assertTrue("NotBoringCameraScreen 必须为滚轮/变焦接入 playKnurledWheelTick", proScreenSrc.contains("tactile.playKnurledWheelTick("))

        val dualOverlaySrc = File("src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt").readText()
        assertTrue("DualCameraViewfinderOverlay 必须为 PiP 四角磁吸落位接入 playMagneticCornerSnap()", dualOverlaySrc.contains("tactile.playMagneticCornerSnap()"))

        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertTrue("MuseumGalleryScreen 必须为 3D 照片卡组切卡接入 playDeckCardDetent()", gallerySrc.contains("tactile.playDeckCardDetent()"))

        val drawerSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()
        assertTrue("DarkroomContactSheetDrawer 必须为 58%↔92% 档位锁扣接入 playDarkroomDrawerLatch", drawerSrc.contains("tactile.playDarkroomDrawerLatch("))

        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        assertTrue("MainActivity 必须为显影入框落定接入 playDevelopCompleteChime()", mainActivitySrc.contains("tactile.playDevelopCompleteChime()"))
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
    fun round13GalleryEmptyStateAndRemainingPbrShadersV2ContractsPass() {
        // 1. MuseumSpotlightShader v2（美术馆顶置体积聚光灯）AGSL 规范与 API 33 安全回退校验
        val spotlightSrc = MuseumSpotlightShader.SOURCE
        assertTrue("MuseumSpotlightShader 必须声明 uResolution", spotlightSrc.contains("uniform float2 uResolution;"))
        assertTrue("MuseumSpotlightShader 必须声明 uTime", spotlightSrc.contains("uniform float uTime;"))
        assertTrue("MuseumSpotlightShader 必须声明 uTilt", spotlightSrc.contains("uniform float2 uTilt;"))
        assertTrue("MuseumSpotlightShader 必须声明 uDimAmount", spotlightSrc.contains("uniform float uDimAmount;"))
        assertTrue("MuseumSpotlightShader 必须包含圆锥光学软衰减 conicalBeam", spotlightSrc.contains("conicalBeam"))
        assertTrue("MuseumSpotlightShader 必须包含瑞利空气微散射 rayleighScatter 与 dustLayer", spotlightSrc.contains("rayleighScatter") && spotlightSrc.contains("dustLayer"))
        assertTrue("MuseumSpotlightShader 必须严格保护顶部劳斯莱斯星空顶纯净度 topStarlightGuard", spotlightSrc.contains("topStarlightGuard"))
        assertTrue("MuseumSpotlightShader 必须包含 0.018 TPDF OLED 防色带抖动", spotlightSrc.contains("0.018"))
        assertTrue("MuseumSpotlightShader 必须严格输出 Premultiplied Alpha", spotlightSrc.contains("premulRgb"))
        assertEquals(0.018f, MuseumSpotlightShader.OLED_DITHER_AMPLITUDE, 0.0001f)
        assertFalse("MuseumSpotlightShader 在 API 32 应安全回退", MuseumSpotlightShader.isAgslSupported(32))
        assertTrue("MuseumSpotlightShader 在 API 33+ 应启用 AGSL", MuseumSpotlightShader.isAgslSupported(33))
        assertEquals(null, MuseumSpotlightShader.createRuntimeShaderOrNull(32))

        // 2. BrushedMetalShader v2（各向异性拉丝金属 PBR）AGSL 规范与 API 33 安全回退校验
        val metalSrc = BrushedMetalShader.SOURCE
        assertTrue("BrushedMetalShader 必须声明 uResolution", metalSrc.contains("uniform float2 uResolution;"))
        assertTrue("BrushedMetalShader 必须声明 uMetalMode", metalSrc.contains("uniform float uMetalMode;"))
        assertTrue("BrushedMetalShader 必须声明 uLightOffset", metalSrc.contains("uniform float uLightOffset;"))
        assertTrue("BrushedMetalShader 必须声明 uTilt", metalSrc.contains("uniform float2 uTilt;"))
        assertTrue("BrushedMetalShader 必须包含高频各向异性微拉丝纹理 anisoBrushGrain", metalSrc.contains("anisoBrushGrain"))
        assertTrue("BrushedMetalShader 必须包含 Filament GGX 各向异性高光 ggxAnisotropic", metalSrc.contains("ggxAnisotropic"))
        assertTrue("BrushedMetalShader 必须包含 0.018 TPDF OLED 防色带抖动", metalSrc.contains("0.018"))
        assertTrue("BrushedMetalShader 必须严格输出 Premultiplied Alpha", metalSrc.contains("premulRgb"))
        assertEquals(0.018f, BrushedMetalShader.OLED_DITHER_AMPLITUDE, 0.0001f)
        assertFalse("BrushedMetalShader 在 API 32 应安全回退", BrushedMetalShader.isAgslSupported(32))
        assertTrue("BrushedMetalShader 在 API 33+ 应启用 AGSL", BrushedMetalShader.isAgslSupported(33))
        assertEquals(null, BrushedMetalShader.createRuntimeShaderOrNull(32))

        // 3. PaperFiberShader v2（博物馆无酸棉纸微纤维 PBR）AGSL 规范与 API 33 安全回退校验
        val paperSrc = PaperFiberShader.SOURCE
        assertTrue("PaperFiberShader 必须声明 uResolution", paperSrc.contains("uniform float2 uResolution;"))
        assertTrue("PaperFiberShader 必须声明 uTilt", paperSrc.contains("uniform float2 uTilt;"))
        assertTrue("PaperFiberShader 必须声明 uWarmth", paperSrc.contains("uniform float uWarmth;"))
        assertTrue("PaperFiberShader 必须声明 uDeboss", paperSrc.contains("uniform float uDeboss;"))
        assertTrue("PaperFiberShader 必须包含双频棉浆纤维网格 dualFreqCottonMesh", paperSrc.contains("dualFreqCottonMesh"))
        assertTrue("PaperFiberShader 必须包含微表面斜向凹凸法线 paperNormal", paperSrc.contains("paperNormal"))
        assertTrue("PaperFiberShader 必须包含 0.018 TPDF OLED 防色带抖动", paperSrc.contains("0.018"))
        assertTrue("PaperFiberShader 必须严格输出 Premultiplied Alpha", paperSrc.contains("premulRgb"))
        assertEquals(0.018f, PaperFiberShader.OLED_DITHER_AMPLITUDE, 0.0001f)
        assertFalse("PaperFiberShader 在 API 32 应安全回退", PaperFiberShader.isAgslSupported(32))
        assertTrue("PaperFiberShader 在 API 33+ 应启用 AGSL", PaperFiberShader.isAgslSupported(33))
        assertEquals(null, PaperFiberShader.createRuntimeShaderOrNull(32))

        // 4. 三枚着色器严守零 dFdx / dFdy 红线，且均通过 remember + createRuntimeShaderOrNull 零每帧分配缓存
        for (src in listOf(spotlightSrc, metalSrc, paperSrc)) {
            assertFalse("AGSL 生产着色器严禁 dFdx", src.contains("dFdx"))
            assertFalse("AGSL 生产着色器严禁 dFdy", src.contains("dFdy"))
        }
        val spotlightFileSrc = File("src/main/java/com/lifecamera/app/shaders/MuseumSpotlightShader.kt").readText()
        val metalFileSrc = File("src/main/java/com/lifecamera/app/shaders/BrushedMetalShader.kt").readText()
        val paperFileSrc = File("src/main/java/com/lifecamera/app/shaders/PaperFiberShader.kt").readText()
        assertTrue("MuseumSpotlightShader 必须通过 remember + createRuntimeShaderOrNull 缓存复用", spotlightFileSrc.contains("remember { MuseumSpotlightShader.createRuntimeShaderOrNull() }"))
        assertTrue("BrushedMetalShader 必须通过 remember + createRuntimeShaderOrNull 缓存复用", metalFileSrc.contains("remember { BrushedMetalShader.createRuntimeShaderOrNull() }"))
        assertTrue("PaperFiberShader 必须通过 remember + createRuntimeShaderOrNull 缓存复用", paperFileSrc.contains("remember { PaperFiberShader.createRuntimeShaderOrNull() }"))

        // 5. 画廊空态星海展台契约与红线扫描（零假图、零首次类词、零 /100、零古风词、零 fadeIn/fadeOut/Crossfade）
        val emptyContract = com.lifecamera.app.ui.museum.GalleryEmptyStateContract
        assertEquals(0.5f, emptyContract.FRAME_HAIRLINE_DP, 0.0001f)
        assertTrue("空态顶部引导应明确提示下拉打开暗房底片库", emptyContract.TOP_GUIDE_TEXT.contains("下拉"))
        assertTrue("空态底部手势条无障碍语义应明确提示上滑开启相机（视觉严格零文字）", emptyContract.BOTTOM_GUIDE_A11Y_DESCRIPTION.contains("上滑"))

        val forbiddenEmptyTerms = listOf(
            "第一次", "初次", "首次", "/100",
            "岁月", "光阴", "乌丝栏", "宣纸", "古韵", "沧桑", "朱砂",
            "藏印", "跋文", "展签", "入馆", "合匣", "拾光", "墨韵", "钤印", "雅鉴", "图鉴",
        )
        for (text in emptyContract.allEmptyStateTexts()) {
            assertTrue("空态展示文案不应为空", text.isNotBlank())
            for (term in forbiddenEmptyTerms) {
                assertFalse("画廊空态文案严禁包含禁用词 '$term': $text", text.contains(term))
            }
        }

        // 6. 物理阻尼呼吸微引导数值边界与 NaN/Infinity 安全校验
        assertEquals(0.5f, emptyContract.computeBreathingPulse(Float.NaN), 0.0001f)
        assertEquals(0.5f, emptyContract.computeBreathingPulse(Float.POSITIVE_INFINITY), 0.0001f)
        for (step in 0..40) {
            val t = step * 0.15f
            val pulse = emptyContract.computeBreathingPulse(t)
            val topOff = emptyContract.computeTopGuideOffsetDp(t)
            val botOff = emptyContract.computeBottomGuideOffsetDp(t)
            assertTrue("呼吸脉冲应在 [0, 1] 内: $pulse", pulse in 0f..1f)
            assertTrue("顶部引导应轻柔向下位移: $topOff", topOff in 0f..emptyContract.MAX_BREATH_OFFSET_DP)
            assertTrue("底部引导应轻柔向上位移: $botOff", botOff in -emptyContract.MAX_BREATH_OFFSET_DP..0f)
        }

        // 7. MuseumGalleryScreen.kt 源码接入校验：体积聚光灯 + 空画框剪影 + 零 fadeIn/fadeOut/Crossfade
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertTrue("空态必须接入 museumSpotlightBackground 体积聚光灯", gallerySrc.contains(".museumSpotlightBackground("))
        assertTrue("空态必须接入 MuseumEmptyStarlightStage 空画框微光学剪影", gallerySrc.contains("MuseumEmptyStarlightStage("))
        assertFalse("MuseumGalleryScreen 严禁调用 fadeIn(", gallerySrc.contains("fadeIn("))
        assertFalse("MuseumGalleryScreen 严禁调用 fadeOut(", gallerySrc.contains("fadeOut("))
        assertFalse("MuseumGalleryScreen 严禁调用 Crossfade(", gallerySrc.contains("Crossfade("))
    }

    @Test
    fun round14DarkroomDrawer120fpsBucketsDecodeSizeAndNestedScrollContractsPass() {
        val bucketContract = com.lifecamera.app.data.DarkroomBucketContract

        // 1. 相册分桶聚合、去重、异常桶过滤、排序与计数准确性
        val t1 = 1_798_400_000_000L
        val t2 = 1_798_500_000_000L
        val t3 = 1_798_600_000_000L
        val rawPhotos = listOf(
            LocalAlbumPhoto(101L, "content://media/101", t3, "b_cam", "Camera", 3000, 4000),
            LocalAlbumPhoto(102L, "content://media/102", t2, "b_cam", "Camera", 3000, 4000),
            LocalAlbumPhoto(103L, "content://media/103", t1, "b_cam", "Camera", 3000, 4000),
            // 重复 mediaId 应自动去重，不重复计数
            LocalAlbumPhoto(101L, "content://media/101", t3, "b_cam", "Camera", 3000, 4000),
            // 数量相同的两个分桶：最新时间靠前者（Favorites）应排在 Screenshots 之前
            LocalAlbumPhoto(201L, "content://media/201", t3, "b_fav", "Favorites", 2000, 2666),
            LocalAlbumPhoto(202L, "content://media/202", t1, "b_fav", "Favorites", 2000, 2666),
            LocalAlbumPhoto(301L, "content://media/301", t2, "b_shot", "Screenshots", 1080, 2400),
            LocalAlbumPhoto(302L, "content://media/302", t1, "b_shot", "Screenshots", 1080, 2400),
            // 空名、纯空白、隐藏目录 .thumbnails 与空 bucketId 异常桶应自动过滤，不出现在独立分桶胶囊中
            LocalAlbumPhoto(401L, "content://media/401", t3, "b_empty", "   ", 1000, 1000),
            LocalAlbumPhoto(402L, "content://media/402", t3, "b_hidden", ".thumbnails", 256, 256),
            LocalAlbumPhoto(403L, "content://media/403", t3, "", "NoIdBucket", 1000, 1000),
        )

        val buckets = bucketContract.aggregateBuckets(rawPhotos)
        assertEquals("应输出 全部底片 + 3 个合法真实相册桶", 4, buckets.size)
        assertEquals(bucketContract.ALL_BUCKET_ID, buckets[0].id)
        assertEquals("全部底片", buckets[0].displayName)
        assertEquals("去重后全量底片总数应为 10", 10, buckets[0].count)

        assertEquals("b_cam", buckets[1].id)
        assertEquals("Camera", buckets[1].displayName)
        assertEquals(3, buckets[1].count)

        assertEquals("同数量分桶应按最新拍摄时间降序排在前面", "b_fav", buckets[2].id)
        assertEquals(2, buckets[2].count)
        assertEquals("b_shot", buckets[3].id)
        assertEquals(2, buckets[3].count)

        assertFalse("异常隐藏桶不应出现在分桶栏", buckets.any { it.displayName.startsWith(".") || it.displayName.isBlank() })
        assertEquals(3, bucketContract.filterPhotosByBucket(rawPhotos, "b_cam").size)
        assertEquals(10, bucketContract.filterPhotosByBucket(rawPhotos, bucketContract.ALL_BUCKET_ID).size)
        assertEquals("b_fav", bucketContract.resolveActiveBucketId(buckets, "b_fav"))
        assertEquals(bucketContract.ALL_BUCKET_ID, bucketContract.resolveActiveBucketId(buckets, "deleted_bucket"))

        // 2. 网格缩略图目标解码像素尺寸边界（紧凑屏 / 标准屏 / 高 DPI 折叠屏 / 异常输入均位于安全清晰区间 <= 512px）
        val compact3Col = bucketContract.computeThumbnailDecodeSize(screenWidthDp = 320f, density = 2.0f, columnCount = 3)
        val standard3Col = bucketContract.computeThumbnailDecodeSize(screenWidthDp = 390f, density = 3.0f, columnCount = 3)
        val standard4Col = bucketContract.computeThumbnailDecodeSize(screenWidthDp = 390f, density = 3.0f, columnCount = 4)
        val highDpiFold = bucketContract.computeThumbnailDecodeSize(screenWidthDp = 640f, density = 3.5f, columnCount = 3)
        val invalidInput = bucketContract.computeThumbnailDecodeSize(screenWidthDp = Float.NaN, density = -1f, columnCount = 0)

        for (sz in listOf(compact3Col, standard3Col, standard4Col, highDpiFold, invalidInput)) {
            assertTrue("缩略图宽度应 >= ${bucketContract.MIN_THUMBNAIL_WIDTH_PX}: $sz", sz.widthPx >= bucketContract.MIN_THUMBNAIL_WIDTH_PX)
            assertTrue("缩略图高度应 >= ${bucketContract.MIN_THUMBNAIL_HEIGHT_PX}: $sz", sz.heightPx >= bucketContract.MIN_THUMBNAIL_HEIGHT_PX)
            assertTrue("缩略图宽度不得超过安全上限 512px: $sz", sz.widthPx <= bucketContract.MAX_THUMBNAIL_EDGE_PX)
            assertTrue("缩略图高度不得超过安全上限 512px: $sz", sz.heightPx <= bucketContract.MAX_THUMBNAIL_EDGE_PX)
        }
        assertTrue("同屏宽下 3 列缩略图解码宽度应大于 4 列", standard3Col.widthPx > standard4Col.widthPx)
        assertEquals("高 DPI 宽屏长边应被严格钳位至 512px 防 OOM", 512, highDpiFold.heightPx)

        // 3. 权限闭环（含 Android 14+ 部分照片授权）契约校验
        val permContract = com.lifecamera.app.ui.album.DarkroomPermissionContract
        assertEquals(com.lifecamera.app.ui.album.DarkroomMediaAccessState.FULL, permContract.resolveAccessState(true, false))
        assertEquals(com.lifecamera.app.ui.album.DarkroomMediaAccessState.PARTIAL_SELECTED, permContract.resolveAccessState(false, true))
        assertEquals(com.lifecamera.app.ui.album.DarkroomMediaAccessState.DENIED, permContract.resolveAccessState(false, false))
        assertTrue(permContract.canReadLocalPhotos(com.lifecamera.app.ui.album.DarkroomMediaAccessState.FULL))
        assertTrue(permContract.canReadLocalPhotos(com.lifecamera.app.ui.album.DarkroomMediaAccessState.PARTIAL_SELECTED))
        assertFalse(permContract.canReadLocalPhotos(com.lifecamera.app.ui.album.DarkroomMediaAccessState.DENIED))

        // 4. 顶部锚定抽屉 58% ↔ 92% 与内部网格嵌套滚动仲裁契约校验（下拉展开、上推收起）
        val nested = com.lifecamera.app.ui.album.DarkroomNestedScrollContract
        assertTrue(
            "半屏 58% 向下拉应优先展开抽屉",
            nested.shouldDrawerConsumePreScroll(deltaY = 24f, currentFraction = 0.58f, isGridAtTop = true),
        )
        assertFalse(
            "已达全屏 92% 后向下拉应交还网格自由滚动",
            nested.shouldDrawerConsumePreScroll(deltaY = 24f, currentFraction = 0.92f, isGridAtTop = true),
        )
        assertTrue(
            "网格位于底端边界时向上推应由抽屉接管平滑收起",
            nested.shouldDrawerConsumePreScroll(deltaY = -24f, currentFraction = 0.92f, isGridAtTop = true),
        )
        assertFalse(
            "网格尚未触及收起边界时向上推应先滚动网格，绝不误收抽屉",
            nested.shouldDrawerConsumePreScroll(deltaY = -24f, currentFraction = 0.92f, isGridAtTop = false),
        )
        assertEquals(
            0.58f,
            nested.computeNextFractionFromDrag(currentFraction = 0.58f, deltaY = 0f, screenHeightPx = 2400f),
            0.0001f,
        )
        assertTrue(
            "网格边界向上甩滑应由抽屉拦截执行阻尼吸附",
            nested.shouldDrawerInterceptFling(currentFraction = 0.92f, velocityY = -950f, isGridAtTop = true, wasDraggingDrawer = false),
        )
        assertFalse(
            "全屏 92% 网格中段滚动甩滑不应被抽屉抢占",
            nested.shouldDrawerInterceptFling(currentFraction = 0.92f, velocityY = -950f, isGridAtTop = false, wasDraggingDrawer = false),
        )

        // 5. 暗房抽屉全部年轻中文文案红线扫描
        val forbiddenTerms = listOf(
            "第一次", "初次", "首次", "/100",
            "岁月", "光阴", "乌丝栏", "宣纸", "古韵", "沧桑", "朱砂",
            "藏印", "跋文", "展签", "入馆", "合匣", "徽章匣", "待发掘", "拾光", "墨韵", "钤印", "雅鉴", "图鉴",
        )
        for (text in com.lifecamera.app.ui.album.DarkroomCopyContract.allUiTexts()) {
            assertTrue("暗房文案不应为空", text.isNotBlank())
            for (term in forbiddenTerms) {
                assertFalse("暗房文案严禁包含禁用词 '$term': $text", text.contains(term))
            }
        }

        // 6. 源码级 120fps 性能、稳定 key/contentType、IO Cursor 释放与入框显影衔接契约校验
        val drawerSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()
        val repoSrc = File("src/main/java/com/lifecamera/app/data/LocalAlbumRepository.kt").readText()
        val mainSrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()

        assertTrue("暗房网格日期头必须绑定稳定 key 与 contentType", drawerSrc.contains("contentType = ContactSheetItemContentType.DATE_HEADER"))
        assertTrue("暗房网格底片项必须绑定稳定 key 与 contentType", drawerSrc.contains("contentType = { ContactSheetItemContentType.PHOTO_TILE }"))
        assertTrue("暗房缩略图加载必须接入 DarkroomBucketContract.computeThumbnailDecodeSize", drawerSrc.contains("DarkroomBucketContract.computeThumbnailDecodeSize("))
        assertTrue("暗房抽屉必须接入 NestedScrollConnection 嵌套滑动仲裁", drawerSrc.contains(".nestedScroll(nestedScrollConnection)"))
        assertTrue("暗房相册分桶胶囊必须启用等宽数字 tnum", drawerSrc.contains("DarkroomAlbumBucketBar(") && drawerSrc.contains("fontFeatureSettings = \"tnum\""))
        assertFalse("DarkroomContactSheetDrawer 严禁调用 fadeIn(", drawerSrc.contains("fadeIn("))
        assertFalse("DarkroomContactSheetDrawer 严禁调用 fadeOut(", drawerSrc.contains("fadeOut("))
        assertFalse("DarkroomContactSheetDrawer 严禁调用 Crossfade(", drawerSrc.contains("Crossfade("))

        assertTrue("LocalAlbumRepository 必须在 Dispatchers.IO 中执行查询并严格 use {} 释放 Cursor", repoSrc.contains("withContext(Dispatchers.IO)") && repoSrc.contains(")?.use { cursor ->"))
        assertTrue("MainActivity 本地导入链路必须衔接方向/EXIF 规范化与 1350ms 纯净像素针瀑布入框显影", mainSrc.contains("normalizeImportedPhotoOrientationAndExif(") && mainSrc.contains("triggerInFrameDevelop(recordId)"))
    }

    @Test
    fun round15GestureArbitrationDeckPhysicsAndResponsiveLayoutContractsPass() {
        // 1. 三向手势物理方向仲裁：死区保持 UNDECIDED、滞回灰区不误锁、三向精确判定、锁轴后斜滑绝不串台
        val arb = com.lifecamera.app.ui.museum.GalleryGestureArbitrationContract
        val lockUndecided = com.lifecamera.app.ui.museum.GalleryGestureLock.UNDECIDED
        val lockHorizontal = com.lifecamera.app.ui.museum.GalleryGestureLock.HORIZONTAL_DECK
        val lockPullDown = com.lifecamera.app.ui.museum.GalleryGestureLock.PULL_DOWN_DARKROOM
        val lockPullUp = com.lifecamera.app.ui.museum.GalleryGestureLock.PULL_UP_CAMERA
        val slop = 24f

        assertEquals(1.18f, arb.HORIZONTAL_DOMINANCE_RATIO, 0.0001f)
        assertEquals(1.25f, arb.VERTICAL_DOMINANCE_RATIO, 0.0001f)

        // 1A. 死区内微抖保持 UNDECIDED 且允许短按穿透
        assertTrue(arb.shouldPassThroughTap(0f, 0f, slop))
        assertTrue(arb.shouldPassThroughTap(16f, -14f, slop))
        assertEquals(lockUndecided, arb.resolveLockedAxis(24f, 18f, slop, lockUndecided))
        assertEquals(lockUndecided, arb.resolveLockedAxis(Float.NaN, 40f, slop, lockUndecided))

        // 1B. 45° 斜角滞回灰区（不满足 1.18x 横向或 1.25x 纵向主导）保持 UNDECIDED 不草率误锁
        assertEquals(lockUndecided, arb.resolveLockedAxis(32f, 30f, slop, lockUndecided))
        assertEquals(lockUndecided, arb.resolveLockedAxis(-32f, -30f, slop, lockUndecided))

        // 1C. 三向主导夹角精确锁定
        assertEquals(lockHorizontal, arb.resolveLockedAxis(40f, 20f, slop, lockUndecided, allowHorizontal = true))
        assertEquals(lockHorizontal, arb.resolveLockedAxis(-40f, -20f, slop, lockUndecided, allowHorizontal = true))
        // 非卡组舞台区（allowHorizontal = false）横向滑动不误锁
        assertEquals(lockUndecided, arb.resolveLockedAxis(48f, 10f, slop, lockUndecided, allowHorizontal = false))
        assertEquals(lockPullDown, arb.resolveLockedAxis(16f, 40f, slop, lockUndecided))
        assertEquals(lockPullUp, arb.resolveLockedAxis(-16f, -40f, slop, lockUndecided))

        // 1D. 锁轴后同周期内大幅斜滑或反向移动绝不串台
        assertEquals(lockHorizontal, arb.resolveLockedAxis(5f, 180f, slop, currentLock = lockHorizontal))
        assertEquals(lockHorizontal, arb.resolveLockedAxis(5f, -180f, slop, currentLock = lockHorizontal))
        assertEquals(lockPullDown, arb.resolveLockedAxis(220f, -90f, slop, currentLock = lockPullDown))
        assertEquals(lockPullUp, arb.resolveLockedAxis(-220f, 90f, slop, currentLock = lockPullUp))

        // 2. 3D 卡组双曲正切（tanh）首尾边界橡皮筋阻尼单调平滑性与速度感知投影校验
        val deck = com.lifecamera.app.ui.museum.PhotoDeckPhysics
        assertEquals(0f, deck.applyBoundaryRubberBand(0f), 0.0001f)
        assertEquals(0f, deck.applyBoundaryRubberBand(Float.NaN), 0.0001f)

        val sampleOvershoots = listOf(0.02f, 0.08f, 0.16f, 0.35f, 0.80f, 2.50f, 10.0f)
        var prevBand = 0f
        for (raw in sampleOvershoots) {
            val dampedPos = deck.applyBoundaryRubberBand(raw)
            val dampedNeg = deck.applyBoundaryRubberBand(-raw)
            assertEquals("橡皮筋曲线必须严格奇对称", -dampedPos, dampedNeg, 0.0001f)
            assertTrue("橡皮筋曲线必须严格单调递增: prev=$prevBand, curr=$dampedPos", dampedPos > prevBand)
            assertTrue("橡皮筋曲线必须严格收敛在 MAX_OVERSCROLL_SLOTS 内: $dampedPos", dampedPos <= deck.MAX_OVERSCROLL_SLOTS)
            prevBand = dampedPos
        }

        // 高速果断快甩平滑投影（最多跨 2 格并安全钳位），常规快甩仍保持 1 格精准落位
        assertEquals(
            2,
            deck.resolveTargetIndex(currentPos = 0.25f, velocityPxPerSec = -2200f, itemCount = 6, dragStartIndex = 0),
        )
        assertEquals(
            3,
            deck.resolveTargetIndex(currentPos = 4.75f, velocityPxPerSec = 2200f, itemCount = 6, dragStartIndex = 5),
        )
        // 最后与倒数第二张在高速甩动下依然严守零越界、零回弹
        assertEquals(
            1,
            deck.resolveTargetIndex(currentPos = 0.12f, velocityPxPerSec = -2100f, itemCount = 2, dragStartIndex = 0),
        )
        assertEquals(
            0,
            deck.resolveTargetIndex(currentPos = 0.88f, velocityPxPerSec = 2100f, itemCount = 2, dragStartIndex = 1),
        )

        // 3. 多屏幕比例（紧凑 360×680dp / 标准 412×915dp / 超长 412×980dp）× 方图/竖图/横图安全几何校验
        val layout = com.lifecamera.app.ui.museum.MuseumResponsiveLayoutContract
        assertEquals(com.lifecamera.app.ui.museum.ViewportSizeTier.COMPACT, layout.classifyViewport(360f, 680f))
        assertEquals(com.lifecamera.app.ui.museum.ViewportSizeTier.STANDARD, layout.classifyViewport(412f, 915f))
        assertEquals(com.lifecamera.app.ui.museum.ViewportSizeTier.TALL, layout.classifyViewport(412f, 980f))

        val viewports = listOf(
            Triple(360f to 680f, 28f, 16f),
            Triple(412f to 915f, 48f, 24f),
            Triple(412f to 980f, 52f, 24f),
        )
        val photoAspects = listOf(
            1.0f,       // Pico 1:1 方图
            0.75f,      // Pro 3:4 竖图
            4f / 3f,    // 4:3 横图
        )
        for ((sizePair, topInset, bottomInset) in viewports) {
            val (vw, vh) = sizePair
            for (aspect in photoAspects) {
                val m = layout.computeLayoutMetrics(
                    viewportWidthDp = vw,
                    viewportHeightDp = vh,
                    topSafeInsetDp = topInset,
                    bottomSafeInsetDp = bottomInset,
                    photoAspectRatio = aspect,
                )
                assertTrue("画框宽度必须为正且不超过屏宽 86%: $m", m.frameWidthDp > 0f && m.frameWidthDp <= vw * 0.86f + 0.01f)
                assertTrue("画框高度必须为正且不超过舞台可用高度: $m", m.frameHeightDp > 0f && m.frameHeightDp < m.availableStageHeightDp)
                assertEquals("画框必须严格保持照片纵横比零畸变", aspect, m.frameWidthDp / m.frameHeightDp, 0.01f)
                assertTrue("画框下方必须保留足够稀有度微点与铜牌空间防重叠: $m", m.availableStageHeightDp - m.frameHeightDp >= 70f)
                assertTrue("各项留白与间距严禁出现负值: $m", m.topStarlightBreathDp >= 0f && m.stageBottomLiftDp >= 0f && m.plaqueGapDp >= 0f && m.paginationToRailGapDp >= 0f)
                assertTrue("邻卡错位露边比例应在 0.18..0.28: ${m.sidePeekOffsetRatio}", m.sidePeekOffsetRatio in 0.18f..0.28f)
                assertTrue("Pico 机身高度占比应严格落于 0.39..0.42: ${m.picoHeightRatio}", m.picoHeightRatio in 0.39f..0.42f)
            }
        }

        // 紧凑屏顶部星空留白应小于超长屏，确保紧凑屏不挤压、超长屏不空洞
        val compactPortrait = layout.computeLayoutMetrics(360f, 680f, 28f, 16f, 0.75f)
        val tallPortrait = layout.computeLayoutMetrics(412f, 980f, 52f, 24f, 0.75f)
        assertTrue(compactPortrait.topStarlightBreathDp < tallPortrait.topStarlightBreathDp)
        assertTrue(compactPortrait.paginationToRailGapDp < tallPortrait.paginationToRailGapDp)
        // 异常非有限输入安全兜底
        val fallbackMetrics = layout.computeLayoutMetrics(Float.NaN, -100f, Float.POSITIVE_INFINITY, -20f, 0f)
        assertTrue(fallbackMetrics.frameWidthDp > 0f && fallbackMetrics.frameHeightDp > 0f)

        // 4. 源码接入与红线校验
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        assertTrue("MuseumGalleryScreen 必须接入 GalleryGestureArbitrationContract", gallerySrc.contains("GalleryGestureArbitrationContract.resolveLockedAxis("))
        assertTrue("MuseumGalleryScreen 必须接入 MuseumResponsiveLayoutContract", gallerySrc.contains("MuseumResponsiveLayoutContract.computeLayoutMetrics("))
        assertTrue("MuseumGalleryScreen 必须保留 key(record.id) 防跳帧锚定", gallerySrc.contains("key(record.id)"))
        assertTrue("MuseumGalleryScreen 必须保留 (centerSlot - 2)..(centerSlot + 2)", gallerySrc.contains("(centerSlot - 2)..(centerSlot + 2)"))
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
    fun round17ExhibitLoupeFrameMaterialAndPullDismissContractsPass() {
        val loupe = com.lifecamera.app.ui.museum.ExhibitLoupeContract

        // 1. 放大镜倍率与边界钳位契约（1.0× 严格归零、2.25×/3.5× 严防黑边撕裂、NaN/负尺寸安全兜底）
        assertEquals(1.0f, loupe.MIN_SCALE, 0.0001f)
        assertEquals(2.25f, loupe.DOUBLE_TAP_SCALE, 0.0001f)
        assertEquals(3.5f, loupe.MAX_SCALE, 0.0001f)

        val (z1x, z1y) = loupe.clampOffset(offsetX = 180f, offsetY = -240f, scale = 1.0f, contentWidth = 400f, contentHeight = 500f)
        assertEquals("1.0× 偏移必须严格归零", 0f, z1x, 0.0001f)
        assertEquals("1.0× 偏移必须严格归零", 0f, z1y, 0.0001f)

        val (z225x, z225y) = loupe.clampOffset(offsetX = 999f, offsetY = -999f, scale = 2.25f, contentWidth = 400f, contentHeight = 500f)
        assertEquals("2.25× 最大 X 偏移应严格等于 w*(s-1)/2", 400f * 1.25f * 0.5f, z225x, 0.01f)
        assertEquals("2.25× 最大 Y 偏移应严格等于 -h*(s-1)/2", -500f * 1.25f * 0.5f, z225y, 0.01f)

        val (z35x, z35y) = loupe.clampOffset(offsetX = -9999f, offsetY = 9999f, scale = 5.0f, contentWidth = 400f, contentHeight = 500f)
        assertEquals("超上限倍率应先钳位至 3.5× 再限制 X 边界", -400f * 2.5f * 0.5f, z35x, 0.01f)
        assertEquals("超上限倍率应先钳位至 3.5× 再限制 Y 边界", 500f * 2.5f * 0.5f, z35y, 0.01f)

        // NaN / Infinity / 负尺寸与零尺寸安全兜底
        val (nanX, nanY) = loupe.clampOffset(Float.NaN, Float.POSITIVE_INFINITY, 2.25f, 400f, 500f)
        assertEquals(0f, nanX, 0.0001f)
        assertEquals(0f, nanY, 0.0001f)
        val (negX, negY) = loupe.clampOffset(120f, -80f, 2.25f, -400f, 0f)
        assertEquals(0f, negX, 0.0001f)
        assertEquals(0f, negY, 0.0001f)

        // 2. 双击锚点缩放与二次双击优雅复位对称性
        val zoomedFromTopLeft = loupe.computeDoubleTapTarget(
            tapX = 80f,
            tapY = 100f,
            contentWidth = 400f,
            contentHeight = 500f,
            currentScale = 1.0f,
        )
        assertEquals(2.25f, zoomedFromTopLeft.scale, 0.0001f)
        assertTrue("双击左上角时偏移应向右下正方向移动以锚定点击点", zoomedFromTopLeft.offsetX > 0f && zoomedFromTopLeft.offsetY > 0f)
        assertTrue("双击后状态应处于放大检视态", zoomedFromTopLeft.isZoomed)
        assertTrue("放大后偏移不得越出安全边界", zoomedFromTopLeft.offsetX <= 400f * 1.25f * 0.5f + 0.01f)
        assertTrue("放大后偏移不得越出安全边界", zoomedFromTopLeft.offsetY <= 500f * 1.25f * 0.5f + 0.01f)

        val resetOnSecondDoubleTap = loupe.computeDoubleTapTarget(
            tapX = 320f,
            tapY = 400f,
            contentWidth = 400f,
            contentHeight = 500f,
            currentScale = zoomedFromTopLeft.scale,
        )
        assertEquals("二次双击应优雅复位至 1.0×", 1.0f, resetOnSecondDoubleTap.scale, 0.0001f)
        assertEquals(0f, resetOnSecondDoubleTap.offsetX, 0.0001f)
        assertEquals(0f, resetOnSecondDoubleTap.offsetY, 0.0001f)
        assertFalse("复位后应退出放大态", resetOnSecondDoubleTap.isZoomed)

        // 策展信息物理退让系数与等宽倍率标签
        assertEquals(0f, loupe.computeCuratorialChromeRetreat(1.0f), 0.0001f)
        assertEquals(0f, loupe.computeCuratorialChromeRetreat(1.02f), 0.0001f)
        assertTrue(loupe.computeCuratorialChromeRetreat(1.5f) == 1.0f)
        assertEquals("2.25×", loupe.formatZoomLabel(2.25f))

        // 3. 顶部下拉弹性退回阈值与「放大态 / 非顶部禁用下拉退回」防冲突契约
        val halfPull = loupe.computePullToDismissFeedback(
            dragDownPx = 100f,
            thresholdPx = 200f,
            isZoomed = false,
            isAtScrollTop = true,
        )
        assertEquals(0.5f, halfPull.progress, 0.001f)
        assertTrue("半程下拉应有柔和阻尼位移且微缩于 (0.88, 1.0)", halfPull.dampedTranslationYPx > 0f && halfPull.scale in 0.88f..0.99f)
        assertFalse("未达阈值不得触发退回", halfPull.shouldDismiss)

        val fullPull = loupe.computePullToDismissFeedback(
            dragDownPx = 220f,
            thresholdPx = 200f,
            isZoomed = false,
            isAtScrollTop = true,
        )
        assertEquals(1.0f, fullPull.progress, 0.001f)
        assertEquals(loupe.MIN_DISMISS_SCALE, fullPull.scale, 0.001f)
        assertTrue("达到阈值应触发弹性退回", fullPull.shouldDismiss)
        assertTrue("阻尼位移应随下拉距离单调递增", fullPull.dampedTranslationYPx > halfPull.dampedTranslationYPx)

        // 放大态严格禁用下拉退回
        val zoomedPull = loupe.computePullToDismissFeedback(
            dragDownPx = 300f,
            thresholdPx = 200f,
            isZoomed = true,
            isAtScrollTop = true,
        )
        assertEquals(0f, zoomedPull.progress, 0.0001f)
        assertEquals(0f, zoomedPull.dampedTranslationYPx, 0.0001f)
        assertEquals(1.0f, zoomedPull.scale, 0.0001f)
        assertFalse("放大态严禁触发下拉退回", zoomedPull.shouldDismiss)

        // 未滚动归顶严格禁用下拉退回
        val scrolledPull = loupe.computePullToDismissFeedback(
            dragDownPx = 300f,
            thresholdPx = 200f,
            isZoomed = false,
            isAtScrollTop = false,
        )
        assertFalse("未归顶严禁触发下拉退回", scrolledPull.shouldDismiss)
        assertEquals(0f, scrolledPull.progress, 0.0001f)

        // 4. 3 种 3D 画框 PBR 材质切换持久化往返（round-trip）与向后兼容校验
        val fakePrefs = InMemorySharedPreferences()
        val repo = MemoryRepository(fakePrefs)
        val baseRecord = MemoryRecord(
            id = "frame_rt_1",
            photoPath = "/tmp/frame_rt_1.jpg",
            note = "晚霞把画框边染成了暖金色",
            location = "",
            timestampMillis = 1_798_500_000_000L,
            stampText = "2026.12.29 · 35MM",
        )
        repo.addMemory(baseRecord)

        val materialPairs = listOf(
            Triple(MemoryRecord.FRAME_STYLE_WALNUT, MemoryRecord.MAT_THEME_CREAM_OAK, com.lifecamera.app.ui.museum.MuseumFrameStyle.WALNUT),
            Triple(MemoryRecord.FRAME_STYLE_MATTE_EBONY, MemoryRecord.MAT_THEME_PURE_MINIMAL, com.lifecamera.app.ui.museum.MuseumFrameStyle.MATTE_EBONY),
            Triple(MemoryRecord.FRAME_STYLE_BRUSHED_BRONZE, MemoryRecord.MAT_THEME_MINT_SALT, com.lifecamera.app.ui.museum.MuseumFrameStyle.BRUSHED_BRONZE),
        )
        for ((frameKey, matKey, expectedStyle) in materialPairs) {
            repo.updateFrameStyle(baseRecord.id, frameStyle = frameKey, matTheme = matKey)
            val reloaded = repo.load().memories.first { it.id == baseRecord.id }
            assertEquals("frameStyle 必须持久化往返一致", frameKey, reloaded.frameStyle)
            assertEquals("matTheme 必须持久化往返一致", matKey, reloaded.matTheme)
            val resolved = com.lifecamera.app.ui.museum.ExhibitMatTheme.resolveForRecord(
                record = reloaded,
                fallbackFrame = com.lifecamera.app.ui.museum.MuseumFrameStyle.WALNUT,
            )
            assertEquals("解析后的 MuseumFrameStyle 必须与持久化材质严格匹配", expectedStyle, resolved.frameStyle)
        }

        // 5. 展品详情页源码级接入与红线扫描（零 fadeIn/fadeOut/Crossfade、零禁用文案、imePadding 与等宽 tnum）
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()

        assertTrue("详情页必须接入 ExhibitLoupeContract", detailSrc.contains("ExhibitLoupeContract.computeDoubleTapTarget("))
        assertTrue("详情页必须接入 ExhibitLoupeContract.computePullToDismissFeedback", detailSrc.contains("ExhibitLoupeContract.computePullToDismissFeedback("))
        assertTrue("详情页必须接入 3 枚微型实体材质圆钮 ExhibitFrameMaterialSwatchRow", detailSrc.contains("ExhibitFrameMaterialSwatchRow("))
        assertTrue("详情页必须保留 imePadding() 键盘避让", detailSrc.contains(".imePadding()"))
        assertTrue("首页 3D 卡组必须同步读取持久化画框材质 resolveForRecord", gallerySrc.contains("ExhibitMatTheme.resolveForRecord("))

        for (forbidden in listOf("fadeIn(", "fadeOut(", "Crossfade(", "/100", "第一次", "初次", "首次", "墨韵", "钤印", "雅鉴")) {
            assertFalse("MuseumExhibitDetailScreen 严禁出现禁用标记或文案: $forbidden", detailSrc.contains(forbidden))
        }
    }

    @Test
    fun round18AllAgslShadersPassZeroAllocationAndStaticGuardAudit() {
        val guard = com.lifecamera.app.shaders.AgslRuntimeGuard

        // 1. 统一 AGSL 运行时守卫契约校验（API 32 回退、API 33+ 启用、0.018 TPDF 标准常量）
        assertEquals(33, guard.MIN_AGSL_SDK_INT)
        assertEquals(0.018f, guard.OLED_TPDF_DITHER_AMPLITUDE, 0.0001f)
        assertFalse("API 32 必须安全回退", guard.isAgslSupported(32))
        assertTrue("API 33 必须启用 AGSL", guard.isAgslSupported(33))
        assertEquals(null, guard.createRuntimeShaderOrNull("half4 main(float2 p){return half4(0);}", sdkInt = 32))
        assertTrue(guard.isValidAgslSource("half4 main(float2 fragCoord) { return half4(0.0); }"))
        assertFalse(guard.isValidAgslSource("half4 main(float2 p) { return half4(dF" + "dx(p.x)); }"))
        assertFalse(guard.isValidAgslSource("half4 main(float2 p) { return half4(dF" + "dy(p.y)); }"))

        // 2. 扫描全仓 shaders/ 目录下全部 .kt 文件：零 dFdx/dFdy、统一 API 33 守卫、零绘制热路径每帧 RuntimeShader/ShaderBrush 构造
        val shaderDir = File("src/main/java/com/lifecamera/app/shaders")
        assertTrue("shaders 目录必须存在", shaderDir.exists() && shaderDir.isDirectory)
        val shaderFiles = shaderDir.listFiles { file -> file.isFile && file.extension == "kt" }?.sortedBy { it.name }.orEmpty()
        assertTrue("全仓应至少包含 15 个着色器与守卫源文件", shaderFiles.size >= 15)

        val forbiddenDx = "dF" + "dx"
        val forbiddenDy = "dF" + "dy"
        val agslLiteralRegex = Regex("\"\"\"([\\s\\S]*?)\"\"\"")
        val drawBlockRegex = Regex("""(?:drawBehind|drawWithContent|onDrawBehind|Canvas\s*\([^)]*\))\s*\{""")
        var auditedShaderLiteralCount = 0

        for (file in shaderFiles) {
            val content = file.readText()
            assertTrue(
                "${file.name} 必须包含 isAgslSupported 或 AgslRuntimeGuard 版本守卫",
                content.contains("isAgslSupported") || content.contains("AgslRuntimeGuard"),
            )

            // 校验文件内所有 AGSL 三引号着色器源码字面量：零 dFdx/dFdy 且符合标准入口签名
            agslLiteralRegex.findAll(content).forEach { match ->
                val agslBody = match.groupValues[1]
                if (agslBody.contains("half4 main(")) {
                    auditedShaderLiteralCount++
                    assertFalse("${file.name} AGSL 源码严禁包含屏幕空间偏导 $forbiddenDx", agslBody.contains(forbiddenDx))
                    assertFalse("${file.name} AGSL 源码严禁包含屏幕空间偏导 $forbiddenDy", agslBody.contains(forbiddenDy))
                    assertTrue("${file.name} AGSL 源码必须通过 AgslRuntimeGuard.isValidAgslSource 校验", guard.isValidAgslSource(agslBody))
                }
            }

            // 校验每个绘制热路径回调内部均无每帧构造 RuntimeShader( 或 ShaderBrush(
            drawBlockRegex.findAll(content).forEach { match ->
                val blockBody = extractBraceBlock(content, match.range.last)
                assertFalse(
                    "${file.name} 绘制热路径严禁每帧构造 RuntimeShader(",
                    blockBody.contains("RuntimeShader("),
                )
                assertFalse(
                    "${file.name} 绘制热路径严禁每帧构造 ShaderBrush(",
                    blockBody.contains("ShaderBrush("),
                )
            }
        }
        assertTrue("应至少扫描校验 18 个 AGSL 着色器源码块，实际=$auditedShaderLiteralCount", auditedShaderLiteralCount >= 18)

        // 3. 历史着色器 DarkroomDevelopShader 与 WalnutDeskShader 全面对齐 PBR v2（0.018 TPDF + Premultiplied Alpha + API 33 回退）
        assertEquals(0.018f, DarkroomDevelopShader.OLED_TPDF_DITHER_AMPLITUDE, 0.0001f)
        assertTrue("DarkroomDevelopShader 必须包含 0.018 TPDF 抖动", DarkroomDevelopShader.SOURCE.contains("0.018 * 0.25"))
        assertTrue("DarkroomDevelopShader 必须输出 Premultiplied Alpha", DarkroomDevelopShader.SOURCE.contains("premulRgb"))
        assertFalse(DarkroomDevelopShader.isAgslSupported(32))
        assertTrue(DarkroomDevelopShader.isAgslSupported(33))
        assertEquals(null, DarkroomDevelopShader.createRuntimeShaderOrNull(32))

        assertEquals(0.018f, WalnutDeskShader.OLED_TPDF_DITHER_AMPLITUDE, 0.0001f)
        assertTrue("WalnutDeskShader 必须包含 0.018 TPDF 抖动", WalnutDeskShader.SOURCE.contains("0.018 * 0.25"))
        assertTrue("WalnutDeskShader 必须输出 Premultiplied Alpha", WalnutDeskShader.SOURCE.contains("premulRgb"))
        assertFalse(WalnutDeskShader.isAgslSupported(32))
        assertTrue(WalnutDeskShader.isAgslSupported(33))
        assertEquals(null, WalnutDeskShader.createRuntimeShaderOrNull(32))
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
    fun round19PhotoExportContractAndFileProviderManifestAudit() {
        val exportContract = com.lifecamera.app.data.PhotoExportContract

        // 1. 导出目录与 MIME 契约常量校验
        assertEquals("Pictures/人生相机", exportContract.ExportRelativePath)
        assertEquals("image/jpeg", exportContract.ExportMimeType)
        assertEquals("shared_photos", exportContract.SHARED_PHOTOS_CACHE_DIR)

        // 2. 导出文件名规范化与路径穿越字符防御
        val utc = java.util.TimeZone.getTimeZone("UTC")
        // 2026-12-29 08:30:45 UTC -> 1798533045000L
        val sampleTimeMillis = 1_798_533_045_000L
        val normalName = exportContract.buildExportDisplayName(
            recordId = "9f3a2c1b-8821-4a7d",
            capturedAtMillis = sampleTimeMillis,
            timeZone = utc,
        )
        assertEquals("LifeCamera_20261229_083045_9f3a2c1b.jpg", normalName)

        val hostileIds = listOf(
            "../../etc/passwd",
            "..\\..\\Windows\\System32",
            "bad/name\\with\u0000\n\r\tchars",
            "   ",
            ".././../",
        )
        val safePattern = Regex("""^LifeCamera_\d{8}_\d{6}_[A-Za-z0-9]{1,8}\.jpg$""")
        for (rawId in hostileIds) {
            val generated = exportContract.buildExportDisplayName(
                recordId = rawId,
                capturedAtMillis = sampleTimeMillis,
                timeZone = utc,
            )
            assertTrue("导出文件名必须满足严格安全格式: $generated", safePattern.matches(generated))
            assertFalse("导出文件名严禁包含路径穿越 '..': $generated", generated.contains(".."))
            assertFalse("导出文件名严禁包含 '/': $generated", generated.contains('/'))
            assertFalse("导出文件名严禁包含 '\\': $generated", generated.contains('\\'))
            assertFalse("导出文件名严禁包含控制字符: $generated", generated.any { it.code < 0x20 || it.code == 0x7F })
        }

        // 3. PhotoExportOutcome 三态模型校验
        val savedOutcome = com.lifecamera.app.data.PhotoExportOutcome.SavedToGallery(
            displayName = normalName,
            relativePath = exportContract.ExportRelativePath,
            mediaUri = "content://media/external/images/media/42",
        )
        val shareOutcome = com.lifecamera.app.data.PhotoExportOutcome.ShareReady(
            displayName = normalName,
            contentUri = "content://com.lifecamera.app.fileprovider/app_photos/shot_1.jpg",
        )
        val failedOutcome = com.lifecamera.app.data.PhotoExportOutcome.Failed(
            reason = "io_error",
            userMessage = "存进相册失败了",
        )
        assertEquals(exportContract.ExportMimeType, shareOutcome.mimeType)
        assertEquals(exportContract.ExportRelativePath, savedOutcome.relativePath)
        assertEquals("存进相册失败了", failedOutcome.userMessage)

        // 4. 静态清单与 FileProvider 路径配置巡检
        val manifestFile = File("src/main/AndroidManifest.xml")
        assertTrue("AndroidManifest.xml 必须存在", manifestFile.exists())
        val manifestSrc = manifestFile.readText()
        assertTrue("Manifest 必须声明 androidx.core.content.FileProvider", manifestSrc.contains("androidx.core.content.FileProvider"))
        assertTrue("FileProvider authorities 必须使用 \${applicationId}.fileprovider", manifestSrc.contains("\${applicationId}.fileprovider"))
        assertTrue("FileProvider 必须设置 android:exported=\"false\"", manifestSrc.contains("android:exported=\"false\""))
        assertTrue("FileProvider 必须开启 android:grantUriPermissions=\"true\"", manifestSrc.contains("android:grantUriPermissions=\"true\""))
        assertTrue("FileProvider 必须引用 @xml/file_paths", manifestSrc.contains("@xml/file_paths"))

        val filePathsXml = File("src/main/res/xml/file_paths.xml")
        assertTrue("res/xml/file_paths.xml 必须存在", filePathsXml.exists())
        val pathsSrc = filePathsXml.readText()
        assertTrue("file_paths.xml 必须映射 files-path", pathsSrc.contains("<files-path"))
        assertTrue("file_paths.xml 必须映射 photos/ 目录", pathsSrc.contains("path=\"photos/\""))
        assertTrue("file_paths.xml 必须映射 cache-path", pathsSrc.contains("<cache-path"))
        assertTrue("file_paths.xml 必须映射 shared_photos/ 目录", pathsSrc.contains("path=\"shared_photos/\""))

        // 5. 详情页交付入口接入与红线巡检
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue("详情页必须接入「存到相册」入口", detailSrc.contains("存到相册"))
        assertTrue("详情页必须接入「分享」入口", detailSrc.contains("分享"))
        assertTrue("详情页必须接入「已存进相册」弹簧微反馈", detailSrc.contains("已存进相册"))
        assertTrue("详情页必须调用 PhotoStorage.exportPhotoToSystemGallery", detailSrc.contains("PhotoStorage.exportPhotoToSystemGallery("))
        assertTrue("详情页必须调用 PhotoStorage.createShareablePhotoUri", detailSrc.contains("PhotoStorage.createShareablePhotoUri("))
        for (forbidden in listOf("fadeIn(", "fadeOut(", "Crossfade(", "/100", "第一次", "初次", "首次")) {
            assertFalse("MuseumExhibitDetailScreen 严禁出现禁用标记: $forbidden", detailSrc.contains(forbidden))
        }
    }

    @Test
    fun round20SharedElementTransitionContractDebounceAndReturnIndexPass() {
        val contract = com.lifecamera.app.ui.motion.SharedElementTransitionContract

        // 1. 共享元素键稳定性与无碰撞唯一性校验
        val frameKeyA1 = contract.frameSharedKey("rec-alpha-01")
        val frameKeyA2 = contract.frameSharedKey("  rec-alpha-01  ")
        val frameKeyB = contract.frameSharedKey("rec-beta-02")
        val artworkKeyA = contract.artworkSharedKey("rec-alpha-01")
        val artworkKeyB = contract.artworkSharedKey("rec-beta-02")
        assertEquals("同一 recordId（含首尾空白）生成的画框键必须稳定一致", frameKeyA1, frameKeyA2)
        assertTrue("不同 recordId 的画框键必须唯一不碰撞", frameKeyA1 != frameKeyB)
        assertTrue("不同 recordId 的画作键必须唯一不碰撞", artworkKeyA != artworkKeyB)
        assertTrue("同一 recordId 的画框键与画作键必须互斥不碰撞", frameKeyA1 != artworkKeyA)
        assertTrue("空白 recordId 应安全归一化且非空", contract.frameSharedKey("   ").startsWith(contract.FRAME_KEY_PREFIX))
        assertTrue("空白 recordId 画作键应安全归一化且非空", contract.artworkSharedKey("").startsWith(contract.ARTWORK_KEY_PREFIX))

        // 2. 进/出物理弹簧曲线契约（高阻尼无过冲、严格对齐）
        assertTrue("进入弹簧阻尼比应处于无过冲高质感区间", contract.ENTER_DAMPING_RATIO in 0.80f..1.0f)
        assertTrue("退出弹簧阻尼比应处于无过冲高质感区间", contract.EXIT_DAMPING_RATIO in 0.80f..1.0f)
        assertTrue("进入与退出刚度必须为正", contract.ENTER_STIFFNESS > 200f && contract.EXIT_STIFFNESS > 200f)
        val enterSpring = contract.boundsSpring(isEntering = true)
        val exitSpring = contract.boundsSpring(isEntering = false)
        assertEquals(contract.ENTER_DAMPING_RATIO, enterSpring.dampingRatio, 0.0001f)
        assertEquals(contract.ENTER_STIFFNESS, enterSpring.stiffness, 0.0001f)
        assertEquals(contract.EXIT_DAMPING_RATIO, exitSpring.dampingRatio, 0.0001f)
        assertEquals(contract.EXIT_STIFFNESS, exitSpring.stiffness, 0.0001f)

        // 3. NavigationDebounceGuard 防连点守卫（默认 320ms 窗口过滤与超时放行）
        val guard = com.lifecamera.app.ui.motion.NavigationDebounceGuard()
        assertEquals(320L, guard.windowMs)
        assertFalse("初始状态未锁定", guard.isLocked(1_000L))
        assertTrue("首次触发应放行", guard.tryAcquire(1_000L))
        assertTrue("窗口内（+100ms）应处于锁定态", guard.isLocked(1_100L))
        assertFalse("窗口内（+150ms）重复点击应被拦截", guard.tryAcquire(1_150L))
        assertFalse("窗口边界内（+319ms）重复点击仍应被拦截", guard.tryAcquire(1_319L))
        assertFalse("达到 320ms 窗口（+320ms）后应解除锁定", guard.isLocked(1_320L))
        assertTrue("超时后（+320ms）再次触发应正常放行", guard.tryAcquire(1_320L))
        assertFalse("新窗口内（+400ms）再次连点应被拦截", guard.tryAcquire(1_400L))
        guard.reset()
        assertFalse("reset() 后应立即解除锁定", guard.isLocked(1_400L))
        assertTrue("reset() 后应允许立即触发", guard.tryAcquire(1_400L))

        // 4. resolveReturnDeckIndex 安全归位索引解析（正常返回、展品删除后回退邻近、越界钳位、空画册归零）
        val sampleRecords = listOf(
            MemoryRecord(id = "r0", photoPath = "/tmp/0.jpg", note = "", location = "", timestampMillis = 100L),
            MemoryRecord(id = "r1", photoPath = "/tmp/1.jpg", note = "", location = "", timestampMillis = 200L),
            MemoryRecord(id = "r2", photoPath = "/tmp/2.jpg", note = "", location = "", timestampMillis = 300L),
        )
        assertEquals(
            "正常返回时应精准停留于同一张展品索引",
            1,
            contract.resolveReturnDeckIndex(sampleRecords, returningRecordId = "r1", fallbackIndex = 0),
        )
        assertEquals(
            "正常返回末张展品时应精准停留于末位索引",
            2,
            contract.resolveReturnDeckIndex(sampleRecords, returningRecordId = "r2", fallbackIndex = 0),
        )
        assertEquals(
            "展品被删除后（中段）应回退至同位置邻近合法索引",
            1,
            contract.resolveReturnDeckIndex(sampleRecords.filterNot { it.id == "r1" }, returningRecordId = "r1", fallbackIndex = 1),
        )
        assertEquals(
            "展品被删除后（末张）fallback 越界应安全钳位至新末位索引",
            1,
            contract.resolveReturnDeckIndex(sampleRecords.filterNot { it.id == "r2" }, returningRecordId = "r2", fallbackIndex = 2),
        )
        assertEquals(
            "负数 fallback 应钳位至 0",
            0,
            contract.resolveReturnDeckIndex(sampleRecords, returningRecordId = null, fallbackIndex = -5),
        )
        assertEquals(
            "空画册返回时索引必须严格归零",
            0,
            contract.resolveReturnDeckIndex(emptyList(), returningRecordId = "r0", fallbackIndex = 3),
        )

        // 5. 全链路接入与零 fadeIn/fadeOut/Crossfade 巡检
        val mainSrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        val frameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue("MainActivity 必须接入 NavigationDebounceGuard", mainSrc.contains("NavigationDebounceGuard"))
        assertTrue("MainActivity 必须接入 SharedElementTransitionContract.resolveReturnDeckIndex", mainSrc.contains("SharedElementTransitionContract.resolveReturnDeckIndex"))
        assertTrue("MuseumArtworkFrame 必须使用 SharedElementTransitionContract.frameSharedKey", frameSrc.contains("SharedElementTransitionContract.frameSharedKey"))
        assertTrue("MuseumArtworkFrame 必须使用 SharedElementTransitionContract.boundsSpring", frameSrc.contains("SharedElementTransitionContract.boundsSpring"))
        assertTrue("MuseumGalleryScreen 必须显式透传 isSharedTransitionEntering = false", gallerySrc.contains("isSharedTransitionEntering = false"))
        assertTrue("MuseumExhibitDetailScreen 必须显式透传 isSharedTransitionEntering = true", detailSrc.contains("isSharedTransitionEntering = true"))
        for (src in listOf(mainSrc, frameSrc, gallerySrc, detailSrc)) {
            for (forbidden in listOf("fadeIn(", "fadeOut(", "Crossfade(")) {
                assertFalse("共享元素过渡链路严禁出现 $forbidden", src.contains(forbidden))
            }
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
    fun round24OrientationAndPermissionRecoveryWiringPreservesZeroFadeRedlines() {
        val sessionSrc = File("src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt").readText()
        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        val drawerSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()

        assertTrue(
            "CameraHardwareSession.kt 必须接入 CaptureOrientationContract",
            sessionSrc.contains("CaptureOrientationContract.quantizeOrientationWithHysteresis") &&
                sessionSrc.contains("CaptureOrientationContract.degreesToSurfaceRotation"),
        )
        assertTrue(
            "CameraHardwareSession.kt 必须接入 DualCameraResilienceContract 策略与临时缓冲清理",
            sessionSrc.contains("DualCameraResilienceContract.resolveDualCaptureStrategy") &&
                sessionSrc.contains("DualCameraResilienceContract.cleanupOrphanDualTempBuffers"),
        )
        assertTrue(
            "DualFormCameraHost.kt 必须接入 OrientationEventListener 并绑定 ON_RESUME/ON_PAUSE",
            hostSrc.contains("OrientationEventListener") &&
                hostSrc.contains("Lifecycle.Event.ON_RESUME") &&
                hostSrc.contains("Lifecycle.Event.ON_PAUSE"),
        )
        assertTrue(
            "DualFormCameraHost.kt 必须接入 DualCameraResilienceContract 权限 4 态机与设置页 URI",
            hostSrc.contains("DualCameraResilienceContract.resolvePermissionUiState") &&
                hostSrc.contains("DualCameraResilienceContract.buildAppSettingsUriSpec"),
        )
        assertTrue(
            "DarkroomContactSheetDrawer.kt 必须接入 DualCameraResilienceContract 权限 4 态机与设置页 URI",
            drawerSrc.contains("DualCameraResilienceContract.resolvePermissionUiState") &&
                drawerSrc.contains("DualCameraResilienceContract.buildAppSettingsUriSpec"),
        )
        for (src in listOf(sessionSrc, hostSrc, drawerSrc)) {
            for (forbidden in listOf("fadeIn(", "fadeOut(", "Crossfade(")) {
                assertFalse("严禁出现 $forbidden", src.contains(forbidden))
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
            "themes.xml 冷启动 windowBackground 必须为纯黑 #010102 防白闪",
            themesSrc.contains("android:windowBackground") && themesSrc.contains("#010102"),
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
    fun round26AllTargetUiScreensWireAccessibilitySemanticsAndTouchTargets() {
        val contractFile = File("src/main/java/com/lifecamera/app/ui/accessibility/AccessibilitySemanticsContract.kt")
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val proSrc = File("src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        val picoSrc = File("src/main/java/com/lifecamera/app/ui/camera/PicoCamPortableOverlay.kt").readText()
        val dualOverlaySrc = File("src/main/java/com/lifecamera/app/ui/camera/DualCameraViewfinderOverlay.kt").readText()
        val hostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        val darkroomSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()

        assertTrue("AccessibilitySemanticsContract.kt 必须存在", contractFile.exists())

        // 1. 画廊 3D 扑克卡组：语义合并 + 自定义上一张/下一张/查看展品详情动作 + 48dp 热区
        assertTrue("MuseumGalleryScreen 需接入 AccessibilitySemanticsContract", gallerySrc.contains("AccessibilitySemanticsContract"))
        assertTrue("MuseumGalleryScreen 需声明 customActions", gallerySrc.contains("customActions"))
        assertTrue("MuseumGalleryScreen 需绑定 ACTION_PREVIOUS_CARD", gallerySrc.contains("ACTION_PREVIOUS_CARD"))
        assertTrue("MuseumGalleryScreen 需绑定 ACTION_NEXT_CARD", gallerySrc.contains("ACTION_NEXT_CARD"))
        assertTrue("MuseumGalleryScreen 需绑定 ACTION_OPEN_EXHIBIT_DETAIL", gallerySrc.contains("ACTION_OPEN_EXHIBIT_DETAIL"))
        assertTrue("MuseumGalleryScreen 需使用 buildDeckCardDescription", gallerySrc.contains("buildDeckCardDescription"))
        assertTrue("MuseumGalleryScreen 需应用 minimumInteractiveComponentSize", gallerySrc.contains("minimumInteractiveComponentSize()"))

        // 2. 展品详情页：7 阶评级合并朗读 + 材质色票 48dp 热区 + 导出分享 48dp 热区
        assertTrue("MuseumExhibitDetailScreen 需接入 AccessibilitySemanticsContract", detailSrc.contains("AccessibilitySemanticsContract"))
        assertTrue("MuseumExhibitDetailScreen 需使用 buildRatingSummaryDescription", detailSrc.contains("buildRatingSummaryDescription"))
        assertTrue("MuseumExhibitDetailScreen 需使用 buildFrameSwatchDescription", detailSrc.contains("buildFrameSwatchDescription"))
        assertTrue("MuseumExhibitDetailScreen 需使用 semantics(mergeDescendants = true)", detailSrc.contains("semantics(mergeDescendants = true)"))
        assertTrue("MuseumExhibitDetailScreen 需应用 minimumInteractiveComponentSize", detailSrc.contains("minimumInteractiveComponentSize()"))

        // 3. Pro 专业相机控件：滚轮/滑块/拨杆/构图线微钮语义与 48dp 热区
        assertTrue("NotBoringCameraScreen 需接入 AccessibilitySemanticsContract", proSrc.contains("AccessibilitySemanticsContract"))
        assertTrue("NotBoringCameraScreen 需使用 buildCameraControlDescription", proSrc.contains("buildCameraControlDescription"))
        assertTrue("NotBoringCameraScreen 需应用 minimumInteractiveComponentSize", proSrc.contains("minimumInteractiveComponentSize()"))

        // 4. Pico Cam 便携机身：闪光灯/镜头切换隐形语义与 48dp 热区（零可见提示文字）
        assertTrue("PicoCamPortableOverlay 需接入 AccessibilitySemanticsContract", picoSrc.contains("AccessibilitySemanticsContract"))
        assertTrue("PicoCamPortableOverlay 需使用 buildCameraControlDescription", picoSrc.contains("buildCameraControlDescription"))
        assertTrue("PicoCamPortableOverlay 需应用 minimumInteractiveComponentSize", picoSrc.contains("minimumInteractiveComponentSize()"))

        // 5. 双摄取景浮层：双摄开关/PiP 副窗/分屏互换/形态胶囊语义与 48dp 热区
        assertTrue("DualCameraViewfinderOverlay 需接入 AccessibilitySemanticsContract", dualOverlaySrc.contains("AccessibilitySemanticsContract"))
        assertTrue("DualCameraViewfinderOverlay 需使用 buildCameraControlDescription", dualOverlaySrc.contains("buildCameraControlDescription"))
        assertTrue("DualCameraViewfinderOverlay 需应用 minimumInteractiveComponentSize", dualOverlaySrc.contains("minimumInteractiveComponentSize()"))

        // 6. 双形态相机宿主：快门/顶部按钮/下拉把柄语义
        assertTrue("DualFormCameraHost 需接入 AccessibilitySemanticsContract", hostSrc.contains("AccessibilitySemanticsContract"))
        assertTrue("DualFormCameraHost 需使用 buildCameraControlDescription", hostSrc.contains("buildCameraControlDescription"))

        // 7. 暗房底片抽屉：分桶胶囊/底片卡片/网格切换/权限 CTA 语义与 48dp 热区
        assertTrue("DarkroomContactSheetDrawer 需接入 AccessibilitySemanticsContract", darkroomSrc.contains("AccessibilitySemanticsContract"))
        assertTrue("DarkroomContactSheetDrawer 需使用 buildCameraControlDescription", darkroomSrc.contains("buildCameraControlDescription"))
        assertTrue("DarkroomContactSheetDrawer 需应用 minimumInteractiveComponentSize", darkroomSrc.contains("minimumInteractiveComponentSize()"))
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
    fun round27AllTargetUiScreensWireContrastContractAndTabularNumerals() {
        val contractFile = File("src/main/java/com/lifecamera/app/ui/theme/ContrastTypographyContract.kt")
        val themeSrc = File("src/main/java/com/lifecamera/app/ui/theme/Theme.kt").readText()
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val frameSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumArtworkFrame.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val proSrc = File("src/main/java/com/lifecamera/app/ui/camera/NotBoringCameraScreen.kt").readText()
        val darkroomSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()

        assertTrue("ContrastTypographyContract.kt 必须存在", contractFile.exists())
        assertTrue("Theme.kt 需升级 StarlightMuted 至 ContrastTypographyContract.GalleryTextMuted", themeSrc.contains("ContrastTypographyContract.GalleryTextMuted"))
        assertFalse("Theme.kt 不得保留低对比死灰 0xFF6B7280", themeSrc.contains("0xFF6B7280"))

        // 画廊与画框：接入色板契约、OLED 呼吸节律与 tnum，无低对比死灰回归
        assertTrue("MuseumGalleryScreen 需接入 ContrastTypographyContract", gallerySrc.contains("ContrastTypographyContract"))
        assertTrue("MuseumGalleryScreen 需接入 MuseumTypographyTokens", gallerySrc.contains("MuseumTypographyTokens"))
        assertTrue("MuseumGalleryScreen 需启用 tnum 等宽数字", gallerySrc.contains("fontFeatureSettings = \"tnum\""))
        assertFalse("MuseumGalleryScreen 不得保留低对比死灰 0xFF7B8396", gallerySrc.contains("0xFF7B8396"))

        assertTrue("MuseumArtworkFrame 需接入 ContrastTypographyContract", frameSrc.contains("ContrastTypographyContract"))
        assertTrue("MuseumArtworkFrame 需接入 MuseumTypographyTokens", frameSrc.contains("MuseumTypographyTokens"))
        assertTrue("MuseumArtworkFrame 需启用 tnum 等宽数字", frameSrc.contains("fontFeatureSettings = \"tnum\""))

        // 展品详情页：接入色板契约与排印令牌，无低对比占位死灰回归
        assertTrue("MuseumExhibitDetailScreen 需接入 ContrastTypographyContract", detailSrc.contains("ContrastTypographyContract"))
        assertTrue("MuseumExhibitDetailScreen 需接入 MuseumTypographyTokens", detailSrc.contains("MuseumTypographyTokens"))
        assertTrue("MuseumExhibitDetailScreen 需启用 tnum 等宽数字", detailSrc.contains("fontFeatureSettings = \"tnum\""))
        assertFalse("MuseumExhibitDetailScreen 不得保留低对比死灰 0xFF747782", detailSrc.contains("0xFF747782"))

        // Pro 专业相机与暗房抽屉：接入色板契约与 tnum，无低对比计数回归
        assertTrue("NotBoringCameraScreen 需接入 ContrastTypographyContract", proSrc.contains("ContrastTypographyContract"))
        assertTrue("NotBoringCameraScreen 需接入 MuseumTypographyTokens", proSrc.contains("MuseumTypographyTokens"))
        assertTrue("NotBoringCameraScreen 需启用 tnum 等宽数字", proSrc.contains("fontFeatureSettings = \"tnum\""))

        assertTrue("DarkroomContactSheetDrawer 需接入 ContrastTypographyContract", darkroomSrc.contains("ContrastTypographyContract"))
        assertTrue("DarkroomContactSheetDrawer 需接入 MuseumTypographyTokens", darkroomSrc.contains("MuseumTypographyTokens"))
        assertTrue("DarkroomContactSheetDrawer 需启用 tnum 等宽数字", darkroomSrc.contains("fontFeatureSettings = \"tnum\""))
        assertFalse("DarkroomContactSheetDrawer 不得保留低对比 0.65f 透明计数", darkroomSrc.contains("SheetMutedInk.copy(alpha = 0.65f)"))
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
    fun round28MainActivityAndCoreScreensWireEdgeToEdgeSafeAreaInsets() {
        val contractFile = File("src/main/java/com/lifecamera/app/ui/layout/EdgeToEdgeInsetsContract.kt")
        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        val themesXml = File("src/main/res/values/themes.xml").readText()
        val gallerySrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumGalleryScreen.kt").readText()
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        val cameraHostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        val darkroomSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()

        assertTrue("EdgeToEdgeInsetsContract.kt 必须存在", contractFile.exists())

        // MainActivity & themes.xml：强锁定暗色透明系统栏、禁用导航栏对比度遮罩与挖孔区铺满
        assertTrue("MainActivity 需配置 SystemBarStyle.dark", mainActivitySrc.contains("SystemBarStyle.dark"))
        assertTrue("MainActivity 需配置 isNavigationBarContrastEnforced", mainActivitySrc.contains("isNavigationBarContrastEnforced"))
        assertTrue("MainActivity 需配置 LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES", mainActivitySrc.contains("LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES"))
        assertTrue("MainActivity 需接入 EdgeToEdgeInsetsContract.resolveSystemBarAppearance", mainActivitySrc.contains("EdgeToEdgeInsetsContract.resolveSystemBarAppearance"))
        assertTrue("themes.xml 需禁用导航栏对比度遮罩", themesXml.contains("android:enforceNavigationBarContrast"))
        assertTrue("themes.xml 需配置挖孔区短边铺满", themesXml.contains("android:windowLayoutInDisplayCutoutMode"))

        // 核心页面全链路接入 EdgeToEdgeInsetsContract 与 WindowInsets.displayCutout
        assertTrue("MuseumGalleryScreen 需接入 EdgeToEdgeInsetsContract", gallerySrc.contains("EdgeToEdgeInsetsContract"))
        assertTrue("MuseumGalleryScreen 需读取 WindowInsets.displayCutout", gallerySrc.contains("WindowInsets.displayCutout"))

        assertTrue("MuseumExhibitDetailScreen 需接入 EdgeToEdgeInsetsContract", detailSrc.contains("EdgeToEdgeInsetsContract"))
        assertTrue("MuseumExhibitDetailScreen 需读取 WindowInsets.displayCutout", detailSrc.contains("WindowInsets.displayCutout"))
        assertTrue("MuseumExhibitDetailScreen 需读取 WindowInsets.ime 合并避让", detailSrc.contains("WindowInsets.ime"))
        assertFalse("MuseumExhibitDetailScreen 不得串联 navigationBarsPadding + imePadding 造成双倍留白", detailSrc.contains(".navigationBarsPadding()\n                .imePadding()"))

        assertTrue("DualFormCameraHost 需接入 EdgeToEdgeInsetsContract", cameraHostSrc.contains("EdgeToEdgeInsetsContract"))
        assertTrue("DualFormCameraHost 需读取 WindowInsets.displayCutout", cameraHostSrc.contains("WindowInsets.displayCutout"))

        assertTrue("DarkroomContactSheetDrawer 需接入 EdgeToEdgeInsetsContract", darkroomSrc.contains("EdgeToEdgeInsetsContract"))
        assertTrue("DarkroomContactSheetDrawer 需读取 WindowInsets.displayCutout", darkroomSrc.contains("WindowInsets.displayCutout"))
        assertTrue("DarkroomContactSheetDrawer 需通过 computeSafeBottomInsetDp 动态计算底部网格 contentPadding", darkroomSrc.contains("computeSafeBottomInsetDp"))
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
    fun round29StaticSourceAuditZeroGlobalScopeAndDeterministicResourceRelease() {
        val mainJavaDir = File("src/main/java")
        assertTrue("src/main/java 目录必须存在", mainJavaDir.exists())
        val allKotlinFiles = mainJavaDir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .toList()
        assertTrue("应扫描到主源码 Kotlin 文件", allKotlinFiles.isNotEmpty())

        for (file in allKotlinFiles) {
            val src = file.readText()
            assertFalse(
                "严禁使用非结构化 GlobalScope（发现于 ${file.name}）",
                src.contains("GlobalScope"),
            )
            assertFalse(
                "严禁在业务代码中直接构造孤立未绑定生命周期的 CoroutineScope(Dispatchers...)（发现于 ${file.name}）",
                src.contains("CoroutineScope(Dispatchers."),
            )
        }

        // 核查核心音频/相机/存储/仓库源码均已接入结构化并发与幂等确定性释放守卫
        val tactileSrc = File("src/main/java/com/lifecamera/app/audio/TactileEngine.kt").readText()
        val cameraSessionSrc = File("src/main/java/com/lifecamera/app/ui/camera/CameraHardwareSession.kt").readText()
        val cameraHostSrc = File("src/main/java/com/lifecamera/app/ui/camera/DualFormCameraHost.kt").readText()
        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()
        val localAlbumSrc = File("src/main/java/com/lifecamera/app/data/LocalAlbumRepository.kt").readText()
        val photoStorageSrc = File("src/main/java/com/lifecamera/app/data/PhotoStorage.kt").readText()
        val memoryRepoSrc = File("src/main/java/com/lifecamera/app/data/MemoryRepository.kt").readText()
        val darkroomSrc = File("src/main/java/com/lifecamera/app/ui/album/DarkroomContactSheetDrawer.kt").readText()

        assertTrue("TactileEngine 必须接入 IdempotentResourceGuard", tactileSrc.contains("IdempotentResourceGuard"))
        assertTrue("TactileEngine 必须接入 ResourceLifecycleController", tactileSrc.contains("ResourceLifecycleController"))
        assertTrue("TactileEngine 必须通过 releaseOnce 幂等保护 release()", tactileSrc.contains("releaseGuard.releaseOnce"))

        assertTrue("CameraHardwareSession 必须接入 runSuspendCatching 避免吞取消", cameraSessionSrc.contains("runSuspendCatching"))
        assertTrue("CameraHardwareSession 必须接入 StructuredConcurrencyContract.rethrowIfCancellation", cameraSessionSrc.contains("rethrowIfCancellation"))
        assertTrue("CameraHardwareSession.captureToFileSuspend 必须注册 invokeOnCancellation", cameraSessionSrc.contains("invokeOnCancellation"))

        assertTrue("DualFormCameraHost 必须为 DisposableEffect 接入 IdempotentResourceGuard", cameraHostSrc.contains("IdempotentResourceGuard"))
        assertTrue("DualFormCameraHost 必须在预演协程中使用 runSuspendCatching", cameraHostSrc.contains("runSuspendCatching"))

        assertTrue("MainActivity 必须在后台评分链路接入 runSuspendCatching", mainActivitySrc.contains("runSuspendCatching"))
        assertTrue("MainActivity 必须在生命周期退后台联动 tactile.onPause()", mainActivitySrc.contains("tactile.onPause()"))

        assertTrue("LocalAlbumRepository 必须使用 .use 关闭 MediaStore Cursor", localAlbumSrc.contains(")?.use { cursor ->"))
        assertTrue("LocalAlbumRepository 必须使用 runSuspendCatching 与 ensureActive()", localAlbumSrc.contains("runSuspendCatching") && localAlbumSrc.contains("ensureActive()"))

        assertTrue("PhotoStorage 必须在挂起导出与分享链路使用 runSuspendCatching", photoStorageSrc.contains("runSuspendCatching"))
        assertTrue("PhotoStorage 必须在异常路径放行 CancellationException", photoStorageSrc.contains("rethrowIfCancellation"))

        assertTrue("MemoryRepository 挂起持久化接口必须校验 coroutineContext.ensureActive()", memoryRepoSrc.contains("coroutineContext.ensureActive()"))
        assertTrue("DarkroomContactSheetDrawer 异步加载必须使用 finally 复位 isLoading", darkroomSrc.contains("finally {\n                isLoading = false"))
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

        // 3. 主题纯黑 #010102、LifeCameraApplication 注册、Edge-to-Edge 深色系统栏锁定与 MainActivity 状态机接线
        val themeSrc = File("src/main/java/com/lifecamera/app/ui/theme/Theme.kt").readText()
        val themesXml = File("src/main/res/values/themes.xml").readText()
        val manifestXml = File("src/main/AndroidManifest.xml").readText()
        val mainActivitySrc = File("src/main/java/com/lifecamera/app/MainActivity.kt").readText()

        assertTrue("Theme.kt 必须锁定纯黑 StarlightVoid = Color(0xFF010102)", themeSrc.contains("0xFF010102"))
        assertTrue("themes.xml 必须锁定冷启动纯黑窗口背景 #010102", themesXml.contains("#010102"))
        assertTrue("themes.xml 必须锁定深色状态栏（浅色图标）", themesXml.contains("windowLightStatusBar\">false"))
        assertTrue("themes.xml 必须锁定深色导航栏（浅色图标）", themesXml.contains("windowLightNavigationBar\">false"))
        assertTrue("themes.xml 必须禁用三键导航栏对比度遮罩", themesXml.contains("enforceNavigationBarContrast\">false"))
        assertTrue("AndroidManifest.xml 必须注册 LifeCameraApplication", manifestXml.contains("android:name=\".LifeCameraApplication\""))
        assertTrue("MainActivity 必须锁定 SystemBarStyle.dark Edge-to-Edge", mainActivitySrc.contains("SystemBarStyle.dark("))
        assertTrue("MainActivity 必须禁用导航栏对比度遮罩", mainActivitySrc.contains("isNavigationBarContrastEnforced"))
        assertTrue("MainActivity 必须开启 SHORT_EDGES 挖孔屏延展", mainActivitySrc.contains("LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES"))
        assertTrue("MainActivity 必须接入 LifeCameraUiStateContract", mainActivitySrc.contains("LifeCameraUiStateContract"))
        assertTrue("MainActivity 必须接入 rememberSaveable 快照持久化", mainActivitySrc.contains("rememberSaveable"))
    }

    @Test
    fun round31PhotoExifContractFormattingSanitizationAndDetailPlaqueWiringPass() {
        val contract = com.lifecamera.app.data.PhotoExifContract

        // 1. 焦段格式化：35mm 等效焦段优先、物理焦段整数/1 位小数、非法/越界/NaN 严格返回 null
        assertEquals("28mm", contract.formatFocalLength(rawFocalLength35mm = 28, rawFocalLengthMm = 6.86))
        assertEquals("35mm", contract.formatFocalLength(rawFocalLength35mm = 35, rawFocalLengthMm = null))
        assertEquals("50mm", contract.formatFocalLength(rawFocalLength35mm = null, rawFocalLengthMm = 50.0))
        assertEquals("4.2mm", contract.formatFocalLength(rawFocalLength35mm = null, rawFocalLengthMm = 4.23))
        assertEquals("135mm", contract.formatFocalLength(rawFocalLength35mm = null, rawFocalLengthMm = 135.4))
        assertEquals("24mm", contract.formatFocalLength(rawFocalLength35mm = 0, rawFocalLengthMm = 24.0))
        assertEquals("28mm", contract.formatFocalLength(rawFocalLength35mm = 2500, rawFocalLengthMm = 28.0))
        assertEquals(null, contract.formatFocalLength(rawFocalLength35mm = 0, rawFocalLengthMm = 0.0))
        assertEquals(null, contract.formatFocalLength(rawFocalLength35mm = -28, rawFocalLengthMm = -4.2))
        assertEquals(null, contract.formatFocalLength(rawFocalLength35mm = null, rawFocalLengthMm = Double.NaN))
        assertEquals(null, contract.formatFocalLength(rawFocalLength35mm = null, rawFocalLengthMm = Double.POSITIVE_INFINITY))
        assertEquals(null, contract.formatFocalLength(rawFocalLength35mm = 2001, rawFocalLengthMm = 2000.5))

        // 2. 光圈格式化：< 10 保留 1 位小数，>= 10 整数去多余 .0，非法/零/负/NaN 返回 null
        assertEquals("f/1.8", contract.formatAperture(1.8))
        assertEquals("f/2.0", contract.formatAperture(2.0))
        assertEquals("f/2.8", contract.formatAperture(2.8))
        assertEquals("f/10", contract.formatAperture(10.0))
        assertEquals("f/11", contract.formatAperture(11.0))
        assertEquals("f/16", contract.formatAperture(16.0))
        assertEquals("f/10.5", contract.formatAperture(10.5))
        assertEquals(null, contract.formatAperture(0.0))
        assertEquals(null, contract.formatAperture(-1.8))
        assertEquals(null, contract.formatAperture(Double.NaN))
        assertEquals(null, contract.formatAperture(Double.POSITIVE_INFINITY))
        assertEquals(null, contract.formatAperture(null))

        // 3. 快门速度精确换算标准摄影分数与秒数，非法/零/负/NaN 返回 null
        assertEquals("1/1000s", contract.formatShutterSpeed(0.001))
        assertEquals("1/250s", contract.formatShutterSpeed(0.004))
        assertEquals("1/125s", contract.formatShutterSpeed(0.008))
        assertEquals("1/60s", contract.formatShutterSpeed(1.0 / 60.0))
        assertEquals("1/2s", contract.formatShutterSpeed(0.5))
        assertEquals("0.8s", contract.formatShutterSpeed(0.8))
        assertEquals("1s", contract.formatShutterSpeed(1.0))
        assertEquals("1.5s", contract.formatShutterSpeed(1.5))
        assertEquals("2s", contract.formatShutterSpeed(2.0))
        assertEquals("30s", contract.formatShutterSpeed(30.0))
        assertEquals(null, contract.formatShutterSpeed(0.0))
        assertEquals(null, contract.formatShutterSpeed(-0.004))
        assertEquals(null, contract.formatShutterSpeed(Double.NaN))
        assertEquals(null, contract.formatShutterSpeed(Double.NEGATIVE_INFINITY))
        assertEquals(null, contract.formatShutterSpeed(null))

        // 4. ISO 与分辨率格式化及越界/非法过滤
        assertEquals("ISO 100", contract.formatIso(100))
        assertEquals("ISO 3200", contract.formatIso(3200))
        assertEquals("ISO 1024000", contract.formatIso(1_024_000))
        assertEquals(null, contract.formatIso(0))
        assertEquals(null, contract.formatIso(-100))
        assertEquals(null, contract.formatIso(1_024_001))
        assertEquals(null, contract.formatIso(null))

        assertEquals("3024 × 4032", contract.formatResolution(3024, 4032))
        assertEquals(null, contract.formatResolution(0, 4032))
        assertEquals(null, contract.formatResolution(3024, -1))
        assertEquals(null, contract.formatResolution(0, 0))

        // 5. 机型与拍摄时间清洗过滤垃圾占位符
        assertEquals("Leica Q3", contract.sanitizeCameraModel("  Leica   Q3  "))
        assertEquals(null, contract.sanitizeCameraModel("null"))
        assertEquals(null, contract.sanitizeCameraModel("Unknown"))
        assertEquals(null, contract.sanitizeCameraModel("   "))
        assertEquals("2026.12.29 18:30", contract.sanitizeCaptureDateTime("2026:12:29 18:30:45"))
        assertEquals(null, contract.sanitizeCaptureDateTime("0000:00:00 00:00:00"))

        // 6. buildSummaryLine 与 buildSecondaryMetaLine 拼接与优雅降级
        val fullSnapshot = com.lifecamera.app.data.PhotoExifSnapshot(
            focalLengthMm = "28mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
            cameraModel = "Pixel 9 Pro",
            resolution = "3024 × 4032",
            captureDateTime = "2026.12.29 18:30",
        )
        assertEquals("28mm · f/1.8 · 1/250s · ISO 100", contract.buildSummaryLine(fullSnapshot))
        assertEquals("Pixel 9 Pro · 3024 × 4032", contract.buildSecondaryMetaLine(fullSnapshot))
        assertTrue(fullSnapshot.hasDisplayableData)

        val partialSnapshot = com.lifecamera.app.data.PhotoExifSnapshot(
            focalLengthMm = "35mm",
            aperture = null,
            shutterSpeed = "1/60s",
            iso = null,
            cameraModel = null,
            resolution = "2048 × 2048",
            captureDateTime = null,
        )
        assertEquals("35mm · 1/60s", contract.buildSummaryLine(partialSnapshot))
        assertEquals("2048 × 2048", contract.buildSecondaryMetaLine(partialSnapshot))

        val resolutionOnlySnapshot = com.lifecamera.app.data.PhotoExifSnapshot(
            resolution = "3024 × 4032",
            cameraModel = "Ricoh GR III",
        )
        assertEquals("3024 × 4032", contract.buildSummaryLine(resolutionOnlySnapshot))
        assertEquals("Ricoh GR III", contract.buildSecondaryMetaLine(resolutionOnlySnapshot))

        val emptySnapshot = com.lifecamera.app.data.PhotoExifSnapshot()
        assertEquals(null, contract.buildSummaryLine(emptySnapshot))
        assertEquals(null, contract.buildSecondaryMetaLine(emptySnapshot))
        assertFalse(emptySnapshot.hasDisplayableData)

        // 7. TalkBack 自然中文无障碍合并朗读文案
        val opticalOnlySnapshot = com.lifecamera.app.data.PhotoExifSnapshot(
            focalLengthMm = "28mm",
            aperture = "f/1.8",
            shutterSpeed = "1/250s",
            iso = "ISO 100",
        )
        assertEquals(
            "拍摄参数：28毫米，光圈 f 1.8，快门 1/250 秒，感光度 100",
            contract.buildAccessibilityDescription(opticalOnlySnapshot),
        )
        assertEquals("", contract.buildAccessibilityDescription(emptySnapshot))

        // 8. 静态接线审计：MuseumExhibitDetailScreen.kt 与 PhotoStorage.kt 正确接入光学 EXIF 铭牌与异步读取
        val detailSrc = File("src/main/java/com/lifecamera/app/ui/museum/MuseumExhibitDetailScreen.kt").readText()
        assertTrue("MuseumExhibitDetailScreen 必须接入 PhotoExifContract", detailSrc.contains("PhotoExifContract"))
        assertTrue("MuseumExhibitDetailScreen 必须通过 PhotoStorage.readPhotoExifSnapshot 异步加载 EXIF", detailSrc.contains("PhotoStorage.readPhotoExifSnapshot("))
        assertTrue("MuseumExhibitDetailScreen 必须包含 ExhibitOpticalExifPlaque 光学参数铭牌组件", detailSrc.contains("fun ExhibitOpticalExifPlaque("))
        assertTrue("MuseumExhibitDetailScreen 必须启用等宽数字排印 tnum", detailSrc.contains("fontFeatureSettings = \"tnum\""))
        assertTrue("MuseumExhibitDetailScreen 光学铭牌必须接入自然中文无障碍合并朗读", detailSrc.contains("PhotoExifContract.buildAccessibilityDescription("))
        assertTrue("MuseumExhibitDetailScreen 光学铭牌必须使用 ContrastTypographyContract 合规色板", detailSrc.contains("ContrastTypographyContract.BrassPlaqueText"))
        assertFalse("MuseumExhibitDetailScreen 严禁 fadeIn/fadeOut/Crossfade", detailSrc.contains("fadeIn(") || detailSrc.contains("fadeOut(") || detailSrc.contains("Crossfade("))

        val storageSrc = File("src/main/java/com/lifecamera/app/data/PhotoStorage.kt").readText()
        assertTrue("PhotoStorage 必须提供 suspend readPhotoExifSnapshot 异步读取入口", storageSrc.contains("suspend fun readPhotoExifSnapshot("))
        assertTrue("PhotoStorage 读取 EXIF 必须严格运行在 Dispatchers.IO 并使用 runSuspendCatching", storageSrc.contains("withContext(Dispatchers.IO)") && storageSrc.contains("runSuspendCatching"))
        assertTrue("PhotoStorage 读取 EXIF 必须交由 PhotoExifContract 清洗格式化", storageSrc.contains("PhotoExifContract.formatFocalLength(") && storageSrc.contains("PhotoExifContract.formatShutterSpeed("))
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
