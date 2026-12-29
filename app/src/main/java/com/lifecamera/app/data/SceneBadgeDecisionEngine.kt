package com.lifecamera.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    /** 上半画幅晴朗蓝天占比 */
    val upperBlueSkyRatio: Float = 0f,
    /** 下半画幅青蓝海面占比 */
    val lowerOceanCyanRatio: Float = 0f,
    /** 暖橙/焦糖/琥珀色调占比 */
    val warmAmberRatio: Float = 0f,
    /** 暗夜/深暗像素占比 */
    val darkNightRatio: Float = 0f,
    /** 局部高光点（灯火/星点/日冕亮环）占比 */
    val localHighlightRatio: Float = 0f,
    /** 雪白/云海高明度低饱和占比 */
    val snowCloudWhiteRatio: Float = 0f,
    /** 翠绿植被/林荫占比 */
    val emeraldFoliageRatio: Float = 0f,
    /** 极光青绿/紫罗兰色占比 */
    val auroraCyanVioletRatio: Float = 0f,
    /** 中心暗盘 + 外围亮环日全食得分 */
    val solarEclipseRingScore: Float = 0f,
    /** 上半画幅亮度均值 */
    val upperLumaMean: Float = 0f,
    /** 下半画幅亮度均值 */
    val lowerLumaMean: Float = 0f,
    /** 全局亮度均值 */
    val globalLumaMean: Float = 0f,
    /** 归一化亮度对比度标准差 */
    val contrastStdDev: Float = 0f,
    /** 归一化梯度边缘密度 */
    val edgeGradientDensity: Float = 0f,
)

/**
 * 拍摄时刻的相机硬件与环境元信息。
 */
data class CaptureSceneMeta(
    /** 拍摄小时（0..23） */
    val hourOfDay: Int = 12,
    /** 当前变焦倍率（0.5x..5x） */
    val zoomRatio: Float = 1f,
    /** 胶片风格编码（CLASSIC / WES / FUJI / B&W） */
    val filmStyleCode: String = "CLASSIC",
    /** 是否前置自拍镜头 */
    val useFrontCamera: Boolean = false,
    /** 是否开启闪光灯 */
    val flashEnabled: Boolean = false,
)

/**
 * 场景徽章决策结果：
 * - [NoMatch]：未达对应稀有度门槛（宁缺毋滥，纯摄影装裱上墙）
 * - [FirstUnlock]：首次命中未拥有场景 → 写入解锁记录并触发同构分色获取仪式
 * - [AlreadyOwned]：命中已拥有场景 → 静默关联场景徽章，不重复播放仪式
 */
sealed interface SceneDecisionResult {
    data object NoMatch : SceneDecisionResult

    data class FirstUnlock(
        val scene: MomentDefinition,
        val rarity: BadgeRarity,
        val confidence: Float,
    ) : SceneDecisionResult

    data class AlreadyOwned(
        val scene: MomentDefinition,
        val rarity: BadgeRarity,
        val confidence: Float,
    ) : SceneDecisionResult
}

/**
 * 端侧轻量图像特征提取器（保持宽高比缩放采样 + EXIF 方向摆正，运行在 Dispatchers.Default，零外部模型依赖）。
 */
object ImageFeatureExtractor {
    private const val SAMPLE_SHORT_SIDE = 64
    private const val SAMPLE_MAX_LONG_SIDE = 128

    /**
     * 按原始宽高比缩放至短边 64px（长边上限 128px），杜绝 4:3/16:9 画面拉伸导致日全食圆环变形。
     */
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

    /**
     * 读取 JPEG EXIF 方向标签并先通过 Matrix.postRotate 摆正后再缩放采样，杜绝竖拍上下半幅特征错位 90°。
     */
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

    /**
     * 根据 EXIF 方向角通过 Matrix 摆正位图（含 90°/180°/270° 旋转及镜像方向）。
     */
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

    /**
     * 纯 JVM 可测试的 ARGB 像素阵列 14 维视觉特征计算核心。
     * 日全食径向检测按中心正方形裁切（center-crop）计算径向距离，避免 4:3/16:9 画面拉伸成椭圆。
     */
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

        // 日全食中心正方形裁切（center-crop）径向统计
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

                // 1. 上蓝天：偏蓝高明度
                if (isUpper && b > r + 0.10f && b > g - 0.04f && b > 0.36f && sat > 0.18f) {
                    upperBlueSky++
                }

                // 2. 下青蓝海面：青/蓝为主且饱和度适中
                if (!isUpper && b > r + 0.08f && g > r + 0.02f && yLuma in 0.15f..0.78f && sat > 0.16f) {
                    lowerOceanCyan++
                }

                // 3. 暖橙焦糖：红>绿>蓝且具暖色饱和度
                if (r > g + 0.05f && g >= b - 0.02f && r > b + 0.12f && sat > 0.22f && yLuma > 0.18f) {
                    warmAmber++
                }

                // 4. 暗夜像素
                if (yLuma < 0.22f) {
                    darkNight++
                }

                // 5. 局部高光点
                if (yLuma > 0.84f) {
                    localHighlight++
                }

                // 6. 雪白/云海：高明度低饱和
                if (yLuma > 0.78f && sat < 0.16f) {
                    snowCloudWhite++
                }

                // 7. 翠绿植被
                if (g > r + 0.06f && g > b + 0.06f && sat > 0.18f && yLuma in 0.14f..0.75f) {
                    emeraldFoliage++
                }

                // 8. 极光青绿/紫罗兰（夜色中的青绿或紫罗兰辉光）
                val isAuroraGreen = g > r + 0.14f && b > r + 0.04f && g > 0.34f && sat > 0.28f
                val isAuroraViolet = r > g + 0.08f && b > g + 0.12f && b > 0.34f && sat > 0.26f
                if (isAuroraGreen || isAuroraViolet) {
                    auroraCyanViolet++
                }

                // 9. 日全食径向分布（仅统计中心正方形裁切区：内盘 0..0.22R 极暗、日冕环 0.23..0.38R 极亮、外天幕 >=0.48R 暗）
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

        // 亮度对比度标准差（归一化：0.30 标准差映射至 1.0）
        var varSum = 0.0
        for (i in 0 until total) {
            val d = luma[i] - globalMean
            varSum += d * d
        }
        val stdDev = sqrt(varSum / total).toFloat()
        val normStdDev = (stdDev / 0.30f).coerceIn(0f, 1f)

        // 梯度边缘密度（相邻像素亮度差分均值）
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

        // 日全食得分：三区域同时满足时趋近 1.0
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
 * 端侧场景徽章决策引擎（饱和归一化 + 复合协同项 + 高稀有度优先 + 宁缺毋滥铁律）：
 * - 随手拍纯色墙面、平淡桌面或无结构噪声画面严格返回 [SceneDecisionResult.NoMatch]
 * - 所有通过各自 `minTriggerScore` 的候选场景，按「高稀有度优先 → 同级优先未解锁 → 高分优先」胜出
 * - 区分 [SceneDecisionResult.FirstUnlock] 与 [SceneDecisionResult.AlreadyOwned]
 */
object SceneBadgeDecisionEngine {

    /**
     * 饱和归一化：将真实物理像素占比映射至 [0f, 1f]，解决互斥像素占比线性相加导致高稀有度数学不可达问题。
     */
    private fun sat(value: Float, target: Float): Float {
        if (target <= 0f) return 0f
        return (value / target).coerceIn(0f, 1f)
    }

    suspend fun evaluate(
        bitmap: Bitmap,
        meta: CaptureSceneMeta,
        scenes: List<MomentDefinition>,
        unlockedIds: Set<String>,
    ): SceneDecisionResult {
        val features = ImageFeatureExtractor.extract(bitmap)
        return evaluate(features, meta, scenes, unlockedIds)
    }

    fun evaluate(
        features: SceneVisualFeatures,
        meta: CaptureSceneMeta,
        scenes: List<MomentDefinition>,
        unlockedIds: Set<String>,
    ): SceneDecisionResult {
        if (scenes.isEmpty()) return SceneDecisionResult.NoMatch

        // 宁缺毋滥基础守门：极低对比度且极低边缘密度的纯色/平淡画面直接拒颁
        if (features.contrastStdDev < 0.08f && features.edgeGradientDensity < 0.10f) {
            return SceneDecisionResult.NoMatch
        }

        // 无显著色彩与明暗语义结构的纯灰噪声守门
        val maxChromaticCue = maxOf(
            features.upperBlueSkyRatio,
            features.lowerOceanCyanRatio,
            features.warmAmberRatio,
            features.darkNightRatio,
            features.snowCloudWhiteRatio,
            features.emeraldFoliageRatio,
            features.auroraCyanVioletRatio,
            features.solarEclipseRingScore,
        )
        if (maxChromaticCue < 0.18f && features.localHighlightRatio < 0.08f) {
            return SceneDecisionResult.NoMatch
        }

        // 评选策略：所有过线候选中，按「高稀有度优先 → 同级优先未解锁 → 高分优先」胜出
        var bestScene: MomentDefinition? = null
        var bestRarity: BadgeRarity = BadgeRarity.COMMON
        var bestUnlocked = true
        var bestScore = 0f

        for (scene in scenes) {
            val rarity = scene.resolvedRarity()
            val score = scoreScene(scene.id, features, meta)
            if (score < rarity.minTriggerScore) continue

            val isAlreadyUnlocked = scene.id in unlockedIds
            val isBetter = when {
                bestScene == null -> true
                rarity.ordinal != bestRarity.ordinal -> rarity.ordinal > bestRarity.ordinal
                isAlreadyUnlocked != bestUnlocked -> !isAlreadyUnlocked
                else -> score > bestScore
            }
            if (isBetter) {
                bestScene = scene
                bestRarity = rarity
                bestUnlocked = isAlreadyUnlocked
                bestScore = score
            }
        }

        val winner = bestScene ?: return SceneDecisionResult.NoMatch
        return if (bestUnlocked) {
            SceneDecisionResult.AlreadyOwned(
                scene = winner,
                rarity = bestRarity,
                confidence = bestScore.coerceIn(0f, 1f),
            )
        } else {
            SceneDecisionResult.FirstUnlock(
                scene = winner,
                rarity = bestRarity,
                confidence = bestScore.coerceIn(0f, 1f),
            )
        }
    }

    /**
     * 为 21 枚纯生活/旅途/自然奇观场景计算匹配得分：
     * 使用饱和归一化 `sat(x, target)` 与复合协同项，保证真实典型画面稳定过线，同时维持严格冲突惩罚。
     */
    internal fun scoreScene(
        sceneId: String,
        f: SceneVisualFeatures,
        meta: CaptureSceneMeta,
    ): Float {
        val isDaytime = meta.hourOfDay in 7..17
        val isMorning = meta.hourOfDay in 5..10
        val isAfternoon = meta.hourOfDay in 12..17
        val isSunsetHour = meta.hourOfDay in 17..20
        val isDawnHour = meta.hourOfDay in 4..8
        val isNightHour = meta.hourOfDay >= 20 || meta.hourOfDay <= 4

        // 通用冲突惩罚项
        val brightDayNightPenalty = if (f.upperLumaMean > 0.52f && f.darkNightRatio < 0.18f) 0.48f else 0f
        val warmIndoorSkyPenalty = if (f.warmAmberRatio > 0.34f && f.upperBlueSkyRatio < 0.12f) 0.42f else 0f
        val darkNightDayPenalty = if (f.darkNightRatio > 0.52f && f.globalLumaMean < 0.25f) 0.40f else 0f

        val raw = when (sceneId) {
            // ================= 普通（COMMON >= 0.62） =================
            "scene_morning_coffee" -> {
                val warmCue = sat(f.warmAmberRatio, 0.36f)
                val base = warmCue * 0.46f +
                    (1f - f.darkNightRatio) * 0.18f +
                    sat(f.contrastStdDev, 0.50f) * 0.18f +
                    sat(f.edgeGradientDensity, 0.42f) * 0.12f +
                    if (isMorning) 0.12f else 0f
                val penalty = if (f.upperBlueSkyRatio > 0.38f || f.darkNightRatio > 0.45f || f.warmAmberRatio < 0.14f) 0.36f else 0f
                base - penalty
            }

            "scene_street_light_shadow" -> {
                val base = sat(f.contrastStdDev, 0.60f) * 0.44f +
                    sat(f.edgeGradientDensity, 0.52f) * 0.34f +
                    (if (f.globalLumaMean in 0.26f..0.74f) 0.16f else 0.04f) +
                    if (meta.filmStyleCode == "B&W") 0.10f else 0f
                val natureConflict = if (
                    f.upperBlueSkyRatio > 0.35f ||
                    f.snowCloudWhiteRatio > 0.42f ||
                    f.emeraldFoliageRatio > 0.35f ||
                    f.lowerOceanCyanRatio > 0.35f
                ) 0.34f else 0f
                val penalty = natureConflict +
                    if (f.contrastStdDev < 0.35f || f.edgeGradientDensity < 0.30f) 0.38f else 0f
                base - penalty
            }

            "scene_warm_table" -> {
                val warmCue = sat(f.warmAmberRatio, 0.42f)
                val base = warmCue * 0.52f +
                    sat(f.localHighlightRatio, 0.16f) * 0.14f +
                    sat(f.contrastStdDev, 0.52f) * 0.18f +
                    sat(f.edgeGradientDensity, 0.40f) * 0.12f +
                    if (meta.hourOfDay in 17..22) 0.08f else 0f
                val penalty = if (f.upperBlueSkyRatio > 0.25f || f.emeraldFoliageRatio > 0.30f || f.warmAmberRatio < 0.18f) 0.36f else 0f
                base - penalty
            }

            "scene_sweet_afternoon" -> {
                val synergy = sat(f.warmAmberRatio, 0.26f) * sat(f.snowCloudWhiteRatio, 0.26f)
                val base = synergy * 0.46f +
                    sat(f.globalLumaMean, 0.65f) * 0.24f +
                    sat(f.edgeGradientDensity, 0.42f) * 0.18f +
                    if (isAfternoon) 0.12f else 0f
                val penalty = darkNightDayPenalty +
                    if (f.upperBlueSkyRatio > 0.35f || f.warmAmberRatio < 0.10f) 0.32f else 0f
                base - penalty
            }

            // ================= 高级（UNCOMMON >= 0.66） =================
            "scene_rainy_night_lamp" -> {
                // 复合协同：暗夜 × 暖灯 + 局部高光灯晕
                val darkWarmSynergy = sat(f.darkNightRatio, 0.46f) * sat(f.warmAmberRatio, 0.16f)
                val base = darkWarmSynergy * 0.44f +
                    sat(f.localHighlightRatio, 0.10f) * 0.24f +
                    sat(f.contrastStdDev, 0.50f) * 0.18f +
                    sat(f.darkNightRatio, 0.50f) * 0.10f +
                    if (isNightHour) 0.08f else 0f
                val penalty = brightDayNightPenalty +
                    if (f.auroraCyanVioletRatio > 0.20f || f.warmAmberRatio < 0.08f || f.darkNightRatio < 0.30f) 0.34f else 0f
                base - penalty
            }

            "scene_sunset_afterglow" -> {
                val warmCue = sat(f.warmAmberRatio, 0.40f)
                val horizonGrad = sat((f.upperLumaMean - f.lowerLumaMean).coerceIn(0f, 1f), 0.22f)
                val base = warmCue * 0.48f +
                    horizonGrad * 0.26f +
                    sat(f.contrastStdDev, 0.52f) * 0.16f +
                    if (isSunsetHour) 0.12f else 0f
                val penalty = darkNightDayPenalty +
                    if (f.lowerOceanCyanRatio > 0.42f || f.warmAmberRatio < 0.20f) 0.26f else 0f
                base - penalty
            }

            "scene_gallery_pavilion" -> {
                val cleanWall = sat(f.snowCloudWhiteRatio, 0.42f)
                val base = cleanWall * 0.38f +
                    sat(f.edgeGradientDensity, 0.45f) * 0.28f +
                    sat(f.globalLumaMean, 0.68f) * 0.18f +
                    (1f - sat(f.warmAmberRatio, 0.40f)) * 0.14f
                val penalty = darkNightDayPenalty +
                    if (f.upperBlueSkyRatio > 0.25f || f.emeraldFoliageRatio > 0.25f || f.snowCloudWhiteRatio < 0.22f) 0.36f else 0f
                base - penalty
            }

            "scene_friends_gathering" -> {
                val base = sat(f.warmAmberRatio, 0.34f) * 0.38f +
                    sat(f.contrastStdDev, 0.52f) * 0.20f +
                    sat(f.edgeGradientDensity, 0.46f) * 0.18f +
                    (if (meta.useFrontCamera) 0.18f else 0f) +
                    (if (meta.flashEnabled) 0.12f else 0f)
                val penalty = if (f.upperBlueSkyRatio > 0.35f || f.darkNightRatio > 0.65f || f.warmAmberRatio < 0.14f) 0.34f else 0f
                base - penalty
            }

            // ================= 稀有（RARE >= 0.70） =================
            "scene_flight_window" -> {
                // 坐飞机：高空澄澈上蓝天 × 云毯白 + 舷窗对比度
                val skyCloudSynergy = sat(f.upperBlueSkyRatio, 0.52f) * sat(f.snowCloudWhiteRatio, 0.36f)
                val base = skyCloudSynergy * 0.56f +
                    sat(f.upperBlueSkyRatio, 0.55f) * 0.16f +
                    sat(f.upperLumaMean, 0.62f) * 0.12f +
                    sat(f.contrastStdDev, 0.40f) * 0.12f +
                    (if (isDaytime || isDawnHour || isSunsetHour) 0.06f else 0f)
                val mountainEdgeConflict = if (f.edgeGradientDensity > 0.52f && f.snowCloudWhiteRatio > 0.34f) 0.24f else 0f
                val penalty = warmIndoorSkyPenalty + darkNightDayPenalty +
                    mountainEdgeConflict +
                    if (f.emeraldFoliageRatio > 0.22f || f.lowerOceanCyanRatio > 0.38f) 0.30f else 0f
                base - penalty
            }

            "scene_ocean_tide" -> {
                val skySeaSynergy = sat(f.lowerOceanCyanRatio, 0.42f) * sat(f.upperBlueSkyRatio, 0.36f)
                val base = skySeaSynergy * 0.52f +
                    sat(f.lowerOceanCyanRatio, 0.45f) * 0.24f +
                    sat(f.snowCloudWhiteRatio, 0.20f) * 0.10f +
                    sat(f.contrastStdDev, 0.45f) * 0.14f
                val penalty = warmIndoorSkyPenalty + darkNightDayPenalty +
                    if (f.emeraldFoliageRatio > 0.30f || f.lowerOceanCyanRatio < 0.20f) 0.30f else 0f
                base - penalty
            }

            "scene_highspeed_rail" -> {
                val base = sat(f.edgeGradientDensity, 0.52f) * 0.38f +
                    sat(f.upperBlueSkyRatio, 0.32f) * 0.24f +
                    sat(f.contrastStdDev, 0.52f) * 0.24f +
                    (if (meta.zoomRatio >= 1.5f) 0.12f else 0.05f)
                val penalty = darkNightDayPenalty +
                    if (f.snowCloudWhiteRatio > 0.42f || f.emeraldFoliageRatio > 0.42f || f.edgeGradientDensity < 0.32f) 0.30f else 0f
                base - penalty
            }

            "scene_forest_trail" -> {
                val base = sat(f.emeraldFoliageRatio, 0.46f) * 0.56f +
                    sat(f.edgeGradientDensity, 0.46f) * 0.22f +
                    sat(f.contrastStdDev, 0.48f) * 0.16f +
                    (if (meta.filmStyleCode == "FUJI") 0.08f else 0f)
                val penalty = darkNightDayPenalty + warmIndoorSkyPenalty +
                    if (f.emeraldFoliageRatio < 0.24f) 0.35f else 0f
                base - penalty
            }

            // ================= 神器（ARTIFACT >= 0.74） =================
            "scene_snow_mountain" -> {
                // 晴天看雪山：高海拔雪峰 × 澄澈蓝天 + 锐利山脊梯度边缘
                val alpineSynergy = sat(f.snowCloudWhiteRatio, 0.34f) * sat(f.upperBlueSkyRatio, 0.34f)
                val base = alpineSynergy * 0.46f +
                    sat(f.edgeGradientDensity, 0.52f) * 0.30f +
                    sat(f.contrastStdDev, 0.55f) * 0.20f
                val penalty = warmIndoorSkyPenalty + darkNightDayPenalty +
                    if (f.edgeGradientDensity < 0.36f || f.snowCloudWhiteRatio < 0.22f || f.upperBlueSkyRatio < 0.20f) 0.34f else 0f
                base - penalty
            }

            "scene_cloud_sea_dawn" -> {
                // 云海日出：晨光暖金 × 云海白毯复合协同
                val dawnCloudSynergy = sat(f.warmAmberRatio, 0.24f) * sat(f.snowCloudWhiteRatio, 0.26f)
                val base = dawnCloudSynergy * 0.54f +
                    sat(f.upperLumaMean, 0.58f) * 0.18f +
                    sat(f.contrastStdDev, 0.44f) * 0.16f +
                    if (isDawnHour) 0.14f else 0.04f
                val penalty = darkNightDayPenalty +
                    if (f.warmAmberRatio < 0.12f || f.snowCloudWhiteRatio < 0.18f || f.edgeGradientDensity > 0.56f) 0.34f else 0f
                base - penalty
            }

            "scene_midnight_transit" -> {
                // 深夜远行：深暗夜色 × 线性灯轨高光 + 城市几何边缘
                val nightRailSynergy = sat(f.darkNightRatio, 0.50f) * sat(f.localHighlightRatio, 0.08f)
                val base = nightRailSynergy * 0.44f +
                    sat(f.edgeGradientDensity, 0.48f) * 0.28f +
                    sat(f.contrastStdDev, 0.52f) * 0.16f +
                    if (isNightHour) 0.12f else 0f
                val penalty = brightDayNightPenalty +
                    if (f.auroraCyanVioletRatio > 0.20f || f.solarEclipseRingScore > 0.45f || f.edgeGradientDensity < 0.34f) 0.34f else 0f
                base - penalty
            }

            // ================= 史诗（EPIC >= 0.78） =================
            "scene_night_voyage" -> {
                // 跨海夜航：深暗夜空 × 青蓝夜海 + 远处灯塔微光
                val nightSeaSynergy = sat(f.darkNightRatio, 0.44f) * sat(f.lowerOceanCyanRatio, 0.24f)
                val base = nightSeaSynergy * 0.54f +
                    sat(f.localHighlightRatio, 0.06f) * 0.20f +
                    sat(f.contrastStdDev, 0.46f) * 0.16f +
                    if (isNightHour) 0.12f else 0f
                val penalty = brightDayNightPenalty + warmIndoorSkyPenalty +
                    if (f.darkNightRatio < 0.32f || f.lowerOceanCyanRatio < 0.14f) 0.38f else 0f
                base - penalty
            }

            "scene_desert_milkyway" -> {
                // 沙漠星河：暗夜天幕 × 璀璨星点协同 + 低垂暖金沙脊（严格与高密度城市街灯区分）
                val starNightSynergy = sat(f.darkNightRatio, 0.58f) * sat(f.localHighlightRatio, 0.045f)
                val base = starNightSynergy * 0.56f +
                    sat(f.warmAmberRatio, 0.10f) * 0.18f +
                    sat(f.contrastStdDev, 0.45f) * 0.16f +
                    if (isNightHour) 0.12f else 0f
                val urbanLampConflict = if (f.warmAmberRatio > 0.24f || f.localHighlightRatio > 0.18f) 0.34f else 0f
                val penalty = brightDayNightPenalty + urbanLampConflict +
                    if (
                        f.darkNightRatio < 0.46f ||
                        f.localHighlightRatio < 0.025f ||
                        f.upperLumaMean > 0.26f ||
                        f.auroraCyanVioletRatio > 0.18f ||
                        f.solarEclipseRingScore > 0.45f
                    ) 0.38f else 0f
                base - penalty
            }

            "scene_ancient_eaves" -> {
                // 古建飞檐：晴空蓝天 × 朱红暖瓦 × 飞檐锐利几何轮廓三元协同
                val eavesSynergy = sat(f.upperBlueSkyRatio, 0.28f) *
                    sat(f.warmAmberRatio, 0.22f) *
                    sat(f.edgeGradientDensity, 0.44f)
                val base = eavesSynergy * 0.62f +
                    sat(f.edgeGradientDensity, 0.50f) * 0.20f +
                    sat(f.contrastStdDev, 0.52f) * 0.18f
                val penalty = darkNightDayPenalty +
                    if (f.edgeGradientDensity < 0.38f || f.upperBlueSkyRatio < 0.18f || f.warmAmberRatio < 0.14f) 0.38f else 0f
                base - penalty
            }

            // ================= 传说（LEGENDARY >= 0.83） =================
            "scene_aurora_dome" -> {
                // 遇见极光：极光青绿/紫罗兰 × 深暗极地夜空复合协同
                val auroraNightSynergy = sat(f.auroraCyanVioletRatio, 0.22f) * sat(f.darkNightRatio, 0.38f)
                val base = auroraNightSynergy * 0.64f +
                    sat(f.auroraCyanVioletRatio, 0.26f) * 0.18f +
                    sat(f.contrastStdDev, 0.44f) * 0.12f +
                    if (isNightHour) 0.08f else 0f
                val penalty = brightDayNightPenalty +
                    if (f.auroraCyanVioletRatio < 0.16f || f.darkNightRatio < 0.28f) 0.42f else 0f
                base - penalty
            }

            "scene_summit_alpenglow" -> {
                // 日照金山：暖金霞光 × 雪白峰峦 × 锐利山脊三元协同
                val alpenglowSynergy = sat(f.warmAmberRatio, 0.24f) *
                    sat(f.snowCloudWhiteRatio, 0.20f) *
                    sat(f.edgeGradientDensity, 0.42f)
                val base = alpenglowSynergy * 0.64f +
                    sat(f.contrastStdDev, 0.54f) * 0.18f +
                    sat(f.edgeGradientDensity, 0.50f) * 0.10f +
                    if (isDawnHour || isSunsetHour) 0.10f else 0f
                val penalty = darkNightDayPenalty +
                    if (f.edgeGradientDensity < 0.36f || f.snowCloudWhiteRatio < 0.16f || f.warmAmberRatio < 0.14f) 0.40f else 0f
                base - penalty
            }

            // ================= 神话（MYTHIC >= 0.88） =================
            "scene_total_solar_eclipse" -> {
                // 遇见日全食：极高中心暗盘+日冕亮环得分 × 深暗天幕协同 + 强烈明暗反差
                val eclipseSynergy = sat(f.solarEclipseRingScore, 0.78f) * sat(f.darkNightRatio, 0.55f)
                val base = eclipseSynergy * 0.66f +
                    sat(f.localHighlightRatio, 0.06f) * 0.18f +
                    sat(f.contrastStdDev, 0.55f) * 0.16f
                val penalty = brightDayNightPenalty +
                    if (f.solarEclipseRingScore < 0.62f || f.darkNightRatio < 0.42f) 0.48f else 0f
                base - penalty
            }

            else -> 0f
        }

        return raw.coerceIn(0f, 1f)
    }
}
