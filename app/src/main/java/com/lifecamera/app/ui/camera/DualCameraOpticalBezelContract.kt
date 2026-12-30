package com.lifecamera.app.ui.camera

import com.lifecamera.app.ui.accessibility.AccessibilitySemanticsContract
import com.lifecamera.app.ui.perf.CraftRenderTier
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 双摄 PiP 悬浮光学镜框双层物理投影与阳极钛灰 CNC 微倒角单帧规格（纯 Kotlin 不可变数据，零 Android 依赖）：
 * - [dragLiftProgress]：归一化悬浮抬升海拔进度（`0f` 静止贴合态 → `1f` 拖拽悬浮态）；
 * - [contactShadowElevationDp] / [contactShadowSpreadDp] / [contactShadowOffsetYDp] / [contactShadowAlpha]：
 *   近场短距接触影参数（静止时紧凑贴合托住镜框底缘，拖拽抬升时柔和收散）；
 * - [ambientShadowElevationDp] / [ambientShadowSpreadDp] / [ambientShadowOffsetYDp] / [ambientShadowAlpha]：
 *   远场扩散柔焦投射影参数（随海拔抬升同步放大扩散半径、纵向偏置与层次感）；
 * - [bezelOuterStrokeDp] / [bezelInnerSeamDp]：外层阳极钛灰 CNC 微倒角描边宽与内层深暗装配缝宽；
 * - [bezelHighlightAlpha] / [bezelShadowEdgeAlpha] / [bezelHighlightAngleDeg]：
 *   阳极钛灰 CNC 微倒角高光捕光强度、对侧阴线深度与掠射高光角；
 * - [opticalGrazingSheenAlpha]：极克制光学镜面掠射微光不透明度（硬红线严格 `<= 0.07f`）；
 * - [sheenCenterOffsetX] / [sheenCenterOffsetY]：受陀螺仪倾角驱动的镜面微光重心归一化偏移（`[-1f, 1f]`，`THERMAL_GUARD` 时静态归零）；
 * - [isThermalStatic]：是否因 `THERMAL_GUARD` 热降级自动静态化。
 */
data class PipFloatingOpticsSpec(
    val dragLiftProgress: Float,
    val contactShadowElevationDp: Float,
    val contactShadowSpreadDp: Float,
    val contactShadowOffsetYDp: Float,
    val contactShadowAlpha: Float,
    val ambientShadowElevationDp: Float,
    val ambientShadowSpreadDp: Float,
    val ambientShadowOffsetYDp: Float,
    val ambientShadowAlpha: Float,
    val bezelOuterStrokeDp: Float,
    val bezelInnerSeamDp: Float,
    val bezelHighlightAlpha: Float,
    val bezelShadowEdgeAlpha: Float,
    val bezelHighlightAngleDeg: Float,
    val opticalGrazingSheenAlpha: Float,
    val sheenCenterOffsetX: Float,
    val sheenCenterOffsetY: Float,
    val isThermalStatic: Boolean,
)

/**
 * 50/50 分屏中央 `1.5dp` 哑光枪灰 CNC 光学隔断条与主副互换钮按压物理规格（纯 Kotlin 不可变数据）：
 * - [septumThicknessDp]：中央哑光枪灰 CNC 光学隔断条物理厚度（固定 `1.5f` dp）；
 * - [upperChamferHighlightAlpha]：上沿（上下分屏）或左沿（左右分屏）CNC 微倒角捕光高光强度；
 * - [lowerChamferShadowAlpha]：下沿（上下分屏）或右沿（左右分屏）装配阴线暗边强度；
 * - [lowerChamferMicroCatchAlpha]：下沿/右沿极细二次微倒角金属反光强度；
 * - [swapButtonScale]：主副互换按钮按压微缩反馈比例（严格钳位至 `0.94f..1.0f`）；
 * - [swapRotationDegrees]：互换旋转进度映射角（`0f..180f`）；
 * - [swapCoupledHighlightAlpha]：与互换旋转进度耦合的中缝及圆钮倒角微高光强度（首尾严格归 `0f`，中点达峰）；
 * - [swapButtonRimHighlightAlpha]：互换圆钮外缘阳极金属倒角综合捕光强度；
 * - [isThermalStatic]：是否因 `THERMAL_GUARD` 热降级自动静态化。
 */
data class SplitSeptumCraftSpec(
    val septumThicknessDp: Float,
    val upperChamferHighlightAlpha: Float,
    val lowerChamferShadowAlpha: Float,
    val lowerChamferMicroCatchAlpha: Float,
    val swapButtonScale: Float,
    val swapRotationDegrees: Float,
    val swapCoupledHighlightAlpha: Float,
    val swapButtonRimHighlightAlpha: Float,
    val isThermalStatic: Boolean,
)

/**
 * PiP 安全区避让边距规格（单位：dp），保证 PiP 绝不与顶部画幅栏、长按 `AE/AF 锁定` 标或底部快门区重叠。
 */
data class PipSafeMarginsDp(
    val topDp: Float,
    val bottomDp: Float,
    val sideDp: Float,
)

/**
 * 双摄 PiP 悬浮光学镜框与 50/50 分屏 CNC 金属隔断条物理微工艺契约（纯 Kotlin，零 Android / Compose 运行时依赖）。
 *
 * 对标 **Leica / (Not Boring) Camera / Halide** 精密机械光学组件质感：
 * 1. **PiP 悬浮镜框海拔双层物理投影与金属微倒角（[computePipFloatingOpticsSpec]）**：
 *    - 静止贴合态短距接触影与拖拽抬升态扩散柔焦投射影之间按海拔进度严格单调插值；
 *    - 阳极钛灰 CNC 微倒角外框高光与极克制光学镜面掠射微光（硬红线严格 `<= 0.07f`）；
 *    - `THERMAL_GUARD` 热降级自动静态化，全面防御 `NaN` / `Infinity` 与负值。
 * 2. **50/50 分屏 CNC 光学隔断条与主副互换钮按压物理（[computeSplitSeptumCraftSpec]）**：
 *    - 计算 `1.5dp` 哑光枪灰 CNC 隔断条上/下微倒角捕光强度、互换按钮按压微缩反馈（`0.94f..1.0f`）与互换旋转进度耦合微高光。
 * 3. **安全区与热区守卫（[resolvePipTouchTargetSizeDp] / [resolvePipSafeMarginsDp] / [doesRectOverlapProtectedZone]）**：
 *    - 确保 PiP 拖拽/互换控制严格满足 `>= 48dp` 触控热区，且绝不与顶部画幅栏、长按 `AE/AF 锁定` 标或底部快门区重叠。
 */
object DualCameraOpticalBezelContract {

    // ---- PiP 悬浮光学镜框与双层物理投影硬红线常量 ----

    /** 光学镜面掠射微光允许的绝对不透明度上限（硬红线 `<= 0.07f`）。 */
    const val MAX_OPTICAL_GRAZING_SHEEN_ALPHA: Float = 0.07f

    /** 静止贴合态基础光学镜面掠射微光不透明度。 */
    const val REST_OPTICAL_GRAZING_SHEEN_ALPHA: Float = 0.032f

    /** `THERMAL_GUARD` 热降级档位静态化镜面掠射微光不透明度。 */
    const val THERMAL_STATIC_GRAZING_SHEEN_ALPHA: Float = 0.024f

    /** 静止贴合态 vs 拖拽悬浮态近场接触影参数（dp）。 */
    const val REST_CONTACT_SHADOW_ELEVATION_DP: Float = 3.5f
    const val DRAG_CONTACT_SHADOW_ELEVATION_DP: Float = 8.5f
    const val REST_CONTACT_SHADOW_SPREAD_DP: Float = 2.5f
    const val DRAG_CONTACT_SHADOW_SPREAD_DP: Float = 6.5f
    const val REST_CONTACT_SHADOW_OFFSET_Y_DP: Float = 1.5f
    const val DRAG_CONTACT_SHADOW_OFFSET_Y_DP: Float = 4.0f
    const val REST_CONTACT_SHADOW_ALPHA: Float = 0.44f
    const val DRAG_CONTACT_SHADOW_ALPHA: Float = 0.28f

    /** 静止贴合态 vs 拖拽悬浮态远场扩散柔焦投射影参数（dp）。 */
    const val REST_AMBIENT_SHADOW_ELEVATION_DP: Float = DualCameraContract.PIP_REST_ELEVATION_DP
    const val DRAG_AMBIENT_SHADOW_ELEVATION_DP: Float = DualCameraContract.PIP_DRAG_ELEVATION_DP
    const val REST_AMBIENT_SHADOW_SPREAD_DP: Float = 6.0f
    const val DRAG_AMBIENT_SHADOW_SPREAD_DP: Float = 15.0f
    const val REST_AMBIENT_SHADOW_OFFSET_Y_DP: Float = 3.0f
    const val DRAG_AMBIENT_SHADOW_OFFSET_Y_DP: Float = 9.0f
    const val REST_AMBIENT_SHADOW_ALPHA: Float = 0.24f
    const val DRAG_AMBIENT_SHADOW_ALPHA: Float = 0.36f

    /** 阳极钛灰 CNC 微倒角外框与内层装配缝宽度（dp）。 */
    const val BEZEL_OUTER_STROKE_DP: Float = DualCameraContract.PIP_OUTER_RIM_DP
    const val BEZEL_INNER_SEAM_DP: Float = DualCameraContract.PIP_INNER_SEAM_DP

    /** 静态基准高光入射角（度，左上 45° 方向对应 `135°` 顺斜渐变）。 */
    const val STATIC_BEZEL_HIGHLIGHT_ANGLE_DEG: Float = 135.0f

    /** 瞬时拖拽速度归一化参考上限（px/s）。 */
    const val VELOCITY_OPTICS_REFERENCE_PX_PER_SEC: Float = 2400f

    // ---- 50/50 分屏 CNC 光学隔断条与主副互换钮常量 ----

    /** 50/50 分屏中央哑光枪灰 CNC 光学隔断条物理宽度（固定 `1.5dp`）。 */
    const val SEPTUM_THICKNESS_DP: Float = 1.5f

    /** 哑光枪灰 CNC 隔断条底色与高光色十六进制常量（便于预览与 `DualPhotoCompositor` 材质同源）。 */
    const val SEPTUM_MATTE_GUNMETAL_HEX: Long = 0xFF1F2127L
    const val TITANIUM_BEZEL_HIGHLIGHT_HEX: Long = 0xFFDCE2ECL
    const val TITANIUM_BEZEL_MID_HEX: Long = 0xFF8B93A1L
    const val TITANIUM_BEZEL_DEEP_HEX: Long = 0xFF393E48L

    /** 主副互换钮按压微缩反馈严格区间（`0.94f..1.0f`）。 */
    const val SWAP_BUTTON_PRESSED_SCALE_MIN: Float = 0.94f
    const val SWAP_BUTTON_REST_SCALE_MAX: Float = 1.0f

    /** 互换旋转进度耦合微高光最大不透明度（中点 `0.5f` 达峰，首尾严格归 `0f`）。 */
    const val SWAP_COUPLED_HIGHLIGHT_MAX_ALPHA: Float = 0.24f

    // ---- 安全区与热区守卫常量 ----

    /** PiP 拖拽/互换控制最小触控热区下限（严格 `>= 48dp`）。 */
    const val MIN_TOUCH_TARGET_DP: Float = AccessibilitySemanticsContract.MIN_TOUCH_TARGET_DP

    /** 触控热区合理安全上限（dp），防御极大或非有限输入。 */
    const val MAX_TOUCH_TARGET_DP: Float = 1024.0f

    /** Pro / Pico 顶部画幅栏与底部快门/形态条安全避让基准（dp）。 */
    const val PRO_TOP_ASPECT_BAR_GUARD_DP: Float = 52.0f
    const val PICO_TOP_BAR_GUARD_DP: Float = 38.0f
    const val PRO_BOTTOM_SHUTTER_GUARD_DP: Float = 86.0f
    const val PICO_BOTTOM_GUARD_DP: Float = 12.0f
    const val PRO_SIDE_GUARD_DP: Float = 12.0f
    const val PICO_SIDE_GUARD_DP: Float = 10.0f

    /** 长按 `AE/AF 锁定` 标保护外扩安全裕度（dp）。 */
    const val AE_AF_LOCK_BADGE_EXTRA_TOP_DP: Float = 8.0f

    private const val SQRT_2: Float = 1.4142135f

    /**
     * 计算 PiP 悬浮光学镜框双层物理投影、阳极钛灰 CNC 微倒角外框高光与极克制光学镜面掠射微光规格：
     * - 静止贴合短距接触影与拖拽抬升扩散柔焦投射影按海拔进度严格单调插值；
     * - 光学镜面掠射微光严格守卫 `<= 0.07f`；
     * - [isThermalGuard] 为 `true` 时自动静态化（忽略陀螺仪倾角与瞬时速度扰动）；
     * - 全面防御 `NaN` / `Infinity` 与负值。
     */
    fun computePipFloatingOpticsSpec(
        isDragging: Boolean,
        velocityPxPerSec: Float = 0f,
        gyroTiltX: Float = 0f,
        gyroTiltY: Float = 0f,
        isThermalGuard: Boolean = false,
        dragLiftProgress: Float = if (isDragging) 1f else 0f,
    ): PipFloatingOpticsSpec {
        val rawLift = if (dragLiftProgress.isFinite()) {
            dragLiftProgress.coerceIn(0f, 1f)
        } else {
            if (isDragging) 1f else 0f
        }
        // 当明确处于拖拽态且未显式传入中间插值时，保证 lift 严格大于 0；静止且未传插值时为 0
        val lift = rawLift.coerceIn(0f, 1f)

        val safeVelocity = if (isThermalGuard || lift <= 0.001f) {
            0f
        } else {
            sanitizeNonNegative(velocityPxPerSec).coerceAtMost(DualPipPhysicsContract.MAX_VELOCITY_PX_PER_SEC)
        }
        val velocityNorm = (safeVelocity / VELOCITY_OPTICS_REFERENCE_PX_PER_SEC).coerceIn(0f, 1f) * lift

        val safeTiltX = if (isThermalGuard) 0f else sanitizeUnitSigned(gyroTiltX)
        val safeTiltY = if (isThermalGuard) 0f else sanitizeUnitSigned(gyroTiltY)
        val tiltMagnitude = (hypot(safeTiltX.toDouble(), safeTiltY.toDouble()).toFloat() / SQRT_2)
            .coerceIn(0f, 1f)

        // 1. 双层物理投影：严格海拔插值（静止短距接触影 -> 拖拽抬升扩散柔焦投射影）
        val contactElevationDp = lerp(REST_CONTACT_SHADOW_ELEVATION_DP, DRAG_CONTACT_SHADOW_ELEVATION_DP, lift)
        val contactSpreadDp = lerp(REST_CONTACT_SHADOW_SPREAD_DP, DRAG_CONTACT_SHADOW_SPREAD_DP, lift)
        val contactOffsetYDp = lerp(REST_CONTACT_SHADOW_OFFSET_Y_DP, DRAG_CONTACT_SHADOW_OFFSET_Y_DP, lift)
        val contactAlpha = lerp(REST_CONTACT_SHADOW_ALPHA, DRAG_CONTACT_SHADOW_ALPHA, lift)

        val speedElevationBoost = if (isThermalGuard) 0f else velocityNorm * 1.6f
        val ambientElevationDp = (lerp(REST_AMBIENT_SHADOW_ELEVATION_DP, DRAG_AMBIENT_SHADOW_ELEVATION_DP, lift) + speedElevationBoost)
            .coerceIn(REST_AMBIENT_SHADOW_ELEVATION_DP, DRAG_AMBIENT_SHADOW_ELEVATION_DP + 1.6f)
        val ambientSpreadDp = lerp(REST_AMBIENT_SHADOW_SPREAD_DP, DRAG_AMBIENT_SHADOW_SPREAD_DP, lift) + speedElevationBoost * 0.75f
        val ambientOffsetYDp = lerp(REST_AMBIENT_SHADOW_OFFSET_Y_DP, DRAG_AMBIENT_SHADOW_OFFSET_Y_DP, lift) + speedElevationBoost * 0.45f
        val ambientAlpha = lerp(REST_AMBIENT_SHADOW_ALPHA, DRAG_AMBIENT_SHADOW_ALPHA, lift)

        // 2. 阳极钛灰 CNC 微倒角外框高光与对侧装配阴线
        val bezelHighlightAlpha = if (isThermalGuard) {
            lerp(0.58f, 0.68f, lift)
        } else {
            (lerp(0.62f, 0.76f, lift) + tiltMagnitude * 0.06f + velocityNorm * 0.04f).coerceIn(0.52f, 0.86f)
        }
        val bezelShadowEdgeAlpha = lerp(0.68f, 0.76f, lift).coerceIn(0.60f, 0.82f)
        val bezelHighlightAngleDeg = if (isThermalGuard) {
            STATIC_BEZEL_HIGHLIGHT_ANGLE_DEG
        } else {
            (STATIC_BEZEL_HIGHLIGHT_ANGLE_DEG + safeTiltX * 18f - safeTiltY * 12f).coerceIn(105f, 165f)
        }

        // 3. 极克制光学镜面掠射微光：硬红线严格 <= 0.07f
        val opticalGrazingSheenAlpha = if (isThermalGuard) {
            THERMAL_STATIC_GRAZING_SHEEN_ALPHA
        } else {
            val baseSheen = lerp(REST_OPTICAL_GRAZING_SHEEN_ALPHA, 0.052f, lift)
            (baseSheen + tiltMagnitude * 0.011f + velocityNorm * 0.007f)
                .coerceIn(0f, MAX_OPTICAL_GRAZING_SHEEN_ALPHA)
        }

        return PipFloatingOpticsSpec(
            dragLiftProgress = lift,
            contactShadowElevationDp = contactElevationDp,
            contactShadowSpreadDp = contactSpreadDp,
            contactShadowOffsetYDp = contactOffsetYDp,
            contactShadowAlpha = contactAlpha,
            ambientShadowElevationDp = ambientElevationDp,
            ambientShadowSpreadDp = ambientSpreadDp,
            ambientShadowOffsetYDp = ambientOffsetYDp,
            ambientShadowAlpha = ambientAlpha,
            bezelOuterStrokeDp = BEZEL_OUTER_STROKE_DP,
            bezelInnerSeamDp = BEZEL_INNER_SEAM_DP,
            bezelHighlightAlpha = bezelHighlightAlpha,
            bezelShadowEdgeAlpha = bezelShadowEdgeAlpha,
            bezelHighlightAngleDeg = bezelHighlightAngleDeg,
            opticalGrazingSheenAlpha = opticalGrazingSheenAlpha,
            sheenCenterOffsetX = safeTiltX,
            sheenCenterOffsetY = safeTiltY,
            isThermalStatic = isThermalGuard,
        )
    }

    /**
     * 便捷重载：直接接收 [CraftRenderTier] 自动映射 `THERMAL_GUARD` 热降级静态化。
     */
    fun computePipFloatingOpticsSpec(
        isDragging: Boolean,
        velocityPxPerSec: Float = 0f,
        gyroTiltX: Float = 0f,
        gyroTiltY: Float = 0f,
        renderTier: CraftRenderTier,
        dragLiftProgress: Float = if (isDragging) 1f else 0f,
    ): PipFloatingOpticsSpec = computePipFloatingOpticsSpec(
        isDragging = isDragging,
        velocityPxPerSec = velocityPxPerSec,
        gyroTiltX = gyroTiltX,
        gyroTiltY = gyroTiltY,
        isThermalGuard = renderTier == CraftRenderTier.THERMAL_GUARD,
        dragLiftProgress = dragLiftProgress,
    )

    /**
     * 计算 50/50 分屏中央 `1.5dp` 哑光枪灰 CNC 光学隔断条的上/下微倒角捕光强度、
     * 主副互换按钮按压微缩反馈（严格 `0.94f..1.0f`）与互换旋转进度耦合微高光：
     * - [pressProgress] 严格钳位至 `[0f, 1f]`，映射按压微缩比例 `1.0f -> 0.94f`；
     * - [swapRotationProgress] 驱动 `0° -> 180°` 旋转耦合脉冲（首尾 `0f`/`1f` 严格归 `0f`，中点 `0.5f` 达峰）；
     * - [isThermalGuard] 自动静态化陀螺仪倾角扰动；全面防御 `NaN` / `Infinity` 与负值。
     */
    fun computeSplitSeptumCraftSpec(
        isPressed: Boolean = false,
        pressProgress: Float = if (isPressed) 1f else 0f,
        swapRotationProgress: Float = 1f,
        gyroTiltX: Float = 0f,
        gyroTiltY: Float = 0f,
        isThermalGuard: Boolean = false,
    ): SplitSeptumCraftSpec {
        val safePress = if (pressProgress.isFinite()) {
            pressProgress.coerceIn(0f, 1f)
        } else {
            if (isPressed) 1f else 0f
        }
        val safeSwapProgress = if (swapRotationProgress.isFinite()) {
            swapRotationProgress.coerceIn(0f, 1f)
        } else {
            1f
        }

        val safeTiltX = if (isThermalGuard) 0f else sanitizeUnitSigned(gyroTiltX)
        val safeTiltY = if (isThermalGuard) 0f else sanitizeUnitSigned(gyroTiltY)
        val tiltBias = if (isThermalGuard) 0f else ((safeTiltX * 0.4f - safeTiltY * 0.6f).coerceIn(-1f, 1f))
        val tiltMag = if (isThermalGuard) {
            0f
        } else {
            (hypot(safeTiltX.toDouble(), safeTiltY.toDouble()).toFloat() / SQRT_2).coerceIn(0f, 1f)
        }

        // 1. 互换旋转进度耦合微高光（正弦半波：首尾严格 0f，0.5f 达峰值）
        val swapPulse = if (safeSwapProgress <= 0f || safeSwapProgress >= 1f) {
            0f
        } else {
            sin(safeSwapProgress.toDouble() * PI).toFloat().coerceIn(0f, 1f)
        }
        val thermalPulseFactor = if (isThermalGuard) 0.72f else 1.0f
        val swapCoupledHighlightAlpha = (SWAP_COUPLED_HIGHLIGHT_MAX_ALPHA * swapPulse * thermalPulseFactor)
            .coerceIn(0f, SWAP_COUPLED_HIGHLIGHT_MAX_ALPHA)
        val swapRotationDegrees = (DualSplitScreenCraftContract.SWAP_ROTATION_TOTAL_DEGREES * safeSwapProgress)
            .coerceIn(0f, DualSplitScreenCraftContract.SWAP_ROTATION_TOTAL_DEGREES)

        // 2. 1.5dp 哑光枪灰 CNC 隔断条上/下微倒角捕光强度
        val baseUpperChamfer = if (isThermalGuard) 0.20f else (0.22f + tiltBias * 0.045f + tiltMag * 0.025f)
        val upperChamferHighlightAlpha = (baseUpperChamfer + swapCoupledHighlightAlpha * 0.35f)
            .coerceIn(0.14f, 0.38f)
        val lowerChamferShadowAlpha = (0.44f - tiltBias * 0.04f).coerceIn(0.34f, 0.54f)
        val lowerChamferMicroCatchAlpha = (
            (if (isThermalGuard) 0.07f else 0.08f - tiltBias * 0.02f) + swapCoupledHighlightAlpha * 0.20f
            ).coerceIn(0.04f, 0.16f)

        // 3. 互换按钮按压微缩反馈：严格钳位至 0.94f..1.0f
        val swapButtonScale = lerp(
            SWAP_BUTTON_REST_SCALE_MAX,
            SWAP_BUTTON_PRESSED_SCALE_MIN,
            safePress,
        ).coerceIn(SWAP_BUTTON_PRESSED_SCALE_MIN, SWAP_BUTTON_REST_SCALE_MAX)

        // 4. 互换按钮外缘倒角捕光（按压微沉 + 旋转耦合微亮）
        val swapButtonRimHighlightAlpha = (
            (if (isThermalGuard) 0.56f else 0.62f + tiltMag * 0.06f) -
                safePress * 0.10f +
                swapCoupledHighlightAlpha * 0.45f
            ).coerceIn(0.42f, 0.84f)

        return SplitSeptumCraftSpec(
            septumThicknessDp = SEPTUM_THICKNESS_DP,
            upperChamferHighlightAlpha = upperChamferHighlightAlpha,
            lowerChamferShadowAlpha = lowerChamferShadowAlpha,
            lowerChamferMicroCatchAlpha = lowerChamferMicroCatchAlpha,
            swapButtonScale = swapButtonScale,
            swapRotationDegrees = swapRotationDegrees,
            swapCoupledHighlightAlpha = swapCoupledHighlightAlpha,
            swapButtonRimHighlightAlpha = swapButtonRimHighlightAlpha,
            isThermalStatic = isThermalGuard,
        )
    }

    /**
     * 安全区与热区守卫：确保 PiP 拖拽/互换控制严格满足 `>= 48dp` 触控热区，
     * 全面防御 `NaN` / `Infinity`、负值与过小视觉尺寸。
     */
    fun resolvePipTouchTargetSizeDp(
        visualSizeDp: Float,
        minTouchTargetDp: Float = MIN_TOUCH_TARGET_DP,
    ): Float {
        val safeMin = if (minTouchTargetDp.isFinite()) {
            max(minTouchTargetDp, MIN_TOUCH_TARGET_DP).coerceAtMost(MAX_TOUCH_TARGET_DP)
        } else {
            MIN_TOUCH_TARGET_DP
        }
        val safeVisual = if (visualSizeDp.isFinite() && visualSizeDp > 0f) {
            visualSizeDp.coerceAtMost(MAX_TOUCH_TARGET_DP)
        } else {
            0f
        }
        return max(safeVisual, safeMin)
    }

    /**
     * 解析 PiP 避让顶部画幅栏、长按 `AE/AF 锁定` 标与底部快门区的最小安全边距（dp）。
     */
    fun resolvePipSafeMarginsDp(
        isProMode: Boolean,
        isAeAfLocked: Boolean = false,
        topAspectBarHeightDp: Float = if (isProMode) PRO_TOP_ASPECT_BAR_GUARD_DP else PICO_TOP_BAR_GUARD_DP,
        bottomShutterZoneDp: Float = if (isProMode) PRO_BOTTOM_SHUTTER_GUARD_DP else PICO_BOTTOM_GUARD_DP,
    ): PipSafeMarginsDp {
        val baseTop = if (isProMode) PRO_TOP_ASPECT_BAR_GUARD_DP else PICO_TOP_BAR_GUARD_DP
        val baseBottom = if (isProMode) PRO_BOTTOM_SHUTTER_GUARD_DP else PICO_BOTTOM_GUARD_DP
        val baseSide = if (isProMode) PRO_SIDE_GUARD_DP else PICO_SIDE_GUARD_DP

        val safeTopReq = if (topAspectBarHeightDp.isFinite() && topAspectBarHeightDp > 0f) {
            max(topAspectBarHeightDp, baseTop)
        } else {
            baseTop
        }
        val lockExtra = if (isProMode && isAeAfLocked) AE_AF_LOCK_BADGE_EXTRA_TOP_DP else 0f
        val safeBottomReq = if (bottomShutterZoneDp.isFinite() && bottomShutterZoneDp > 0f) {
            max(bottomShutterZoneDp, baseBottom)
        } else {
            baseBottom
        }
        return PipSafeMarginsDp(
            topDp = (safeTopReq + lockExtra).coerceAtMost(240f),
            bottomDp = safeBottomReq.coerceAtMost(240f),
            sideDp = baseSide,
        )
    }

    /**
     * 检测两个取景器矩形是否存在面积重叠（用于校验 PiP 绝不侵入顶部画幅栏、`AE/AF 锁定` 标或底部快门区）。
     */
    fun doesRectOverlapProtectedZone(
        pipRect: DualViewportRect,
        protectedRect: DualViewportRect,
        tolerancePx: Float = 0.5f,
    ): Boolean {
        val eps = if (tolerancePx.isFinite() && tolerancePx >= 0f) tolerancePx else 0f
        val overlapX = min(pipRect.right, protectedRect.right) - max(pipRect.left, protectedRect.left)
        val overlapY = min(pipRect.bottom, protectedRect.bottom) - max(pipRect.top, protectedRect.top)
        return overlapX > eps && overlapY > eps
    }

    private fun lerp(start: Float, stop: Float, fraction: Float): Float {
        val t = fraction.coerceIn(0f, 1f)
        return start + (stop - start) * t
    }

    private fun sanitizeUnitSigned(value: Float): Float =
        if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f

    private fun sanitizeNonNegative(value: Float): Float =
        if (value.isFinite() && value > 0f) value else 0f
}
