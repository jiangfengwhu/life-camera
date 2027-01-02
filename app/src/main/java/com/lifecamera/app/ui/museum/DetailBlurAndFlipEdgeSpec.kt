package com.lifecamera.app.ui.museum

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * 3D 翻面 350gsm 暖褐牛皮纸芯侧棱光学参数快照（纯 Kotlin，供 `drawWithCache` / `onDrawWithContent` 与 JVM 单测共用）。
 *
 * @property isVisible 当前角度是否处于侧棱可见区间（`12° < rotationY < 168°` 且非减弱动效）
 * @property thicknessDp 卡片局部坐标系下的 350gsm 纸芯厚棱宽度（dp）
 * @property coreAlpha 暖褐牛皮纸芯主体不透明度（`[0f, 1f]`）
 * @property highlightAlpha 外切面纸唇微高光不透明度（`[0f, 1f]`）
 * @property shadowAlpha 卡面与纸芯交界内折缝微阴影不透明度（`[0f, 1f]`）
 * @property isOnTrailingEdge `true` 表示绘制在卡片右侧缘（`rotationY < 90°`），`false` 表示绘制在左侧缘（`rotationY >= 90°`）
 */
data class FlipPaperCoreEdgeOptics(
    val isVisible: Boolean,
    val thicknessDp: Float,
    val coreAlpha: Float,
    val highlightAlpha: Float,
    val shadowAlpha: Float,
    val isOnTrailingEdge: Boolean,
) {
    companion object {
        val HIDDEN: FlipPaperCoreEdgeOptics = FlipPaperCoreEdgeOptics(
            isVisible = false,
            thicknessDp = 0f,
            coreAlpha = 0f,
            highlightAlpha = 0f,
            shadowAlpha = 0f,
            isOnTrailingEdge = true,
        )
    }
}

/**
 * 详情页背景虚化缓存池策略、3D 翻面 350gsm 实体纸芯侧棱光学曲线与 12 帧放回序列采样契约（R119/130）。
 *
 * 设计约束：
 * 1. 背景虚化采用离散量化档位（5 档：`0dp / 2.5dp / 5.0dp / 7.5dp / 10.0dp`），在 `remember(density)` 中预建缓存数组，
 *    动画 60/120fps 推进期间 `graphicsLayer` 仅执行 O(1) 索引查表，杜绝每帧重复分配原生 `RenderEffect`；
 * 2. API < 31（不支持 `RenderEffect`）自动降级为柔和暖褐暗幕遮罩（`0.34f * p`），保证前景明信片视觉分离；
 * 3. 3D 翻面 350gsm 纸芯侧棱在 `0° / 180°` 及 `<= 12° / >= 168°` 严格归零，在 `(12°, 168°)` 随 `|sin(rotationY)|`
 *    连续过渡并于 `90°` 附近平滑达峰，减弱动效模式安全归零。
 */
object DetailBlurAndFlipEdgeSpec {

    /** 背景虚化最大半径（dp），与既有 10dp 景深虚化一致。 */
    const val MAX_BLUR_RADIUS_DP: Float = 10f

    /** 量化步进级数（含 0 档共 `BLUR_QUANTIZE_STEPS + 1 = 5` 档，仅预建 4 个非空 `RenderEffect`）。 */
    const val BLUR_QUANTIZE_STEPS: Int = 4

    /** 缓存数组长度（`0..BLUR_QUANTIZE_STEPS`）。 */
    const val BLUR_BUCKET_COUNT: Int = BLUR_QUANTIZE_STEPS + 1

    /** 构建原生 `RenderEffect` 的最小有效模糊半径阈值（px）。 */
    const val MIN_BLUR_PX: Float = 0.5f

    /** 进度低于此阈值时强制归入 0 档清晰态，确保放回尾帧与静止架体零模糊残留。 */
    const val BLUR_CLEAR_PROGRESS_THRESHOLD: Float = 0.05f

    /** API >= 31 启用 RenderEffect 虚化时的轻暖褐景深压暗上限。 */
    const val BLUR_SUPPORTED_SCRIM_MAX_ALPHA: Float = 0.08f

    /** API < 31 不支持 RenderEffect 时的优雅降级暖暗幕上限。 */
    const val FALLBACK_SCRIM_MAX_ALPHA: Float = 0.34f

    /** 3D 翻面 350gsm 纸芯侧棱显露起始角（度）。 */
    const val FLIP_EDGE_START_DEG: Float = 12f

    /** 3D 翻面 350gsm 纸芯侧棱显露终止角（度）。 */
    const val FLIP_EDGE_END_DEG: Float = 168f

    /** 350gsm 硬卡纸在 `90°` 峰值处的局部侧棱最大视觉厚度（dp）。 */
    const val FLIP_EDGE_MAX_THICKNESS_DP: Float = 6.4f

    /** 350gsm 暖褐牛皮纸芯主体最大不透明度。 */
    const val FLIP_EDGE_CORE_MAX_ALPHA: Float = 0.94f

    /** 350gsm 纸芯外唇微高光最大不透明度。 */
    const val FLIP_EDGE_HIGHLIGHT_MAX_ALPHA: Float = 0.64f

    /** 350gsm 纸芯与印刷面内折缝暗线最大不透明度。 */
    const val FLIP_EDGE_SHADOW_MAX_ALPHA: Float = 0.34f

    /** 12 帧「放回架上」离屏逐帧序列标准时间采样点（`t = 0.00` 为抽出展开态，`t = 1.00` 为入槽落定态）。 */
    val PUT_BACK_SAMPLE_T_VALUES: List<Float> = listOf(
        0.00f,
        0.10f,
        0.20f,
        0.30f,
        0.40f,
        0.50f,
        0.60f,
        0.70f,
        0.80f,
        0.90f,
        0.98f,
        1.00f,
    )

    private val SIN_EDGE_START: Float = sin(FLIP_EDGE_START_DEG * PI / 180.0).toFloat()

    /**
     * 将连续的 `pullOutProgress ∈ [0f, 1f]` 映射为离散量化缓存桶索引 `0..BLUR_QUANTIZE_STEPS`：
     * - 非有限值或 `<= 0.05f` 严格返回 `0`（完全清晰，`renderEffect = null`）；
     * - `>= 0.95f` 严格返回 `BLUR_QUANTIZE_STEPS`（10dp 完整景深虚化）；
     * - 中间区间按等距量化四舍五入，保证单调不减且零每帧对象重建。
     */
    fun resolveBlurBucketIndex(progress: Float): Int {
        if (!progress.isFinite()) return 0
        val p = progress.coerceIn(0f, 1f)
        if (p <= BLUR_CLEAR_PROGRESS_THRESHOLD) return 0
        if (p >= 1f - BLUR_CLEAR_PROGRESS_THRESHOLD) return BLUR_QUANTIZE_STEPS
        val normalized = (p - BLUR_CLEAR_PROGRESS_THRESHOLD) / (1f - 2f * BLUR_CLEAR_PROGRESS_THRESHOLD)
        return (normalized * BLUR_QUANTIZE_STEPS).roundToInt().coerceIn(0, BLUR_QUANTIZE_STEPS)
    }

    /**
     * 返回指定量化缓存桶索引对应的模糊半径（dp）。
     */
    fun blurRadiusDpForBucket(bucketIndex: Int): Float {
        val clamped = bucketIndex.coerceIn(0, BLUR_QUANTIZE_STEPS)
        return clamped * (MAX_BLUR_RADIUS_DP / BLUR_QUANTIZE_STEPS)
    }

    /**
     * 计算背景暖褐暗幕遮罩透明度：
     * - API >= 31（`supportsRenderEffectBlur == true`）：轻压暗 `0.08f * p`，与真实高斯模糊互补；
     * - API < 31（`supportsRenderEffectBlur == false`）：优雅降级为暖暗幕 `0.34f * p`，确保景深层次。
     */
    fun computeBackdropScrimAlpha(
        progress: Float,
        supportsRenderEffectBlur: Boolean,
    ): Float {
        if (!progress.isFinite()) return 0f
        val p = progress.coerceIn(0f, 1f)
        val maxAlpha = if (supportsRenderEffectBlur) {
            BLUR_SUPPORTED_SCRIM_MAX_ALPHA
        } else {
            FALLBACK_SCRIM_MAX_ALPHA
        }
        return (maxAlpha * p).coerceIn(0f, 1f)
    }

    /**
     * 计算 3D 翻面过程中 350gsm 暖褐牛皮纸芯侧棱的连续光学参数：
     * - `isReducedMotion == true`、非有限输入或 `rotationYDeg <= 12°` / `>= 168°` 严格返回 [FlipPaperCoreEdgeOptics.HIDDEN]；
     * - `(12°, 168°)` 区间内基于 `|sin(rotationY)|` 连续归一化（在 `12°` 与 `168°` 边界连续归零，在 `90°` 处平滑达峰）；
     * - 关于 `90°` 严格对称：`f(θ) == f(180° - θ)`（仅外露侧缘方向随正背面自然切换）。
     */
    fun computeFlipPaperCoreEdge(
        rotationYDeg: Float,
        isReducedMotion: Boolean = false,
    ): FlipPaperCoreEdgeOptics {
        if (isReducedMotion || !rotationYDeg.isFinite()) {
            return FlipPaperCoreEdgeOptics.HIDDEN
        }
        val deg = rotationYDeg.coerceIn(0f, 180f)
        if (deg <= FLIP_EDGE_START_DEG || deg >= FLIP_EDGE_END_DEG) {
            return FlipPaperCoreEdgeOptics.HIDDEN
        }
        val sinAbs = abs(sin(deg * PI / 180.0)).toFloat()
        val sinNorm = ((sinAbs - SIN_EDGE_START) / (1f - SIN_EDGE_START)).coerceIn(0f, 1f)
        if (sinNorm <= 1e-4f) {
            return FlipPaperCoreEdgeOptics.HIDDEN
        }
        // 厚度随 sinNorm 线性-微缓升，在 42° 斜角已具清晰 350gsm 实体硬卡感并在 90° 达峰
        val thicknessDp = FLIP_EDGE_MAX_THICKNESS_DP * sinNorm
        // 纸芯不透明度采用温和幂次曲线（边界连续为 0，42° 起已具温润牛皮纸实感）
        val alphaCurve = sinNorm.pow(0.68f)
        return FlipPaperCoreEdgeOptics(
            isVisible = true,
            thicknessDp = thicknessDp,
            coreAlpha = (FLIP_EDGE_CORE_MAX_ALPHA * alphaCurve).coerceIn(0f, 1f),
            highlightAlpha = (FLIP_EDGE_HIGHLIGHT_MAX_ALPHA * sinNorm).coerceIn(0f, 1f),
            shadowAlpha = (FLIP_EDGE_SHADOW_MAX_ALPHA * alphaCurve).coerceIn(0f, 1f),
            isOnTrailingEdge = deg < 90f,
        )
    }

    /**
     * 将放回动画正向进度 `t ∈ [0f, 1f]`（`0` 抽出展开 -> `1` 落槽归位）转换为详情页内部 `pullOutProgress = 1f - t`。
     */
    fun putBackTToPullOutProgress(putBackT: Float): Float {
        if (!putBackT.isFinite()) return 0f
        return (1f - putBackT.coerceIn(0f, 1f)).coerceIn(0f, 1f)
    }
}
