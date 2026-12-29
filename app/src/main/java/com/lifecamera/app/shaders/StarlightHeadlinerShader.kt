package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 劳斯莱斯星空顶（Rolls-Royce Starlight Headliner）旗舰级暗色 AGSL 着色器：
 * - 严守 Android 13+ AGSL 生产红线：minSdk = 33、零 dFdx/dFdy、严格 Premultiplied Alpha；
 * - 深邃丝绒午夜底色：#070910 → #0D111C 径向深空渐变，彻底告别刺眼白底；
 * - 三层光纤微星点阵（主星、次星、微尘光纤点），带极克制的随机呼吸闪烁：
 *   - 暖白星光 #FFF8EB、冰蓝星辉 #CFE4FF、极少量香槟金星芒 #FFE4A8；
 * - 画面上方柔和汇聚穹顶聚光辉光，随陀螺仪 uTilt 产生细腻空间视差；
 * - 支持 uDevelopGlow 在首页画框内显影波播放时让外围星空聚光轻轻呼应点亮；
 * - 加入 8-bit 有序微抖动（1.0 / 255.0）彻底消除暗色渐变色带。
 */
object StarlightHeadlinerShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform float2 uTilt;
        uniform float uDimAmount;
        uniform float uDevelopGlow;

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        float2 hash22(float2 p) {
            float n = hash21(p);
            float m = hash21(p + float2(19.19, 47.37));
            return float2(n, m);
        }

        // 单层光纤星点场：返回 (亮度, 色温随机值)
        float2 starFiberLayer(
            float2 aspectUv,
            float gridScale,
            float densityThreshold,
            float coreSize,
            float haloSize,
            float twinkleSpeed,
            float time,
            float seed
        ) {
            float2 p = aspectUv * gridScale;
            float2 cell = floor(p);
            float2 local = fract(p) - 0.5;
            float rnd = hash21(cell + float2(seed, seed * 1.73));
            if (rnd < densityThreshold) {
                return float2(0.0, 0.0);
            }
            float2 jitter = (hash22(cell + float2(seed * 2.1, seed * 0.7)) - 0.5) * 0.68;
            float d = length(local - jitter);

            // 极克制的呼吸闪烁（保底亮度 0.62，绝不刺眼频闪）
            float phase = rnd * 37.0 + hash21(cell + float2(7.3, 13.7)) * 11.0;
            float twinkle = 0.62 + 0.38 * sin(time * (twinkleSpeed + rnd * 0.85) + phase);

            float core = exp(-pow(d / max(coreSize, 0.004), 2.0));
            float halo = exp(-pow(d / max(haloSize, 0.010), 2.0)) * 0.32;
            float intensity = (core + halo) * twinkle;
            float colorKey = hash21(cell + float2(31.7, seed * 3.1));
            return float2(intensity, colorKey);
        }

        // 劳斯莱斯星空顶三色微星光谱：暖白 #FFF8EB / 冰蓝 #CFE4FF / 极少量香槟金 #FFE4A8
        float3 sampleStarColor(float colorKey) {
            float3 warmWhite = float3(1.000, 0.973, 0.922);     // #FFF8EB
            float3 iceBlue = float3(0.812, 0.894, 1.000);       // #CFE4FF
            float3 champagneGold = float3(1.000, 0.894, 0.659); // #FFE4A8
            if (colorKey > 0.88) {
                return champagneGold;
            }
            return mix(warmWhite, iceBlue, smoothstep(0.35, 0.78, colorKey));
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float aspect = res.x / res.y;

            // 1. 深邃丝绒午夜底色（#070910 -> #0D111C 径向深空渐变）
            float3 voidBlack = float3(0.0275, 0.0353, 0.0627);    // #070910
            float3 midnightVelvet = float3(0.0510, 0.0667, 0.1098); // #0D111C
            float3 domeHaloTint = float3(0.118, 0.155, 0.245);

            float2 domeCenter = float2(0.50 + uTilt.x * 0.055, 0.16 + uTilt.y * 0.030);
            float2 domeVec = (uv - domeCenter) * float2(1.05, 0.82);
            float domeDist = length(domeVec);
            float radialGlow = exp(-domeDist * domeDist * 2.15);

            float3 col = mix(voidBlack, midnightVelvet, clamp(radialGlow * 0.95 + (1.0 - uv.y) * 0.22, 0.0, 1.0));

            // 顶部穹顶柔和聚光辉光（随陀螺仪微倾轻盈漂移）
            float2 lampVec = (uv - float2(0.50 + uTilt.x * 0.070, -0.04 + uTilt.y * 0.025)) * float2(1.25, 1.0);
            float canopyBeam = exp(-dot(lampVec, lampVec) * 2.4) * smoothstep(0.95, 0.0, uv.y);
            col += domeHaloTint * (canopyBeam * 0.42);

            // 中央画框背后微弱星云承托光 + 显影波呼应辉光（uDevelopGlow）
            float2 frameCenter = float2(0.50 + uTilt.x * 0.035, 0.48 + uTilt.y * 0.025);
            float2 frameVec = (uv - frameCenter) * float2(1.45, 1.15);
            float frameAura = exp(-dot(frameVec, frameVec) * 2.2);
            float devBoost = clamp(uDevelopGlow, 0.0, 1.0);
            col += float3(0.145, 0.185, 0.285) * (frameAura * (0.14 + devBoost * 0.46));
            col += float3(1.000, 0.894, 0.659) * (frameAura * devBoost * 0.085);

            // 2. 三层光纤微光星点（带陀螺仪分层深度视差）
            float2 aspectUv = float2(uv.x * aspect, uv.y);
            float2 parallaxFar = uTilt * float2(0.008, 0.006);
            float2 parallaxMid = uTilt * float2(0.016, 0.012);
            float2 parallaxNear = uTilt * float2(0.024, 0.018);

            // 穹顶星点密度在画面中上部略更饱满，底部自然克制留白
            float canopyWeight = mix(0.52, 1.0, smoothstep(1.05, 0.08, uv.y));

            // 2A. 主星光纤点（稀疏、明亮、带柔光星晕）
            float2 primaryStar = starFiberLayer(
                aspectUv + parallaxNear,
                10.5,
                0.865,
                0.034,
                0.135,
                0.75,
                uTime,
                3.17
            );
            // 2B. 次星光纤点（中等密度、细腻通透）
            float2 secondaryStar = starFiberLayer(
                aspectUv + parallaxMid,
                19.0,
                0.805,
                0.028,
                0.095,
                1.05,
                uTime,
                11.43
            );
            // 2C. 微尘光纤星点（细密如真丝绒星空顶）
            float2 microFiber = starFiberLayer(
                aspectUv + parallaxFar,
                34.0,
                0.760,
                0.024,
                0.068,
                1.35,
                uTime,
                27.91
            );

            float3 starAccum = float3(0.0);
            starAccum += sampleStarColor(primaryStar.y) * (primaryStar.x * 0.88);
            starAccum += sampleStarColor(secondaryStar.y) * (secondaryStar.x * 0.56);
            starAccum += sampleStarColor(microFiber.y) * (microFiber.x * 0.30);

            col += starAccum * canopyWeight * (1.0 + devBoost * 0.25);

            // 3. 四周极细腻丝绒暗角 + 下拉相机时的自然压暗 + 8-bit 有序微抖动
            float edgeDist = length((uv - float2(0.5, 0.48)) * float2(1.15, 1.05));
            col *= (1.0 - smoothstep(0.55, 1.20, edgeDist) * 0.28);

            float dim = clamp(uDimAmount, 0.0, 0.65);
            col *= (1.0 - dim);

            float dither = (hash21(floor(fragCoord) + float2(17.0, 31.0)) - 0.5) * (1.0 / 255.0);
            col += float3(dither);

            float alpha = 1.0;
            float3 premulRgb = clamp(col, 0.0, 1.0) * alpha;
            return half4(half3(premulRgb), half(alpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

/**
 * 劳斯莱斯星空顶暗色背景修饰符（支持陀螺仪微视差与画框显影聚光呼应）。
 */
fun Modifier.starlightHeadlinerBackground(
    timeSeconds: Float = 0f,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    dimAmount: Float = 0f,
    developGlow: Float = 0f,
): Modifier = composed {
    val shader = remember { StarlightHeadlinerShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uTime", timeSeconds)
        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
        shader.setFloatUniform("uDimAmount", dimAmount.coerceIn(0f, 0.65f))
        shader.setFloatUniform("uDevelopGlow", developGlow.coerceIn(0f, 1f))
        drawRect(brush = brush)
    }
}
