package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language

/**
 * 「像诉」3D 实体摄影棚相卡 AGSL PBR 材质着色器（Android 13+，`minSdk = 33`）：
 * - 基于解析圆角矩形 SDF 与物理法线场构建三款真实微距实体材质，彻底消灭扁平圆角矩形与假矢量贴纸：
 *   - `0 = WALNUT` → **重磅奶白棉纸拍立得（Heavy Cotton Polaroid）**：底边与右侧约 `3.5dp` 真实 3D 分层纸边挤出厚度并受方向光照明、顶部/左侧 `1px` 锐利纸边亮棱、细密棉纸纤维微法线起伏与内凹压槽深度；
 *   - `1 = EBONY` → **精工光学亚克力磁吸厚块（Optical Acrylic Magnetic Block）**：厚光学亚克力边缘折射带（亮 Fresnel 内棱 + 暗全反射厚度芯 + 随陀螺仪流动的玻璃镜面扫光），四角集成 4 颗真实 3D 沉头 CNC 径向拉丝银色圆形钕磁铁（深色沉孔环 + 径向拉丝各向异性高光）；
 *   - `2 = BRONZE` → **立体釉面奶油陶瓷画框（Puffed Cream Ceramic Frame）**：解析曲面法线场构建饱满 3D 弧面鼓边（Puffed Bevel Profile）与随陀螺仪倾斜流动的 GGX 清漆镜面高光带、温润奶油釉面与深邃内凹画框压槽；
 * - 严守零屏幕空间偏导函数、严格 Premultiplied Alpha 与 `0.018` TPDF 防色带抖动。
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

        // 解析圆角矩形有符号距离场（SDF）：内部为负、边缘为 0、外部为正
        float sdRoundBox(float2 p, float2 halfSize, float radius) {
            float r = clamp(radius, 1.0, min(halfSize.x, halfSize.y) * 0.48);
            float2 q = abs(p) - (halfSize - float2(r, r));
            return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;
        }

        // 解析圆角矩形二维梯度（零屏幕空间偏导）
        float2 sdRoundBoxGrad(float2 p, float2 halfSize, float radius) {
            float eps = 0.85;
            float dx = sdRoundBox(p + float2(eps, 0.0), halfSize, radius)
                - sdRoundBox(p - float2(eps, 0.0), halfSize, radius);
            float dy = sdRoundBox(p + float2(0.0, eps), halfSize, radius)
                - sdRoundBox(p - float2(0.0, eps), halfSize, radius);
            return normalize(float2(dx, dy) + float2(0.0001, 0.0001));
        }

        // 精工棉纸多向长短纤维高度场
        float cottonFiberHeight(float2 fc) {
            float fH = valueNoise(float2(fc.x * 0.09, fc.y * 0.62));
            float fV = valueNoise(float2(fc.x * 0.58, fc.y * 0.10));
            float fine = valueNoise(fc * 0.42 + float2(17.3, 29.1));
            float pulp = valueNoise(fc * 0.055 + float2(5.1, 13.7));
            return fH * 0.28 + fV * 0.24 + fine * 0.30 + pulp * 0.18;
        }

        // GGX 微表面法线分布函数（陶瓷清漆与 CNC 金属高光）
        float ggxNdf(float ndoth, float roughness) {
            float a = max(roughness * roughness, 0.012);
            float a2 = a * a;
            float denom = ndoth * ndoth * (a2 - 1.0) + 1.0;
            return a2 / max(3.1415926 * denom * denom, 0.0005);
        }

        // 克制的亚克力光学边缘色散微光
        float3 subtleAcrylicDispersion(float phase) {
            float3 c = 0.5 + 0.5 * cos(6.2831853 * (phase + float3(0.02, 0.34, 0.68)));
            return mix(float3(0.95, 0.98, 1.0), c, 0.18);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(2.0, 2.0));
            float2 uv = fragCoord / res;
            float2 halfRes = res * 0.5;
            float2 p = fragCoord - halfRes;
            float2 tilt = clamp(uTilt, float2(-1.0, -1.0), float2(1.0, 1.0));

            // 物理相卡外轮廓（对应 22dp 圆角）与约 3.5dp 实体厚度挤出偏移（由 uFrameWidth 比例自适应）
            float unitPx = max(uFrameWidth / 8.0, 1.0);
            float extrudePx = clamp(unitPx * 3.5, 4.0, 14.0);
            float outerRadius = clamp(uFrameWidth * 2.55, 16.0, min(halfRes.x, halfRes.y) * 0.22);

            // 主光方向（左上方摄影棚柔光箱，随陀螺仪微倾流动）
            float3 lightDir = normalize(float3(-0.46 + tilt.x * 0.34, -0.68 + tilt.y * 0.28, 0.78));
            float3 viewDir = float3(0.0, 0.0, 1.0);
            float3 halfVec = normalize(lightDir + viewDir);

            // 全卡外边界 SDF 与前表面（向左上退让 extrudePx 留出右下 3D 实体侧壁厚度）
            float dOuter = sdRoundBox(p, halfRes, outerRadius);
            float cardAlpha = 1.0 - smoothstep(-0.75, 0.75, dOuter);
            if (cardAlpha < 0.002) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            // 前表面向左上多延伸 1px 确保左上外边缘 100% 落在前表面（杜绝右下侧壁暗棕/偏红细线渗出到左上边）
            float2 topFaceHalf = max(halfRes - float2(extrudePx * 0.5, extrudePx * 0.5) + float2(1.0, 1.0), float2(2.0, 2.0));
            float2 topFacePos = p + float2(extrudePx * 0.5 + 1.0, extrudePx * 0.5 + 1.0);
            float dTopFace = sdRoundBox(topFacePos, topFaceHalf, outerRadius);
            float isTopFace = 1.0 - smoothstep(-0.65, 0.65, dTopFace);

            float edgeDist = max(-dTopFace, 0.0);
            float outerEdgeDist = max(-dOuter, 0.0);
            float bevelSpan = clamp(uFrameWidth * 1.15, 7.0, 22.0);
            float bevelT = clamp(edgeDist / bevelSpan, 0.0, 1.0);
            float2 outerGrad = sdRoundBoxGrad(p, halfRes, outerRadius);
            float2 edgeGrad = sdRoundBoxGrad(topFacePos, topFaceHalf, outerRadius);

            // 内照片窗位置（与 ArtworkFrameProportions 同步：拍立得底部经典加宽下巴 44dp，其余 26dp）
            float insetSidePx = unitPx * 12.0;
            float insetTopPx = unitPx * 12.0;
            float insetBotPx = (uMaterialMode < 0.5) ? (unitPx * 44.0) : (unitPx * 26.0);
            float2 wellCenter = float2(
                res.x * 0.5 - extrudePx * 0.25,
                (insetTopPx + (res.y - insetBotPx)) * 0.5 - extrudePx * 0.25
            );
            float2 wellHalf = max(
                float2((res.x - insetSidePx * 2.0) * 0.5, (res.y - insetTopPx - insetBotPx) * 0.5),
                float2(4.0, 4.0)
            );
            float wellRadius = clamp(unitPx * 14.0, 8.0, min(wellHalf.x, wellHalf.y) * 0.35);
            float dWell = sdRoundBox(fragCoord - wellCenter, wellHalf, wellRadius);
            float2 wellGrad = sdRoundBoxGrad(fragCoord - wellCenter, wellHalf, wellRadius);

            float3 outRgb = float3(0.975, 0.962, 0.935);
            float outAlpha = cardAlpha;

            if (uMaterialMode < 0.5) {
                // =========================================================================
                // 0: 重磅奶白棉纸拍立得（Heavy Cotton Polaroid Card）
                // - 底边与右侧 3.5dp 分层纸边挤出厚度 + 方向光照明
                // - 顶部/左侧纯白 #FFFFFF 受光切纸棱（零偏红/粉棕脏边）
                // - 真实棉纸纤维中心差分法线 + 深度压凹照片窗内唇明暗（零假胶带）
                // =========================================================================
                float hC = cottonFiberHeight(fragCoord);
                float hX = cottonFiberHeight(fragCoord + float2(1.25, 0.0));
                float hY = cottonFiberHeight(fragCoord + float2(0.0, 1.25));
                float3 paperN = normalize(float3((hC - hX) * 1.85, (hC - hY) * 1.85, 1.0));
                float ndotl = clamp(dot(paperN, lightDir), 0.0, 1.0);
                float wrapDiff = clamp((dot(paperN, lightDir) + 0.55) / 1.55, 0.0, 1.0);

                // 正面重磅无酸棉纸基底（#FCF9F2 -> #F2EBDF）
                float3 paperTop = float3(0.988, 0.976, 0.949);
                float3 paperBot = float3(0.949, 0.922, 0.875);
                float3 frontRgb = mix(paperTop, paperBot, smoothstep(0.0, 1.0, uv.y) * 0.82);
                frontRgb *= (0.958 + 0.052 * wrapDiff);
                frontRgb += float3((hC - 0.5) * 0.030);

                // 顶部与左侧纯白 #FFFFFF 受光切纸亮棱（严格基于外轮廓 outerEdgeDist 捕获左上方柔光箱）
                float ridgeCatch = clamp(dot(-outerGrad, lightDir.xy), 0.0, 1.0);
                float crispRim1px = exp(-pow(outerEdgeDist / 1.25, 2.0));
                frontRgb = mix(frontRgb, float3(1.0, 1.0, 1.0), crispRim1px * (0.24 + 0.74 * ridgeCatch));

                // 照片窗深度压凹槽（Debossed Photo Well）外唇过渡斜坡：左上受压阴面、右下内唇捕光
                float wellLipBand = smoothstep(unitPx * 4.0, 0.0, max(dWell, 0.0)) * step(-0.5, dWell);
                float wellLightDot = dot(wellGrad, lightDir.xy);
                float debossShade = clamp(-wellLightDot, 0.0, 1.0) * wellLipBand;
                float debossHighlight = clamp(wellLightDot, 0.0, 1.0) * wellLipBand;
                frontRgb *= (1.0 - debossShade * 0.16);
                frontRgb += float3(0.058, 0.054, 0.046) * debossHighlight;

                // 底边与右侧 3.5dp 真实分层棉纸挤出厚度立面（带清晰纸层叠纹与立体明暗对比）
                float sideNdotL = clamp(dot(normalize(float3(outerGrad * 0.88, 0.45)), lightDir), 0.0, 1.0);
                float plyStriation = 0.5 + 0.5 * sin(outerEdgeDist * 2.8 + (hC - 0.5) * 2.4);
                float3 paperEdgeDark = float3(0.715, 0.675, 0.612);
                float3 paperEdgeLit  = float3(0.848, 0.814, 0.758);
                float3 sideRgb = mix(paperEdgeDark, paperEdgeLit, sideNdotL * 0.72 + plyStriation * 0.22);
                // 纸边底角自然接触微暗
                float cornerDepth = smoothstep(0.32, 1.0, uv.y) * smoothstep(0.32, 1.0, uv.x);
                sideRgb *= (1.0 - cornerDepth * 0.14);

                outRgb = mix(sideRgb, frontRgb, isTopFace);
            } else if (uMaterialMode < 1.5) {
                // =========================================================================
                // 1: 精工光学亚克力磁吸厚块（Optical Acrylic Magnetic Block）
                // - 边缘折射带：亮 Fresnel 内棱 + 暗全反射厚度芯 + 随陀螺仪微移玻璃镜面扫光
                // - 四角 4 颗真实 3D 沉头 CNC 径向拉丝银色圆形钕磁铁（深色沉孔环 + 径向拉丝）
                // =========================================================================
                float frostNoise = (valueNoise(fragCoord * 0.58 + float2(13.7, 29.3)) - 0.5) * 0.014;
                float3 acrylicBase = mix(
                    float3(0.945, 0.962, 0.980),
                    float3(0.892, 0.918, 0.948),
                    smoothstep(0.0, 1.0, uv.y) * 0.72
                ) + float3(frostNoise);

                // 光学厚块边缘折射带：外缘亮棱 -> 内部暗全反射厚度芯（TIR Core）-> 内侧 Fresnel 亮棱
                float fresnelBevel = pow(clamp(1.0 - bevelT, 0.0, 1.0), 2.2);
                float tirBand = exp(-pow((outerEdgeDist - extrudePx * 0.65) / max(extrudePx * 0.42, 1.5), 2.0));
                float innerPrismBand = exp(-pow((edgeDist - unitPx * 3.2) / max(unitPx * 1.4, 1.2), 2.0));
                float outerGlassRim = exp(-pow(outerEdgeDist / 1.35, 2.0));

                // 随陀螺仪流动的宽幅+细锐光学玻璃镜面扫光
                float sweepCoord = dot(uv - float2(0.5, 0.5), float2(0.58, 0.81)) - (tilt.x * 0.22 + tilt.y * 0.14);
                float broadGlint = exp(-pow((sweepCoord + 0.14) / 0.24, 2.0));
                float razorGlint = exp(-pow((sweepCoord - 0.22) / 0.055, 2.0));
                float dispPhase = uv.x * 0.48 + uv.y * 0.52 + tilt.x * 0.20 + tilt.y * 0.14;
                float3 dispColor = subtleAcrylicDispersion(dispPhase);

                float3 blockRgb = acrylicBase;
                // 暗全反射厚度芯（真实厚亚克力切边深邃折光感）
                blockRgb = mix(blockRgb, float3(0.54, 0.60, 0.68), tirBand * (1.0 - isTopFace * 0.35) * 0.62);
                // 内侧 Fresnel 折光亮棱与微弱色散
                blockRgb = mix(blockRgb, dispColor, fresnelBevel * 0.36);
                blockRgb = mix(blockRgb, float3(1.0, 1.0, 1.0), innerPrismBand * 0.55);
                blockRgb += float3(0.11, 0.125, 0.145) * broadGlint + float3(0.18, 0.195, 0.215) * razorGlint;
                float rimCatch = clamp(dot(-edgeGrad, lightDir.xy) * 0.5 + 0.5, 0.0, 1.0);
                blockRgb = mix(blockRgb, float3(1.0, 1.0, 1.0), clamp(outerGlassRim * (0.45 + 0.50 * rimCatch), 0.0, 0.94));

                // 四角 4 颗真实 3D 沉头 CNC 径向拉丝银色圆形钕磁铁（绝非扁平灰点）
                float pinInset = clamp(unitPx * 11.5, 16.0, min(halfRes.x, halfRes.y) * 0.16);
                float pinRadius = clamp(unitPx * 4.4, 6.0, 16.0);
                float2 cornerLocal = abs(topFacePos) - (topFaceHalf - float2(pinInset, pinInset));
                float distToPin = length(cornerLocal);
                float holeRadius = pinRadius * 1.24;

                if (distToPin < holeRadius * 1.35) {
                    // 1. 深色内凹沉孔环（Countersunk Cavity Shadow）
                    float cavityRing = smoothstep(holeRadius * 1.22, holeRadius * 0.92, distToPin);
                    float cavityDark = smoothstep(pinRadius * 1.28, pinRadius * 0.96, distToPin);
                    float2 pinDelta = cornerLocal;
                    float2 pinDir = normalize(pinDelta + float2(0.0001, 0.0001));
                    float cavityLight = dot(pinDir, float2(-0.55, -0.72));
                    blockRgb = mix(blockRgb, float3(0.36, 0.40, 0.46), cavityDark * 0.68);
                    // 沉孔右下内壁微亮反光环
                    blockRgb += float3(0.16, 0.17, 0.19) * cavityRing * clamp(-cavityLight, 0.0, 1.0) * 0.45;

                    // 2. 钕磁铁 CNC 金属本体（径向拉丝各向异性高光 + 倒角金属环）
                    float pinMask = 1.0 - smoothstep(pinRadius - 0.8, pinRadius + 0.5, distToPin);
                    if (pinMask > 0.001) {
                        float rNorm = clamp(distToPin / max(pinRadius, 1.0), 0.0, 1.0);
                        float theta = atan(pinDelta.y, pinDelta.x);
                        // 径向旋压微拉丝纹理（Concentric CNC Turning Grooves）
                        float latheRing = 0.5 + 0.5 * sin(distToPin * 3.8 + hash21(float2(floor(distToPin * 2.0), 3.1)) * 1.2);
                        // 经典金属圆盘双叶各向异性旋光（Bowtie Radial Brushed Sheen，随陀螺仪旋转）
                        float sheenAngle = theta - (tilt.x * 0.55 + tilt.y * 0.35) - 0.65;
                        float radialAniso = pow(abs(cos(sheenAngle * 2.0)), 2.6);
                        float radialSecondary = pow(abs(sin(sheenAngle * 2.0)), 4.0) * 0.35;
                        // 倒角边缘金属亮环 + 中心微凹轴感
                        float chamferRim = exp(-pow((rNorm - 0.88) / 0.11, 2.0));
                        float3 metalDark = float3(0.56, 0.59, 0.64);
                        float3 metalBright = float3(0.95, 0.96, 0.98);
                        float3 pinRgb = mix(metalDark, metalBright, 0.36 + 0.46 * radialAniso + radialSecondary + (latheRing - 0.5) * 0.08);
                        pinRgb = mix(pinRgb, float3(1.0, 1.0, 1.0), chamferRim * (0.35 + 0.50 * clamp(-cavityLight * 0.5 + 0.5, 0.0, 1.0)));
                        // 中心极细微沉点增加精密机械感
                        float centerDimple = 1.0 - smoothstep(0.0, 0.22, rNorm);
                        pinRgb *= (1.0 - centerDimple * 0.14);
                        blockRgb = mix(blockRgb, pinRgb, pinMask);
                    }
                }

                outRgb = blockRgb;
                outAlpha = cardAlpha * mix(0.96, 0.88, smoothstep(0.0, 1.0, bevelT) * isTopFace);
            } else {
                // =========================================================================
                // 2: 立体釉面奶油陶瓷画框（Puffed Cream Ceramic Frame）
                // - 解析曲面法线场构建饱满 3D 弧面鼓边（Puffed Bevel Profile）
                // - GGX 清漆镜面高光带随陀螺仪倾斜真实流动
                // - 温润奶油釉面 + 深邃内凹画框压槽阴影
                // =========================================================================
                // 构建从外边缘到内窗之间的饱满穹顶鼓面剖面（Puffed Arch Normal Field）
                float outerArchT = clamp(outerEdgeDist / max(bevelSpan * 1.45, 8.0), 0.0, 1.0);
                float wellDistOut = max(dWell, 0.0);
                float innerArchT = clamp(wellDistOut / max(unitPx * 7.5, 6.0), 0.0, 1.0);

                // 外沿向内爬坡法线 + 内窗边缘向内压凹法线叠加，形成真实 3D 鼓起陶瓷釉面
                float outerSlope = cos(outerArchT * 1.5707963) * 0.88;
                float innerSlope = -cos(innerArchT * 1.5707963) * 0.68 * step(-0.5, dWell);
                float2 outerGradN = sdRoundBoxGrad(p, halfRes, outerRadius);
                float2 curvedXY = outerGradN * outerSlope + wellGrad * innerSlope;

                // 极细微手工釉面波纹扰动（模拟高温窑变陶瓷釉料张力）
                float glazeWave = (valueNoise(fragCoord * 0.032 + float2(9.4, 21.7)) - 0.5) * 0.055;
                float3 ceramicN = normalize(float3(curvedXY.x + glazeWave, curvedXY.y + glazeWave, 0.72));

                float ndotl = clamp(dot(ceramicN, lightDir), 0.0, 1.0);
                float ndoth = clamp(dot(ceramicN, halfVec), 0.0, 1.0);
                float ndotv = clamp(dot(ceramicN, viewDir), 0.0, 1.0);

                // 温润奶油陶瓷釉色（#FBF4E6 顶釉 -> #EFE3CE 暖陶底釉）
                float3 glazeLit  = float3(0.988, 0.961, 0.906); // #FBF5E7
                float3 glazeMid  = float3(0.957, 0.918, 0.847); // #F4EAD8
                float3 glazeShade = float3(0.875, 0.820, 0.737); // #DFD1BC
                float3 baseGlaze = mix(glazeShade, mix(glazeMid, glazeLit, ndotl), 0.35 + 0.65 * ndotl);

                // GGX 清漆镜面高光带（Roughness = 0.14，随陀螺仪倾斜真实流动）
                float fresnel = 0.04 + 0.96 * pow(1.0 - ndotv, 5.0);
                float specBroad = ggxNdf(ndoth, 0.28) * 0.08;
                float specClearcoat = ggxNdf(ndoth, 0.12) * 0.22;
                float3 specColor = float3(1.0, 0.992, 0.972) * (specBroad + specClearcoat * (0.45 + 0.55 * fresnel));

                // 深邃内凹画框压槽阴影（靠近照片窗内缘的瓷釉下陷暗槽）
                float innerRabbetAO = smoothstep(unitPx * 5.0, 0.0, wellDistOut) * step(-0.5, dWell);
                float rabbetDirShadow = clamp(-dot(wellGrad, lightDir.xy) * 0.55 + 0.45, 0.0, 1.0);
                baseGlaze *= (1.0 - innerRabbetAO * (0.16 + 0.18 * rabbetDirShadow));

                // 底部与右侧弧面背光自然加深（强化饱满 3D 立体厚度）
                float rimBackShade = (1.0 - outerArchT) * clamp(dot(outerGradN, -lightDir.xy), 0.0, 1.0);
                baseGlaze *= (1.0 - rimBackShade * 0.16);

                outRgb = clamp(baseGlaze + specColor, 0.0, 1.0);
            }

            // 标准 0.018 TPDF（三角形概率密度分布）防色带抖动
            float tpdfA = hash21(floor(fragCoord) + float2(13.0, 41.0));
            float tpdfB = hash21(floor(fragCoord) + float2(67.0, 19.0));
            float dither = (tpdfA - tpdfB) * (0.018 * 0.25);
            outRgb = clamp(outRgb + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = outRgb * outAlpha;
            return half4(half3(premulRgb), half(outAlpha));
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
