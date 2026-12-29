package com.lifecamera.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 端侧 64×64 基准采样提取的 14 维归一化场景视觉特征向量（所有分量位于 [0f, 1f]）。
 */
data class SceneVisualFeatures(
    val upperBlueSkyRatio: Float = 0f,
    val lowerOceanCyanRatio: Float = 0f,
    val warmAmberRatio: Float = 0f,
    val darkNightRatio: Float = 0f,
    val localHighlightRatio: Float = 0f,
    val snowCloudWhiteRatio: Float = 0f,
    val emeraldFoliageRatio: Float = 0f,
    val auroraCyanVioletRatio: Float = 0f,
    val solarEclipseRingScore: Float = 0f,
    val upperLumaMean: Float = 0f,
    val lowerLumaMean: Float = 0f,
    val globalLumaMean: Float = 0f,
    val contrastStdDev: Float = 0f,
    val edgeGradientDensity: Float = 0f,
)

/**
 * 拍摄或导入时刻的相机与环境元信息。
 */
data class CaptureSceneMeta(
    val hourOfDay: Int = 12,
    val zoomRatio: Float = 1f,
    val filmStyleCode: String = "CLASSIC",
    val useFrontCamera: Boolean = false,
    val flashEnabled: Boolean = false,
)

/**
 * 4 项归一化摄影评分维度（所有分量位于 [0f, 1f]）：
 * - composition：构图与层次秩序
 * - lighting：光影反差与明暗层次
 * - mood：色彩情绪与氛围张力
 * - narrative：画面叙事与场景稀有度协同
 */
@Serializable
data class PhotoRatingDimensions(
    val composition: Float = 0f,
    val lighting: Float = 0f,
    val mood: Float = 0f,
    val narrative: Float = 0f,
)

/**
 * 后台 `decision` 评分模型落盘结果（仅以克制刻度与分级色标表达，不展示俗气数字打分或大星星）。
 */
@Serializable
data class PhotoRating(
    val rarityKey: String = PhotoRarity.COMMON.englishCode,
    val rateScore: Float = 0f,
    val dimensions: PhotoRatingDimensions = PhotoRatingDimensions(),
    val comment: String = "",
    val ratedAtMillis: Long = 0L,
) {
    fun resolvedRarity(): PhotoRarity = PhotoRarity.fromKey(rarityKey)
}

/**
 * 端侧轻量图像特征提取器（保持宽高比缩放采样 + EXIF 方向摆正，运行在 Dispatchers.Default，零外部模型依赖）。
 */
object ImageFeatureExtractor {
    private const val SAMPLE_SHORT_SIDE = 64
    private const val SAMPLE_MAX_LONG_SIDE = 128

    suspend fun extract(bitmap: Bitmap): SceneVisualFeatures = withContext(Dispatchers.Default) {
        val srcW = bitmap.width.coerceAtLeast(1)
        val srcH = bitmap.height.coerceAtLeast(1)
        val shortSide = min(srcW, srcH)
        val longSide = max(srcW, srcH)
        val scale = min(
            SAMPLE_SHORT_SIDE.toFloat() / shortSide.toFloat(),
            SAMPLE_MAX_LONG_SIDE.toFloat() / longSide.toFloat(),
        )
        val targetW = (srcW * scale).roundToInt().coerceIn(1, SAMPLE_MAX_LONG_SIDE)
        val targetH = (srcH * scale).roundToInt().coerceIn(1, SAMPLE_MAX_LONG_SIDE)

        val scaled = if (srcW == targetW && srcH == targetH) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        }
        val pixels = IntArray(targetW * targetH)
        scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (scaled !== bitmap) {
            scaled.recycle()
        }
        extractFromArgb(pixels, targetW, targetH)
    }

    suspend fun extractFromFile(file: File): SceneVisualFeatures? = withContext(Dispatchers.Default) {
        if (!file.exists()) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > 256 && bounds.outHeight / sampleSize > 256) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@withContext null
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

        val upright = applyExifOrientation(decoded, orientation)
        try {
            extract(upright)
        } finally {
            if (upright !== decoded) {
                upright.recycle()
            }
            decoded.recycle()
        }
    }

    private fun applyExifOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> {
                matrix.postRotate(90f)
                matrix.postScale(-1f, 1f)
            }
            ExifInterface.ORIENTATION_TRANSVERSE -> {
                matrix.postRotate(270f)
                matrix.postScale(-1f, 1f)
            }
            else -> return bitmap
        }
        return runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrDefault(bitmap)
    }

    fun extractFromArgb(pixels: IntArray, width: Int, height: Int): SceneVisualFeatures {
        val total = width * height
        if (total <= 0 || pixels.size < total) return SceneVisualFeatures()

        val luma = FloatArray(total)
        var upperBlueSky = 0
        var lowerOceanCyan = 0
        var warmAmber = 0
        var darkNight = 0
        var localHighlight = 0
        var snowCloudWhite = 0
        var emeraldFoliage = 0
        var auroraCyanViolet = 0

        var upperLumaSum = 0.0
        var lowerLumaSum = 0.0
        var globalLumaSum = 0.0
        var upperCount = 0
        var lowerCount = 0

        val cx = (width - 1) * 0.5f
        val cy = (height - 1) * 0.5f
        val cropHalfSide = min(width, height) * 0.5f
        val maxRadius = cropHalfSide.coerceAtLeast(1f)
        var centerDiskDark = 0
        var centerDiskTotal = 0
        var coronaRingBright = 0
        var coronaRingTotal = 0
        var outerSkyDark = 0
        var outerSkyTotal = 0

        val halfH = height / 2

        for (y in 0 until height) {
            val rowOffset = y * width
            val isUpper = y < halfH
            for (x in 0 until width) {
                val c = pixels[rowOffset + x]
                val r = ((c ushr 16) and 0xFF) / 255f
                val g = ((c ushr 8) and 0xFF) / 255f
                val b = (c and 0xFF) / 255f

                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val delta = maxC - minC
                val sat = if (maxC > 0.001f) delta / maxC else 0f
                val yLuma = 0.299f * r + 0.587f * g + 0.114f * b
                luma[rowOffset + x] = yLuma

                globalLumaSum += yLuma
                if (isUpper) {
                    upperLumaSum += yLuma
                    upperCount++
                } else {
                    lowerLumaSum += yLuma
                    lowerCount++
                }

                if (isUpper && b > r + 0.10f && b > g - 0.04f && b > 0.36f && sat > 0.18f) {
                    upperBlueSky++
                }
                if (!isUpper && b > r + 0.08f && g > r + 0.02f && yLuma in 0.15f..0.78f && sat > 0.16f) {
                    lowerOceanCyan++
                }
                if (r > g + 0.05f && g >= b - 0.02f && r > b + 0.12f && sat > 0.22f && yLuma > 0.18f) {
                    warmAmber++
                }
                if (yLuma < 0.22f) {
                    darkNight++
                }
                if (yLuma > 0.84f) {
                    localHighlight++
                }
                if (yLuma > 0.78f && sat < 0.16f) {
                    snowCloudWhite++
                }
                if (g > r + 0.06f && g > b + 0.06f && sat > 0.18f && yLuma in 0.14f..0.75f) {
                    emeraldFoliage++
                }
                val isAuroraGreen = g > r + 0.14f && b > r + 0.04f && g > 0.34f && sat > 0.28f
                val isAuroraViolet = r > g + 0.08f && b > g + 0.12f && b > 0.34f && sat > 0.26f
                if (isAuroraGreen || isAuroraViolet) {
                    auroraCyanViolet++
                }

                val dx = x - cx
                val dy = y - cy
                if (abs(dx) <= cropHalfSide && abs(dy) <= cropHalfSide) {
                    val rn = sqrt(dx * dx + dy * dy) / maxRadius
                    when {
                        rn <= 0.22f -> {
                            centerDiskTotal++
                            if (yLuma < 0.16f) centerDiskDark++
                        }
                        rn in 0.23f..0.38f -> {
                            coronaRingTotal++
                            if (yLuma > 0.72f) coronaRingBright++
                        }
                        rn >= 0.48f -> {
                            outerSkyTotal++
                            if (yLuma < 0.24f) outerSkyDark++
                        }
                    }
                }
            }
        }

        val globalMean = (globalLumaSum / total).toFloat()
        val upperMean = if (upperCount > 0) (upperLumaSum / upperCount).toFloat() else globalMean
        val lowerMean = if (lowerCount > 0) (lowerLumaSum / lowerCount).toFloat() else globalMean

        var varSum = 0.0
        for (i in 0 until total) {
            val d = luma[i] - globalMean
            varSum += d * d
        }
        val stdDev = sqrt(varSum / total).toFloat()
        val normStdDev = (stdDev / 0.30f).coerceIn(0f, 1f)

        var gradSum = 0.0
        var gradCount = 0
        for (y in 0 until height - 1) {
            val row = y * width
            val nextRow = (y + 1) * width
            for (x in 0 until width - 1) {
                val c0 = luma[row + x]
                val gx = abs(luma[row + x + 1] - c0)
                val gy = abs(luma[nextRow + x] - c0)
                gradSum += (gx + gy)
                gradCount++
            }
        }
        val meanGrad = if (gradCount > 0) (gradSum / gradCount).toFloat() else 0f
        val normEdgeDensity = (meanGrad / 0.22f).coerceIn(0f, 1f)

        val diskDarkRatio = if (centerDiskTotal > 0) centerDiskDark.toFloat() / centerDiskTotal else 0f
        val ringBrightRatio = if (coronaRingTotal > 0) coronaRingBright.toFloat() / coronaRingTotal else 0f
        val outerDarkRatio = if (outerSkyTotal > 0) outerSkyDark.toFloat() / outerSkyTotal else 0f
        val eclipseScore = (diskDarkRatio * ringBrightRatio * outerDarkRatio * 1.35f).coerceIn(0f, 1f)

        return SceneVisualFeatures(
            upperBlueSkyRatio = if (upperCount > 0) (upperBlueSky.toFloat() / upperCount).coerceIn(0f, 1f) else 0f,
            lowerOceanCyanRatio = if (lowerCount > 0) (lowerOceanCyan.toFloat() / lowerCount).coerceIn(0f, 1f) else 0f,
            warmAmberRatio = (warmAmber.toFloat() / total).coerceIn(0f, 1f),
            darkNightRatio = (darkNight.toFloat() / total).coerceIn(0f, 1f),
            localHighlightRatio = (localHighlight.toFloat() / total).coerceIn(0f, 1f),
            snowCloudWhiteRatio = (snowCloudWhite.toFloat() / total).coerceIn(0f, 1f),
            emeraldFoliageRatio = (emeraldFoliage.toFloat() / total).coerceIn(0f, 1f),
            auroraCyanVioletRatio = (auroraCyanViolet.toFloat() / total).coerceIn(0f, 1f),
            solarEclipseRingScore = eclipseScore,
            upperLumaMean = upperMean.coerceIn(0f, 1f),
            lowerLumaMean = lowerMean.coerceIn(0f, 1f),
            globalLumaMean = globalMean.coerceIn(0f, 1f),
            contrastStdDev = normStdDev,
            edgeGradientDensity = normEdgeDensity,
        )
    }
}

/**
 * 后台静默 `decision` 摄影评分引擎（`PhotoRatingEngine` / `rate` 机制）：
 * - 沿用既有 14 维视觉特征 + 多场景协同决策内核，升级为 4 维摄影美学评分（构图 / 光影 / 情绪 / 叙事）；
 * - 综合评分 `rateScore ∈ [0f, 1f]` 确定性映射到 7 级稀有度（`普通 / 高级 / 稀有 / 神器 / 史诗 / 传说 / 神话`）；
 * - 全程运行于后台协程（`Dispatchers.Default`），零阻塞前台显影与画廊交互。
 */
object PhotoRatingEngine {

    private fun sat(value: Float, target: Float): Float {
        if (target <= 0f) return 0f
        return (value / target).coerceIn(0f, 1f)
    }

    private fun bellPeak(value: Float, center: Float, halfWidth: Float): Float {
        if (halfWidth <= 0f) return 0f
        val d = abs(value - center) / halfWidth
        return (1f - d * d).coerceIn(0f, 1f)
    }

    suspend fun rateFromFile(
        file: File,
        meta: CaptureSceneMeta = CaptureSceneMeta(),
        ratedAtMillis: Long = System.currentTimeMillis(),
    ): PhotoRating = withContext(Dispatchers.Default) {
        val features = ImageFeatureExtractor.extractFromFile(file)
            ?: return@withContext PhotoRating(
                rarityKey = PhotoRarity.COMMON.englishCode,
                rateScore = 0.30f,
                dimensions = PhotoRatingDimensions(0.30f, 0.30f, 0.30f, 0.30f),
                comment = "安静日常的一格底片，留着刚刚好。",
                ratedAtMillis = ratedAtMillis,
            )
        rate(features = features, meta = meta, ratedAtMillis = ratedAtMillis)
    }

    suspend fun rate(
        bitmap: Bitmap,
        meta: CaptureSceneMeta = CaptureSceneMeta(),
        ratedAtMillis: Long = System.currentTimeMillis(),
    ): PhotoRating {
        val features = ImageFeatureExtractor.extract(bitmap)
        return rate(features = features, meta = meta, ratedAtMillis = ratedAtMillis)
    }

    /**
     * 核心 `decision` 模型摄影评分函数（纯 JVM 可单测）：
     * 输出构图 / 光影 / 情绪 / 叙事四项归一化分数、综合 `rateScore`、7 级 `PhotoRarity` 与现代活泼一句简评。
     */
    fun rate(
        features: SceneVisualFeatures,
        meta: CaptureSceneMeta = CaptureSceneMeta(),
        ratedAtMillis: Long = System.currentTimeMillis(),
    ): PhotoRating {
        val horizonSeparation = abs(features.upperLumaMean - features.lowerLumaMean)

        // 1. 构图（Composition）：边缘结构清晰度 + 上下层次分离 + 避免纯色平板或过噪杂乱
        val edgeSweetSpot = bellPeak(features.edgeGradientDensity, center = 0.56f, halfWidth = 0.52f)
        val structureBase = sat(features.edgeGradientDensity, 0.52f) * 0.42f +
            edgeSweetSpot * 0.24f +
            sat(horizonSeparation, 0.28f) * 0.24f +
            sat(features.contrastStdDev, 0.50f) * 0.10f
        val composition = structureBase.coerceIn(0.08f, 1f)

        // 2. 光影（Lighting）：动态对比度 + 曝光均衡度 + 暗夜高光张力
        val exposureBalance = bellPeak(features.globalLumaMean, center = 0.48f, halfWidth = 0.48f)
        val nightSparkSynergy = sat(features.darkNightRatio, 0.46f) * sat(features.localHighlightRatio, 0.08f)
        val lighting = (
            sat(features.contrastStdDev, 0.62f) * 0.44f +
                exposureBalance * 0.24f +
                sat(features.localHighlightRatio, 0.14f) * 0.14f +
                nightSparkSynergy * 0.26f +
                sat(horizonSeparation, 0.24f) * 0.10f
            ).coerceIn(0.08f, 1f)

        // 3. 情绪（Mood）：色温氛围 + 自然色谱层次 + 胶片风格加权
        val colorRichness = maxOf(
            sat(features.warmAmberRatio, 0.34f),
            sat(features.upperBlueSkyRatio, 0.42f),
            sat(features.lowerOceanCyanRatio, 0.36f),
            sat(features.emeraldFoliageRatio, 0.40f),
            sat(features.auroraCyanVioletRatio, 0.22f) * 1.15f,
            sat(features.snowCloudWhiteRatio, 0.42f) * 0.85f,
        ).coerceIn(0f, 1f)
        val dualColorHarmony = (
            sat(features.upperBlueSkyRatio, 0.32f) * sat(features.lowerOceanCyanRatio, 0.32f) +
                sat(features.warmAmberRatio, 0.24f) * sat(features.darkNightRatio, 0.40f) +
                sat(features.warmAmberRatio, 0.22f) * sat(features.snowCloudWhiteRatio, 0.24f) +
                sat(features.auroraCyanVioletRatio, 0.20f) * sat(features.darkNightRatio, 0.38f)
            ).coerceIn(0f, 1f)
        val filmStyleBoost = when (meta.filmStyleCode) {
            "B&W" -> if (features.contrastStdDev > 0.45f) 0.12f else 0.04f
            "WES", "FUJI" -> 0.06f
            else -> 0.02f
        }
        val mood = (
            colorRichness * 0.52f +
                dualColorHarmony * 0.34f +
                sat(features.contrastStdDev, 0.58f) * 0.12f +
                filmStyleBoost
            ).coerceIn(0.08f, 1f)

        // 4. 叙事（Narrative）：沿用多场景协同 decision 决策得分，捕捉高光奇观与瞬间故事感
        val sceneDecisionScore = evaluateSceneSynergy(features, meta)
        val narrative = (
            sceneDecisionScore * 0.68f +
                sat(features.contrastStdDev, 0.54f) * 0.16f +
                sat(features.edgeGradientDensity, 0.48f) * 0.16f
            ).coerceIn(0.08f, 1f)

        // 极简平淡/纯色墙面压制：防止无结构单色画面拿到虚高评级
        val flatPenalty = if (features.contrastStdDev < 0.08f && features.edgeGradientDensity < 0.10f) {
            0.36f
        } else {
            0f
        }

        // 综合评分（权重均衡，并保留奇观场景跃升至传说/神话的通道）
        val weighted = composition * 0.24f + lighting * 0.26f + mood * 0.24f + narrative * 0.26f
        val wonderBoost = when {
            features.solarEclipseRingScore >= 0.68f && features.darkNightRatio >= 0.45f -> 0.16f
            features.auroraCyanVioletRatio >= 0.20f && features.darkNightRatio >= 0.36f -> 0.12f
            sceneDecisionScore >= 0.84f -> 0.08f
            else -> 0f
        }
        val finalScore = (weighted + wonderBoost - flatPenalty).coerceIn(0.08f, 0.99f)
        val rarity = PhotoRarity.fromRateScore(finalScore)
        val dims = PhotoRatingDimensions(
            composition = composition,
            lighting = lighting,
            mood = mood,
            narrative = narrative,
        )
        val comment = buildCritique(rarity, dims)

        return PhotoRating(
            rarityKey = rarity.englishCode,
            rateScore = finalScore,
            dimensions = dims,
            comment = comment,
            ratedAtMillis = ratedAtMillis,
        )
    }

    /**
     * 既有场景 decision 决策内核升级版：评估画面具备的高辨识度自然奇观、光影时刻与生活叙事协同强度。
     */
    private fun evaluateSceneSynergy(f: SceneVisualFeatures, meta: CaptureSceneMeta): Float {
        val isSunsetHour = meta.hourOfDay in 17..20
        val isDawnHour = meta.hourOfDay in 4..8
        val isNightHour = meta.hourOfDay >= 20 || meta.hourOfDay <= 4

        val eclipse = sat(f.solarEclipseRingScore, 0.72f) * sat(f.darkNightRatio, 0.50f) * 1.00f
        val aurora = sat(f.auroraCyanVioletRatio, 0.22f) * sat(f.darkNightRatio, 0.38f) * 0.96f
        val alpenglow = sat(f.warmAmberRatio, 0.22f) * sat(f.snowCloudWhiteRatio, 0.20f) * sat(f.edgeGradientDensity, 0.40f) *
            (if (isDawnHour || isSunsetHour) 0.98f else 0.90f)
        val milkyWay = sat(f.darkNightRatio, 0.56f) * sat(f.localHighlightRatio, 0.05f) *
            (if (isNightHour) 0.90f else 0.82f)
        val oceanSky = sat(f.lowerOceanCyanRatio, 0.38f) * sat(f.upperBlueSkyRatio, 0.34f) * 0.86f
        val snowMountain = sat(f.snowCloudWhiteRatio, 0.32f) * sat(f.upperBlueSkyRatio, 0.32f) *
            sat(f.edgeGradientDensity, 0.48f) * 0.90f
        val rainyLamp = sat(f.darkNightRatio, 0.44f) * sat(f.warmAmberRatio, 0.16f) *
            (0.68f + sat(f.localHighlightRatio, 0.10f) * 0.20f)
        val sunsetGlow = sat(f.warmAmberRatio, 0.36f) *
            (0.62f + sat(abs(f.upperLumaMean - f.lowerLumaMean), 0.22f) * 0.26f)
        val streetContrast = sat(f.contrastStdDev, 0.58f) * sat(f.edgeGradientDensity, 0.50f) * 0.78f
        val forest = sat(f.emeraldFoliageRatio, 0.44f) * (0.58f + sat(f.edgeGradientDensity, 0.42f) * 0.20f)

        return maxOf(
            eclipse,
            aurora,
            alpenglow,
            milkyWay,
            oceanSky,
            snowMountain,
            rainyLamp,
            sunsetGlow,
            streetContrast,
            forest,
        ).coerceIn(0f, 1f)
    }

    private fun buildCritique(rarity: PhotoRarity, dims: PhotoRatingDimensions): String {
        val strongest = listOf(
            "composition" to dims.composition,
            "lighting" to dims.lighting,
            "mood" to dims.mood,
            "narrative" to dims.narrative,
        ).maxBy { it.second }.first

        return when (rarity) {
            PhotoRarity.MYTHIC -> "难得一遇的决定性瞬间，光影与情绪全线封神。"
            PhotoRarity.LEGENDARY -> when (strongest) {
                "lighting" -> "光线切得太准了，整张画面像自带电影滤镜。"
                "mood" -> "色彩氛围直接拉满，一眼就能记住这一秒。"
                else -> "构图和故事感双双在线，绝对值得放大珍藏。"
            }
            PhotoRarity.EPIC -> when (strongest) {
                "composition" -> "线条与留白收得很利落，质感相当高级。"
                "lighting" -> "明暗反差恰到好处，高光和暗部都很耐看。"
                else -> "画面情绪很有张力，氛围感稳稳拿捏。"
            }
            PhotoRarity.ARTIFACT -> when (strongest) {
                "narrative" -> "细节里藏着小故事，越看越有味道。"
                "mood" -> "色调干净克制，随手一拍也有画报感。"
                else -> "层次分明又通透，这一格底片很出彩。"
            }
            PhotoRarity.RARE -> when (strongest) {
                "lighting" -> "这束光抓得挺巧，画面立刻鲜活起来。"
                "composition" -> "取景干脆利落，主体一眼就跳出来了。"
                else -> "清爽耐看的一拍，色彩和节奏都很舒服。"
            }
            PhotoRarity.UNCOMMON -> "舒服自然的生活感，光影和色调都很讨喜。"
            PhotoRarity.COMMON -> "松弛日常的小片段，把此刻轻轻留下来。"
        }
    }
}
