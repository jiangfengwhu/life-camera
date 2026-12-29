package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * AGSL 3D 滚花圆柱滚轮着色器（复用驱动顶部电光紫 10 齿横向滚轮 & 底右琥珀 12 齿竖向滚轮）：
 * - 实时计算圆柱表面角 `theta = asin(clamp(axis, -0.995, 0.995))` 与柱面余弦法线 `normalZ = cos(theta)`
 * - 可见半圆柱面跨度为 `π`，采用 `phase = (theta + uWheelAngleRad) * uRibCount * 2.0` 确保完整呈现 10 / 12 道锐利 CNC 铣槽棱齿
 * - 叠加锐化槽壁方向光、深槽自阴影、齿脊微高光、深井边缘 AO 与滚动活跃态环境微辉光
 */
object KnurledCylinderWheelShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uWheelAngleRad;
        uniform float uOrientation;   // 0.0 = 横向滚轮（顶部紫色）, 1.0 = 竖向滚轮（底右琥珀）
        uniform float uRibCount;      // 10.0（紫色）或 12.0（琥珀）
        uniform float uRecessDepth;   // 0.0..1.0 深井槽影强度
        uniform float uAmbientGlow;   // 0.0..1.0 环境辉光强度（如琥珀 0.36 -> 0.58）
        uniform float3 uColorRidge;   // 亮脊色
        uniform float3 uColorMid;     // 柱面中阶色
        uniform float3 uColorValley;  // 铣槽谷底暗色（如 #160066 / #C44D00）

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            // 根据 uOrientation 选择滚轮曲率主轴与横向轴
            float axis = (uOrientation < 0.5) ? (uv.x * 2.0 - 1.0) : (uv.y * 2.0 - 1.0);
            float crossAxis = (uOrientation < 0.5) ? (uv.y * 2.0 - 1.0) : (uv.x * 2.0 - 1.0);

            // 圆柱表面角 theta ∈ [-π/2, π/2] 与余弦法线
            float clampedAxis = clamp(axis, -0.995, 0.995);
            float theta = asin(clampedAxis);
            float normalZ = cos(theta);

            // 周期铣槽波形：半圆柱跨度 π 乘以 2.0 还原可见面 9–10 / 11–12 道完整 CNC 棱齿
            float phase = (theta + uWheelAngleRad) * uRibCount * 2.0;
            float ribWave = cos(phase);
            float ribSlope = -sin(phase);

            // 锐利 CNC 铣槽剖面：收紧槽壁过渡、压深槽谷并突出齿脊微高光
            float valleyMask = smoothstep(-0.18, 0.24, ribWave);
            float ridgePeak = smoothstep(0.58, 0.94, ribWave);
            float3 baseColor = mix(uColorValley, uColorMid, valleyMask);
            baseColor = mix(baseColor, uColorRidge, ridgePeak * (0.35 + 0.65 * normalZ));

            // 齿壁方向光（左上主光 + 滚轮柱面法线衰减）与锐利齿脊微高光
            float directionalWall = clamp(ribSlope * 0.68 + normalZ * 0.45, 0.0, 1.0) * valleyMask;
            float ridgeSpec = pow(clamp(ridgePeak * normalZ, 0.0, 1.0), 3.0);
            float spec = pow(clamp(normalZ * (0.45 + 0.55 * valleyMask), 0.0, 1.0), 8.0);
            float topLight = (uOrientation < 0.5)
                ? smoothstep(0.85, -0.85, crossAxis)
                : smoothstep(0.85, -0.85, axis);

            // 槽谷深度自阴影，消除模糊条纹感并增强精密金属/亚克力铣槽对比度
            float valleyShade = mix(0.52, 1.0, valleyMask);
            float3 litColor = baseColor * (0.36 + 0.64 * normalZ) * valleyShade;
            litColor += uColorRidge * (directionalWall * 0.26 + ridgeSpec * 0.34 + spec * 0.22) * normalZ;
            litColor += float3(1.0, 0.98, 0.95) * (ridgeSpec * 0.22 + spec * 0.14 * topLight);

            // 深井边缘 AO（沿滚轮曲率两端与两侧槽壁压暗，随 uRecessDepth 逐帧加深）
            float endAo = smoothstep(0.58, 1.0, abs(axis));
            float sideAo = smoothstep(0.76, 1.0, abs(crossAxis));
            float aoMask = clamp(endAo * 0.72 + sideAo * 0.46, 0.0, 0.90) * clamp(uRecessDepth, 0.0, 1.2);
            litColor *= (1.0 - aoMask * 0.78);

            // 滚动活跃态环境微辉光（从柱面中脊向槽壁柔和溢出）
            float glowBand = exp(-axis * axis * 2.4) * (0.42 + 0.58 * valleyMask);
            litColor += uColorRidge * (uAmbientGlow * 0.36 * glowBand);

            // 顶部 1px 柔和受光棱线
            float rimHighlight = smoothstep(-0.82, -0.98, crossAxis) * normalZ * 0.22;
            litColor += float3(1.0, 0.99, 0.96) * rimHighlight;

            return half4(half3(clamp(litColor, 0.0, 1.0)), half(1.0));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}
