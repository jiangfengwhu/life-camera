package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build

/**
 * 实体插袋相册纸页与半透明 PP 透明塑料护膜 AGSL 实时材质着色器：
 * - [PAGE_SOURCE]：档案级米白无酸棉麻相册纸页，包含左侧装订书脊折痕暗槽、3 枚物理活页装订圆孔及其内壁阴影、
 *   右侧多页纸叠厚度层理、细微棉麻织纹与 0.018 TPDF 防色带抖动；
 * - [POCKET_SHEEN_SOURCE]：覆盖于 16 枚插袋之上的连续半透明 PP 塑料护膜斜向反光高光扫移，随陀螺仪与翻页角度实时流淌；
 * - 严格零屏幕偏导函数、严格 Premultiplied Alpha 输出，API 33 以下通过 [AgslRuntimeGuard] 安全回退。
 */
object PhysicalAlbumPageShader {

    const val PAGE_SOURCE: String = """
        uniform float2 uResolution;
        uniform float2 uTilt;
        uniform float uSpineShadow;

        float hash21(float2 p) {
            p = fract(p * float2(123.34, 456.21));
            p += dot(p, p + 45.32);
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

            // 1. 档案级米白无酸棉麻相册纸基底（#FAF6EE -> #EFE8DA）
            float3 paperLit = float3(0.9804, 0.9647, 0.9333);
            float3 paperMid = float3(0.9608, 0.9412, 0.9020);
            float3 paperShade = float3(0.9333, 0.9059, 0.8549);

            float diag = clamp(uv.x * 0.40 + uv.y * 0.60, 0.0, 1.0);
            float3 color = mix(paperLit, paperShade, smoothstep(0.0, 1.0, diag) * 0.85);

            // 2. 细腻棉麻纸张纤维编织纹理（横竖微交织 + 纸浆微起伏）
            float weaveH = sin(fragCoord.y * 1.45 + valueNoise(fragCoord * 0.06) * 2.2) * 0.5 + 0.5;
            float weaveV = sin(fragCoord.x * 1.45 + valueNoise(fragCoord * 0.06 + float2(13.7, 5.1)) * 2.2) * 0.5 + 0.5;
            float fiber = (valueNoise(fragCoord * 0.22) - 0.5) * 0.018 + (weaveH * weaveV - 0.25) * 0.010;
            color += float3(fiber, fiber * 0.96, fiber * 0.88);
            color = mix(color, paperMid, 0.16 * valueNoise(uv * 5.0));

            // 3. 左侧书脊折痕阴影与活页压痕沟（靠近左缘 0.0 .. 0.075）
            float spineDist = uv.x;
            float spineCrease = exp(-pow((spineDist - 0.044) / 0.011, 2.0));
            float spineHighlight = exp(-pow((spineDist - 0.056) / 0.008, 2.0));
            float spineAmbient = (1.0 - smoothstep(0.0, 0.10, spineDist)) * (0.14 + clamp(uSpineShadow, 0.0, 0.35) * 0.42);
            color *= (1.0 - spineAmbient - spineCrease * 0.11);
            color += float3(0.032, 0.028, 0.022) * spineHighlight;

            // 4. 左侧 3 枚物理活页装订圆孔凹槽（y = 0.20, 0.50, 0.80）
            float holeX = 0.023 * res.x;
            float holeR = clamp(res.x * 0.011, 2.5, 5.2);
            for (int idx = 0; idx < 3; idx++) {
                float hy = (0.20 + float(idx) * 0.30) * res.y;
                float2 dHole = fragCoord - float2(holeX, hy);
                float dist = length(dHole);
                float holeMask = 1.0 - smoothstep(holeR - 0.8, holeR + 0.6, dist);
                float holeRingShadow = smoothstep(holeR * 0.55, holeR * 1.15, dist) * (1.0 - smoothstep(holeR * 1.15, holeR * 1.85, dist));
                float holeRimCatch = clamp(dot(normalize(dHole + float2(0.001)), normalize(float2(0.55, 0.75))), 0.0, 1.0);
                // 孔洞内部桌面深影
                float3 holeInner = float3(0.76, 0.72, 0.65) - float3(0.08) * clamp(-dHole.y / max(holeR, 1.0), 0.0, 1.0);
                color = mix(color, holeInner, holeMask);
                color *= (1.0 - holeRingShadow * 0.14 * (1.0 - holeRimCatch));
                color += float3(0.045, 0.042, 0.036) * holeRingShadow * holeRimCatch;
            }

            // 5. 右侧多页叠纸边缘厚度层理（模拟真实厚实体相册内页叠加）
            float rightEdgePx = res.x - fragCoord.x;
            if (rightEdgePx < 8.0) {
                float stackT = 1.0 - clamp(rightEdgePx / 8.0, 0.0, 1.0);
                float sheetGrooves = sin(rightEdgePx * 2.8) * 0.5 + 0.5;
                float3 stackEdgeColor = mix(paperShade, float3(0.84, 0.80, 0.73), stackT * 0.75);
                stackEdgeColor -= float3(0.035) * (1.0 - sheetGrooves) * stackT;
                color = mix(color, stackEdgeColor, smoothstep(0.15, 0.85, stackT));
            }

            // 6. 顶部与左侧 1px 切纸亮边，底缘轻微压暗
            float topRim = 1.0 - smoothstep(0.0, 2.0, fragCoord.y);
            float botRim = 1.0 - smoothstep(0.0, 3.0, res.y - fragCoord.y);
            color += float3(0.040, 0.038, 0.034) * topRim;
            color *= (1.0 - 0.055 * botRim);

            // 柔光箱方向性漫反射微响应
            float tiltGrad = (uv.x - 0.5) * tilt.x * 0.024 + (uv.y - 0.5) * tilt.y * 0.020;
            color += float3(tiltGrad);

            // 7. 标准 0.018 TPDF 防色带抖动
            float tpdfA = hash21(floor(fragCoord) + float2(17.0, 41.0));
            float tpdfB = hash21(floor(fragCoord) + float2(67.0, 19.0));
            color += float3((tpdfA - tpdfB) * (0.018 * 0.28));

            float alpha = 1.0;
            float3 premulRgb = clamp(color, 0.0, 1.0) * alpha;
            return half4(half3(premulRgb), half(alpha));
        }
    """

    const val POCKET_SHEEN_SOURCE: String = """
        uniform float2 uResolution;
        uniform float2 uTilt;
        uniform float uTurnOffset;

        float hash21(float2 p) {
            p = fract(p * float2(123.34, 456.21));
            p += dot(p, p + 45.32);
            return fract(p.x * p.y);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(2.0, 2.0));
            float2 uv = fragCoord / res;
            float2 tilt = clamp(uTilt, float2(-1.0), float2(1.0));

            // 连续贯穿整页的透明 PP 塑料护膜斜向反光带（随手机倾角与翻页角度丝滑扫过）
            float sweepShift = tilt.x * 0.24 - tilt.y * 0.12 + clamp(uTurnOffset, -0.6, 0.6) * 0.45;
            float diag = uv.x * 0.72 + uv.y * 0.54 - 0.56 - sweepShift;

            float broadBand = exp(-pow(diag / 0.17, 2.0)) * 0.11;
            float crispBand = exp(-pow((diag - 0.055) / 0.042, 2.0)) * 0.13;
            float secondaryBand = exp(-pow((diag + 0.26) / 0.075, 2.0)) * 0.055;

            // 边缘轻柔收束，避免在纸页外缘出现生硬截断
            float edgeFadeX = smoothstep(0.0, 0.08, uv.x) * smoothstep(0.0, 0.08, 1.0 - uv.x);
            float edgeFadeY = smoothstep(0.0, 0.06, uv.y) * smoothstep(0.0, 0.06, 1.0 - uv.y);
            float sheenAlpha = clamp((broadBand + crispBand + secondaryBand) * edgeFadeX * edgeFadeY, 0.0, 0.24);

            // 标准 0.018 TPDF 极细抖动防低透明度阶梯色带
            float tpdfA = hash21(floor(fragCoord) + float2(29.0, 53.0));
            float tpdfB = hash21(floor(fragCoord) + float2(83.0, 31.0));
            float dither = (tpdfA - tpdfB) * (0.018 * 0.14);
            float outAlpha = clamp(sheenAlpha + dither * step(0.004, sheenAlpha), 0.0, 0.26);

            float3 sheenColor = float3(1.00, 0.994, 0.980);
            float3 premulRgb = sheenColor * outAlpha;
            return half4(half3(premulRgb), half(outAlpha));
        }
    """

    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        AgslRuntimeGuard.isAgslSupported(sdkInt)

    fun createPageShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(PAGE_SOURCE, sdkInt)

    fun createPocketSheenShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(POCKET_SHEEN_SOURCE, sdkInt)
}
