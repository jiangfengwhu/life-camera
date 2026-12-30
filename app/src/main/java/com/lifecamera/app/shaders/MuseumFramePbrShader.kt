package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language

/**
 * 博物馆级 3D 实体装裱画框物理 PBR 着色器（Android 13+ AGSL `minSdk = 33`）：
 * - 深度学习 Poly Haven 黑胡桃实木 PBR、ambientCG 拉丝青铜 / 喷砂阳极氧化黑曜石与 Google Filament GGX 微表面光照；
 * - 3 种高定实体材质预设：`0 = 黑胡桃实木 WALNUT`、`1 = 哑光阳极氧化黑曜石 EBONY`、`2 = 拉丝香槟青铜 BRONZE`；
 * - 精确 45° 斜接拼角（`miterSeam`）与四边独立纹向（上下水平延伸、左右垂直延伸）；
 * - 解析 3D 铣削截面法线（`profileNormal`：外圆角倒角 → 微拱冠面 → 阶梯肩部 → 内槽斜坡落差），结合左上画廊射灯与陀螺仪倾角实时驱动 GGX 微表面高光；
 * - 物理内槽环境光遮蔽（`rabbetAO`）向窄卡纸与内衬线投射柔和方向性接触影；
 * - 严格遵守零屏幕空间导数、Premultiplied Alpha 与 `0.018` OLED 暗部三角形抖动防色带。
 */
object MuseumFramePbrShader {

    const val MATERIAL_WALNUT: Float = 0f
    const val MATERIAL_EBONY: Float = 1f
    const val MATERIAL_BRONZE: Float = 2f

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uFrameWidth;
        uniform float2 uTilt;
        uniform float uMaterialMode;
        uniform float uRabbetShadowWidth;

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

        float fbm3(float2 p) {
            float v = 0.0;
            float amp = 0.54;
            for (int i = 0; i < 3; i++) {
                v += amp * valueNoise(p);
                p = float2(p.x * 1.92 - p.y * 0.42, p.x * 0.42 + p.y * 1.92) + float2(13.7, 29.3);
                amp *= 0.48;
            }
            return v;
        }

        // 解析 3D 铣削画框截面：返回 float2(高度 h, 解析斜率 dh/du)
        // u = 0 为外框最外缘，u = 1 为内槽贴近卡纸边缘
        float2 profileSlopeAndHeight(float u) {
            float t = clamp(u, 0.0, 1.0);
            if (t < 0.17) {
                // 1. 外圆角倒角（陡峭攀升，承接顶部与左侧射灯锐利棱线高光）
                float s = t / 0.17;
                float h = 0.35 + 0.53 * (1.0 - (1.0 - s) * (1.0 - s));
                float slope = 1.65 * (1.0 - s) + 0.28;
                return float2(h, slope);
            } else if (t < 0.72) {
                // 2. 微拱顶面（柔润弧面，形成饱满连贯的 GGX 宽域高光衰减）
                float s = (t - 0.17) / 0.55;
                float arch = sin(s * 3.14159265);
                float h = 0.88 + 0.12 * arch;
                float slope = 0.46 * cos(s * 3.14159265);
                return float2(h, slope);
            } else if (t < 0.82) {
                // 3. 铣削内阶梯肩槽（极细立体凹槽转折）
                float s = (t - 0.72) / 0.10;
                float h = 0.88 - 0.16 * (s * s * (3.0 - 2.0 * s));
                float slope = -0.95 * (1.0 - abs(s * 2.0 - 1.0));
                return float2(h, slope);
            } else {
                // 4. 内槽斜坡落差（Rabbet Drop，背光底边与右边内坡朝向主光形成真实明暗反转）
                float s = (t - 0.82) / 0.18;
                float h = 0.72 - 0.44 * s;
                float slope = -1.48 * (0.65 + 0.35 * sin(s * 3.14159265));
                return float2(h, slope);
            }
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

        // Poly Haven 黑胡桃实木 PBR：开放式细木导管纹理 + 微凹木孔吸光 + 自然木色深浅过渡 + 低光泽哑光木蜡油
        // 返回 float4(albedo.rgb, microBump)，并通过 poreMask 额外抑制木孔高光、杜绝塑料反光
        float4 walnutSurface(float grainAlong, float grainAcross, float barSeed, out float poreAbsorption) {
            float2 p = float2(grainAlong * 0.010 + barSeed * 19.3, grainAcross * 0.145 + barSeed * 7.1);
            float warpA = fbm3(p * float2(0.82, 1.38));
            float warpB = fbm3(p * float2(1.75, 2.30) + float2(warpA * 2.2, -warpA * 1.45));

            // 宏观心材与边材自然木色缓慢起伏过渡（消除生硬单调纯色）
            float boardTone = fbm3(float2(grainAlong * 0.0042 + barSeed * 9.7, grainAcross * 0.038 + barSeed * 3.1));
            float ringCoord = grainAcross * 0.26 + warpA * 6.1 + warpB * 2.5 + barSeed * 3.7;
            float walnutRings = sin(ringCoord) * 0.5 + 0.5;
            float walnutGrain = pow(clamp(walnutRings, 0.0, 1.0), 1.55);
            float fineFiber = valueNoise(float2(grainAlong * 0.072 + barSeed * 5.0, grainAcross * 0.96));

            // 开放式拉长胡桃木导管（Open-Pore Wood Vessels）：沿木纹方向拉长、垂直方向极细微凹槽
            float vesselMacro = valueNoise(float2(grainAlong * 0.095 + barSeed * 11.0, grainAcross * 1.85));
            float vesselFine = valueNoise(float2(grainAlong * 0.24 + barSeed * 27.3, grainAcross * 3.15));
            float vesselCombined = vesselMacro * 0.58 + vesselFine * 0.42;
            float walnutPores = smoothstep(0.68, 0.90, vesselCombined) * (0.55 + 0.45 * (1.0 - walnutGrain));
            poreAbsorption = walnutPores;

            // 真实北美黑胡桃心材色阶（深浓缩咖棕 → 温润烟草胡桃 → 柔和琥珀胡桃木丝）
            float3 heartwoodDeep = float3(0.145, 0.084, 0.050);
            float3 walnutMid     = float3(0.352, 0.218, 0.132);
            float3 walnutWarm    = float3(0.495, 0.324, 0.202);
            float3 poreCavity    = float3(0.068, 0.038, 0.022);

            float3 albedo = mix(heartwoodDeep, walnutMid, walnutGrain);
            albedo = mix(albedo, walnutWarm, clamp(fineFiber * 0.36 + boardTone * 0.28, 0.0, 0.62));
            // 微凹木孔吸光压暗，呈现真实开放式导管深度
            albedo = mix(albedo, poreCavity, walnutPores * 0.58);

            float microBump = (walnutGrain - 0.5) * 0.18 + (fineFiber - 0.5) * 0.13 - walnutPores * 0.38;
            return float4(albedo, microBump);
        }

        // ambientCG 阳极黑曜石铝 PBR：精细微喷砂金属颗粒感 + 细腻哑光阳极氧化层
        float4 anodizedEbonySurface(float grainAlong, float grainAcross, float2 fragCoord, float barSeed) {
            float beadCoarse = valueNoise(float2(grainAlong * 0.52 + barSeed * 13.0, grainAcross * 0.52));
            float beadMid = valueNoise(float2(grainAlong * 1.15 + barSeed * 31.7, grainAcross * 1.15));
            float beadFine = hash21(floor(fragCoord * 0.98) + float2(barSeed * 17.0, 3.1));
            float anodizedGrain = (beadCoarse - 0.5) * 0.34 + (beadMid - 0.5) * 0.32 + (beadFine - 0.5) * 0.34;

            float3 obsidianBase = float3(0.072, 0.076, 0.090);
            float3 obsidianLit  = float3(0.138, 0.145, 0.168);
            float3 albedo = mix(obsidianBase, obsidianLit, clamp(0.46 + anodizedGrain * 0.44, 0.0, 1.0));
            return float4(albedo, anodizedGrain * 0.17);
        }

        // ambientCG 拉丝青铜 PBR：细腻方向性拉丝微槽 + 边缘微妙包浆/微磨损变化
        float4 brushedBronzeSurface(float grainAlong, float grainAcross, float u, float barSeed, out float patinaWear) {
            float streakMain = valueNoise(float2(grainAlong * 0.028 + barSeed * 23.0, grainAcross * 1.75));
            float streakFine = valueNoise(float2(grainAlong * 0.088 + barSeed * 41.0, grainAcross * 3.40));
            float streakMicro = valueNoise(float2(grainAlong * 0.190 + barSeed * 59.0, grainAcross * 5.20));
            float brushedStreak = (streakMain * 0.42 + streakFine * 0.38 + streakMicro * 0.20) - 0.5;

            // 边缘微妙包浆与微磨损：高凸脊线（外倒角 u≈0.15 与内肩 u≈0.76）略带自然磨亮暖铜色，凹槽略带沉稳氧化包浆
            float patinaNoise = fbm3(float2(grainAlong * 0.014 + barSeed * 7.7, grainAcross * 0.085));
            float ridgeWearMask = (exp(-pow((u - 0.16) / 0.08, 2.0)) + exp(-pow((u - 0.74) / 0.07, 2.0))) * 0.65;
            float recessPatina = smoothstep(0.76, 0.96, u) * (0.55 + 0.45 * patinaNoise);
            patinaWear = clamp(ridgeWearMask * (0.65 + 0.35 * patinaNoise) - recessPatina * 0.55, -0.5, 0.8);

            float3 bronzePatina = float3(0.285, 0.232, 0.172);
            float3 bronzeDeep   = float3(0.410, 0.336, 0.248);
            float3 bronzeMid    = float3(0.635, 0.542, 0.426);
            float3 bronzeRubbed = float3(0.810, 0.722, 0.588);

            float3 albedo = mix(bronzeDeep, bronzeMid, clamp(0.54 + brushedStreak * 0.62, 0.0, 1.0));
            albedo = mix(albedo, bronzeRubbed, clamp(smoothstep(0.12, 0.44, brushedStreak) * 0.42 + max(patinaWear, 0.0) * 0.32, 0.0, 0.65));
            albedo = mix(albedo, bronzePatina, clamp(recessPatina * 0.48 + (1.0 - patinaNoise) * 0.14, 0.0, 0.52));
            return float4(albedo, brushedStreak * 0.26);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float frameW = max(uFrameWidth, 1.0);
            float shadowW = max(uRabbetShadowWidth, 1.0);

            float dL = fragCoord.x;
            float dR = res.x - fragCoord.x;
            float dT = fragCoord.y;
            float dB = res.y - fragCoord.y;

            float minH = min(dL, dR);
            float minV = min(dT, dB);
            float distToEdge = min(minH, minV);

            // 中央照片及内窗区域零开销早退
            if (distToEdge > frameW + shadowW + 2.0) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            float2 tilt = clamp(uTilt, float2(-1.0, -1.0), float2(1.0, 1.0));

            // 1. 物理内槽环境光遮蔽（rabbetAO）：画框凸起内沿向窄卡纸与内衬线投射方向性接触阴影
            float inL = dL - frameW;
            float inR = dR - frameW;
            float inT = dT - frameW;
            float inB = dB - frameW;
            float insideOpenMask = smoothstep(-0.6, 0.9, distToEdge - frameW);

            float topDropW = shadowW * (1.08 + tilt.y * 0.16);
            float leftDropW = shadowW * (0.82 + tilt.x * 0.18);
            float rightDropW = shadowW * (0.48 - tilt.x * 0.10);
            float bottomDropW = shadowW * (0.46 - tilt.y * 0.10);

            float aoTop = exp(-max(inT, 0.0) / max(topDropW * 0.34, 1.0)) * 0.34 * step(-1.0, inT);
            float aoLeft = exp(-max(inL, 0.0) / max(leftDropW * 0.34, 1.0)) * 0.24 * step(-1.0, inL);
            float aoRight = exp(-max(inR, 0.0) / max(rightDropW * 0.36, 1.0)) * 0.11 * step(-1.0, inR);
            float aoBottom = exp(-max(inB, 0.0) / max(bottomDropW * 0.36, 1.0)) * 0.10 * step(-1.0, inB);
            // 内角折隅双重环境光遮蔽强化
            float rabbetAO = clamp((aoTop + aoLeft + aoRight + aoBottom) * insideOpenMask, 0.0, 0.52);

            // 外框实体区域平滑抗锯齿掩码
            float frameAlpha = 1.0 - smoothstep(frameW - 0.65, frameW + 0.65, distToEdge);
            if (frameAlpha < 0.002) {
                float3 aoColor = float3(0.020, 0.018, 0.024);
                float3 premulAo = aoColor * rabbetAO;
                return half4(half3(premulAo), half(rabbetAO));
            }

            // 2. 精确 45° 斜接拼角象限划分与四边独立纹理主轴
            // 上下边框水平延伸，左右边框垂直延伸，四角 45° 对角线自然截断转向
            float2 inwardDir = float2(0.0, 1.0);
            float grainAlong = fragCoord.x;
            float grainAcross = dT;
            float barSeed = 1.0;

            if (minV <= minH) {
                if (dT <= dB) {
                    inwardDir = float2(0.0, 1.0);
                    grainAlong = fragCoord.x;
                    grainAcross = dT;
                    barSeed = 1.13;
                } else {
                    inwardDir = float2(0.0, -1.0);
                    grainAlong = fragCoord.x;
                    grainAcross = dB;
                    barSeed = 2.71;
                }
            } else {
                if (dL <= dR) {
                    inwardDir = float2(1.0, 0.0);
                    grainAlong = fragCoord.y;
                    grainAcross = dL;
                    barSeed = 4.37;
                } else {
                    inwardDir = float2(-1.0, 0.0);
                    grainAlong = fragCoord.y;
                    grainAcross = dR;
                    barSeed = 6.19;
                }
            }

            // 四角 45° 榫接拼角精确垂直距离（像素单位）：清晰微凹 AO 细线 + 受光侧微棱捕光
            float miterDist = abs(minH - minV) * 0.70710678;
            float miterNorm = miterDist / 0.88;
            float miterSeam = exp(-miterNorm * miterNorm);
            float miterGrooveNorm = miterDist / 1.85;
            float miterGrooveAo = exp(-miterGrooveNorm * miterGrooveNorm) * 0.24;
            float miterCatchNorm = (miterDist - 1.25) / 0.75;
            float miterMicroCatch = exp(-miterCatchNorm * miterCatchNorm) * 0.20;

            // 3. 解析 3D 铣削截面法线（profileNormal）
            float u = clamp(distToEdge / frameW, 0.0, 1.0);
            float2 prof = profileSlopeAndHeight(u);
            float profHeight = prof.x;
            float profSlope = prof.y;

            // 4. 采样对应高定实体 PBR 材质基底与微起伏法线扰动
            float3 albedo = float3(0.35, 0.22, 0.14);
            float microBump = 0.0;
            float roughness = 0.56;
            float metallic = 0.0;
            float clearcoatWeight = 0.0;
            float clearcoatRoughness = 0.34;
            float walnutPoreMask = 0.0;
            float bronzePatinaWear = 0.0;
            float isAnodizedObsidian = 0.0;
            float isBrushedBronze = 0.0;
            float3 F0 = float3(0.04);

            if (uMaterialMode < 0.5) {
                // 0: 黑胡桃实木 WALNUT（开放式导管吸光 + 低光泽哑光木蜡油，杜绝塑料反光）
                float4 wMat = walnutSurface(grainAlong, grainAcross, barSeed, walnutPoreMask);
                albedo = wMat.rgb;
                microBump = wMat.a;
                // 木孔凹槽进一步拉高粗糙度吸光，木纹主体保持 0.56..0.78 哑光木蜡油触感
                roughness = clamp(0.60 - microBump * 0.22 + walnutPoreMask * 0.20, 0.52, 0.84);
                metallic = 0.0;
                clearcoatWeight = 0.11 * (1.0 - walnutPoreMask * 0.85);
                clearcoatRoughness = 0.36;
                F0 = float3(0.032);
            } else if (uMaterialMode < 1.5) {
                // 1: 阳极黑曜石铝 EBONY（精细微喷砂金属颗粒 + CNC 45° 内外微倒角亮边）
                float4 eMat = anodizedEbonySurface(grainAlong, grainAcross, fragCoord, barSeed);
                albedo = eMat.rgb;
                microBump = eMat.a;
                roughness = clamp(0.46 + abs(microBump) * 0.38, 0.36, 0.62);
                metallic = 0.68;
                clearcoatWeight = 0.04;
                clearcoatRoughness = 0.28;
                isAnodizedObsidian = 1.0;
                F0 = mix(float3(0.04), albedo * 1.55, metallic);
            } else {
                // 2: 拉丝青铜 BRONZE（方向性拉丝微槽 + 边缘包浆/微磨损 + 克制各向异性金属高光）
                float4 bMat = brushedBronzeSurface(grainAlong, grainAcross, u, barSeed, bronzePatinaWear);
                albedo = bMat.rgb;
                microBump = bMat.a;
                roughness = clamp(0.34 - microBump * 0.18 - bronzePatinaWear * 0.08, 0.22, 0.52);
                metallic = 0.86;
                clearcoatWeight = 0.05;
                clearcoatRoughness = 0.30;
                isBrushedBronze = 1.0;
                F0 = mix(float3(0.04), float3(0.84, 0.72, 0.55), metallic);
            }

            // 沿截面法向叠加微表面凹凸，得到完整 3D 铣削截面法线 profileNormal
            float2 grainTangent = float2(-inwardDir.y, inwardDir.x);
            float2 normalXY = -inwardDir * (profSlope + microBump * 0.36) + grainTangent * (microBump * 0.16);
            float3 profileNormal = normalize(float3(normalXY, 1.0));

            // 5. 顶部 3600K 轨道射灯 + 陀螺仪倾角实时 GGX 微表面光照
            float3 lightDir = normalize(float3(-0.42 + tilt.x * 0.44, -0.72 + tilt.y * 0.34, 0.70));
            float3 viewDir = normalize(float3(tilt.x * 0.18, tilt.y * 0.18, 1.0));
            float3 halfVec = normalize(lightDir + viewDir);

            float NdotL = max(dot(profileNormal, lightDir), 0.0);
            float3 keyLightColor = float3(1.00, 0.950, 0.880); // 3600K 暖白高显色
            float3 diffuseTerm = albedo * (1.0 - metallic * 0.76) * (NdotL * 0.94) * keyLightColor;

            // 拉丝青铜采用克制各向异性高光（沿拉丝切向展宽、垂直拉丝方向收紧），其余采用标准 GGX
            float specScale = mix(0.82, 1.12, metallic) * (1.0 - walnutPoreMask * 0.72);
            float3 specTerm = ggxSpecular(profileNormal, viewDir, lightDir, roughness, F0) * (NdotL * specScale) * keyLightColor;
            if (isBrushedBronze > 0.5) {
                float3 tangent3D = normalize(float3(grainTangent, 0.0));
                float TdotH = dot(tangent3D, halfVec);
                float anisoLobe = pow(clamp(1.0 - TdotH * TdotH, 0.0, 1.0), 10.0);
                float3 anisoSpec = F0 * anisoLobe * NdotL * (0.28 + 0.14 * max(bronzePatinaWear, 0.0)) * keyLightColor;
                specTerm = specTerm * 0.62 + anisoSpec;
            }

            // 黑胡桃木低光泽哑光木蜡油微润层（高粗糙度、极低权重，杜绝塑料漆感）
            float3 clearcoatSpec = float3(0.0);
            if (clearcoatWeight > 0.01) {
                clearcoatSpec = ggxSpecular(profileNormal, viewDir, lightDir, clearcoatRoughness, float3(0.035))
                    * (NdotL * clearcoatWeight * 0.55) * keyLightColor;
            }

            // 次级柔和偏冷展厅环境补光（与 3600K 暖主光形成冷暖立体反差，底边/右边背光面保留细腻层次）
            float3 fillDir = normalize(float3(0.52 - tilt.x * 0.20, 0.64 - tilt.y * 0.20, 0.56));
            float fillNdotL = max(dot(profileNormal, fillDir), 0.0);
            float3 ambientTerm = albedo * (0.23 + 0.15 * profHeight) + albedo * (fillNdotL * 0.17) * float3(0.82, 0.87, 0.96);

            // 外缘倒角与内槽阶梯棱线捕光（Edge Rim Catch-Light）：
            // 阳极黑曜石铝启用犀利克制的 CNC 45° 内外微倒角受光亮边（随陀螺仪游移）
            float outerRidgeNorm = (u - 0.14) / mix(0.055, 0.026, isAnodizedObsidian);
            float outerRidge = exp(-outerRidgeNorm * outerRidgeNorm);
            float innerShoulderNorm = (u - 0.80) / mix(0.045, 0.024, isAnodizedObsidian);
            float innerShoulder = exp(-innerShoulderNorm * innerShoulderNorm);
            float rimFacing = clamp(dot(profileNormal, halfVec), 0.0, 1.0);
            float rimPow2 = rimFacing * rimFacing;
            float rimPow4 = rimPow2 * rimPow2;
            float rimPow5 = rimPow4 * rimFacing;
            float rimPow7 = rimPow5 * rimPow2;
            float3 rimTint = mix(float3(0.98, 0.93, 0.85), F0 + float3(0.24), metallic);
            float outerRimGain = mix(0.16, 0.42, isAnodizedObsidian) * (1.0 - walnutPoreMask * 0.55);
            float innerRimGain = mix(0.12, 0.30, isAnodizedObsidian) * (1.0 - walnutPoreMask * 0.55);
            float3 rimCatch = rimTint * (
                outerRidge * mix(rimPow5, rimPow7, isAnodizedObsidian) * outerRimGain +
                innerShoulder * mix(rimPow4, rimPow5, isAnodizedObsidian) * innerRimGain
            );

            // 阳极黑曜石铝 CNC 45° 极细外缘与内槽微倒角动态游移高光
            if (isAnodizedObsidian > 0.5) {
                float cncOuter = smoothstep(0.055, 0.0, u);
                float cncInner = smoothstep(0.925, 0.985, u) * (1.0 - smoothstep(0.985, 1.0, u));
                float glidePhase = clamp(0.55 + dot(-inwardDir, normalize(lightDir.xy + float2(0.0001))) * 0.55, 0.0, 1.0);
                float3 cncSpecular = float3(0.76, 0.80, 0.88) * ((cncOuter * 0.32 + cncInner * 0.22) * glidePhase * (0.45 + 0.55 * rimPow4));
                rimCatch += cncSpecular;
            }

            float3 frameRgb = ambientTerm + diffuseTerm + specTerm + clearcoatSpec + rimCatch;

            // 45° 四角榫接拼缝微凹 AO 细线（胡桃木更清晰立体的榫接深缝 + 受光侧极克制拼角微棱）
            float seamDepth = mix(0.58, 0.44, metallic);
            frameRgb *= (1.0 - miterSeam * seamDepth - miterGrooveAo * (1.0 - metallic * 0.4));
            frameRgb += rimTint * (miterMicroCatch * NdotL * mix(0.11, 0.18, metallic));

            // 外边框最外缘极细受光倒角高光与内槽接触微暗边
            float outerEdgeCatch = smoothstep(0.045, 0.0, u) * clamp(dot(profileNormal, lightDir), 0.0, 1.0) * mix(0.10, 0.16, metallic);
            float innerLipAo = smoothstep(0.91, 1.0, u) * 0.28;
            frameRgb += rimTint * outerEdgeCatch;
            frameRgb *= (1.0 - innerLipAo);

            // 6. 0.018 OLED 暗部三角形抖动防色带
            float n1 = hash21(floor(fragCoord) + float2(11.0, 29.0));
            float n2 = hash21(floor(fragCoord) + float2(53.0, 17.0));
            float dither = (n1 - n2) * (0.018 * 0.25);
            frameRgb = clamp(frameRgb + float3(dither), 0.0, 1.0);

            // 7. 严格 Premultiplied Alpha 合成（外框实体叠于内槽 rabbetAO 之上）
            float3 aoColor = float3(0.020, 0.018, 0.024);
            float outAlpha = clamp(frameAlpha + rabbetAO * (1.0 - frameAlpha), 0.0, 1.0);
            float3 premulRgb = frameRgb * frameAlpha + aoColor * (rabbetAO * (1.0 - frameAlpha));
            return half4(half3(clamp(premulRgb, 0.0, 1.0)), half(outAlpha));
        }
    """

    /** 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。 */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        AgslRuntimeGuard.isAgslSupported(sdkInt)

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /** API 33 以下安全回退构造入口：不支持时返回 `null`。 */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(SOURCE, sdkInt)
}
