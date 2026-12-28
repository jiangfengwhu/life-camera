package com.lifecamera.app

import com.lifecamera.app.data.AppSettings
import com.lifecamera.app.data.MemoryRecord
import com.lifecamera.app.data.MomentDefinition
import com.lifecamera.app.data.MomentManifestLoader
import com.lifecamera.app.data.MomentMatcher
import com.lifecamera.app.data.PersistedStore
import com.lifecamera.app.data.UnlockedBadge
import com.lifecamera.app.shaders.BrushedMetalShader
import com.lifecamera.app.shaders.DarkroomDevelopShader
import com.lifecamera.app.shaders.MedallionShader
import com.lifecamera.app.shaders.MetalFinish
import com.lifecamera.app.shaders.PageCurlShader
import com.lifecamera.app.shaders.PaperFiberShader
import com.lifecamera.app.shaders.WalnutDeskShader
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
    fun momentMatcherMatchesKeywordsAndPrefersUncollected() {
        val catalog = listOf(
            MomentDefinition(
                id = "exp_001_first_steps",
                title = "初试蹒跚",
                albedoAsset = "assets/badges/first_steps_albedo.png",
                keywords = listOf("学会走路", "第一步"),
            ),
            MomentDefinition(
                id = "exp_002_first_icecream",
                title = "夏雪初尝",
                albedoAsset = "assets/badges/sweet_icecream_albedo.png",
                keywords = listOf("雪糕", "冰淇淋"),
            ),
        )

        val matched = MomentMatcher.match(
            note = "下午买了第一支冰淇淋",
            location = "",
            catalog = catalog,
            alreadyUnlockedIds = emptySet(),
            seed = 1L,
        )
        assertNotNull(matched)
        assertEquals("exp_002_first_icecream", matched?.id)
        assertEquals("badges/sweet_icecream_albedo.png", matched?.normalizedAlbedoAsset())

        // Fallback picks uncollected badge when note has no keyword match
        val fallback = MomentMatcher.match(
            note = "",
            location = "",
            catalog = catalog,
            alreadyUnlockedIds = setOf("exp_001_first_steps"),
            seed = 42L,
        )
        assertEquals("exp_002_first_icecream", fallback?.id)
    }

    @Test
    fun momentsManifestAssetParsesCleanly() {
        val manifestFile = File("src/main/assets/config/moments_manifest.json")
        assertTrue("moments_manifest.json should exist", manifestFile.exists())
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
            PageCurlShader.SOURCE,
        )
        for (src in shaders) {
            assertTrue("Shader must declare uResolution", src.contains("uniform float2 uResolution;"))
            assertTrue("Shader must define half4 main(float2", src.contains("half4 main(float2"))
        }
        assertTrue(
            "PageCurlShader must declare uContent input shader",
            PageCurlShader.SOURCE.contains("uniform shader uContent;"),
        )
        assertTrue(
            "PageCurlShader must declare uProgress uniform",
            PageCurlShader.SOURCE.contains("uniform float uProgress;"),
        )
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

        assertTrue(PageCurlShader.SOURCE.contains("uniform float uCurlRadius;"))
        assertTrue(PageCurlShader.SOURCE.contains("mix(backTex, paperBase, 0.72)"))
        assertTrue(PageCurlShader.SOURCE.contains("exp(-dist / 0.032) * 0.34"))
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
    }
}
