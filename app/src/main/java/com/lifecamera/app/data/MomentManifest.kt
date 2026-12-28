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

    fun coilAssetUri(): String = "file:///android_asset/${normalizedAlbedoAsset()}"

    fun rarityLevel(): Float = when (rarity.lowercase()) {
        "prismatic", "celestial" -> 2f
        "gilded" -> 1f
        else -> 0f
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
        return runCatching {
            context.assets.open("config/moments_manifest.json").bufferedReader().use { reader ->
                parse(reader.readText())
            }
        }.getOrDefault(emptyList())
    }
}
