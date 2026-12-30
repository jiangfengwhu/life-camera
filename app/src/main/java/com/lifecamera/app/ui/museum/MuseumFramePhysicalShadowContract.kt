package com.lifecamera.app.ui.museum

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 3D 照片画框 × 顶部 3600K 轨道射灯三级真实物理墙面投影规格（纯 Kotlin 不可变值模型）：
 *
 * 1. **第一级 · 接触闭塞影（Tight Contact AO）**：
 *    紧贴画框底缘与背缘 `2..6dp` 的极深紧凑闭塞影，底边与底角最实、顶边极薄，彻底杜绝画框“悬空感”：
 *    - [contactAoOffsetXDp]：水平微偏移（dp），镜像对称；
 *    - [contactAoOffsetYDp]：垂直向下紧贴偏移（dp），严格落于 `[2.0f, 6.0f]`；
 *    - [contactAoSpreadDp]：紧致闭塞羽化半径（dp），严格落于 `[2.0f, 6.0f]`；
 *    - [contactAoAlpha]：底缘主闭塞强度，钳位在 `[0.30f, 0.88f]`；
 *    - [contactTopEdgeRatio]：顶边闭塞相对底边的极薄比例（`< 0.35f`，确保顶边薄、底边实）；
 *
 * 2. **第二级 · 定向本影（Directional Umbra Core）**：
 *    沿顶部 3600K 射灯向下投射的干净深沉本影，近框缘清晰锐利，并带有真实顶光的轻微梯形扩张透视：
 *    - [umbraOffsetXDp]：水平定向偏移（dp），严格镜像对称；
 *    - [umbraOffsetYDp]：垂直向下本影偏移（dp），严格落于 `[10.0f, 18.0f]`；
 *    - [umbraBlurDp]：近框缘清晰本影羽化半径（dp）；
 *    - [umbraAlpha]：定向本影核不透明度；
 *    - [trapezoidPerspectiveSpread]：顶光投射导致的向下轻微梯形扩张透视系数（`> 0f`）；
 *
 * 3. **第三级 · 柔和半影（Roughness-Modulated Penumbra Wash）**：
 *    随画框离墙距离自然向下扩散衰减的宽广半影，外缘带微水泥墙面细微粗糙度调制与冷暖色温反差
 *    （3600K 暖光对应偏冷深炭影，绝非脏灰或塑料黑晕）：
 *    - [penumbraOffsetXDp]：半影水平偏移（dp），严格镜像对称；
 *    - [penumbraOffsetYDp]：半影垂直向下偏移（dp），严格落于 `[22.0f, 38.0f]`；
 *    - [penumbraBlurDp]：宽广自然羽化扩散半径（dp）；
 *    - [penumbraAlpha]：柔和半影主不透明度；
 *    - [wallRoughnessModulation]：半影外缘微水泥粗糙度调制强度（`[0f, 1f]`，热降级时归零）；
 *
 * 4. **通用渲染控制与冷暖色温反差**：
 *    - [canvasPadHorizontalDp] / [canvasPadTopDp] / [canvasPadBottomDp]：墙面阴影画布外扩留白（dp），杜绝裁切硬边；
 *    - [coolShadowRed] / [coolShadowGreen] / [coolShadowBlue]：3600K 暖光对应的偏冷深炭影基底色（`blue > red`）；
 *    - [sideCardDepthFactor]：侧卡退远深度因子（焦点卡恒为 `1.0f`，侧卡退远平滑衰减）；
 *    - [isThermalGuard]：`true` 表示处于 `THERMAL_GUARD` 零每帧分配静态物理阴影路径；
 *    - [isDynamic]：`true` 表示实时联动陀螺仪与 3D 卡组旋转，`false` 表示静态投影。
 */
data class FramePhysicalShadowSpec(
    val contactAoOffsetXDp: Float,
    val contactAoOffsetYDp: Float,
    val contactAoSpreadDp: Float,
    val contactAoAlpha: Float,
    val contactTopEdgeRatio: Float,
    val umbraOffsetXDp: Float,
    val umbraOffsetYDp: Float,
    val umbraBlurDp: Float,
    val umbraAlpha: Float,
    val trapezoidPerspectiveSpread: Float,
    val penumbraOffsetXDp: Float,
    val penumbraOffsetYDp: Float,
    val penumbraBlurDp: Float,
    val penumbraAlpha: Float,
    val wallRoughnessModulation: Float,
    val canvasPadHorizontalDp: Float,
    val canvasPadTopDp: Float,
    val canvasPadBottomDp: Float,
    val coolShadowRed: Float,
    val coolShadowGreen: Float,
    val coolShadowBlue: Float,
    val sideCardDepthFactor: Float,
    val isThermalGuard: Boolean,
    val isDynamic: Boolean,
)

/**
 * 卡纸 45° 斜切口与画框内槽投射到照片表面边缘的立体压合阴影规格（纯 Kotlin 不可变值模型）：
 * - 顶部 45° 卡纸斜切口向照片上边缘投射清晰、自上而下自然衰减的 `2.5..5.5dp` 压合内阴影；
 * - 左右两侧按顶光水平方向形成不对称微压影；
 * - 底边压合内阴影极浅（严格小于顶边），避免四周均匀“脏黑框”；
 * - 底部卡纸 45° 斜切口朝上的斜面捕获顶部 3600K 暖白掠射高光（露出无酸棉纸切芯微亮边），
 *   顶部斜面处于背光微暗面，形成一眼可辨的真实立体凹槽深度。
 */
data class MatRabbetShadowSpec(
    val topShadowDepthDp: Float,
    val topShadowAlpha: Float,
    val leftShadowDepthDp: Float,
    val leftShadowAlpha: Float,
    val rightShadowDepthDp: Float,
    val rightShadowAlpha: Float,
    val bottomShadowDepthDp: Float,
    val bottomShadowAlpha: Float,
    val bottomBevelHighlightAlpha: Float,
    val topBevelShadeAlpha: Float,
    val leftBevelLightAlpha: Float,
    val rightBevelLightAlpha: Float,
    val isThermalGuard: Boolean,
)

/**
 * 第 76 轮 3D 照片画框多级物理墙面投影与卡纸 45° 内槽压合阴影契约：
 * - 纯 Kotlin 零 Android / Compose 运行时依赖，100% 支持 JVM 独立单元测试；
 * - 严格按顶部 3600K 轨道射灯的真实 3D 光源几何联动陀螺仪倾角 `gyroTiltX/Y` 与 3D 卡组倾角 `deckTiltDegrees`；
 * - 退远侧卡（`|deckSlotOffset| > 0`）自动平滑衰减投影深度与锐度；
 * - `THERMAL_GUARD`（`enableDynamicLight == false`）下零每帧分配直出预计算静态物理阴影规格；
 * - 全面防御 `NaN` / `Infinity` 与极端越界输入。
 */
object MuseumFramePhysicalShadowContract {

    /** 顶部 3600K 轨道射灯默认纵向俯射角（度）。 */
    const val DEFAULT_SPOTLIGHT_ANGLE_DEG: Float = 28f
    const val MIN_SPOTLIGHT_ANGLE_DEG: Float = 12f
    const val MAX_SPOTLIGHT_ANGLE_DEG: Float = 50f

    /** 3D 卡组旋转倾角安全钳位上限（度）。 */
    const val MAX_DECK_TILT_DEGREES: Float = 45f

    /** 第一级：紧贴接触闭塞影（Tight Contact AO）物理边界（2..6dp，顶边仅保留 1..2.5dp 极细贴墙暗缝）。 */
    const val MAX_CONTACT_AO_OFFSET_X_DP: Float = 2.4f
    const val MIN_CONTACT_AO_OFFSET_Y_DP: Float = 2.0f
    const val MAX_CONTACT_AO_OFFSET_Y_DP: Float = 6.0f
    const val MIN_CONTACT_AO_SPREAD_DP: Float = 2.0f
    const val MAX_CONTACT_AO_SPREAD_DP: Float = 6.0f
    const val MIN_CONTACT_AO_ALPHA: Float = 0.28f
    const val MAX_CONTACT_AO_ALPHA: Float = 0.88f
    const val CONTACT_TOP_EDGE_RATIO: Float = 0.10f

    /** 第二级：定向本影（Directional Umbra Core）物理边界（10..18dp 垂直下移）。 */
    const val MAX_UMBRA_OFFSET_X_DP: Float = 9.5f
    const val MIN_UMBRA_OFFSET_Y_DP: Float = 10.0f
    const val MAX_UMBRA_OFFSET_Y_DP: Float = 18.0f
    const val MIN_UMBRA_BLUR_DP: Float = 6.5f
    const val MAX_UMBRA_BLUR_DP: Float = 15.0f
    const val MIN_UMBRA_ALPHA: Float = 0.16f
    const val MAX_UMBRA_ALPHA: Float = 0.52f
    const val MIN_TRAPEZOID_SPREAD: Float = 0.022f
    const val MAX_TRAPEZOID_SPREAD: Float = 0.072f

    /** 第三级：微水泥粗糙度调制半影（Roughness-Modulated Penumbra Wash）物理边界（22..38dp 垂直下移）。 */
    const val MAX_PENUMBRA_OFFSET_X_DP: Float = 16.0f
    const val MIN_PENUMBRA_OFFSET_Y_DP: Float = 22.0f
    const val MAX_PENUMBRA_OFFSET_Y_DP: Float = 38.0f
    const val MIN_PENUMBRA_BLUR_DP: Float = 20.0f
    const val MAX_PENUMBRA_BLUR_DP: Float = 40.0f
    const val MIN_PENUMBRA_ALPHA: Float = 0.08f
    const val MAX_PENUMBRA_ALPHA: Float = 0.30f
    const val DEFAULT_WALL_ROUGHNESS_MODULATION: Float = 0.62f

    /** 与深炭灰微水泥展墙自然融合的纯中性微暖炭黑阴影基色（R >= G >= B，彻底消除冷蓝/青灰偏色）。 */
    const val NEUTRAL_WARM_CHARCOAL_RED: Float = 0.0090f
    const val NEUTRAL_WARM_CHARCOAL_GREEN: Float = 0.0085f
    const val NEUTRAL_WARM_CHARCOAL_BLUE: Float = 0.0080f

    /** 向后兼容常量别名，指向纯中性微暖炭黑阴影基色。 */
    const val COOL_SHADOW_RED: Float = NEUTRAL_WARM_CHARCOAL_RED
    const val COOL_SHADOW_GREEN: Float = NEUTRAL_WARM_CHARCOAL_GREEN
    const val COOL_SHADOW_BLUE: Float = NEUTRAL_WARM_CHARCOAL_BLUE

    /** 侧卡退远最大有效槽位距离与最小深度衰减系数。 */
    const val MAX_SIDE_CARD_SLOT_DISTANCE: Float = 2.0f
    const val MIN_SIDE_CARD_DEPTH_FACTOR: Float = 0.38f

    /** 卡纸 45° 斜切口向照片表面投射的顶部压合内阴影范围（2.5..5.5dp）。 */
    const val MIN_MAT_TOP_SHADOW_DP: Float = 2.5f
    const val MAX_MAT_TOP_SHADOW_DP: Float = 5.5f
    const val MIN_MAT_SIDE_SHADOW_DP: Float = 1.2f
    const val MAX_MAT_SIDE_SHADOW_DP: Float = 3.8f
    const val MIN_MAT_BOTTOM_SHADOW_DP: Float = 0.6f
    const val MAX_MAT_BOTTOM_SHADOW_DP: Float = 1.6f

    /** 阴影画布充足安全外扩留白（确保最大半影与梯形扩张在触达绘制区边缘前严格平滑衰减至 0.0，绝无矩形暗框断层）。 */
    const val DEFAULT_CANVAS_PAD_HORIZONTAL_DP: Float = 88f
    const val DEFAULT_CANVAS_PAD_TOP_DP: Float = 28f
    const val DEFAULT_CANVAS_PAD_BOTTOM_DP: Float = 116f

    /** 预计算 `THERMAL_GUARD` 零每帧分配静态物理墙面阴影规格（焦点卡）。 */
    val STATIC_PHYSICAL_SHADOW_SPEC: FramePhysicalShadowSpec = buildStaticShadowSpec(
        spotlightAngleDeg = DEFAULT_SPOTLIGHT_ANGLE_DEG,
        sideCardDepthFactor = 1f,
    )

    /** 预计算 `THERMAL_GUARD` 零每帧分配静态卡纸 45° 内槽压合阴影规格。 */
    val STATIC_MAT_RABBET_SHADOW_SPEC: MatRabbetShadowSpec = MatRabbetShadowSpec(
        topShadowDepthDp = 4.0f,
        topShadowAlpha = 0.42f,
        leftShadowDepthDp = 2.3f,
        leftShadowAlpha = 0.22f,
        rightShadowDepthDp = 1.8f,
        rightShadowAlpha = 0.16f,
        bottomShadowDepthDp = 1.0f,
        bottomShadowAlpha = 0.08f,
        bottomBevelHighlightAlpha = 0.92f,
        topBevelShadeAlpha = 0.34f,
        leftBevelLightAlpha = 0.48f,
        rightBevelLightAlpha = 0.56f,
        isThermalGuard = true,
    )

    /**
     * 按顶部 3600K 轨道射灯的真实 3D 光源几何计算三级真实物理墙面投影参数：
     * - [gyroTiltX] / [gyroTiltY]：设备陀螺仪倾角（`[-1f, 1f]`）；
     * - [deckTiltDegrees]：3D 卡组水平旋转倾角（度，`[-45f, 45f]`）；
     * - [deckSlotOffset]：当前卡片距离中央焦点的槽位距离（`0f` 为焦点卡，`|offset| > 0` 为退远侧卡）；
     * - [spotlightAngleDeg]：顶部 3600K 轨道射灯俯射倾角（度）；
     * - [enableDynamicLight]：`false` 时进入 `THERMAL_GUARD` 零每帧分配静态物理阴影路径。
     */
    fun computePhysicalWallShadowSpec(
        gyroTiltX: Float,
        gyroTiltY: Float,
        deckTiltDegrees: Float = 0f,
        deckSlotOffset: Float = 0f,
        spotlightAngleDeg: Float = DEFAULT_SPOTLIGHT_ANGLE_DEG,
        enableDynamicLight: Boolean = true,
    ): FramePhysicalShadowSpec {
        val safeAngle = sanitizeRange(
            value = spotlightAngleDeg,
            min = MIN_SPOTLIGHT_ANGLE_DEG,
            max = MAX_SPOTLIGHT_ANGLE_DEG,
            fallback = DEFAULT_SPOTLIGHT_ANGLE_DEG,
        )
        val depthFactor = computeSideCardDepthFactor(deckSlotOffset)

        if (!enableDynamicLight) {
            return if (safeAngle == DEFAULT_SPOTLIGHT_ANGLE_DEG && depthFactor >= 0.9999f) {
                STATIC_PHYSICAL_SHADOW_SPEC
            } else {
                buildStaticShadowSpec(
                    spotlightAngleDeg = safeAngle,
                    sideCardDepthFactor = depthFactor,
                )
            }
        }

        val safeTiltX = sanitizeUnit(gyroTiltX)
        val safeTiltY = sanitizeUnit(gyroTiltY)
        val safeDeckDeg = sanitizeRange(
            value = deckTiltDegrees,
            min = -MAX_DECK_TILT_DEGREES,
            max = MAX_DECK_TILT_DEGREES,
            fallback = 0f,
        )

        val angleRad = safeAngle * (PI / 180.0)
        val sinAngle = sin(angleRad).toFloat()
        val cosAngle = cos(angleRad).toFloat()
        val deckSin = sin(safeDeckDeg * (PI / 180.0)).toFloat()
        val deckAbs = abs(deckSin)

        // 水平方向严格镜像对称：陀螺仪右倾或卡片右转时，顶光相对偏左，三级投影一致向反方向偏移
        val horizontalDriver = -safeTiltX * 0.62f - deckSin * 0.52f
        val sideCardBlurBoost = 1f + (1f - depthFactor) * 0.42f

        // 第一级：紧贴画框底缘与背缘 2..6dp 的极深紧凑接触闭塞影（Tight Contact AO）
        val contactAoOffsetXDp = (horizontalDriver * 2.1f)
            .coerceIn(-MAX_CONTACT_AO_OFFSET_X_DP, MAX_CONTACT_AO_OFFSET_X_DP)
        val contactAoOffsetYDp = (3.2f + sinAngle * 1.6f + safeTiltY * 0.95f)
            .coerceIn(MIN_CONTACT_AO_OFFSET_Y_DP, MAX_CONTACT_AO_OFFSET_Y_DP)
        val contactAoSpreadDp = ((3.1f + deckAbs * 0.85f) * (1f + (1f - depthFactor) * 0.28f))
            .coerceIn(MIN_CONTACT_AO_SPREAD_DP, MAX_CONTACT_AO_SPREAD_DP)
        val contactAoAlpha = ((0.80f - deckAbs * 0.08f) * depthFactor)
            .coerceIn(MIN_CONTACT_AO_ALPHA, MAX_CONTACT_AO_ALPHA)

        // 第二级：沿顶部 3600K 射灯向下投射的定向本影（Directional Umbra Core，10..18dp，带梯形扩张透视）
        val umbraOffsetXDp = (horizontalDriver * 8.4f)
            .coerceIn(-MAX_UMBRA_OFFSET_X_DP, MAX_UMBRA_OFFSET_X_DP)
        val umbraOffsetYDp = (10.6f + sinAngle * 6.2f + safeTiltY * 2.6f + deckAbs * 1.1f)
            .coerceIn(MIN_UMBRA_OFFSET_Y_DP, MAX_UMBRA_OFFSET_Y_DP)
        val umbraBlurDp = ((7.4f + (1f - cosAngle) * 3.8f + deckAbs * 2.2f) * sideCardBlurBoost)
            .coerceIn(MIN_UMBRA_BLUR_DP, MAX_UMBRA_BLUR_DP)
        val umbraAlpha = ((0.48f - deckAbs * 0.06f) * depthFactor)
            .coerceIn(MIN_UMBRA_ALPHA, MAX_UMBRA_ALPHA)
        val trapezoidSpread = (0.036f + sinAngle * 0.028f + deckAbs * 0.012f)
            .coerceIn(MIN_TRAPEZOID_SPREAD, MAX_TRAPEZOID_SPREAD)

        // 第三级：随离墙距离自然向下扩散的微水泥粗糙度调制半影（Roughness-Modulated Penumbra Wash，22..38dp）
        val penumbraOffsetXDp = (horizontalDriver * 13.8f)
            .coerceIn(-MAX_PENUMBRA_OFFSET_X_DP, MAX_PENUMBRA_OFFSET_X_DP)
        val penumbraOffsetYDp = (23.0f + sinAngle * 12.0f + safeTiltY * 4.4f + deckAbs * 2.2f)
            .coerceIn(MIN_PENUMBRA_OFFSET_Y_DP, MAX_PENUMBRA_OFFSET_Y_DP)
        val penumbraBlurDp = ((22.5f + (1f - cosAngle) * 7.5f + deckAbs * 4.0f) * sideCardBlurBoost)
            .coerceIn(MIN_PENUMBRA_BLUR_DP, MAX_PENUMBRA_BLUR_DP)
        val penumbraAlpha = ((0.28f - deckAbs * 0.04f) * depthFactor)
            .coerceIn(MIN_PENUMBRA_ALPHA, MAX_PENUMBRA_ALPHA)
        val wallRoughnessMod = (DEFAULT_WALL_ROUGHNESS_MODULATION * (0.65f + 0.35f * depthFactor))
            .coerceIn(0f, 1f)

        return FramePhysicalShadowSpec(
            contactAoOffsetXDp = contactAoOffsetXDp,
            contactAoOffsetYDp = contactAoOffsetYDp,
            contactAoSpreadDp = contactAoSpreadDp,
            contactAoAlpha = contactAoAlpha,
            contactTopEdgeRatio = CONTACT_TOP_EDGE_RATIO,
            umbraOffsetXDp = umbraOffsetXDp,
            umbraOffsetYDp = umbraOffsetYDp,
            umbraBlurDp = umbraBlurDp,
            umbraAlpha = umbraAlpha,
            trapezoidPerspectiveSpread = trapezoidSpread,
            penumbraOffsetXDp = penumbraOffsetXDp,
            penumbraOffsetYDp = penumbraOffsetYDp,
            penumbraBlurDp = penumbraBlurDp,
            penumbraAlpha = penumbraAlpha,
            wallRoughnessModulation = wallRoughnessMod,
            canvasPadHorizontalDp = DEFAULT_CANVAS_PAD_HORIZONTAL_DP,
            canvasPadTopDp = DEFAULT_CANVAS_PAD_TOP_DP,
            canvasPadBottomDp = DEFAULT_CANVAS_PAD_BOTTOM_DP,
            coolShadowRed = COOL_SHADOW_RED,
            coolShadowGreen = COOL_SHADOW_GREEN,
            coolShadowBlue = COOL_SHADOW_BLUE,
            sideCardDepthFactor = depthFactor,
            isThermalGuard = false,
            isDynamic = true,
        )
    }

    /**
     * 计算卡纸 45° 斜切口与画框内槽投射到照片表面边缘的立体压合阴影参数：
     * - 顶部 45° 斜切口向照片上边缘投射清晰、自上而下自然衰减的 `2.5..5.5dp` 压合内阴影；
     * - 左右两侧按顶光水平分量 [lightX] 形成不对称微压影（主光偏左时左影略深、偏右时右影略深）；
     * - 底边压合内阴影始终极浅且严格小于顶边；
     * - 底部 45° 斜切面朝上捕获 3600K 暖白掠射高光，顶部斜切面处于背光微暗面。
     */
    fun computeMatRabbetShadowSpec(
        lightX: Float,
        lightY: Float,
        enableDynamicLight: Boolean = true,
    ): MatRabbetShadowSpec {
        if (!enableDynamicLight) {
            return STATIC_MAT_RABBET_SHADOW_SPEC
        }

        val safeLx = sanitizeUnit(lightX)
        val safeLy = sanitizeUnit(lightY)

        // 顶部 3600K 轨道射灯主导垂直光向（lightY < 0 表示光在上方，顶部压合阴影更深邃清晰）
        val topLightStrength = (0.55f - safeLy * 0.45f).coerceIn(0.15f, 1.0f)
        val topShadowDepthDp = (3.1f + topLightStrength * 1.9f)
            .coerceIn(MIN_MAT_TOP_SHADOW_DP, MAX_MAT_TOP_SHADOW_DP)
        val topShadowAlpha = (0.34f + topLightStrength * 0.16f)
            .coerceIn(0.28f, 0.52f)

        // 左右不对称微压影：主光来自左侧（safeLx < 0）时，左卡纸内沿向照片左侧投下更清晰压影
        val leftBias = (-safeLx).coerceIn(-1f, 1f)
        val leftShadowDepthDp = (2.2f + leftBias * 0.95f)
            .coerceIn(MIN_MAT_SIDE_SHADOW_DP, MAX_MAT_SIDE_SHADOW_DP)
        val rightShadowDepthDp = (2.2f - leftBias * 0.95f)
            .coerceIn(MIN_MAT_SIDE_SHADOW_DP, MAX_MAT_SIDE_SHADOW_DP)
        val leftShadowAlpha = (0.20f + leftBias * 0.08f).coerceIn(0.10f, 0.30f)
        val rightShadowAlpha = (0.20f - leftBias * 0.08f).coerceIn(0.10f, 0.30f)

        // 底边压合阴影极浅（仅作细微纸边贴合接触线，严格远小于顶边）
        val bottomShadowDepthDp = (1.15f - topLightStrength * 0.35f)
            .coerceIn(MIN_MAT_BOTTOM_SHADOW_DP, MAX_MAT_BOTTOM_SHADOW_DP)
        val bottomShadowAlpha = (0.10f - topLightStrength * 0.03f).coerceIn(0.05f, 0.12f)

        // 45° 卡纸切面受光反差：底边朝上直迎 3600K 顶灯（高光最亮），顶边朝下背光（微暗）
        val bottomBevelHighlightAlpha = (0.80f + topLightStrength * 0.18f).coerceIn(0.72f, 0.98f)
        val topBevelShadeAlpha = (0.26f + topLightStrength * 0.16f).coerceIn(0.20f, 0.44f)
        val leftBevelLightAlpha = (0.50f - leftBias * 0.16f).coerceIn(0.30f, 0.72f)
        val rightBevelLightAlpha = (0.50f + leftBias * 0.16f).coerceIn(0.30f, 0.72f)

        return MatRabbetShadowSpec(
            topShadowDepthDp = topShadowDepthDp,
            topShadowAlpha = topShadowAlpha,
            leftShadowDepthDp = leftShadowDepthDp,
            leftShadowAlpha = leftShadowAlpha,
            rightShadowDepthDp = rightShadowDepthDp,
            rightShadowAlpha = rightShadowAlpha,
            bottomShadowDepthDp = bottomShadowDepthDp,
            bottomShadowAlpha = bottomShadowAlpha,
            bottomBevelHighlightAlpha = bottomBevelHighlightAlpha,
            topBevelShadeAlpha = topBevelShadeAlpha,
            leftBevelLightAlpha = leftBevelLightAlpha,
            rightBevelLightAlpha = rightBevelLightAlpha,
            isThermalGuard = false,
        )
    }

    /** 计算 3D 卡组退远侧卡的平滑深度衰减系数（焦点卡恒为 `1.0f`，侧卡单调平滑衰减至 `>= 0.38f`）。 */
    fun computeSideCardDepthFactor(deckSlotOffset: Float): Float {
        if (!deckSlotOffset.isFinite()) return 1f
        val dist = abs(deckSlotOffset).coerceIn(0f, MAX_SIDE_CARD_SLOT_DISTANCE)
        val normalized = (dist / MAX_SIDE_CARD_SLOT_DISTANCE).coerceIn(0f, 1f)
        val eased = normalized * (1.32f - 0.32f * normalized)
        return (1f - eased * (1f - MIN_SIDE_CARD_DEPTH_FACTOR))
            .coerceIn(MIN_SIDE_CARD_DEPTH_FACTOR, 1f)
    }

    private fun buildStaticShadowSpec(
        spotlightAngleDeg: Float,
        sideCardDepthFactor: Float,
    ): FramePhysicalShadowSpec {
        val angleRad = spotlightAngleDeg * (PI / 180.0)
        val sinAngle = sin(angleRad).toFloat()
        val cosAngle = cos(angleRad).toFloat()
        val blurBoost = 1f + (1f - sideCardDepthFactor) * 0.42f

        return FramePhysicalShadowSpec(
            contactAoOffsetXDp = 0f,
            contactAoOffsetYDp = (3.2f + sinAngle * 1.6f)
                .coerceIn(MIN_CONTACT_AO_OFFSET_Y_DP, MAX_CONTACT_AO_OFFSET_Y_DP),
            contactAoSpreadDp = (3.1f * (1f + (1f - sideCardDepthFactor) * 0.28f))
                .coerceIn(MIN_CONTACT_AO_SPREAD_DP, MAX_CONTACT_AO_SPREAD_DP),
            contactAoAlpha = (0.80f * sideCardDepthFactor)
                .coerceIn(MIN_CONTACT_AO_ALPHA, MAX_CONTACT_AO_ALPHA),
            contactTopEdgeRatio = CONTACT_TOP_EDGE_RATIO,
            umbraOffsetXDp = 0f,
            umbraOffsetYDp = (10.6f + sinAngle * 6.2f)
                .coerceIn(MIN_UMBRA_OFFSET_Y_DP, MAX_UMBRA_OFFSET_Y_DP),
            umbraBlurDp = ((7.4f + (1f - cosAngle) * 3.8f) * blurBoost)
                .coerceIn(MIN_UMBRA_BLUR_DP, MAX_UMBRA_BLUR_DP),
            umbraAlpha = (0.48f * sideCardDepthFactor)
                .coerceIn(MIN_UMBRA_ALPHA, MAX_UMBRA_ALPHA),
            trapezoidPerspectiveSpread = (0.036f + sinAngle * 0.028f)
                .coerceIn(MIN_TRAPEZOID_SPREAD, MAX_TRAPEZOID_SPREAD),
            penumbraOffsetXDp = 0f,
            penumbraOffsetYDp = (23.0f + sinAngle * 12.0f)
                .coerceIn(MIN_PENUMBRA_OFFSET_Y_DP, MAX_PENUMBRA_OFFSET_Y_DP),
            penumbraBlurDp = ((22.5f + (1f - cosAngle) * 7.5f) * blurBoost)
                .coerceIn(MIN_PENUMBRA_BLUR_DP, MAX_PENUMBRA_BLUR_DP),
            penumbraAlpha = (0.28f * sideCardDepthFactor)
                .coerceIn(MIN_PENUMBRA_ALPHA, MAX_PENUMBRA_ALPHA),
            wallRoughnessModulation = 0f,
            canvasPadHorizontalDp = DEFAULT_CANVAS_PAD_HORIZONTAL_DP,
            canvasPadTopDp = DEFAULT_CANVAS_PAD_TOP_DP,
            canvasPadBottomDp = DEFAULT_CANVAS_PAD_BOTTOM_DP,
            coolShadowRed = COOL_SHADOW_RED,
            coolShadowGreen = COOL_SHADOW_GREEN,
            coolShadowBlue = COOL_SHADOW_BLUE,
            sideCardDepthFactor = sideCardDepthFactor,
            isThermalGuard = true,
            isDynamic = false,
        )
    }

    private fun sanitizeUnit(value: Float): Float =
        if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f

    private fun sanitizeRange(value: Float, min: Float, max: Float, fallback: Float): Float =
        if (value.isFinite()) value.coerceIn(min, max) else fallback
}
