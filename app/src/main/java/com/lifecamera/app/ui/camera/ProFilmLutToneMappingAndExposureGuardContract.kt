package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pro 相机三档热降级实时预览色彩管线预算快照（纯 Kotlin 不可变常量，零每帧堆分配）：
 * - [tier]：当前生效的渲染分级档位（[CraftRenderTier.ULTRA] / [CraftRenderTier.BALANCED] / [CraftRenderTier.THERMAL_GUARD]）；
 * - [targetPreviewFps]：取景器目标帧率（全档位维持 `120fps` 丝滑取景预算）；
 * - [enableCoreFilmColorMatrix]：是否保留核心胶片 4×5 色准矩阵（全档位恒为 `true`，确保成片与取景器所见即所得）；
 * - [enableToneRollOffGuard]：是否启用高光滚降与暗部保底动态范围保护（全档位恒为 `true`）；
 * - [enableFilmGrainOverlay]：是否启用实时预览有机银盐颗粒附加层（`THERMAL_GUARD` 自动关闭）；
 * - [enableChromaticDispersionAndHalation]：是否启用重型色散与红橙高光微晕附加层（`BALANCED` / `THERMAL_GUARD` 自动关闭）；
 * - [grainBudgetScale]：颗粒层强度预算缩放因子（`1.0f` / `0.5f` / `0.0f`）；
 * - [halationBudgetScale]：微晕/色散层强度预算缩放因子（`1.0f` / `0.0f` / `0.0f`）；
 * - [colorMatrix4x5PrecisionPassCount]：单帧色彩变换 Pass 数（锁定为单 Pass 原生 `RenderEffect`，零额外离屏拷贝）。
 */
data class ProColorPipelineBudget(
    val tier: CraftRenderTier,
    val targetPreviewFps: Int,
    val enableCoreFilmColorMatrix: Boolean,
    val enableToneRollOffGuard: Boolean,
    val enableFilmGrainOverlay: Boolean,
    val enableChromaticDispersionAndHalation: Boolean,
    val grainBudgetScale: Float,
    val halationBudgetScale: Float,
    val colorMatrix4x5PrecisionPassCount: Int,
)

/**
 * Pro 相机胶片高光滚降与暗部保底色调映射规格（纯 Kotlin 不可变快照）：
 * - [style]：当前胶片色系（`CLASSIC` / `WES` / `FUJI` / `BW`）；
 * - [exposureEv]：经清洗与钳位后的当前曝光补偿值（`[-3.0f, +3.0f]` EV）；
 * - [highlightShoulderKnee]：高光柔和肩部滚降起始拐点（正 EV 时适度前移以防过曝死白）；
 * - [highlightRollOffSlope]：高光 S-Curve 肩部保护压缩斜率系数；
 * - [highlightCeiling]：高光渐近安全上限（严格 `< 1.0f`，杜绝硬切死白）；
 * - [shadowBlackFloor]：暗部黑位安全抬升底线（严格 `> 0.0f`，杜绝死黑吞细节）；
 * - [shadowToeLift]：暗部趾区（Toe）温和提亮曲率；
 * - [skinToneSaturationGuard]：肤色中亮调区域饱和度安全收敛系数（`[0.72f, 1.0f]`，防偏脏与过饱和溢色）；
 * - [effectiveGrainStrength]：经热降级预算调制后的实时预览颗粒强度；
 * - [effectiveHalationStrength]：经热降级预算调制后的实时预览微晕强度；
 * - [renderTier]：当前生效热降级档位。
 */
data class FilmToneRollOffSpec(
    val style: FilmStyle,
    val exposureEv: Float,
    val highlightShoulderKnee: Float,
    val highlightRollOffSlope: Float,
    val highlightCeiling: Float,
    val shadowBlackFloor: Float,
    val shadowToeLift: Float,
    val skinToneSaturationGuard: Float,
    val effectiveGrainStrength: Float,
    val effectiveHalationStrength: Float,
    val renderTier: CraftRenderTier,
)

/**
 * 单像素胶片色调映射与肤色保护评估输出快照。
 */
data class FilmToneRollOffResult(
    val inputLuma: Float,
    val outputLuma: Float,
    val mappedRgb: FilmColorRgb,
    val highlightCompressionApplied: Boolean,
    val shadowFloorProtected: Boolean,
    val skinToneGuardApplied: Boolean,
)

/**
 * Pro 滚花拨盘曝光与对焦微步进平滑防抖规格（纯 Kotlin 不可变配置）：
 * - [evStepSize]：标准摄影亚档位步长（默认 `1/3 EV`）；
 * - [minEvStepIndex] / [maxEvStepIndex]：合法 EV 档位索引闭区间（默认 `-6..+6`，对应 `-2.0 EV..+2.0 EV`）；
 * - [evHysteresisDeadbandRatio]：档位边界滞回死区占比（相对半档之上额外门槛，默认 `0.22f`，即需越过 `0.72` 档才切档，彻底消除边界抖动）；
 * - [focusMacroExponent]：手动对焦光学螺旋幂次指数（`> 1.5f`，近景微距更细腻、远景更快平滑直达 `∞`）；
 * - [focusStepCount]：对焦环微步进离散量化总档数（默认 `72` 步 = 24 齿 × 3 微步，与光学刻度及触觉完全同步）；
 * - [focusHysteresisDeadband]：对焦环归一化微小抖动死区；
 * - [focusInfinitySnapThreshold]：远景吸附至光学无穷远 `∞` 的归一化阈值。
 */
data class ProDialMicroStepSpec(
    val evStepSize: Float = ProFilmLutToneMappingAndExposureGuardContract.DEFAULT_EV_STEP_SIZE,
    val minEvStepIndex: Int = ProFilmLutToneMappingAndExposureGuardContract.DEFAULT_MIN_EV_STEP_INDEX,
    val maxEvStepIndex: Int = ProFilmLutToneMappingAndExposureGuardContract.DEFAULT_MAX_EV_STEP_INDEX,
    val evHysteresisDeadbandRatio: Float = ProFilmLutToneMappingAndExposureGuardContract.DEFAULT_EV_HYSTERESIS_DEADBAND_RATIO,
    val focusMacroExponent: Float = ProFilmLutToneMappingAndExposureGuardContract.DEFAULT_FOCUS_MACRO_EXPONENT,
    val focusStepCount: Int = ProFilmLutToneMappingAndExposureGuardContract.DEFAULT_FOCUS_STEP_COUNT,
    val focusHysteresisDeadband: Float = ProFilmLutToneMappingAndExposureGuardContract.DEFAULT_FOCUS_HYSTERESIS_DEADBAND,
    val focusInfinitySnapThreshold: Float = ProFilmLutToneMappingAndExposureGuardContract.DEFAULT_FOCUS_INFINITY_SNAP_THRESHOLD,
)

/**
 * `1/3 EV` 曝光滚轮微步进滞回量化结果（与光学 `tnum` 显示及触觉脉冲 100% 同步）。
 */
data class ExposureMicroStepResult(
    val stepIndex: Int,
    val evValue: Float,
    val displayLabel: String,
    val compactLabel: String,
    val didStepChange: Boolean,
    val didCrossZeroDetent: Boolean,
    val isMajorStop: Boolean,
)

/**
 * 手动对焦齿环微步进非线性距离量化结果（近密远疏直达 `∞`，与 `tnum` 读数及触觉同步）。
 */
data class FocusDistanceMicroStepResult(
    val quantizedNormalized: Float,
    val curvedNormalized: Float,
    val diopters: Float,
    val distanceMeters: Float?,
    val displayLabel: String,
    val zone: FocusZone,
    val isInfinity: Boolean,
    val didStepChange: Boolean,
)

/**
 * 第 94 轮 Pro 相机胶片色彩管线动态范围保护、曝光补偿微步进与热降级渲染预算纯 Kotlin 契约
 * （零 Android / Compose 运行时依赖，零每帧堆分配，支持全维度 JVM 单元测试）：
 *
 * 1. **胶片高光滚降与暗部保底（[resolveFilmToneRollOffSpec] / [evaluateFilmToneRollOff] / [evaluateFilmToneRollOffRgb]）**：
 *    - 采用严格单调递增、连续平滑的胶片 S-Curve（趾区微抬 + 肩部渐近滚降），确保任意 EV 与胶片色系下：
 *      - 高光自然滚降并严格受限于 `< 1.0f` 安全天花板（零死白）；
 *      - 暗部黑位保底严格 `> 0.0f`（零死黑）；
 *      - 肤色中亮调区域自动施加饱和度保护，防止暖/冷 LUT 或正负 EV 下偏脏或溢色；
 *    - 可通过 [buildGuardedColorMatrix4x5] 直接合成单 Pass 原生 `ColorMatrix` 4×5 矩阵供实时取景零分配缓存复用。
 * 2. **三档热降级实时预览管线预算（[budgetFor]）**：
 *    - `ULTRA`：全量胶片色准 + 高光暗部保护 + 有机颗粒 + 高光微晕/色散；
 *    - `BALANCED`：保留核心胶片色准 + 高光暗部保护 + 半幅轻量颗粒，关闭重型色散/微晕；
 *    - `THERMAL_GUARD`：自动关闭全部重型颗粒与色散/微晕附加层，100% 保留核心胶片色准与动态范围保护，确保 120fps 流畅取景。
 * 3. **滚花拨盘曝光与对焦微步进平滑防抖（[quantizeExposureStep] / [quantizeFocusDistance]）**：
 *    - `1/3 EV` 滞回死区防边界反复跳变，精确同步 `tnum` 刻度与触觉；
 *    - 手动对焦近景微距细腻、远景平滑加速直达 `∞`，消除微小手抖跳字。
 */
object ProFilmLutToneMappingAndExposureGuardContract {

    // ---- 色调映射与动态范围保护常量 ----

    const val MIN_EXPOSURE_EV_CLAMP: Float = -3.0f
    const val MAX_EXPOSURE_EV_CLAMP: Float = 3.0f

    const val MIN_SHADOW_BLACK_FLOOR: Float = 0.006f
    const val MAX_SHADOW_BLACK_FLOOR: Float = 0.045f

    const val MIN_HIGHLIGHT_CEILING: Float = 0.94f
    const val MAX_HIGHLIGHT_CEILING: Float = 0.994f

    const val MIN_SHOULDER_KNEE: Float = 0.55f
    const val MAX_SHOULDER_KNEE: Float = 0.85f

    const val MIN_ROLL_OFF_SLOPE: Float = 0.12f
    const val MAX_ROLL_OFF_SLOPE: Float = 0.85f

    const val MAX_SHADOW_TOE_LIFT: Float = 0.18f

    const val MIN_SKIN_TONE_SATURATION_GUARD: Float = 0.72f
    const val MAX_SKIN_TONE_SATURATION_GUARD: Float = 1.0f

    // ---- 三档预览管线目标帧率 ----

    const val TARGET_PREVIEW_FPS: Int = 120

    // ---- 滚花拨盘曝光与对焦微步进常量 ----

    const val DEFAULT_EV_STEP_SIZE: Float = 1f / 3f
    const val DEFAULT_MIN_EV_STEP_INDEX: Int = -6
    const val DEFAULT_MAX_EV_STEP_INDEX: Int = 6
    const val DEFAULT_EV_HYSTERESIS_DEADBAND_RATIO: Float = 0.22f
    const val MAX_EV_HYSTERESIS_DEADBAND_RATIO: Float = 0.45f

    const val DEFAULT_FOCUS_MACRO_EXPONENT: Float = 2.25f
    const val MIN_FOCUS_MACRO_EXPONENT: Float = 1.4f
    const val MAX_FOCUS_MACRO_EXPONENT: Float = 3.5f

    const val DEFAULT_FOCUS_STEP_COUNT: Int = 72
    const val DEFAULT_FOCUS_HYSTERESIS_DEADBAND: Float = 0.004f
    const val DEFAULT_FOCUS_INFINITY_SNAP_THRESHOLD: Float = 0.965f

    val DEFAULT_DIAL_MICRO_STEP_SPEC: ProDialMicroStepSpec = ProDialMicroStepSpec()

    // ---- 零每帧分配预置三档预览渲染预算常量 ----

    private val ULTRA_COLOR_BUDGET = ProColorPipelineBudget(
        tier = CraftRenderTier.ULTRA,
        targetPreviewFps = TARGET_PREVIEW_FPS,
        enableCoreFilmColorMatrix = true,
        enableToneRollOffGuard = true,
        enableFilmGrainOverlay = true,
        enableChromaticDispersionAndHalation = true,
        grainBudgetScale = 1.0f,
        halationBudgetScale = 1.0f,
        colorMatrix4x5PrecisionPassCount = 1,
    )

    private val BALANCED_COLOR_BUDGET = ProColorPipelineBudget(
        tier = CraftRenderTier.BALANCED,
        targetPreviewFps = TARGET_PREVIEW_FPS,
        enableCoreFilmColorMatrix = true,
        enableToneRollOffGuard = true,
        enableFilmGrainOverlay = true,
        enableChromaticDispersionAndHalation = false,
        grainBudgetScale = 0.5f,
        halationBudgetScale = 0.0f,
        colorMatrix4x5PrecisionPassCount = 1,
    )

    private val THERMAL_GUARD_COLOR_BUDGET = ProColorPipelineBudget(
        tier = CraftRenderTier.THERMAL_GUARD,
        targetPreviewFps = TARGET_PREVIEW_FPS,
        enableCoreFilmColorMatrix = true,
        enableToneRollOffGuard = true,
        enableFilmGrainOverlay = false,
        enableChromaticDispersionAndHalation = false,
        grainBudgetScale = 0.0f,
        halationBudgetScale = 0.0f,
        colorMatrix4x5PrecisionPassCount = 1,
    )

    /**
     * 返回指定热降级档位对应的 Pro 实时预览色彩管线预算（零分配单例复用）。
     */
    fun budgetFor(renderTier: CraftRenderTier): ProColorPipelineBudget = when (renderTier) {
        CraftRenderTier.ULTRA -> ULTRA_COLOR_BUDGET
        CraftRenderTier.BALANCED -> BALANCED_COLOR_BUDGET
        CraftRenderTier.THERMAL_GUARD -> THERMAL_GUARD_COLOR_BUDGET
    }

    /**
     * 根据胶片色系、当前曝光补偿 EV 与热降级档位，解析高光滚降与暗部保底规格：
     * - 正 EV 时自动适度前移高光肩部拐点并强化滚降斜率，防止过曝死白；
     * - 负 EV 时适度抬升暗部黑位与趾区细节，防止欠曝死黑；
     * - 全量防御 `NaN` / `±Infinity` / 越界 EV。
     */
    fun resolveFilmToneRollOffSpec(
        style: FilmStyle,
        exposureEv: Float = 0f,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): FilmToneRollOffSpec {
        val safeEv = sanitizeExposureEv(exposureEv)
        val profile = FilmColorScienceContract.profileFor(style)
        val budget = budgetFor(renderTier)

        val baseKnee: Float
        val baseSlope: Float
        val baseCeiling: Float
        val baseBlackFloor: Float
        val baseToeLift: Float
        val baseSkinGuard: Float

        when (style) {
            FilmStyle.CLASSIC -> {
                baseKnee = 0.74f
                baseSlope = 0.24f
                baseCeiling = 0.990f
                baseBlackFloor = 0.008f
                baseToeLift = 0.04f
                baseSkinGuard = 0.94f
            }
            FilmStyle.WES -> {
                // Kodak Portra 暖调：奶油高光滚降 + 强肤色通透防溢色保护
                baseKnee = 0.70f
                baseSlope = 0.34f
                baseCeiling = 0.984f
                baseBlackFloor = 0.014f
                baseToeLift = 0.075f
                baseSkinGuard = 0.84f
            }
            FilmStyle.FUJI -> {
                // Classic Chrome 青绿日系：克制高光肩部 + 稳健暗部青灰保底
                baseKnee = 0.71f
                baseSlope = 0.30f
                baseCeiling = 0.986f
                baseBlackFloor = 0.012f
                baseToeLift = 0.065f
                baseSkinGuard = 0.88f
            }
            FilmStyle.BW -> {
                // Ilford HP5 银盐黑白：更柔和的宽肩滚降 + 片基黑位保底防死黑
                baseKnee = 0.68f
                baseSlope = 0.40f
                baseCeiling = 0.982f
                baseBlackFloor = 0.016f
                baseToeLift = 0.085f
                baseSkinGuard = 1.0f
            }
        }

        // 正 EV 强化高光保护（拐点前移、斜率略增、天花板微收），负 EV 强化暗部保底
        val positiveEvRatio = (safeEv.coerceAtLeast(0f) / MAX_EXPOSURE_EV_CLAMP).coerceIn(0f, 1f)
        val negativeEvRatio = ((-safeEv).coerceAtLeast(0f) / MAX_EXPOSURE_EV_CLAMP).coerceIn(0f, 1f)

        val knee = (baseKnee - positiveEvRatio * 0.08f).coerceIn(MIN_SHOULDER_KNEE, MAX_SHOULDER_KNEE)
        val slope = (baseSlope + positiveEvRatio * 0.18f).coerceIn(MIN_ROLL_OFF_SLOPE, MAX_ROLL_OFF_SLOPE)
        val ceiling = (baseCeiling - positiveEvRatio * 0.008f).coerceIn(MIN_HIGHLIGHT_CEILING, MAX_HIGHLIGHT_CEILING)
        val blackFloor = (baseBlackFloor + negativeEvRatio * 0.010f).coerceIn(MIN_SHADOW_BLACK_FLOOR, MAX_SHADOW_BLACK_FLOOR)
        val toeLift = (baseToeLift + negativeEvRatio * 0.045f).coerceIn(0f, MAX_SHADOW_TOE_LIFT)

        // 极端 EV 下略微收紧肤色饱和度保护系数，避免肤色过曝发黄或欠曝发脏
        val evMagnitudeRatio = (abs(safeEv) / MAX_EXPOSURE_EV_CLAMP).coerceIn(0f, 1f)
        val skinGuard = if (profile.isMonochrome) {
            1.0f
        } else {
            (baseSkinGuard - evMagnitudeRatio * 0.08f).coerceIn(
                MIN_SKIN_TONE_SATURATION_GUARD,
                MAX_SKIN_TONE_SATURATION_GUARD,
            )
        }

        return FilmToneRollOffSpec(
            style = style,
            exposureEv = safeEv,
            highlightShoulderKnee = knee,
            highlightRollOffSlope = slope,
            highlightCeiling = ceiling,
            shadowBlackFloor = blackFloor,
            shadowToeLift = toeLift,
            skinToneSaturationGuard = skinGuard,
            effectiveGrainStrength = (profile.grainStrength * budget.grainBudgetScale)
                .coerceIn(0f, FilmColorScienceContract.MAX_GRAIN_STRENGTH),
            effectiveHalationStrength = (profile.halationStrength * budget.halationBudgetScale)
                .coerceIn(0f, 1f),
            renderTier = renderTier,
        )
    }

    /**
     * 纯标量柔和胶片 S-Curve 高光滚降与暗部保底求值（零堆分配）：
     * - 全域严格单调递增（任意有限 `0 <= x1 < x2` 恒有 `out(x1) < out(x2)`）；
     * - 暗部严格保底 `>= shadowBlackFloor > 0f`（永不死黑）；
     * - 高光渐近收敛并严格 `<= highlightCeiling < 1.0f`（即使输入过曝 `> 1.0f` 或 `+Infinity` 也永不死白）；
     * - `NaN` / `-Infinity` / 负输入安全回退至 `shadowBlackFloor`。
     */
    fun evaluateFilmToneRollOff(
        inputLuma: Float,
        spec: FilmToneRollOffSpec,
    ): Float {
        val floor = sanitizeFinite(spec.shadowBlackFloor, MIN_SHADOW_BLACK_FLOOR)
            .coerceIn(MIN_SHADOW_BLACK_FLOOR, MAX_SHADOW_BLACK_FLOOR)
        val ceiling = sanitizeFinite(spec.highlightCeiling, MAX_HIGHLIGHT_CEILING)
            .coerceIn(maxOf(MIN_HIGHLIGHT_CEILING, floor + 0.5f), MAX_HIGHLIGHT_CEILING)
        val knee = sanitizeFinite(spec.highlightShoulderKnee, 0.72f)
            .coerceIn(MIN_SHOULDER_KNEE, MAX_SHOULDER_KNEE)
        val slope = sanitizeFinite(spec.highlightRollOffSlope, 0.30f)
            .coerceIn(MIN_ROLL_OFF_SLOPE, MAX_ROLL_OFF_SLOPE)
        val toeLift = sanitizeFinite(spec.shadowToeLift, 0.05f)
            .coerceIn(0f, MAX_SHADOW_TOE_LIFT)

        if (inputLuma.isNaN() || inputLuma <= 0f) {
            return floor
        }
        if (inputLuma.isInfinite()) {
            return if (inputLuma > 0f) ceiling else floor
        }

        // 1. 肩部高光平滑渐近滚降：r(x) ∈ [0, 1)，在 x = knee 处连续且全区间严格单调递增
        val rolled: Float = if (inputLuma <= knee) {
            inputLuma
        } else {
            val t = (inputLuma - knee).toDouble()
            val headroom = (1.0 - knee.toDouble()).coerceAtLeast(1e-4)
            val kneeScale = headroom * (1.0 + slope.toDouble())
            (knee.toDouble() + headroom * (t / (t + kneeScale))).toFloat()
        }.coerceIn(0f, 1f)

        // 2. 趾区温和暗部提亮：g(u) = u + a * u * (1 - u)^2，因 a <= 0.18 < 3.0，导数 g'(u) >= 0.94 > 0 严格单调
        val oneMinusU = 1f - rolled
        val lifted = (rolled + toeLift * rolled * oneMinusU * oneMinusU).coerceIn(0f, 1f)

        // 3. 线性映射至 [floor, ceiling]，彻底隔离死黑与死白
        return (floor + (ceiling - floor) * lifted).coerceIn(floor, ceiling)
    }

    /**
     * 对 RGB 像素施加完整胶片色调映射（含高光滚降、暗部保底、黑白严格中性与肤色饱和度安全保护）。
     */
    fun evaluateFilmToneRollOffRgb(
        r: Float,
        g: Float,
        b: Float,
        spec: FilmToneRollOffSpec,
    ): FilmToneRollOffResult {
        val sr = sanitizeNonNegativeInput(r)
        val sg = sanitizeNonNegativeInput(g)
        val sb = sanitizeNonNegativeInput(b)

        val profile = FilmColorScienceContract.profileFor(spec.style)
        val inputLuma = (
            FilmColorScienceContract.BT709_LUMA_R * sr +
                FilmColorScienceContract.BT709_LUMA_G * sg +
                FilmColorScienceContract.BT709_LUMA_B * sb
            ).coerceAtLeast(0f)

        val mappedLuma = evaluateFilmToneRollOff(inputLuma, spec)

        if (profile.isMonochrome) {
            return FilmToneRollOffResult(
                inputLuma = inputLuma,
                outputLuma = mappedLuma,
                mappedRgb = FilmColorRgb(mappedLuma, mappedLuma, mappedLuma),
                highlightCompressionApplied = inputLuma > spec.highlightShoulderKnee,
                shadowFloorProtected = inputLuma <= spec.shadowBlackFloor * 1.5f,
                skinToneGuardApplied = false,
            )
        }

        // 先对三通道分别执行单调滚降，兼顾高光柔和去饱和（类似真实胶片高光自然发白而不色偏）
        var outR = evaluateFilmToneRollOff(sr, spec)
        var outG = evaluateFilmToneRollOff(sg, spec)
        var outB = evaluateFilmToneRollOff(sb, spec)

        // 肤色区域（暖红橙黄象限、中等色度、中亮调）柔和保护饱和度，防止过饱和或发脏
        val isSkinToneRegion = isLikelySkinTone(sr, sg, sb, inputLuma)
        val skinGuard = sanitizeFinite(spec.skinToneSaturationGuard, 0.90f)
            .coerceIn(MIN_SKIN_TONE_SATURATION_GUARD, MAX_SKIN_TONE_SATURATION_GUARD)
        if (isSkinToneRegion && skinGuard < 0.999f) {
            val lumaOut = (
                FilmColorScienceContract.BT709_LUMA_R * outR +
                    FilmColorScienceContract.BT709_LUMA_G * outG +
                    FilmColorScienceContract.BT709_LUMA_B * outB
                ).coerceIn(spec.shadowBlackFloor, spec.highlightCeiling)
            outR = lumaOut + (outR - lumaOut) * skinGuard
            outG = lumaOut + (outG - lumaOut) * skinGuard
            outB = lumaOut + (outB - lumaOut) * skinGuard
        }

        val floor = spec.shadowBlackFloor.coerceIn(MIN_SHADOW_BLACK_FLOOR, MAX_SHADOW_BLACK_FLOOR)
        val ceiling = spec.highlightCeiling.coerceIn(
            maxOf(MIN_HIGHLIGHT_CEILING, floor + 0.5f),
            MAX_HIGHLIGHT_CEILING,
        )
        val safeRgb = FilmColorRgb(
            r = outR.coerceIn(floor, ceiling),
            g = outG.coerceIn(floor, ceiling),
            b = outB.coerceIn(floor, ceiling),
        )
        val finalLuma = FilmColorScienceContract.computeLuminance(safeRgb).coerceIn(floor, ceiling)

        return FilmToneRollOffResult(
            inputLuma = inputLuma,
            outputLuma = finalLuma,
            mappedRgb = safeRgb,
            highlightCompressionApplied = inputLuma > spec.highlightShoulderKnee,
            shadowFloorProtected = inputLuma <= floor * 1.5f,
            skinToneGuardApplied = isSkinToneRegion && skinGuard < 0.999f,
        )
    }

    /**
     * 合成带有高光天花板压缩与暗部黑位抬升保护的 20 元素标准 Android `ColorMatrix` 4×5 数组：
     * - 供 Pro 模式取景器 `RenderEffect` 按 `(FilmStyle, CraftRenderTier)` 预缓存（零每帧分配）；
     * - 始终保留 `FilmColorScienceContract` 核心胶片色准，且在 `THERMAL_GUARD` 下不丢色准、仅零重型附加层开销。
     */
    fun buildGuardedColorMatrix4x5(
        style: FilmStyle,
        exposureEv: Float = 0f,
        renderTier: CraftRenderTier = CraftRenderTier.ULTRA,
    ): FloatArray {
        val profile = FilmColorScienceContract.profileFor(style)
        val spec = resolveFilmToneRollOffSpec(
            style = style,
            exposureEv = exposureEv,
            renderTier = renderTier,
        )
        val base = profile.copyColorMatrix4x5()
        if (profile.isOriginalBypass && abs(spec.exposureEv) < 1e-3f) {
            return base
        }

        // 将动态范围保护映射为线性近似范围缩放与黑位偏移：out' = floor + (ceiling - floor) * out
        val rangeScale = (spec.highlightCeiling - spec.shadowBlackFloor).coerceIn(0.88f, 0.99f)
        val floorOffset255 = spec.shadowBlackFloor * 255f

        for (row in 0 until 3) {
            val baseIdx = row * 5
            base[baseIdx] *= rangeScale
            base[baseIdx + 1] *= rangeScale
            base[baseIdx + 2] *= rangeScale
            base[baseIdx + 3] *= rangeScale
            base[baseIdx + 4] = base[baseIdx + 4] * rangeScale + floorOffset255
        }
        return base
    }

    /**
     * 滚花曝光拨盘 `1/3 EV` 滞回防抖微步进量化：
     * - 滞回死区：相对当前档位 `previousStepIndex`，只有偏离超过 `0.5 + evHysteresisDeadbandRatio`（默认 `0.72` 档）
     *   才切换至新档位，彻底消除手指停在 `±0.5` 边界微颤导致的档位来回跳变与触觉连响；
     * - 自动钳位至 `[minEvStepIndex, maxEvStepIndex]`，输出 `tnum` 友好刻度文案与归零零点检测；
     * - 全量防御 `NaN`（保持原档位）、`±Infinity`（安全钳位至上下界）与非法步长。
     */
    fun quantizeExposureStep(
        continuousEv: Float,
        previousStepIndex: Int,
        spec: ProDialMicroStepSpec = DEFAULT_DIAL_MICRO_STEP_SPEC,
    ): ExposureMicroStepResult {
        val safeStepSize = if (spec.evStepSize.isFinite() && spec.evStepSize > 0f) {
            spec.evStepSize
        } else {
            DEFAULT_EV_STEP_SIZE
        }
        val minIdx = minOf(spec.minEvStepIndex, spec.maxEvStepIndex)
        val maxIdx = maxOf(spec.minEvStepIndex, spec.maxEvStepIndex)
        val prevClamped = previousStepIndex.coerceIn(minIdx, maxIdx)
        val deadband = sanitizeFinite(spec.evHysteresisDeadbandRatio, DEFAULT_EV_HYSTERESIS_DEADBAND_RATIO)
            .coerceIn(0f, MAX_EV_HYSTERESIS_DEADBAND_RATIO)

        val nextStep: Int = when {
            continuousEv.isNaN() -> prevClamped
            continuousEv.isInfinite() -> if (continuousEv > 0f) maxIdx else minIdx
            else -> {
                val continuousStep = continuousEv / safeStepSize
                val clampedContinuous = continuousStep.coerceIn(minIdx.toFloat(), maxIdx.toFloat())
                val deltaFromPrev = clampedContinuous - prevClamped.toFloat()
                val switchThreshold = 0.5f + deadband
                if (abs(deltaFromPrev) < switchThreshold) {
                    prevClamped
                } else {
                    clampedContinuous.roundToInt().coerceIn(minIdx, maxIdx)
                }
            }
        }

        val rawEv = nextStep * safeStepSize
        val cleanEv = if (!rawEv.isFinite() || abs(rawEv) < 1e-4f) 0f else rawEv
        val didChange = nextStep != prevClamped
        val didCrossZero = didChange && prevClamped != 0 && nextStep == 0

        return ExposureMicroStepResult(
            stepIndex = nextStep,
            evValue = cleanEv,
            displayLabel = ExposureCompensationContract.formatEvLabel(cleanEv),
            compactLabel = ExposureCompensationContract.formatCompactEv(cleanEv),
            didStepChange = didChange,
            didCrossZeroDetent = didCrossZero,
            isMajorStop = nextStep % 3 == 0,
        )
    }

    /**
     * 手动对焦齿环微步进非线性距离量化（近景微距更细腻、远景更快平滑直达 `∞`）：
     * - 滞回死区过滤极微小手指抖动，避免 `tnum` 距离读数闪烁；
     * - 归一化行程经 `focusStepCount` 微步进离散量化，远景超过 [ProDialMicroStepSpec.focusInfinitySnapThreshold] 平滑吸附至 `∞`；
     * - 采用光学螺旋幂次 `diopters = minFocusDiopters * (1 - t)^focusMacroExponent`，保证近景步距极密、远景加速收敛至 `∞`；
     * - 全量防御 `NaN` / `±Infinity` / 越界输入与 `minFocusDiopters <= 0f`。
     */
    fun quantizeFocusDistance(
        rawNormalized: Float,
        previousNormalized: Float = Float.NaN,
        minFocusDiopters: Float = ManualFocusOpticsContract.DEFAULT_MIN_FOCUS_DIOPTERS,
        spec: ProDialMicroStepSpec = DEFAULT_DIAL_MICRO_STEP_SPEC,
    ): FocusDistanceMicroStepResult {
        val safeSteps = spec.focusStepCount.coerceIn(12, 240)
        val safeDeadband = sanitizeFinite(spec.focusHysteresisDeadband, DEFAULT_FOCUS_HYSTERESIS_DEADBAND)
            .coerceIn(0f, 0.05f)
        val safeInfinityThreshold = sanitizeFinite(
            spec.focusInfinitySnapThreshold,
            DEFAULT_FOCUS_INFINITY_SNAP_THRESHOLD,
        ).coerceIn(0.85f, 0.995f)
        val safeExponent = sanitizeFinite(spec.focusMacroExponent, DEFAULT_FOCUS_MACRO_EXPONENT)
            .coerceIn(MIN_FOCUS_MACRO_EXPONENT, MAX_FOCUS_MACRO_EXPONENT)
        val safeMinDiopters = if (minFocusDiopters.isFinite() && minFocusDiopters > 0f) {
            minFocusDiopters
        } else {
            ManualFocusOpticsContract.DEFAULT_MIN_FOCUS_DIOPTERS
        }

        val hasPrev = previousNormalized.isFinite()
        val prevClamped = if (hasPrev) previousNormalized.coerceIn(0f, 1f) else 0.5f

        val sanitizedRaw = when {
            rawNormalized.isNaN() -> prevClamped
            rawNormalized.isInfinite() -> if (rawNormalized > 0f) 1f else 0f
            else -> rawNormalized.coerceIn(0f, 1f)
        }

        // 滞回防抖：在非端点区域内，极微小手抖不触发跳步
        val stabilized = if (
            hasPrev &&
            sanitizedRaw > 0f &&
            sanitizedRaw < safeInfinityThreshold &&
            abs(sanitizedRaw - prevClamped) < safeDeadband
        ) {
            prevClamped
        } else {
            sanitizedRaw
        }

        val snappedNormalized: Float = when {
            stabilized <= 0f -> 0f
            stabilized >= safeInfinityThreshold -> 1f
            else -> {
                val idx = (stabilized * safeSteps).roundToInt().coerceIn(0, safeSteps)
                val q = idx.toFloat() / safeSteps.toFloat()
                if (q >= safeInfinityThreshold) 1f else q
            }
        }

        val didStepChange = !hasPrev || abs(snappedNormalized - prevClamped) > 1e-4f

        // 近密远疏曲线进度与屈光度映射
        val inverted = (1.0 - snappedNormalized.toDouble()).coerceIn(0.0, 1.0)
        val curvedNormalized = (1.0 - inverted.pow(safeExponent.toDouble())).toFloat().coerceIn(0f, 1f)
        val diopters = if (snappedNormalized >= 1f) {
            0f
        } else {
            (safeMinDiopters.toDouble() * inverted.pow(safeExponent.toDouble())).toFloat()
                .coerceIn(0f, safeMinDiopters)
        }

        val distanceMeters = ManualFocusOpticsContract.dioptersToDistanceMeters(diopters)
        val zone = ManualFocusOpticsContract.resolveFocusZone(distanceMeters)
        val displayLabel = ManualFocusOpticsContract.formatDistanceLabel(distanceMeters)
        val isInfinity = distanceMeters == null

        return FocusDistanceMicroStepResult(
            quantizedNormalized = snappedNormalized,
            curvedNormalized = curvedNormalized,
            diopters = diopters,
            distanceMeters = distanceMeters,
            displayLabel = displayLabel,
            zone = zone,
            isInfinity = isInfinity,
            didStepChange = didStepChange,
        )
    }

    private fun sanitizeExposureEv(ev: Float): Float =
        if (ev.isFinite()) ev.coerceIn(MIN_EXPOSURE_EV_CLAMP, MAX_EXPOSURE_EV_CLAMP) else 0f

    private fun sanitizeNonNegativeInput(value: Float): Float = when {
        value.isNaN() || value <= 0f -> 0f
        value.isInfinite() -> if (value > 0f) 4.0f else 0f
        else -> value
    }

    private fun sanitizeFinite(value: Float, fallback: Float): Float =
        if (value.isFinite()) value else fallback

    private fun isLikelySkinTone(r: Float, g: Float, b: Float, luma: Float): Boolean {
        if (luma !in 0.20f..0.86f) return false
        if (r <= g || g < b * 0.92f) return false
        val maxC = maxOf(r, maxOf(g, b))
        val minC = minOf(r, minOf(g, b))
        val chroma = maxC - minC
        return chroma in 0.04f..0.52f && (r - b) >= 0.05f
    }
}
