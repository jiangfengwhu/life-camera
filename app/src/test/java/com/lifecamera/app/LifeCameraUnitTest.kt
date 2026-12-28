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
import com.lifecamera.app.shaders.WalnutDeskShader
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
        )
        for (src in shaders) {
            assertTrue("Shader must declare uResolution", src.contains("uniform float2 uResolution;"))
            assertTrue("Shader must define half4 main(float2", src.contains("half4 main(float2"))
        }
    }
}
