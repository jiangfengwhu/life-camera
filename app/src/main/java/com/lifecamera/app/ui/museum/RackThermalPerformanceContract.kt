package com.lifecamera.app.ui.museum

import com.lifecamera.app.ui.perf.CraftRenderBudget
import com.lifecamera.app.ui.perf.CraftRenderTier
import com.lifecamera.app.ui.perf.ThermalAndBatteryCraftContract

/**
 * 3D 镀铬明信片书架热降级渲染分级（纯 Kotlin，零 Android 框架依赖）：
 * - [FULL]：对应设备常温或轻度温升（`NORMAL / LIGHT`，热状态 `0..1`），全特效开启全部接触微影、
 *   背面空气透视、动态镀铬流光与高精材质层，100% 保持常态像素级视觉呈现；
 * - [MODERATE_TRIMMED]：对应设备中度发热（`MODERATE`，热状态 `2`），100% 保持主体明信片倾角、
 *   350gsm 厚边与前挡丝物理结构完整，温和收敛非核心次级装饰微影、焊点珠光与主轴/法兰盘光学扫光；
 * - [SEVERE_GUARD]：对应设备重度及以上发热（`SEVERE+`，热状态 `>= 3`），关闭动态镀铬流光扫掠与
 *   次级环境压暗计算（背面空气透视与正面兰伯特环境压暗），确保 3D 旋转与纵滑稳守流畅帧率且视觉骨架零跳变。
 */
enum class RackThermalRenderTier {
    FULL,
    MODERATE_TRIMMED,
    SEVERE_GUARD,
}

/**
 * 3D 镀铬明信片书架热降级渲染预算快照（不可变数据模型，零每帧对象分配）。
 *
 * 注意：无论处于何种热状态等级，主体明信片透视后仰倾角、350gsm 三层厚边、顶缘双棱与镀铬前挡丝/角丝骨架
 * 均保持 100% 完整，避免热切换瞬间产生视觉骨架跳变。
 */
data class RackThermalRenderBudget(
    val tier: RackThermalRenderTier,
    /** 是否启用镀铬金属丝与角丝随偏航角动态扫掠的镜面高光渐变（`SEVERE+` 关闭，改用静态中位金属质感）。 */
    val enableDynamicChromeSpecularSweep: Boolean,
    /** 是否启用镀铬托篮底部拐角焊点 `1.6.dp` 径向珠光（仅 `NORMAL / LIGHT` 开启）。 */
    val enableBasketWeldGlints: Boolean,
    /** 是否启用中心主轴各向异性暖白高光带与底座法兰盘光学扫光（仅 `NORMAL / LIGHT` 开启）。 */
    val enableCenterPoleAndFlangeOptics: Boolean,
    /** 是否启用前挡丝外层柔和扩散影与次级贴丝微影（仅 `NORMAL / LIGHT` 开启，高热态保留核心落纸影）。 */
    val enableFrontRetainSoftSpreadShadow: Boolean,
    /** 是否启用明信片背靠接触 AO 外层柔和扩散光晕（仅 `NORMAL / LIGHT` 开启，高热态保留核心接触 AO）。 */
    val enableCardBackAoHalo: Boolean,
    /** 是否启用明信片正面压卡接触微影与后仰受光微渐变等次级装饰微影（仅 `NORMAL / LIGHT` 开启）。 */
    val enableSecondaryCardMicroShadows: Boolean,
    /** 是否启用背面空气透视动态压暗与正面连续兰伯特环境压暗计算（`SEVERE+` 关闭以降低每帧绘制开销）。 */
    val enableSecondaryAmbientShading: Boolean,
    /** 原地显影 AGSL 像素针密度缩放倍率（`1.0f` -> `0.78f` -> `0.55f`）。 */
    val developShaderDensityScale: Float,
    /** 原地显影 AGSL 色彩防断层 TPDF 抖动开关（`SEVERE+` 关闭）。 */
    val enableDevelopColorDither: Boolean,
)

/**
 * R117 3D 书架热降级渲染预算纯 Kotlin 契约：
 * - 与既有 [ThermalAndBatteryCraftContract] / `SystemThermalObserver` 严格同源；
 * - 全部预算对象预分配为不可变常量，支持在 `drawWithCache` / `drawWithContent` / `graphicsLayer` 阶段零分配延迟读取；
 * - 防御负数热状态与超界热状态（`> THERMAL_STATUS_SHUTDOWN`），保证确定性与单调降载。
 */
object RackThermalPerformanceContract {

    const val THERMAL_STATUS_NORMAL: Int = ThermalAndBatteryCraftContract.THERMAL_STATUS_NONE
    const val THERMAL_STATUS_LIGHT: Int = ThermalAndBatteryCraftContract.THERMAL_STATUS_LIGHT
    const val THERMAL_STATUS_MODERATE: Int = ThermalAndBatteryCraftContract.THERMAL_STATUS_MODERATE
    const val THERMAL_STATUS_SEVERE: Int = ThermalAndBatteryCraftContract.THERMAL_STATUS_SEVERE
    const val THERMAL_STATUS_CRITICAL: Int = ThermalAndBatteryCraftContract.THERMAL_STATUS_CRITICAL
    const val THERMAL_STATUS_EMERGENCY: Int = ThermalAndBatteryCraftContract.THERMAL_STATUS_EMERGENCY
    const val THERMAL_STATUS_SHUTDOWN: Int = ThermalAndBatteryCraftContract.THERMAL_STATUS_SHUTDOWN

    const val FULL_DEVELOP_DENSITY_SCALE: Float = 1.0f
    const val MODERATE_DEVELOP_DENSITY_SCALE: Float = 0.78f
    const val SEVERE_DEVELOP_DENSITY_SCALE: Float = 0.55f

    /** 常态 / 轻度温升全特效预算（100% 保持既有常态像素级呈现）。 */
    val FULL_BUDGET: RackThermalRenderBudget = RackThermalRenderBudget(
        tier = RackThermalRenderTier.FULL,
        enableDynamicChromeSpecularSweep = true,
        enableBasketWeldGlints = true,
        enableCenterPoleAndFlangeOptics = true,
        enableFrontRetainSoftSpreadShadow = true,
        enableCardBackAoHalo = true,
        enableSecondaryCardMicroShadows = true,
        enableSecondaryAmbientShading = true,
        developShaderDensityScale = FULL_DEVELOP_DENSITY_SCALE,
        enableDevelopColorDither = true,
    )

    /** 中度发热温和降载预算（100% 保留主体倾角、350gsm 厚边与前挡丝物理结构）。 */
    val MODERATE_TRIMMED_BUDGET: RackThermalRenderBudget = RackThermalRenderBudget(
        tier = RackThermalRenderTier.MODERATE_TRIMMED,
        enableDynamicChromeSpecularSweep = true,
        enableBasketWeldGlints = false,
        enableCenterPoleAndFlangeOptics = false,
        enableFrontRetainSoftSpreadShadow = false,
        enableCardBackAoHalo = false,
        enableSecondaryCardMicroShadows = false,
        enableSecondaryAmbientShading = true,
        developShaderDensityScale = MODERATE_DEVELOP_DENSITY_SCALE,
        enableDevelopColorDither = true,
    )

    /** 重度及以上发热保帧预算（关闭动态流光扫光与次级环境压暗，稳守 3D 旋转与纵滑流畅帧率）。 */
    val SEVERE_GUARD_BUDGET: RackThermalRenderBudget = RackThermalRenderBudget(
        tier = RackThermalRenderTier.SEVERE_GUARD,
        enableDynamicChromeSpecularSweep = false,
        enableBasketWeldGlints = false,
        enableCenterPoleAndFlangeOptics = false,
        enableFrontRetainSoftSpreadShadow = false,
        enableCardBackAoHalo = false,
        enableSecondaryCardMicroShadows = false,
        enableSecondaryAmbientShading = false,
        developShaderDensityScale = SEVERE_DEVELOP_DENSITY_SCALE,
        enableDevelopColorDither = false,
    )

    /**
     * 将系统热状态整数（`PowerManager.THERMAL_STATUS_*`）确定性映射为 3D 书架渲染分级：
     * - `<= LIGHT (1)`（含负数异常值与 `NORMAL (0)`）→ [RackThermalRenderTier.FULL]；
     * - `MODERATE (2)` → [RackThermalRenderTier.MODERATE_TRIMMED]；
     * - `>= SEVERE (3)`（含 `CRITICAL` / `EMERGENCY` / `SHUTDOWN` 及更高扩展值）→ [RackThermalRenderTier.SEVERE_GUARD]。
     */
    fun resolveTier(thermalStatus: Int): RackThermalRenderTier = when {
        thermalStatus >= THERMAL_STATUS_SEVERE -> RackThermalRenderTier.SEVERE_GUARD
        thermalStatus >= THERMAL_STATUS_MODERATE -> RackThermalRenderTier.MODERATE_TRIMMED
        else -> RackThermalRenderTier.FULL
    }

    /**
     * 将全局 [CraftRenderTier] 桥接映射为 3D 书架渲染分级。
     */
    fun resolveTierFromCraftTier(craftTier: CraftRenderTier): RackThermalRenderTier = when (craftTier) {
        CraftRenderTier.ULTRA -> RackThermalRenderTier.FULL
        CraftRenderTier.BALANCED -> RackThermalRenderTier.MODERATE_TRIMMED
        CraftRenderTier.THERMAL_GUARD -> RackThermalRenderTier.SEVERE_GUARD
    }

    /**
     * 将全局 [CraftRenderTier] 转换为等效系统热状态整数，供统一预算链路使用。
     */
    fun thermalStatusFromCraftTier(craftTier: CraftRenderTier): Int = when (craftTier) {
        CraftRenderTier.ULTRA -> THERMAL_STATUS_NORMAL
        CraftRenderTier.BALANCED -> THERMAL_STATUS_MODERATE
        CraftRenderTier.THERMAL_GUARD -> THERMAL_STATUS_SEVERE
    }

    /**
     * 返回指定 3D 书架热分级对应的不可变预算常量（零分配）。
     */
    fun budgetFor(tier: RackThermalRenderTier): RackThermalRenderBudget = when (tier) {
        RackThermalRenderTier.FULL -> FULL_BUDGET
        RackThermalRenderTier.MODERATE_TRIMMED -> MODERATE_TRIMMED_BUDGET
        RackThermalRenderTier.SEVERE_GUARD -> SEVERE_GUARD_BUDGET
    }

    /**
     * 直接由系统热状态整数解析 3D 书架渲染预算快照（零分配）。
     */
    fun resolveBudget(thermalStatus: Int): RackThermalRenderBudget =
        budgetFor(resolveTier(thermalStatus))

    /**
     * 直接由 `SystemThermalObserver.renderBudget` 的 [CraftRenderBudget] 解析 3D 书架渲染预算快照（零分配）。
     */
    fun resolveBudgetFromCraftBudget(craftBudget: CraftRenderBudget): RackThermalRenderBudget =
        budgetFor(resolveTierFromCraftTier(craftBudget.tier))
}
