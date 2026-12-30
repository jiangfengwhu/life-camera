package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.tanh

/**
 * 缎面朱红微喷砂机身倒角捕光与瘦身胶囊凹槽底部接触 AO 物理规格（纯 Kotlin 不可变数据，零每帧堆分配）：
 * - [bevelHighlightShiftX]：顶部 CNC 弧面倒角掠射高光水平偏移比例（`[-0.35f, 0.35f]`，`THERMAL_GUARD` 静态归 `0f`）；
 * - [bevelHighlightShiftY]：顶部 CNC 弧面倒角掠射高光垂直偏移比例（`[-0.20f, 0.20f]`，`THERMAL_GUARD` 静态归 `0f`）；
 * - [bevelHighlightShiftDp]：顶部弧面倒角掠射高光主轴物理位移（dp，`THERMAL_GUARD` 静态归 `0f`）；
 * - [bevelGrazingAlpha]：顶部 CNC 弧面倒角掠射高光克制强度（严格 `<= 0.22f`，绝不泛白成塑料反光）；
 * - [capsuleContactAoDepth]：胶囊凹槽底部接触 AO 归一化加深进度（`[0f, 1f]`，随快门按压加深）；
 * - [capsuleContactAoMultiplier]：胶囊凹槽底部接触 AO 压影加深系数（`[1.0f, 1.45f]`）；
 * - [isThermalStatic]：是否处于 `THERMAL_GUARD` 热降级自动静态化态。
 */
data class PicoChassisLightingSpec(
    val bevelHighlightShiftX: Float,
    val bevelHighlightShiftY: Float,
    val bevelHighlightShiftDp: Float,
    val bevelGrazingAlpha: Float,
    val capsuleContactAoDepth: Float,
    val capsuleContactAoMultiplier: Float,
    val isThermalStatic: Boolean,
)

/**
 * 橄榄亚克力闪光灯光学充放电脉冲与微缩触感规格（纯 Kotlin 不可变数据，零每帧堆分配）：
 * - [internalGlowAlpha]：亚克力内部柔和透光辉光强度（严格钳位 `0f..0.35f`，零过曝刺眼）；
 * - [tirRimAlpha]：亚克力圆顶边缘全内反射微亮边强度（严格钳位 `0f..0.48f`）；
 * - [pressScale]：按钮按压物理微缩反馈系数（严格钳位 `0.93f..1.0f`）；
 * - [pressSinkDp]：按钮按压物理下沉位移（`0f..1.6f` dp）；
 * - [isEnergized]：当前是否处于开启、充能或闪光放电激活态；
 * - [isThermalStatic]：是否处于 `THERMAL_GUARD` 热降级静态化态。
 */
data class PicoFlashCapacitorSpec(
    val internalGlowAlpha: Float,
    val tirRimAlpha: Float,
    val pressScale: Float,
    val pressSinkDp: Float,
    val isEnergized: Boolean,
    val isThermalStatic: Boolean,
)

/**
 * 底部上滑 Pico → Pro 无缝深拉阻尼、机械卡扣临界点与触控热区守卫规格（纯 Kotlin 不可变数据）：
 * - [morphProgress]：平滑无跳变的 Pico → Pro 变形进度（严格单调递增于 `0f..1f`）；
 * - [latchThresholdRatio]：机械卡扣临界点占屏幕高度比例（约 `0.11f`）；
 * - [latchThresholdPx]：机械卡扣临界点对应的触觉棘轮触发阈值（px）；
 * - [dampingResistance]：当前位移处的机械阻尼阻力系数（`[0f, 1f]`，在卡扣临界点形成真实阻尼拐点）；
 * - [hasReachedLatch]：是否已越过机械卡扣临界点（松手即平滑变形进入 Pro）；
 * - [ratchetStepIndex]：触觉棘轮离散步进档位（`0..3`，便于触发节拍触觉反馈）；
 * - [minTouchTargetDp]：Pico 交互控件强制最小触控热区边长（严格 `>= 48dp`）；
 * - [minClearanceGapDp]：顶部安全栏、蓝宝石取景框与胶囊凹槽之间的最小零重叠间距（严格 `>= 12dp`）。
 */
data class PicoToProMorphThresholdSpec(
    val morphProgress: Float,
    val latchThresholdRatio: Float,
    val latchThresholdPx: Float,
    val dampingResistance: Float,
    val hasReachedLatch: Boolean,
    val ratchetStepIndex: Int,
    val minTouchTargetDp: Float,
    val minClearanceGapDp: Float,
)

/**
 * 第 79 轮对标 **Pico Cam (`docs/pico_cam.mp4`) / Teenage Engineering / Leica** 实体微单机身工艺的
 * Pico 便携相机底盘微喷砂漆面物理反光、橄榄亚克力闪光灯光学充放电与底部上滑无缝变形纯 Kotlin 契约
 * （零 Android / Compose 运行时依赖，支持全量 JVM 单元测试）：
 *
 * 1. **缎面朱红微喷砂机身倒角捕光契约（[computePicoChassisLightingSpec]）**：
 *    - 依据陀螺仪倾角 `(gyroTiltX, gyroTiltY)`、快门按压进度与 `isThermalGuard`，计算顶部 CNC 弧面倒角掠射高光位移
 *      与克制强度（`<= 0.22f`，绝不泛白成塑料反光），以及胶囊凹槽底部接触 AO 压影加深系数；
 *    - `THERMAL_GUARD` 自动静态化，全面防御 `NaN`/`Infinity`。
 * 2. **橄榄亚克力闪光灯光学充放电脉冲契约（[computePicoFlashCapacitorSpec]）**：
 *    - 依据开关态、充能进度（`0f..1f`）、闪光触发脉冲与按压进度，输出亚克力内部柔和透光辉光强度（`<= 0.35f`）、
 *      边缘全内反射微亮边与按压微缩反馈（`0.93f..1.0f`），零 `fadeIn`/`fadeOut`/`Crossfade`。
 * 3. **底部上滑 Pico → Pro 无缝深拉阻尼与触控热区守卫（[computePicoToProMorphThresholdSpec]）**：
 *    - 依据上滑拖拽距离与屏高，计算平滑无跳变的变形进度、机械卡扣临界点（阻尼拐点）与触觉棘轮触发阈值，
 *      确保所有 Pico 控件满足 `>= 48dp` 热区且与顶部画幅/双摄安全栏、取景框严格保持 `>= 12dp` 零重叠间距。
 */
object PicoPortableChassisCraftContract {

    // ---- 1. 缎面朱红微喷砂机身倒角捕光常量 ----

    /** 顶部 CNC 弧面倒角掠射高光下限（静止暗微光） */
    const val MIN_BEVEL_GRAZING_ALPHA: Float = 0.05f

    /** 顶部 CNC 弧面倒角掠射高光硬上限（严格 <= 0.22f，绝不泛白成塑料反光） */
    const val MAX_BEVEL_GRAZING_ALPHA: Float = 0.22f

    /** 热降级静态态下的保守倒角微光强度 */
    const val THERMAL_STATIC_BEVEL_ALPHA: Float = 0.09f

    /** 倒角掠射高光水平最大归一化偏移 */
    const val MAX_BEVEL_SHIFT_X: Float = 0.35f

    /** 倒角掠射高光垂直最大归一化偏移 */
    const val MAX_BEVEL_SHIFT_Y: Float = 0.20f

    /** 倒角掠射高光最大物理位移（dp） */
    const val MAX_BEVEL_SHIFT_DP: Float = 6.0f

    /** 胶囊凹槽底部接触 AO 基础系数（未按压） */
    const val MIN_CAPSULE_AO_MULTIPLIER: Float = 1.0f

    /** 胶囊凹槽底部接触 AO 最大加深系数（快门满按压） */
    const val MAX_CAPSULE_AO_MULTIPLIER: Float = 1.45f

    // ---- 2. 橄榄亚克力闪光灯光学充放电脉冲常量 ----

    /** 亚克力内部柔和透光辉光强度硬上限（严格 <= 0.35f） */
    const val MAX_FLASH_INTERNAL_GLOW_ALPHA: Float = 0.35f

    /** 亚克力边缘全内反射微亮边强度上限 */
    const val MAX_FLASH_TIR_RIM_ALPHA: Float = 0.48f

    /** 橄榄亚克力闪光灯按钮按压微缩下限（严格钳位 0.93f..1.0f） */
    const val MIN_FLASH_PRESS_SCALE: Float = 0.93f

    /** 橄榄亚克力闪光灯按钮按压微缩上限 */
    const val MAX_FLASH_PRESS_SCALE: Float = 1.0f

    /** 橄榄亚克力闪光灯按钮满按压下沉位移（dp） */
    const val MAX_FLASH_PRESS_SINK_DP: Float = 1.6f

    // ---- 3. 底部上滑 Pico → Pro 无缝深拉阻尼与触控热区守卫常量 ----

    /** 机械卡扣临界点占屏高比例（约 11% H，对应主流屏 ~88dp） */
    const val LATCH_THRESHOLD_SCREEN_RATIO: Float = 0.11f

    /** 完整平滑深拉参考行程占屏高比例（约 36% H） */
    const val FULL_MORPH_SCREEN_RATIO: Float = 0.36f

    /** 抵达机械卡扣临界点时的连续变形进度（无跳变拐点值） */
    const val LATCH_INFLECTION_MORPH_PROGRESS: Float = 0.34f

    /** 所有 Pico 控件强制最小触控热区边长（dp） */
    const val MIN_CONTROL_TOUCH_TARGET_DP: Float = 48f

    /** 顶部画幅/双摄安全栏、蓝宝石取景框与胶囊凹槽之间的最小零重叠间距（dp） */
    const val MIN_CLEARANCE_GAP_DP: Float = 12f

    private const val SQRT_2: Float = 1.4142135f

    /**
     * 计算缎面朱红微喷砂机身倒角掠射高光与胶囊凹槽底部接触 AO 压影加深规格：
     * - 防御 `NaN` / `±Infinity` 与超界输入；
     * - 倒角掠射高光强度严格钳位在 `[0.05f, 0.22f]`，保持细腻微喷砂缎面质感，绝不泛白成塑料反光；
     * - 快门按压加深胶囊凹槽底部接触 AO（`1.0f..1.45f`）；
     * - `isThermalGuard == true` 时自动静态化高光位移归零并收敛微光强度。
     */
    fun computePicoChassisLightingSpec(
        gyroTiltX: Float,
        gyroTiltY: Float,
        shutterPressProgress: Float,
        isThermalGuard: Boolean = false,
    ): PicoChassisLightingSpec {
        val safeTiltX = if (gyroTiltX.isFinite()) gyroTiltX.coerceIn(-1f, 1f) else 0f
        val safeTiltY = if (gyroTiltY.isFinite()) gyroTiltY.coerceIn(-1f, 1f) else 0f
        val safePress = if (shutterPressProgress.isFinite()) shutterPressProgress.coerceIn(0f, 1f) else 0f

        val tiltMag = (hypot(safeTiltX.toDouble(), safeTiltY.toDouble()).toFloat() / SQRT_2)
            .coerceIn(0f, 1f)

        val bevelShiftX: Float
        val bevelShiftY: Float
        val bevelShiftDp: Float
        val bevelGrazingAlpha: Float
        if (isThermalGuard) {
            bevelShiftX = 0f
            bevelShiftY = 0f
            bevelShiftDp = 0f
            bevelGrazingAlpha = THERMAL_STATIC_BEVEL_ALPHA
        } else {
            bevelShiftX = normalizeZero((safeTiltX * MAX_BEVEL_SHIFT_X).coerceIn(-MAX_BEVEL_SHIFT_X, MAX_BEVEL_SHIFT_X))
            bevelShiftY = normalizeZero((safeTiltY * MAX_BEVEL_SHIFT_Y).coerceIn(-MAX_BEVEL_SHIFT_Y, MAX_BEVEL_SHIFT_Y))
            bevelShiftDp = normalizeZero((safeTiltX * MAX_BEVEL_SHIFT_DP).coerceIn(-MAX_BEVEL_SHIFT_DP, MAX_BEVEL_SHIFT_DP))
            // 静止微润 0.11f，随陀螺仪掠射与快门微压柔和抬升，硬上限 <= 0.22f 杜绝塑料泛白
            val directionalLift = (-safeTiltY * 0.025f).coerceIn(-0.025f, 0.025f)
            bevelGrazingAlpha = (0.11f + tiltMag * 0.075f + directionalLift + safePress * 0.015f)
                .coerceIn(MIN_BEVEL_GRAZING_ALPHA, MAX_BEVEL_GRAZING_ALPHA)
        }

        // 胶囊凹槽底部接触 AO：随快门按压单调加深，轻度叠加倾角向下阴影权重
        val tiltAoWeight = if (isThermalGuard) 0f else (safeTiltY.coerceAtLeast(0f) * 0.12f)
        val aoDepth = (0.35f * safePress + 0.65f * safePress * safePress + tiltAoWeight)
            .coerceIn(0f, 1f)
        val aoMultiplier = (
            MIN_CAPSULE_AO_MULTIPLIER +
                (MAX_CAPSULE_AO_MULTIPLIER - MIN_CAPSULE_AO_MULTIPLIER) * aoDepth
            ).coerceIn(MIN_CAPSULE_AO_MULTIPLIER, MAX_CAPSULE_AO_MULTIPLIER)

        return PicoChassisLightingSpec(
            bevelHighlightShiftX = bevelShiftX,
            bevelHighlightShiftY = bevelShiftY,
            bevelHighlightShiftDp = bevelShiftDp,
            bevelGrazingAlpha = bevelGrazingAlpha,
            capsuleContactAoDepth = aoDepth,
            capsuleContactAoMultiplier = aoMultiplier,
            isThermalStatic = isThermalGuard,
        )
    }

    /**
     * 便捷重载：直接传入 [CraftRenderTier] 解析机身微喷砂倒角捕光与胶囊接触 AO 规格。
     */
    fun computePicoChassisLightingSpec(
        gyroTiltX: Float,
        gyroTiltY: Float,
        shutterPressProgress: Float,
        renderTier: CraftRenderTier,
    ): PicoChassisLightingSpec = computePicoChassisLightingSpec(
        gyroTiltX = gyroTiltX,
        gyroTiltY = gyroTiltY,
        shutterPressProgress = shutterPressProgress,
        isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD,
    )

    /**
     * 计算橄榄亚克力闪光灯光学充放电脉冲、内部透光辉光、边缘全内反射微亮边与按压微缩反馈规格：
     * - 防御 `NaN` / `±Infinity` / 负值输入；
     * - 亚克力内部柔和透光辉光强度严格钳位在 `0f..0.35f`；
     * - 按压微缩反馈严格钳位在 `0.93f..1.0f`；
     * - 零 `fadeIn`/`fadeOut`/`Crossfade`，纯数学连续光学包络；
     * - `isThermalGuard == true` 时收敛动态脉冲，保持静态柔和开关指示。
     */
    fun computePicoFlashCapacitorSpec(
        isEnabled: Boolean,
        chargeProgress: Float,
        dischargePulse: Float,
        pressProgress: Float = 0f,
        isThermalGuard: Boolean = false,
    ): PicoFlashCapacitorSpec {
        val safeCharge = if (chargeProgress.isFinite()) chargeProgress.coerceIn(0f, 1f) else 0f
        val safeDischarge = if (dischargePulse.isFinite()) dischargePulse.coerceIn(0f, 1f) else 0f
        val safePress = if (pressProgress.isFinite()) pressProgress.coerceIn(0f, 1f) else 0f

        val effectiveCharge = if (isThermalGuard) 0f else safeCharge
        val effectiveDischarge = if (isThermalGuard) 0f else safeDischarge

        val baseEnabledGlow = if (isEnabled) 0.14f else 0f
        val chargeGlow = effectiveCharge * 0.12f
        val dischargeGlow = if (isEnabled) effectiveDischarge * 0.14f else effectiveDischarge * 0.08f
        val internalGlowAlpha = (baseEnabledGlow + chargeGlow + dischargeGlow)
            .coerceIn(0f, MAX_FLASH_INTERNAL_GLOW_ALPHA)

        // 全内反射微亮边（Total Internal Reflection Rim）：开启与充放电时沿圆顶外缘形成克制暖金折射边
        val baseRim = if (isEnabled) 0.22f else 0.08f
        val tirRimAlpha = (baseRim + effectiveCharge * 0.14f + effectiveDischarge * 0.16f)
            .coerceIn(0f, MAX_FLASH_TIR_RIM_ALPHA)

        // 按压物理微缩：严格钳位 0.93f..1.0f，前快后稳单调响应
        val pressCurve = (safePress * (1.18f - 0.18f * safePress)).coerceIn(0f, 1f)
        val scaleSpan = MAX_FLASH_PRESS_SCALE - MIN_FLASH_PRESS_SCALE
        val pressScale = (MAX_FLASH_PRESS_SCALE - scaleSpan * pressCurve)
            .coerceIn(MIN_FLASH_PRESS_SCALE, MAX_FLASH_PRESS_SCALE)
        val pressSinkDp = (pressCurve * MAX_FLASH_PRESS_SINK_DP)
            .coerceIn(0f, MAX_FLASH_PRESS_SINK_DP)

        val isEnergized = isEnabled || effectiveCharge > 0.01f || effectiveDischarge > 0.01f

        return PicoFlashCapacitorSpec(
            internalGlowAlpha = internalGlowAlpha,
            tirRimAlpha = tirRimAlpha,
            pressScale = pressScale,
            pressSinkDp = pressSinkDp,
            isEnergized = isEnergized,
            isThermalStatic = isThermalGuard,
        )
    }

    /**
     * 便捷重载：直接传入 [CraftRenderTier] 解析橄榄亚克力闪光灯光学充放电规格。
     */
    fun computePicoFlashCapacitorSpec(
        isEnabled: Boolean,
        chargeProgress: Float,
        dischargePulse: Float,
        pressProgress: Float = 0f,
        renderTier: CraftRenderTier,
    ): PicoFlashCapacitorSpec = computePicoFlashCapacitorSpec(
        isEnabled = isEnabled,
        chargeProgress = chargeProgress,
        dischargePulse = dischargePulse,
        pressProgress = pressProgress,
        isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD,
    )

    /**
     * 计算底部上滑 Pico → Pro 无缝深拉阻尼、机械卡扣临界点与触觉棘轮触发阈值规格：
     * - 防御 `NaN` / `±Infinity` / 负拖拽距离 / 非正屏高输入；
     * - 在机械卡扣临界点（`latchThresholdPx = screenHeightPx * 0.11f`）处保持严格连续无跳变，
     *   临界点前呈现沉稳预压阻尼，越过临界点后平滑释放并以双曲正切渐近趋近 `1.0f`；
     * - 内置 `>= 48dp` 控件热区与 `>= 12dp` 零重叠安全间距守卫基准。
     */
    fun computePicoToProMorphThresholdSpec(
        dragUpPx: Float,
        screenHeightPx: Float,
    ): PicoToProMorphThresholdSpec {
        val safeDragUp = if (dragUpPx.isFinite() && dragUpPx > 0f) dragUpPx else 0f
        if (!screenHeightPx.isFinite() || screenHeightPx <= 0f) {
            return PicoToProMorphThresholdSpec(
                morphProgress = 0f,
                latchThresholdRatio = LATCH_THRESHOLD_SCREEN_RATIO,
                latchThresholdPx = 0f,
                dampingResistance = 0f,
                hasReachedLatch = false,
                ratchetStepIndex = 0,
                minTouchTargetDp = MIN_CONTROL_TOUCH_TARGET_DP,
                minClearanceGapDp = MIN_CLEARANCE_GAP_DP,
            )
        }

        val latchThresholdPx = (screenHeightPx * LATCH_THRESHOLD_SCREEN_RATIO).coerceAtLeast(1f)
        val fullDragPx = (screenHeightPx * FULL_MORPH_SCREEN_RATIO).coerceAtLeast(latchThresholdPx + 1f)
        val uLatch = (latchThresholdPx / fullDragPx).coerceIn(0.15f, 0.65f)
        val u = (safeDragUp / fullDragPx).coerceAtLeast(0f)

        // 分段连续严格单调深拉曲线：u == uLatch 处精确等于 LATCH_INFLECTION_MORPH_PROGRESS（零跳变）
        val morphProgress = if (u <= uLatch) {
            val s = (u / uLatch).coerceIn(0f, 1f)
            (LATCH_INFLECTION_MORPH_PROGRESS * (0.72f * s + 0.28f * s * s))
                .coerceIn(0f, LATCH_INFLECTION_MORPH_PROGRESS)
        } else {
            val v = ((u - uLatch) / (1f - uLatch)).coerceAtLeast(0f)
            val tail = tanh((1.45f * v).toDouble()).toFloat().coerceIn(0f, 1f)
            (LATCH_INFLECTION_MORPH_PROGRESS + (1f - LATCH_INFLECTION_MORPH_PROGRESS) * tail)
                .coerceIn(LATCH_INFLECTION_MORPH_PROGRESS, 1f)
        }

        // 机械卡扣阻尼拐点曲线：逼近临界点时阻尼逐步升高至峰值 0.85f，越过临界点后干脆释放
        val distToLatch = abs(u - uLatch) / uLatch
        val detentBell = if (distToLatch < 1f) {
            (0.5 * (1.0 + cos(distToLatch * PI))).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
        val dampingResistance = if (safeDragUp <= 0f) {
            0f
        } else if (u <= uLatch) {
            (0.28f + 0.57f * detentBell).coerceIn(0f, 1f)
        } else {
            (0.18f + 0.42f * detentBell).coerceIn(0f, 1f)
        }

        val hasReachedLatch = safeDragUp >= latchThresholdPx
        val ratchetStepIndex = when {
            morphProgress >= 0.72f -> 3
            hasReachedLatch -> 2
            safeDragUp >= latchThresholdPx * 0.5f -> 1
            else -> 0
        }

        return PicoToProMorphThresholdSpec(
            morphProgress = morphProgress,
            latchThresholdRatio = LATCH_THRESHOLD_SCREEN_RATIO,
            latchThresholdPx = latchThresholdPx,
            dampingResistance = dampingResistance,
            hasReachedLatch = hasReachedLatch,
            ratchetStepIndex = ratchetStepIndex,
            minTouchTargetDp = MIN_CONTROL_TOUCH_TARGET_DP,
            minClearanceGapDp = MIN_CLEARANCE_GAP_DP,
        )
    }

    /**
     * 判定连续上滑过程中是否双向跨越机械卡扣临界点（用于触发单次 `HapticCue.TICK` 机械棘轮触觉）。
     */
    fun didCrossLatchThreshold(
        prevDragUpPx: Float,
        currentDragUpPx: Float,
        screenHeightPx: Float,
    ): Boolean {
        if (!prevDragUpPx.isFinite() || !currentDragUpPx.isFinite() ||
            !screenHeightPx.isFinite() || screenHeightPx <= 0f
        ) {
            return false
        }
        val threshold = screenHeightPx * LATCH_THRESHOLD_SCREEN_RATIO
        return (prevDragUpPx < threshold && currentDragUpPx >= threshold) ||
            (prevDragUpPx >= threshold && currentDragUpPx < threshold)
    }

    /**
     * 校验所有 Pico 交互控件触控热区是否满足 `>= 48dp`，且顶部画幅/双摄安全栏、取景框与胶囊凹槽之间
     * 严格保持 `>= 12dp` 零重叠间距。
     */
    fun verifyTouchTargetsAndClearance(
        controlTouchTargetDps: List<Float>,
        topBarToViewfinderGapDp: Float,
        viewfinderToWellGapDp: Float,
    ): Boolean {
        if (controlTouchTargetDps.isEmpty()) return false
        if (!topBarToViewfinderGapDp.isFinite() || !viewfinderToWellGapDp.isFinite()) return false
        val eps = 0.01f
        val allTargetsValid = controlTouchTargetDps.all {
            it.isFinite() && it >= MIN_CONTROL_TOUCH_TARGET_DP - eps
        }
        val clearancesValid = topBarToViewfinderGapDp >= MIN_CLEARANCE_GAP_DP - eps &&
            viewfinderToWellGapDp >= MIN_CLEARANCE_GAP_DP - eps
        return allTargetsValid && clearancesValid
    }

    private fun normalizeZero(value: Float): Float =
        if (!value.isFinite() || abs(value) < 1e-5f) 0f else value
}
