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

        // Poly Haven 黑胡桃实木 PBR：Domain-Warped fBm 程序化年轮木纹 + 微米级导管细孔
        float4 walnutSurface(float grainAlong, float grainAcross, float barSeed) {
            float2 p = float2(grainAlong * 0.011 + barSeed * 19.3, grainAcross * 0.135 + barSeed * 7.1);
            float warpA = fbm3(p * float2(0.85, 1.35));
            float warpB = fbm3(p * float2(1.65, 2.20) + float2(warpA * 2.1, -warpA * 1.4));

            float ringCoord = grainAcross * 0.24 + warpA * 5.8 + warpB * 2.4 + barSeed * 3.7;
            float walnutRings = sin(ringCoord) * 0.5 + 0.5;
            float walnutGrain = pow(clamp(walnutRings, 0.0, 1.0), 1.45);
            float fineFiber = valueNoise(float2(grainAlong * 0.065 + barSeed * 5.0, grainAcross * 0.85));

            // 微米级拉长胡桃木导管细孔
            float poreField = valueNoise(float2(grainAlong * 0.18 + barSeed * 11.0, grainAcross * 1.65));
            float walnutPores = smoothstep(0.76, 0.93, poreField);

            float3 heartwoodDark = float3(0.175, 0.102, 0.062);
            float3 walnutMid     = float3(0.388, 0.246, 0.152);
            float3 walnutWarm    = float3(0.545, 0.365, 0.232);

            float3 albedo = mix(heartwoodDark, walnutMid, walnutGrain);
            albedo = mix(albedo, walnutWarm, clamp(fineFiber * 0.42 + warpB * 0.22, 0.0, 0.65));
            albedo *= (1.0 - walnutPores * 0.32);

            float microBump = (walnutGrain - 0.5) * 0.16 + (fineFiber - 0.5) * 0.12 - walnutPores * 0.24;
            return float4(albedo, microBump);
        }

        // ambientCG 喷砂阳极氧化黑曜石 PBR：细密金属喷砂微颗粒
        float4 anodizedEbonySurface(float grainAlong, float grainAcross, float2 fragCoord, float barSeed) {
            float beadCoarse = valueNoise(float2(grainAlong * 0.42 + barSeed * 13.0, grainAcross * 0.42));
            float beadFine = hash21(floor(fragCoord * 0.95) + float2(barSeed * 17.0, 3.1));
            float anodizedGrain = (beadCoarse - 0.5) * 0.45 + (beadFine - 0.5) * 0.55;

            float3 obsidianBase = float3(0.088, 0.092, 0.108);
            float3 obsidianLit  = float3(0.152, 0.158, 0.182);
            float3 albedo = mix(obsidianBase, obsidianLit, clamp(0.45 + anodizedGrain * 0.38, 0.0, 1.0));
            return float4(albedo, anodizedGrain * 0.14);
        }

        // ambientCG 各向异性拉丝香槟青铜 PBR：沿边框主轴高频线性拉丝微纹
        float4 brushedBronzeSurface(float grainAlong, float grainAcross, float barSeed) {
            float streakMain = valueNoise(float2(grainAlong * 0.032 + barSeed * 23.0, grainAcross * 1.45));
            float streakFine = valueNoise(float2(grainAlong * 0.095 + barSeed * 41.0, grainAcross * 2.85));
            float brushedStreak = mix(streakMain, streakFine, 0.46) - 0.5;

            float3 bronzeDeep = float3(0.430, 0.356, 0.268);
            float3 bronzeMid  = float3(0.665, 0.575, 0.458);
            float3 bronzeHigh = float3(0.835, 0.752, 0.628);

            float3 albedo = mix(bronzeDeep, bronzeMid, clamp(0.55 + brushedStreak * 0.55, 0.0, 1.0));
            albedo = mix(albedo, bronzeHigh, smoothstep(0.14, 0.46, brushedStreak) * 0.48);
            return float4(albedo, brushedStreak * 0.22);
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

            // 四角 45° 斜接接缝精确垂直距离（像素单位）
            float miterDist = abs(minH - minV) * 0.70710678;
            float miterNorm = miterDist / 1.05;
            float miterSeam = exp(-miterNorm * miterNorm);
            float miterCatchNorm = (miterDist - 1.35) / 0.85;
            float miterMicroCatch = exp(-miterCatchNorm * miterCatchNorm) * 0.22;

            // 3. 解析 3D 铣削截面法线（profileNormal）
            float u = clamp(distToEdge / frameW, 0.0, 1.0);
            float2 prof = profileSlopeAndHeight(u);
            float profHeight = prof.x;
            float profSlope = prof.y;

            // 4. 采样对应高定实体 PBR 材质基底与微起伏法线扰动
            float3 albedo = float3(0.35, 0.22, 0.14);
            float microBump = 0.0;
            float roughness = 0.42;
            float metallic = 0.0;
            float clearcoatWeight = 0.0;
            float3 F0 = float3(0.04);

            if (uMaterialMode < 0.5) {
                // 0: 黑胡桃实木 WALNUT（缎面清漆 Clearcoat）
                float4 wMat = walnutSurface(grainAlong, grainAcross, barSeed);
                albedo = wMat.rgb;
                microBump = wMat.a;
                roughness = clamp(0.42 - microBump * 0.25, 0.28, 0.58);
                metallic = 0.0;
                clearcoatWeight = 0.36;
                F0 = float3(0.04);
            } else if (uMaterialMode < 1.5) {
                // 1: 哑光阳极氧化黑曜石 EBONY
                float4 eMat = anodizedEbonySurface(grainAlong, grainAcross, fragCoord, barSeed);
                albedo = eMat.rgb;
                microBump = eMat.a;
                roughness = clamp(0.38 + abs(microBump) * 0.35, 0.28, 0.52);
                metallic = 0.62;
                clearcoatWeight = 0.08;
                F0 = mix(float3(0.04), albedo * 1.45, metallic);
            } else {
                // 2: 拉丝香槟青铜 BRONZE
                float4 bMat = brushedBronzeSurface(grainAlong, grainAcross, barSeed);
                albedo = bMat.rgb;
                microBump = bMat.a;
                roughness = clamp(0.27 - microBump * 0.22, 0.16, 0.40);
                metallic = 0.88;
                clearcoatWeight = 0.10;
                F0 = mix(float3(0.04), float3(0.86, 0.75, 0.58), metallic);
            }

            // 沿截面法向叠加微表面凹凸，得到完整 3D 铣削截面法线 profileNormal
            float2 grainTangent = float2(-inwardDir.y, inwardDir.x);
            float2 normalXY = -inwardDir * (profSlope + microBump * 0.32) + grainTangent * (microBump * 0.18);
            float3 profileNormal = normalize(float3(normalXY, 1.0));

            // 5. 左上博物馆轨道射灯 + 陀螺仪倾角实时 GGX 微表面光照
            float3 lightDir = normalize(float3(-0.48 + tilt.x * 0.42, -0.68 + tilt.y * 0.36, 0.72));
            float3 viewDir = normalize(float3(tilt.x * 0.18, tilt.y * 0.18, 1.0));

            float NdotL = max(dot(profileNormal, lightDir), 0.0);
            float3 keyLightColor = float3(1.00, 0.965, 0.915);
            float3 diffuseTerm = albedo * (1.0 - metallic * 0.78) * (NdotL * 0.96) * keyLightColor;
            float3 specTerm = ggxSpecular(profileNormal, viewDir, lightDir, roughness, F0) * (NdotL * 1.25) * keyLightColor;

            // 胡桃实木缎面清漆层（低粗糙度掠射高光）
            float3 clearcoatSpec = float3(0.0);
            if (clearcoatWeight > 0.01) {
                clearcoatSpec = ggxSpecular(profileNormal, viewDir, lightDir, 0.17, float3(0.04)) * (NdotL * clearcoatWeight * 0.85) * keyLightColor;
            }

            // 次级柔和冷灰展厅漫反射补光（确保底边/右边背光面保留细腻立体层次不死黑）
            float3 fillDir = normalize(float3(0.55 - tilt.x * 0.20, 0.62 - tilt.y * 0.20, 0.56));
            float fillNdotL = max(dot(profileNormal, fillDir), 0.0);
            float3 ambientTerm = albedo * (0.24 + 0.16 * profHeight) + albedo * (fillNdotL * 0.18) * float3(0.84, 0.88, 0.96);

            // 外缘倒角与内槽阶梯棱线精准捕光（Edge Rim Catch-Light）
            float outerRidgeNorm = (u - 0.15) / 0.055;
            float outerRidge = exp(-outerRidgeNorm * outerRidgeNorm);
            float innerShoulderNorm = (u - 0.78) / 0.045;
            float innerShoulder = exp(-innerShoulderNorm * innerShoulderNorm);
            float rimFacing = clamp(dot(profileNormal, normalize(lightDir + viewDir)), 0.0, 1.0);
            float rimPow2 = rimFacing * rimFacing;
            float rimPow4 = rimPow2 * rimPow2;
            float rimPow5 = rimPow4 * rimFacing;
            float3 rimTint = mix(float3(0.98, 0.94, 0.88), F0 + float3(0.18), metallic);
            float3 rimCatch = rimTint * (outerRidge * rimPow5 * 0.34 + innerShoulder * rimPow4 * 0.20);

            float3 frameRgb = ambientTerm + diffuseTerm + specTerm + clearcoatSpec + rimCatch;

            // 45° 斜接拼角微暗缝 AO 与受光侧极克制拼角微亮边
            frameRgb *= (1.0 - miterSeam * 0.44);
            frameRgb += rimTint * (miterMicroCatch * NdotL * 0.16);

            // 外边框最外缘 1px 极细受光倒角高光与内槽接触微暗边
            float outerEdgeCatch = smoothstep(0.05, 0.0, u) * clamp(dot(profileNormal, lightDir), 0.0, 1.0) * 0.16;
            float innerLipAo = smoothstep(0.92, 1.0, u) * 0.24;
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
