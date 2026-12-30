package com.lifecamera.app.ui.perf

/**
 * 热状态与省电模式自适应渲染分级档位：
 * - [ULTRA]：机身温度正常且非省电/非低电量，全帧率星空顶光纤微闪（60fps / 1.0x）、陀螺仪 60Hz（16ms）、氛围光实时平滑；
 * - [BALANCED]：轻度/中度温升、系统省电模式开启或低电量（≤15%），星空微闪平稳降至 30fps（0.5x）、陀螺仪降至 30Hz（33ms），
 *   100% 保留静态 PBR 材质画质与 OKLab 色彩氛围；
 * - [THERMAL_GUARD]：重度及以上温升（`THERMAL_STATUS_SEVERE` 及以上），星空顶与氛围光进入静谧恒亮态（0.0x 步进、零每帧重绘开销），
 *   暂停非必要陀螺仪监听，全力保障相机取景、对焦、快门响应与像素针瀑布显影零妥协。
 */
enum class CraftRenderTier {
    ULTRA,
    BALANCED,
    THERMAL_GUARD,
}

/**
 * 背景装饰性动效与传感器的实时渲染预算快照（纯 Kotlin 不可变数据模型）。
 *
 * 注意：该预算仅作用于背景星空顶、氛围光呼吸/视差与陀螺仪微倾角，
 * **绝不限制**相机快门响应、对焦、取景帧率与像素针瀑布显影动效。
 */
data class CraftRenderBudget(
    val tier: CraftRenderTier,
    val starlightTimeScale: Float,
    val starlightTargetFps: Int,
    val gyroMinIntervalMs: Long,
    val enableGyroParallax: Boolean,
    val enableAmbientAuraMotion: Boolean,
)

/**
 * 第 51 轮热状态与省电模式自适应渲染节流纯 Kotlin 契约（零 Android 框架依赖，支持 JVM 独立单测）：
 * - 对标旗舰相机应用在高温/连拍/省电下的静默热管理策略，绝不新增任何设置开关；
 * - 严格防御负数、超界热状态值与未知/异常电量读数，保证确定性与单调降载。
 */
object ThermalAndBatteryCraftContract {

    /** 镜像 `android.os.PowerManager.THERMAL_STATUS_*` 整数常量（0..6），保持契约纯 Kotlin 可单测。 */
    const val THERMAL_STATUS_NONE: Int = 0
    const val THERMAL_STATUS_LIGHT: Int = 1
    const val THERMAL_STATUS_MODERATE: Int = 2
    const val THERMAL_STATUS_SEVERE: Int = 3
    const val THERMAL_STATUS_CRITICAL: Int = 4
    const val THERMAL_STATUS_EMERGENCY: Int = 5
    const val THERMAL_STATUS_SHUTDOWN: Int = 6

    /** 低电量温和降载阈值（≤15% 自动切入 [CraftRenderTier.BALANCED]）。 */
    const val LOW_BATTERY_THRESHOLD_PERCENT: Int = 15

    const val ULTRA_STARLIGHT_TIME_SCALE: Float = 1.0f
    const val BALANCED_STARLIGHT_TIME_SCALE: Float = 0.5f
    const val THERMAL_GUARD_STARLIGHT_TIME_SCALE: Float = 0.0f

    const val ULTRA_STARLIGHT_TARGET_FPS: Int = 60
    const val BALANCED_STARLIGHT_TARGET_FPS: Int = 30
    const val THERMAL_GUARD_STARLIGHT_TARGET_FPS: Int = 0

    const val ULTRA_GYRO_MIN_INTERVAL_MS: Long = 16L
    const val BALANCED_GYRO_MIN_INTERVAL_MS: Long = 33L
    const val THERMAL_GUARD_GYRO_MIN_INTERVAL_MS: Long = 1000L

    /** 单帧时间步进最大钳位（毫秒），避免应用退后台恢复首帧产生突变跳跃。 */
    const val MAX_STARLIGHT_STEP_MS: Long = 250L

    private val ULTRA_BUDGET = CraftRenderBudget(
        tier = CraftRenderTier.ULTRA,
        starlightTimeScale = ULTRA_STARLIGHT_TIME_SCALE,
        starlightTargetFps = ULTRA_STARLIGHT_TARGET_FPS,
        gyroMinIntervalMs = ULTRA_GYRO_MIN_INTERVAL_MS,
        enableGyroParallax = true,
        enableAmbientAuraMotion = true,
    )

    private val BALANCED_BUDGET = CraftRenderBudget(
        tier = CraftRenderTier.BALANCED,
        starlightTimeScale = BALANCED_STARLIGHT_TIME_SCALE,
        starlightTargetFps = BALANCED_STARLIGHT_TARGET_FPS,
        gyroMinIntervalMs = BALANCED_GYRO_MIN_INTERVAL_MS,
        enableGyroParallax = true,
        enableAmbientAuraMotion = true,
    )

    private val THERMAL_GUARD_BUDGET = CraftRenderBudget(
        tier = CraftRenderTier.THERMAL_GUARD,
        starlightTimeScale = THERMAL_GUARD_STARLIGHT_TIME_SCALE,
        starlightTargetFps = THERMAL_GUARD_STARLIGHT_TARGET_FPS,
        gyroMinIntervalMs = THERMAL_GUARD_GYRO_MIN_INTERVAL_MS,
        enableGyroParallax = false,
        enableAmbientAuraMotion = false,
    )

    /**
     * 根据系统热状态（`PowerManager.THERMAL_STATUS_NONE..SHUTDOWN`）、省电模式开关与可选电量百分比，
     * 确定性解析当前应采用的渲染分级档位：
     * 1. 重度及以上发热（`>= THERMAL_STATUS_SEVERE`，含未来可能扩展的 `> 6` 高等级）优先进入 [CraftRenderTier.THERMAL_GUARD]；
     * 2. 轻/中度发热（`LIGHT` / `MODERATE`）、开启系统省电模式或有效电量 `0..15%` 进入 [CraftRenderTier.BALANCED]；
     * 3. 负数热状态安全归零为 `NONE`；负数电量（如 `BatteryManager` 未知读数 `-1`）与 `> 100` 超界电量安全防御不误降载。
     */
    fun resolveRenderTier(
        thermalStatus: Int,
        isPowerSaveMode: Boolean,
        batteryPercent: Int? = null,
    ): CraftRenderTier {
        val safeThermal = thermalStatus.coerceAtLeast(THERMAL_STATUS_NONE)
        if (safeThermal >= THERMAL_STATUS_SEVERE) {
            return CraftRenderTier.THERMAL_GUARD
        }
        val isLowBattery = batteryPercent != null && batteryPercent in 0..LOW_BATTERY_THRESHOLD_PERCENT
        if (safeThermal >= THERMAL_STATUS_LIGHT || isPowerSaveMode || isLowBattery) {
            return CraftRenderTier.BALANCED
        }
        return CraftRenderTier.ULTRA
    }

    /**
     * 返回指定分级档位对应的渲染预算快照（零分配常量复用）。
     */
    fun budgetFor(tier: CraftRenderTier): CraftRenderBudget = when (tier) {
        CraftRenderTier.ULTRA -> ULTRA_BUDGET
        CraftRenderTier.BALANCED -> BALANCED_BUDGET
        CraftRenderTier.THERMAL_GUARD -> THERMAL_GUARD_BUDGET
    }

    /**
     * 判定当前星空顶帧是否应当被节流跳过（返回 `true` 表示跳过本次时间步进与重绘，返回 `false` 表示放行渲染）：
     * - [CraftRenderTier.THERMAL_GUARD]（`starlightTargetFps <= 0` 或 `starlightTimeScale <= 0f`）恒定返回 `true`；
     * - 负数帧间隔（时钟回拨或非法输入）安全返回 `true`；
     * - 仅当 `elapsedMsSinceLastFrame >= 1000L / starlightTargetFps` 时放行（`60fps -> 16ms`，`30fps -> 33ms`）。
     */
    fun shouldThrottleStarlightFrame(
        elapsedMsSinceLastFrame: Long,
        budget: CraftRenderBudget,
    ): Boolean {
        if (budget.starlightTargetFps <= 0 || !budget.starlightTimeScale.isFinite() || budget.starlightTimeScale <= 0f) {
            return true
        }
        if (elapsedMsSinceLastFrame < 0L) {
            return true
        }
        val minFrameIntervalMs = (1000L / budget.starlightTargetFps).coerceAtLeast(1L)
        return elapsedMsSinceLastFrame < minFrameIntervalMs
    }

    /**
     * 计算单次放行帧的星空顶时间增量（秒），已乘以 [CraftRenderBudget.starlightTimeScale] 并做上限钳位防跳变。
     */
    fun computeStarlightDeltaSeconds(
        elapsedMsSinceLastFrame: Long,
        budget: CraftRenderBudget,
    ): Float {
        if (budget.starlightTargetFps <= 0 || !budget.starlightTimeScale.isFinite() || budget.starlightTimeScale <= 0f) {
            return 0f
        }
        if (elapsedMsSinceLastFrame <= 0L) {
            return 0f
        }
        val clampedMs = elapsedMsSinceLastFrame.coerceAtMost(MAX_STARLIGHT_STEP_MS)
        return (clampedMs / 1000f) * budget.starlightTimeScale
    }

    /**
     * 判定当前陀螺仪传感器事件是否应被采样处理（用于硬件提示之外的软件精确节流）：
     * - 当 [CraftRenderBudget.enableGyroParallax] 为 `false` 时始终拒绝；
     * - 负数间隔拒绝，达到或超过 [CraftRenderBudget.gyroMinIntervalMs] 时放行。
     */
    fun shouldAcceptGyroSample(
        elapsedMsSinceLastSample: Long,
        budget: CraftRenderBudget,
    ): Boolean {
        if (!budget.enableGyroParallax) return false
        if (elapsedMsSinceLastSample < 0L) return false
        return elapsedMsSinceLastSample >= budget.gyroMinIntervalMs.coerceAtLeast(0L)
    }
}
