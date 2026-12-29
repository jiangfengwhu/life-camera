package com.lifecamera.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap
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
 * - 按 `memoryId` 缓存提取结果，切图时零重复解码开销；
 * - 空画廊或文件不可读时平滑回退至克制的极暗香槟金/深夜微光（[FALLBACK_PALETTE]）；
 * - 提供纯 Kotlin [extractFromArgb] 入口，便于 JVM 单元测试直接验证算法与缓存契约。
 */
object PhotoAmbientColorExtractor {

    private const val SAMPLE_SIZE = 32
    private const val MAX_CACHE_ENTRIES = 64

    /** 空画廊或解码失败时的克制极暗香槟金 / 深夜星幕微光回退调色板。 */
    val FALLBACK_PALETTE: PhotoAmbientPalette = PhotoAmbientPalette(
        primaryColor = Color(0xFF3A2D1E),
        secondaryColor = Color(0xFF191D2B),
        accentGlowColor = Color(0xFF5A452C),
    )

    private val cacheByMemoryId = ConcurrentHashMap<String, PhotoAmbientPalette>()

    fun getCached(memoryId: String): PhotoAmbientPalette? = cacheByMemoryId[memoryId]

    fun putCached(memoryId: String, palette: PhotoAmbientPalette) {
        if (cacheByMemoryId.size >= MAX_CACHE_ENTRIES && !cacheByMemoryId.containsKey(memoryId)) {
            cacheByMemoryId.clear()
        }
        cacheByMemoryId[memoryId] = palette
    }

    fun clearCache() {
        cacheByMemoryId.clear()
    }

    /**
     * 异步提取并缓存指定记忆照片的主氛围光色（运行在 [Dispatchers.Default]）。
     */
    suspend fun extractForMemory(memoryId: String, photoPath: String): PhotoAmbientPalette {
        cacheByMemoryId[memoryId]?.let { return it }
        val extracted = withContext(Dispatchers.Default) {
            runCatching { decodeAndExtract(File(photoPath)) }.getOrNull()
        } ?: FALLBACK_PALETTE
        putCached(memoryId, extracted)
        return extracted
    }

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
        val scaled = if (decoded.width > SAMPLE_SIZE || decoded.height > SAMPLE_SIZE) {
            Bitmap.createScaledBitmap(decoded, SAMPLE_SIZE, SAMPLE_SIZE, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        val pixels = IntArray(scaled.width * scaled.height)
        scaled.getPixels(pixels, 0, scaled.width, 0, 0, scaled.width, scaled.height)
        scaled.recycle()
        return extractFromArgb(pixels)
    }

    /**
     * 纯 Kotlin ARGB 像素主氛围色提取算法：
     * 1. 按 12 色相桶统计饱和度与明度适中的主导色彩，避免纯黑/纯白高光主导导致发灰；
     * 2. 从主导色相桶加权求取主氛围色，从次主导色相桶（或自动色温偏移）构造辅助冷/暖氛围色；
     * 3. 将输出明度与饱和度精准钳位在暗色高端画廊克制区间，保障纯黑星空顶的高级通透感。
     */
    fun extractFromArgb(pixels: IntArray): PhotoAmbientPalette {
        if (pixels.isEmpty()) return FALLBACK_PALETTE

        val bucketCount = 12
        val bucketWeight = FloatArray(bucketCount)
        val bucketR = FloatArray(bucketCount)
        val bucketG = FloatArray(bucketCount)
        val bucketB = FloatArray(bucketCount)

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

            // 中等明度像素在视觉氛围感知中权重更高
            val lumaWeight = 1f - abs(luma - 0.48f).coerceIn(0f, 0.48f) * 1.45f
            val baseW = (0.15f + lumaWeight.coerceAtLeast(0.08f))
            fallbackR += r * baseW
            fallbackG += g * baseW
            fallbackB += b * baseW
            fallbackWeight += baseW

            if (sat >= 0.12f && luma in 0.06f..0.94f) {
                val hueDeg = computeHueDegrees(r, g, b, maxC, delta)
                val bucket = ((hueDeg / 30f).toInt()).coerceIn(0, bucketCount - 1)
                val chromaW = (sat * sat * 1.6f + sat * 0.4f) * lumaWeight.coerceAtLeast(0.15f)
                bucketWeight[bucket] += chromaW
                bucketR[bucket] += r * chromaW
                bucketG[bucket] += g * chromaW
                bucketB[bucket] += b * chromaW
            }
        }

        // 寻找主氛围色相桶
        var bestBucket = -1
        var bestW = 0f
        for (i in 0 until bucketCount) {
            if (bucketWeight[i] > bestW) {
                bestW = bucketWeight[i]
                bestBucket = i
            }
        }

        val primaryRgb = if (bestBucket >= 0 && bestW > 0.001f) {
            floatArrayOf(
                bucketR[bestBucket] / bestW,
                bucketG[bestBucket] / bestW,
                bucketB[bestBucket] / bestW,
            )
        } else if (fallbackWeight > 0.001f) {
            // 低饱和黑白/胶片照片：融合极克制暖香槟底韵
            val avgR = fallbackR / fallbackWeight
            val avgG = fallbackG / fallbackWeight
            val avgB = fallbackB / fallbackWeight
            floatArrayOf(
                avgR * 0.55f + 0.28f,
                avgG * 0.55f + 0.22f,
                avgB * 0.55f + 0.16f,
            )
        } else {
            return FALLBACK_PALETTE
        }

        // 寻找色相相隔至少 2 桶的辅助氛围色相桶，构造层次丰富的冷/暖双色柔雾
        var secondBucket = -1
        var secondW = 0f
        if (bestBucket >= 0) {
            for (i in 0 until bucketCount) {
                val dist = min(abs(i - bestBucket), bucketCount - abs(i - bestBucket))
                if (dist >= 2 && bucketWeight[i] > secondW) {
                    secondW = bucketWeight[i]
                    secondBucket = i
                }
            }
        }

        val secondaryRgb = if (secondBucket >= 0 && secondW > bestW * 0.16f) {
            floatArrayOf(
                bucketR[secondBucket] / secondW,
                bucketG[secondBucket] / secondW,
                bucketB[secondBucket] / secondW,
            )
        } else {
            // 单色调照片：构造微妙冷暖互补暗调副光
            val isWarm = primaryRgb[0] >= primaryRgb[2]
            if (isWarm) {
                floatArrayOf(
                    primaryRgb[0] * 0.52f + 0.08f,
                    primaryRgb[1] * 0.58f + 0.10f,
                    primaryRgb[2] * 0.72f + 0.18f,
                )
            } else {
                floatArrayOf(
                    primaryRgb[0] * 0.68f + 0.16f,
                    primaryRgb[1] * 0.62f + 0.12f,
                    primaryRgb[2] * 0.56f + 0.08f,
                )
            }
        }

        val refinedPrimary = clampToAmbientAuraRange(primaryRgb, minLuma = 0.18f, maxLuma = 0.52f, satBoost = 1.15f)
        val refinedSecondary = clampToAmbientAuraRange(secondaryRgb, minLuma = 0.12f, maxLuma = 0.40f, satBoost = 1.05f)
        val refinedAccent = clampToAmbientAuraRange(
            floatArrayOf(
                refinedPrimary[0] * 0.85f + 0.15f,
                refinedPrimary[1] * 0.82f + 0.12f,
                refinedPrimary[2] * 0.78f + 0.08f,
            ),
            minLuma = 0.24f,
            maxLuma = 0.62f,
            satBoost = 1.10f,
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

    private fun clampToAmbientAuraRange(
        rgb: FloatArray,
        minLuma: Float,
        maxLuma: Float,
        satBoost: Float,
    ): FloatArray {
        val avg = (rgb[0] + rgb[1] + rgb[2]) / 3f
        var r = (avg + (rgb[0] - avg) * satBoost).coerceIn(0f, 1f)
        var g = (avg + (rgb[1] - avg) * satBoost).coerceIn(0f, 1f)
        var b = (avg + (rgb[2] - avg) * satBoost).coerceIn(0f, 1f)

        val luma = (0.299f * r + 0.587f * g + 0.114f * b).coerceAtLeast(0.001f)
        val scale = when {
            luma < minLuma -> minLuma / luma
            luma > maxLuma -> maxLuma / luma
            else -> 1f
        }
        r = (r * scale).coerceIn(0.02f, 0.86f)
        g = (g * scale).coerceIn(0.02f, 0.86f)
        b = (b * scale).coerceIn(0.02f, 0.86f)
        return floatArrayOf(r, g, b)
    }
}
