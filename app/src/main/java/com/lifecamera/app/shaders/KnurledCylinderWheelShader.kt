package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * AGSL 3D 滚花圆柱滚轮着色器 v2（真实 3D 鼓形拱顶剪影 + 齿轮侧缘剪影 + 10 槽紫轮 / 12 齿琥珀轮）：
 * - 基于 `asin(clampedAxis)` 圆柱透视弧度映射与 `cos(theta)` 柱面法线，中央齿最宽、两端透视收窄
 * - 真实 3D 鼓形拱顶剪影（Barrel Crown，`cylZ = sqrt(1 - s²)`），告别扁平矩形轮廓
 * - 模式 0（顶部横向 10 槽电光紫罗兰滚轮）：圆头长条凹槽（Pill-Shaped Flutes）+ 上下光滑圆柱肩部 +
 *   右上主光照亮脊面（#1B0275 → #3F08A3 → #741ED5 → #AD5CFF 镜面高光）+ 顶部棚拍漫反射弧 + 深井压暗
 * - 模式 1（右下竖向 12 齿发光琥珀橙滚轮）：锐利梯形防滑滚花齿（Trapezoidal Cog Ribs）+
 *   左侧随 12 道棱齿真实起伏的机械齿轮锯齿剪影（Serrated Silhouette）+ 右侧光滑高光柱面及耀眼琥珀金边（#FFE847）+
 *   深焦糖橙槽谷（#C24200）
 * - 严禁 dFdx/dFdy，输出严格 Premultiplied Alpha
 */
object KnurledCylinderWheelShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uWheelAngleRad;
        uniform float uOrientation;   // 0.0 = 横向 10 槽紫轮, 1.0 = 竖向 12 齿琥珀轮
        uniform float uRibCount;      // 10.0（紫色）或 12.0（琥珀）
        uniform float uRecessDepth;   // 0.0..1.0 深井槽影强度
        uniform float uAmbientGlow;   // 0.0..1.0 环境辉光强度（琥珀 0.36 -> 0.58）
        uniform float3 uColorRidge;   // 亮脊色
        uniform float3 uColorMid;     // 柱面中阶色
        uniform float3 uColorValley;  // 铣槽谷底暗色

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            // 根据 uOrientation 选择滚轮曲率主轴与横向轴
            float axis = (uOrientation < 0.5) ? (uv.x * 2.0 - 1.0) : (uv.y * 2.0 - 1.0);
            float crossAxis = (uOrientation < 0.5) ? (uv.y * 2.0 - 1.0) : (uv.x * 2.0 - 1.0);

            // 圆柱表面角 theta ∈ [-π/2, π/2] 与柱面法线 cos(theta) / cylZ
            float clampedAxis = clamp(axis, -0.995, 0.995);
            float theta = asin(clampedAxis);
            float normalZ = cos(theta);
            float cylZ = sqrt(max(1.0 - clampedAxis * clampedAxis, 0.0));

            // 周期铣槽波形：半圆柱跨度 π 乘以 2.0 精确映射可见面 10 槽 / 12 齿
            float phase = (theta + uWheelAngleRad) * uRibCount * 2.0;
            float ribWave = cos(phase);
            float ribSlope = -sin(phase);

            // 主轴与横向轴按物理像素计算抗锯齿半宽（约 1.3 / uResolution），消除紫轮与琥珀轮外沿发虚模糊
            float pxAaX = 1.3 / max(res.x, 1.0);
            float pxAaY = 1.3 / max(res.y, 1.0);
            float aaAxis = clamp(((uOrientation < 0.5) ? pxAaX : pxAaY) * 2.0, 0.002, 0.032);
            float aaCross = clamp(((uOrientation < 0.5) ? pxAaY : pxAaX) * 2.0, 0.002, 0.032);
            float aaFlute = clamp(1.3 / max(min(res.x, res.y), 1.0) * 6.0, 0.025, 0.14);

            // 主轴两端真实圆柱边界物理像素级抗锯齿
            float axisEdgeAlpha = 1.0 - smoothstep(0.992 - aaAxis, 0.992 + aaAxis, abs(axis));

            float3 litColor = float3(0.0);
            float silhouetteAlpha = 1.0;

            if (uOrientation < 0.5) {
                // =================================================================
                // 模式 0：顶部横向 10 槽电光紫罗兰滚轮（Barrel Crown + Pill-Shaped Flutes）
                // =================================================================
                // 真实 3D 鼓形拱顶剪影：中央随 cylZ 向外饱满拱起，两端微微收窄入井
                float barrelCrownHalf = 0.855 + 0.125 * cylZ;
                float crossDist = abs(crossAxis) - barrelCrownHalf;
                float barrelAlpha = 1.0 - smoothstep(-aaCross, aaCross, crossDist);
                silhouetteAlpha = clamp(barrelAlpha * axisEdgeAlpha, 0.0, 1.0);
                if (silhouetteAlpha < 0.002) {
                    return half4(0.0, 0.0, 0.0, 0.0);
                }

                // 圆头长条凹槽（Pill-Shaped Flutes），上下端留出光滑圆柱肩部
                float fluteHalfLen = 0.66 * (0.88 + 0.12 * cylZ);
                float fluteCapY = max(abs(crossAxis) - fluteHalfLen, 0.0);
                // 槽周期内归一化局部坐标 [-0.5, 0.5]
                float localCycle = fract((phase / 6.2831853) + 0.5) - 0.5;
                float fluteHalfW = 0.23;
                float2 fluteVec = float2(max(abs(localCycle) - fluteHalfW * 0.55, 0.0) / max(fluteHalfW, 0.01), fluteCapY / 0.145);
                float fluteSdf = length(fluteVec);
                float fluteMask = 1.0 - smoothstep(0.88 - aaFlute, 0.88 + aaFlute, fluteSdf); // 1 = 凹槽内，0 = 光滑肩部/齿脊
                float ridgeMask = 1.0 - fluteMask;

                // 标杆电光紫罗兰色阶（左暗深靛蓝 -> 核心电光紫 -> 右亮电光紫罗兰脊面 -> 镜面高光）
                float3 deepIndigo   = mix(float3(0.106, 0.008, 0.459), uColorValley, 0.25); // #1B0275
                float3 coreViolet   = mix(float3(0.247, 0.031, 0.639), uColorMid, 0.30);    // #3F08A3
                float3 brightViolet = mix(float3(0.455, 0.118, 0.835), uColorRidge, 0.25);  // #741ED5
                float3 violetSpec   = float3(0.678, 0.361, 1.000);                          // #AD5CFF

                // 右上主光照亮脊面（右亮左暗柱面明暗 + 槽壁方向光）
                float rightKeyGrad = smoothstep(-0.85, 0.78, clampedAxis);
                float wallLit = clamp(ribSlope * 0.65 + 0.45, 0.0, 1.0);
                float ridgePeak = smoothstep(0.32, 0.92, ribWave) * ridgeMask;

                float3 bodyTone = mix(deepIndigo, coreViolet, clamp(0.22 + 0.58 * normalZ + 0.24 * rightKeyGrad, 0.0, 1.0));
                bodyTone = mix(bodyTone, brightViolet, clamp(ridgeMask * (0.28 + 0.62 * rightKeyGrad) * normalZ, 0.0, 1.0));

                // 圆头凹槽内部深邃谷底与槽壁反光
                float3 fluteTone = mix(deepIndigo * 0.62, coreViolet * 0.86, wallLit * normalZ);
                litColor = mix(bodyTone, fluteTone, fluteMask * 0.90);

                // 右上主光脊面镜面高光（#AD5CFF）
                float ridgeSpec = pow(clamp(ridgePeak * normalZ * (0.45 + 0.55 * rightKeyGrad), 0.0, 1.0), 3.2);
                litColor = mix(litColor, violetSpec, clamp(ridgeSpec * 0.68, 0.0, 0.78));

                // 顶部微弱棚拍漫反射弧（光滑圆柱肩部柔光）
                float shoulderArc = smoothstep(-0.35, -0.92, crossAxis) * normalZ * (0.45 + 0.55 * ridgeMask);
                litColor += float3(0.86, 0.76, 1.00) * (shoulderArc * 0.22);

                // 活跃滚动环境微辉光
                float glowBand = exp(-axis * axis * 2.2) * (0.45 + 0.55 * ridgeMask);
                litColor += brightViolet * (uAmbientGlow * 0.34 * glowBand);

                // 极边缘压暗融入 CNC 深井
                float endAo = smoothstep(0.54, 1.0, abs(axis));
                float sideAo = smoothstep(0.76, 1.0, abs(crossAxis) / max(barrelCrownHalf, 0.1));
                float aoMask = clamp(endAo * 0.78 + sideAo * 0.42, 0.0, 0.92) * clamp(uRecessDepth, 0.0, 1.2);
                litColor *= (1.0 - aoMask * 0.80);
            } else {
                // =================================================================
                // 模式 1：右下竖向 12 齿发光琥珀橙滚轮（Trapezoidal Cog Ribs + Serrated Silhouette + Gold Rim）
                // =================================================================
                // 锐利梯形防滑滚花齿波形（Trapezoidal Cog Ribs）
                float trapRib = clamp(ribWave * 2.15 + 0.12, -1.0, 1.0);
                float ribHeight = trapRib * 0.5 + 0.5; // 0 = 谷底，1 = 齿顶平台

                // 真实 3D 鼓形轮廓 + 左侧随 12 道棱齿真实起伏的机械齿轮锯齿剪影（Serrated Silhouette）
                float rightEdge = 0.84 + 0.13 * cylZ;
                float serrationAmp = 0.135 * (0.35 + 0.65 * cylZ);
                float leftEdge = -(0.72 + 0.11 * cylZ + serrationAmp * ribHeight);

                float rightAlpha = 1.0 - smoothstep(rightEdge - aaCross, rightEdge + aaCross, crossAxis);
                float leftAlpha = smoothstep(leftEdge - aaCross, leftEdge + aaCross, crossAxis);
                silhouetteAlpha = clamp(rightAlpha * leftAlpha * axisEdgeAlpha, 0.0, 1.0);
                if (silhouetteAlpha < 0.002) {
                    return half4(0.0, 0.0, 0.0, 0.0);
                }

                // 琥珀橙色阶：深焦糖橙槽谷 (#C24200) -> 发光琥珀中阶 -> 耀眼琥珀金边 (#FFE847)
                float3 caramelValley = mix(float3(0.761, 0.259, 0.000), uColorValley, 0.25); // #C24200
                float3 amberMid      = mix(float3(0.996, 0.640, 0.020), uColorMid, 0.35);
                float3 amberRidge    = mix(float3(1.000, 0.745, 0.055), uColorRidge, 0.30);
                float3 goldRim       = float3(1.000, 0.910, 0.278);                          // #FFE847

                // 右侧光滑高光柱面过渡（crossAxis 越靠右越平滑，越靠左梯形齿槽越深）
                float smoothFlankMask = smoothstep(0.18, 0.78, crossAxis);
                float effectiveRib = mix(ribHeight, 0.78, smoothFlankMask * 0.78);
                float valleyMask = smoothstep(0.16, 0.62, effectiveRib);
                float ridgePeak = smoothstep(0.70, 0.96, effectiveRib);

                float3 baseCol = mix(caramelValley, amberMid, valleyMask);
                baseCol = mix(baseCol, amberRidge, ridgePeak * (0.42 + 0.58 * normalZ));

                // 齿壁方向光与内部发光透射
                float wallLit = clamp(-ribSlope * 0.65 + 0.48, 0.0, 1.0) * (1.0 - smoothFlankMask * 0.6);
                litColor = baseCol * (0.44 + 0.56 * normalZ);
                litColor += amberRidge * (wallLit * 0.26 * normalZ);

                // 右侧光滑柱面爆发耀眼琥珀金边（#FFE847）
                float rightRimBand = smoothstep(rightEdge - 0.34, rightEdge - 0.05, crossAxis) *
                    (0.42 + 0.58 * normalZ);
                float goldSpec = pow(clamp(rightRimBand, 0.0, 1.0), 1.65);
                litColor = mix(litColor, goldRim, clamp(goldSpec * 0.88, 0.0, 0.94));

                // 齿顶微暖高光与活跃态暖橙自发光增强
                float glowBand = exp(-axis * axis * 2.0) * (0.48 + 0.52 * valleyMask);
                litColor += goldRim * (ridgePeak * normalZ * 0.24);
                litColor += float3(1.000, 0.600, 0.060) * (uAmbientGlow * 0.42 * glowBand);

                // 左侧锯齿边缘略压暗增强 3D 体积感 + 上下端入井 AO
                float endAo = smoothstep(0.58, 1.0, abs(axis));
                float leftDepthShade = smoothstep(-0.32, leftEdge, crossAxis) * 0.34;
                float aoMask = clamp(endAo * 0.74 + leftDepthShade, 0.0, 0.88) * clamp(uRecessDepth, 0.0, 1.2);
                litColor *= (1.0 - aoMask * 0.72);
            }

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = clamp(litColor, 0.0, 1.0) * silhouetteAlpha;
            return half4(half3(premulRgb), half(silhouetteAlpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}
