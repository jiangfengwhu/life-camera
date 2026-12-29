package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 美术馆顶置体积聚光灯 AGSL 着色器 v2（Android 13+，`minSdk = 33`）：
 * - 对标私人暗房美术馆「待展星空展台」光学照明：叠于 `#010102` 纯黑劳斯莱斯光纤星空顶之上；
 * - 真实圆锥光学软衰减（`conicalBeam` + 柔光半影 + 展台聚焦光池），光线克制通透不刺眼；
 * - 极低对比瑞利空气尘埃微散射（`rayleighScatter` + 双频 `dustLayer` + 陀螺仪解耦微粒空气感），不脏暗部画面；
 * - 严格顶部劳斯莱斯星空顶纯净保护（`topStarlightGuard`），顶部星点零发灰零污染；
 * - 接入标准 `0.018` TPDF（三角形概率密度分布）OLED 防色带抖动，彻底消除暗部光束阶梯色带；
 * - 严格遵守零 `dFdx`/`dFdy`、Premultiplied Alpha 输出与 API 33 安全回退。
 */
object MuseumSpotlightShader {

    /** 标准 OLED 暗部三角形概率密度分布（TPDF）防色带抖动系数。 */
    const val OLED_DITHER_AMPLITUDE: Float = 0.018f

    /** Android 13 / API 33 AGSL RuntimeShader 最低系统版本。 */
    const val MIN_AGSL_SDK_INT: Int = 33

    /** 顶部劳斯莱斯星空顶纯净保护起始截止线。 */
    const val TOP_STARLIGHT_GUARD_Y: Float = 0.14f

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform float2 uTilt;
        uniform float uDimAmount;
        uniform float uStatusBarFraction;
        uniform float uPictureRailFraction;

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        float valueNoise(float2 p) {
            float2 i = floor(p);
            float2 f = fract(p);
            float2 u = f * f * (3.0 - 2.0 * f);
            float a = hash21(i);
            float b = hash21(i + float2(1.0, 0.0));
            float c = hash21(i + float2(0.0, 1.0));
            float d = hash21(i + float2(1.0, 1.0));
            return mix(mix(a, b, u.x), mix(c, d, u.x), u.y);
        }

        // 极克制瑞利空气浮尘微粒层（仅在圆锥光束内微弱被照亮）
        float dustLayer(float2 uv, float t, float scale, float speed, float seed) {
            float2 p = uv * scale;
            p.y += t * speed;
            p.x += sin(t * 0.36 + p.y * 0.65 + seed) * 0.22;
            float2 cell = floor(p);
            float2 local = fract(p) - 0.5;
            float rnd = hash21(cell + float2(seed, seed * 1.37));
            if (rnd < 0.84) {
                return 0.0;
            }
            float2 jitter = float2(
                hash21(cell + float2(11.3, seed)) - 0.5,
                hash21(cell + float2(seed, 27.9)) - 0.5
            ) * 0.54;
            float d = length(local - jitter);
            float twinkle = 0.50 + 0.50 * sin(t * (0.95 + rnd * 1.65) + rnd * 17.0);
            float mote = smoothstep(0.095, 0.012, d) * twinkle;
            return mote;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float aspect = res.x / res.y;
            float2 tilt = clamp(uTilt, float2(-1.0, -1.0), float2(1.0, 1.0));

            // 1. 顶部劳斯莱斯星空顶绝对纯净保护（避让顶栏与挂画轨上方纯黑星海）
            float guardStart = max(
                0.14,
                uPictureRailFraction > 0.001
                    ? clamp(uPictureRailFraction * 0.82, 0.14, 0.28)
                    : clamp(uStatusBarFraction + 0.10, 0.14, 0.24)
            );
            float topStarlightGuard = smoothstep(guardStart, guardStart + 0.19, uv.y);
            if (topStarlightGuard <= 0.0001) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            // 陀螺仪微视差空气采样坐标（与像素网格解耦避免闪烁）
            float2 wallUv = uv + tilt * float2(0.012, 0.008);

            // 2. 真实圆锥光学软衰减（Conical Optical Falloff + 柔光半影）
            float2 lampPos = float2(0.50 + tilt.x * 0.048, 0.06 + tilt.y * 0.016);
            float dy = max(uv.y - lampPos.y, 0.001);
            float beamAxisX = lampPos.x + tilt.x * dy * 0.075;
            float dx = abs(uv.x - beamAxisX);

            // 主光束内锥 + 柔和外半影双层光学衰减（类反平方柔和衰减）
            float innerHalfWidth = 0.085 + dy * 0.34;
            float outerHalfWidth = 0.165 + dy * 0.56;
            float innerCone = exp(-pow(dx / max(innerHalfWidth, 0.02), 2.10));
            float outerPenumbra = exp(-pow(dx / max(outerHalfWidth, 0.02), 1.85)) * 0.42;
            float axialFalloff = (1.0 / (1.0 + dy * dy * 2.15)) * (1.0 - smoothstep(0.68, 0.96, uv.y));
            float conicalBeam = clamp((innerCone * 0.72 + outerPenumbra) * axialFalloff, 0.0, 1.0) * topStarlightGuard;

            // 中央空画框展台柔和椭圆形聚焦光池
            float2 poolCenter = float2(0.50 + tilt.x * 0.032, 0.48 + tilt.y * 0.020);
            float2 poolVec = (uv - poolCenter) * float2(1.0 / 0.36, 1.0 / 0.28);
            float stagePool = exp(-dot(poolVec, poolVec) * 1.45) * topStarlightGuard;

            // 极温和呼吸节律（零频闪）
            float breath = 0.94 + 0.06 * sin(uTime * 0.62);

            // 3. 柔和瑞利空气尘埃微散射（Rayleigh Forward Scattering，极低对比不脏画面）
            float2 beamDir = normalize(float2(uv.x - beamAxisX, dy));
            float cosTheta = clamp(beamDir.y, 0.0, 1.0);
            float rayleighPhase = 0.75 * (1.0 + cosTheta * cosTheta);
            float airMist = valueNoise(wallUv * float2(5.2, 8.4) + float2(uTime * 0.014, -uTime * 0.018));
            float fineAirGrain = (valueNoise(wallUv * 110.0) - 0.5) * 0.010;
            float rayleighScatter = clamp(
                conicalBeam * rayleighPhase * (0.14 + 0.08 * airMist),
                0.0,
                0.28
            );

            // 双层慢漂浮空气浮尘微粒（严格约束在光锥内部）
            float2 aspectUv = float2(uv.x * aspect, uv.y);
            float dust1 = dustLayer(aspectUv, uTime, 12.0, -0.028, 3.1);
            float dust2 = dustLayer(aspectUv, uTime, 21.0, -0.018, 8.7);
            float dustGlow = (dust1 * 0.55 + dust2 * 0.38) * conicalBeam * 0.14;

            // 4. 冷月银与微暖香槟美术馆射灯色温融合
            float3 coolGalleryBeam = float3(0.76, 0.81, 0.90);
            float3 warmChampagneCore = float3(0.95, 0.88, 0.78);
            float coreMix = clamp(innerCone * 0.62 + stagePool * 0.38, 0.0, 1.0);
            float3 beamColor = mix(coolGalleryBeam, warmChampagneCore, coreMix);
            beamColor += float3(0.98, 0.93, 0.84) * dustGlow;
            beamColor += float3(fineAirGrain);

            // 下拉相机时的自然压暗（~22%~65%）
            float dim = clamp(uDimAmount, 0.0, 0.65);
            float rawAlpha = clamp(
                (conicalBeam * 0.145 + stagePool * 0.055 + rayleighScatter * 0.24 + dustGlow * 0.40) * breath,
                0.0,
                0.24
            );
            float alpha = rawAlpha * (1.0 - dim);

            // 5. 0.018 TPDF OLED 暗部防色带抖动 + 8-bit 量化平滑（彻底消除光束阶梯色带）
            float tpdfA = hash21(floor(fragCoord) + float2(17.0, 31.0));
            float tpdfB = hash21(floor(fragCoord) + float2(53.0, 19.0));
            float dither = (tpdfA - tpdfB) * (0.018 * 0.25) + (tpdfA - 0.5) * (1.0 / 255.0) * 0.18;
            float3 finalRgb = clamp(beamColor + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = finalRgb * alpha;
            return half4(half3(premulRgb), half(alpha));
        }
    """

    /** 挂画轨道纵向占比安全下限（确保始终位于状态栏与顶栏下方）。 */
    const val MIN_PICTURE_RAIL_FRACTION: Float = 0.10f

    /** 挂画轨道纵向占比安全上限（避免下沉过深侵占画框区域）。 */
    const val MAX_PICTURE_RAIL_FRACTION: Float = 0.38f

    /**
     * 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。
     */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= MIN_AGSL_SDK_INT

    /**
     * 计算挂画轨道在展墙高度中的归一化位置（[MIN_PICTURE_RAIL_FRACTION]..[MAX_PICTURE_RAIL_FRACTION]）：
     * - 精准定位在顶栏底部下方 [offsetBelowHeaderPx]（默认约 12dp）处；
     * - 若已测得画框顶边 [frameTopPx]，则保证轨道始终落在顶栏底部与画框顶边之间的安全留白内；
     * - 首帧尚未完成测量时，回退至 `fallbackStatusBarFraction + 0.135f`。
     */
    fun computePictureRailFraction(
        headerBottomPx: Float,
        frameTopPx: Float,
        rootHeightPx: Float,
        offsetBelowHeaderPx: Float,
        fallbackStatusBarFraction: Float = 0.045f,
    ): Float {
        if (rootHeightPx <= 1f || headerBottomPx <= 1f) {
            return (fallbackStatusBarFraction.coerceIn(0f, 0.25f) + 0.135f)
                .coerceIn(0.12f, 0.30f)
        }
        val desiredY = headerBottomPx + offsetBelowHeaderPx.coerceAtLeast(0f)
        val safeY = if (frameTopPx > headerBottomPx + 4f) {
            val maxAllowedY = (frameTopPx - 8f).coerceAtLeast(headerBottomPx + 2f)
            desiredY.coerceAtMost(maxAllowedY)
        } else {
            desiredY
        }
        return (safeY / rootHeightPx).coerceIn(MIN_PICTURE_RAIL_FRACTION, MAX_PICTURE_RAIL_FRACTION)
    }

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /**
     * API 33 以下安全回退构造入口：不支持时返回 `null`，由调用方优雅回退至柔和径向渐变。
     */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? {
        if (!isAgslSupported(sdkInt)) return null
        return runCatching { RuntimeShader(SOURCE) }.getOrNull()
    }
}

/**
 * 美术馆顶置体积聚光灯背景叠层修饰符（`remember` 缓存零每帧分配 + API 33 安全回退）。
 */
fun Modifier.museumSpotlightBackground(
    timeSeconds: Float = 0f,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    dimAmount: Float = 0f,
    statusBarFraction: Float = 0.04f,
    pictureRailFraction: Float = 0f,
): Modifier = composed {
    val shader = remember { MuseumSpotlightShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let { ShaderBrush(it) } }
    drawWithCache {
        val fallbackBrush = if (brush == null) {
            Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE6D9C6).copy(alpha = 0.08f),
                    Color(0xFFC8D4E8).copy(alpha = 0.03f),
                    Color.Transparent,
                ),
                center = Offset(size.width * 0.50f, size.height * 0.46f),
                radius = (size.minDimension * 0.65f).coerceAtLeast(1f),
            )
        } else {
            null
        }
        onDrawBehind {
            if (shader != null && brush != null) {
                shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                shader.setFloatUniform("uTime", timeSeconds)
                shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
                shader.setFloatUniform("uDimAmount", dimAmount.coerceIn(0f, 0.65f))
                shader.setFloatUniform("uStatusBarFraction", statusBarFraction.coerceIn(0f, 0.25f))
                shader.setFloatUniform(
                    "uPictureRailFraction",
                    if (pictureRailFraction > 0.001f) {
                        pictureRailFraction.coerceIn(
                            MuseumSpotlightShader.MIN_PICTURE_RAIL_FRACTION,
                            MuseumSpotlightShader.MAX_PICTURE_RAIL_FRACTION,
                        )
                    } else {
                        0f
                    },
                )
                drawRect(brush = brush)
            } else if (fallbackBrush != null) {
                // API 33 以下安全回退：柔和顶部体积聚光径向微晕，保护顶部星空纯黑
                val dimScale = (1f - dimAmount.coerceIn(0f, 0.65f)).coerceIn(0f, 1f)
                drawRect(brush = fallbackBrush, alpha = dimScale)
            }
        }
    }
}
