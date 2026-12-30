package com.lifecamera.app.ui.camera

import java.util.Locale
import kotlin.math.abs
import kotlin.math.pow

/**
 * Pro 模式手动对焦光学三分区：
 * - [MACRO]：微距区（`< 0.35m`），景深极浅，行程精密细腻；
 * - [STANDARD]：常规合焦区（`0.35m..4.5m`），覆盖人像与日常纪实焦段；
 * - [HYPERFOCAL_INFINITY]：超焦距/无穷远区（`> 4.5m` 或 `∞`），景深大幅拓宽。
 */
enum class FocusZone {
    MACRO,
    STANDARD,
    HYPERFOCAL_INFINITY,
}

/**
 * Pro 模式手动对焦实时光学遥测快照（纯 Kotlin 不可变数据模型）：
 * - [normalizedPosition]：归一化镜筒行程位置（`0f` 最近微距 → `1f` 无穷远）；
 * - [diopters]：映射后的镜头屈光度（单位 `1/m`，`0f` 代表无穷远）；
 * - [distanceMeters]：换算后的真实物距（单位：米；`null` 代表 `∞` 无穷远）；
 * - [zone]：光学三分区（微距 / 常规 / 超焦距与无穷远）；
 * - [displayLabel]：`tnum` 等宽数字友好短读数（如 `"0.18m"`、`"1.2m"`、`"3.5m"`、`"∞"`）；
 * - [accessibilityLabel]：TalkBack 中文无障碍播报描述；
 * - [hyperfocalPulse]：是否已进入超焦距/无穷远锁止脉冲区间。
 */
data class FocusTelemetry(
    val normalizedPosition: Float,
    val diopters: Float,
    val distanceMeters: Float?,
    val zone: FocusZone,
    val displayLabel: String,
    val accessibilityLabel: String,
    val hyperfocalPulse: Boolean,
)

/**
 * Halide Mark II / `(Not Boring) Camera` 级 Pro 模式手动对焦光学映射契约（纯 Kotlin，支持 JVM 单元测试）：
 * - 非线性幂次屈光度映射：微距段机械行程宽裕精密、远景段平滑过渡至 `0.0f` 无穷远；
 * - 屈光度转物距与无穷远阈值判定（`<= 0.08f` 归入 `∞`）；
 * - 微距 / 常规 / 超焦距三区分类、`tnum` 展示标签与 TalkBack 中文无障碍描述；
 * - 极克制对焦呼吸微缩放（`1.0f..1.012f` 严格钳位，松手平滑归 `1.0f`，零眩晕感）；
 * - 取景框底部 `1.5dp` 光学景深微标尺区间计算（微距窄景深 → 远景宽景深严格单调拓宽）；
 * - 全链路防御 `NaN` / `Infinity` / 越界 / `minFocusDiopters <= 0f`。
 */
object ManualFocusOpticsContract {

    /** 默认主摄最大近焦屈光度（`10.0 D` ≈ `0.10m` 最近对焦距离）。 */
    const val DEFAULT_MIN_FOCUS_DIOPTERS: Float = 10.0f

    /** 无穷远屈光度判定阈值（低于或等于该值视为光学无穷远 `∞`）。 */
    const val INFINITY_DIOPTER_THRESHOLD: Float = 0.08f

    /** 微距区上限距离（米，严格 `< 0.35m` 为微距区）。 */
    const val MACRO_ZONE_MAX_METERS: Float = 0.35f

    /** 常规区上限距离（米，`0.35m..4.5m` 为常规区，`> 4.5m` 为超焦距/无穷远区）。 */
    const val STANDARD_ZONE_MAX_METERS: Float = 4.5f

    /** 光学螺旋镜筒非线性幂次指数（微距行程更细腻，远景平滑收敛至无穷远）。 */
    const val HELICOID_POWER_EXPONENT: Float = 2.2f

    /** 转动对焦环时的模拟呼吸缩放上限（严格钳位在 `1.0f..1.012f`，克制零眩晕）。 */
    const val BREATHING_MAX_SCALE: Float = 1.012f

    /** 对焦距离微浮标停止旋转后的驻留时长（与 EV / 焦段微胶囊统一为 900ms）。 */
    const val FOCUS_CAPSULE_HOLD_AFTER_STOP_MS: Long = 900L

    /** 取景框底部极细光学景深微标尺线高（dp）。 */
    const val DOF_RULER_STROKE_DP: Float = 1.5f

    /** 光学景深标尺微距端最小带宽占比与无穷远端最大带宽占比。 */
    const val MIN_DOF_BAND_WIDTH: Float = 0.06f
    const val MAX_DOF_BAND_WIDTH: Float = 0.42f

    /** 无穷远光学符号。 */
    const val INFINITY_SYMBOL: String = "∞"

    /**
     * 安全归一化输入位置至 `[0f, 1f]`：
     * - `NaN` 安全回退至 `0.5f`；
     * - `-Infinity` / `< 0f` 钳位至 `0f`；
     * - `+Infinity` / `> 1f` 钳位至 `1f`。
     */
    fun sanitizeNormalized(normalized: Float): Float {
        if (normalized.isNaN()) return 0.5f
        return normalized.coerceIn(0f, 1f)
    }

    /**
     * 将归一化对焦位置（`0f` 微距 → `1f` 无穷远）非线性映射为镜头屈光度（单位 `1/m`）：
     * - 采用 `minFocusDiopters * (1 - t)^p`（`p = 2.2`）光学螺旋映射：
     *   - `t = 0f` 时输出 `minFocusDiopters`（最近微距）；
     *   - `t = 1f` 时平滑收敛至 `0.0f`（无穷远）；
     *   - 微距段单位行程对应极细微距离变化，远景段平滑过渡至超焦距与无穷远。
     * - 对 `NaN` / `Infinity` / 越界及 `minFocusDiopters <= 0f` 全面安全防御。
     */
    fun mapNormalizedToDiopters(
        normalized: Float,
        minFocusDiopters: Float = DEFAULT_MIN_FOCUS_DIOPTERS,
    ): Float {
        if (!minFocusDiopters.isFinite() || minFocusDiopters <= 0f) return 0f
        val t = sanitizeNormalized(normalized)
        if (t >= 1f) return 0f
        if (t <= 0f) return minFocusDiopters
        val inverted = (1.0 - t.toDouble()).coerceIn(0.0, 1.0)
        val mapped = (minFocusDiopters.toDouble() * inverted.pow(HELICOID_POWER_EXPONENT.toDouble())).toFloat()
        if (!mapped.isFinite() || mapped <= 0f) return 0f
        return mapped.coerceIn(0f, minFocusDiopters)
    }

    /**
     * 将镜头屈光度（`1/m`）转换为真实物距（米）：
     * - 非有限值或 `diopters <= INFINITY_DIOPTER_THRESHOLD`（`0.08f`）返回 `null`（代表 `∞` 无穷远）；
     * - 其余返回精确正实数物距 `1.0f / diopters`。
     */
    fun dioptersToDistanceMeters(diopters: Float): Float? {
        if (!diopters.isFinite() || diopters <= INFINITY_DIOPTER_THRESHOLD) return null
        val meters = 1.0f / diopters
        return if (meters.isFinite() && meters > 0f) meters else null
    }

    /**
     * 根据物距（`null` 表示 `∞`）解析光学三分区：
     * - `< 0.35m` → [FocusZone.MACRO]
     * - `0.35m..4.5m` → [FocusZone.STANDARD]
     * - `> 4.5m` 或 `null` → [FocusZone.HYPERFOCAL_INFINITY]
     */
    fun resolveFocusZone(distanceMeters: Float?): FocusZone {
        if (distanceMeters == null || !distanceMeters.isFinite()) {
            return FocusZone.HYPERFOCAL_INFINITY
        }
        return when {
            distanceMeters < MACRO_ZONE_MAX_METERS -> FocusZone.MACRO
            distanceMeters <= STANDARD_ZONE_MAX_METERS -> FocusZone.STANDARD
            else -> FocusZone.HYPERFOCAL_INFINITY
        }
    }

    /**
     * 格式化 `tnum` 等宽数字友好的克制对焦距离展示标签（严禁百分制进度分母）：
     * - `null` → `"∞"`
     * - `< 1.0m` → 两位小数（如 `"0.18m"`、`"0.42m"`）
     * - `1.0m..9.95m` → 一位小数（如 `"1.2m"`、`"3.5m"`）
     * - `>= 9.95m` → 整数米（如 `"10m"`、`"12m"`）
     */
    fun formatDistanceLabel(distanceMeters: Float?): String {
        if (distanceMeters == null || !distanceMeters.isFinite() || distanceMeters <= 0f) {
            return INFINITY_SYMBOL
        }
        return when {
            distanceMeters < 1.0f -> String.format(Locale.US, "%.2fm", distanceMeters)
            distanceMeters < 9.95f -> String.format(Locale.US, "%.1fm", distanceMeters)
            else -> String.format(Locale.US, "%.0fm", distanceMeters)
        }
    }

    /**
     * 构造符合中文自然口语与无障碍红线的 TalkBack 播报文案：
     * - 无穷远：`"手动对焦，无穷远"`
     * - 微距：`"手动对焦，微距 0.18 米"`
     * - 常规：`"手动对焦，常规 1.2 米"`
     * - 超焦距：`"手动对焦，超焦距 6.5 米"`
     */
    fun buildAccessibilityLabel(zone: FocusZone, displayLabel: String): String {
        if (displayLabel == INFINITY_SYMBOL) {
            return "手动对焦，无穷远"
        }
        val numeric = displayLabel.removeSuffix("m")
        return when (zone) {
            FocusZone.MACRO -> "手动对焦，微距 $numeric 米"
            FocusZone.STANDARD -> "手动对焦，常规 $numeric 米"
            FocusZone.HYPERFOCAL_INFINITY -> "手动对焦，超焦距 $numeric 米"
        }
    }

    /**
     * 一站式解析当前归一化对焦位置的完整光学遥测数据。
     */
    fun resolveFocusTelemetry(
        normalized: Float,
        minFocusDiopters: Float = DEFAULT_MIN_FOCUS_DIOPTERS,
    ): FocusTelemetry {
        val safeNorm = sanitizeNormalized(normalized)
        val diopters = mapNormalizedToDiopters(safeNorm, minFocusDiopters)
        val distanceMeters = dioptersToDistanceMeters(diopters)
        val zone = resolveFocusZone(distanceMeters)
        val displayLabel = formatDistanceLabel(distanceMeters)
        val accessibilityLabel = buildAccessibilityLabel(zone, displayLabel)
        val hyperfocalPulse = zone == FocusZone.HYPERFOCAL_INFINITY
        return FocusTelemetry(
            normalizedPosition = safeNorm,
            diopters = diopters,
            distanceMeters = distanceMeters,
            zone = zone,
            displayLabel = displayLabel,
            accessibilityLabel = accessibilityLabel,
            hyperfocalPulse = hyperfocalPulse,
        )
    }

    /**
     * 格式化 Pro 取景器 900ms 悬浮微浮标文案（如 `"MF · 0.42m"` 或 `"MF · ∞"`）。
     */
    fun formatCapsuleLabel(telemetry: FocusTelemetry): String =
        "MF · ${telemetry.displayLabel}"

    /**
     * 判定本次对焦旋动是否跨入微距临界点或超焦距/无穷远锁止点，用于触发细腻机械限位微震。
     */
    fun didCrossMechanicalDetent(
        previous: FocusTelemetry,
        current: FocusTelemetry,
    ): Boolean {
        val enteredMacro = previous.zone != FocusZone.MACRO && current.zone == FocusZone.MACRO
        val enteredHyperfocal = previous.zone != FocusZone.HYPERFOCAL_INFINITY &&
            current.zone == FocusZone.HYPERFOCAL_INFINITY
        val lockedInfinity = previous.distanceMeters != null && current.distanceMeters == null
        return enteredMacro || enteredHyperfocal || lockedInfinity
    }

    /**
     * 计算转动手动对焦齿环时的极克制模拟光学呼吸缩放比例：
     * - 严格钳位在 `[1.0f, 1.012f]`，呈现细腻镜片组呼吸感且零眩晕；
     * - 松手（`isDragging == false`）或非有限增量时立即返回 `1.0f`。
     */
    fun computeFocusPullBreathingScale(
        normalizedDelta: Float,
        isDragging: Boolean,
    ): Float {
        if (!isDragging || !normalizedDelta.isFinite()) return 1.0f
        val magnitude = abs(normalizedDelta).coerceIn(0f, 1f)
        val maxBoost = BREATHING_MAX_SCALE - 1.0f
        val boost = (magnitude * 0.18f).coerceIn(0f, maxBoost)
        return (1.0f + boost).coerceIn(1.0f, BREATHING_MAX_SCALE)
    }

    /**
     * 计算取景框底部极细 `1.5dp` 光学景深微标尺上的合焦起止比例 `Pair(start, end)`：
     * - 微距段（`normalized -> 0f`）呈窄景深（`0.06f`）；
     * - 远景/超焦距段（`normalized -> 1f`）呈宽景深（`0.42f`）；
     * - 带宽 `end - start` 随对焦距离严格单调拓宽，且始终安全约束在 `[0f, 1f]` 内并包含当前合焦点。
     */
    fun computeDepthOfFieldBand(normalized: Float): Pair<Float, Float> {
        val t = sanitizeNormalized(normalized)
        val bandWidth = (
            MIN_DOF_BAND_WIDTH +
                (MAX_DOF_BAND_WIDTH - MIN_DOF_BAND_WIDTH) * t.toDouble().pow(1.6).toFloat()
            ).coerceIn(MIN_DOF_BAND_WIDTH, MAX_DOF_BAND_WIDTH)
        val maxStart = (1.0f - bandWidth).coerceAtLeast(0f)
        val start = (t - bandWidth * 0.5f).coerceIn(0f, maxStart)
        val end = (start + bandWidth).coerceIn(start, 1.0f)
        return start to end
    }
}
