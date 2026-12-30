package com.lifecamera.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 照片主色环境光晕调色板（主氛围色 + 辅助冷/暖光色 + 极克制微光点缀色）。
 * 所有通道均收敛在高级暗调画廊克制区间，既烘托照片色彩情绪，又绝不破坏 `#010102` 劳斯莱斯星空顶的纯黑质感。
 */
data class PhotoAmbientPalette(
    val primaryColor: Color,
    val secondaryColor: Color,
    val accentGlowColor: Color,
)

/**
 * 轻量照片主色与氛围色提取器（对标 Retro / Cosmos 照片主色环境光晕）：
 * - 对当前展示照片进行 32×32 下采样，加权提取最具代表性的主氛围色与辅助冷/暖光色；
 * - 按 `memoryId` 使用线程安全有界 LRU 缓存（上限 [MAX_CACHE_ENTRIES] = 24 条），切图零重复解码且 500+ 藏品下零无限内存增长；
 * - 空画廊或文件不可读时平滑回退至克制的极暗香槟金/深夜微光（[FALLBACK_PALETTE]）；
 * - 提供纯 Kotlin [extractFromArgb] 入口，便于 JVM 单元测试直接验证算法与缓存契约。
 */
object PhotoAmbientColorExtractor {

    private const val SAMPLE_SIZE = 32
    const val MAX_CACHE_ENTRIES: Int = GalleryScalabilityContract.MAX_AURA_PALETTE_CACHE_ENTRIES

    /** 空画廊或解码失败时的克制极暗香槟金 / 深夜星幕微光回退调色板。 */
    val FALLBACK_PALETTE: PhotoAmbientPalette = PhotoAmbientPalette(
        primaryColor = Color(0xFF3A2D1E),
        secondaryColor = Color(0xFF191D2B),
        accentGlowColor = Color(0xFF5A452C),
    )

    private val cacheLock = Any()

    private val cacheByMemoryId = object : LinkedHashMap<String, PhotoAmbientPalette>(
        MAX_CACHE_ENTRIES + 2,
        0.75f,
        true,
    ) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, PhotoAmbientPalette>?,
        ): Boolean = size > MAX_CACHE_ENTRIES
    }

    fun getCached(memoryId: String): PhotoAmbientPalette? = synchronized(cacheLock) {
        cacheByMemoryId[memoryId]
    }

    fun putCached(memoryId: String, palette: PhotoAmbientPalette) {
        synchronized(cacheLock) {
            cacheByMemoryId[memoryId] = palette
        }
    }

    fun cachedEntryCount(): Int = synchronized(cacheLock) {
        cacheByMemoryId.size
    }

    fun clearCache() {
        synchronized(cacheLock) {
            cacheByMemoryId.clear()
        }
    }

    /**
     * 异步提取并缓存指定记忆照片的主氛围光色（运行在 [Dispatchers.Default]）。
     */
    suspend fun extractForMemory(memoryId: String, photoPath: String): PhotoAmbientPalette {
        getCached(memoryId)?.let { return it }
        val extracted = withContext(Dispatchers.Default) {
            runSuspendCatching { decodeAndExtract(File(photoPath)) }.getOrNull()
        } ?: FALLBACK_PALETTE
        putCached(memoryId, extracted)
        return extracted
    }

    /** 极暗/灰噪画面下触发有效色度采信的最低色度像素覆盖占比。 */
    const val MIN_VALID_CHROMA_COVERAGE: Float = 0.045f

    /** 输出光色安全明度与饱和度上限（防发脏发浑、防荧光刺眼）。 */
    const val PRIMARY_MIN_LUMA: Float = 0.16f
    const val PRIMARY_MAX_LUMA: Float = 0.48f
    const val SECONDARY_MIN_LUMA: Float = 0.11f
    const val SECONDARY_MAX_LUMA: Float = 0.38f
    const val MAX_AURA_SATURATION: Float = 0.68f

    private fun decodeAndExtract(file: File): PhotoAmbientPalette? {
        if (!file.exists() || !file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var inSampleSize = 1
        val minDim = min(bounds.outWidth, bounds.outHeight)
        while (minDim / (inSampleSize * 2) >= SAMPLE_SIZE * 2) {
            inSampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        var scaled: Bitmap? = null
        return try {
            scaled = if (decoded.width > SAMPLE_SIZE || decoded.height > SAMPLE_SIZE) {
                Bitmap.createScaledBitmap(decoded, SAMPLE_SIZE, SAMPLE_SIZE, true)
            } else {
                decoded
            }
            val pixels = IntArray(scaled.width * scaled.height)
            scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
            extractFromArgb(pixels)
        } finally {
            if (scaled != null && scaled !== decoded && !scaled.isRecycled) {
                scaled.recycle()
            }
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }

    /**
     * 纯 Kotlin ARGB 像素主氛围色提取算法（含极暗/灰暗/高噪抗脏色与保纯钳制）：
     * 1. 按 12 色相桶统计饱和度与明度适中的主导色彩，过滤极暗暗部噪点与过曝白斑；
     * 2. 当有效色度覆盖率不足（极暗/灰蒙/高噪片）时，平滑收敛至纯净低饱和暗夜微光，避免放大暗部泥棕/灰绿脏色；
     * 3. 识别易发脏的暗黄绿/灰棕浑浊色相区间做保纯提净，并将输出明度与饱和度精准钳位在暗色高端画廊克制区间，
     *    与第 7 轮 `PhotoAmbientAuraShader` 协同保护 `#010102` 纯黑星空顶质感。
     */
    fun extractFromArgb(pixels: IntArray): PhotoAmbientPalette {
        if (pixels.isEmpty()) return FALLBACK_PALETTE

        val bucketCount = 12
        val bucketWeight = FloatArray(bucketCount)
        val bucketR = FloatArray(bucketCount)
        val bucketG = FloatArray(bucketCount)
        val bucketB = FloatArray(bucketCount)

        var validChromaPixels = 0
        var lumaSum = 0.0
        var fallbackWeight = 0f
        var fallbackR = 0f
        var fallbackG = 0f
        var fallbackB = 0f

        for (argb in pixels) {
            val r = ((argb shr 16) and 0xFF) / 255f
            val g = ((argb shr 8) and 0xFF) / 255f
            val b = (argb and 0xFF) / 255f

            val maxC = max(r, max(g, b))
            val minC = min(r, min(g, b))
            val delta = maxC - minC
            val luma = 0.299f * r + 0.587f * g + 0.114f * b
            val sat = if (maxC > 0.001f) delta / maxC else 0f
            lumaSum += luma

            // 中等明度像素在视觉氛围感知中权重更高
            val lumaWeight = 1f - abs(luma - 0.48f).coerceIn(0f, 0.48f) * 1.45f
            val baseW = (0.15f + lumaWeight.coerceAtLeast(0.08f))
            fallbackR += r * baseW
            fallbackG += g * baseW
            fallbackB += b * baseW
            fallbackWeight += baseW

            // 过滤极暗噪点（luma < 0.09）与高光过曝（luma > 0.93），仅采信干净有效的色度像素
            if (sat >= 0.14f && luma in 0.09f..0.93f) {
                validChromaPixels++
                val hueDeg = computeHueDegrees(r, g, b, maxC, delta)
                val bucket = ((hueDeg / 30f).toInt()).coerceIn(0, bucketCount - 1)
                // 对易发浑的暗黄绿/灰棕区间降权，避免压过干净的主体色彩
                val mudWeightFactor = if (hueDeg in 48f..108f && luma < 0.34f && sat < 0.44f) 0.45f else 1.0f
                val chromaW = (sat * sat * 1.6f + sat * 0.4f) * lumaWeight.coerceAtLeast(0.15f) * mudWeightFactor
                bucketWeight[bucket] += chromaW
                bucketR[bucket] += r * chromaW
                bucketG[bucket] += g * chromaW
                bucketB[bucket] += b * chromaW
            }
        }

        val meanLuma = (lumaSum / pixels.size).toFloat()
        val chromaCoverage = validChromaPixels.toFloat() / pixels.size

        // 寻找主氛围色相桶
        var bestBucket = -1
        var bestW = 0f
        for (i in 0 until bucketCount) {
            if (bucketWeight[i] > bestW) {
                bestW = bucketWeight[i]
                bestBucket = i
            }
        }

        val hasReliableChroma = bestBucket >= 0 &&
            bestW > 0.001f &&
            chromaCoverage >= MIN_VALID_CHROMA_COVERAGE &&
            meanLuma >= 0.055f

        val primaryRgb = if (hasReliableChroma) {
            floatArrayOf(
                bucketR[bestBucket] / bestW,
                bucketG[bestBucket] / bestW,
                bucketB[bestBucket] / bestW,
            )
        } else if (fallbackWeight > 0.001f) {
            // 极暗 / 灰暗 / 低饱和黑白或高噪片：抑制暗部杂色放大，平滑收敛至纯净暖香槟或冷夜灰蓝
            val avgR = fallbackR / fallbackWeight
            val avgG = fallbackG / fallbackWeight
            val avgB = fallbackB / fallbackWeight
            val avgLuma = (0.299f * avgR + 0.587f * avgG + 0.114f * avgB).coerceIn(0f, 1f)
            val isCoolNeutral = avgB > avgR + 0.015f
            if (isCoolNeutral) {
                // 清澈暗夜冷雾蓝灰（绝不发绿发脏）
                floatArrayOf(
                    0.13f + avgLuma * 0.14f,
                    0.16f + avgLuma * 0.15f,
                    0.24f + avgLuma * 0.18f,
                )
            } else {
                // 克制暖香槟微光（与 FALLBACK_PALETTE 一脉相承，极暗片不发泥棕）
                floatArrayOf(
                    0.23f + avgLuma * 0.18f,
                    0.19f + avgLuma * 0.15f,
                    0.14f + avgLuma * 0.12f,
                )
            }
        } else {
            return FALLBACK_PALETTE
        }

        // 寻找色相相隔至少 2 桶的辅助氛围色相桶，构造层次丰富的冷/暖双色柔雾
        var secondBucket = -1
        var secondW = 0f
        if (hasReliableChroma && bestBucket >= 0) {
            for (i in 0 until bucketCount) {
                val dist = min(abs(i - bestBucket), bucketCount - abs(i - bestBucket))
                if (dist >= 2 && bucketWeight[i] > secondW) {
                    secondW = bucketWeight[i]
                    secondBucket = i
                }
            }
        }

        val secondaryRgb = if (hasReliableChroma && secondBucket >= 0 && secondW > bestW * 0.16f) {
            floatArrayOf(
                bucketR[secondBucket] / secondW,
                bucketG[secondBucket] / secondW,
                bucketB[secondBucket] / secondW,
            )
        } else {
            // 单色调或极暗灰片：构造纯净微妙的冷暖互补暗调副光
            val isWarm = primaryRgb[0] >= primaryRgb[2]
            if (isWarm) {
                floatArrayOf(
                    primaryRgb[0] * 0.46f + 0.08f,
                    primaryRgb[1] * 0.54f + 0.10f,
                    primaryRgb[2] * 0.72f + 0.18f,
                )
            } else {
                floatArrayOf(
                    primaryRgb[0] * 0.66f + 0.15f,
                    primaryRgb[1] * 0.60f + 0.12f,
                    primaryRgb[2] * 0.52f + 0.09f,
                )
            }
        }

        val refinedPrimary = clampToAmbientAuraRange(
            rgb = primaryRgb,
            minLuma = PRIMARY_MIN_LUMA,
            maxLuma = PRIMARY_MAX_LUMA,
            satBoost = 1.12f,
        )
        val refinedSecondary = clampToAmbientAuraRange(
            rgb = secondaryRgb,
            minLuma = SECONDARY_MIN_LUMA,
            maxLuma = SECONDARY_MAX_LUMA,
            satBoost = 1.04f,
        )
        val refinedAccent = clampToAmbientAuraRange(
            rgb = floatArrayOf(
                refinedPrimary[0] * 0.85f + 0.15f,
                refinedPrimary[1] * 0.82f + 0.12f,
                refinedPrimary[2] * 0.78f + 0.08f,
            ),
            minLuma = 0.22f,
            maxLuma = 0.58f,
            satBoost = 1.08f,
        )

        return PhotoAmbientPalette(
            primaryColor = Color(refinedPrimary[0], refinedPrimary[1], refinedPrimary[2], 1f),
            secondaryColor = Color(refinedSecondary[0], refinedSecondary[1], refinedSecondary[2], 1f),
            accentGlowColor = Color(refinedAccent[0], refinedAccent[1], refinedAccent[2], 1f),
        )
    }

    private fun computeHueDegrees(r: Float, g: Float, b: Float, maxC: Float, delta: Float): Float {
        if (delta <= 0.0001f) return 0f
        val raw = when (maxC) {
            r -> ((g - b) / delta) % 6f
            g -> ((b - r) / delta) + 2f
            else -> ((r - g) / delta) + 4f
        }
        val deg = raw * 60f
        return if (deg < 0f) deg + 360f else deg
    }

    /**
     * 暗色画廊抗脏色与保纯钳制：
     * 1. 若落入暗黄绿/泥棕易发浑区间（色相 48°..108°），温和向纯净暖琥珀或清雅中性暗灰提纯；
     * 2. 将饱和度上限封顶在 [MAX_AURA_SATURATION] 杜绝刺眼荧光；
     * 3. 将感知亮度平稳收敛至 `[minLuma, maxLuma]`，确保在 `#010102` 星空顶下通透高级。
     */
    internal fun clampToAmbientAuraRange(
        rgb: FloatArray,
        minLuma: Float,
        maxLuma: Float,
        satBoost: Float,
    ): FloatArray {
        var r = rgb[0].coerceIn(0f, 1f)
        var g = rgb[1].coerceIn(0f, 1f)
        var b = rgb[2].coerceIn(0f, 1f)

        // 抗脏色色相保纯：抑制暗部黄绿/泥棕浑浊感
        val rawMax = max(r, max(g, b))
        val rawMin = min(r, min(g, b))
        val rawDelta = rawMax - rawMin
        val rawSat = if (rawMax > 0.001f) rawDelta / rawMax else 0f
        if (rawDelta > 0.01f) {
            val hueDeg = computeHueDegrees(r, g, b, rawMax, rawDelta)
            if (hueDeg in 48f..108f && rawSat < 0.58f) {
                // 温和降低绿通道浑浊偏移，提纯为暖香槟/清净暗调
                val cleanLuma = 0.299f * r + 0.587f * g + 0.114f * b
                g = g * 0.88f + cleanLuma * 0.12f
                r = (r * 1.04f).coerceAtMost(1f)
                b = (b * 0.94f + cleanLuma * 0.06f).coerceAtMost(1f)
            }
        }

        val avg = (r + g + b) / 3f
        r = (avg + (r - avg) * satBoost).coerceIn(0f, 1f)
        g = (avg + (g - avg) * satBoost).coerceIn(0f, 1f)
        b = (avg + (b - avg) * satBoost).coerceIn(0f, 1f)

        // 封顶过高饱和度，防止荧光溢色破坏暗色画廊高级感
        val boostedMax = max(r, max(g, b))
        val boostedMin = min(r, min(g, b))
        val boostedSat = if (boostedMax > 0.001f) (boostedMax - boostedMin) / boostedMax else 0f
        if (boostedSat > MAX_AURA_SATURATION && boostedSat > 0.001f) {
            val satScale = MAX_AURA_SATURATION / boostedSat
            val lumaKeep = 0.299f * r + 0.587f * g + 0.114f * b
            r = (lumaKeep + (r - lumaKeep) * satScale).coerceIn(0f, 1f)
            g = (lumaKeep + (g - lumaKeep) * satScale).coerceIn(0f, 1f)
            b = (lumaKeep + (b - lumaKeep) * satScale).coerceIn(0f, 1f)
        }

        val luma = (0.299f * r + 0.587f * g + 0.114f * b).coerceAtLeast(0.001f)
        val scale = when {
            luma < minLuma -> minLuma / luma
            luma > maxLuma -> maxLuma / luma
            else -> 1f
        }
        r = (r * scale).coerceIn(0.04f, 0.84f)
        g = (g * scale).coerceIn(0.04f, 0.84f)
        b = (b * scale).coerceIn(0.04f, 0.84f)
        return floatArrayOf(r, g, b)
    }
}
