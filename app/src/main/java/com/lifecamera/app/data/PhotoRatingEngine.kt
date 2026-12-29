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
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * 端侧降采样提取的 14 维归一化场景视觉特征向量（所有分量位于 [0f, 1f]）。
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
 * 拍摄或导入时刻的相机与环境元信息（所有新增字段均带默认值以保持向后兼容）。
 */
data class CaptureSceneMeta(
    val hourOfDay: Int = 12,
    val zoomRatio: Float = 1f,
    val filmStyleCode: String = "CLASSIC",
    val useFrontCamera: Boolean = false,
    val flashEnabled: Boolean = false,
    val isDualCamera: Boolean = false,
    val focalLengthMm: Int = 35,
    val apertureFNumber: Float = 0f,
)

/**
 * 4 项归一化摄影评分维度（所有分量位于 [0f, 1f]）：
 * - composition：构图与层次秩序
 * - lighting：光影反差与明暗层次
 * - mood：色彩情绪与氛围张力
 * - narrative：画面叙事与拍摄工艺协同
 */
@Serializable
data class PhotoRatingDimensions(
    val composition: Float = 0f,
    val lighting: Float = 0f,
    val mood: Float = 0f,
    val narrative: Float = 0f,
)

/**
 * 后台 `decision` 评分模型落盘结果（仅以克制 7 段刻度与一句策展短评表达，绝不出现百分制分数）。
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
 * 多维摄影视觉特征主焦点轴（用于驱动策展短评精准呼应照片真实视觉亮点）。
 */
enum class PhotoVisualFocusAxis {
    LIGHTING,
    COLOR,
    COMPOSITION,
    ACUTANCE,
    DUAL_CAMERA,
}

/**
 * 纯 Kotlin 可直接单元测试的多维摄影光学与构图视觉指标（全部归一化至 `0f..1f`）：
 * - [ruleOfThirdsFocus]：三分法交叉点与九宫格能量集中度（主体引导与留白呼吸感）
 * - [tonalDynamicRange]：亮度 5%–95% 有效动态跨度 + 死黑/过曝钳制惩罚
 * - [colorHarmony]：12 色相环互补/邻近和谐度 + 低脏度纯净饱和度曲线
 * - [microContrastAcutance]：3×3 拉普拉斯/Sobel 梯度微反差与主体清晰度
 * - [lightingMood]：方向性明暗光影张力与冷暖氛围对比
 */
data class PhotoVisualMetrics(
    val ruleOfThirdsFocus: Float = 0f,
    val tonalDynamicRange: Float = 0f,
    val colorHarmony: Float = 0f,
    val microContrastAcutance: Float = 0f,
    val lightingMood: Float = 0f,
    val clippedBlackRatio: Float = 0f,
    val clippedWhiteRatio: Float = 0f,
    val pixelFingerprint: Int = 0,
)

/**
 * 纯 Kotlin 多维摄影视觉决策模型 v2（对标 Glass / Mubi / Darkroom / Apple Photos 视觉美学）：
 * - 从降采样像素数组（上限 `96×96`，零 OOM）确定性计算 5 维摄影光学/构图指标；
 * - 经加权非线性决策曲线稳定映射至 7 级稀有度（`普通`..`神话`）；
 * - 按「主视觉特征 × 7 级稀有度」确定性生成清脆、年轻、有画面感的一句话中文策展短评（12~26 字），
 *   并内置运行时禁用词守卫，100% 杜绝百分制打分、首次类表达与老气古风词。
 */
object PhotoDecisionModel {

    /** 端侧视觉分析最大采样边长（96×96 仅约 36KB，严格防 OOM）。 */
    const val MAX_ANALYSIS_DIMENSION: Int = 96

    /** 策展短评建议长度区间（含中文标点）。 */
    const val CRITIQUE_MIN_LENGTH: Int = 12
    const val CRITIQUE_MAX_LENGTH: Int = 26

    /**
     * 运行时禁用词守卫表（使用 Unicode 转义避免在生产源码中残留禁用字面量）。
     */
    private val FORBIDDEN_CRITIQUE_PATTERNS: List<String> = listOf(
        "\u002F100", // 百分制分母
        "\u7B2C\u4E00\u6B21", // 首次类
        "\u521D\u6B21",
        "\u9996\u6B21",
        "\u5C81\u6708", // 老气古风词
        "\u4EBA\u95F4\u70DF\u706B",
        "\u5149\u9634",
        "\u4E4C\u4E1D\u680F",
        "\u5BA3\u7EB8",
        "\u85CF\u5370",
        "\u53E4\u97F5",
        "\u6CA7\u6851",
        "\u6731\u7802",
        "\u8DCB\u6587",
        "\u5C55\u7B7E",
        "\u5165\u9986",
        "\u5408\u5323",
        "\u5FBD\u7AE0\u5323",
        "\u5F85\u53D1\u6398",
        "\u62FE\u5149",
        "\u58A8\u97F5",
        "\u94A4\u5370",
        "\u96C5\u9274",
        "\u56FE\u9274",
    )

    private const val FALLBACK_CLEAN_CRITIQUE = "光影和节奏都挺舒服，随手一拍也很耐看。"

    /**
     * 灵动年轻中文策展评语库（按 7 级稀有度 × 5 大主视觉特征轴结构化组织，每句严格 12~26 字）。
     */
    private val CURATORIAL_CRITIQUE_BANK: Map<PhotoRarity, Map<PhotoVisualFocusAxis, List<String>>> = mapOf(
        PhotoRarity.MYTHIC to mapOf(
            PhotoVisualFocusAxis.LIGHTING to listOf(
                "逆光把边缘镀出一点金，空气都透亮起来。",
                "这束光像电影开场，连阴影都在替你讲故事。",
                "高光通透暗部深邃，这一秒的光影直接封神。",
            ),
            PhotoVisualFocusAxis.COLOR to listOf(
                "冷暖撞色刚刚好，随手一按就是电影截帧。",
                "色彩情绪清透又高级，像把黄昏装进了画框。",
                "色调拿捏得太准了，自带胶片画报的高级质感。",
            ),
            PhotoVisualFocusAxis.COMPOSITION to listOf(
                "主体稳稳落在黄金呼吸点，整张画面太高级。",
                "线条和留白收得干脆利落，眼神一秒就被吸住。",
                "构图张力拉到最满，像早早排练好的决定性瞬间。",
            ),
            PhotoVisualFocusAxis.ACUTANCE to listOf(
                "焦点利落得像刀锋，氛围感直接拉满。",
                "质感清透又立体，连空气里的细节都在发光。",
                "微反差干净得挑不出毛病，越放大越惊艳。",
            ),
            PhotoVisualFocusAxis.DUAL_CAMERA to listOf(
                "双重视角刚好撞出火花，这一秒值得反复回看。",
                "主副画面情绪同频，两个瞬间拼成了名场面。",
                "前后镜头一唱一和，把现场感封存得太绝了。",
            ),
        ),
        PhotoRarity.LEGENDARY to mapOf(
            PhotoVisualFocusAxis.LIGHTING to listOf(
                "光线切得又准又脆，整张图自带电影滤镜。",
                "明暗过渡丝滑又克制，亮部暗部都很有戏。",
                "抓到一束会呼吸的好光，画面瞬间活过来了。",
            ),
            PhotoVisualFocusAxis.COLOR to listOf(
                "色彩和谐得像精心调过色，一眼就记住这一秒。",
                "低饱和里藏着情绪张力，色调干净又耐看。",
                "冷暖层次刚好呼应，随手拍出了杂志封面感。",
            ),
            PhotoVisualFocusAxis.COMPOSITION to listOf(
                "三分焦点踩得很准，留白让整个画面喘过气来。",
                "几何线条收得干净利落，主次一眼就分明。",
                "取景克制又有张力，放大看每一寸都稳稳在线。",
            ),
            PhotoVisualFocusAxis.ACUTANCE to listOf(
                "主体清晰得像切开空气，立体质感非常抓人。",
                "细节经得起慢慢细看，清晰度和氛围双双在线。",
                "焦点落点干脆利落，成片透着一股利索的高级感。",
            ),
            PhotoVisualFocusAxis.DUAL_CAMERA to listOf(
                "前后同框自带反差萌，把这一刻的快乐双倍留住。",
                "双摄构图接得很自然，现场和表情同时满分。",
                "一边是风景一边是你，这格双重视角太有梗了。",
            ),
        ),
        PhotoRarity.EPIC to mapOf(
            PhotoVisualFocusAxis.LIGHTING to listOf(
                "明暗反差恰到好处，高光不炸暗部也有细节。",
                "影调层次拉得很开，光落在主体上特别舒服。",
                "光影自带节奏感，静静看着就有电影的味道。",
            ),
            PhotoVisualFocusAxis.COLOR to listOf(
                "色调干净不发脏，情绪氛围稳稳拿捏住了。",
                "配色克制又有记忆点，看着特别清爽高级。",
                "色彩过渡自然通透，像一张可以直接印出来的明信片。",
            ),
            PhotoVisualFocusAxis.COMPOSITION to listOf(
                "视线引导很顺滑，主体和背景之间刚好有呼吸感。",
                "构图干脆不拖泥带水，画面重心稳得很漂亮。",
                "框景收得利落有秩序，越看越觉得耐品。",
            ),
            PhotoVisualFocusAxis.ACUTANCE to listOf(
                "纹理质感清晰利落，画面透着清爽的空气感。",
                "合焦果断干净，主体轮廓从背景里轻巧跳出来。",
                "微反差挺立体的，细节利落得让人想多看两眼。",
            ),
            PhotoVisualFocusAxis.DUAL_CAMERA to listOf(
                "双摄把同一秒切成两面，故事感一下就出来了。",
                "画中画位置选得巧，主副画面互不抢戏还很搭。",
                "前后镜头同步记录，这一拍的临场感特别鲜活。",
            ),
        ),
        PhotoRarity.ARTIFACT to mapOf(
            PhotoVisualFocusAxis.LIGHTING to listOf(
                "这束侧光带出不少层次，画面立刻立体起来。",
                "影调干净舒展，亮暗之间藏着细腻的呼吸感。",
                "光线把质感悄悄托起来，越看越有电影味。",
            ),
            PhotoVisualFocusAxis.COLOR to listOf(
                "色调清透克制，随手一拍也有画报的松弛感。",
                "色彩搭配很讨喜，情绪干干净净地铺开来。",
                "冷暖平衡得刚刚好，视觉上特别柔和顺眼。",
            ),
            PhotoVisualFocusAxis.COMPOSITION to listOf(
                "取景利落有重点，主体稳稳站在最舒服的位置。",
                "画面比例和留白都很考究，看着轻松又高级。",
                "层次排布很有秩序，细节里藏着轻巧的小巧思。",
            ),
            PhotoVisualFocusAxis.ACUTANCE to listOf(
                "焦内清晰利索，表面纹理带着清脆的胶片质感。",
                "清晰度很稳，主体和柔化背景拉出了好层次。",
                "细节收得干净不杂乱，这一格底片挺出彩的。",
            ),
            PhotoVisualFocusAxis.DUAL_CAMERA to listOf(
                "双镜头同框很灵动，把当时的心情一起定格了。",
                "主副画面刚好形成对话，日常瞬间立马有了故事。",
                "前后视角叠在一起，让这一刻显得更生动立体。",
            ),
        ),
        PhotoRarity.RARE to mapOf(
            PhotoVisualFocusAxis.LIGHTING to listOf(
                "这束光抓得挺巧，整张画面一下鲜活起来。",
                "明暗层次挺清爽，光线给日常加了一点亮色。",
                "影调自然通透，刚好留住了那一刻的好光线。",
            ),
            PhotoVisualFocusAxis.COLOR to listOf(
                "色彩明亮不刺眼，看着就让人心情跟着轻快。",
                "色调温柔干净，是那种越翻越顺眼的胶片感。",
                "配色清爽有呼吸感，随手定格也很有氛围。",
            ),
            PhotoVisualFocusAxis.COMPOSITION to listOf(
                "取景干脆利落，主体一眼就能从画面里跳出来。",
                "构图松弛又有重点，留白留得挺舒服的。",
                "画面节奏轻快自然，把眼前这一幕收得很整洁。",
            ),
            PhotoVisualFocusAxis.ACUTANCE to listOf(
                "焦点落得挺稳，质感清楚又干净利落。",
                "细节清清爽爽，没有多余杂乱，看着很舒服。",
                "锐度和柔感平衡得不错，这一按挺见手感的。",
            ),
            PhotoVisualFocusAxis.DUAL_CAMERA to listOf(
                "双摄同框挺有趣，顺手把反应和风景一起收下。",
                "前后镜头同步按下，让小日常多了一层新鲜感。",
                "两个画面拼在一起刚刚好，轻松又充满现场感。",
            ),
        ),
        PhotoRarity.UNCOMMON to mapOf(
            PhotoVisualFocusAxis.LIGHTING to listOf(
                "光线柔和自然，带着一点轻松真实的生活气。",
                "影调平实舒服，把此刻的温度轻轻留了下来。",
                "亮暗过渡挺温和，是耐看的日常小确幸。",
            ),
            PhotoVisualFocusAxis.COLOR to listOf(
                "色调清爽不张扬，随手一拍也透着自在感。",
                "色彩看着很温和，像日记里轻描淡写的一页。",
                "自然舒服的色温，把当下的好心情留住了。",
            ),
            PhotoVisualFocusAxis.COMPOSITION to listOf(
                "构图随性不紧绷，日常的小片段也很可爱。",
                "取景简单直接，把想留住的东西稳稳框进来了。",
                "画面干净不复杂，简简单单就挺讨喜的。",
            ),
            PhotoVisualFocusAxis.ACUTANCE to listOf(
                "清晰度够用又自然，真实记录下这一秒的质感。",
                "画面利落顺眼，保留着不加修饰的清爽感。",
                "焦点落在想拍的地方，轻松自然地记下一格。",
            ),
            PhotoVisualFocusAxis.DUAL_CAMERA to listOf(
                "双摄随手一合拍，把此刻的互动轻松存起来。",
                "前后同框蛮可爱的，日常记录多了一点小乐趣。",
                "两边画面都挺自然，留下一份松弛的双倍记忆。",
            ),
        ),
        PhotoRarity.COMMON to mapOf(
            PhotoVisualFocusAxis.LIGHTING to listOf(
                "光线偏柔和安静，像按下快门时的轻声呼吸。",
                "低调平缓的影调，把这一秒先乖乖收进底片。",
                "明暗轻轻淡淡的，留作今天的一格随手笔记。",
            ),
            PhotoVisualFocusAxis.COLOR to listOf(
                "色调安安静静的，没有太多喧闹也挺自在。",
                "淡雅克制的一拍，把此刻的原色轻轻存好。",
                "配色松弛平和，是生活里不必用力的片刻。",
            ),
            PhotoVisualFocusAxis.COMPOSITION to listOf(
                "随手按下的一格日常，松弛本身就很有意思。",
                "不讲究章法的抓拍，反而留住了最真实的瞬间。",
                "简简单单一帧画面，把此刻轻轻放进相册里。",
            ),
            PhotoVisualFocusAxis.ACUTANCE to listOf(
                "带着一点朦胧随性感，像还没睡醒的胶片片段。",
                "柔和略带虚化的质感，也算另一种轻松的记录。",
                "不必处处锐利，这一刻随性留下来就刚刚好。",
            ),
            PhotoVisualFocusAxis.DUAL_CAMERA to listOf(
                "随手双摄打个卡，把眼下这一秒轻松收好。",
                "前后镜头轻轻一合，留住当下最松弛的状态。",
                "简单又真实的双摄一拍，先放进底片里慢慢翻。",
            ),
        ),
    )

    private fun sat(value: Float, target: Float): Float {
        if (target <= 0f) return 0f
        return (value / target).coerceIn(0f, 1f)
    }

    private fun bellPeak(value: Float, center: Float, halfWidth: Float): Float {
        if (halfWidth <= 0f) return 0f
        val d = abs(value - center) / halfWidth
        return (1f - d * d).coerceIn(0f, 1f)
    }

    /**
     * 返回全部策展评语模板，供单元测试做 100% 禁用词与字数红线扫描。
     */
    fun allCritiqueTemplates(): List<String> =
        CURATORIAL_CRITIQUE_BANK.values.flatMap { axisMap -> axisMap.values.flatten() }

    /**
     * 检查文本是否触碰任何禁用词红线。
     */
    fun containsForbiddenCritiqueTerm(text: String): Boolean {
        if (text.isBlank()) return false
        return FORBIDDEN_CRITIQUE_PATTERNS.any { pattern -> text.contains(pattern) }
    }

    /**
     * 评语守卫：若任何异常路径产生不合规文本，自动回退至干净安全的现代短评。
     */
    fun sanitizeCritique(candidate: String): String {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty() || containsForbiddenCritiqueTerm(trimmed)) {
            return FALLBACK_CLEAN_CRITIQUE
        }
        return trimmed
    }

    /**
     * 在降采样 ARGB 像素数组（推荐 `<= 96×96`）上确定性提取多维摄影视觉指标。
     */
    fun analyzeMetrics(pixels: IntArray, width: Int, height: Int): PhotoVisualMetrics {
        val total = width * height
        if (width < 3 || height < 3 || total <= 0 || pixels.size < total) {
            return PhotoVisualMetrics()
        }

        val luma = FloatArray(total)
        val hist = IntArray(256)
        val hueBucketWeight = FloatArray(12)
        val hueBucketSatSum = FloatArray(12)

        var chromaticCount = 0
        var chromaticSatSum = 0f
        var neonOverSatCount = 0
        var muddyPixelCount = 0
        var warmPixelCount = 0
        var coolPixelCount = 0
        var highlightPixelCount = 0
        var leftLumaSum = 0.0
        var rightLumaSum = 0.0
        var topLumaSum = 0.0
        var bottomLumaSum = 0.0
        var hash = 2166136261L.toInt()

        val halfW = width / 2
        val halfH = height / 2
        val hashStride = max(1, total / 96)

        for (y in 0 until height) {
            val rowOffset = y * width
            val isTop = y < halfH
            for (x in 0 until width) {
                val idx = rowOffset + x
                val argb = pixels[idx]
                val r = ((argb ushr 16) and 0xFF) / 255f
                val g = ((argb ushr 8) and 0xFF) / 255f
                val b = (argb and 0xFF) / 255f

                val yLuma = (0.299f * r + 0.587f * g + 0.114f * b).coerceIn(0f, 1f)
                luma[idx] = yLuma
                val bin = (yLuma * 255f).roundToInt().coerceIn(0, 255)
                hist[bin]++

                if (x < halfW) leftLumaSum += yLuma else rightLumaSum += yLuma
                if (isTop) topLumaSum += yLuma else bottomLumaSum += yLuma
                if (yLuma > 0.80f && yLuma < 0.985f) highlightPixelCount++

                val maxC = max(r, max(g, b))
                val minC = min(r, min(g, b))
                val delta = maxC - minC
                val saturation = if (maxC > 0.001f) delta / maxC else 0f

                if (saturation >= 0.14f && yLuma in 0.06f..0.94f) {
                    chromaticCount++
                    chromaticSatSum += saturation
                    if (saturation > 0.88f && yLuma > 0.25f) neonOverSatCount++

                    val hueDeg = computeHueDegrees(r, g, b, maxC, delta)
                    val bucket = ((hueDeg / 30f).toInt()).coerceIn(0, 11)
                    val lumaFocusW = 1f - abs(yLuma - 0.50f) * 1.1f
                    val weight = (0.25f + saturation * 0.9f) * lumaFocusW.coerceAtLeast(0.18f)
                    hueBucketWeight[bucket] += weight
                    hueBucketSatSum[bucket] += saturation * weight

                    // 识别暗黄绿/灰棕脏色区间（低明度且色相位于 48°..105° 的浑浊像素）
                    if (hueDeg in 48f..105f && yLuma < 0.34f && saturation in 0.14f..0.42f) {
                        muddyPixelCount++
                    }

                    if (hueDeg < 60f || hueDeg >= 315f) {
                        warmPixelCount++
                    } else if (hueDeg in 165f..265f) {
                        coolPixelCount++
                    }
                }

                if (idx % hashStride == 0) {
                    hash = (hash xor ((bin shl 8) xor (argb and 0xF0F0F0))) * 16777619
                }
            }
        }

        // 1. 动态范围与影调层次（5%~95% 有效跨度 + 死黑/过曝惩罚）
        val p05Target = (total * 0.05f).roundToInt().coerceAtLeast(1)
        val p95Target = (total * 0.95f).roundToInt().coerceAtLeast(1)
        var cumulative = 0
        var p05 = 0f
        var p95 = 0f
        var foundP05 = false
        for (b in 0..255) {
            cumulative += hist[b]
            if (!foundP05 && cumulative >= p05Target) {
                p05 = b / 255f
                foundP05 = true
            }
            if (cumulative >= p95Target) {
                p95 = b / 255f
                break
            }
        }

        var blackCount = 0
        for (b in 0..7) blackCount += hist[b]
        var whiteCount = 0
        for (b in 248..255) whiteCount += hist[b]
        val clippedBlackRatio = (blackCount.toFloat() / total).coerceIn(0f, 1f)
        val clippedWhiteRatio = (whiteCount.toFloat() / total).coerceIn(0f, 1f)

        val effectiveSpread = (p95 - p05).coerceIn(0f, 1f)
        val shadowDepth = sat(1f - p05, 0.80f)
        val highlightReach = sat(p95, 0.72f)
        val clipPenalty = (
            (clippedBlackRatio - 0.16f).coerceAtLeast(0f) * 1.25f +
                (clippedWhiteRatio - 0.10f).coerceAtLeast(0f) * 1.65f
            ).coerceIn(0f, 0.92f)
        val tonalDynamicRange = (
            (sat(effectiveSpread, 0.76f) * 0.64f + shadowDepth * highlightReach * 0.36f) *
                (1f - clipPenalty)
            ).coerceIn(0f, 1f)

        // 2. 微反差与主体锐度（3×3 拉普拉斯 + Sobel 梯度）& 三分法视觉重心（4 交叉点 + 九宫格能量）
        val gridGradSum = FloatArray(9)
        val gridLapSum = FloatArray(9)
        val gridCount = IntArray(9)
        val powerEnergySum = FloatArray(4)
        val powerWeightSum = FloatArray(4)
        val powerPointsX = floatArrayOf(1f / 3f, 2f / 3f, 1f / 3f, 2f / 3f)
        val powerPointsY = floatArrayOf(1f / 3f, 1f / 3f, 2f / 3f, 2f / 3f)
        val invTwoSigmaSq = 1f / (2f * 0.135f * 0.135f)

        var totalLap = 0.0
        var totalGrad = 0.0
        var sharpPixelCount = 0
        var interiorCount = 0

        val invW = 1f / max(1, width - 1)
        val invH = 1f / max(1, height - 1)

        for (y in 1 until height - 1) {
            val prevRow = (y - 1) * width
            val currRow = y * width
            val nextRow = (y + 1) * width
            val ny = y * invH
            val gyCell = (y * 3 / height).coerceIn(0, 2)

            for (x in 1 until width - 1) {
                val tl = luma[prevRow + x - 1]
                val tc = luma[prevRow + x]
                val tr = luma[prevRow + x + 1]
                val ml = luma[currRow + x - 1]
                val mc = luma[currRow + x]
                val mr = luma[currRow + x + 1]
                val bl = luma[nextRow + x - 1]
                val bc = luma[nextRow + x]
                val br = luma[nextRow + x + 1]

                val sx = (tr + 2f * mr + br) - (tl + 2f * ml + bl)
                val sy = (bl + 2f * bc + br) - (tl + 2f * tc + tr)
                val gradMag = (sqrt(sx * sx + sy * sy) * 0.25f).coerceIn(0f, 1.5f)
                val lapMag = abs(4f * mc - tc - bc - ml - mr)

                totalGrad += gradMag
                totalLap += lapMag
                if (lapMag > 0.055f) sharpPixelCount++
                interiorCount++

                val gxCell = (x * 3 / width).coerceIn(0, 2)
                val cellIdx = gyCell * 3 + gxCell
                gridGradSum[cellIdx] += gradMag
                gridLapSum[cellIdx] += lapMag
                gridCount[cellIdx]++

                val nx = x * invW
                for (p in 0 until 4) {
                    val dx = nx - powerPointsX[p]
                    val dy = ny - powerPointsY[p]
                    val w = exp(-(dx * dx + dy * dy) * invTwoSigmaSq)
                    powerEnergySum[p] += gradMag * w
                    powerWeightSum[p] += w
                }
            }
        }

        val meanGrad = if (interiorCount > 0) (totalGrad / interiorCount).toFloat() else 0f
        val meanLap = if (interiorCount > 0) (totalLap / interiorCount).toFloat() else 0f
        val sharpRatio = if (interiorCount > 0) sharpPixelCount.toFloat() / interiorCount else 0f

        var maxCellGrad = 0f
        var minCellGrad = Float.MAX_VALUE
        var maxCellLap = 0f
        var activeCells = 0
        var cellGradTotal = 0f
        for (i in 0 until 9) {
            if (gridCount[i] > 0) {
                val cg = gridGradSum[i] / gridCount[i]
                val cl = gridLapSum[i] / gridCount[i]
                if (cg > maxCellGrad) maxCellGrad = cg
                if (cg < minCellGrad) minCellGrad = cg
                if (cl > maxCellLap) maxCellLap = cl
                cellGradTotal += cg
                activeCells++
            }
        }
        val avgCellGrad = if (activeCells > 0) cellGradTotal / activeCells else 0f
        if (minCellGrad == Float.MAX_VALUE) minCellGrad = 0f

        // 微反差锐度：兼顾全局锐度与主体局部峰值锐度（避免虚化背景的浅景深好片被误判为糊片）
        val microContrastAcutance = (
            sat(meanLap, 0.14f) * 0.40f +
                sat(maxCellLap, 0.24f) * 0.42f +
                sat(sharpRatio, 0.30f) * 0.18f
            ).coerceIn(0f, 1f)

        // 三分法视觉重心：4 个三分交叉点能量集中度 + 九宫格主次留白呼吸感
        var bestPowerEnergy = 0f
        for (p in 0 until 4) {
            if (powerWeightSum[p] > 0.001f) {
                val e = powerEnergySum[p] / powerWeightSum[p]
                if (e > bestPowerEnergy) bestPowerEnergy = e
            }
        }
        val structureGate = sat(meanGrad, 0.032f)
        val powerConcentration = if (meanGrad > 0.005f) bestPowerEnergy / (meanGrad + 0.006f) else 0f
        val breathingRoom = if (maxCellGrad > 0.008f) (1f - minCellGrad / (maxCellGrad + 0.002f)).coerceIn(0f, 1f) else 0f
        val gridFocusPeak = if (avgCellGrad > 0.005f) sat((maxCellGrad / avgCellGrad) - 0.85f, 1.35f) else 0f
        val ruleOfThirdsFocus = (
            (sat(powerConcentration - 0.62f, 1.25f) * 0.48f +
                sat(breathingRoom, 0.72f) * 0.28f +
                gridFocusPeak * 0.14f +
                sat(meanGrad, 0.14f) * 0.10f) * structureGate
            ).coerceIn(0f, 1f)

        // 3. 色彩和谐度与情绪色温（12 色相环互补/邻近和谐度 + 低脏度饱和度曲线）
        val chromaticRatio = chromaticCount.toFloat() / total
        val colorHarmony = if (chromaticRatio >= 0.06f) {
            var primaryBucket = -1
            var primaryW = 0f
            for (i in 0 until 12) {
                if (hueBucketWeight[i] > primaryW) {
                    primaryW = hueBucketWeight[i]
                    primaryBucket = i
                }
            }
            var secondaryBucket = -1
            var secondaryW = 0f
            for (i in 0 until 12) {
                if (i != primaryBucket && hueBucketWeight[i] > secondaryW) {
                    secondaryW = hueBucketWeight[i]
                    secondaryBucket = i
                }
            }
            val wheelHarmony = if (primaryBucket >= 0 && secondaryBucket >= 0 && secondaryW >= primaryW * 0.18f) {
                val dist = min(abs(primaryBucket - secondaryBucket), 12 - abs(primaryBucket - secondaryBucket))
                when (dist) {
                    6 -> 1.00f // 互补撞色（电影级冷暖）
                    5, 4 -> 0.92f // 分裂互补 / 三角和谐
                    1, 2 -> 0.86f // 邻近柔和色系
                    3 -> 0.76f // 四分色相平衡
                    else -> 0.72f
                }
            } else {
                0.70f // 干净单色系氛围
            }

            val meanSat = if (chromaticCount > 0) chromaticSatSum / chromaticCount else 0f
            val satSweetSpot = bellPeak(meanSat, center = 0.48f, halfWidth = 0.42f)
            val neonPenalty = sat(neonOverSatCount.toFloat() / total, 0.45f) * 0.24f
            val muddyPenalty = sat(muddyPixelCount.toFloat() / total, 0.35f) * 0.26f
            val coverageFactor = sat(chromaticRatio, 0.28f)

            (
                (wheelHarmony * 0.50f + satSweetSpot * 0.34f + coverageFactor * 0.16f) -
                    neonPenalty - muddyPenalty
                ).coerceIn(0.05f, 1f)
        } else {
            // 低饱和黑白/银盐风格：影调丰富则保留克制单色美感，纯灰/纯黑则压低
            (tonalDynamicRange * 0.62f + microContrastAcutance * 0.16f).coerceIn(0.04f, 0.78f)
        }

        // 4. 光影氛围与方向张力（冷暖对比 + 方向亮度梯度 + 通透高光点缀）
        val leftMean = if (halfW > 0) (leftLumaSum / (halfW * height)).toFloat() else 0.5f
        val rightMean = if (width - halfW > 0) (rightLumaSum / ((width - halfW) * height)).toFloat() else 0.5f
        val topMean = if (halfH > 0) (topLumaSum / (halfH * width)).toFloat() else 0.5f
        val bottomMean = if (height - halfH > 0) (bottomLumaSum / ((height - halfH) * width)).toFloat() else 0.5f
        val directionalGradient = max(abs(leftMean - rightMean), abs(topMean - bottomMean))
        val warmCoolSynergy = sat(warmPixelCount.toFloat() / total, 0.16f) *
            sat(coolPixelCount.toFloat() / total, 0.16f)
        val highlightSpark = bellPeak(highlightPixelCount.toFloat() / total, center = 0.15f, halfWidth = 0.24f)
        val lightingMood = (
            tonalDynamicRange * 0.44f +
                sat(directionalGradient, 0.26f) * 0.22f +
                warmCoolSynergy * 0.20f +
                highlightSpark * 0.14f
            ).coerceIn(0f, 1f)

        val finalHash = hash xor
            ((tonalDynamicRange * 1000f).roundToInt() shl 11) xor
            ((ruleOfThirdsFocus * 1000f).roundToInt() shl 5) xor
            ((colorHarmony * 1000f).roundToInt())

        return PhotoVisualMetrics(
            ruleOfThirdsFocus = ruleOfThirdsFocus,
            tonalDynamicRange = tonalDynamicRange,
            colorHarmony = colorHarmony,
            microContrastAcutance = microContrastAcutance,
            lightingMood = lightingMood,
            clippedBlackRatio = clippedBlackRatio,
            clippedWhiteRatio = clippedWhiteRatio,
            pixelFingerprint = finalHash,
        )
    }

    /**
     * 向后兼容桥接：当仅传入 [SceneVisualFeatures] 而无原始像素数组时，确定性合成等效 [PhotoVisualMetrics]。
     */
    fun synthesizeMetricsFromFeatures(features: SceneVisualFeatures): PhotoVisualMetrics {
        val horizonSep = abs(features.upperLumaMean - features.lowerLumaMean)
        val exposureBal = bellPeak(features.globalLumaMean, center = 0.48f, halfWidth = 0.48f)
        val tonal = (
            sat(features.contrastStdDev, 0.66f) * 0.58f +
                exposureBal * 0.22f +
                sat(features.localHighlightRatio, 0.20f) * 0.20f
            ).coerceIn(0f, 1f)
        val thirds = (
            sat(features.edgeGradientDensity, 0.58f) * 0.52f +
                sat(horizonSep, 0.26f) * 0.30f +
                sat(features.contrastStdDev, 0.54f) * 0.18f
            ).coerceIn(0f, 1f)
        val colorRich = maxOf(
            sat(features.warmAmberRatio, 0.34f),
            sat(features.upperBlueSkyRatio, 0.40f),
            sat(features.lowerOceanCyanRatio, 0.36f),
            sat(features.emeraldFoliageRatio, 0.40f),
            sat(features.auroraCyanVioletRatio, 0.22f),
            sat(features.snowCloudWhiteRatio, 0.42f) * 0.80f,
        ).coerceIn(0f, 1f)
        val dualColor = (
            sat(features.upperBlueSkyRatio, 0.30f) * sat(features.lowerOceanCyanRatio, 0.30f) +
                sat(features.warmAmberRatio, 0.24f) * sat(features.upperBlueSkyRatio, 0.24f) +
                sat(features.warmAmberRatio, 0.22f) * sat(features.snowCloudWhiteRatio, 0.22f) +
                sat(features.auroraCyanVioletRatio, 0.20f) * sat(features.darkNightRatio, 0.36f)
            ).coerceIn(0f, 1f)
        val color = (colorRich * 0.62f + dualColor * 0.38f).coerceIn(0f, 1f)
        val acutance = (sat(features.edgeGradientDensity, 0.56f) * 0.72f + sat(features.contrastStdDev, 0.60f) * 0.28f)
            .coerceIn(0f, 1f)
        val mood = (
            tonal * 0.48f +
                sat(horizonSep, 0.24f) * 0.22f +
                sat(features.darkNightRatio, 0.46f) * sat(features.localHighlightRatio, 0.08f) * 0.30f
            ).coerceIn(0f, 1f)

        val clippedBlack = if (features.globalLumaMean < 0.05f && features.contrastStdDev < 0.06f) 0.95f else 0f
        val clippedWhite = if (features.globalLumaMean > 0.95f && features.contrastStdDev < 0.06f) 0.95f else 0f
        val fp = (
            (features.globalLumaMean * 1000f).roundToInt() * 31 +
                (features.contrastStdDev * 1000f).roundToInt() * 17 +
                (features.edgeGradientDensity * 1000f).roundToInt() * 13 +
                (features.warmAmberRatio * 1000f).roundToInt() * 7 +
                (features.solarEclipseRingScore * 1000f).roundToInt() * 5
            )

        return PhotoVisualMetrics(
            ruleOfThirdsFocus = thirds,
            tonalDynamicRange = tonal,
            colorHarmony = color,
            microContrastAcutance = acutance,
            lightingMood = mood,
            clippedBlackRatio = clippedBlack,
            clippedWhiteRatio = clippedWhite,
            pixelFingerprint = fp,
        )
    }

    /**
     * 核心多维摄影决策函数（纯 Kotlin 可单测）：
     * 融合 [PhotoVisualMetrics]、[SceneVisualFeatures] 与 [CaptureSceneMeta] 输出 7 级稀有度与灵动策展短评。
     */
    fun evaluate(
        metrics: PhotoVisualMetrics,
        sceneFeatures: SceneVisualFeatures = SceneVisualFeatures(),
        meta: CaptureSceneMeta = CaptureSceneMeta(),
        ratedAtMillis: Long = System.currentTimeMillis(),
    ): PhotoRating {
        val horizonSeparation = abs(sceneFeatures.upperLumaMean - sceneFeatures.lowerLumaMean)

        // 1. 构图（Composition）：三分法焦点能量 + 主体锐度层次 + 上下空间秩序
        val dualCompositionSignal = if (meta.isDualCamera) 0.05f else 0f
        val composition = (
            metrics.ruleOfThirdsFocus * 0.54f +
                metrics.microContrastAcutance * 0.24f +
                sat(horizonSeparation, 0.26f) * 0.14f +
                sat(sceneFeatures.edgeGradientDensity, 0.52f) * 0.08f +
                dualCompositionSignal
            ).coerceIn(0.06f, 1f)

        // 2. 光影（Lighting）：5%~95% 动态范围 + 方向光影情绪 + 暗夜高光协同
        val nightSparkSynergy = sat(sceneFeatures.darkNightRatio, 0.46f) * sat(sceneFeatures.localHighlightRatio, 0.08f)
        val lighting = (
            metrics.tonalDynamicRange * 0.52f +
                metrics.lightingMood * 0.30f +
                nightSparkSynergy * 0.18f
            ).coerceIn(0.06f, 1f)

        // 3. 情绪（Mood）：色相环和谐度 + 低脏度饱和曲线 + 胶片风格克制加权
        val filmStyleBoost = when (meta.filmStyleCode) {
            "B&W" -> if (metrics.tonalDynamicRange > 0.48f) 0.10f else 0.03f
            "WES", "FUJI" -> 0.05f
            else -> 0.02f
        }
        val mood = (
            metrics.colorHarmony * 0.58f +
                metrics.lightingMood * 0.26f +
                sat(sceneFeatures.contrastStdDev, 0.58f) * 0.10f +
                filmStyleBoost
            ).coerceIn(0.06f, 1f)

        // 4. 叙事（Narrative）：场景奇观协同 + 主体清晰工艺 + 拍摄语境克制加权
        val sceneSynergy = evaluateSceneSynergy(sceneFeatures, meta)
        val craftSignal = evaluateCraftContextBonus(meta)
        val craftNarrativeBase = (
            metrics.ruleOfThirdsFocus * 0.34f +
                metrics.tonalDynamicRange * 0.30f +
                metrics.microContrastAcutance * 0.22f +
                metrics.colorHarmony * 0.14f
            ).coerceIn(0f, 1f)
        val narrative = (
            max(sceneSynergy, craftNarrativeBase) * 0.72f +
                metrics.microContrastAcutance * 0.18f +
                craftSignal * 1.4f
            ).coerceIn(0.06f, 1f)

        // 退化画面严格压制：纯黑 / 纯白过曝 / 纯灰平板 / 低反差糊片合理落入普通/高级
        val isFlat = metrics.tonalDynamicRange < 0.12f && metrics.microContrastAcutance < 0.14f
        val isExtremeClipped = metrics.clippedBlackRatio > 0.85f || metrics.clippedWhiteRatio > 0.85f
        val isBlurryLowContrast = metrics.microContrastAcutance < 0.16f && metrics.tonalDynamicRange < 0.28f
        val degradationPenalty = when {
            isExtremeClipped -> 0.38f
            isFlat -> 0.34f
            isBlurryLowContrast -> 0.18f
            else -> 0f
        }

        // 加权非线性决策曲线：拉开高低水准照片的清晰区分度，保障高水准实拍可稳定触达典藏/传说/神话
        val linearWeighted = (
            composition * 0.25f +
                lighting * 0.27f +
                mood * 0.24f +
                narrative * 0.24f
            ).coerceIn(0f, 1f)
        val curvedScore = applyNonlinearDecisionCurve(linearWeighted)

        val wonderBoost = when {
            sceneFeatures.solarEclipseRingScore >= 0.68f && sceneFeatures.darkNightRatio >= 0.45f -> 0.15f
            sceneFeatures.auroraCyanVioletRatio >= 0.20f && sceneFeatures.darkNightRatio >= 0.36f -> 0.11f
            sceneSynergy >= 0.84f -> 0.06f
            else -> 0f
        }

        val finalScore = (curvedScore + craftSignal + wonderBoost - degradationPenalty).coerceIn(0.08f, 0.99f)
        val rarity = PhotoRarity.fromRateScore(finalScore)
        val dims = PhotoRatingDimensions(
            composition = composition,
            lighting = lighting,
            mood = mood,
            narrative = narrative,
        )
        val focusAxis = resolvePrimaryFocusAxis(metrics, meta)
        val comment = selectCritique(
            rarity = rarity,
            focusAxis = focusAxis,
            seed = metrics.pixelFingerprint xor (meta.hourOfDay * 97) xor meta.filmStyleCode.hashCode(),
        )

        return PhotoRating(
            rarityKey = rarity.englishCode,
            rateScore = finalScore,
            dimensions = dims,
            comment = comment,
            ratedAtMillis = ratedAtMillis,
        )
    }

    /**
     * 克制拍摄语境加成（双摄同框、黄金/蓝调/午夜时段、经典定焦焦段与大光圈），总上限严格 <= 0.065f。
     */
    internal fun evaluateCraftContextBonus(meta: CaptureSceneMeta): Float {
        var bonus = 0f
        if (meta.isDualCamera) bonus += 0.024f
        val isGoldenHour = meta.hourOfDay in 5..7 || meta.hourOfDay in 17..19
        val isBlueOrMidnight = meta.hourOfDay == 4 || meta.hourOfDay == 20 || meta.hourOfDay >= 22 || meta.hourOfDay <= 2
        if (isGoldenHour) {
            bonus += 0.020f
        } else if (isBlueOrMidnight) {
            bonus += 0.014f
        }
        if (meta.focalLengthMm in listOf(28, 35, 50, 85)) {
            bonus += 0.010f
        }
        if (meta.apertureFNumber in 1.0f..2.8f) {
            bonus += 0.011f
        }
        return bonus.coerceIn(0f, 0.065f)
    }

    /**
     * 非线性决策曲线：保持严格单调递增，在优秀区段温和抬升以匹配 7 级稀有度门槛分布。
     */
    internal fun applyNonlinearDecisionCurve(raw: Float): Float {
        val x = raw.coerceIn(0f, 1f)
        // 平滑幂函数 + 高分段微拉伸，严格单调
        val boosted = x.toDouble().pow(0.84).toFloat()
        val highCraftLift = ((x - 0.66f).coerceAtLeast(0f) * 0.28f)
        return (boosted * 0.94f + x * 0.06f + highCraftLift).coerceIn(0f, 0.98f)
    }

    internal fun resolvePrimaryFocusAxis(metrics: PhotoVisualMetrics, meta: CaptureSceneMeta): PhotoVisualFocusAxis {
        if (meta.isDualCamera && metrics.tonalDynamicRange >= 0.28f) {
            return PhotoVisualFocusAxis.DUAL_CAMERA
        }
        val candidates = listOf(
            PhotoVisualFocusAxis.LIGHTING to (metrics.tonalDynamicRange * 0.55f + metrics.lightingMood * 0.45f),
            PhotoVisualFocusAxis.COLOR to metrics.colorHarmony,
            PhotoVisualFocusAxis.COMPOSITION to metrics.ruleOfThirdsFocus,
            PhotoVisualFocusAxis.ACUTANCE to metrics.microContrastAcutance,
        )
        return candidates.maxBy { it.second }.first
    }

    /**
     * 确定性策展评语选择器：同一照片结果 100% 可复现，不同照片丰富不千篇一律，且必过禁用词守卫。
     */
    fun selectCritique(
        rarity: PhotoRarity,
        focusAxis: PhotoVisualFocusAxis,
        seed: Int,
    ): String {
        val options = CURATORIAL_CRITIQUE_BANK[rarity]?.get(focusAxis)
            ?: CURATORIAL_CRITIQUE_BANK[rarity]?.values?.firstOrNull()
            ?: return FALLBACK_CLEAN_CRITIQUE
        val safeIdx = ((seed % options.size) + options.size) % options.size
        return sanitizeCritique(options[safeIdx])
    }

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
}

/**
 * 端侧轻量图像特征提取器（保持宽高比降采样至 `<= 96×96` + EXIF 方向摆正，运行在 Dispatchers.Default，零 OOM）。
 */
object ImageFeatureExtractor {
    private const val SAMPLE_SHORT_SIDE = 64
    private const val SAMPLE_MAX_LONG_SIDE = PhotoDecisionModel.MAX_ANALYSIS_DIMENSION

    internal data class SampledPixelBuffer(
        val pixels: IntArray,
        val width: Int,
        val height: Int,
        val exifFocalLengthMm: Int = 0,
        val exifApertureFNumber: Float = 0f,
    )

    internal suspend fun sampleBitmapPixels(bitmap: Bitmap): SampledPixelBuffer = withContext(Dispatchers.Default) {
        val srcW = bitmap.width.coerceAtLeast(1)
        val srcH = bitmap.height.coerceAtLeast(1)
        val shortSide = min(srcW, srcH)
        val longSide = max(srcW, srcH)
        val scale = min(
            SAMPLE_SHORT_SIDE.toFloat() / shortSide.toFloat(),
            SAMPLE_MAX_LONG_SIDE.toFloat() / longSide.toFloat(),
        ).coerceAtMost(1f)
        val targetW = (srcW * scale).roundToInt().coerceIn(1, SAMPLE_MAX_LONG_SIDE)
        val targetH = (srcH * scale).roundToInt().coerceIn(1, SAMPLE_MAX_LONG_SIDE)

        val scaled = if (srcW == targetW && srcH == targetH) {
            bitmap
        } else {
            Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        }
        try {
            val pixels = IntArray(targetW * targetH)
            scaled.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
            SampledPixelBuffer(pixels = pixels, width = targetW, height = targetH)
        } finally {
            if (scaled !== bitmap && !scaled.isRecycled) {
                scaled.recycle()
            }
        }
    }

    internal suspend fun sampleFilePixels(file: File): SampledPixelBuffer? = withContext(Dispatchers.Default) {
        if (!file.exists() || !file.isFile) return@withContext null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        var sampleSize = 1
        while (bounds.outWidth / (sampleSize * 2) >= SAMPLE_MAX_LONG_SIDE &&
            bounds.outHeight / (sampleSize * 2) >= SAMPLE_MAX_LONG_SIDE
        ) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return@withContext null

        var orientation = ExifInterface.ORIENTATION_NORMAL
        var exifFocalMm = 0
        var exifAperture = 0f
        runSuspendCatching {
            val exif = ExifInterface(file.absolutePath)
            orientation = exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
            exifFocalMm = exif.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0)
            if (exifFocalMm <= 0) {
                val rawFocal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, 0.0)
                if (rawFocal > 0.0) exifFocalMm = rawFocal.roundToInt()
            }
            val rawF = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0.0)
            if (rawF > 0.0) exifAperture = rawF.toFloat()
        }

        val upright = applyExifOrientation(decoded, orientation)
        try {
            val sampled = sampleBitmapPixels(upright)
            sampled.copy(
                exifFocalLengthMm = exifFocalMm,
                exifApertureFNumber = exifAperture,
            )
        } finally {
            if (upright !== decoded && !upright.isRecycled) {
                upright.recycle()
            }
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }

    suspend fun extract(bitmap: Bitmap): SceneVisualFeatures {
        val sampled = sampleBitmapPixels(bitmap)
        return extractFromArgb(sampled.pixels, sampled.width, sampled.height)
    }

    suspend fun extractFromFile(file: File): SceneVisualFeatures? {
        val sampled = sampleFilePixels(file) ?: return null
        return extractFromArgb(sampled.pixels, sampled.width, sampled.height)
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
 * 后台静默 `decision` 摄影评分引擎 v2（`PhotoRatingEngine`）：
 * - 升级接入 [PhotoDecisionModel] 多维摄影光学与构图特征提取（三分法焦点、动态范围、色彩和谐、微反差锐度、拍摄语境）；
 * - 综合评分 `rateScore ∈ [0f, 1f]` 确定性映射至 7 级稀有度（`普通`..`神话`）并生成灵动年轻中文策展评语；
 * - 全程运行于后台协程（`Dispatchers.Default`），严格 `inSampleSize` 降采样与 `finally` 回收防 OOM，零阻塞前台交互。
 */
object PhotoRatingEngine {

    suspend fun rateFromFile(
        file: File,
        meta: CaptureSceneMeta = CaptureSceneMeta(),
        ratedAtMillis: Long = System.currentTimeMillis(),
    ): PhotoRating = withContext(Dispatchers.Default) {
        val sampled = ImageFeatureExtractor.sampleFilePixels(file)
            ?: return@withContext PhotoRating(
                rarityKey = PhotoRarity.COMMON.englishCode,
                rateScore = 0.28f,
                dimensions = PhotoRatingDimensions(0.28f, 0.28f, 0.28f, 0.28f),
                comment = PhotoDecisionModel.selectCritique(
                    rarity = PhotoRarity.COMMON,
                    focusAxis = PhotoVisualFocusAxis.COMPOSITION,
                    seed = file.name.hashCode(),
                ),
                ratedAtMillis = ratedAtMillis,
            )
        val enrichedMeta = meta.copy(
            focalLengthMm = if (sampled.exifFocalLengthMm > 0) sampled.exifFocalLengthMm else meta.focalLengthMm,
            apertureFNumber = if (sampled.exifApertureFNumber > 0f) sampled.exifApertureFNumber else meta.apertureFNumber,
        )
        rateFromArgb(
            pixels = sampled.pixels,
            width = sampled.width,
            height = sampled.height,
            meta = enrichedMeta,
            ratedAtMillis = ratedAtMillis,
        )
    }

    suspend fun rate(
        bitmap: Bitmap,
        meta: CaptureSceneMeta = CaptureSceneMeta(),
        ratedAtMillis: Long = System.currentTimeMillis(),
    ): PhotoRating {
        val sampled = ImageFeatureExtractor.sampleBitmapPixels(bitmap)
        return rateFromArgb(
            pixels = sampled.pixels,
            width = sampled.width,
            height = sampled.height,
            meta = meta,
            ratedAtMillis = ratedAtMillis,
        )
    }

    /**
     * 纯 Kotlin 像素数组直评入口（JVM 单元测试可直接输入合成像素矩阵验证多维摄影特征评分）。
     */
    fun rateFromArgb(
        pixels: IntArray,
        width: Int,
        height: Int,
        meta: CaptureSceneMeta = CaptureSceneMeta(),
        ratedAtMillis: Long = System.currentTimeMillis(),
    ): PhotoRating {
        val metrics = PhotoDecisionModel.analyzeMetrics(pixels, width, height)
        val sceneFeatures = ImageFeatureExtractor.extractFromArgb(pixels, width, height)
        return PhotoDecisionModel.evaluate(
            metrics = metrics,
            sceneFeatures = sceneFeatures,
            meta = meta,
            ratedAtMillis = ratedAtMillis,
        )
    }

    /**
     * 向后兼容的核心 `decision` 评分入口（接受 [SceneVisualFeatures]）。
     */
    fun rate(
        features: SceneVisualFeatures,
        meta: CaptureSceneMeta = CaptureSceneMeta(),
        ratedAtMillis: Long = System.currentTimeMillis(),
    ): PhotoRating {
        val synthesizedMetrics = PhotoDecisionModel.synthesizeMetricsFromFeatures(features)
        return PhotoDecisionModel.evaluate(
            metrics = synthesizedMetrics,
            sceneFeatures = features,
            meta = meta,
            ratedAtMillis = ratedAtMillis,
        )
    }
}
