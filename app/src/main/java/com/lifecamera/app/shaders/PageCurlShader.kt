package com.lifecamera.app.shaders

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * AGSL 3D 银盐相纸物理卷页 / 掀角翻面着色器（对标 iOS Retro）：
 * - 支持水平/对角手势拖拽的等弧长圆柱卷曲模型（uCurlRadius 基准 0.11 * width，对角拖角动态收紧 0.13 → 0.08）
 * - 卷起纸背呈半透镜像印字 mix(backTex, paperBase, 0.72) 与圆柱弧面明暗自阴影
 * - 投射在下一张相纸上的指数衰减接触阴影 exp(-dist / 0.032) * 0.34
 */
object PageCurlShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform shader uContent;
        uniform float2 uResolution;
        uniform float uProgress;
        uniform float2 uOrigin;
        uniform float2 uTilt;
        uniform float uCurlRadius;

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float progress = clamp(uProgress, 0.0, 1.0);
            if (progress <= 0.0005) {
                return uContent.eval(fragCoord);
            }

            float aspect = res.x / res.y;
            float2 uv = fragCoord / res;
            float2 p = float2(uv.x * aspect, uv.y);

            // 支持水平与对角拖拽，随手指纵向位置动态调节卷轴倾角
            float angle = mix(0.34, -0.34, clamp(uOrigin.y, 0.0, 1.0));
            float2 dir = normalize(float2(cos(angle), sin(angle)));

            float p00 = 0.0;
            float p10 = dot(float2(aspect, 0.0), dir);
            float p01 = dot(float2(0.0, 1.0), dir);
            float p11 = dot(float2(aspect, 1.0), dir);
            float minProj = min(min(p00, p10), min(p01, p11));
            float maxProj = max(max(p00, p10), max(p01, p11));

            // 归一化圆柱半径：uCurlRadius（像素）换算至纵高归一化坐标系
            float normRadius = (uCurlRadius > 0.5) ? (uCurlRadius / res.y) : (aspect * 0.11);
            float R = clamp(normRadius, aspect * 0.075, aspect * 0.15);
            float axisProj = mix(maxProj + 0.015, minProj - R * 3.35, progress);

            float d = dot(p, dir) - axisProj;

            // 区域 1：卷轴后方已掀开区域 -> 透明露出下一张相纸/背面 + 指数衰减接触阴影 exp(-dist / 0.032) * 0.34
            if (d > 0.0) {
                float fadeEnd = 1.0 - smoothstep(0.86, 1.0, progress);
                float fadeStart = smoothstep(0.0, 0.05, progress);
                float dist = d / max(aspect, 0.001);
                float shadow = exp(-dist / 0.032) * 0.34 * fadeEnd * fadeStart;
                float3 shadowCol = float3(0.055, 0.038, 0.026) * shadow;
                return half4(half3(shadowCol), half(clamp(shadow, 0.0, 0.72)));
            }

            // 计算卷起翻折纸背的源坐标（圆柱上弧或已翻平的纸背）
            bool onCylinder = (d >= -R);
            float phi = 0.0;
            float2 pBack = p;
            if (onCylinder) {
                float x = clamp(-d / max(R, 0.0001), 0.0, 1.0);
                phi = acos(x); // 0 在切线处，PI/2 在折脊处
                pBack = p + dir * (R * (3.1415926 - phi) - (R + d));
            } else {
                pBack = p + dir * (2.0 * (-d - R) + 3.1415926 * R);
            }

            float2 uvBack = float2(pBack.x / aspect, pBack.y);
            bool inBack = (uvBack.x >= 0.0 && uvBack.x <= 1.0 && uvBack.y >= 0.0 && uvBack.y <= 1.0);

            if (inBack) {
                // 卷起纸背半透镜像印字：mix(backTex, paperBase, 0.72)
                half4 srcBack = uContent.eval(uvBack * res);
                float grain = (hash21(floor(fragCoord * 0.9)) - 0.5) * 0.024;
                float3 paperBase = float3(0.958, 0.934, 0.892) + float3(grain);
                float3 backTex = float3(srcBack.rgb);
                float3 bleed = mix(backTex, paperBase, 0.72);

                if (onCylinder) {
                    // 圆柱弧面明暗自阴影 + 折脊高光
                    float ridge = sin(phi);
                    float diffuse = 0.76 + 0.24 * ridge;
                    float specShift = clamp(phi + uTilt.x * 0.28 + uTilt.y * 0.14, 0.0, 1.5707963);
                    float specBroad = pow(sin(specShift), 3.0) * 0.15;
                    float specTight = pow(sin(specShift), 14.0) * 0.18;
                    bleed = bleed * diffuse + float3(1.0, 0.97, 0.91) * (specBroad + specTight);
                } else {
                    // 已翻平的纸背折页：靠近圆柱切线处柔和过渡暗影
                    float crease = exp(-((-d - R) / max(R * 0.65, 0.001))) * 0.12;
                    bleed *= (1.0 - crease);
                }
                return half4(half3(clamp(bleed, 0.0, 1.0)), half(1.0));
            }

            // 区域 2：圆柱下弧上仍可见的相纸正面（沿圆柱弧面明暗自阴影）
            if (onCylinder) {
                float2 pFront = p + dir * (R * phi - (R + d));
                float2 uvFront = float2(pFront.x / aspect, pFront.y);
                if (uvFront.x >= 0.0 && uvFront.x <= 1.0 && uvFront.y >= 0.0 && uvFront.y <= 1.0) {
                    half4 srcFront = uContent.eval(uvFront * res);
                    float curveShade = 0.68 + 0.32 * cos(phi);
                    float3 frontCol = float3(srcFront.rgb) * curveShade;
                    return half4(half3(clamp(frontCol, 0.0, 1.0)), srcFront.a);
                }
                // 卷离卡片边界后透明露出底层，并附带指数接触阴影
                float dist = max(0.0, -d) / max(aspect, 0.001);
                float edgeShadow = exp(-dist / 0.032) * 0.34 * (1.0 - smoothstep(0.86, 1.0, progress));
                return half4(half3(0.05, 0.035, 0.025) * half(edgeShadow), half(clamp(edgeShadow, 0.0, 0.65)));
            }

            // 区域 3：尚未卷起的平铺正面，承接悬空纸背折页投下的指数衰减接触影
            half4 flatFront = uContent.eval(fragCoord);
            float2 outBox = max(max(-uvBack, uvBack - float2(1.0, 1.0)), float2(0.0, 0.0));
            float distToFlap = length(float2(outBox.x * aspect, outBox.y)) / max(aspect, 0.001);
            float flapShadow = exp(-distToFlap / 0.032) * 0.34 * smoothstep(0.0, 0.08, progress);
            float3 shaded = float3(flatFront.rgb) * (1.0 - flapShadow);
            return half4(half3(clamp(shaded, 0.0, 1.0)), flatFront.a);
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    fun createRenderEffect(
        shader: RuntimeShader,
        width: Float,
        height: Float,
        progress: Float,
        originX: Float,
        originY: Float,
        tiltX: Float,
        tiltY: Float,
        curlRadiusPx: Float = width * 0.11f,
    ): RenderEffect {
        shader.setFloatUniform("uResolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("uProgress", progress.coerceIn(0f, 1f))
        shader.setFloatUniform("uOrigin", originX.coerceIn(0f, 1f), originY.coerceIn(0f, 1f))
        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
        shader.setFloatUniform("uCurlRadius", curlRadiusPx.coerceAtLeast(1f))
        return RenderEffect.createRuntimeShaderEffect(shader, "uContent")
    }
}
