package com.lifecamera.app

import android.content.SharedPreferences
import androidx.compose.ui.unit.dp
import com.lifecamera.app.audio.TactileEngine
import com.lifecamera.app.data.AppSettings
import com.lifecamera.app.data.BadgeRarity
import com.lifecamera.app.data.CaptureSceneMeta
import com.lifecamera.app.data.ImageFeatureExtractor
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MemoryRepository
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.data.MomentManifestLoader
import com.lifecamera.app.data.PersistedStore
import com.lifecamera.app.data.SceneBadgeDecisionEngine
import com.lifecamera.app.data.SceneDecisionResult
import com.lifecamera.app.data.SceneVisualFeatures
import com.lifecamera.app.data.UnlockedBadge
import com.lifecamera.app.ui.museum.VerticalCuratorialLayout
import com.lifecamera.app.shaders.BadgeCeremonyAuraShader
import com.lifecamera.app.shaders.BrushedMetalShader
import com.lifecamera.app.shaders.CeramicShutterDomeShader
import com.lifecamera.app.shaders.CncChassisShader
import com.lifecamera.app.shaders.CncWellChamferShader
import com.lifecamera.app.shaders.DarkroomDevelopShader
import com.lifecamera.app.shaders.FlameAcrylicFlashCavityShader
import com.lifecamera.app.shaders.FocusGearRingShader
import com.lifecamera.app.shaders.KnurledCylinderWheelShader
import com.lifecamera.app.shaders.MachinedGraphiteCapShader
import com.lifecamera.app.shaders.MedallionShader
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.MuseumSpotlightShader
import com.lifecamera.app.shaders.OpticalLensTransitionShader
import com.lifecamera.app.shaders.PaperFiberShader
import com.lifecamera.app.shaders.WalnutDeskShader
import com.lifecamera.app.ui.camera.motion.CameraMotionTokens
import com.lifecamera.app.ui.components.RiveMechanicalState
import com.lifecamera.app.ui.components.computeTriggersToFire
import com.lifecamera.app.ui.motion.LifeCameraMotion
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
        assertTrue(store.unlockedBadges.isEmpty())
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
                    note = "第一次吃雪糕",
                    location = "北京",
                    timestampMillis = 1_735_300_000_000L,
                    badgeId = "exp_002_first_icecream",
                )
            ),
            unlockedBadges = listOf(
                UnlockedBadge(
                    badgeId = "exp_002_first_icecream",
                    unlockedAtMillis = 1_735_300_000_000L,
                    memoryId = "m1",
                )
            ),
            settings = AppSettings(soundEnabled = false, hapticsEnabled = true, gyroEnabled = false),
        )

        val encoded = json.encodeToString(original)
        val decoded = json.decodeFromString<PersistedStore>(encoded)
        assertEquals(original, decoded)
    }

    @Test
    fun momentsManifestAssetParsesCleanly() {
        val manifestFile = File("src/main/assets/badges/manifest.json")
        assertTrue("badges/manifest.json should exist", manifestFile.exists())
        val moments = MomentManifestLoader.parse(manifestFile.readText())
        assertTrue("Manifest should contain moments", moments.isNotEmpty())
        assertTrue(moments.all { it.id.isNotBlank() && it.title.isNotBlank() })
        assertTrue(moments.all { it.normalizedAlbedoAsset().startsWith("badges/") })
    }

    @Test
    fun agslShaderSourcesFollowAndroidRuntimeShaderContract() {
        val shaders = listOf(
            WalnutDeskShader.SOURCE,
            BrushedMetalShader.SOURCE,
            MedallionShader.SOURCE,
            DarkroomDevelopShader.SOURCE,
            PaperFiberShader.SOURCE,
            BadgeCeremonyAuraShader.SOURCE,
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
    fun medallionShaderDeclaresPbrAlbedoAndNormalInputShaders() {
        assertTrue(
            "MedallionShader 必须声明 uniform shader uAlbedo;",
            MedallionShader.SOURCE.contains("uniform shader uAlbedo;"),
        )
        assertTrue(
            "MedallionShader 必须声明 uniform shader uNormal;",
            MedallionShader.SOURCE.contains("uniform shader uNormal;"),
        )
        assertTrue(
            "MedallionShader 必须解压切线空间法线",
            MedallionShader.SOURCE.contains("* 2.0 - 1.0"),
        )
    }

    @Test
    fun momentNormalAssetResolvesAndAllSixteenBadgePairsExist() {
        val explicit = MomentDefinition(
            id = "m_explicit",
            title = "初试蹒跚",
            albedoAsset = "assets/badges/first_steps_albedo.png",
            normalAsset = "assets/badges/first_steps_normal.png",
        )
        assertEquals("badges/first_steps_normal.png", explicit.normalizedNormalAsset())

        val derived = MomentDefinition(
            id = "m_derived",
            title = "夏雪初尝",
            albedoAsset = "assets/badges/sweet_icecream_albedo.png",
        )
        assertEquals("badges/sweet_icecream_normal.png", derived.normalizedNormalAsset())

        val badgesDir = File("src/main/assets/badges")
        assertTrue("badges 资产目录应存在", badgesDir.exists())
        val albedoFiles = badgesDir.listFiles { f -> f.name.endsWith("_albedo.png") }?.toList().orEmpty()
        assertEquals("应包含 16 套徽章 Albedo 贴图", 16, albedoFiles.size)
        for (albedo in albedoFiles) {
            val normalName = albedo.name.removeSuffix("_albedo.png") + "_normal.png"
            assertTrue("缺少对应的法线贴图: $normalName", File(badgesDir, normalName).exists())
        }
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
    fun phase2ShaderUniformContractsAreDeclared() {
        assertTrue(MedallionShader.SOURCE.contains("uniform float uRotYRad;"))
        assertTrue(MedallionShader.SOURCE.contains("uniform float uRotXRad;"))
        assertTrue(MedallionShader.SOURCE.contains("uniform float uSweepBoost;"))
        assertTrue(MedallionShader.SOURCE.contains("pow(ndoth, 24.0)"))
        assertTrue(MedallionShader.SOURCE.contains("pow(ndoth, 120.0)"))
        assertTrue(MedallionShader.SOURCE.contains("albedoSample.a"))
        assertTrue(MedallionShader.SOURCE.contains("reliefAo"))
        assertTrue(MedallionShader.SOURCE.contains("rarityNorm"))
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

            // 1. 迷你精巧版朱红 Pico 机身高度严格位于 39%–42% H 区间（默认 40.5% H）
            val picoHeightRatio = m.picoBodyHeightDp.value / screenH.value
            assertTrue("迷你 Pico 机身高度占比应在 0.39..0.42，实际=$picoHeightRatio", picoHeightRatio in 0.39f..0.42f)

            // 2. Pico 三联按钮中心 Y 严格同轴共线（0dp 偏差），快门 48..52dp，左右功能键 34..36dp
            val sideButtonRowCenterY = m.picoControlRowTopYDp + m.picoShutterDiameterDp * 0.5f
            assertEquals(m.picoShutterCenterYDp.value, sideButtonRowCenterY.value, 0.001f)
            assertTrue("迷你 Pico 快门直径应在 48..52dp，实际=${m.picoShutterDiameterDp}", m.picoShutterDiameterDp.value in 48f..52f)
            assertTrue("迷你 Pico 左右键直径应在 34..36dp，实际=${m.picoSideButtonDiameterDp}", m.picoSideButtonDiameterDp.value in 34f..36f)

            // 3. Pico 顶部紧贴精巧微标栏（statusBar + 26dp），外框精致保持 ~85% W，内活体玻璃 >= 78% W
            assertEquals((statusBarTop + 26.dp).value, m.picoTopPaddingDp.value, 0.001f)
            val outerWidthRatio = m.picoOuterBezelWidthDp.value / screenW.value
            val innerWidthRatio = m.picoInnerGlassWidthDp.value / screenW.value
            assertTrue("迷你 Pico 外框宽度占比应在 0.84..0.86 W，实际=$outerWidthRatio", outerWidthRatio in 0.84f..0.86f)
            assertTrue("迷你 Pico 内玻璃宽度占比应 >= 0.78 W，实际=$innerWidthRatio", innerWidthRatio >= 0.78f)
            assertTrue("迷你 Pico 内玻璃高度应 >= 80dp，实际=${m.picoInnerGlassHeightDp}", m.picoInnerGlassHeightDp >= 80.dp)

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
            badgeId = "exp_001_first_steps",
            stampText = "2026.12.28 · 35MM",
        )
        val second = MemoryRecord(
            id = "exhibit_2",
            photoPath = "/tmp/e2.jpg",
            note = "",
            location = "",
            timestampMillis = 1_798_445_800_000L,
            badgeId = "exp_002_first_icecream",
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
        assertEquals(2, reloaded.unlockedBadges.size)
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
    fun badgeRaritySevenTiersIncreaseStrictlyAndSupportLegacyKeys() {
        val tiers = BadgeRarity.entries
        assertEquals(7, tiers.size)
        assertEquals(
            listOf(
                BadgeRarity.COMMON,
                BadgeRarity.UNCOMMON,
                BadgeRarity.RARE,
                BadgeRarity.ARTIFACT,
                BadgeRarity.EPIC,
                BadgeRarity.LEGENDARY,
                BadgeRarity.MYTHIC,
            ),
            tiers,
        )

        // 触发门槛与全息棱镜权重严格递增
        for (i in 0 until tiers.lastIndex) {
            assertTrue(
                "${tiers[i]} 的门槛应严格低于 ${tiers[i + 1]}",
                tiers[i].minTriggerScore < tiers[i + 1].minTriggerScore,
            )
            assertTrue(
                "${tiers[i]} 的 prismFactor 应严格低于 ${tiers[i + 1]}",
                tiers[i].prismFactor < tiers[i + 1].prismFactor,
            )
        }
        assertEquals(0.62f, BadgeRarity.COMMON.minTriggerScore, 0.0001f)
        assertEquals(0.88f, BadgeRarity.MYTHIC.minTriggerScore, 0.0001f)
        assertEquals(0.00f, BadgeRarity.COMMON.prismFactor, 0.0001f)
        assertEquals(1.00f, BadgeRarity.MYTHIC.prismFactor, 0.0001f)

        // 旧存档键向后兼容
        assertEquals(BadgeRarity.COMMON, BadgeRarity.fromKey("vellum"))
        assertEquals(BadgeRarity.RARE, BadgeRarity.fromKey("gilded"))
        assertEquals(BadgeRarity.LEGENDARY, BadgeRarity.fromKey("prismatic"))
        assertEquals(BadgeRarity.LEGENDARY, BadgeRarity.fromKey("celestial"))
        assertEquals(BadgeRarity.MYTHIC, BadgeRarity.fromKey("MYTHIC"))
        assertEquals(BadgeRarity.COMMON, BadgeRarity.fromKey(null))
    }

    @Test
    fun sceneBadgesManifestHas21PureScenesAcrossAll7RaritiesWithZeroFirstTimeCopy() {
        val manifestFile = File("src/main/assets/badges/manifest.json")
        val configManifestFile = File("src/main/assets/config/moments_manifest.json")
        assertTrue("app/src/main/assets/badges/manifest.json 应存在", manifestFile.exists())
        assertTrue("app/src/main/assets/config/moments_manifest.json 应存在", configManifestFile.exists())
        val raw = manifestFile.readText()
        assertEquals("badges/manifest.json 与 config/moments_manifest.json 应保持同步", raw, configManifestFile.readText())
        val forbiddenTerms = listOf(
            "第一次", "初次", "首次", "/100",
            "雪山晴岚", "待发掘", "跋文", "题记", "入馆", "装裱入馆",
            "展签", "展墙虚位以待", "静候典藏", "静候首幅典藏",
            "岁月", "拾光", "挚友围坐", "极光穹顶", "日全食之环",
            "已藏", "合匣", "徽章匣", "场景印记入馆", "策展说明",
            "轻触题写展品手记", "无题",
        )
        for (term in forbiddenTerms) {
            assertFalse("manifest.json 严禁包含「$term」", raw.contains(term))
        }

        val scenes = MomentManifestLoader.parse(raw)
        assertEquals("应严格包含 21 枚纯场景徽章", 21, scenes.size)

        val rarityCounts = scenes.groupingBy { it.resolvedRarity() }.eachCount()
        assertEquals(7, rarityCounts.size)
        assertEquals(4, rarityCounts[BadgeRarity.COMMON])
        assertEquals(4, rarityCounts[BadgeRarity.UNCOMMON])
        assertEquals(4, rarityCounts[BadgeRarity.RARE])
        assertEquals(3, rarityCounts[BadgeRarity.ARTIFACT])
        assertEquals(3, rarityCounts[BadgeRarity.EPIC])
        assertEquals(2, rarityCounts[BadgeRarity.LEGENDARY])
        assertEquals(1, rarityCounts[BadgeRarity.MYTHIC])

        // 验证所有 21 枚场景均映射至真实存在的 Albedo 与 Normal PBR 贴图
        for (scene in scenes) {
            val albedoFile = File("src/main/assets", scene.normalizedAlbedoAsset())
            val normalFile = File("src/main/assets", scene.normalizedNormalAsset())
            assertTrue("缺少 Albedo 贴图: ${scene.id} -> ${albedoFile.path}", albedoFile.exists())
            assertTrue("缺少 Normal 贴图: ${scene.id} -> ${normalFile.path}", normalFile.exists())
        }
    }

    @Test
    fun sceneBadgeDecisionEngineRejectsFlatGrayAndMatchesTypicalScenesAccurately() {
        val scenes = MomentManifestLoader.parse(File("src/main/assets/badges/manifest.json").readText())
        val noonMeta = CaptureSceneMeta(hourOfDay = 13, zoomRatio = 1f, filmStyleCode = "CLASSIC")

        // 1. 纯灰纯色墙面 / 无结构画面严格返回 NoMatch（宁缺毋滥）
        val flatGrayPixels = IntArray(64 * 64) { 0xFF8A8A8A.toInt() }
        val flatFeatures = ImageFeatureExtractor.extractFromArgb(flatGrayPixels, 64, 64)
        assertEquals(
            SceneDecisionResult.NoMatch,
            SceneBadgeDecisionEngine.evaluate(flatFeatures, noonMeta, scenes, emptySet()),
        )

        val neutralNoiseFeatures = SceneVisualFeatures(
            globalLumaMean = 0.50f,
            upperLumaMean = 0.50f,
            lowerLumaMean = 0.50f,
            contrastStdDev = 0.14f,
            edgeGradientDensity = 0.16f,
        )
        assertEquals(
            SceneDecisionResult.NoMatch,
            SceneBadgeDecisionEngine.evaluate(neutralNoiseFeatures, noonMeta, scenes, emptySet()),
        )

        // 2. 典型「坐飞机」高空蓝天 + 云毯特征 → FirstUnlock，已拥有后 → AlreadyOwned
        val flightFeatures = SceneVisualFeatures(
            upperBlueSkyRatio = 0.86f,
            snowCloudWhiteRatio = 0.68f,
            upperLumaMean = 0.76f,
            lowerLumaMean = 0.72f,
            globalLumaMean = 0.74f,
            contrastStdDev = 0.45f,
            edgeGradientDensity = 0.24f,
        )
        val flightFirst = SceneBadgeDecisionEngine.evaluate(flightFeatures, noonMeta, scenes, emptySet())
        assertTrue("应首次解锁坐飞机场景: $flightFirst", flightFirst is SceneDecisionResult.FirstUnlock)
        val firstFlightUnlock = flightFirst as SceneDecisionResult.FirstUnlock
        assertEquals("scene_flight_window", firstFlightUnlock.scene.id)
        assertEquals(BadgeRarity.RARE, firstFlightUnlock.rarity)

        val flightOwned = SceneBadgeDecisionEngine.evaluate(
            flightFeatures,
            noonMeta,
            scenes,
            unlockedIds = setOf("scene_flight_window"),
        )
        assertTrue("已拥有后应返回 AlreadyOwned: $flightOwned", flightOwned is SceneDecisionResult.AlreadyOwned)
        assertEquals("scene_flight_window", (flightOwned as SceneDecisionResult.AlreadyOwned).scene.id)

        // 3. 典型「雪山晴岚」高海拔雪峰 + 锐利山脊边缘 → ARTIFACT
        val snowMountainFeatures = SceneVisualFeatures(
            upperBlueSkyRatio = 0.66f,
            snowCloudWhiteRatio = 0.68f,
            upperLumaMean = 0.72f,
            lowerLumaMean = 0.68f,
            globalLumaMean = 0.70f,
            contrastStdDev = 0.76f,
            edgeGradientDensity = 0.82f,
        )
        val snowResult = SceneBadgeDecisionEngine.evaluate(snowMountainFeatures, noonMeta, scenes, emptySet())
        assertTrue("应命中雪山晴岚: $snowResult", snowResult is SceneDecisionResult.FirstUnlock)
        assertEquals("scene_snow_mountain", (snowResult as SceneDecisionResult.FirstUnlock).scene.id)
        assertEquals(BadgeRarity.ARTIFACT, snowResult.rarity)

        // 4. 典型「日全食之环」深暗天幕 + 中心暗盘外围日冕亮环 → MYTHIC
        val eclipseFeatures = SceneVisualFeatures(
            darkNightRatio = 0.86f,
            localHighlightRatio = 0.65f,
            solarEclipseRingScore = 0.96f,
            upperLumaMean = 0.14f,
            lowerLumaMean = 0.14f,
            globalLumaMean = 0.16f,
            contrastStdDev = 0.88f,
            edgeGradientDensity = 0.42f,
        )
        val eclipseMeta = CaptureSceneMeta(hourOfDay = 15, zoomRatio = 5f, filmStyleCode = "CLASSIC")
        val eclipseResult = SceneBadgeDecisionEngine.evaluate(eclipseFeatures, eclipseMeta, scenes, emptySet())
        assertTrue("应命中日全食之环神话场景: $eclipseResult", eclipseResult is SceneDecisionResult.FirstUnlock)
        assertEquals("scene_total_solar_eclipse", (eclipseResult as SceneDecisionResult.FirstUnlock).scene.id)
        assertEquals(BadgeRarity.MYTHIC, eclipseResult.rarity)
    }

    @Test
    fun badgeCeremonyAuraShaderAndMedallionShaderFollowAgslContracts() {
        val ceremonySrc = BadgeCeremonyAuraShader.SOURCE
        assertTrue(ceremonySrc.contains("uniform float2 uResolution;"))
        assertTrue(ceremonySrc.contains("uniform float uStageReveal;"))
        assertTrue(ceremonySrc.contains("uniform float uShockwave;"))
        assertTrue(ceremonySrc.contains("uniform float uAuraIntensity;"))
        assertTrue(ceremonySrc.contains("uniform float3 uPrimaryColor;"))
        assertTrue(ceremonySrc.contains("uniform float3 uSecondaryColor;"))
        assertTrue(ceremonySrc.contains("uniform float uPrismFactor;"))
        assertTrue(ceremonySrc.contains("half4 main(float2"))
        assertTrue(ceremonySrc.contains("premulRgb"))
        assertFalse("BadgeCeremonyAuraShader 严禁 dFdx", ceremonySrc.contains("dFdx"))
        assertFalse("BadgeCeremonyAuraShader 严禁 dFdy", ceremonySrc.contains("dFdy"))

        val medallionSrc = MedallionShader.SOURCE
        assertTrue(medallionSrc.contains("uniform float3 uMetalTint;"))
        assertTrue(medallionSrc.contains("uniform float3 uHighlightTint;"))
        assertTrue(medallionSrc.contains("uniform float uPrismFactor;"))
        assertFalse("MedallionShader 严禁 dFdx", medallionSrc.contains("dFdx"))
        assertFalse("MedallionShader 严禁 dFdy", medallionSrc.contains("dFdy"))
    }

    @Test
    fun memoryRepositorySupportsPurePhotographyExhibitWithNullBadgeId() {
        val repo = MemoryRepository(InMemorySharedPreferences())
        val purePhoto = MemoryRecord(
            id = "pure_1",
            photoPath = "/tmp/pure.jpg",
            note = "",
            location = "",
            timestampMillis = 1_798_444_800_000L,
            badgeId = null,
            stampText = "2026.12.28 · 35MM",
        )
        val afterPure = repo.addMemory(purePhoto)
        assertEquals(1, afterPure.memories.size)
        assertEquals(null, afterPure.memories.first().badgeId)
        assertTrue("无徽章纯摄影展品不应伪造解锁记录", afterPure.unlockedBadges.isEmpty())

        val badgedPhoto = MemoryRecord(
            id = "badged_1",
            photoPath = "/tmp/flight.jpg",
            note = "",
            location = "",
            timestampMillis = 1_798_445_800_000L,
            badgeId = "scene_flight_window",
            stampText = "2026.12.28 · 35MM",
        )
        val afterBadged = repo.addMemory(badgedPhoto)
        assertEquals(2, afterBadged.memories.size)
        assertEquals(1, afterBadged.unlockedBadges.size)
        assertEquals("scene_flight_window", afterBadged.unlockedBadges.first().badgeId)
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
            val shutterBottomY = m.picoShutterCenterYDp + m.picoShutterDiameterDp * 0.5f
            val labelTopY = m.picoBodyHeightDp - m.picoBottomHandleHeightDp - m.picoLabelRowHeightDp
            assertTrue(
                "宽短屏/折叠屏 (${cfg[0]}×${cfg[1]}) Pico 三联快门底沿($shutterBottomY)不得溢出标签顶沿($labelTopY)",
                shutterBottomY <= labelTopY + 0.5.dp,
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
    fun sceneBadgeDecisionEngineMatchesAllSevenRaritiesAndPrioritizesHighRarityThenUncollected() {
        val scenes = MomentManifestLoader.parse(File("src/main/assets/badges/manifest.json").readText())

        // 1. COMMON：午后咖啡馆（室内暖琥珀色调）
        val coffeeRes = SceneBadgeDecisionEngine.evaluate(
            SceneVisualFeatures(
                warmAmberRatio = 0.62f,
                upperLumaMean = 0.44f,
                lowerLumaMean = 0.42f,
                globalLumaMean = 0.43f,
                contrastStdDev = 0.34f,
                edgeGradientDensity = 0.28f,
            ),
            CaptureSceneMeta(hourOfDay = 15),
            scenes,
            emptySet(),
        )
        assertTrue("应命中午后咖啡馆: $coffeeRes", coffeeRes is SceneDecisionResult.FirstUnlock)
        assertEquals(BadgeRarity.COMMON, (coffeeRes as SceneDecisionResult.FirstUnlock).rarity)

        // 2. UNCOMMON：雨夜街灯（暗夜 + 暖点光源 + 湿润柔焦灯晕，修复乘积过压后可稳定命中）
        val rainyNightRes = SceneBadgeDecisionEngine.evaluate(
            SceneVisualFeatures(
                darkNightRatio = 0.66f,
                localHighlightRatio = 0.14f,
                warmAmberRatio = 0.32f,
                upperLumaMean = 0.18f,
                lowerLumaMean = 0.24f,
                globalLumaMean = 0.21f,
                contrastStdDev = 0.58f,
                edgeGradientDensity = 0.24f,
            ),
            CaptureSceneMeta(hourOfDay = 22),
            scenes,
            emptySet(),
        )
        assertTrue("应命中雨夜街灯: $rainyNightRes", rainyNightRes is SceneDecisionResult.FirstUnlock)
        assertEquals("scene_rainy_night_lamp", (rainyNightRes as SceneDecisionResult.FirstUnlock).scene.id)
        assertEquals(BadgeRarity.UNCOMMON, rainyNightRes.rarity)

        // 3. ARTIFACT：云海日出（高光云毯 + 暖金晨曦 + 清晨时段）
        val cloudSeaRes = SceneBadgeDecisionEngine.evaluate(
            SceneVisualFeatures(
                snowCloudWhiteRatio = 0.54f,
                warmAmberRatio = 0.48f,
                upperBlueSkyRatio = 0.26f,
                upperLumaMean = 0.70f,
                lowerLumaMean = 0.58f,
                globalLumaMean = 0.64f,
                contrastStdDev = 0.52f,
                edgeGradientDensity = 0.30f,
            ),
            CaptureSceneMeta(hourOfDay = 6),
            scenes,
            emptySet(),
        )
        assertTrue("应命中云海日出: $cloudSeaRes", cloudSeaRes is SceneDecisionResult.FirstUnlock)
        assertEquals("scene_cloud_sea_dawn", (cloudSeaRes as SceneDecisionResult.FirstUnlock).scene.id)
        assertEquals(BadgeRarity.ARTIFACT, cloudSeaRes.rarity)

        // 4. LEGENDARY：日照金山（雪白山脊 + 炽热金红暖光 + 锐利山脊轮廓）
        val alpenglowRes = SceneBadgeDecisionEngine.evaluate(
            SceneVisualFeatures(
                snowCloudWhiteRatio = 0.48f,
                warmAmberRatio = 0.52f,
                edgeGradientDensity = 0.58f,
                contrastStdDev = 0.66f,
                upperLumaMean = 0.64f,
                lowerLumaMean = 0.48f,
                globalLumaMean = 0.56f,
            ),
            CaptureSceneMeta(hourOfDay = 18),
            scenes,
            emptySet(),
        )
        assertTrue("应命中日照金山: $alpenglowRes", alpenglowRes is SceneDecisionResult.FirstUnlock)
        assertEquals("scene_summit_alpenglow", (alpenglowRes as SceneDecisionResult.FirstUnlock).scene.id)
        assertEquals(BadgeRarity.LEGENDARY, alpenglowRes.rarity)

        // 5. EPIC：大漠银河（深暗夜幕 + 星点微光 + 高对比 + 深夜时段，之前不可达，现应稳定命中）
        val milkyWayRes = SceneBadgeDecisionEngine.evaluate(
            SceneVisualFeatures(
                darkNightRatio = 0.80f,
                localHighlightRatio = 0.08f,
                warmAmberRatio = 0.16f,
                upperLumaMean = 0.12f,
                lowerLumaMean = 0.18f,
                globalLumaMean = 0.15f,
                contrastStdDev = 0.58f,
                edgeGradientDensity = 0.28f,
            ),
            CaptureSceneMeta(hourOfDay = 23),
            scenes,
            emptySet(),
        )
        assertTrue("应命中大漠银河: $milkyWayRes", milkyWayRes is SceneDecisionResult.FirstUnlock)
        assertEquals("scene_desert_milkyway", (milkyWayRes as SceneDecisionResult.FirstUnlock).scene.id)
        assertEquals(BadgeRarity.EPIC, milkyWayRes.rarity)

        // 6. LEGENDARY：极光穹顶（深暗夜空 + 极光翠绿荧光带 + 深夜时段）
        val auroraRes = SceneBadgeDecisionEngine.evaluate(
            SceneVisualFeatures(
                darkNightRatio = 0.76f,
                auroraCyanVioletRatio = 0.48f,
                upperLumaMean = 0.22f,
                lowerLumaMean = 0.12f,
                globalLumaMean = 0.18f,
                contrastStdDev = 0.62f,
                edgeGradientDensity = 0.30f,
            ),
            CaptureSceneMeta(hourOfDay = 1),
            scenes,
            emptySet(),
        )
        assertTrue("应命中极光穹顶: $auroraRes", auroraRes is SceneDecisionResult.FirstUnlock)
        assertEquals("scene_aurora_dome", (auroraRes as SceneDecisionResult.FirstUnlock).scene.id)
        assertEquals(BadgeRarity.LEGENDARY, auroraRes.rarity)

        // 7. 竞争排序：高稀有度（ARTIFACT 雪山晴岚）压倒低稀有度（RARE 坐飞机）
        val dualSnowFlight = SceneVisualFeatures(
            upperBlueSkyRatio = 0.75f,
            snowCloudWhiteRatio = 0.65f,
            upperLumaMean = 0.74f,
            lowerLumaMean = 0.68f,
            globalLumaMean = 0.71f,
            contrastStdDev = 0.72f,
            edgeGradientDensity = 0.74f,
        )
        val winnerHighRarity = SceneBadgeDecisionEngine.evaluate(
            dualSnowFlight,
            CaptureSceneMeta(hourOfDay = 13),
            scenes,
            emptySet(),
        )
        assertTrue(winnerHighRarity is SceneDecisionResult.FirstUnlock)
        assertEquals(BadgeRarity.ARTIFACT, (winnerHighRarity as SceneDecisionResult.FirstUnlock).rarity)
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
    fun badgeSweepBoostTriggersAtEvery180And360MultipleAndTactileSynthesizesAll7RarityChords() {
        // 多圈旋转 180°/360° 过冲扫光均应准确触发
        assertEquals(1.0f, LifeCameraMotion.computeBadgeSweepBoost(4f), 0.0001f)
        assertEquals(1.0f, LifeCameraMotion.computeBadgeSweepBoost(184f), 0.0001f)
        assertEquals(1.0f, LifeCameraMotion.computeBadgeSweepBoost(364f), 0.0001f)
        assertEquals(1.0f, LifeCameraMotion.computeBadgeSweepBoost(544f), 0.0001f)
        assertEquals(1.0f, LifeCameraMotion.computeBadgeSweepBoost(-176f), 0.0001f)
        assertEquals(0f, LifeCameraMotion.computeBadgeSweepBoost(90f), 0.0001f)
        assertEquals(0f, LifeCameraMotion.computeBadgeSweepBoost(270f), 0.0001f)

        // 7 级稀有度程序化金属谐波 PCM 合成均应生成非静音有效音频，且随稀有度余韵增长
        var prevLen = 0
        for (rarity in BadgeRarity.entries) {
            val pcm = TactileEngine.synthesizeMetallicChordPcm(rarity)
            assertTrue("${rarity.name} PCM 长度应大于 0", pcm.size > 2000)
            assertTrue("${rarity.name} 余韵应不短于上一级", pcm.size >= prevLen)
            assertTrue("${rarity.name} PCM 应包含非零波形", pcm.any { it != 0.toShort() })
            prevLen = pcm.size
        }

        // BadgeCeremonyAuraShader 第 2 轮契约：零残留早退 + uTierNorm 分级控制
        val auraSrc = BadgeCeremonyAuraShader.SOURCE
        assertTrue("BadgeCeremonyAuraShader 应声明 uTierNorm", auraSrc.contains("uniform float uTierNorm;"))
        assertTrue("BadgeCeremonyAuraShader 应在 uStageReveal <= 0.001 时早退返回透明", auraSrc.contains("uStageReveal <= 0.001"))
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
                    badgeId = "scene_flight_window",
                )
            )
            val cleared = repo.clearAllRecords()
            assertTrue(cleared.memories.isEmpty())
            assertTrue(cleared.unlockedBadges.isEmpty())
            assertFalse("已入馆记录照片应被删除", trackedPhoto.exists())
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
    fun badgeRarityMaterialLabelsUseFreshModernPhrasingWithoutArchaicTerms() {
        val forbiddenTerms = listOf("苍翠", "绛紫", "鎏银", "暮金", "炽日", "鎏金", "皇冠")
        for (rarity in BadgeRarity.entries) {
            assertTrue("材质标签不能为空: $rarity", rarity.materialLabel.isNotBlank())
            for (term in forbiddenTerms) {
                assertFalse(
                    "材质标签不应包含老气古风词 '$term': ${rarity.materialLabel}",
                    rarity.materialLabel.contains(term),
                )
            }
        }
    }

    @Test
    fun round5VisualMicroCraftSpecsEnforceSmoothShadowModernSansPostcardAndChineseMedallionBack() {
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

        // 4. 3D 徽章背面标识前缀统一为活泼简洁中文 `人生相机 · ${rarity.displayName}`，零古风词
        val forbiddenBackTerms = listOf("LIFE CAMERA", "典藏", "铭文", "鎏金", "苍翠", "皇冠")
        for (rarity in BadgeRarity.entries) {
            val header = com.lifecamera.app.ui.components.formatMedallionBackHeader(rarity)
            assertEquals("人生相机 · ${rarity.displayName}", header)
            for (term in forbiddenBackTerms) {
                assertFalse("徽章背面标识不应包含 '$term': $header", header.contains(term))
            }
        }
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

        // 5. 松手决策：未达阈值且速度 <= 750f 不切 Pro，达 80dp 或甩滑 velocityY > 750f 切 Pro
        assertFalse(contract.shouldExpandToPro(extraPullDp = 40f, currentProProgress = 0.16f, velocityY = 400f))
        assertFalse(contract.shouldExpandToPro(extraPullDp = 60f, currentProProgress = 0.25f, velocityY = 750f))
        assertTrue(contract.shouldExpandToPro(extraPullDp = 80f, currentProProgress = 0.333f, velocityY = 0f))
        assertTrue(contract.shouldExpandToPro(extraPullDp = 24f, currentProProgress = 0.10f, velocityY = 760f))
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

        // 2. 收起态平移量严格覆盖完整机身高度 + statusBarHeight + 48dp 安全余量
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
        assertEquals(-(picoH + statusBarH + safetyMargin), collapsedY, 0.01f)
        assertTrue("收起态底部必须严格位于屏幕顶缘上方安全余量外", collapsedY + picoH <= -(statusBarH + safetyMargin))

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

        // 2. 详情页单张移除照片能力：删除记录与磁盘文件，同时保留已收集徽章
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
                    badgeId = "scene_coffee_cup",
                ),
            )
            repo.addMemory(
                MemoryRecord(
                    id = "mem_b",
                    photoPath = photoB.absolutePath,
                    note = "",
                    location = "",
                    timestampMillis = 2000L,
                    badgeId = null,
                ),
            )
            val afterDelete = repo.deleteMemory("mem_a")
            assertEquals(1, afterDelete.memories.size)
            assertEquals("mem_b", afterDelete.memories.first().id)
            assertFalse("被移除照片文件应同步删除", photoA.exists())
            assertTrue("未移除照片文件应完好保留", photoB.exists())
            assertEquals("移除照片后已解锁徽章应保留", 1, afterDelete.unlockedBadges.size)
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

        // 2. 上滑过阈值或轻快上甩均可收回，轻微误触或向下取消则保持展开
        assertFalse(contract.shouldDismissPico(currentOpenProgress = 0.85f, velocityYPxPerSec = -120f))
        assertTrue(contract.shouldDismissPico(currentOpenProgress = 0.72f, velocityYPxPerSec = 0f))
        assertTrue(contract.shouldDismissPico(currentOpenProgress = 0.92f, velocityYPxPerSec = -500f))
        assertFalse(contract.shouldDismissPico(currentOpenProgress = 0.70f, velocityYPxPerSec = 320f))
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
        assertTrue("两幕交界能量核处外围呼应光晕应显著亮起", contract.computeDevelopGlow(0.42f) > 0.70f)
        assertEquals(0f, contract.computeDevelopGlow(0.999f), 0.001f)
        assertEquals(0f, contract.computeDevelopGlow(1f), 0.001f)
        assertTrue(contract.isComplete(0.999f))
        assertFalse(contract.isComplete(0.95f))

        // 校验 AGSL 两幕式「消融粒子流 → 光束散景再重建」着色器红线：零 dFdx/dFdy 且严格 Premultiplied Alpha
        val dissolveSrc = com.lifecamera.app.shaders.PhotoDissolveRebuildShader.SOURCE
        assertTrue("应包含 RGB 色散粒子流计算", dissolveSrc.contains("prismRedOrange") && dissolveSrc.contains("prismCyanBlue"))
        assertTrue("应包含暖白/琥珀金能量光核计算", dissolveSrc.contains("coreBright") && dissolveSrc.contains("coreAmber"))
        assertTrue("应包含暖金斜向体积光束与漂浮散景光斑", dissolveSrc.contains("sweepVolumetric") && dissolveSrc.contains("bokehDisc"))
        assertTrue("应严格在 p >= 0.999 早退归零", dissolveSrc.contains("if (p >= 0.999)"))
        assertTrue("应严格采用 Premultiplied Alpha 输出", dissolveSrc.contains("premulRgb"))
        assertFalse("AGSL 严禁 dFdx", dissolveSrc.contains("dFdx"))
        assertFalse("AGSL 严禁 dFdy", dissolveSrc.contains("dFdy"))

        val tempDir = File(System.getProperty("java.io.tmpdir"), "life_camera_attach_badge_${System.nanoTime()}")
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
                    badgeId = null,
                ),
            )
            assertEquals(1, initial.memories.size)
            assertEquals(null, initial.memories.first().badgeId)
            assertTrue(initial.unlockedBadges.isEmpty())

            val attached = repo.attachBadge(
                memoryId = "mem_fresh",
                badgeId = "scene_coffee_cup",
                unlockedAtMillis = 5600L,
            )
            assertEquals("scene_coffee_cup", attached.memories.first().badgeId)
            assertEquals(1, attached.unlockedBadges.size)
            assertEquals("scene_coffee_cup", attached.unlockedBadges.first().badgeId)

            // 重复挂接同一徽章不得产生重复解锁记录
            val attachedAgain = repo.attachBadge(
                memoryId = "mem_fresh",
                badgeId = "scene_coffee_cup",
                unlockedAtMillis = 5900L,
            )
            assertEquals(1, attachedAgain.unlockedBadges.size)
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

        // 任意下拉进度 > 0.002f 时，红相机底沿 Y = picoH + translationY 必须严格等于展墙下移量（零留白无缝贴合）
        for (p in listOf(0.01f, 0.05f, 0.25f, 0.50f, 0.85f, 1.0f)) {
            val hostTy = contract.computeCollapsedSafeTranslationYPx(
                revealProgress = p,
                proExpandProgress = 0f,
                picoBodyHeightPx = picoH,
                statusBarHeightPx = statusBarH,
                safetyMarginPx = safetyMargin,
            )
            val picoBottomY = picoH + hostTy
            val galleryTopY = contract.computeGalleryFollowOffsetYPx(
                revealProgress = p,
                proExpandProgress = 0f,
                picoBodyHeightPx = picoH,
            )
            assertEquals("进度 $p 时红相机底沿与展墙顶沿必须 1:1 零缝隙衔接", galleryTopY, picoBottomY, 0.01f)
            assertEquals(p * picoH, picoBottomY, 0.01f)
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

        // 4. 向上滑动超过 touchSlop 且 |dy| >= |dx|：不误触发下拉，直接忽略
        assertEquals(
            com.lifecamera.app.ui.museum.GalleryGestureAxis.IGNORED,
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

        // 1. 总时长 1650ms、两幕分界 0.42f（Act 1 ~700ms 消融粒子流 / Act 2 ~950ms 光束散景再重建）
        assertEquals(1650, shader.TOTAL_DURATION_MS)
        assertEquals(0.42f, shader.ACT1_END_PROGRESS, 0.0001f)
        assertEquals(0f, shader.computeAct1Progress(0f), 0.0001f)
        assertEquals(1f, shader.computeAct1Progress(0.42f), 0.0001f)
        assertEquals(0f, shader.computeAct2Progress(0.42f), 0.0001f)
        assertEquals(1f, shader.computeAct2Progress(1f), 0.0001f)

        // 2. 第一幕消融粒子流在 [0.04, 0.36] 活跃，第二幕光束散景在 [0.46, 0.88] 活跃，能量核在 0.42 达峰
        assertTrue(shader.computeAct1Intensity(0.20f) > 0.90f)
        assertEquals(0f, shader.computeAct1Intensity(0.60f), 0.001f)
        assertEquals(1.0f, shader.computeEnergyCoreIntensity(0.42f), 0.001f)
        assertTrue(shader.computeAct2RebuildIntensity(0.68f) > 0.90f)
        assertEquals(0f, shader.computeAct2RebuildIntensity(0.20f), 0.001f)

        // 3. p >= 0.999f 严格 100% 归零退出，零视觉残留
        for (endP in listOf(0.999f, 1.0f, 1.25f)) {
            assertTrue(shader.isCompleteAndZeroed(endP))
            assertEquals(0f, shader.computeAct1Intensity(endP), 0.0001f)
            assertEquals(0f, shader.computeEnergyCoreIntensity(endP), 0.0001f)
            assertEquals(0f, shader.computeAct2RebuildIntensity(endP), 0.0001f)
            assertEquals(0f, shader.computeOuterAuraHaloIntensity(endP), 0.0001f)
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

        // 4. 3D 360° 徽章检视台：关联照片解析、活泼故事文案与 360° 角度标签
        val memA = MemoryRecord(
            id = "mem_coffee_1",
            photoPath = "/tmp/coffee.jpg",
            note = "早安拿铁",
            location = "",
            timestampMillis = 1_798_444_800_000L,
            badgeId = "scn_002_morning_coffee",
            stampText = "2026.12.29 · 35MM",
        )
        val badgeDirect = UnlockedBadge(
            badgeId = "scn_002_morning_coffee",
            unlockedAtMillis = 1_798_444_800_000L,
            memoryId = "mem_coffee_1",
        )
        val badgeFallback = UnlockedBadge(
            badgeId = "scn_002_morning_coffee",
            unlockedAtMillis = 1_798_444_800_000L,
            memoryId = "deleted_old_id",
        )
        val badgeOrphan = UnlockedBadge(
            badgeId = "scn_999_missing",
            unlockedAtMillis = 1_798_444_800_000L,
            memoryId = "deleted_old_id",
        )
        assertEquals(
            "mem_coffee_1",
            com.lifecamera.app.ui.relicbox.BadgeInspectorContract.resolveLinkedMemoryId(badgeDirect, listOf(memA)),
        )
        assertEquals(
            "mem_coffee_1",
            com.lifecamera.app.ui.relicbox.BadgeInspectorContract.resolveLinkedMemoryId(badgeFallback, listOf(memA)),
        )
        assertEquals(
            null,
            com.lifecamera.app.ui.relicbox.BadgeInspectorContract.resolveLinkedMemoryId(badgeOrphan, listOf(memA)),
        )

        val momentWithStory = MomentDefinition(
            id = "scn_002_morning_coffee",
            title = "晨光咖啡",
            rarity = "uncommon",
            poeticInscription = "早安呀！阳光刚好晒到桌角，来一杯热乎乎的咖啡，元气满满开工啦 ☕️",
        )
        val momentBlankStory = momentWithStory.copy(poeticInscription = "   ")
        assertEquals(
            "早安呀！阳光刚好晒到桌角，来一杯热乎乎的咖啡，元气满满开工啦 ☕️",
            com.lifecamera.app.ui.relicbox.BadgeInspectorContract.resolveStoryCopy(momentWithStory),
        )
        assertTrue(
            com.lifecamera.app.ui.relicbox.BadgeInspectorContract.resolveStoryCopy(momentBlankStory).contains("晨光咖啡"),
        )
        assertEquals(
            "360° 检视 · 正面浮雕 · 0°",
            com.lifecamera.app.ui.relicbox.BadgeInspectorContract.formatRotationAngleLabel(360f),
        )
        assertEquals(
            "360° 检视 · 背面铭文 · 180°",
            com.lifecamera.app.ui.relicbox.BadgeInspectorContract.formatRotationAngleLabel(180f),
        )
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
        )
        val removedLegacySymbols = listOf("CurvedGalleryWallShader", "curvedGalleryWallOverlay", "CylindricalWallPhysics")

        assertFalse(
            "旧圆柱墙面着色器文件必须彻底删除",
            File("src/main/java/com/lifecamera/app/shaders/CurvedGalleryWallShader.kt").exists(),
        )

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
