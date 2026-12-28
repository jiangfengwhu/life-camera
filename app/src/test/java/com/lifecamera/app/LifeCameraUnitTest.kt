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
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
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
}
