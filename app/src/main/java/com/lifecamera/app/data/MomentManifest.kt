package com.lifecamera.app.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class MomentManifest(
    val manifestVersion: String = "",
    val updatedAt: String = "",
    val moments: List<MomentDefinition> = emptyList(),
)

@Serializable
data class MomentDefinition(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val rarity: String = "vellum",
    val poeticInscription: String = "",
    val albedoAsset: String = "",
    val normalAsset: String = "",
    val semanticPrompt: String = "",
    val keywords: List<String> = emptyList(),
    val visualCues: List<String> = emptyList(),
    val weight: Double = 1.0,
) {
    /**
     * Normalized asset path relative to Android `app/src/main/assets/`.
     */
    fun normalizedAlbedoAsset(): String = albedoAsset.removePrefix("assets/")

    /**
     * 规范化切线空间法线贴图资产路径（优先使用 normalAsset，缺失时由 albedo 路径推导）。
     */
    fun normalizedNormalAsset(): String {
        val explicit = normalAsset.removePrefix("assets/").trim()
        if (explicit.isNotEmpty()) return explicit
        val albedo = normalizedAlbedoAsset()
        return if (albedo.endsWith("_albedo.png")) {
            albedo.removeSuffix("_albedo.png") + "_normal.png"
        } else {
            "badges/first_steps_normal.png"
        }
    }

    fun coilAssetUri(): String = "file:///android_asset/${normalizedAlbedoAsset()}"

    fun resolvedRarity(): BadgeRarity = BadgeRarity.fromKey(rarity)

    fun rarityLevel(): Float = when (resolvedRarity()) {
        BadgeRarity.COMMON -> 0f
        BadgeRarity.UNCOMMON -> 0.35f
        BadgeRarity.RARE -> 0.75f
        BadgeRarity.ARTIFACT -> 1.1f
        BadgeRarity.EPIC -> 1.45f
        BadgeRarity.LEGENDARY -> 1.8f
        BadgeRarity.MYTHIC -> 2.0f
    }
}

object MomentManifestLoader {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun parse(rawJson: String): List<MomentDefinition> {
        return json.decodeFromString<MomentManifest>(rawJson).moments
    }

    fun loadFromAssets(context: Context): List<MomentDefinition> {
        val paths = listOf("badges/manifest.json", "config/moments_manifest.json")
        for (assetPath in paths) {
            val loaded = runCatching {
                context.assets.open(assetPath).bufferedReader().use { reader ->
                    parse(reader.readText())
                }
            }.getOrNull()
            if (!loaded.isNullOrEmpty()) return loaded
        }
        return emptyList()
    }
}
