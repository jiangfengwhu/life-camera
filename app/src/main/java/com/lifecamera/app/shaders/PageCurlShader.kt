package com.lifecamera.app.shaders

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * AGSL 3D 银盐相纸物理卷页 / 掀角翻面着色器（对标 iOS Retro）：
 * - 基于等弧长圆柱卷曲模型（isometric cylindrical curl），纸张不拉伸变形
 * - 实时渲染圆柱卷脊高光（cylindrical specular fold，联动陀螺仪）
 * - 卷起的纸背呈暖棉纸质感并透出微弱反向影像（translucent bleed-through）
 * - 动态投射弯曲阴影至底层相纸背面与未卷起纸面
 */
object PageCurlShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform shader uContent;
        uniform float2 uResolution;
        uniform float uProgress;
        uniform float2 uOrigin;
        uniform float2 uTilt;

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

            // 由右下角掀角向左上卷曲，随手指纵向拖拽位置微调卷轴倾角
            float angle = mix(0.32, -0.26, clamp(uOrigin.y, 0.0, 1.0));
            float2 dir = normalize(float2(cos(angle), sin(angle)));

            float p00 = 0.0;
            float p10 = dot(float2(aspect, 0.0), dir);
            float p01 = dot(float2(0.0, 1.0), dir);
            float p11 = dot(float2(aspect, 1.0), dir);
            float minProj = min(min(p00, p10), min(p01, p11));
            float maxProj = max(max(p00, p10), max(p01, p11));

            // 卷曲圆柱半径在中段更饱满，起止干脆利落
            float R = aspect * mix(0.095, 0.145, sin(progress * 3.1415926));
            float axisProj = mix(maxProj + 0.015, minProj - R * 3.35, progress);

            float d = dot(p, dir) - axisProj;

            // 区域 1：卷轴后方已掀开区域 -> 透明露出底层相纸背面 + 投射柔和弯曲阴影
            if (d > 0.0) {
                float fadeEnd = 1.0 - smoothstep(0.84, 1.0, progress);
                float fadeStart = smoothstep(0.0, 0.06, progress);
                float shadow = exp(-d / max(R * 0.52, 0.001)) * 0.44 * fadeEnd * fadeStart;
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
                // 暖棉纸背面 + 微弱反向透光（bleed-through）
                half4 srcBack = uContent.eval(uvBack * res);
                float grain = (hash21(floor(fragCoord * 0.9)) - 0.5) * 0.024;
                float3 cottonBack = float3(0.955, 0.928, 0.880) + float3(grain);
                float3 bleed = mix(cottonBack, float3(srcBack.rgb), 0.13);

                if (onCylinder) {
                    // 圆柱折脊高光（cylindrical specular fold）+ 曲面漫反射
                    float ridge = sin(phi);
                    float diffuse = 0.80 + 0.20 * ridge;
                    float specShift = clamp(phi + uTilt.x * 0.28 + uTilt.y * 0.14, 0.0, 1.5707963);
                    float specBroad = pow(sin(specShift), 3.0) * 0.16;
                    float specTight = pow(sin(specShift), 14.0) * 0.18;
                    bleed = bleed * diffuse + float3(1.0, 0.97, 0.91) * (specBroad + specTight);
                } else {
                    // 已翻平的纸背折页：靠近圆柱切线处有轻微过渡暗影
                    float crease = exp(-((-d - R) / max(R * 0.65, 0.001))) * 0.10;
                    bleed *= (1.0 - crease);
                }
                return half4(half3(clamp(bleed, 0.0, 1.0)), half(1.0));
            }

            // 区域 2：圆柱下弧上仍可见的相纸正面
            if (onCylinder) {
                float2 pFront = p + dir * (R * phi - (R + d));
                float2 uvFront = float2(pFront.x / aspect, pFront.y);
                if (uvFront.x >= 0.0 && uvFront.x <= 1.0 && uvFront.y >= 0.0 && uvFront.y <= 1.0) {
                    half4 srcFront = uContent.eval(uvFront * res);
                    float curveShade = 0.72 + 0.28 * cos(phi);
                    float3 frontCol = float3(srcFront.rgb) * curveShade;
                    return half4(half3(clamp(frontCol, 0.0, 1.0)), srcFront.a);
                }
                // 卷离卡片边界后透明露出底层，并附带轻微边缘阴影
                float edgeShadow = exp(-max(0.0, -d) / max(R * 0.4, 0.001)) * 0.26 * (1.0 - smoothstep(0.84, 1.0, progress));
                return half4(half3(0.05, 0.035, 0.025) * half(edgeShadow), half(edgeShadow));
            }

            // 区域 3：尚未卷起的平铺正面，承接悬空纸背折页投下的柔和接触影
            half4 flatFront = uContent.eval(fragCoord);
            float2 outBox = max(max(-uvBack, uvBack - float2(1.0, 1.0)), float2(0.0, 0.0));
            float distToFlap = length(float2(outBox.x * aspect, outBox.y));
            float flapShadow = exp(-distToFlap / max(R * 0.36, 0.001)) * 0.24 * smoothstep(0.0, 0.08, progress);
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
    ): RenderEffect {
        shader.setFloatUniform("uResolution", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("uProgress", progress.coerceIn(0f, 1f))
        shader.setFloatUniform("uOrigin", originX.coerceIn(0f, 1f), originY.coerceIn(0f, 1f))
        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
        return RenderEffect.createRuntimeShaderEffect(shader, "uContent")
    }
}
