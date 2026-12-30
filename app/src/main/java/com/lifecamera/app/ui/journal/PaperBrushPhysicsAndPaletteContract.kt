package com.lifecamera.app.ui.journal

import com.lifecamera.app.data.PhotoAmbientPalette
import com.lifecamera.app.ui.museum.AmbientAuraInterpolationContract
import com.lifecamera.app.ui.museum.OklabColor
import kotlinx.serialization.Serializable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 笔触粗细三档微控契约：
 * - [FINE]：细（`0.72×`），适合精细勾线、批注与纤细钢笔书法；
 * - [MEDIUM]：中（`1.0×`，默认），与既有手账笔迹 100% 向后兼容；
 * - [BOLD]：粗（`1.42×`），适合宽幅水彩铺色、马克笔强调与醒目标题书写。
 */
@Serializable
enum class PaperStrokeWeightPreset(
    val displayName: String,
    val accessibilityDescription: String,
    val multiplier: Float,
    val dotDiameterDp: Float,
) {
    FINE(
        displayName = "细",
        accessibilityDescription = "细笔触，适合精细勾勒与注释",
        multiplier = 0.72f,
        dotDiameterDp = 6f,
    ),
    MEDIUM(
        displayName = "中",
        accessibilityDescription = "中笔触，默认均衡书写粗细",
        multiplier = 1.0f,
        dotDiameterDp = 9.5f,
    ),
    BOLD(
        displayName = "粗",
        accessibilityDescription = "粗笔触，适合宽幅着色与醒目勾勒",
        multiplier = 1.42f,
        dotDiameterDp = 13.5f,
    );

    companion object {
        const val MIN_WEIGHT_MULTIPLIER: Float = 0.50f
        const val MAX_WEIGHT_MULTIPLIER: Float = 2.00f

        /** 清洗笔触粗细倍率，防御 NaN / Infinity / 零与负值，旧版笔迹缺省返回 `1.0f`。 */
        fun sanitizeWeightMultiplier(raw: Float): Float {
            if (!raw.isFinite() || raw <= 0f) return MEDIUM.multiplier
            return raw.coerceIn(MIN_WEIGHT_MULTIPLIER, MAX_WEIGHT_MULTIPLIER)
        }
    }
}

/**
 * 单支画具的微物理特性档案（纯 Kotlin，三端共用）。
 *
 * - [velocitySmoothingAlpha]：速度宽比低通滤波系数（越大响应越敏捷，越小越丝滑）；
 * - [taperStartFraction] / [taperEndFraction]：起笔与收笔尖锋渐变占总笔划长度比例；
 * - [taperStartMinRatio] / [taperEndMinRatio]：起笔与收笔尖端最小宽度倍率；
 * - [grainDensity] / [grainSpreadRatio] / [grainRadiusRatio] / [grainAlphaScale]：铅笔有机纸齿微颗粒分布参数；
 * - [watercolorOuterScale] / [watercolorMidScale] / [watercolorInnerScale] / [wetEdgeAlphaScale]：水彩多层柔边与外缘色素沉积（Wet-Edge）参数。
 */
data class PaperBrushPhysicsProfile(
    val tool: PaperBrushTool,
    val velocitySmoothingAlpha: Float,
    val taperStartFraction: Float,
    val taperEndFraction: Float,
    val taperStartMinRatio: Float,
    val taperEndMinRatio: Float,
    val grainDensity: Int = 0,
    val grainSpreadRatio: Float = 0f,
    val grainRadiusRatio: Float = 0f,
    val grainAlphaScale: Float = 0f,
    val watercolorOuterScale: Float = 1f,
    val watercolorOuterAlpha: Float = 1f,
    val watercolorMidScale: Float = 1f,
    val watercolorMidAlpha: Float = 1f,
    val watercolorInnerScale: Float = 1f,
    val watercolorInnerAlpha: Float = 1f,
    val wetEdgeWidthScale: Float = 1f,
    val wetEdgeAlphaScale: Float = 0f,
)

/**
 * 二次贝塞尔中点平滑分段（归一化 `0f..1f` 坐标，编辑画布 / 首页画框 / 离线导出三端 100% 复用）。
 */
data class PaperBezierSegment(
    val startX: Float,
    val startY: Float,
    val ctrlX: Float,
    val ctrlY: Float,
    val endX: Float,
    val endY: Float,
    val widthRatio: Float,
    val progress: Float,
)

/**
 * 经平滑插值与起收笔尖锋计算后的统一笔迹几何快照。
 */
data class PaperSmoothedStrokeGeometry(
    val tool: PaperBrushTool,
    val sanitizedPoints: List<JournalStrokePoint>,
    val segments: List<PaperBezierSegment>,
    val effectiveBaseWidthNormalized: Float,
    val isSingleDot: Boolean,
)

/**
 * 水彩笔刷单层绘制参数（支持外层柔晕、中层主色、内层通透中心与外缘 Wet-Edge 微深沉积）。
 */
data class WatercolorLayerSpec(
    val widthPx: Float,
    val alpha: Float,
    val isWetEdge: Boolean = false,
)

/**
 * iOS Paper 表现力墨水引擎核心纯 Kotlin 契约（`PaperCalligraphyStrokeSpec`）：
 * - 对原始触控采样点执行非有限值防御、重复重合点去重与速度低通滤波；
 * - 执行二次贝塞尔中点平滑插值，彻底消除快速涂鸦时的折线生硬拐角；
 * - 为 5 支画具提供差异化物理宽度、起收笔尖锋渐变（`taperStart` / `taperEnd`）、
 *   铅笔有机纸齿微颗粒与水彩外缘微深色素沉积（Wet-Edge）多层透明参数；
 * - 供编辑画布、首页 3D 画框只读叠层与高清离线导出三端 100% 统一调用。
 */
object PaperCalligraphyStrokeSpec {

    /** 归一化空间下的最小有效采样点间距（低于此值视为重复重合点，避免零长切线拐角）。 */
    const val MIN_POINT_DISTANCE_NORMALIZED: Float = 0.0008f

    /** 5 支画具的微物理参数档案表。 */
    private val profiles: Map<PaperBrushTool, PaperBrushPhysicsProfile> = mapOf(
        PaperBrushTool.FOUNTAIN_PEN to PaperBrushPhysicsProfile(
            tool = PaperBrushTool.FOUNTAIN_PEN,
            velocitySmoothingAlpha = 0.32f,
            taperStartFraction = 0.16f,
            taperEndFraction = 0.24f,
            taperStartMinRatio = 0.42f,
            taperEndMinRatio = 0.28f,
        ),
        PaperBrushTool.PENCIL to PaperBrushPhysicsProfile(
            tool = PaperBrushTool.PENCIL,
            velocitySmoothingAlpha = 0.28f,
            taperStartFraction = 0.10f,
            taperEndFraction = 0.14f,
            taperStartMinRatio = 0.78f,
            taperEndMinRatio = 0.70f,
            grainDensity = 2,
            grainSpreadRatio = 0.92f,
            grainRadiusRatio = 0.32f,
            grainAlphaScale = 0.38f,
        ),
        PaperBrushTool.WATERCOLOR to PaperBrushPhysicsProfile(
            tool = PaperBrushTool.WATERCOLOR,
            velocitySmoothingAlpha = 0.22f,
            taperStartFraction = 0.12f,
            taperEndFraction = 0.18f,
            taperStartMinRatio = 0.82f,
            taperEndMinRatio = 0.74f,
            watercolorOuterScale = 1.56f,
            watercolorOuterAlpha = 0.24f,
            watercolorMidScale = 1.14f,
            watercolorMidAlpha = 0.46f,
            watercolorInnerScale = 0.72f,
            watercolorInnerAlpha = 0.62f,
            wetEdgeWidthScale = 1.48f,
            wetEdgeAlphaScale = 0.34f,
        ),
        PaperBrushTool.MARKER to PaperBrushPhysicsProfile(
            tool = PaperBrushTool.MARKER,
            velocitySmoothingAlpha = 0.18f,
            taperStartFraction = 0f,
            taperEndFraction = 0f,
            taperStartMinRatio = 1.0f,
            taperEndMinRatio = 1.0f,
        ),
        PaperBrushTool.ERASER to PaperBrushPhysicsProfile(
            tool = PaperBrushTool.ERASER,
            velocitySmoothingAlpha = 0.15f,
            taperStartFraction = 0f,
            taperEndFraction = 0f,
            taperStartMinRatio = 1.0f,
            taperEndMinRatio = 1.0f,
        ),
    )

    /** 获取指定画具的微物理参数档案。 */
    fun profileFor(tool: PaperBrushTool): PaperBrushPhysicsProfile =
        profiles[tool] ?: profiles.getValue(PaperBrushTool.FOUNTAIN_PEN)

    /**
     * 速度低通滤波宽比计算：
     * - 结合 [PaperJournalContract.computeVelocityWidthRatio] 与画具专属低通平滑系数；
     * - 对 `NaN` / `Infinity` / 负速度全量安全防御。
     */
    fun computeVelocityWidthRatio(
        tool: PaperBrushTool,
        velocityPxPerSec: Float,
        previousWidthRatio: Float = 1.0f,
    ): Float {
        val safePrev = PaperJournalContract.sanitizeWidthRatio(previousWidthRatio)
        val target = PaperJournalContract.computeVelocityWidthRatio(
            tool = tool,
            velocityPxPerSec = velocityPxPerSec,
        )
        val alpha = profileFor(tool).velocitySmoothingAlpha.coerceIn(0.05f, 1.0f)
        val filtered = safePrev * (1f - alpha) + target * alpha
        return PaperJournalContract.sanitizeWidthRatio(filtered)
    }

    /**
     * 计算指定笔划进度 `progress`（`0f..1f`）处的起笔/收笔自然尖锋倍率（`taperStart` / `taperEnd`）。
     * - 钢笔具有明显起笔入锋与收笔锐利出锋；
     * - 铅笔与水彩具有柔和自然收尾；
     * - 马克笔与橡皮擦保持恒定 `1.0f`。
     */
    fun computeTaperMultiplier(
        tool: PaperBrushTool,
        progress: Float,
        totalPoints: Int,
    ): Float {
        if (totalPoints < 3) return 1.0f
        val profile = profileFor(tool)
        if (profile.taperStartFraction <= 0f && profile.taperEndFraction <= 0f) {
            return 1.0f
        }
        val p = if (progress.isFinite()) progress.coerceIn(0f, 1f) else 0.5f

        val startFactor = if (profile.taperStartFraction > 0f && p < profile.taperStartFraction) {
            val t = (p / profile.taperStartFraction).coerceIn(0f, 1f)
            val eased = smoothstep(t)
            profile.taperStartMinRatio + (1f - profile.taperStartMinRatio) * eased
        } else {
            1.0f
        }

        val endFactor = if (profile.taperEndFraction > 0f && p > (1f - profile.taperEndFraction)) {
            val t = ((1f - p) / profile.taperEndFraction).coerceIn(0f, 1f)
            val eased = smoothstep(t)
            profile.taperEndMinRatio + (1f - profile.taperEndMinRatio) * eased
        } else {
            1.0f
        }

        return (startFactor * endFactor).coerceIn(0.22f, 1.0f)
    }

    /**
     * 对原始采样点进行坐标/宽比清洗、重复重合点去重与速度宽比低通滤波。
     * - 过滤 `NaN` / `Infinity` 异常点（或清洗至合法边界后按距离去重）；
     * - 全部重合的重复点自动收敛为单点，防止零长线段或尖锐折角。
     */
    fun sanitizeAndDeduplicatePoints(
        rawPoints: List<JournalStrokePoint>,
        tool: PaperBrushTool = PaperBrushTool.FOUNTAIN_PEN,
        minDistanceNormalized: Float = MIN_POINT_DISTANCE_NORMALIZED,
    ): List<JournalStrokePoint> {
        if (rawPoints.isEmpty()) return emptyList()
        val safeMinDist = if (minDistanceNormalized.isFinite() && minDistanceNormalized >= 0f) {
            minDistanceNormalized
        } else {
            MIN_POINT_DISTANCE_NORMALIZED
        }
        val alpha = profileFor(tool).velocitySmoothingAlpha.coerceIn(0.05f, 1.0f)

        val cleaned = ArrayList<JournalStrokePoint>(rawPoints.size.coerceAtMost(PaperJournalContract.MAX_POINTS_PER_STROKE))
        var smoothedRatio = 1.0f
        val limit = rawPoints.size.coerceAtMost(PaperJournalContract.MAX_POINTS_PER_STROKE)

        for (i in 0 until limit) {
            val raw = rawPoints[i]
            // 丢弃完全非有限的脏坐标点（若所有点均非有限则回退清洗首点）
            if (!raw.x.isFinite() || !raw.y.isFinite()) {
                continue
            }
            val safeX = raw.x.coerceIn(0f, 1f)
            val safeY = raw.y.coerceIn(0f, 1f)
            val rawRatio = PaperJournalContract.sanitizeWidthRatio(raw.widthRatio)
            val safeTs = raw.timestampMs.coerceAtLeast(0L)

            if (cleaned.isEmpty()) {
                smoothedRatio = rawRatio
                cleaned.add(
                    JournalStrokePoint(
                        x = safeX,
                        y = safeY,
                        widthRatio = smoothedRatio,
                        timestampMs = safeTs,
                    ),
                )
            } else {
                val prev = cleaned[cleaned.lastIndex]
                val dist = hypot(safeX - prev.x, safeY - prev.y)
                if (dist >= safeMinDist) {
                    smoothedRatio = PaperJournalContract.sanitizeWidthRatio(
                        smoothedRatio * (1f - alpha) + rawRatio * alpha,
                    )
                    cleaned.add(
                        JournalStrokePoint(
                            x = safeX,
                            y = safeY,
                            widthRatio = smoothedRatio,
                            timestampMs = safeTs,
                        ),
                    )
                }
            }
        }

        if (cleaned.isEmpty()) {
            cleaned.add(rawPoints[0].sanitized())
        }
        return cleaned
    }

    /**
     * 基于 [JournalStroke] 构建三端统一的二次贝塞尔中点平滑书法笔迹几何。
     */
    fun buildCalligraphyStrokeGeometry(stroke: JournalStroke): PaperSmoothedStrokeGeometry =
        buildCalligraphyStrokeGeometry(
            points = stroke.points,
            tool = stroke.tool,
            baseWidthNormalized = stroke.baseWidthNormalized,
            weightMultiplier = stroke.weightMultiplier,
        )

    /**
     * 构建三端统一的二次贝塞尔中点平滑书法笔迹几何：
     * - 清洗并去重原始触控采样点；
     * - 对相邻采样点执行中点二次贝塞尔分段插值（`prevMid -> ctrl(pPrev) -> nextMid`），尾段自然顺延至终点；
     * - 为每段计算融合速度宽比与起收笔尖锋（`taperStart` / `taperEnd`）的最终 `widthRatio`。
     */
    fun buildCalligraphyStrokeGeometry(
        points: List<JournalStrokePoint>,
        tool: PaperBrushTool,
        baseWidthNormalized: Float,
        weightMultiplier: Float = PaperStrokeWeightPreset.MEDIUM.multiplier,
    ): PaperSmoothedStrokeGeometry {
        val safeBaseWidth = PaperJournalContract.sanitizeNormalizedWidth(
            rawWidth = baseWidthNormalized,
            fallback = tool.baseWidthNormalized,
        )
        val safeWeight = PaperStrokeWeightPreset.sanitizeWeightMultiplier(weightMultiplier)
        val effectiveBaseWidth = (safeBaseWidth * safeWeight).coerceIn(
            PaperJournalContract.MIN_NORMALIZED_WIDTH,
            PaperJournalContract.MAX_NORMALIZED_WIDTH * PaperStrokeWeightPreset.MAX_WEIGHT_MULTIPLIER,
        )

        val cleanPoints = sanitizeAndDeduplicatePoints(rawPoints = points, tool = tool)
        if (cleanPoints.isEmpty()) {
            return PaperSmoothedStrokeGeometry(
                tool = tool,
                sanitizedPoints = emptyList(),
                segments = emptyList(),
                effectiveBaseWidthNormalized = effectiveBaseWidth,
                isSingleDot = false,
            )
        }
        if (cleanPoints.size == 1) {
            return PaperSmoothedStrokeGeometry(
                tool = tool,
                sanitizedPoints = cleanPoints,
                segments = emptyList(),
                effectiveBaseWidthNormalized = effectiveBaseWidth,
                isSingleDot = true,
            )
        }

        val count = cleanPoints.size
        val segments = ArrayList<PaperBezierSegment>(count)
        var prevMidX = cleanPoints[0].x
        var prevMidY = cleanPoints[0].y

        if (count == 2) {
            val p0 = cleanPoints[0]
            val p1 = cleanPoints[1]
            val midX = (p0.x + p1.x) * 0.5f
            val midY = (p0.y + p1.y) * 0.5f
            val avgRatio = PaperJournalContract.sanitizeWidthRatio((p0.widthRatio + p1.widthRatio) * 0.5f)
            segments.add(
                PaperBezierSegment(
                    startX = p0.x,
                    startY = p0.y,
                    ctrlX = midX,
                    ctrlY = midY,
                    endX = p1.x,
                    endY = p1.y,
                    widthRatio = avgRatio,
                    progress = 0.5f,
                ),
            )
        } else {
            val denom = (count - 1).toFloat().coerceAtLeast(1f)
            for (i in 1 until count) {
                val pPrev = cleanPoints[i - 1]
                val pCurr = cleanPoints[i]
                val midX = (pPrev.x + pCurr.x) * 0.5f
                val midY = (pPrev.y + pCurr.y) * 0.5f
                val progress = ((i - 0.5f) / denom).coerceIn(0f, 1f)
                val velocityRatio = (pPrev.widthRatio + pCurr.widthRatio) * 0.5f
                val taper = computeTaperMultiplier(tool = tool, progress = progress, totalPoints = count)
                val segRatio = (velocityRatio * taper).coerceIn(0.18f, 2.5f)

                segments.add(
                    PaperBezierSegment(
                        startX = prevMidX,
                        startY = prevMidY,
                        ctrlX = pPrev.x,
                        ctrlY = pPrev.y,
                        endX = midX,
                        endY = midY,
                        widthRatio = segRatio,
                        progress = progress,
                    ),
                )
                prevMidX = midX
                prevMidY = midY
            }

            // 尾段自然平滑收尾至最终采样点，承载收笔尖锋渐变
            val last = cleanPoints[count - 1]
            val tailTaper = computeTaperMultiplier(tool = tool, progress = 1.0f, totalPoints = count)
            val tailRatio = (last.widthRatio * tailTaper).coerceIn(0.18f, 2.5f)
            segments.add(
                PaperBezierSegment(
                    startX = prevMidX,
                    startY = prevMidY,
                    ctrlX = (prevMidX + last.x) * 0.5f,
                    ctrlY = (prevMidY + last.y) * 0.5f,
                    endX = last.x,
                    endY = last.y,
                    widthRatio = tailRatio,
                    progress = 1.0f,
                ),
            )
        }

        return PaperSmoothedStrokeGeometry(
            tool = tool,
            sanitizedPoints = cleanPoints,
            segments = segments,
            effectiveBaseWidthNormalized = effectiveBaseWidth,
            isSingleDot = false,
        )
    }

    /**
     * 三端统一有效基础像素笔宽计算（融合归一化基础笔宽 × 三档粗细倍率 `weightMultiplier` × 场景缩放系数）。
     */
    fun computeEffectiveBaseWidthPx(
        baseWidthNormalized: Float,
        weightMultiplier: Float,
        minDimPx: Float,
        scaleMultiplier: Float = 1.0f,
        minStrokePx: Float = PaperJournalContract.MIN_STROKE_WIDTH_PX,
        maxStrokePx: Float = PaperJournalContract.MAX_STROKE_WIDTH_PX,
    ): Float {
        val safeMinDim = if (minDimPx.isFinite() && minDimPx > 0f) minDimPx else 360f
        val safeBase = PaperJournalContract.sanitizeNormalizedWidth(
            rawWidth = baseWidthNormalized,
            fallback = PaperBrushTool.FOUNTAIN_PEN.baseWidthNormalized,
        )
        val safeWeight = PaperStrokeWeightPreset.sanitizeWeightMultiplier(weightMultiplier)
        val safeScale = if (scaleMultiplier.isFinite() && scaleMultiplier > 0f) scaleMultiplier else 1.0f
        val safeMin = if (minStrokePx.isFinite() && minStrokePx > 0f) minStrokePx else 1.0f
        val safeMax = if (maxStrokePx.isFinite() && maxStrokePx >= safeMin) maxStrokePx else safeMin * 100f
        return (safeMinDim * safeBase * safeWeight * safeScale).coerceIn(safeMin, safeMax)
    }

    /**
     * 三端统一铅笔有机纸齿微颗粒确定性偏移计算（零随机抖动，编辑态/画框/离线导出完全一致）。
     */
    fun computePencilGrainOffset(
        pointIndex: Int,
        grainSubIndex: Int,
        timestampMs: Long,
        baseWidthPx: Float,
        profile: PaperBrushPhysicsProfile = profileFor(PaperBrushTool.PENCIL),
    ): Pair<Float, Float> {
        val safeWidth = if (baseWidthPx.isFinite() && baseWidthPx > 0f) baseWidthPx else 2f
        val spread = safeWidth * profile.grainSpreadRatio.coerceIn(0.2f, 1.5f)
        val seed = ((pointIndex * 2654435761L) xor (grainSubIndex * 1597334677L) xor (timestampMs * 31L)).toInt()
        val jitterX = ((seed and 0xFF) / 255f - 0.5f) * spread
        val jitterY = (((seed ushr 8) and 0xFF) / 255f - 0.5f) * spread
        return jitterX to jitterY
    }

    /**
     * 三端统一水彩多层透明参数（含低速微晕扩散与外缘 Wet-Edge 微深色素沉积）。
     */
    fun computeWatercolorLayers(
        baseWidthPx: Float,
        opacity: Float,
        averageWidthRatio: Float = 1.0f,
        profile: PaperBrushPhysicsProfile = profileFor(PaperBrushTool.WATERCOLOR),
    ): List<WatercolorLayerSpec> {
        val safeWidth = if (baseWidthPx.isFinite() && baseWidthPx > 0f) baseWidthPx else 8f
        val safeOpacity = PaperJournalContract.sanitizeOpacity(opacity, PaperBrushTool.WATERCOLOR.defaultOpacity)
        // 低速书写时 averageWidthRatio > 1.0，水彩产生更丰盈的微晕扩散
        val bleedBoost = if (averageWidthRatio.isFinite()) averageWidthRatio.coerceIn(0.82f, 1.28f) else 1.0f
        return listOf(
            // 1. 外层柔边水晕扩散
            WatercolorLayerSpec(
                widthPx = safeWidth * profile.watercolorOuterScale * bleedBoost,
                alpha = (safeOpacity * profile.watercolorOuterAlpha).coerceIn(0.02f, 0.45f),
                isWetEdge = false,
            ),
            // 2. 外缘微深色素沉积（Wet-Edge）
            WatercolorLayerSpec(
                widthPx = safeWidth * profile.wetEdgeWidthScale * bleedBoost,
                alpha = (safeOpacity * profile.wetEdgeAlphaScale).coerceIn(0.03f, 0.52f),
                isWetEdge = true,
            ),
            // 3. 中层主水彩色带
            WatercolorLayerSpec(
                widthPx = safeWidth * profile.watercolorMidScale * bleedBoost,
                alpha = (safeOpacity * profile.watercolorMidAlpha).coerceIn(0.04f, 0.65f),
                isWetEdge = false,
            ),
            // 4. 内层通透水润核心
            WatercolorLayerSpec(
                widthPx = safeWidth * profile.watercolorInnerScale,
                alpha = (safeOpacity * profile.watercolorInnerAlpha).coerceIn(0.05f, 0.78f),
                isWetEdge = false,
            ),
        )
    }

    private fun smoothstep(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }
}

/**
 * 照片主色自适应 OKLab 墨水色票契约（`PaperPhotoAdaptivePaletteSpec`）：
 * - 复用 [AmbientAuraInterpolationContract] 既有 OKLab 色彩科学，从当前照片氛围色中提取 3 枚和谐、
 *   高可读且抗脏色的「取自画面」手账墨水色票；
 * - 严格钳制 OKLab 明度与彩度区间，避免纯黑看不清、过暗发脏或荧光刺眼；
 * - 强制 3 枚色票两两之间保持足够 OKLab 感知距离（去重与层次拉升）；
 * - 前置融合进 9 色经典无印墨水盘（共 12 色），让手绘线条与文字便签与照片光影氛围自然共鸣。
 */
object PaperPhotoAdaptivePaletteSpec {

    /** 每张照片提取的自适应墨水色票数量。 */
    const val ADAPTIVE_SWATCH_COUNT: Int = 3

    /** 自适应色票 ID 前缀（用于工具托盘识别并绘制 0.5dp 暖金微环区分）。 */
    const val ADAPTIVE_SWATCH_ID_PREFIX: String = "photo_adaptive_"

    /** 手账墨水高可读 OKLab 明度安全区间（避免纯黑低对比与过曝刺眼纯白）。 */
    const val MIN_INK_OKLAB_L: Float = 0.44f
    const val MAX_INK_OKLAB_L: Float = 0.86f

    /** 手账墨水 OKLab 彩度安全区间（避免发灰发泥或霓虹刺眼）。 */
    const val MIN_INK_OKLAB_CHROMA: Float = 0.048f
    const val MAX_INK_OKLAB_CHROMA: Float = 0.175f

    /** 3 枚自适应色票彼此之间最小 OKLab 欧氏距离，确保去重与丰富明暗层次。 */
    const val MIN_PAIRWISE_OKLAB_DISTANCE: Float = 0.11f

    /** 当照片极端单色或无法提取有效色度时的 3 枚典雅暖金/冷雾/微陶回退墨水。 */
    private val HARMONY_FALLBACK_ARG_BS: List<Int> = listOf(
        0xFFD8B888.toInt(), // 柔光暖金
        0xFF7CA0B8.toInt(), // 晨雾石蓝
        0xFFC98B7C.toInt(), // 柔陶微暖
    )

    private val ADAPTIVE_SWATCH_NAMES: List<String> = listOf(
        "画面主色",
        "画面辅色",
        "画面点缀",
    )

    /** 判断指定色票是否为「取自画面」的照片自适应 OKLab 墨水。 */
    fun isPhotoAdaptiveSwatch(swatch: PaperInkSwatch): Boolean =
        swatch.id.startsWith(ADAPTIVE_SWATCH_ID_PREFIX)

    /**
     * 从已提取的 [PhotoAmbientPalette] 派生 3 枚高可读 OKLab 手账墨水色（`0xFF______L`）。
     * 严格零位图解码、纯数值计算，可在后台协程中微秒级完成。
     */
    fun extractAdaptiveInkColorsFromPalette(ambientPalette: PhotoAmbientPalette): List<Long> {
        val seeds = listOf(
            composeColorToArgbInt(ambientPalette.primaryColor),
            composeColorToArgbInt(ambientPalette.secondaryColor),
            composeColorToArgbInt(ambientPalette.accentGlowColor),
        )
        return extractAdaptiveInkColorsFromArgb(seeds)
    }

    /**
     * 纯 Kotlin OKLab 照片主色自适应 3 色提取、抗脏提纯、高可读明度钳制与去重算法（支持 JVM 单元测试）。
     *
     * 策略：
     * - 槽位 0（画面主色）：保留照片主色相，将 OKLab 明度提亮至清晰手绘可读区间（`0.64..0.78`），适度舒展彩度；
     * - 槽位 1（画面辅色）：优先采信照片辅助色，若与主色 OKLab 距离过近则沿和谐邻近/互补色相偏转并调整明度；
     * - 槽位 2（画面点缀）：提炼明快高光点缀色（更高明度 `0.74..0.85` 或清雅冷暖对比），保证与前两枚明确区分；
     * - 全程执行抗暗黄绿/泥棕脏色提净，确保任意极端照片（纯黑、纯白、同色、灰暗）均产出 3 枚去重高可读墨水色。
     */
    fun extractAdaptiveInkColorsFromArgb(seedArgbList: List<Int>): List<Long> {
        val validSeeds = seedArgbList.ifEmpty { HARMONY_FALLBACK_ARG_BS }
        val targetLightnesses = floatArrayOf(0.68f, 0.56f, 0.80f)
        val hueFallbackOffsetsRad = floatArrayOf(0f, (PI * 0.58).toFloat(), (-PI * 0.36).toFloat())

        val acceptedOklab = ArrayList<OklabColor>(ADAPTIVE_SWATCH_COUNT)
        val resultColors = ArrayList<Long>(ADAPTIVE_SWATCH_COUNT)

        for (slot in 0 until ADAPTIVE_SWATCH_COUNT) {
            val rawSeed = validSeeds.getOrElse(slot) { validSeeds[slot % validSeeds.size] }
            val rawOklab = AmbientAuraInterpolationContract.argbToOklab(rawSeed)
            var candidate = refineOklabForInkReadability(
                oklab = rawOklab,
                preferredL = targetLightnesses[slot],
                fallbackHueRad = hueFallbackOffsetsRad[slot],
            )

            // 去重与层次拉升：若与已有色票 OKLab 距离不足阈值，则沿和谐色相与明度错峰分离
            var attempt = 0
            while (attempt < 6 && acceptedOklab.any { oklabDistance(it, candidate) < MIN_PAIRWISE_OKLAB_DISTANCE }) {
                attempt++
                val baseHue = atan2(candidate.b.toDouble(), candidate.a.toDouble())
                val shiftedHue = baseHue + hueFallbackOffsetsRad[slot].toDouble() + attempt * 0.55
                val targetChroma = (sqrt(candidate.a * candidate.a + candidate.b * candidate.b)
                    .coerceIn(MIN_INK_OKLAB_CHROMA + 0.02f, MAX_INK_OKLAB_CHROMA - 0.01f)).toDouble()
                val shiftedL = when ((slot + attempt) % 3) {
                    0 -> 0.72f
                    1 -> 0.52f
                    else -> 0.82f
                }.coerceIn(MIN_INK_OKLAB_L, MAX_INK_OKLAB_L)
                candidate = refineOklabForInkReadability(
                    oklab = OklabColor(
                        l = shiftedL,
                        a = (cos(shiftedHue) * targetChroma).toFloat(),
                        b = (sin(shiftedHue) * targetChroma).toFloat(),
                    ),
                    preferredL = shiftedL,
                    fallbackHueRad = shiftedHue.toFloat(),
                )
            }

            // 兜底检查：若仍存在极罕见碰撞，回退至典雅和谐色并再次钳制
            if (acceptedOklab.any { oklabDistance(it, candidate) < MIN_PAIRWISE_OKLAB_DISTANCE }) {
                val fb = AmbientAuraInterpolationContract.argbToOklab(HARMONY_FALLBACK_ARG_BS[slot])
                candidate = refineOklabForInkReadability(
                    oklab = fb,
                    preferredL = targetLightnesses[slot],
                    fallbackHueRad = hueFallbackOffsetsRad[slot],
                )
            }

            val finalArgbInt = AmbientAuraInterpolationContract.oklabToArgb(candidate, alpha = 0xFF)
            val finalArgbLong = (finalArgbInt.toLong() and 0xFFFFFFFFL) or 0xFF000000L
            acceptedOklab.add(AmbientAuraInterpolationContract.argbToOklab(finalArgbInt))
            resultColors.add(finalArgbLong)
        }

        return resultColors
    }

    /** 将 3 枚照片自适应 ARGB 颜色封装为 [PaperInkSwatch] 列表。 */
    fun buildAdaptiveInkSwatches(adaptiveColors: List<Long>): List<PaperInkSwatch> {
        if (adaptiveColors.isEmpty()) return emptyList()
        return adaptiveColors
            .take(ADAPTIVE_SWATCH_COUNT)
            .mapIndexed { index, rawArgb ->
                val opaqueArgb = (rawArgb and 0x00FFFFFFL) or 0xFF000000L
                PaperInkSwatch(
                    id = "$ADAPTIVE_SWATCH_ID_PREFIX$index",
                    name = ADAPTIVE_SWATCH_NAMES.getOrElse(index) { "画面墨色" },
                    argb = opaqueArgb,
                )
            }
    }

    /** 将最多 3 枚照片自适应 OKLab 墨水色票前置融合进 9 色经典无印墨水盘（共 12 色）。 */
    fun mergeWithClassicPalette(
        adaptiveColors: List<Long>,
        classicPalette: List<PaperInkSwatch> = PAPER_INK_PALETTE,
    ): List<PaperInkSwatch> {
        val adaptiveSwatches = buildAdaptiveInkSwatches(adaptiveColors)
        if (adaptiveSwatches.isEmpty()) return classicPalette
        return adaptiveSwatches + classicPalette
    }

    /**
     * 计算两个 32-bit ARGB 颜色在 OKLab 感知均匀空间中的欧氏距离（用于去重与单测审计）。
     */
    fun oklabDistanceBetweenArgb(argb1: Long, argb2: Long): Float {
        val c1 = AmbientAuraInterpolationContract.argbToOklab(argb1.toInt())
        val c2 = AmbientAuraInterpolationContract.argbToOklab(argb2.toInt())
        return oklabDistance(c1, c2)
    }

    private fun refineOklabForInkReadability(
        oklab: OklabColor,
        preferredL: Float,
        fallbackHueRad: Float,
    ): OklabColor {
        val rawL = if (oklab.l.isFinite()) oklab.l.coerceIn(0f, 1f) else preferredL
        val rawA = if (oklab.a.isFinite()) oklab.a else 0f
        val rawB = if (oklab.b.isFinite()) oklab.b else 0f

        val rawChroma = sqrt(rawA * rawA + rawB * rawB)
        var hue = if (rawChroma > 0.012f) {
            atan2(rawB.toDouble(), rawA.toDouble())
        } else {
            // 纯黑 / 纯白 / 无彩色灰度种子：赋予克制暖香槟或清雅冷雾色相
            (0.95 + fallbackHueRad).toDouble()
        }

        // 抗暗黄绿/泥棕浑浊区间（约 72°..118°）：轻微向清雅暖琥珀或松林青提净
        val hueDeg = ((Math.toDegrees(hue) % 360.0) + 360.0) % 360.0
        if (hueDeg in 72.0..118.0 && rawChroma < 0.14f) {
            hue = if (hueDeg < 95.0) Math.toRadians(64.0) else Math.toRadians(128.0)
        }

        // 将明度柔和拉升并钳制在手账高可读区间，既保留画面明暗情绪又杜绝纯黑发闷
        val blendedL = (rawL * 0.42f + preferredL * 0.58f)
            .coerceIn(MIN_INK_OKLAB_L, MAX_INK_OKLAB_L)

        // 适度舒展低饱和照片色度，同时封顶防荧光刺眼
        val refinedChroma = when {
            rawChroma < 0.012f -> MIN_INK_OKLAB_CHROMA + 0.015f
            rawChroma < MIN_INK_OKLAB_CHROMA -> MIN_INK_OKLAB_CHROMA + (rawChroma * 0.45f)
            else -> (rawChroma * 1.18f).coerceIn(MIN_INK_OKLAB_CHROMA, MAX_INK_OKLAB_CHROMA)
        }

        return OklabColor(
            l = blendedL,
            a = (cos(hue) * refinedChroma).toFloat(),
            b = (sin(hue) * refinedChroma).toFloat(),
        )
    }

    private fun oklabDistance(c1: OklabColor, c2: OklabColor): Float {
        val dl = c1.l - c2.l
        val da = c1.a - c2.a
        val db = c1.b - c2.b
        return sqrt(dl * dl + da * da + db * db)
    }

    private fun composeColorToArgbInt(color: androidx.compose.ui.graphics.Color): Int {
        val a = (color.alpha * 255f).roundToInt().coerceIn(0, 255)
        val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
        val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
        val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }
}
