package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language

/**
 * AGSL 3D 滚花圆柱滚轮物理 PBR 着色器 v3（Android 13+，`minSdk = 33`）：
 * - 向 `(Not Boring) Camera` 原片、`ambientCG` 各向异性车削滚花金属与 Google Filament GGX 各向异性微表面标杆学习；
 * - 基于 `asin(clampedAxis)` 圆柱透视弧度映射与 `cos(theta)` 柱面法线，齿距随圆柱弧面真实透视收窄；
 * - 升级滚花齿面为**三段式 CNC 铣削梯形截面法线**（齿顶微平台 + 左右 45° 斜切棱面 + 齿谷微暗缝），与圆柱曲面切空间合成；
 * - 引入 **Google Filament GGX 各向异性高光（`ggxAnisotropic`）**、齿脊轴向微拉丝纹理（`brushedMicroGrain`）与陀螺仪微倾主光（`uTilt`）；
 * - 强化滚轮两端插入 CNC 槽口的**深邃接触环境光遮蔽（`slotContactAO`）**与齿间次表面微漫反射，令电光紫/琥珀橙暗部温润饱和不发灰；
 * - 保留 `0.018` OLED 暗部三角形抖动防色带、零屏幕空间偏导、严格 Premultiplied Alpha 与 API 33 以下安全回退。
 */
object KnurledCylinderWheelShader {

    const val OLED_DITHER_AMPLITUDE: Float = 0.018f
    const val MIN_AGSL_SDK_INT: Int = 33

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
        uniform float2 uTilt;         // -1.0..1.0 陀螺仪微倾角（驱动方向主光偏转）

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

        // Google Filament GGX 各向异性微表面高光（D_GGX_Anisotropic * V_SmithGGXCorrelated_Anisotropic * F_Schlick）
        float3 ggxAnisotropic(
            float3 N,
            float3 T,
            float3 B,
            float3 V,
            float3 L,
            float roughT,
            float roughB,
            float3 F0
        ) {
            float3 H = normalize(L + V);
            float NoH = max(dot(N, H), 0.0);
            float NoV = max(dot(N, V), 0.001);
            float NoL = max(dot(N, L), 0.0);
            float VoH = max(dot(V, H), 0.0);
            float ToH = dot(T, H);
            float BoH = dot(B, H);

            float at = clamp(roughT * roughT, 0.018, 0.96);
            float ab = clamp(roughB * roughB, 0.018, 0.96);
            float a2 = at * ab;

            float3 v = float3(ab * ToH, at * BoH, a2 * NoH);
            float v2 = max(dot(v, v), 0.0001);
            float w2 = a2 / v2;
            float D = a2 * w2 * w2 * 0.31830989;

            float lambdaV = NoL * length(float3(at * dot(T, V), ab * dot(B, V), NoV));
            float lambdaL = NoV * length(float3(at * dot(T, L), ab * dot(B, L), NoL));
            float Vterm = 0.5 / max(lambdaV + lambdaL, 0.001);

            float om = clamp(1.0 - VoH, 0.0, 1.0);
            float pow5 = om * om * om * om * om;
            float3 F = F0 + (float3(1.0) - F0) * pow5;

            return D * Vterm * F * NoL;
        }

        // 三段式 CNC 铣削梯形截面解析斜率与谷底微暗缝（齿顶微平台 + 左右斜切棱面 + 齿谷微暗缝）
        float2 computeTrapezoidProfile(float localCycle, float flatHalf, float bevelOuter) {
            float ac = abs(localCycle);
            float sgn = (localCycle >= 0.0) ? 1.0 : -1.0;
            // 段 1：齿顶微平台（斜率 0）；段 2：左右 45° 斜切棱面；段 3：齿谷微暗缝
            float bevelMask = smoothstep(flatHalf - 0.03, flatHalf + 0.03, ac) *
                (1.0 - smoothstep(bevelOuter - 0.03, bevelOuter + 0.03, ac));
            float slope = -sgn * bevelMask * 0.88;
            float crevice = smoothstep(bevelOuter - 0.02, 0.48, ac);
            return float2(slope, crevice);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float2 tilt = clamp(uTilt, float2(-1.0, -1.0), float2(1.0, 1.0));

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
            float localCycle = fract((phase / 6.2831853) + 0.5) - 0.5;

            // 主轴与横向轴按物理像素计算抗锯齿半宽（约 1.3 / uResolution），消除紫轮与琥珀轮外沿发虚模糊
            float pxAaX = 1.3 / max(res.x, 1.0);
            float pxAaY = 1.3 / max(res.y, 1.0);
            float aaAxis = clamp(((uOrientation < 0.5) ? pxAaX : pxAaY) * 2.0, 0.002, 0.032);
            float aaCross = clamp(((uOrientation < 0.5) ? pxAaY : pxAaX) * 2.0, 0.002, 0.032);
            float aaFlute = clamp(1.3 / max(min(res.x, res.y), 1.0) * 6.0, 0.025, 0.14);

            // 主轴两端真实圆柱边界物理像素级抗锯齿
            float axisEdgeAlpha = 1.0 - smoothstep(0.992 - aaAxis, 0.992 + aaAxis, abs(axis));

            // 圆柱曲面切空间正交基（cylN 法线, cylT 沿圆周切线, cylB 沿滚轮轴线副切线）
            float3 cylN = normalize(float3(sin(theta), crossAxis * 0.16, max(normalZ, 0.08)));
            float3 cylT = normalize(float3(normalZ, 0.0, -sin(theta)));
            float3 cylB = normalize(cross(cylN, cylT));

            // 陀螺仪微倾驱动方向主光与视线（在滚轮局部切空间坐标下）
            float tiltAxis = (uOrientation < 0.5) ? tilt.x : tilt.y;
            float tiltCross = (uOrientation < 0.5) ? tilt.y : tilt.x;
            float3 viewDir = normalize(float3(tiltAxis * 0.12, tiltCross * 0.12, 1.0));

            // 滚花齿脊轴向微拉丝纹理（brushedMicroGrain）：沿齿脊高频拉伸 + 细微车削起伏
            float2 brushCoord = float2((theta + uWheelAngleRad) * uRibCount * 14.0, crossAxis * 6.5);
            float fineBrush = valueNoise(brushCoord * float2(1.0, 0.35)) - 0.5;
            float microStriation = sin((theta + uWheelAngleRad) * 190.0 + crossAxis * 6.0) * 0.5;
            float brushedMicroGrain = fineBrush * 0.68 + microStriation * 0.32;

            float3 litColor = float3(0.0);
            float silhouetteAlpha = 1.0;

            if (uOrientation < 0.5) {
                // =================================================================
                // 模式 0：顶部横向 10 槽电光紫罗兰滚轮（Barrel Crown + Pill-Shaped Flutes + Filament GGX Aniso）
                // =================================================================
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
                float fluteHalfW = 0.23;
                float2 fluteVec = float2(max(abs(localCycle) - fluteHalfW * 0.55, 0.0) / max(fluteHalfW, 0.01), fluteCapY / 0.145);
                float fluteSdf = length(fluteVec);
                float fluteMask = 1.0 - smoothstep(0.88 - aaFlute, 0.88 + aaFlute, fluteSdf); // 1 = 凹槽内，0 = 光滑肩部/齿脊
                float ridgeMask = 1.0 - fluteMask;

                // 三段式 CNC 铣削梯形截面法线与圆柱曲面法线切空间合成
                float2 trapProf = computeTrapezoidProfile(localCycle, 0.15, 0.33);
                float facetSlope = trapProf.x * (0.35 + 0.65 * fluteMask);
                float creviceMask = trapProf.y * fluteMask;
                float3 milledNormal = normalize(cylN + cylT * (facetSlope + brushedMicroGrain * 0.055) + cylB * (crossAxis * 0.14));

                // 右上主光（随陀螺仪微倾偏转）与左下冷紫补光
                float3 keyLight = normalize(float3(0.46 + tiltAxis * 0.24, -0.58 + tiltCross * 0.18, 0.68));
                float3 fillLight = normalize(float3(-0.62, 0.35, 0.52));
                float ndotl = max(dot(milledNormal, keyLight), 0.0);
                float wrapDiffuse = clamp((dot(milledNormal, keyLight) + 0.36) / 1.36, 0.0, 1.0);
                float fillNdotl = max(dot(milledNormal, fillLight), 0.0);

                // 标杆电光紫罗兰色阶（左暗深靛蓝 -> 核心电光紫 -> 右亮电光紫罗兰脊面 -> 镜面高光）
                float3 deepIndigo   = mix(float3(0.106, 0.008, 0.459), uColorValley, 0.25); // #1B0275
                float3 coreViolet   = mix(float3(0.247, 0.031, 0.639), uColorMid, 0.30);    // #3F08A3
                float3 brightViolet = mix(float3(0.455, 0.118, 0.835), uColorRidge, 0.25);  // #741ED5
                float3 violetSpec   = float3(0.750, 0.470, 1.000);                          // 电光紫镜面高光

                float rightKeyGrad = smoothstep(-0.85, 0.78, clampedAxis);
                float wallLit = clamp(ribSlope * 0.65 + 0.45, 0.0, 1.0);

                float3 bodyTone = mix(deepIndigo, coreViolet, clamp(0.20 + 0.56 * wrapDiffuse + 0.24 * rightKeyGrad, 0.0, 1.0));
                bodyTone = mix(bodyTone, brightViolet, clamp(ridgeMask * (0.24 + 0.62 * ndotl) * normalZ, 0.0, 1.0));

                // 圆头凹槽内部深邃谷底、槽壁反光与齿间次表面微漫反射（暗部透出饱和电紫不发灰）
                float3 fluteTone = mix(deepIndigo * 0.56, coreViolet * 0.88, wallLit * normalZ);
                fluteTone *= (1.0 - creviceMask * 0.28);
                litColor = mix(bodyTone, fluteTone, fluteMask * 0.88);
                litColor += coreViolet * (fillNdotl * 0.18 + (1.0 - ndotl) * 0.12 * normalZ);

                // Google Filament GGX 各向异性微拉丝高光（沿齿脊拉长高光带）
                float roughT = clamp(0.20 + 0.06 * fluteMask + brushedMicroGrain * 0.04, 0.12, 0.48);
                float roughB = clamp(0.48 + 0.10 * fluteMask, 0.28, 0.72);
                float3 f0Violet = mix(float3(0.32, 0.18, 0.52), float3(0.62, 0.42, 0.86), ridgeMask);
                float3 anisoSpec = ggxAnisotropic(milledNormal, cylT, cylB, viewDir, keyLight, roughT, roughB, f0Violet);
                litColor += anisoSpec * violetSpec * (0.85 + 0.35 * ridgeMask);

                // 微拉丝表面反照率扰动
                litColor *= (1.0 + brushedMicroGrain * 0.055 * (0.4 + 0.6 * ridgeMask));

                // 顶部棚拍漫反射弧（光滑圆柱肩部柔光）
                float shoulderArc = smoothstep(-0.35, -0.92, crossAxis) * normalZ * (0.45 + 0.55 * ridgeMask);
                litColor += float3(0.86, 0.76, 1.00) * (shoulderArc * 0.20);

                // 活跃滚动环境微辉光
                float glowBand = exp(-axis * axis * 2.2) * (0.45 + 0.55 * ridgeMask);
                litColor += brightViolet * (uAmbientGlow * 0.34 * glowBand);

                // 深邃 CNC 槽口接触环境光遮蔽（slotContactAO）
                float endSlot = smoothstep(0.50, 0.99, abs(axis));
                float deepEndPinch = pow(smoothstep(0.76, 1.0, abs(axis)), 1.6);
                float sideSlot = smoothstep(0.74, 1.0, abs(crossAxis) / max(barrelCrownHalf, 0.1));
                float slotContactAO = clamp(endSlot * 0.74 + deepEndPinch * 0.26 + sideSlot * 0.44, 0.0, 0.95) * clamp(uRecessDepth, 0.0, 1.2);
                litColor = mix(litColor, deepIndigo * 0.16, slotContactAO * 0.86);
            } else {
                // =================================================================
                // 模式 1：右下竖向 12 齿发光琥珀橙滚轮（Trapezoidal Cog Ribs + Serrated Silhouette + Filament GGX Aniso）
                // =================================================================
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

                // 右侧光滑高光柱面过渡（crossAxis 越靠右越平滑，越靠左梯形齿槽越深）
                float smoothFlankMask = smoothstep(0.18, 0.78, crossAxis);
                float effectiveRib = mix(ribHeight, 0.78, smoothFlankMask * 0.78);
                float valleyMask = smoothstep(0.16, 0.62, effectiveRib);
                float ridgePeak = smoothstep(0.70, 0.96, effectiveRib);

                // 三段式 CNC 铣削梯形截面法线与圆柱曲面法线切空间合成
                float2 trapProf = computeTrapezoidProfile(localCycle, 0.16, 0.34);
                float facetSlope = trapProf.x * (1.0 - smoothFlankMask * 0.68);
                float creviceMask = trapProf.y * (1.0 - smoothFlankMask * 0.72);
                float3 milledNormal = normalize(cylN + cylT * (facetSlope + brushedMicroGrain * 0.05) + cylB * (crossAxis * 0.22));

                // 方向主光（右侧掠射照亮琥珀金边，随陀螺仪微倾偏转）
                float3 keyLight = normalize(float3(-0.34 + tiltAxis * 0.22, 0.62 + tiltCross * 0.22, 0.68));
                float ndotl = max(dot(milledNormal, keyLight), 0.0);
                float wrapDiffuse = clamp((dot(milledNormal, keyLight) + 0.42) / 1.42, 0.0, 1.0);

                // 琥珀橙色阶：深焦糖橙槽谷 (#C24200) -> 发光琥珀中阶 -> 耀眼琥珀金边 (#FFE847)
                float3 caramelValley = mix(float3(0.761, 0.259, 0.000), uColorValley, 0.25); // #C24200
                float3 amberMid      = mix(float3(0.996, 0.640, 0.020), uColorMid, 0.35);
                float3 amberRidge    = mix(float3(1.000, 0.745, 0.055), uColorRidge, 0.30);
                float3 goldRim       = float3(1.000, 0.910, 0.278);                          // #FFE847

                float3 baseCol = mix(caramelValley, amberMid, valleyMask);
                baseCol = mix(baseCol, amberRidge, ridgePeak * (0.40 + 0.60 * normalZ));

                // 齿壁方向光与齿间暖琥珀次表面微漫反射（确保暗部温润饱和不发脏）
                float wallLit = clamp(-ribSlope * 0.65 + 0.48, 0.0, 1.0) * (1.0 - smoothFlankMask * 0.6);
                litColor = baseCol * (0.42 + 0.58 * wrapDiffuse * normalZ);
                litColor *= (1.0 - creviceMask * 0.22);
                litColor += amberRidge * (wallLit * 0.22 * normalZ);
                litColor += caramelValley * ((1.0 - ndotl) * 0.26 * normalZ);

                // Google Filament GGX 各向异性微拉丝高光（沿琥珀滚花齿脊滑过）
                float roughT = clamp(0.18 + 0.08 * (1.0 - ridgePeak) + brushedMicroGrain * 0.04, 0.12, 0.45);
                float roughB = clamp(0.46 + 0.08 * (1.0 - smoothFlankMask), 0.24, 0.68);
                float3 f0Amber = mix(float3(0.58, 0.34, 0.08), float3(0.95, 0.76, 0.28), ridgePeak);
                float3 anisoSpec = ggxAnisotropic(milledNormal, cylT, cylB, viewDir, keyLight, roughT, roughB, f0Amber);
                litColor += anisoSpec * goldRim * 0.92;

                // 微拉丝表面反照率扰动
                litColor *= (1.0 + brushedMicroGrain * 0.048 * (0.35 + 0.65 * ridgePeak));

                // 右侧光滑柱面爆发耀眼琥珀金边（#FFE847）
                float rightRimBand = smoothstep(rightEdge - 0.34, rightEdge - 0.05, crossAxis) *
                    (0.42 + 0.58 * normalZ);
                float goldSpec = pow(clamp(rightRimBand, 0.0, 1.0), 1.65);
                litColor = mix(litColor, goldRim, clamp(goldSpec * 0.86, 0.0, 0.94));

                // 齿顶微暖高光与活跃态暖橙自发光增强
                float glowBand = exp(-axis * axis * 2.0) * (0.48 + 0.52 * valleyMask);
                litColor += goldRim * (ridgePeak * normalZ * 0.20);
                litColor += float3(1.000, 0.600, 0.060) * (uAmbientGlow * 0.42 * glowBand);

                // 左侧锯齿边缘略压暗增强 3D 体积感 + 上下端深邃入井接触 AO（slotContactAO）
                float endSlot = smoothstep(0.54, 0.99, abs(axis));
                float deepEndPinch = pow(smoothstep(0.78, 1.0, abs(axis)), 1.6);
                float leftDepthShade = smoothstep(-0.32, leftEdge, crossAxis) * 0.34;
                float slotContactAO = clamp(endSlot * 0.72 + deepEndPinch * 0.24 + leftDepthShade, 0.0, 0.92) * clamp(uRecessDepth, 0.0, 1.2);
                litColor = mix(litColor, caramelValley * 0.22, slotContactAO * 0.78);
            }

            // 0.018 OLED 暗部三角形抖动防色带
            float n1 = hash21(floor(fragCoord) + float2(13.0, 29.0));
            float n2 = hash21(floor(fragCoord) + float2(47.0, 19.0));
            float dither = (n1 - n2) * (0.018 * 0.25);
            litColor = clamp(litColor + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = clamp(litColor, 0.0, 1.0) * silhouetteAlpha;
            return half4(half3(premulRgb), half(silhouetteAlpha));
        }
    """

    /**
     * 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。
     */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= MIN_AGSL_SDK_INT

    /**
     * 构造 3D 滚花圆柱滚轮 `RuntimeShader`。
     */
    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /**
     * API 33 以下安全回退构造入口：不支持时返回 `null` 由调用方优雅回退至 Canvas 渐变滚轮。
     */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? {
        if (!isAgslSupported(sdkInt)) return null
        return runCatching { RuntimeShader(SOURCE) }.getOrNull()
    }
}
