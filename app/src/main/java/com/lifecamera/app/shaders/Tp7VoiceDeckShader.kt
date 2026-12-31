package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build

/**
 * Teenage Engineering TP-7 / Braun 风格微型阳极氧化拉丝铝语音模块 AGSL PBR 着色器：
 * - [CHASSIS_SOURCE]：喷砂拉丝阳极氧化铝面板（`#E7E4DE -> #D4D0C8`），含微米级水平金属拉丝、
 *   顶部倒角掠射高光、内嵌接缝阴影与四角微沉孔，零屏幕偏导函数、严格 Premultiplied Alpha、`0.018` TPDF 抖动；
 * - [TURNTABLE_SOURCE]：精密 CNC 同心圆拉丝银铝电动转盘，随旋转角 `uAngleRad` 与倾角 `uTilt` 呈现真实各向异性径向金属反光束。
 */
object Tp7VoiceDeckShader {

    const val CHASSIS_SOURCE: String = """
        uniform float2 uResolution;
        uniform float2 uTilt;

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

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(2.0, 2.0));
            float2 uv = fragCoord / res;
            float2 tilt = clamp(uTilt, float2(-1.0), float2(1.0));

            // 1. TP-7 暖银阳极氧化铝基色（#E8E5DF -> #D6D2CA）
            float3 aluTop = float3(0.9098, 0.8980, 0.8745);
            float3 aluBot = float3(0.8314, 0.8157, 0.7843);
            float3 color = mix(aluTop, aluBot, smoothstep(0.0, 1.0, uv.y * 0.78 + uv.x * 0.22));

            // 2. 超细腻水平 CNC 喷砂拉丝纹理
            float streak = valueNoise(float2(fragCoord.x * 0.035, fragCoord.y * 1.15));
            float bead = valueNoise(fragCoord * 0.65);
            float micro = (streak - 0.5) * 0.024 + (bead - 0.5) * 0.014;
            color += float3(micro);

            // 3. 阳极铝表面柔光漫反射金属高光带（随倾角微移）
            float sheenCoord = uv.x * 0.55 + uv.y * 0.85 - 0.42 - tilt.x * 0.16 - tilt.y * 0.10;
            float softSheen = exp(-pow(sheenCoord / 0.26, 2.0)) * 0.058;
            color += float3(1.0, 0.992, 0.975) * softSheen;

            // 4. 嵌入纸槽的顶部内唇阴影与底部 1px 金属倒角亮线
            float topLipShadow = exp(-fragCoord.y / 5.5) * 0.14;
            float leftLipShadow = exp(-fragCoord.x / 4.0) * 0.08;
            float topChamfer = exp(-pow((fragCoord.y - 2.5) / 1.2, 2.0)) * 0.085;
            float botDark = exp(-(res.y - fragCoord.y) / 3.5) * 0.075;
            color *= (1.0 - topLipShadow - leftLipShadow - botDark);
            color += float3(0.98, 0.97, 0.95) * topChamfer;

            // 5. 标准 0.018 TPDF 防色带抖动
            float tpdfA = hash21(floor(fragCoord) + float2(13.0, 47.0));
            float tpdfB = hash21(floor(fragCoord) + float2(71.0, 29.0));
            color += float3((tpdfA - tpdfB) * (0.018 * 0.25));

            float alpha = 1.0;
            float3 premulRgb = clamp(color, 0.0, 1.0) * alpha;
            return half4(half3(premulRgb), half(alpha));
        }
    """

    const val TURNTABLE_SOURCE: String = """
        uniform float2 uResolution;
        uniform float uAngleRad;
        uniform float2 uTilt;

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(2.0, 2.0));
            float2 center = res * 0.5;
            float radius = min(res.x, res.y) * 0.5;
            float2 d = fragCoord - center;
            float dist = length(d);
            float normR = dist / max(radius, 1.0);

            if (normR > 1.0) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            float2 tilt = clamp(uTilt, float2(-1.0), float2(1.0));
            float theta = atan(d.y, d.x);

            // 1. CNC 车削同心圆微沟槽
            float concentric = sin(dist * 2.65) * 0.5 + 0.5;
            float microGroove = (concentric - 0.5) * 0.042;

            // 2. 各向异性径向拉丝金属蝴蝶结高光（双瓣交叉反射，随旋转微颤与倾角流转）
            float anisoPhase = theta - 0.78 + tilt.x * 0.35 + sin(uAngleRad) * 0.06;
            float bowTie = pow(abs(cos(anisoPhase * 2.0)), 2.2);
            float secondaryLobe = pow(abs(sin(anisoPhase * 2.0 + 0.4)), 3.0) * 0.35;

            float3 baseSilver = float3(0.82, 0.81, 0.79);
            float3 litSilver = float3(0.98, 0.975, 0.96);
            float3 shadeSilver = float3(0.62, 0.61, 0.59);

            float3 col = mix(shadeSilver, baseSilver, 0.55 + 0.45 * bowTie);
            col = mix(col, litSilver, clamp(bowTie * 0.62 + secondaryLobe * 0.35, 0.0, 0.88));
            col += float3(microGroove);

            // 3. 外圈 45° CNC 亮银倒角环 + 内凹轴心阶梯环
            float outerBevel = smoothstep(0.88, 0.96, normR);
            float lightCatch = clamp(dot(normalize(d + float2(0.001)), normalize(float2(-0.65, -0.75))), -1.0, 1.0);
            col += float3(0.18) * outerBevel * max(lightCatch, 0.0);
            col *= (1.0 - 0.22 * outerBevel * max(-lightCatch, 0.0));

            float hubRing = exp(-pow((normR - 0.34) / 0.032, 2.0));
            col *= (1.0 - hubRing * 0.28);
            if (normR < 0.32) {
                col = mix(col, float3(0.75, 0.74, 0.72), 0.45);
                col += float3(0.09) * max(lightCatch, 0.0);
            }

            // 4. 盘面 3 枚等距 CNC 微沉孔螺丝（随 uAngleRad 实时同步旋转）
            float screwOrbit = radius * 0.64;
            float screwR = max(radius * 0.075, 1.6);
            for (int i = 0; i < 3; i++) {
                float ang = uAngleRad + float(i) * 2.0943951;
                float2 sPos = float2(cos(ang), sin(ang)) * screwOrbit;
                float sDist = length(d - sPos);
                float sMask = 1.0 - smoothstep(screwR - 0.7, screwR + 0.5, sDist);
                float sPit = smoothstep(screwR * 0.6, screwR * 1.4, sDist) * (1.0 - smoothstep(screwR * 1.4, screwR * 2.0, sDist));
                col *= (1.0 - sPit * 0.18);
                col = mix(col, float3(0.38, 0.37, 0.35), sMask);
            }

            // 5. 边缘平滑抗锯齿 + 0.018 TPDF 防色带抖动
            float aaAlpha = 1.0 - smoothstep(0.975, 1.0, normR);
            float tpdfA = hash21(floor(fragCoord) + float2(23.0, 61.0));
            float tpdfB = hash21(floor(fragCoord) + float2(89.0, 17.0));
            col = clamp(col + float3((tpdfA - tpdfB) * (0.018 * 0.25)), 0.0, 1.0);

            float3 premulRgb = col * aaAlpha;
            return half4(half3(premulRgb), half(aaAlpha));
        }
    """

    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        AgslRuntimeGuard.isAgslSupported(sdkInt)

    fun createChassisShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(CHASSIS_SOURCE, sdkInt)

    fun createTurntableShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(TURNTABLE_SOURCE, sdkInt)
}
