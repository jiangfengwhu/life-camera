package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * AGSL 3D 滚花圆柱滚轮着色器（复用驱动顶部电光紫 10 齿横向滚轮 & 底右琥珀 12 齿竖向滚轮）：
 * - 实时计算圆柱表面角 `theta = asin(clamp(axis, -0.995, 0.995))` 与柱面余弦法线 `normalZ = cos(theta)`
 * - 周期铣槽 `cos((theta + uWheelAngleRad) * uRibCount)` 叠加齿壁方向光、深井边缘 AO 与滚动活跃态环境微辉光
 */
object KnurledCylinderWheelShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uWheelAngleRad;
        uniform float uOrientation;   // 0.0 = 横向滚轮（顶部紫色）, 1.0 = 竖向滚轮（底右琥珀）
        uniform float uRibCount;      // 10.0（紫色）或 12.0（琥珀）
        uniform float uRecessDepth;   // 0.0..1.0 深井槽影强度
        uniform float uAmbientGlow;   // 0.0..1.0 环境辉光强度（如琥珀 0.28 -> 0.48）
        uniform float3 uColorRidge;   // 亮脊色
        uniform float3 uColorMid;     // 柱面中阶色
        uniform float3 uColorValley;  // 铣槽谷底暗色

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            // 根据 uOrientation 选择滚轮曲率主轴与横向轴
            float axis = (uOrientation < 0.5) ? (uv.x * 2.0 - 1.0) : (uv.y * 2.0 - 1.0);
            float crossAxis = (uOrientation < 0.5) ? (uv.y * 2.0 - 1.0) : (uv.x * 2.0 - 1.0);

            // 圆柱表面角 theta 与余弦法线
            float clampedAxis = clamp(axis, -0.995, 0.995);
            float theta = asin(clampedAxis);
            float normalZ = cos(theta);

            // 周期铣槽波形（与滚轮旋转角 uWheelAngleRad 实时联动）
            float phase = (theta + uWheelAngleRad) * uRibCount;
            float ribWave = cos(phase);
            float ribSlope = -sin(phase);

            // 齿脊与齿谷平滑过渡（带CNC微倒角）
            float ridgeFactor = smoothstep(-0.55, 0.65, ribWave);
            float3 baseColor = mix(uColorValley, uColorMid, ridgeFactor);
            baseColor = mix(baseColor, uColorRidge, smoothstep(0.25, 0.96, ribWave) * normalZ);

            // 齿壁方向光（左上主光 + 滚轮柱面法线衰减）
            float directionalWall = clamp(ribSlope * 0.55 + normalZ * 0.65, 0.0, 1.0);
            float spec = pow(clamp(normalZ * (0.55 + 0.45 * ridgeFactor), 0.0, 1.0), 6.0);
            float topLight = (uOrientation < 0.5)
                ? smoothstep(0.85, -0.85, crossAxis)
                : smoothstep(0.85, -0.85, axis);

            float3 litColor = baseColor * (0.34 + 0.66 * normalZ);
            litColor += uColorRidge * (directionalWall * 0.24 + spec * 0.30) * normalZ;
            litColor += float3(1.0, 0.98, 0.95) * (spec * 0.16 * topLight);

            // 深井边缘 AO（沿滚轮曲率两端与两侧槽壁压暗，随 uRecessDepth 逐帧加深）
            float endAo = smoothstep(0.58, 1.0, abs(axis));
            float sideAo = smoothstep(0.76, 1.0, abs(crossAxis));
            float aoMask = clamp(endAo * 0.72 + sideAo * 0.46, 0.0, 0.90) * clamp(uRecessDepth, 0.0, 1.2);
            litColor *= (1.0 - aoMask * 0.78);

            // 滚动活跃态环境微辉光（从柱面中脊向槽壁柔和溢出）
            float glowBand = exp(-axis * axis * 2.4) * (0.45 + 0.55 * ridgeFactor);
            litColor += uColorRidge * (uAmbientGlow * 0.32 * glowBand);

            // 顶部 1px 柔和受光棱线
            float rimHighlight = smoothstep(-0.82, -0.98, crossAxis) * normalZ * 0.22;
            litColor += float3(1.0, 0.99, 0.96) * rimHighlight;

            return half4(half3(clamp(litColor, 0.0, 1.0)), half(1.0));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}
