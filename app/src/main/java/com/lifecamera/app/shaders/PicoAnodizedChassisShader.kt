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

            // 1. 韩系精致银白/奶油喷砂基底（#FAF7F2 -> #F2EDE4 -> #E5DFD4）与缎面弧面光影衰减
            float3 creamCore   = float3(0.957, 0.941, 0.914); // #F4F0E9
            float3 creamTopLit = float3(0.996, 0.990, 0.976); // #FEFDF9
            float3 creamDeep   = float3(0.890, 0.871, 0.835); // #E3DED5

            // 左上柔光主灯 + 陀螺仪微倾角驱动的弧面漫反射衰减
            float2 keyCenter = float2(0.32 + tilt.x * 0.16, 0.16 + tilt.y * 0.10);
            float2 keyDelta = (uv - keyCenter) * float2(1.08, 0.88);
            float keyFalloff = exp(-dot(keyDelta, keyDelta) * 1.95);

            // 顶部弧肩受光过渡至底部柔和曲率收光
            float3 baseCol = mix(creamTopLit, creamCore, smoothstep(0.0, 0.42, uv.y));
            baseCol = mix(baseCol, creamDeep, smoothstep(0.68, 1.0, uv.y) * 0.36);
            baseCol += float3(0.032, 0.030, 0.025) * keyFalloff;

            // 陀螺仪驱动的细腻缎面微扫光呼吸
            float2 centeredUv = uv - float2(0.5, 0.45);
            float satinSweep = clamp(dot(centeredUv, normalize(float2(-0.45 + tilt.x * 0.5, -0.78 + tilt.y * 0.4))) * 0.045, -0.025, 0.030);
            baseCol *= (1.0 + satinSweep);

            // 2. 高频微米级哑光细珠喷砂颗粒（microBeadGrain）
            float fineBead = hash21(floor(fragCoord * 0.96) + float2(7.3, 19.1)) - 0.5;
            float medBead = valueNoise(fragCoord * 0.22) - 0.5;
            float microBeadGrain = (fineBead * 0.62 + medBead * 0.38) * 0.024;
            baseCol += float3(microBeadGrain, microBeadGrain * 0.98, microBeadGrain * 0.95);

            // 3. 四周外壳微倒角亮银捕光（bevelRimLight）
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
            baseCol += float3(1.000, 0.996, 0.988) * (bevelRimLight * 0.12);

            // 4. 顶部边缘柔和暖灰衔接微接触暗影（seamAO）
            float topDist = max(localY, 0.0);
            float trayLipGrad = exp(-topDist / 16.0);
            float traySlotBand = exp(-max(topDist - 2.0, 0.0) / 4.2);
            float horizontalTrayMask = smoothstep(0.04, 0.18, uv.x) * smoothstep(0.96, 0.82, uv.x);
            float seamAO = clamp(trayLipGrad * 0.14 + traySlotBand * 0.18 * (0.55 + 0.45 * horizontalTrayMask), 0.0, 0.30);
            float3 warmSandShadow = float3(0.760, 0.735, 0.695);
            baseCol = mix(baseCol, warmSandShadow, seamAO * 0.36);

            // 左右外缘柔和曲率收光
            float sideCurvature = smoothstep(0.38, 0.50, abs(uv.x - 0.5));
            baseCol *= (1.0 - sideCurvature * 0.045);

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
                // 模式 0：3D 活力柔和珊瑚橘釉面球冠快门（Domed Soft Coral #FF7E6B）
                // =============================================================
                float3 coralTop  = float3(1.000, 0.608, 0.529); // #FF9B87
                float3 coralMid  = float3(1.000, 0.494, 0.420); // #FF7E6B
                float3 coralDeep = float3(0.843, 0.318, 0.251); // #D75140

                float3 albedo = mix(coralDeep, coralMid, smoothstep(0.05, 0.62, NdotL));
                albedo = mix(albedo, coralTop, smoothstep(0.55, 0.98, NdotL) * 0.72);

                // 次表面暖光边缘透射（subsurfaceRim）
                float wrapDiffuse = clamp((dot(domeNormal, lightDir) + 0.42) / 1.42, 0.0, 1.0);
                float bottomBounce = clamp(dot(domeNormal, normalize(float3(0.20, 0.88, 0.42))), 0.0, 1.0);
                float subsurfaceRim = fresnel * (0.45 + 0.55 * wrapDiffuse) + bottomBounce * smoothstep(0.35, 0.98, sqrt(r2)) * 0.36;
                float3 sssColor = float3(1.000, 0.745, 0.620) * (subsurfaceRim * 0.44);

                // Google Filament GGX Clearcoat 清漆镜面高光（左上清晰高光，随压感平滑位移）
                float clearcoatRough = mix(0.14, 0.22, press);
                float3 clearcoatSpec = ggxSpecular(domeNormal, viewDir, lightDir, clearcoatRough, float3(0.045)) * (NdotL * mix(1.25, 0.88, press));
                float3 broadSpec = ggxSpecular(domeNormal, viewDir, lightDir, 0.38, float3(0.04)) * (NdotL * 0.35);

                domeCol = albedo * (0.38 + 0.62 * wrapDiffuse) + sssColor + clearcoatSpec * float3(1.00, 0.98, 0.95) + broadSpec * float3(1.00, 0.88, 0.80);

                // 快门触发 +33ms 奶黄暖白频闪核心（#FFE066）
                if (pulse > 0.01) {
                    float coreGlow = exp(-r2 * 2.6) * pulse;
                    domeCol = mix(domeCol, float3(1.000, 0.965, 0.840), clamp(coreGlow * 0.88, 0.0, 0.92));
                    domeCol += float3(1.000, 0.878, 0.400) * (exp(-r2 * 1.1) * pulse * 0.42);
                }

                // 球冠外缘轻柔接触边
                float edgeSeatAo = smoothstep(0.84, 1.0, sqrt(r2)) * mix(0.14, 0.24, press);
                domeCol *= (1.0 - edgeSeatAo);
            } else {
                // =============================================================
                // 模式 1：奶黄透光亚克力闪光灯（Translucent Butter Yellow Acrylic）
                // =============================================================
                float3 butterCore  = float3(0.965, 0.843, 0.420); // #F6D76B
                float3 butterEdge  = float3(0.835, 0.690, 0.243); // #D5B03E
                float3 butterRim   = float3(1.000, 0.945, 0.725); // #FFF1B9
                float3 warmAmber   = float3(1.000, 0.930, 0.620); // #FFED9E
                float3 coolCoral   = float3(1.000, 0.494, 0.420); // #FF7E6B

                // 亚克力折射深度衰减
                float thickness = sqrt(max(1.0 - r2, 0.0));
                float3 acrylicBase = mix(butterEdge, butterCore, smoothstep(0.15, 0.85, thickness));

                // 内部折射焦散（acrylicCaustic）
                float2 causticFocus = float2(0.24 - tilt.x * 0.12, 0.28 - tilt.y * 0.12);
                float causticDist = length(normXY - causticFocus);
                float causticArc = exp(-causticDist * causticDist * 6.8) * smoothstep(0.18, 0.82, sqrt(r2));
                float secondaryCaustic = exp(-length(normXY - float2(-0.18, 0.34)) * 4.5) * 0.35;
                float acrylicCaustic = clamp(causticArc + secondaryCaustic, 0.0, 1.0);

                // 表面 GGX 清漆玻璃高光 + 边缘菲涅尔折射环
                float3 glassSpec = ggxSpecular(domeNormal, viewDir, lightDir, 0.13, float3(0.05)) * (NdotL * 1.15);
                float subsurfaceRim = fresnel * (0.48 + 0.52 * active);

                domeCol = acrylicBase * (0.58 + 0.42 * NdotL);
                domeCol += mix(butterRim, warmAmber, active * 0.72) * (acrylicCaustic * (0.34 + 0.38 * active));
                domeCol += mix(butterRim, warmAmber, active * 0.65) * (subsurfaceRim * 0.36);
                domeCol += glassSpec * float3(1.00, 0.99, 0.94);

                // 物理电容充能暖光微脉冲
                if (chargePulse > 0.005) {
                    float chargeCore = exp(-r2 * 2.3) * chargePulse;
                    float chargeRim = smoothstep(0.22, 0.92, sqrt(r2)) * chargePulse;
                    domeCol += warmAmber * (chargeCore * 0.40 + chargeRim * 0.15);
                }

                // 开启态自内而外透出的暖白灯丝辉光
                if (active > 0.01) {
                    float filamentGlow = exp(-r2 * 2.8) * active;
                    float wideWarmSss = exp(-r2 * 1.05) * active;
                    domeCol += warmAmber * (filamentGlow * 0.46 + wideWarmSss * 0.18);

                    if (pulse > 0.5) {
                        float tFlash = clamp((pulse - 0.5) * 2.0, 0.0, 1.0);
                        domeCol = mix(domeCol, float3(1.00, 0.98, 0.90), tFlash * (0.55 + 0.35 * thickness));
                    } else if (pulse > 0.01) {
                        float tCool = clamp(pulse * 2.0, 0.0, 1.0);
                        domeCol = mix(domeCol, coolCoral, tCool * 0.32 * thickness);
                    }
                }
            }

            // 按压时整体略收暗 7% 强化入槽深陷感
            domeCol *= (1.0 - 0.07 * press);

            // 0.018 TPDF 三角形抖动防色带
            float n1 = hash21(floor(fragCoord) + float2(17.0, 31.0));
            float n2 = hash21(floor(fragCoord) + float2(43.0, 13.0));
            float dither = (n1 - n2) * (0.018 * 0.25);
            domeCol = clamp(domeCol + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 合成（球冠叠于轻盈暖灰接触影之上）
            float3 shadowRgb = float3(0.45, 0.41, 0.37);
            float softShadowAlpha = contactShadowAlpha * 0.48;
            float outAlpha = clamp(domeAlpha + softShadowAlpha * (1.0 - domeAlpha), 0.0, 1.0);
            float3 premulRgb = domeCol * domeAlpha + shadowRgb * (softShadowAlpha * (1.0 - domeAlpha));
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
