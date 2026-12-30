package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.tactile.AudioEnvironmentSnapshot
import com.lifecamera.app.ui.tactile.AudioModeRespectContract
import com.lifecamera.app.ui.tactile.SystemRingerMode
import com.lifecamera.app.ui.tactile.TactileDispatchPolicy
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * Pro 光学游标刻度滚轮的刻度层级分类：
 * - [MAJOR]：主刻度（如 `0.0 EV`、`-1.0 EV`、`+1.0 EV` 或 `1.0× / 2.0× / 3.0×` 焦段锚点）
 * - [HALF]：半档刻度（如 `±0.5 EV` 或 `1.5× / 2.5×`）
 * - [FINE]：细刻度（如 `0.1 EV` / `0.1×` 连续微调游标线）
 */
enum class DialTickKind {
    MAJOR,
    HALF,
    FINE,
}

/**
 * 磁吸刻度归零与微阻力回弹物理计算结果（纯 Kotlin 不可变快照）：
 * - [rawValue]：经非法值防御与范围钳位后的原始连续值；
 * - [snappedValue]：经死区磁吸与微阻力过渡带平滑映射后的输出值（全程 C0 连续无阶跃跳变）；
 * - [nearestAnchor]：距离当前值最近的磁吸锚点（无锚点时为 `null`）；
 * - [isSnappedToAnchor]：当前是否正处于某个锚点的磁吸死区内；
 * - [isZeroCenter]：当前是否吸附在核心归零中心锚点（如 `0.0 EV` 或 `1.0×` 主摄基准）；
 * - [resistanceFactor]：微阻力强度 `[0f, 1f]`（死区内为 `1f`，过渡带平滑衰减至 `0f`）；
 * - [detentIndex]：按步进量化的离散棘轮刻度索引，用于驱动无抖动离散触觉。
 */
data class MagneticDialSnapResult(
    val rawValue: Float,
    val snappedValue: Float,
    val nearestAnchor: Float?,
    val isSnappedToAnchor: Boolean,
    val isZeroCenter: Boolean,
    val resistanceFactor: Float,
    val detentIndex: Int,
)

/**
 * 光学游标单条刻度的视觉权重快照：
 * - [heightFraction]：刻度相对最大刻度长度的比例 `[0.24f, 1.0f]`；
 * - [alpha]：刻度透明度 `[0.08f, 1.0f]`（靠近中心准星柔和提亮，边缘平滑渐隐）；
 * - [centerHighlight]：中心准星聚焦提亮权重 `[0f, 1f]`；
 * - [strokeScale]：线宽微放大倍率 `[1.0f, 1.65f]`。
 */
data class DialTickEmphasis(
    val heightFraction: Float,
    val alpha: Float,
    val centerHighlight: Float,
    val strokeScale: Float,
)

/**
 * 棘轮滚轮离散触觉触发语义：
 * - [NONE]：未跨越刻度或处于防抖节流窗口内，严禁触发马达；
 * - [FINE_TICK]：跨越普通细刻度/整档，触发轻脆单脉冲；
 * - [MAJOR_DETENT]：跨越关键锚点（如 `1.0× / 2.0× / 3.0×` 或整档 EV），触发清晰主棘轮脉冲；
 * - [ZERO_CENTER_DOUBLE_CLICK]：命中磁吸归零中心（如 `0.0 EV` 中心零点），触发独特清脆双击确认。
 */
enum class DialDetentHapticKind {
    NONE,
    FINE_TICK,
    MAJOR_DETENT,
    ZERO_CENTER_DOUBLE_CLICK,
}

/**
 * 棘轮触觉评估输出事件快照。
 */
data class DialDetentHapticDecision(
    val kind: DialDetentHapticKind,
    val velocityNormalized: Float,
    val hapticScale: Float,
) {
    val shouldTrigger: Boolean
        get() = kind != DialDetentHapticKind.NONE
}

/**
 * 机械快门两段式按压阶段：
 * - [HALF_PRESS_PRELOAD]：半按预压（轻柔阻尼预张力微触觉，零快门音）；
 * - [FULL_PRESS_RELEASE]：全按释放（两段式镜间叶片撞击 + 28ms 回弹微触觉与轻快门声包络）。
 */
enum class ShutterPressStage {
    HALF_PRESS_PRELOAD,
    FULL_PRESS_RELEASE,
}

/**
 * 机械快门声学与触觉耦合包络配置（受静音环境与热降级档位共同约束）：
 * - [stage]：快门按压阶段；
 * - [enableHaptics]：是否允许触觉马达输出；
 * - [hapticScale]：触觉主脉冲强度 `[0f, 1f]`；
 * - [reboundHapticScale]：第二段镜间叶片回弹脉冲强度 `[0f, 1f]`（半按阶段为 `0f`）；
 * - [reboundDelayMs]：第二段回弹延迟（ms）；
 * - [enableAudio]：是否允许播放轻快门声（静音/震动/免打扰/通话/零音量恒为 `false`）；
 * - [audioGain]：轻快门声增益包络 `[0f, 1f]`（静音模式下恒为 `0f`）；
 * - [renderTier]：当前生效热降级档位。
 */
data class ShutterTactileProfile(
    val stage: ShutterPressStage,
    val enableHaptics: Boolean,
    val hapticScale: Float,
    val reboundHapticScale: Float,
    val reboundDelayMs: Int,
    val enableAudio: Boolean,
    val audioGain: Float,
    val renderTier: CraftRenderTier,
)

/**
 * 第 60 轮（里程碑 6）对标 Halide Mark II / `(Not Boring) Camera` / Leica LUX 的
 * Pro 相机光学游标刻度滚轮磁吸归零与机械快门触觉/声学耦合纯 Kotlin 契约（零 Android 硬件依赖，支持 JVM 单测）：
 *
 * 1. **磁吸刻度归零物理模型（[computeMagneticDialSnap]）**：
 *    - 覆盖曝光补偿 EV（`[-2.0f, +2.0f]`，步进 `0.1f`，磁吸中心 `0.0f`）、
 *      变焦倍率（默认锚点 `1.0f / 2.0f / 3.0f` 并按真实焦段范围安全钳位）与手动对焦标尺；
 *    - 死区（dead-zone）内精准归零吸附，死区外沿微阻力过渡带（pull-zone）平滑衔接至连续值，
 *      全程 C0 连续、单调递增、零阶跃跳变；
 *    - 全面防御 `NaN` / `Infinity` / 反转区间 / 非法步进。
 * 2. **游标刻度视觉权重与 `tnum` 光学读数格式化（[computeTickEmphasis]、[formatEvReadout]、[formatZoomReadout]）**：
 *    - 主刻度 / 半档刻度 / 细刻度层次分明，靠近中心准星柔和提亮、边缘平滑渐隐；
 *    - 等宽数字 `tnum` 无抖动专业读数（`0.0 EV`、`+0.7 EV`、`-1.3 EV`、`1.0×`、`2.0×`，杜绝 `-0.0 EV`）。
 * 3. **棘轮刻度触觉防抖与两段式机械快门耦合（[DialDetentHapticEvaluator]、[resolveShutterTactileProfile]）**：
 *    - 仅在跨越整档或磁吸中心时触发离散微触觉，内置最小间隔防抖杜绝高速拖拽糊震；
 *    - 磁吸归零中心给予独特清脆双击确认；
 *    - 严格遵守静音/震动/免打扰/通话/零音量零外放噪音，并随热降级档位优雅收敛触觉与声学包络。
 */
object ProOpticalDialAndHapticsContract {

    // ---- 曝光补偿 EV 磁吸参数 ----
    const val EV_MIN: Float = -2.0f
    const val EV_MAX: Float = 2.0f
    const val EV_STEP: Float = 0.1f
    const val EV_ZERO_CENTER: Float = 0.0f
    const val EV_MAGNETIC_DEAD_ZONE: Float = 0.065f
    const val EV_MAGNETIC_PULL_ZONE: Float = 0.22f

    // ---- 变焦倍率磁吸参数 ----
    const val ZOOM_STEP: Float = 0.1f
    const val ZOOM_PRIMARY_CENTER: Float = 1.0f
    val DEFAULT_ZOOM_ANCHORS: List<Float> = listOf(1.0f, 2.0f, 3.0f)
    const val ZOOM_MAGNETIC_DEAD_ZONE: Float = 0.055f
    const val ZOOM_MAGNETIC_PULL_ZONE: Float = 0.18f

    // ---- 手动对焦归一化标尺磁吸参数 ----
    const val MANUAL_FOCUS_STEP: Float = 0.02f
    val DEFAULT_MANUAL_FOCUS_ANCHORS: List<Float> = listOf(0.0f, 0.5f, 1.0f)
    const val MANUAL_FOCUS_DEAD_ZONE: Float = 0.022f
    const val MANUAL_FOCUS_PULL_ZONE: Float = 0.08f

    // ---- 棘轮防抖与快门触觉节拍常量 ----
    /** 普通棘轮刻度最小触觉防抖间隔（ms），杜绝 120Hz 高频拖拽时马达糊成一片。 */
    const val DEFAULT_DETENT_MIN_INTERVAL_MS: Long = 24L

    /** 磁吸归零中心清脆双击确认最小防抖间隔（ms），允许穿透普通细刻度节流窗确保回零必达。 */
    const val ZERO_CENTER_CONFIRM_MIN_INTERVAL_MS: Long = 64L

    /** 磁吸归零中心双击第二脉冲延迟（ms）。 */
    const val ZERO_CENTER_DOUBLE_CLICK_DELAY_MS: Int = 22

    /** Pro 机械快门两段式叶片回弹延迟（ms）。 */
    const val PRO_SHUTTER_REBOUND_DELAY_MS: Int = 28

    /** 刻度视觉权重常量。 */
    const val TICK_HEIGHT_MAJOR: Float = 1.0f
    const val TICK_HEIGHT_HALF: Float = 0.68f
    const val TICK_HEIGHT_FINE: Float = 0.42f
    const val TICK_MIN_ALPHA: Float = 0.12f
    const val TICK_MAX_ALPHA: Float = 1.0f

    /**
     * 通用磁吸刻度归零与微阻力回弹纯数学模型：
     * - 严格防御 `NaN` / `Infinity` / `minValue > maxValue` / 非法 `step` / 负死区；
     * - 在距最近锚点 `|d| <= deadZone` 时精确吸附至锚点（`resistanceFactor = 1f`）；
     * - 在 `deadZone < |d| < effectivePullZone` 区间采用 C0 连续单调微阻力曲线
     *   `mapped = effectivePullZone * (0.35u + 0.65u²)`（`u ∈ (0, 1)`），保证离开死区与衔接连续段均零跳变；
     * - 相邻锚点的微阻力过渡带自动裁剪至半间距以内，彻底杜绝多锚点区间交叉与非单调反转。
     */
    fun computeMagneticDialSnap(
        rawValue: Float,
        minValue: Float,
        maxValue: Float,
        step: Float = EV_STEP,
        anchors: List<Float> = listOf(0.0f),
        deadZone: Float = EV_MAGNETIC_DEAD_ZONE,
        pullZone: Float = EV_MAGNETIC_PULL_ZONE,
        zeroCenterAnchor: Float? = 0.0f,
    ): MagneticDialSnapResult {
        val safeMin = if (minValue.isFinite()) minValue else 0f
        val safeMax = if (maxValue.isFinite()) maxValue else safeMin
        val low = minOf(safeMin, safeMax)
        val high = maxOf(safeMin, safeMax)
        val safeStep = if (step.isFinite() && step > 1e-5f) step else 0.1f

        val fallbackValue = when {
            zeroCenterAnchor != null && zeroCenterAnchor.isFinite() && zeroCenterAnchor in low..high -> zeroCenterAnchor
            0f in low..high -> 0f
            else -> (low + high) * 0.5f
        }
        val clampedRaw = normalizeZero(
            if (rawValue.isFinite()) rawValue.coerceIn(low, high) else fallbackValue,
        )

        if (high - low <= 1e-6f) {
            val fixed = normalizeZero(low)
            val isZero = zeroCenterAnchor != null && zeroCenterAnchor.isFinite() && abs(fixed - zeroCenterAnchor) <= 1e-4f
            return MagneticDialSnapResult(
                rawValue = fixed,
                snappedValue = fixed,
                nearestAnchor = if (isZero) fixed else null,
                isSnappedToAnchor = isZero,
                isZeroCenter = isZero,
                resistanceFactor = if (isZero) 1f else 0f,
                detentIndex = quantizeDetentIndex(fixed, low, safeStep),
            )
        }

        val validAnchors = anchors
            .asSequence()
            .filter { it.isFinite() && it in low..high }
            .sorted()
            .distinct()
            .toList()

        if (validAnchors.isEmpty()) {
            return MagneticDialSnapResult(
                rawValue = clampedRaw,
                snappedValue = clampedRaw,
                nearestAnchor = null,
                isSnappedToAnchor = false,
                isZeroCenter = false,
                resistanceFactor = 0f,
                detentIndex = quantizeDetentIndex(clampedRaw, low, safeStep),
            )
        }

        var nearestIdx = 0
        var bestDist = Float.MAX_VALUE
        for (i in validAnchors.indices) {
            val d = abs(clampedRaw - validAnchors[i])
            if (d < bestDist) {
                bestDist = d
                nearestIdx = i
            }
        }
        val anchor = validAnchors[nearestIdx]

        // 限制该锚点左右最大有效作用半径不超过相邻锚点间距的一半，确保全局严格单调无折返
        val leftNeighborHalfGap = if (nearestIdx > 0) {
            (anchor - validAnchors[nearestIdx - 1]) * 0.48f
        } else {
            Float.MAX_VALUE
        }
        val rightNeighborHalfGap = if (nearestIdx < validAnchors.lastIndex) {
            (validAnchors[nearestIdx + 1] - anchor) * 0.48f
        } else {
            Float.MAX_VALUE
        }
        val delta = clampedRaw - anchor
        val absDelta = abs(delta)
        val dirMaxRadius = if (delta < 0f) leftNeighborHalfGap else rightNeighborHalfGap

        val safeDeadZone = (if (deadZone.isFinite() && deadZone > 0f) deadZone else 0f)
            .coerceAtMost(dirMaxRadius * 0.65f)
        val requestedPull = if (pullZone.isFinite() && pullZone > safeDeadZone) pullZone else safeDeadZone
        val safePullZone = requestedPull.coerceIn(safeDeadZone, dirMaxRadius)

        val snapped: Float
        val isSnapped: Boolean
        val resistance: Float

        when {
            safeDeadZone > 0f && absDelta <= safeDeadZone -> {
                snapped = anchor
                isSnapped = true
                resistance = 1f
            }
            safePullZone > safeDeadZone && absDelta < safePullZone -> {
                val u = ((absDelta - safeDeadZone) / (safePullZone - safeDeadZone)).coerceIn(0f, 1f)
                // C0 连续严格单调递增微阻力曲线：u=0 -> 0（衔接死区），u=1 -> safePullZone（衔接连续段）
                val eased = (0.35f * u + 0.65f * u * u).coerceIn(0f, 1f)
                val mappedDist = safePullZone * eased
                val sign = if (delta >= 0f) 1f else -1f
                snapped = (anchor + sign * mappedDist).coerceIn(low, high)
                isSnapped = false
                resistance = (1f - u).coerceIn(0f, 1f)
            }
            else -> {
                snapped = clampedRaw
                isSnapped = false
                resistance = 0f
            }
        }

        val cleanSnapped = normalizeZero(snapped)
        val isZeroCenter = isSnapped &&
            zeroCenterAnchor != null &&
            zeroCenterAnchor.isFinite() &&
            abs(anchor - zeroCenterAnchor) <= 1e-4f

        return MagneticDialSnapResult(
            rawValue = clampedRaw,
            snappedValue = cleanSnapped,
            nearestAnchor = normalizeZero(anchor),
            isSnappedToAnchor = isSnapped,
            isZeroCenter = isZeroCenter,
            resistanceFactor = resistance,
            detentIndex = quantizeDetentIndex(cleanSnapped, low, safeStep),
        )
    }

    /**
     * Pro 曝光补偿 EV（默认 `[-2.0f, +2.0f]`，步进 `0.1f`，磁吸归零中心 `0.0f`）快捷磁吸计算。
     */
    fun computeEvMagneticSnap(
        rawEv: Float,
        minEv: Float = EV_MIN,
        maxEv: Float = EV_MAX,
        stepEv: Float = EV_STEP,
    ): MagneticDialSnapResult = computeMagneticDialSnap(
        rawValue = rawEv,
        minValue = minEv,
        maxValue = maxEv,
        step = stepEv,
        anchors = listOf(EV_ZERO_CENTER),
        deadZone = EV_MAGNETIC_DEAD_ZONE,
        pullZone = EV_MAGNETIC_PULL_ZONE,
        zeroCenterAnchor = EV_ZERO_CENTER,
    )

    /**
     * Pro 变焦倍率磁吸计算（默认锚点 `1.0f / 2.0f / 3.0f`，自动按相机真实焦段范围 `[minZoom, maxZoom]` 钳位过滤）。
     */
    fun computeZoomMagneticSnap(
        rawZoom: Float,
        minZoom: Float,
        maxZoom: Float,
        anchors: List<Float> = DEFAULT_ZOOM_ANCHORS,
    ): MagneticDialSnapResult {
        val safeMin = if (minZoom.isFinite() && minZoom > 0.05f) minZoom else 1.0f
        val safeMax = if (maxZoom.isFinite() && maxZoom >= safeMin) maxZoom else safeMin
        val clampedAnchors = anchors
            .filter { it.isFinite() && it >= safeMin - 1e-4f && it <= safeMax + 1e-4f }
            .map { it.coerceIn(safeMin, safeMax) }
            .distinct()
        val zeroCenter = if (ZOOM_PRIMARY_CENTER in safeMin..safeMax) ZOOM_PRIMARY_CENTER else clampedAnchors.firstOrNull()
        return computeMagneticDialSnap(
            rawValue = rawZoom,
            minValue = safeMin,
            maxValue = safeMax,
            step = ZOOM_STEP,
            anchors = clampedAnchors,
            deadZone = ZOOM_MAGNETIC_DEAD_ZONE,
            pullZone = ZOOM_MAGNETIC_PULL_ZONE,
            zeroCenterAnchor = zeroCenter,
        )
    }

    /**
     * Pro 手动对焦归一化标尺（`[0f, 1f]`）磁吸计算（微距端点 `0f`、中段 `0.5f` 与无穷远 `1f`）。
     */
    fun computeManualFocusMagneticSnap(
        rawNormalized: Float,
    ): MagneticDialSnapResult = computeMagneticDialSnap(
        rawValue = rawNormalized,
        minValue = 0f,
        maxValue = 1f,
        step = MANUAL_FOCUS_STEP,
        anchors = DEFAULT_MANUAL_FOCUS_ANCHORS,
        deadZone = MANUAL_FOCUS_DEAD_ZONE,
        pullZone = MANUAL_FOCUS_PULL_ZONE,
        zeroCenterAnchor = 1.0f,
    )

    /**
     * 计算游标刻度尺上单条刻度的高度、透明度、中心提亮与线宽视觉权重：
     * - 靠近中心准星（`|normalizedDistanceFromCenter| -> 0`）柔和提亮并微增高度与线宽；
     * - 靠近标尺两端边缘（`|normalizedDistanceFromCenter| -> 1`）平滑高斯渐隐，呈现高端光学取景器视窗质感；
     * - 主刻度 > 半档刻度 > 细刻度层次清晰，防御 `NaN`/`Infinity`。
     */
    fun computeTickEmphasis(
        normalizedDistanceFromCenter: Float,
        tickKind: DialTickKind,
        isActiveTick: Boolean = false,
    ): DialTickEmphasis {
        val dist = if (normalizedDistanceFromCenter.isFinite()) {
            abs(normalizedDistanceFromCenter).coerceIn(0f, 1f)
        } else {
            1f
        }
        // 高斯中心聚光 + 边缘平滑渐隐
        val centerFocus = exp((-dist * dist * 4.5).coerceAtLeast(-20.0)).toFloat().coerceIn(0f, 1f)
        val edgeFade = (1f - dist * dist * 0.78f).coerceIn(0.18f, 1f)

        val baseHeight = when (tickKind) {
            DialTickKind.MAJOR -> TICK_HEIGHT_MAJOR
            DialTickKind.HALF -> TICK_HEIGHT_HALF
            DialTickKind.FINE -> TICK_HEIGHT_FINE
        }
        val baseAlpha = when (tickKind) {
            DialTickKind.MAJOR -> 0.88f
            DialTickKind.HALF -> 0.68f
            DialTickKind.FINE -> 0.46f
        }

        val heightBoost = if (isActiveTick) 0.18f else centerFocus * 0.12f
        val heightFraction = (baseHeight * (0.86f + 0.14f * edgeFade) + heightBoost)
            .coerceIn(0.24f, 1.0f)

        val alpha = if (isActiveTick) {
            TICK_MAX_ALPHA
        } else {
            (baseAlpha * edgeFade + centerFocus * 0.22f).coerceIn(TICK_MIN_ALPHA, TICK_MAX_ALPHA)
        }

        val strokeScale = when {
            isActiveTick -> 1.65f
            tickKind == DialTickKind.MAJOR -> 1.15f + centerFocus * 0.20f
            tickKind == DialTickKind.HALF -> 1.05f + centerFocus * 0.10f
            else -> 1.0f
        }.coerceIn(1.0f, 1.65f)

        return DialTickEmphasis(
            heightFraction = heightFraction,
            alpha = alpha,
            centerHighlight = if (isActiveTick) 1f else centerFocus,
            strokeScale = strokeScale,
        )
    }

    /**
     * 格式化稳定等宽（`tnum`）EV 读数：
     * - `0.0 EV`（严禁 `-0.0 EV`）
     * - `+0.7 EV`
     * - `-1.3 EV`
     * - 防御 `NaN` / `Infinity`，安全回退 `"0.0 EV"`。
     */
    fun formatEvReadout(ev: Float): String {
        if (!ev.isFinite()) return "0.0 EV"
        val tenths = (ev * 10f).roundToInt()
        return when {
            tenths == 0 -> "0.0 EV"
            tenths > 0 -> String.format(Locale.US, "+%.1f EV", tenths / 10f)
            else -> String.format(Locale.US, "%.1f EV", tenths / 10f)
        }
    }

    /**
     * 格式化稳定等宽（`tnum`）变焦倍率读数：
     * - 始终输出一位小数加乘号（如 `0.5×`、`1.0×`、`2.0×`、`3.0×`），避免 `1× ↔ 1.1×` 宽度跳动；
     * - 防御 `NaN` / `Infinity` / 非正数，安全回退 `"1.0×"`。
     */
    fun formatZoomReadout(zoomRatio: Float): String {
        if (!zoomRatio.isFinite() || zoomRatio <= 0f) return "1.0×"
        val tenths = (zoomRatio * 10f).roundToInt().coerceAtLeast(1)
        return String.format(Locale.US, "%.1f×", tenths / 10f)
    }

    /**
     * 解析机械快门两段式（半按预压 / 全按释放）声学与触觉耦合包络：
     * - 严格遵守 [AudioModeRespectContract]：静音、震动、免打扰、通话中或媒体音量为 0 时，
     *   `enableAudio` 恒为 `false`、`audioGain` 恒为 `0f`（零外放噪音）；
     * - 半按预压（[ShutterPressStage.HALF_PRESS_PRELOAD]）：仅触发轻柔预压微触觉，零快门音；
     * - 全按释放（[ShutterPressStage.FULL_PRESS_RELEASE]）：输出镜间叶片主脉冲 + 28ms 回弹双段触觉与轻快门声；
     * - 热降级档位（[CraftRenderTier]）：
     *   - `ULTRA`：完整精密触觉与声学包络；
     *   - `BALANCED`：温和收敛约 12% 强度，手感依旧清脆；
     *   - `THERMAL_GUARD`：温和收敛约 28% 强度并保留清晰确认反馈，全力保护整机热裕量且绝不丢失快门响应。
     */
    fun resolveShutterTactileProfile(
        stage: ShutterPressStage,
        audioEnv: AudioEnvironmentSnapshot,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        isProMode: Boolean = true,
    ): ShutterTactileProfile {
        val policy = AudioModeRespectContract.resolveTactilePolicy(audioEnv)
        return resolveShutterTactileProfile(
            stage = stage,
            dispatchPolicy = policy,
            renderTier = renderTier,
            isProMode = isProMode,
        )
    }

    /**
     * 基于已解析的 [TactileDispatchPolicy] 与热降级档位计算机械快门声学与触觉包络。
     */
    fun resolveShutterTactileProfile(
        stage: ShutterPressStage,
        dispatchPolicy: TactileDispatchPolicy,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        isProMode: Boolean = true,
    ): ShutterTactileProfile {
        val thermalHapticFactor = when (renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> 0.88f
            CraftRenderTier.THERMAL_GUARD -> 0.72f
        }
        val thermalAudioFactor = when (renderTier) {
            CraftRenderTier.ULTRA -> 1.0f
            CraftRenderTier.BALANCED -> 0.90f
            CraftRenderTier.THERMAL_GUARD -> 0.76f
        }

        val allowHaptics = dispatchPolicy.playHaptics
        return when (stage) {
            ShutterPressStage.HALF_PRESS_PRELOAD -> {
                val baseHalfScale = if (isProMode) 0.34f else 0.28f
                ShutterTactileProfile(
                    stage = stage,
                    enableHaptics = allowHaptics,
                    hapticScale = if (allowHaptics) (baseHalfScale * thermalHapticFactor).coerceIn(0.15f, 1f) else 0f,
                    reboundHapticScale = 0f,
                    reboundDelayMs = 0,
                    enableAudio = false,
                    audioGain = 0f,
                    renderTier = renderTier,
                )
            }
            ShutterPressStage.FULL_PRESS_RELEASE -> {
                val basePrimary = if (isProMode) 0.86f else 0.78f
                val baseRebound = if (isProMode) 0.74f else 0.42f
                val baseSoundGain = if (isProMode) 0.88f else 0.84f
                val effectiveAudioGain = if (dispatchPolicy.playMechanicalSound) {
                    AudioModeRespectContract.computeVelocityGainScale(
                        baseGain = baseSoundGain * thermalAudioFactor,
                        policyGain = dispatchPolicy.soundGainMultiplier,
                    )
                } else {
                    0f
                }
                val allowAudio = dispatchPolicy.playMechanicalSound && effectiveAudioGain > 0f
                ShutterTactileProfile(
                    stage = stage,
                    enableHaptics = allowHaptics,
                    hapticScale = if (allowHaptics) (basePrimary * thermalHapticFactor).coerceIn(0.20f, 1f) else 0f,
                    reboundHapticScale = if (allowHaptics) (baseRebound * thermalHapticFactor).coerceIn(0.16f, 1f) else 0f,
                    reboundDelayMs = if (isProMode) PRO_SHUTTER_REBOUND_DELAY_MS else 18,
                    enableAudio = allowAudio,
                    audioGain = if (allowAudio) effectiveAudioGain else 0f,
                    renderTier = renderTier,
                )
            }
        }
    }

    /**
     * 便捷静音布尔重载：供外部快速查询静音/响铃与热降级组合下的快门包络。
     */
    fun resolveShutterTactileProfile(
        stage: ShutterPressStage,
        isSilentMode: Boolean,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
        isProMode: Boolean = true,
        hapticsEnabledBySystem: Boolean = true,
    ): ShutterTactileProfile {
        val env = AudioEnvironmentSnapshot(
            ringerMode = if (isSilentMode) SystemRingerMode.SILENT else SystemRingerMode.NORMAL,
            mediaVolumeFraction = if (isSilentMode) 0f else 1f,
            hapticsEnabledBySystem = hapticsEnabledBySystem,
        )
        return resolveShutterTactileProfile(
            stage = stage,
            audioEnv = env,
            renderTier = renderTier,
            isProMode = isProMode,
        )
    }

    private fun quantizeDetentIndex(value: Float, origin: Float, step: Float): Int {
        val raw = ((value - origin) / step)
        return if (raw.isFinite()) raw.roundToInt() else 0
    }

    private fun normalizeZero(value: Float): Float =
        if (!value.isFinite() || abs(value) < 1e-5f) 0f else value
}

/**
 * 光学刻度棘轮触觉评估与防抖节流器（纯 Kotlin 状态机，支持 JVM 单测与 Compose 渲染态复用）：
 * - 仅在真正跨越离散刻度索引、关键锚点或进入磁吸归零中心时发射触觉事件；
 * - 内置最小时间间隔防抖（默认 `24ms`），杜绝高速拖拽时马达持续嗡鸣糊成一片；
 * - 当命中磁吸归零中心（如 `0.0 EV`）时，允许穿透普通细刻度节流窗触发独特的 [DialDetentHapticKind.ZERO_CENTER_DOUBLE_CLICK] 清脆双击确认。
 */
class DialDetentHapticEvaluator(
    private val minIntervalMs: Long = ProOpticalDialAndHapticsContract.DEFAULT_DETENT_MIN_INTERVAL_MS,
    private val zeroCenterMinIntervalMs: Long = ProOpticalDialAndHapticsContract.ZERO_CENTER_CONFIRM_MIN_INTERVAL_MS,
) {
    private var initialized: Boolean = false
    private var lastDetentIndex: Int = 0
    private var lastWasZeroCenter: Boolean = false
    private var lastWasAnchored: Boolean = false
    private var lastAnchorValue: Float? = null
    private var lastEmitMs: Long = Long.MIN_VALUE
    private var lastZeroEmitMs: Long = Long.MIN_VALUE

    /** 重置内部状态（例如开始新一轮拖拽或切换镜头后重新对齐初始位置）。 */
    fun reset(initialSnap: MagneticDialSnapResult? = null) {
        if (initialSnap == null) {
            initialized = false
            lastDetentIndex = 0
            lastWasZeroCenter = false
            lastWasAnchored = false
            lastAnchorValue = null
        } else {
            initialized = true
            lastDetentIndex = initialSnap.detentIndex
            lastWasZeroCenter = initialSnap.isZeroCenter
            lastWasAnchored = initialSnap.isSnappedToAnchor
            lastAnchorValue = initialSnap.nearestAnchor
        }
    }

    /**
     * 评估最新一次磁吸刻度计算结果是否应触发离散棘轮触觉。
     *
     * @param snap 当前帧 [ProOpticalDialAndHapticsContract.computeMagneticDialSnap] 输出；
     * @param nowMs 单调时间戳（毫秒）；
     * @param velocityNormalized 归一化拖动速率 `[0f, 1f]`；
     * @param isMajorDetent 可选标记当前刻度是否为主整档（如整 1.0 EV）。
     */
    fun evaluate(
        snap: MagneticDialSnapResult,
        nowMs: Long,
        velocityNormalized: Float = 0.35f,
        isMajorDetent: Boolean = false,
    ): DialDetentHapticDecision {
        val safeVel = if (velocityNormalized.isFinite()) velocityNormalized.coerceIn(0f, 1f) else 0f

        if (!initialized) {
            initialized = true
            lastDetentIndex = snap.detentIndex
            lastWasZeroCenter = snap.isZeroCenter
            lastWasAnchored = snap.isSnappedToAnchor
            lastAnchorValue = snap.nearestAnchor
            return NO_TRIGGER
        }

        val enteredZeroCenter = snap.isZeroCenter && !lastWasZeroCenter
        val enteredOtherAnchor = snap.isSnappedToAnchor &&
            !snap.isZeroCenter &&
            (!lastWasAnchored || lastAnchorValue != snap.nearestAnchor)
        val crossedDetent = snap.detentIndex != lastDetentIndex

        lastDetentIndex = snap.detentIndex
        lastWasZeroCenter = snap.isZeroCenter
        lastWasAnchored = snap.isSnappedToAnchor
        lastAnchorValue = snap.nearestAnchor

        if (enteredZeroCenter) {
            val zeroAllowed = lastZeroEmitMs == Long.MIN_VALUE ||
                nowMs < lastZeroEmitMs ||
                (nowMs - lastZeroEmitMs) >= zeroCenterMinIntervalMs.coerceAtLeast(0L)
            if (zeroAllowed) {
                lastZeroEmitMs = nowMs
                lastEmitMs = nowMs
                return DialDetentHapticDecision(
                    kind = DialDetentHapticKind.ZERO_CENTER_DOUBLE_CLICK,
                    velocityNormalized = maxOf(safeVel, 0.55f),
                    hapticScale = 0.72f,
                )
            }
            return NO_TRIGGER
        }

        if (!enteredOtherAnchor && !crossedDetent) {
            return NO_TRIGGER
        }

        val intervalOk = lastEmitMs == Long.MIN_VALUE ||
            nowMs < lastEmitMs ||
            (nowMs - lastEmitMs) >= minIntervalMs.coerceAtLeast(0L)
        if (!intervalOk) {
            return NO_TRIGGER
        }

        lastEmitMs = nowMs
        return if (enteredOtherAnchor || isMajorDetent) {
            DialDetentHapticDecision(
                kind = DialDetentHapticKind.MAJOR_DETENT,
                velocityNormalized = (safeVel + 0.25f).coerceIn(0.45f, 1f),
                hapticScale = (0.48f + 0.26f * safeVel).coerceIn(0.48f, 0.76f),
            )
        } else {
            DialDetentHapticDecision(
                kind = DialDetentHapticKind.FINE_TICK,
                velocityNormalized = safeVel,
                hapticScale = (0.24f + 0.34f * safeVel).coerceIn(0.24f, 0.62f),
            )
        }
    }

    companion object {
        private val NO_TRIGGER = DialDetentHapticDecision(
            kind = DialDetentHapticKind.NONE,
            velocityNormalized = 0f,
            hapticScale = 0f,
        )
    }
}
