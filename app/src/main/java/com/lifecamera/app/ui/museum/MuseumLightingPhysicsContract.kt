package com.lifecamera.app.ui.museum

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 陀螺仪 × 3D 卡片倾角物理反射光耦合后的等效入射光偏移（纯 Kotlin 不可变值模型）：
 * - [lightX]：等效水平入射光偏移，严格钳位在 `[-1f, 1f]`（负值偏左、正值偏右）；
 * - [lightY]：等效垂直入射光偏移，严格钳位在 `[-1f, 1f]`（负值偏顶、正值偏底）；
 * - [isDynamic]：`true` 表示由陀螺仪与卡片 3D 旋转角实时耦合驱动，`false` 表示处于静态展厅主光回退态（如 `THERMAL_GUARD`）。
 */
data class MuseumLightVector(
    val lightX: Float,
    val lightY: Float,
    val isDynamic: Boolean,
)

/**
 * 博物馆抗眩光光学玻璃（Tru Vue Optium 标杆）极克制斜向掠射微光参数：
 * - [sweepFraction]：微光带中心在玻璃宽度上的归一化位置（严格钳位在 `[0.08f, 0.92f]`）；
 * - [slantAngleDeg]：斜向微光带倾斜角（度，随画幅宽高比与等效光向微调，钳位在 `[22f, 42f]`）；
 * - [primaryAlpha]：主微光带透明度，严格守卫 `<= 0.085f`，绝不发白或遮挡照片本色；
 * - [secondaryAlpha]：伴随细微掠射丝带透明度，严格 `<= primaryAlpha` 且 `<= 0.085f`；
 * - [edgeSheenAlpha]：`0.5.dp` 内窗光学玻璃边缘折射细线透明度权重。
 */
data class GlassGlintSpec(
    val sweepFraction: Float,
    val slantAngleDeg: Float,
    val primaryAlpha: Float,
    val secondaryAlpha: Float,
    val edgeSheenAlpha: Float,
)

/**
 * 45° 斜切无酸博物馆卡纸芯层（`1.25.dp`）四边受光/背光透明度权重：
 * - [topHighlightAlpha]：上内沿受光暖象牙纸芯高光透明度权重；
 * - [leftHighlightAlpha]：左内沿受光暖象牙纸芯高光透明度权重；
 * - [bottomShadowAlpha]：下内沿背光微嵌阴影透明度权重；
 * - [rightShadowAlpha]：右内沿背光微嵌阴影透明度权重；
 * - [bevelCoreWidthDp]：无酸棉纸 45° 斜切芯层标准宽度（固定 `1.25f` dp）。
 */
data class MatBevelLighting(
    val topHighlightAlpha: Float,
    val leftHighlightAlpha: Float,
    val bottomShadowAlpha: Float,
    val rightShadowAlpha: Float,
    val bevelCoreWidthDp: Float = MuseumLightingPhysicsContract.MAT_BEVEL_CORE_DP,
)

/**
 * 第 58 轮博物馆装裱物理光照耦合契约（对标 MoMA 博物馆装裱工艺 / Google Filament PBR / (Not Boring) Vibes）：
 * - 纯 Kotlin 零 Android / Compose 框架依赖，100% 支持 JVM 独立单元测试；
 * - 统一驱动 `MuseumFramePbrShader` 主光偏移、防眩光学玻璃斜向微掠光以及 `1.25.dp` 45° 斜切无酸卡纸纸芯受光微工艺；
 * - 严格防御 `NaN` / `Infinity` 与越界角度输入；在 `enableDynamicLight == false`（如 `THERMAL_GUARD`）时
 *   零多余计算平滑回退至博物馆经典 `35°` 顶偏左静谧展厅主光。
 */
object MuseumLightingPhysicsContract {

    /** 博物馆经典展厅主射灯顶偏左角度（35°）。 */
    const val STATIC_GALLERY_LIGHT_ANGLE_DEG: Float = 35f

    /** 经典 35° 顶偏左展厅静谧主光基准幅值（为动态耦合留足 `[-1f, 1f]` 双向余量）。 */
    const val STATIC_GALLERY_LIGHT_MAGNITUDE: Float = 0.30f

    /** 经典 35° 顶偏左静谧展厅主光水平分量（`-0.30 * sin(35°)`）。 */
    val STATIC_GALLERY_LIGHT_X: Float =
        (-STATIC_GALLERY_LIGHT_MAGNITUDE * sin(STATIC_GALLERY_LIGHT_ANGLE_DEG * PI / 180.0)).toFloat()

    /** 经典 35° 顶偏左静谧展厅主光垂直分量（`-0.30 * cos(35°)`）。 */
    val STATIC_GALLERY_LIGHT_Y: Float =
        (-STATIC_GALLERY_LIGHT_MAGNITUDE * cos(STATIC_GALLERY_LIGHT_ANGLE_DEG * PI / 180.0)).toFloat()

    /** 预计算静谧展厅主光常量实例（`THERMAL_GUARD` 零多余计算直接复用）。 */
    val STATIC_GALLERY_LIGHT: MuseumLightVector = MuseumLightVector(
        lightX = STATIC_GALLERY_LIGHT_X,
        lightY = STATIC_GALLERY_LIGHT_Y,
        isDynamic = false,
    )

    /** 陀螺仪水平倾角耦合增益。 */
    const val GYRO_TILT_X_GAIN: Float = 0.56f

    /** 陀螺仪垂直倾角耦合增益。 */
    const val GYRO_TILT_Y_GAIN: Float = 0.52f

    /** 卡片 3D 水平旋转角（`rotationY`）按光学反射定律 `sin(2θ)` 的水平光移耦合增益。 */
    const val CARD_ROTATION_REFLECTION_GAIN: Float = 0.68f

    /** 卡片 3D 水平旋转角物理钳位上限（±45°，保证 `sin(2θ)` 严格单调递增）。 */
    const val MAX_CARD_ROTATION_Y_DEG: Float = 45f

    /** 博物馆抗眩光光学玻璃掠射高光硬上限（严格 `<= 0.065f`，中心完全通透无雾感，绝不遮挡或发白照片本色）。 */
    const val MAX_GLASS_GLINT_ALPHA: Float = 0.065f

    /** 抗眩光玻璃基础微弱掠射透明度下限。 */
    const val MIN_GLASS_GLINT_ALPHA: Float = 0.018f

    /** 抗眩光博物馆光学玻璃垂直入射菲涅尔基准折射系数（F0 = 0.04）。 */
    const val GLASS_FRESNEL_F0: Float = 0.04f

    /** 45° 斜切无酸博物馆卡纸纸芯标准宽度（`1.25.dp`）。 */
    const val MAT_BEVEL_CORE_DP: Float = 1.25f

    /** 默认画幅宽高比安全回退值（3:4）。 */
    const val DEFAULT_ASPECT_RATIO: Float = 0.75f

    /**
     * 按光学反射定律合成设备陀螺仪倾角与卡片当前 3D 水平旋转角 [cardRotationYDeg] 的等效入射光偏移：
     * - 当 [enableDynamicLight] 为 `false` 时，直接返回预计算 [STATIC_GALLERY_LIGHT]（经典 `35°` 顶偏左静谧展厅主光），零多余三角函数计算；
     * - 当 [enableDynamicLight] 为 `true` 时，根据反射定律，平面绕 Y 轴旋转 `θ` 时反射光线偏转 `2θ`，
     *   因此耦合项按 `sin(2θ) * CARD_ROTATION_REFLECTION_GAIN` 与陀螺仪倾角线性叠加，并严格钳位至 `[-1f, 1f]`；
     * - 任意 `NaN` / `Infinity` 输入均安全归零防御，绝不污染着色器 uniform。
     */
    fun computeCoupledLightVector(
        gyroTiltX: Float,
        gyroTiltY: Float,
        cardRotationYDeg: Float,
        enableDynamicLight: Boolean = true,
    ): MuseumLightVector {
        if (!enableDynamicLight) {
            return STATIC_GALLERY_LIGHT
        }

        val safeGyroX = sanitizeUnitInput(gyroTiltX)
        val safeGyroY = sanitizeUnitInput(gyroTiltY)
        val safeRotYDeg = if (cardRotationYDeg.isFinite()) {
            cardRotationYDeg.coerceIn(-MAX_CARD_ROTATION_Y_DEG, MAX_CARD_ROTATION_Y_DEG)
        } else {
            0f
        }

        val doubleAngleRad = (safeRotYDeg * 2.0) * (PI / 180.0)
        val reflectionShiftX = (sin(doubleAngleRad) * CARD_ROTATION_REFLECTION_GAIN).toFloat()

        val coupledX = (STATIC_GALLERY_LIGHT_X + safeGyroX * GYRO_TILT_X_GAIN + reflectionShiftX)
            .coerceIn(-1f, 1f)
        val coupledY = (STATIC_GALLERY_LIGHT_Y + safeGyroY * GYRO_TILT_Y_GAIN)
            .coerceIn(-1f, 1f)

        return MuseumLightVector(
            lightX = coupledX,
            lightY = coupledY,
            isDynamic = true,
        )
    }

    /**
     * 计算防眩光博物馆光学玻璃（Tru Vue Optium 标杆）表面极克制斜向微光带参数：
     * - 依据等效入射光 [lightVector] 与画幅宽高比 [aspectRatio] 计算微光带中心 [GlassGlintSpec.sweepFraction]、
     *   微倾斜角 [GlassGlintSpec.slantAngleDeg] 及基于 Schlick Fresnel 的极克制透明度；
     * - 严格守卫 `primaryAlpha <= 0.085f` 与 `secondaryAlpha <= 0.085f`，保证照片暗部通透绝不发灰。
     */
    fun computeGlassGlintSpec(
        lightVector: MuseumLightVector,
        aspectRatio: Float = DEFAULT_ASPECT_RATIO,
    ): GlassGlintSpec {
        val lx = sanitizeUnitInput(lightVector.lightX)
        val ly = sanitizeUnitInput(lightVector.lightY)
        val safeAspect = if (aspectRatio.isFinite() && aspectRatio > 0f) {
            aspectRatio.coerceIn(0.50f, 2.00f)
        } else {
            DEFAULT_ASPECT_RATIO
        }

        val viewCos = (1.0f - (abs(lx) * 0.36f + abs(ly) * 0.24f)).coerceIn(0.32f, 1.0f)
        val oneMinusCos = 1.0f - viewCos
        val pow5 = oneMinusCos * oneMinusCos * oneMinusCos * oneMinusCos * oneMinusCos
        val schlickFresnel = GLASS_FRESNEL_F0 + (1.0f - GLASS_FRESNEL_F0) * pow5

        val primaryAlpha = (MIN_GLASS_GLINT_ALPHA + schlickFresnel * 0.26f)
            .coerceIn(MIN_GLASS_GLINT_ALPHA, MAX_GLASS_GLINT_ALPHA)
        val secondaryAlpha = (primaryAlpha * 0.58f)
            .coerceIn(0.012f, MAX_GLASS_GLINT_ALPHA)
        val edgeSheenAlpha = (0.062f + schlickFresnel * 0.34f)
            .coerceIn(0.055f, 0.165f)

        val sweepFraction = (0.38f + lx * 0.26f + ly * 0.06f).coerceIn(0.08f, 0.92f)
        val slantAngleDeg = (30.0f + (safeAspect - DEFAULT_ASPECT_RATIO) * 7.5f + lx * 4.5f)
            .coerceIn(22.0f, 42.0f)

        return GlassGlintSpec(
            sweepFraction = sweepFraction,
            slantAngleDeg = slantAngleDeg,
            primaryAlpha = primaryAlpha,
            secondaryAlpha = secondaryAlpha,
            edgeSheenAlpha = edgeSheenAlpha,
        )
    }

    /**
     * 计算 `1.25.dp` 45° 斜切无酸博物馆卡纸芯层四边受光/背光透明度权重：
     * - 当主光来自左上方（`lightX < 0, lightY < 0`）时，上/左受光暖象牙芯线亮度权重提高，同时下/右背光微嵌阴影同步加深；
     * - 当主光方向反转至右下方（`lightX > 0, lightY > 0`）时，上/左暖象牙芯线与下/右背光阴影按同一物理法向单调平滑反转，
     *   所有透明度权重严格钳位在合法区间，营造真实博物馆级无酸纸芯立体厚重感。
     */
    fun computeMatBevelLighting(
        lightVector: MuseumLightVector,
    ): MatBevelLighting {
        val lx = sanitizeUnitInput(lightVector.lightX)
        val ly = sanitizeUnitInput(lightVector.lightY)

        // 顶偏左光方向投影：光在上方时 topBias > 0，光在左侧时 leftBias > 0
        val topBias = (-ly).coerceIn(-1f, 1f)
        val leftBias = (-lx).coerceIn(-1f, 1f)

        val topHighlightAlpha = (0.58f + topBias * 0.24f).coerceIn(0.24f, 0.88f)
        val leftHighlightAlpha = (0.54f + leftBias * 0.24f).coerceIn(0.22f, 0.86f)
        val bottomShadowAlpha = (0.28f + topBias * 0.14f).coerceIn(0.10f, 0.46f)
        val rightShadowAlpha = (0.25f + leftBias * 0.14f).coerceIn(0.08f, 0.44f)

        return MatBevelLighting(
            topHighlightAlpha = topHighlightAlpha,
            leftHighlightAlpha = leftHighlightAlpha,
            bottomShadowAlpha = bottomShadowAlpha,
            rightShadowAlpha = rightShadowAlpha,
            bevelCoreWidthDp = MAT_BEVEL_CORE_DP,
        )
    }

    private fun sanitizeUnitInput(value: Float): Float =
        if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f
}
