package com.lifecamera.app.ui.museum

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 3D 装裱画框 × 深炭灰微水泥展墙双层物理投影规格（纯 Kotlin 不可变值模型）：
 * - 第一层（贴墙 AO 接触影）：紧贴画框四边与底缘的深邃短距遮蔽影，消除任何“悬空感”；
 *   - [aoOffsetXDp]：贴墙 AO 水平微偏移（dp），严格对称钳位；
 *   - [aoOffsetYDp]：贴墙 AO 垂直向下微偏移（dp），紧贴画框底缘；
 *   - [aoSpreadDp]：贴墙 AO 紧致外扩（dp）；
 *   - [aoAlpha]：贴墙 AO 不透明度，严格钳位在 `[0.58f, 0.84f]`；
 *   - [aoCornerRadiusDp]：贴墙 AO 微圆角（dp）；
 * - 第二层（柔焦投射影）：随顶部轨道射灯角度、陀螺仪倾角与 3D 卡片旋转角偏移的向下柔焦墙面投影；
 *   - [castOffsetXDp]：投射影水平偏移（dp），满足水平镜像对称与严格范围钳位；
 *   - [castOffsetYDp]：投射影向下垂直偏移（dp），严格大于 `0f` 且落于安全范围；
 *   - [castSpreadXDp] / [castSpreadYDp]：投射影水平/垂直羽化扩散（dp）；
 *   - [castAlpha]：柔焦投射影主透明度；
 *   - [castCornerRadiusDp]：投射影柔焦圆角（dp）；
 *   - [castSoftLayers]：多层二次衰减柔焦投影层数；
 * - [isDynamic]：`true` 表示处于陀螺仪/3D 旋转角动态耦合态，`false` 表示 `THERMAL_GUARD` 静态展墙投影态。
 */
data class FrameWallShadowSpec(
    val aoOffsetXDp: Float,
    val aoOffsetYDp: Float,
    val aoSpreadDp: Float,
    val aoAlpha: Float,
    val aoCornerRadiusDp: Float,
    val castOffsetXDp: Float,
    val castOffsetYDp: Float,
    val castSpreadXDp: Float,
    val castSpreadYDp: Float,
    val castAlpha: Float,
    val castCornerRadiusDp: Float,
    val castSoftLayers: Int,
    val isDynamic: Boolean,
)

/**
 * 照片主色在深炭灰微水泥展墙上的自然漫反射色彩规格（纯 Kotlin 不可变值模型）：
 * - [tintArgb]：经 OKLab 低饱和度与低明度物理衰减后的 ARGB 漫反射色（绝不刺眼泛白或发脏）；
 * - [red] / [green] / [blue]：归一化 `[0f, 1f]` RGB 分量，可直接传入 AGSL `uPhotoTintColor`；
 * - [bounceRatio]：墙面次表面漫反射混合比例，严格钳位在 `[0f, 0.12f]`（`<= 12%`）；
 * - [attenuatedChroma]：衰减后的 OKLab 彩度模长（`sqrt(a^2 + b^2)`），用于契约审计与单测校验。
 */
data class WallPhotoBounceTint(
    val tintArgb: Int,
    val red: Float,
    val green: Float,
    val blue: Float,
    val bounceRatio: Float,
    val attenuatedChroma: Float,
)

/**
 * 深炭灰微水泥展墙真实物理 PBR 材质与 3600K 掠射光参数规格（纯 Kotlin 不可变值模型）：
 * - [surfaceRoughnessGain]：三频高度场法线凹凸与矿砂粗糙度增益，钳位在 `[0.55f, 1.45f]`；
 * - [trowelScale]：宏观手工批刀抹灰纹理空间尺度，钳位在 `[0.65f, 1.55f]`；
 * - [spotlightZOffset]：顶部 3600K 轨道射灯离墙垂直高度 `zLight`（越小掠射角越锐利、矿砂与批刀横纹立体感越强），钳位在 `[0.18f, 0.55f]`；
 * - [minRoughness] / [maxRoughness]：空间变化物理粗糙度区间，严格锁定在 `[0.76f, 0.95f]`；
 * - [isThermalGuard]：`true` 表示热降级简化采样路径（保持肉眼可见矿砂粗粝感，同时降低动态重绘与采样开销）。
 */
data class MicroCementWallMaterialSpec(
    val surfaceRoughnessGain: Float,
    val trowelScale: Float,
    val spotlightZOffset: Float,
    val minRoughness: Float,
    val maxRoughness: Float,
    val isThermalGuard: Boolean,
)

/**
 * 美术馆深炭灰微水泥展墙 × 顶部轨道射灯物理光影耦合契约（第 69 轮）：
 * - 纯 Kotlin 零 Android / Compose 运行时依赖，100% 支持 JVM 独立单元测试；
 * - 统一驱动：
 *   1. `computeFrameWallShadowSpec`：3D 画框贴墙 AO 接触影 + 顶部轨道射灯柔焦投射影；
 *   2. `computeWallPhotoBounceTint`：焦点照片主色经 OKLab 低饱和度物理衰减后的克制墙面漫反射（`<= 12%`）；
 * - 严格防御 `NaN` / `Infinity` 与极端越界输入；在 `THERMAL_GUARD`（`enableDynamicLight == false`）下
 *   自动冻结动态偏移，回落至静谧稳重的东京/首尔当代摄影美术馆静态投影参数。
 */
object MuseumWallLightingContract {

    /** 顶部轨道射灯默认纵向俯射倾角（度，从顶部中央斜向下洗墙，投出真实向下挂画影）。 */
    const val DEFAULT_TRACK_SPOTLIGHT_ANGLE_DEG: Float = 28f

    /** 顶部轨道射灯俯射角安全钳位范围（度）。 */
    const val MIN_SPOTLIGHT_ANGLE_DEG: Float = 10f
    const val MAX_SPOTLIGHT_ANGLE_DEG: Float = 52f

    /** 卡片 3D 水平旋转角钳位上限（度）。 */
    const val MAX_CARD_ROTATION_Y_DEG: Float = 45f

    /** 贴墙 AO 接触影物理钳位边界（dp / alpha）。 */
    const val MAX_AO_OFFSET_X_DP: Float = 2.6f
    const val MIN_AO_OFFSET_Y_DP: Float = 1.6f
    const val MAX_AO_OFFSET_Y_DP: Float = 4.4f
    const val MIN_AO_SPREAD_DP: Float = 2.2f
    const val MAX_AO_SPREAD_DP: Float = 5.2f
    const val MIN_AO_ALPHA: Float = 0.58f
    const val MAX_AO_ALPHA: Float = 0.84f
    const val AO_CORNER_RADIUS_DP: Float = 2.5f

    /** 柔焦投射影物理钳位边界（dp / alpha）。 */
    const val MAX_CAST_OFFSET_X_DP: Float = 10.5f
    const val MIN_CAST_OFFSET_Y_DP: Float = 9.0f
    const val MAX_CAST_OFFSET_Y_DP: Float = 22.0f
    const val MIN_CAST_SPREAD_X_DP: Float = 12.0f
    const val MAX_CAST_SPREAD_X_DP: Float = 24.0f
    const val MIN_CAST_SPREAD_Y_DP: Float = 14.0f
    const val MAX_CAST_SPREAD_Y_DP: Float = 28.0f
    const val MIN_CAST_ALPHA: Float = 0.24f
    const val MAX_CAST_ALPHA: Float = 0.44f
    const val CAST_CORNER_RADIUS_DP: Float = 8.0f
    const val DEFAULT_CAST_SOFT_LAYERS: Int = 6

    /** 照片主色在微水泥展墙上的最大次表面漫反射比例（严格 <= 12%）。 */
    const val MAX_WALL_BOUNCE_RATIO: Float = 0.12f

    /** 照片主色默认微水泥墙面漫反射比例（温和克制的 9.5%）。 */
    const val DEFAULT_WALL_BOUNCE_RATIO: Float = 0.095f

    /** OKLab 墙面漫反射彩度衰减倍率与硬上限（彻底杜绝高饱和霓虹感）。 */
    const val BOUNCE_OKLAB_CHROMA_SCALE: Float = 0.40f
    const val MAX_BOUNCE_OKLAB_CHROMA: Float = 0.068f

    /** OKLab 墙面漫反射明度安全区间（浅奶油展墙高明度透亮区间，绝不发灰脏污）。 */
    const val MIN_BOUNCE_OKLAB_LIGHTNESS: Float = 0.78f
    const val MAX_BOUNCE_OKLAB_LIGHTNESS: Float = 0.96f

    /** 无照片或中性画廊空墙默认暖奶油回退色（#FAF7F2）。 */
    const val NEUTRAL_WALL_BOUNCE_ARGB: Int = 0xFFFAF7F2.toInt()

    /** 微水泥展墙表面粗糙度增益安全范围与默认值（正常态 / THERMAL_GUARD 热降级态）。 */
    const val MIN_SURFACE_ROUGHNESS_GAIN: Float = 0.55f
    const val MAX_SURFACE_ROUGHNESS_GAIN: Float = 1.45f
    const val DEFAULT_SURFACE_ROUGHNESS_GAIN: Float = 1.08f
    const val THERMAL_GUARD_SURFACE_ROUGHNESS_GAIN: Float = 0.92f

    /** 宏观批刀抹灰起伏尺度安全范围与默认值。 */
    const val MIN_TROWEL_SCALE: Float = 0.65f
    const val MAX_TROWEL_SCALE: Float = 1.55f
    const val DEFAULT_TROWEL_SCALE: Float = 1.00f

    /** 顶部 3600K 轨道射灯离墙垂直距离 zLight 安全范围与默认值（大角度掠射光）。 */
    const val MIN_SPOTLIGHT_Z_OFFSET: Float = 0.18f
    const val MAX_SPOTLIGHT_Z_OFFSET: Float = 0.55f
    const val DEFAULT_SPOTLIGHT_Z_OFFSET: Float = 0.30f
    const val THERMAL_GUARD_SPOTLIGHT_Z_OFFSET: Float = 0.34f

    /** 空间变化物理粗糙度硬区间（批刀高点 0.76 极克制干性矿石微光，凹腔与砂槽 0.95 强吸光）。 */
    const val MIN_WALL_ROUGHNESS: Float = 0.76f
    const val MAX_WALL_ROUGHNESS: Float = 0.95f

    /** 预计算正常渲染态微水泥 PBR 材质默认规格（零分配复用）。 */
    val DEFAULT_WALL_MATERIAL_SPEC: MicroCementWallMaterialSpec = MicroCementWallMaterialSpec(
        surfaceRoughnessGain = DEFAULT_SURFACE_ROUGHNESS_GAIN,
        trowelScale = DEFAULT_TROWEL_SCALE,
        spotlightZOffset = DEFAULT_SPOTLIGHT_Z_OFFSET,
        minRoughness = MIN_WALL_ROUGHNESS,
        maxRoughness = MAX_WALL_ROUGHNESS,
        isThermalGuard = false,
    )

    /** 预计算 `THERMAL_GUARD` 热降级态微水泥 PBR 材质规格（保持可见粗粝砂感，降低动态重绘与采样开销）。 */
    val THERMAL_GUARD_WALL_MATERIAL_SPEC: MicroCementWallMaterialSpec = MicroCementWallMaterialSpec(
        surfaceRoughnessGain = THERMAL_GUARD_SURFACE_ROUGHNESS_GAIN,
        trowelScale = DEFAULT_TROWEL_SCALE,
        spotlightZOffset = THERMAL_GUARD_SPOTLIGHT_Z_OFFSET,
        minRoughness = MIN_WALL_ROUGHNESS,
        maxRoughness = MAX_WALL_ROUGHNESS,
        isThermalGuard = true,
    )

    /** 预计算无照片/零漫反射静谧回退实例（零分配复用）。 */
    val ZERO_PHOTO_BOUNCE_TINT: WallPhotoBounceTint = WallPhotoBounceTint(
        tintArgb = NEUTRAL_WALL_BOUNCE_ARGB,
        red = ((NEUTRAL_WALL_BOUNCE_ARGB ushr 16) and 0xFF) / 255f,
        green = ((NEUTRAL_WALL_BOUNCE_ARGB ushr 8) and 0xFF) / 255f,
        blue = (NEUTRAL_WALL_BOUNCE_ARGB and 0xFF) / 255f,
        bounceRatio = 0f,
        attenuatedChroma = 0f,
    )

    /** 预计算 `THERMAL_GUARD` 静态展墙投影实例（零多余三角函数计算）。 */
    val STATIC_WALL_SHADOW_SPEC: FrameWallShadowSpec = computeStaticShadowSpec(
        spotlightAngleDeg = DEFAULT_TRACK_SPOTLIGHT_ANGLE_DEG,
    )

    /**
     * 计算 3D 画框在深炭灰微水泥展墙上的双层物理投影参数（贴墙 AO 接触影 + 柔焦投射影）：
     * - 当 [enableDynamicLight] 为 `false`（如 `THERMAL_GUARD`）时，忽略陀螺仪与旋转角，
     *   回退至确定性静态轨道射灯挂画投影（无水平偏斜，垂直向下贴墙）；
     * - 当 [enableDynamicLight] 为 `true` 时，耦合设备陀螺仪倾角 `(gyroTiltX, gyroTiltY)`、
     *   3D 卡组旋转角 [cardRotationYDeg] 与顶部轨道射灯俯射角 [spotlightAngleDeg]；
     * - 严格保持水平偏移镜像对称：`(+gyroTiltX, +cardRotationYDeg)` 与 `(-gyroTiltX, -cardRotationYDeg)`
     *   产出的 `castOffsetXDp` 与 `aoOffsetXDp` 精确相反；
     * - 全面防御 `NaN` / `Infinity` 与超界角度。
     */
    fun computeFrameWallShadowSpec(
        gyroTiltX: Float,
        gyroTiltY: Float,
        cardRotationYDeg: Float = 0f,
        spotlightAngleDeg: Float = DEFAULT_TRACK_SPOTLIGHT_ANGLE_DEG,
        enableDynamicLight: Boolean = true,
    ): FrameWallShadowSpec {
        val safeAngle = sanitizeRange(
            value = spotlightAngleDeg,
            min = MIN_SPOTLIGHT_ANGLE_DEG,
            max = MAX_SPOTLIGHT_ANGLE_DEG,
            fallback = DEFAULT_TRACK_SPOTLIGHT_ANGLE_DEG,
        )
        if (!enableDynamicLight) {
            return if (safeAngle == DEFAULT_TRACK_SPOTLIGHT_ANGLE_DEG) {
                STATIC_WALL_SHADOW_SPEC
            } else {
                computeStaticShadowSpec(safeAngle)
            }
        }

        val safeTiltX = sanitizeUnit(gyroTiltX)
        val safeTiltY = sanitizeUnit(gyroTiltY)
        val safeRotY = sanitizeRange(
            value = cardRotationYDeg,
            min = -MAX_CARD_ROTATION_Y_DEG,
            max = MAX_CARD_ROTATION_Y_DEG,
            fallback = 0f,
        )

        val angleRad = safeAngle * (PI / 180.0)
        // 顶部射灯俯射越陡（angle 越小），向下投射影越紧凑；俯射越斜，投射影越修长
        val baseCastYDp = (10.5 + sin(angleRad) * 9.5).toFloat()
        val rotSin = sin(safeRotY * (PI / 180.0)).toFloat()
        val rotAbs = kotlin.math.abs(rotSin)

        // 水平偏移严格镜像对称：陀螺仪右倾或卡片右转时，顶部光锥相对偏左，阴影向反方向偏移
        val castOffsetXDp = (-safeTiltX * 6.8f - rotSin * 5.2f)
            .coerceIn(-MAX_CAST_OFFSET_X_DP, MAX_CAST_OFFSET_X_DP)
        val castOffsetYDp = (baseCastYDp + safeTiltY * 3.8f + rotAbs * 1.4f)
            .coerceIn(MIN_CAST_OFFSET_Y_DP, MAX_CAST_OFFSET_Y_DP)

        val castSpreadXDp = (15.5f + rotAbs * 5.0f + kotlin.math.abs(safeTiltX) * 2.2f)
            .coerceIn(MIN_CAST_SPREAD_X_DP, MAX_CAST_SPREAD_X_DP)
        val castSpreadYDp = (18.0f + (1f - cos(angleRad).toFloat()) * 6.5f + kotlin.math.abs(safeTiltY) * 2.4f)
            .coerceIn(MIN_CAST_SPREAD_Y_DP, MAX_CAST_SPREAD_Y_DP)
        val castAlpha = (0.34f - rotAbs * 0.05f + (1f - safeTiltY * 0.12f) * 0.03f)
            .coerceIn(MIN_CAST_ALPHA, MAX_CAST_ALPHA)

        // 第一层：紧贴画框四边与底缘的短距深邃 AO 接触影，彻底消除“悬空感”
        val aoOffsetXDp = (-safeTiltX * 1.4f - rotSin * 1.1f)
            .coerceIn(-MAX_AO_OFFSET_X_DP, MAX_AO_OFFSET_X_DP)
        val aoOffsetYDp = (2.8f + safeTiltY * 0.85f)
            .coerceIn(MIN_AO_OFFSET_Y_DP, MAX_AO_OFFSET_Y_DP)
        val aoSpreadDp = (3.4f + rotAbs * 0.9f)
            .coerceIn(MIN_AO_SPREAD_DP, MAX_AO_SPREAD_DP)
        val aoAlpha = (0.74f - rotAbs * 0.08f)
            .coerceIn(MIN_AO_ALPHA, MAX_AO_ALPHA)

        return FrameWallShadowSpec(
            aoOffsetXDp = aoOffsetXDp,
            aoOffsetYDp = aoOffsetYDp,
            aoSpreadDp = aoSpreadDp,
            aoAlpha = aoAlpha,
            aoCornerRadiusDp = AO_CORNER_RADIUS_DP,
            castOffsetXDp = castOffsetXDp,
            castOffsetYDp = castOffsetYDp,
            castSpreadXDp = castSpreadXDp,
            castSpreadYDp = castSpreadYDp,
            castAlpha = castAlpha,
            castCornerRadiusDp = CAST_CORNER_RADIUS_DP,
            castSoftLayers = DEFAULT_CAST_SOFT_LAYERS,
            isDynamic = true,
        )
    }

    /**
     * 计算焦点照片主色在深炭灰微水泥展墙上的自然漫反射色彩（基于 OKLab 感知均匀色空间衰减）：
     * - 强力压缩 OKLab 彩度（`BOUNCE_OKLAB_CHROMA_SCALE = 0.40f` 且硬封顶 `<= 0.068f`），
     *   并将明度收敛至 `[0.24f, 0.54f]` 温润哑光区间，确保高饱和荧光色、纯白或极暗照片都不会在展墙上显得刺眼泛白或发脏；
     * - 墙面漫反射比例 [WallPhotoBounceTint.bounceRatio] 严格钳位在 `[0f, 0.12f]`（`<= 12%`）；
     * - 无照片（`photoDominantArgb == null || !hasPhoto`）时返回 `bounceRatio = 0f` 的静谧中性炭灰回退值。
     */
    fun computeWallPhotoBounceTint(
        photoDominantArgb: Int?,
        hasPhoto: Boolean = true,
        maxBounceRatio: Float = DEFAULT_WALL_BOUNCE_RATIO,
    ): WallPhotoBounceTint {
        if (!hasPhoto || photoDominantArgb == null) {
            return ZERO_PHOTO_BOUNCE_TINT
        }

        val safeMaxRatio = if (maxBounceRatio.isFinite()) {
            maxBounceRatio.coerceIn(0f, MAX_WALL_BOUNCE_RATIO)
        } else {
            DEFAULT_WALL_BOUNCE_RATIO
        }
        if (safeMaxRatio <= 0f) {
            return ZERO_PHOTO_BOUNCE_TINT
        }

        val oklab = AmbientAuraInterpolationContract.argbToOklab(photoDominantArgb)
        val rawL = if (oklab.l.isFinite()) oklab.l.coerceIn(0f, 1f) else 0.35f
        val rawA = if (oklab.a.isFinite()) oklab.a else 0f
        val rawB = if (oklab.b.isFinite()) oklab.b else 0f

        val rawChroma = sqrt(rawA * rawA + rawB * rawB)
        val scaledChroma = (rawChroma * BOUNCE_OKLAB_CHROMA_SCALE).coerceAtMost(MAX_BOUNCE_OKLAB_CHROMA)
        val chromaFactor = if (rawChroma > 1e-5f) scaledChroma / rawChroma else 0f

        // 柔和收敛明度至温润哑光区间，向画廊暖中性中灰靠拢，避免纯白照片在炭灰墙上泛灰白
        val attenuatedL = (0.36f + (rawL - 0.50f) * 0.32f)
            .coerceIn(MIN_BOUNCE_OKLAB_LIGHTNESS, MAX_BOUNCE_OKLAB_LIGHTNESS)
        val attenuatedA = rawA * chromaFactor
        val attenuatedB = rawB * chromaFactor

        val attenuatedArgb = AmbientAuraInterpolationContract.oklabToArgb(
            OklabColor(l = attenuatedL, a = attenuatedA, b = attenuatedB),
            alpha = 0xFF,
        )

        // 极低彩度黑白/灰阶照片自动温和降低漫反射比例，保持炭灰展墙纯正高级感
        val chromaWeight = (0.48f + (scaledChroma / MAX_BOUNCE_OKLAB_CHROMA) * 0.52f).coerceIn(0.48f, 1f)
        val finalBounceRatio = (safeMaxRatio * chromaWeight).coerceIn(0f, MAX_WALL_BOUNCE_RATIO)

        val red = (((attenuatedArgb ushr 16) and 0xFF) / 255f).coerceIn(0f, 1f)
        val green = (((attenuatedArgb ushr 8) and 0xFF) / 255f).coerceIn(0f, 1f)
        val blue = ((attenuatedArgb and 0xFF) / 255f).coerceIn(0f, 1f)

        return WallPhotoBounceTint(
            tintArgb = attenuatedArgb,
            red = red,
            green = green,
            blue = blue,
            bounceRatio = finalBounceRatio,
            attenuatedChroma = sqrt(attenuatedA * attenuatedA + attenuatedB * attenuatedB),
        )
    }

    /**
     * 计算深炭灰微水泥展墙真实物理 PBR 材质与 3600K 轨道射灯掠射光参数规格：
     * - 当 [isThermalGuard] 为 `true` 时，锁定至确定性热降级简化参数（保留清晰可见的粗粝矿砂质感，
     *   同时收敛法线扰动幅度与离墙高度以减少动态重绘开销）；
     * - 全面防御 `NaN` / `Infinity` 与超界参数，确保传给 AGSL 着色器的所有 uniform 严格有限且落于物理合法区间。
     */
    fun computeMicroCementWallMaterialSpec(
        surfaceRoughnessGain: Float = DEFAULT_SURFACE_ROUGHNESS_GAIN,
        trowelScale: Float = DEFAULT_TROWEL_SCALE,
        spotlightZOffset: Float = DEFAULT_SPOTLIGHT_Z_OFFSET,
        isThermalGuard: Boolean = false,
    ): MicroCementWallMaterialSpec {
        if (isThermalGuard) {
            val safeTrowel = sanitizeRange(
                value = trowelScale,
                min = MIN_TROWEL_SCALE,
                max = MAX_TROWEL_SCALE,
                fallback = DEFAULT_TROWEL_SCALE,
            )
            if (safeTrowel == DEFAULT_TROWEL_SCALE) {
                return THERMAL_GUARD_WALL_MATERIAL_SPEC
            }
            return MicroCementWallMaterialSpec(
                surfaceRoughnessGain = THERMAL_GUARD_SURFACE_ROUGHNESS_GAIN,
                trowelScale = safeTrowel,
                spotlightZOffset = THERMAL_GUARD_SPOTLIGHT_Z_OFFSET,
                minRoughness = MIN_WALL_ROUGHNESS,
                maxRoughness = MAX_WALL_ROUGHNESS,
                isThermalGuard = true,
            )
        }

        val safeRoughnessGain = sanitizeRange(
            value = surfaceRoughnessGain,
            min = MIN_SURFACE_ROUGHNESS_GAIN,
            max = MAX_SURFACE_ROUGHNESS_GAIN,
            fallback = DEFAULT_SURFACE_ROUGHNESS_GAIN,
        )
        val safeTrowelScale = sanitizeRange(
            value = trowelScale,
            min = MIN_TROWEL_SCALE,
            max = MAX_TROWEL_SCALE,
            fallback = DEFAULT_TROWEL_SCALE,
        )
        val safeSpotlightZ = sanitizeRange(
            value = spotlightZOffset,
            min = MIN_SPOTLIGHT_Z_OFFSET,
            max = MAX_SPOTLIGHT_Z_OFFSET,
            fallback = DEFAULT_SPOTLIGHT_Z_OFFSET,
        )

        if (safeRoughnessGain == DEFAULT_SURFACE_ROUGHNESS_GAIN &&
            safeTrowelScale == DEFAULT_TROWEL_SCALE &&
            safeSpotlightZ == DEFAULT_SPOTLIGHT_Z_OFFSET
        ) {
            return DEFAULT_WALL_MATERIAL_SPEC
        }

        return MicroCementWallMaterialSpec(
            surfaceRoughnessGain = safeRoughnessGain,
            trowelScale = safeTrowelScale,
            spotlightZOffset = safeSpotlightZ,
            minRoughness = MIN_WALL_ROUGHNESS,
            maxRoughness = MAX_WALL_ROUGHNESS,
            isThermalGuard = false,
        )
    }

    /**
     * 将 3D 照片卡组水平滑动位移软饱和压缩到克制的 `[-1f, 1f]` 展墙视差微移区间。
     */
    fun computeClampedWallSwipeOffset(rawDeckDelta: Float): Float {
        if (!rawDeckDelta.isFinite()) return 0f
        return (rawDeckDelta * 0.65f).coerceIn(-1f, 1f)
    }

    private fun computeStaticShadowSpec(spotlightAngleDeg: Float): FrameWallShadowSpec {
        val angleRad = spotlightAngleDeg * (PI / 180.0)
        val baseCastYDp = (10.5 + sin(angleRad) * 9.5)
            .toFloat()
            .coerceIn(MIN_CAST_OFFSET_Y_DP, MAX_CAST_OFFSET_Y_DP)
        val castSpreadYDp = (18.0f + (1f - cos(angleRad).toFloat()) * 6.5f)
            .coerceIn(MIN_CAST_SPREAD_Y_DP, MAX_CAST_SPREAD_Y_DP)
        return FrameWallShadowSpec(
            aoOffsetXDp = 0f,
            aoOffsetYDp = 2.8f,
            aoSpreadDp = 3.4f,
            aoAlpha = 0.74f,
            aoCornerRadiusDp = AO_CORNER_RADIUS_DP,
            castOffsetXDp = 0f,
            castOffsetYDp = baseCastYDp,
            castSpreadXDp = 15.5f,
            castSpreadYDp = castSpreadYDp,
            castAlpha = 0.34f,
            castCornerRadiusDp = CAST_CORNER_RADIUS_DP,
            castSoftLayers = DEFAULT_CAST_SOFT_LAYERS,
            isDynamic = false,
        )
    }

    private fun sanitizeUnit(value: Float): Float =
        if (value.isFinite()) value.coerceIn(-1f, 1f) else 0f

    private fun sanitizeRange(value: Float, min: Float, max: Float, fallback: Float): Float =
        if (value.isFinite()) value.coerceIn(min, max) else fallback

    @Suppress("unused")
    private fun roundChannel(value: Float): Int = (value * 255f).roundToInt().coerceIn(0, 255)
}
