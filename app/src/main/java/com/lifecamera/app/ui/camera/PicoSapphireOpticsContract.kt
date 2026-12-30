package com.lifecamera.app.ui.camera

import kotlin.math.hypot

/**
 * Pico 1:1 蓝宝石光学取景窗单帧不可变光学状态（纯数值结构，零每帧堆分配，支持 JVM 单测）。
 *
 * @property glintOriginX 蓝宝石倒角镀膜扫光重心归一化 X 坐标（严格钳位至 `0.12f..0.88f`）
 * @property glintOriginY 蓝宝石倒角镀膜扫光重心归一化 Y 坐标（严格钳位至 `0.12f..0.88f`）
 * @property glintAlpha 倒角微反光强度（极克制防抢镜，严格钳位至 `0.06f..0.22f`）
 * @property vignetteEdgeAlpha 光学四角边缘暗角强度（严格钳位至 `0.14f..0.24f`，中心 70% 完全通透零偏色）
 * @property innerBevelShadowAlpha 内槽 `2dp` 物理接触压影强度（严格钳位至 `0.18f..0.42f`，快门压下时微收）
 * @property coatingTintPhase 蓝宝石镀膜色相相位（`0f` 偏冷蓝镀膜 → `1f` 偏琥珀微暖反光，范围 `0f..1f`）
 */
data class SapphireOpticalState(
    val glintOriginX: Float,
    val glintOriginY: Float,
    val glintAlpha: Float,
    val vignetteEdgeAlpha: Float,
    val innerBevelShadowAlpha: Float,
    val coatingTintPhase: Float,
)

/**
 * Pico 1:1 蓝宝石光学取景窗纯 Kotlin 物理光学契约（零 Android / Compose 依赖，支持 JVM 单测）。
 *
 * 对标原片 `pico_cam.mp4` 与 Leica / Contax T2 便携旁轴相机的实体蓝宝石光学取景框微工艺：
 * - 根据已滤波陀螺仪倾角单调连续驱动蓝宝石斜切玻璃边缘扫光重心与冷蓝/琥珀微镀膜光泽；
 * - 严格钳位极克制边缘光学暗角（中心 70% 完全通透零偏色），绝不抢夺主体清晰取景；
 * - 快门压下与 320ms 橄榄亚克力闪光灯充能脉冲共振微收暗角与内槽接触压影；
 * - 数学守卫 Pico 常规拍摄零可见文字红线。
 */
object PicoSapphireOpticsContract {

    /** 扫光重心归一化坐标下界 */
    const val GLINT_ORIGIN_MIN: Float = 0.12f

    /** 扫光重心归一化坐标上界 */
    const val GLINT_ORIGIN_MAX: Float = 0.88f

    /** 倒角镀膜微高光强度下界（极克制） */
    const val GLINT_ALPHA_MIN: Float = 0.06f

    /** 倒角镀膜微高光强度上界（防抢镜） */
    const val GLINT_ALPHA_MAX: Float = 0.22f

    /** 光学四角边缘暗角强度下界 */
    const val VIGNETTE_EDGE_ALPHA_MIN: Float = 0.14f

    /** 光学四角边缘暗角强度上界 */
    const val VIGNETTE_EDGE_ALPHA_MAX: Float = 0.24f

    /** 中心完全通透零偏色比例（70%） */
    const val VIGNETTE_CLEAR_CENTER_RATIO: Float = 0.70f

    /** 内槽 2dp 接触压影强度下界 */
    const val INNER_BEVEL_SHADOW_ALPHA_MIN: Float = 0.18f

    /** 内槽 2dp 接触压影强度上界 */
    const val INNER_BEVEL_SHADOW_ALPHA_MAX: Float = 0.42f

    /** 蓝宝石倒角镀膜微反光描边宽度（dp） */
    const val SAPPHIRE_BEVEL_STROKE_DP: Float = 0.75f

    /** 内槽物理接触压影宽度（dp） */
    const val INNER_BEVEL_SHADOW_DP: Float = 2.0f

    /** 取景窗光学倒角半径占边长比例（约 200dp 取景窗对应 16dp 圆角） */
    const val CORNER_RADIUS_RATIO: Float = 0.08f

    /** 取景窗光学倒角半径最小钳位（dp） */
    const val CORNER_RADIUS_MIN_DP: Float = 10f

    /** 取景窗光学倒角半径最大钳位（dp） */
    const val CORNER_RADIUS_MAX_DP: Float = 20f

    /** 非法边长输入时的默认光学倒角半径回退值（dp） */
    const val CORNER_RADIUS_FALLBACK_DP: Float = 16f

    /** 快门满压下时蓝宝石覆层微光学压感回弹缩放下限（绝不影响 1:1 实拍裁剪） */
    const val SHUTTER_PRESS_OPTICAL_MIN_SCALE: Float = 0.992f

    private const val SQRT_2: Float = 1.4142135f

    /**
     * 根据已滤波陀螺仪倾角（`tiltX` / `tiltY`）、快门压感状态（`isShutterPressed`）与
     * 橄榄亚克力闪光灯充能脉冲（`flashChargePulse`）计算蓝宝石取景窗单帧光学状态。
     *
     * 对 `NaN`、`±Infinity` 及超出 `[-1f, 1f]` / `[0f, 1f]` 的极端输入全面安全钳位与归零防御。
     */
    fun computeSapphireOptics(
        tiltX: Float,
        tiltY: Float,
        isShutterPressed: Boolean,
        flashChargePulse: Float,
    ): SapphireOpticalState {
        val safeTiltX = if (tiltX.isFinite()) tiltX.coerceIn(-1f, 1f) else 0f
        val safeTiltY = if (tiltY.isFinite()) tiltY.coerceIn(-1f, 1f) else 0f
        val safeCharge = if (flashChargePulse.isFinite()) flashChargePulse.coerceIn(0f, 1f) else 0f

        // 1. 陀螺仪倾角 → 蓝宝石倒角扫光重心（严格单调连续映射至 0.12f..0.88f）
        val glintOriginX = (0.50f + safeTiltX * 0.38f).coerceIn(GLINT_ORIGIN_MIN, GLINT_ORIGIN_MAX)
        val glintOriginY = (0.44f + safeTiltY * 0.32f).coerceIn(GLINT_ORIGIN_MIN, GLINT_ORIGIN_MAX)

        // 2. 倾斜幅度归一化（0f..1f）
        val tiltMag = (hypot(safeTiltX.toDouble(), safeTiltY.toDouble()).toFloat() / SQRT_2)
            .coerceIn(0f, 1f)

        // 3. 极克制倒角高光强度（0.06f..0.22f）：静止微润，转动与充能脉冲柔和提亮
        val shutterGlintBoost = if (isShutterPressed) 0.015f else 0f
        val glintAlpha = (0.09f + tiltMag * 0.07f + safeCharge * 0.045f + shutterGlintBoost)
            .coerceIn(GLINT_ALPHA_MIN, GLINT_ALPHA_MAX)

        // 4. 极克制光学四角暗角（0.14f..0.24f）：快门压下时微收聚光，与 2.5dp 压感共振
        val shutterVignetteBoost = if (isShutterPressed) 0.04f else 0f
        val vignetteEdgeAlpha = (0.16f + tiltMag * 0.015f + shutterVignetteBoost + safeCharge * 0.015f)
            .coerceIn(VIGNETTE_EDGE_ALPHA_MIN, VIGNETTE_EDGE_ALPHA_MAX)

        // 5. 内槽 2dp 接触压影（0.18f..0.42f）：快门压下时槽壁接触影微收加深
        val shutterBevelShadowBoost = if (isShutterPressed) 0.09f else 0f
        val innerBevelShadowAlpha = (
            0.26f - safeTiltY * 0.025f + shutterBevelShadowBoost - safeCharge * 0.02f
            ).coerceIn(INNER_BEVEL_SHADOW_ALPHA_MIN, INNER_BEVEL_SHADOW_ALPHA_MAX)

        // 6. 冷蓝/琥珀微镀膜光泽相位（0f 冷蓝 ↔ 1f 琥珀暖光）：默认偏冷蓝，倾角与 320ms 闪光灯充能脉冲带动琥珀微光
        val coatingTintPhase = (0.22f + safeTiltX * 0.16f + safeTiltY * 0.10f + safeCharge * 0.42f)
            .coerceIn(0f, 1f)

        return SapphireOpticalState(
            glintOriginX = glintOriginX,
            glintOriginY = glintOriginY,
            glintAlpha = glintAlpha,
            vignetteEdgeAlpha = vignetteEdgeAlpha,
            innerBevelShadowAlpha = innerBevelShadowAlpha,
            coatingTintPhase = coatingTintPhase,
        )
    }

    /**
     * 计算快门压下瞬间的蓝宝石微光学压感回弹缩放系数（`1.0f -> 0.992f`，零 `fadeIn`/`fadeOut`）。
     */
    fun computeShutterOpticalScale(shutterPressProgress: Float): Float {
        val safePress = if (shutterPressProgress.isFinite()) shutterPressProgress.coerceIn(0f, 1f) else 0f
        return (1f - (1f - SHUTTER_PRESS_OPTICAL_MIN_SCALE) * safePress)
            .coerceIn(SHUTTER_PRESS_OPTICAL_MIN_SCALE, 1f)
    }

    /**
     * 根据 1:1 取景窗边长等比计算精确蓝宝石光学倒角半径（dp），钳位至 `[10f, 20f]` 防止极端屏幕变形。
     */
    fun computeSapphireCornerRadiusDp(viewfinderSizeDp: Float): Float {
        if (!viewfinderSizeDp.isFinite() || viewfinderSizeDp <= 0f) {
            return CORNER_RADIUS_FALLBACK_DP
        }
        return (viewfinderSizeDp * CORNER_RADIUS_RATIO)
            .coerceIn(CORNER_RADIUS_MIN_DP, CORNER_RADIUS_MAX_DP)
    }

    /**
     * 数学守卫 Pico 常规取景覆盖层「零可见提示文字」红线：
     * 仅当渲染覆盖层文本列表为空或全部为空白字符串时返回 `true`。
     */
    fun verifyZeroTextRedline(renderedOverlayTexts: List<String>): Boolean =
        renderedOverlayTexts.all { it.isBlank() }
}
