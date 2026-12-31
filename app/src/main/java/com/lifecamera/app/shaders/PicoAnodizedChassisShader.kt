package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language

/**
 * Pico Cam 物理 PBR 实体机身与 3D 球冠微件 AGSL 着色器套件（Android 13+，`minSdk = 33`）：
 * - 向 Teenage Engineering / Leica 工业级缎面朱红壳体与 Google Filament Clearcoat/Subsurface PBR 标杆学习；
 * - [CHASSIS_SOURCE]：纯正朱红基底（#EA2823）+ 高频微米级哑光细珠喷砂颗粒（`microBeadGrain`）+
 *   左上柔光主灯与陀螺仪倾角（`uTiltX`, `uTiltY`）驱动的弧面光影衰减 + 四周外壳微倒角捕光（`bevelRimLight`）+
 *   底部暗梅黑即影托盘衔接槽物理接触暗影（`seamAO`）+ `0.018` OLED 三角形抖动防色带；
 * - [DOME_BUTTON_SOURCE]：精确解析半球面 3D 法线（`domeNormal`），支持
 *   `buttonKind = 0`（橘橙釉面球冠快门：GGX Clearcoat 清漆镜面高光 + `subsurfaceRim` 次表面暖光边缘透射 + 按压下沉）与
 *   `buttonKind = 1`（橄榄透光亚克力闪光灯：`acrylicCaustic` 内部折射焦散 + 开启态中心暖金灯丝辉光）；
 * - 严格遵守零屏幕空间偏导、Premultiplied Alpha 与 API 33 以下安全回退。
 */
object PicoAnodizedChassisShader {

    const val BUTTON_KIND_SHUTTER: Float = 0f
    const val BUTTON_KIND_FLASH: Float = 1f
    const val OLED_DITHER_AMPLITUDE: Float = 0.018f
    const val MIN_AGSL_SDK_INT: Int = 33

    @Language("AGSL")
    const val CHASSIS_SOURCE: String = """
        uniform float2 uResolution;
        uniform float uTiltX;        // -1.0..1.0 陀螺仪水平倾角
        uniform float uTiltY;        // -1.0..1.0 陀螺仪垂直倾角
        uniform float uCornerRadius; // 底部圆角半径（像素）
        uniform float uBodyHeight;   // 当前可见朱红机身高度（像素）
        uniform float uFinishAlpha;  // 0.0..1.0 朱红缎面壳层显影权重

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

        // 解析顶部圆角机身距离场（顶边双圆角，底边直切贴合导航栏安全区）
        float sdTopRoundedChassis(float2 p, float2 b, float r) {
            float useR = (p.y < 0.0) ? r : 0.0;
            float2 q = abs(p) - b + float2(useR);
            return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - useR;
        }

        half4 main(float2 fragCoord) {
            float finishAlpha = clamp(uFinishAlpha, 0.0, 1.0);
            if (finishAlpha < 0.002) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            float2 res = max(uResolution, float2(1.0, 1.0));
            float bodyH = clamp(uBodyHeight > 1.0 ? uBodyHeight : res.y, 1.0, res.y);
            float bodyTop = res.y - bodyH;
            if (fragCoord.y < bodyTop - 2.0) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            float localY = fragCoord.y - bodyTop;
            float2 uv = float2(fragCoord.x / res.x, clamp(localY / bodyH, 0.0, 1.0));
            float2 tilt = clamp(float2(uTiltX, uTiltY), float2(-1.0, -1.0), float2(1.0, 1.0));

            // 1. 纯正朱红基底（#EA2823）与缎面弧面光影衰减
            float3 vermilionCore   = float3(0.918, 0.157, 0.137); // #EA2823
            float3 vermilionTopLit = float3(0.976, 0.220, 0.184); // #F9382F
            float3 vermilionDeep   = float3(0.718, 0.114, 0.102); // #B71D1A

            // 左上柔光主灯 + 陀螺仪微倾角驱动的弧面漫反射衰减
            float2 keyCenter = float2(0.32 + tilt.x * 0.16, 0.16 + tilt.y * 0.10);
            float2 keyDelta = (uv - keyCenter) * float2(1.08, 0.88);
            float keyFalloff = exp(-dot(keyDelta, keyDelta) * 1.95);

            // 顶部弧肩受光过渡至底部自然曲率收暗
            float3 baseCol = mix(vermilionTopLit, vermilionCore, smoothstep(0.0, 0.42, uv.y));
            baseCol = mix(baseCol, vermilionDeep, smoothstep(0.68, 1.0, uv.y) * 0.42);
            baseCol += float3(0.068, 0.036, 0.026) * keyFalloff;

            // 陀螺仪驱动的细腻缎面微扫光呼吸
            float2 centeredUv = uv - float2(0.5, 0.45);
            float satinSweep = clamp(dot(centeredUv, normalize(float2(-0.45 + tilt.x * 0.5, -0.78 + tilt.y * 0.4))) * 0.065, -0.035, 0.045);
            baseCol *= (1.0 + satinSweep);

            // 2. 高频微米级哑光细珠喷砂颗粒（microBeadGrain）
            float fineBead = hash21(floor(fragCoord * 0.96) + float2(7.3, 19.1)) - 0.5;
            float medBead = valueNoise(fragCoord * 0.22) - 0.5;
            float microBeadGrain = (fineBead * 0.62 + medBead * 0.38) * 0.032;
            baseCol += float3(microBeadGrain, microBeadGrain * 0.72, microBeadGrain * 0.68);

            // 3. 四周外壳微倒角捕光（bevelRimLight）
            float2 boxHalf = float2(res.x * 0.5, bodyH * 0.5);
            float2 p = float2(fragCoord.x - boxHalf.x, localY - boxHalf.y);
            float cornerR = clamp(uCornerRadius, 0.0, min(boxHalf.x, boxHalf.y));
            float distEdge = -sdTopRoundedChassis(p, boxHalf, cornerR);

            // 解析外缘微倒角窄带（0..6px 宽）
            float outerBevelBand = exp(-max(distEdge - 1.2, 0.0) / 3.2) * smoothstep(-0.5, 1.0, distEdge);
            float topEdgeWeight = smoothstep(0.22, 0.0, uv.y);
            float leftEdgeWeight = smoothstep(0.12, 0.0, uv.x);
            float topRimCurve = smoothstep(0.26, 0.02, uv.y) * smoothstep(0.0, 4.5, distEdge) * (1.0 - smoothstep(1.5, 6.5, distEdge));

            float tiltRimBoost = clamp(1.0 - tilt.x * 0.18 - tilt.y * 0.14, 0.72, 1.28);
            float bevelRimLight = (outerBevelBand * (0.28 + 0.58 * topEdgeWeight + 0.35 * leftEdgeWeight) + topRimCurve * 0.45) * tiltRimBoost;
            baseCol += float3(1.000, 0.855, 0.790) * (bevelRimLight * 0.24);

            // 4. 顶部边缘暗梅黑衔接微接触暗影（seamAO）
            float topDist = max(localY, 0.0);
            float trayLipGrad = exp(-topDist / 16.0);
            float traySlotBand = exp(-max(topDist - 2.0, 0.0) / 4.2);
            float horizontalTrayMask = smoothstep(0.04, 0.18, uv.x) * smoothstep(0.96, 0.82, uv.x);
            float seamAO = clamp(trayLipGrad * 0.16 + traySlotBand * 0.22 * (0.55 + 0.45 * horizontalTrayMask), 0.0, 0.38);
            float3 plumDarkShadow = float3(0.176, 0.110, 0.153); // #2D1C27 暗梅黑接触影色相
            baseCol = mix(baseCol, plumDarkShadow, seamAO * 0.52);

            // 左右外缘柔和曲率收光（避免边缘平直发硬）
            float sideCurvature = smoothstep(0.38, 0.50, abs(uv.x - 0.5));
            baseCol *= (1.0 - sideCurvature * 0.09);

            // 5. 0.018 OLED 三角形抖动防色带
            float n1 = hash21(floor(fragCoord) + float2(11.0, 29.0));
            float n2 = hash21(floor(fragCoord) + float2(53.0, 17.0));
            float dither = (n1 - n2) * (0.018 * 0.25);
            baseCol = clamp(baseCol + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float outAlpha = finishAlpha;
            float3 premulRgb = baseCol * outAlpha;
            return half4(half3(clamp(premulRgb, 0.0, 1.0)), half(outAlpha));
        }
    """

    @Language("AGSL")
    const val DOME_BUTTON_SOURCE: String = """
        uniform float2 uResolution;
        uniform float uButtonKind;     // 0.0 = 橘橙釉面球冠快门, 1.0 = 橄榄透光亚克力闪光灯
        uniform float uPressed;        // 0.0..1.0 按压深度
        uniform float uActive;         // 0.0..1.0 闪光灯开启态
        uniform float uPulse;          // 0.0..1.0 快门暖白频闪核心 / 闪光灯放电冷却脉冲
        uniform float uChargePulse;    // 0.0..1.0 橄榄亚克力闪光灯电容充能暖光微脉冲
        uniform float2 uSpecularShift; // 快门压感驱动的球冠清漆镜面高光偏移
        uniform float uTiltX;          // -1.0..1.0 陀螺仪水平倾角
        uniform float uTiltY;          // -1.0..1.0 陀螺仪垂直倾角

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        // Google Filament GGX 微表面高光模型（D_GGX * V_SmithGGX * F_Schlick）
        float3 ggxSpecular(float3 N, float3 V, float3 L, float roughness, float3 F0) {
            float3 H = normalize(L + V);
            float NdotL = max(dot(N, L), 0.0);
            float NdotV = max(dot(N, V), 0.001);
            float NdotH = max(dot(N, H), 0.0);
            float VdotH = max(dot(V, H), 0.0);

            float r = clamp(roughness, 0.06, 0.96);
            float a = r * r;
            float a2 = a * a;
            float denom = NdotH * NdotH * (a2 - 1.0) + 1.0;
            float D = a2 / max(3.14159265 * denom * denom, 0.0001);

            float k = (r + 1.0) * (r + 1.0) * 0.125;
            float gV = NdotV / max(NdotV * (1.0 - k) + k, 0.0001);
            float gL = NdotL / max(NdotL * (1.0 - k) + k, 0.0001);
            float G = gV * gL;

            float oneMinusVH = clamp(1.0 - VdotH, 0.0, 1.0);
            float pow5 = oneMinusVH * oneMinusVH * oneMinusVH * oneMinusVH * oneMinusVH;
            float3 F = F0 + (float3(1.0) - F0) * pow5;

            return (D * G * F) / max(4.0 * NdotV * NdotL, 0.001);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float minDim = min(res.x, res.y);
            float2 center = res * 0.5;
            float press = clamp(uPressed, 0.0, 1.0);
            float active = clamp(uActive, 0.0, 1.0);
            float pulse = clamp(uPulse, 0.0, 1.0);
            float chargePulse = clamp(uChargePulse, 0.0, 1.0);
            float2 specShift = clamp(uSpecularShift, float2(-0.25, -0.25), float2(0.25, 0.25));
            float2 tilt = clamp(float2(uTiltX, uTiltY), float2(-1.0, -1.0), float2(1.0, 1.0));

            // 球冠半径与按压槽底接触阴影（按压时阴影收紧加深）
            float domeRadius = minDim * 0.455;
            float shadowShiftY = mix(minDim * 0.058, minDim * 0.018, press);
            float shadowSpread = mix(minDim * 0.072, minDim * 0.036, press);
            float shadowDist = length(fragCoord - (center + float2(0.0, shadowShiftY))) - domeRadius * 0.99;
            float contactShadowAlpha = (1.0 - smoothstep(-1.0, shadowSpread, shadowDist)) * mix(0.64, 0.78, press);

            // 按压时球冠物理下沉位移
            float2 domeCenter = center + float2(0.0, press * minDim * 0.024);
            float2 rel = fragCoord - domeCenter;
            float r = length(rel);
            float domeAlpha = 1.0 - smoothstep(domeRadius - 0.9, domeRadius + 0.9, r);

            if (domeAlpha < 0.002 && contactShadowAlpha < 0.002) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            // 精确解析半球面 3D 法线（domeNormal）
            float2 normXY = rel / max(domeRadius, 1.0);
            float r2 = clamp(dot(normXY, normXY), 0.0, 0.985);
            float domeZ = sqrt(max(1.0 - r2 * 0.86, 0.06));
            float3 domeNormal = normalize(float3(normXY * 0.92, domeZ));

            // 按压时结合 uSpecularShift 偏转主光方向，强化球冠镜面高光位移与实体俯仰感
            float3 lightDir = normalize(float3(
                -0.46 + tilt.x * 0.24 + specShift.x,
                -0.68 + tilt.y * 0.22 + press * 0.14 + specShift.y,
                0.66 - press * 0.10
            ));
            float3 viewDir = normalize(float3(tilt.x * 0.12, tilt.y * 0.12, 1.0));
            float NdotL = max(dot(domeNormal, lightDir), 0.0);
            float NdotV = max(dot(domeNormal, viewDir), 0.001);
            float fresnel = pow(clamp(1.0 - NdotV, 0.0, 1.0), 3.2);

            float3 domeCol = float3(0.0);

            if (uButtonKind < 0.5) {
                // =============================================================
                // 模式 0：3D 橘橙釉面球冠快门（Domed Tangerine Ceramic/Resin）
                // =============================================================
                float3 tangerineTop  = float3(1.000, 0.576, 0.125); // #FF9320
                float3 tangerineMid  = float3(0.969, 0.463, 0.008); // #F77602
                float3 tangerineDeep = float3(0.682, 0.235, 0.000); // #AE3C00

                float3 albedo = mix(tangerineDeep, tangerineMid, smoothstep(0.05, 0.62, NdotL));
                albedo = mix(albedo, tangerineTop, smoothstep(0.55, 0.98, NdotL) * 0.72);

                // 次表面暖光边缘透射（subsurfaceRim）
                float wrapDiffuse = clamp((dot(domeNormal, lightDir) + 0.42) / 1.42, 0.0, 1.0);
                float bottomBounce = clamp(dot(domeNormal, normalize(float3(0.20, 0.88, 0.42))), 0.0, 1.0);
                float subsurfaceRim = fresnel * (0.45 + 0.55 * wrapDiffuse) + bottomBounce * smoothstep(0.35, 0.98, sqrt(r2)) * 0.36;
                float3 sssColor = float3(1.000, 0.620, 0.180) * (subsurfaceRim * 0.48);

                // Google Filament GGX Clearcoat 清漆镜面高光（左上清晰高光，随压感平滑位移）
                float clearcoatRough = mix(0.14, 0.22, press);
                float3 clearcoatSpec = ggxSpecular(domeNormal, viewDir, lightDir, clearcoatRough, float3(0.045)) * (NdotL * mix(1.25, 0.88, press));
                float3 broadSpec = ggxSpecular(domeNormal, viewDir, lightDir, 0.38, float3(0.04)) * (NdotL * 0.35);

                domeCol = albedo * (0.34 + 0.66 * wrapDiffuse) + sssColor + clearcoatSpec * float3(1.00, 0.97, 0.92) + broadSpec * float3(1.00, 0.82, 0.58);

                // 快门触发 +33ms 暖白频闪核心（#FFCE6B）
                if (pulse > 0.01) {
                    float coreGlow = exp(-r2 * 2.6) * pulse;
                    domeCol = mix(domeCol, float3(1.000, 0.955, 0.860), clamp(coreGlow * 0.88, 0.0, 0.92));
                    domeCol += float3(1.000, 0.808, 0.420) * (exp(-r2 * 1.1) * pulse * 0.42);
                }

                // 球冠外缘与暗金属外环接触微暗边
                float edgeSeatAo = smoothstep(0.84, 1.0, sqrt(r2)) * mix(0.22, 0.34, press);
                domeCol *= (1.0 - edgeSeatAo);
            } else {
                // =============================================================
                // 模式 1：橄榄透光亚克力闪光灯（Translucent Olive Acrylic）
                // =============================================================
                float3 oliveCore  = float3(0.329, 0.275, 0.114); // #54461D
                float3 oliveEdge  = float3(0.231, 0.192, 0.075); // #3B3113
                float3 oliveRim   = float3(0.620, 0.549, 0.267); // #9E8C44
                float3 warmAmber  = float3(1.000, 0.878, 0.510); // #FFE082
                float3 coolCrims  = float3(0.620, 0.192, 0.129); // #9E3121

                // 亚克力折射深度衰减（边缘厚重偏暗、中央通透）
                float thickness = sqrt(max(1.0 - r2, 0.0));
                float3 acrylicBase = mix(oliveEdge, oliveCore, smoothstep(0.15, 0.85, thickness));

                // 橄榄亚克力内部折射焦散（acrylicCaustic）：光线穿入半球后在右下侧聚焦弧形焦散光斑
                float2 causticFocus = float2(0.24 - tilt.x * 0.12, 0.28 - tilt.y * 0.12);
                float causticDist = length(normXY - causticFocus);
                float causticArc = exp(-causticDist * causticDist * 6.8) * smoothstep(0.18, 0.82, sqrt(r2));
                float secondaryCaustic = exp(-length(normXY - float2(-0.18, 0.34)) * 4.5) * 0.35;
                float acrylicCaustic = clamp(causticArc + secondaryCaustic, 0.0, 1.0);

                // 表面 GGX 清漆玻璃高光 + 边缘菲涅尔折射环
                float3 glassSpec = ggxSpecular(domeNormal, viewDir, lightDir, 0.13, float3(0.05)) * (NdotL * 1.15);
                float subsurfaceRim = fresnel * (0.48 + 0.52 * active);

                domeCol = acrylicBase * (0.42 + 0.58 * NdotL);
                domeCol += mix(oliveRim, warmAmber, active * 0.72) * (acrylicCaustic * (0.36 + 0.42 * active));
                domeCol += mix(oliveRim, warmAmber, active * 0.65) * (subsurfaceRim * 0.42);
                domeCol += glassSpec * float3(1.00, 0.98, 0.90);

                // 物理电容充能暖光微脉冲（开启/切换闪光灯瞬间极克制地由内向外微亮回落）
                if (chargePulse > 0.005) {
                    float chargeCore = exp(-r2 * 2.3) * chargePulse;
                    float chargeRim = smoothstep(0.22, 0.92, sqrt(r2)) * chargePulse;
                    domeCol += warmAmber * (chargeCore * 0.44 + chargeRim * 0.16);
                }

                // 开启态自内而外透出的暖琥珀中心灯丝次表面辉光
                if (active > 0.01) {
                    float filamentGlow = exp(-r2 * 2.8) * active;
                    float wideWarmSss = exp(-r2 * 1.05) * active;
                    domeCol += warmAmber * (filamentGlow * 0.56 + wideWarmSss * 0.22);

                    // 快门联动放电冷却三段变色
                    if (pulse > 0.5) {
                        float tFlash = clamp((pulse - 0.5) * 2.0, 0.0, 1.0);
                        domeCol = mix(domeCol, float3(1.00, 0.96, 0.82), tFlash * (0.55 + 0.35 * thickness));
                    } else if (pulse > 0.01) {
                        float tCool = clamp(pulse * 2.0, 0.0, 1.0);
                        domeCol = mix(domeCol, coolCrims, tCool * 0.45 * thickness);
                    }
                }
            }

            // 按压时整体略收暗 7% 强化入槽深陷感
            domeCol *= (1.0 - 0.07 * press);

            // 0.018 OLED 三角形抖动防色带
            float n1 = hash21(floor(fragCoord) + float2(17.0, 31.0));
            float n2 = hash21(floor(fragCoord) + float2(43.0, 13.0));
            float dither = (n1 - n2) * (0.018 * 0.25);
            domeCol = clamp(domeCol + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 合成（球冠叠于深红接触影之上）
            float3 shadowRgb = float3(0.420, 0.065, 0.055);
            float outAlpha = clamp(domeAlpha + contactShadowAlpha * (1.0 - domeAlpha), 0.0, 1.0);
            float3 premulRgb = domeCol * domeAlpha + shadowRgb * (contactShadowAlpha * (1.0 - domeAlpha));
            return half4(half3(clamp(premulRgb, 0.0, 1.0)), half(outAlpha));
        }
    """

    /**
     * 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。
     */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= MIN_AGSL_SDK_INT

    /**
     * 构造缎面朱红机身 `RuntimeShader`，API 33 以下安全返回 `null` 回退至 Canvas 绘制。
     */
    fun createChassisRuntimeShader(): RuntimeShader? {
        if (!isAgslSupported()) return null
        return runCatching { RuntimeShader(CHASSIS_SOURCE) }.getOrNull()
    }

    /**
     * 构造 3D 球冠物理微件 `RuntimeShader`，API 33 以下安全返回 `null` 回退至 Canvas 绘制。
     */
    fun createDomeButtonRuntimeShader(): RuntimeShader? {
        if (!isAgslSupported()) return null
        return runCatching { RuntimeShader(DOME_BUTTON_SOURCE) }.getOrNull()
    }
}
