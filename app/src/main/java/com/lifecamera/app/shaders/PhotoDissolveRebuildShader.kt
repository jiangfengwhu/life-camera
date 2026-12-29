package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import org.intellij.lang.annotations.Language

/**
 * 逐帧复刻 `docs/照片动画.mp4`（`00:00–00:20`）两幕式电影级
 * 「RGB 像素针漏斗奇点 → 3D 倾斜 35mm 琥珀胶片齿孔体积光与双层虚化底片显影」原生 AGSL 着色器：
 * - 严守 Android 13+ AGSL 生产红线：minSdk = 33、零 dFdx/dFdy、严格 Premultiplied Alpha、0.018 OLED 暗部抖动；
 * - 总时长 2200ms（由 [TOTAL_DURATION_MS] 定义），两幕分界 [ACT1_END_PROGRESS] = `0.44f`（全程 60fps 丝滑）：
 *   - **第一幕 · RGB 像素针漏斗奇点（`progress ∈ [0.00, 0.44)`，约 968ms）**：
 *     画面自底向上瓦解并经连续漏斗收束坐标（`funnelPinch`）向底部中心奇点 `corePos(0.50, 0.90)` 收缩，
 *     高锐度程序化垂直像素针（`pixelNeedle`：红 `#FF4242` / 琥珀 `#FFB84D` / 冰白 `#FFF8E7` / 青 `#48E5FF` / 电蓝 `#3D6BFF`）
 *     与径向引力拖尾高速汇入炽白-琥珀金能量奇点，奇点爆发出全宽扇形棱镜虹光（左上青蓝、右上暖金、底核纯白）与底缘彩色散景；
 *   - **第二幕 · 3D 倾斜 35mm 琥珀电影胶片齿孔体积光与显影光波（`progress ∈ [0.44, 1.00)`，约 1232ms）**：
 *     带 3D 倾角（`-26° -> -3° -> 0°`）的半透明 35mm 琥珀电影胶片（`#E06D18` / `#F79B34`）在暗空中缓缓转正，
 *     通过 Inigo Quilez `sdRoundedBox` 雕刻上下双排圆角矩形齿孔（`sprocket`）与画格分隔竖条；
 *     轻量 5 步屏幕空间射线步进（`sprocketGodRays`）令暖金背光真实穿透每个齿孔投射物理丁达尔体积光束；
 *     叠加远景/前景失焦模糊副胶片带（`bgFilmstrip` / `fgFilmstrip`）与浅景深圆形/六边形散景光斑（`circularBokeh` / `bokehHexOrb`）；
 *     在 `act2 ∈ [0.58, 0.94]` 由明亮暖白显影光波（`developWash`）横扫画格，将琥珀暗房负片平滑显影为全彩高清正片；
 *   - **零残留完成契约**：当 `progress >= 0.999` 时立即早退返回全透明 `half4(0.0)`，所有粒子、胶片、体积光与散景 100% 归零退出。
 */
object PhotoDissolveRebuildShader {

    /** 两幕式消融与 35mm 胶片显影总时长（毫秒）。 */
    const val TOTAL_DURATION_MS: Int = 2200

    /** 第一幕（RGB 像素针漏斗奇点）结束 / 第二幕（3D 35mm 琥珀胶片齿孔体积光显影）起始分界进度。 */
    const val ACT1_END_PROGRESS: Float = 0.44f

    /** 完成归零阈值：大于等于此值时所有粒子、奇点、胶片、体积光束与散景层必须严格归零。 */
    const val COMPLETION_ZERO_THRESHOLD: Float = 0.999f

    /** 两幕交接能量守恒微光引燃桥起点与终点（覆盖 0.40f..0.48f，于 0.44f 分界处达峰）。 */
    const val ACT_TRANSITION_BRIDGE_START: Float = 0.40f
    const val ACT_TRANSITION_BRIDGE_END: Float = 0.48f

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform float uProgress;

        float hash11(float p) {
            p = fract(p * 0.1031);
            p *= p + 33.33;
            p *= p + p;
            return fract(p);
        }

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

        float2 rot2d(float2 p, float angle) {
            float c = cos(angle);
            float s = sin(angle);
            return float2(p.x * c - p.y * s, p.x * s + p.y * c);
        }

        // Inigo Quilez 2D 圆角矩形有向距离场（精确雕刻 35mm 电影胶片上下双排齿孔）
        float sdRoundedBox(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + float2(r);
            return min(max(q.x, q.y), 0.0) + length(max(q, 0.0)) - r;
        }

        // Inigo Quilez 2D 正六边形有向距离场（大光圈 6 叶片光学散景光斑）
        float sdHexagon(float2 p, float r) {
            const float3 k = float3(-0.866025404, 0.5, 0.577350269);
            p = abs(p);
            p -= 2.0 * min(dot(k.xy, p), 0.0) * k.xy;
            p -= float2(clamp(p.x, -k.z * r, k.z * r), r);
            return length(p) * sign(p.y);
        }

        // 物理大光圈六边形球差散景光斑（带边缘 Spherical Aberration Ring 亮环）
        float bokehHexOrb(float2 uv, float2 center, float radius, float aspect, float rot) {
            float2 d = (uv - center) * float2(aspect, 1.0);
            float2 rp = rot2d(d, rot);
            float sd = sdHexagon(rp, radius * 0.86);
            float softEdge = max(radius * 0.14, 0.004);
            float fill = 1.0 - smoothstep(-softEdge, softEdge * 0.65, sd);
            float sphericalRing = exp(-pow((sd + radius * 0.10) / max(radius * 0.15, 0.0035), 2.0)) * 0.52;
            return clamp(fill * 0.58 + sphericalRing, 0.0, 1.0);
        }

        // 柔和圆形散景光斑（带微弱球差光学亮环）
        float bokehDisc(float2 uv, float2 center, float radius, float aspect) {
            float2 d = (uv - center) * float2(aspect, 1.0);
            float dist = length(d);
            float fill = 1.0 - smoothstep(radius * 0.45, radius, dist);
            float rim = exp(-pow((dist - radius * 0.80) / max(radius * 0.18, 0.004), 2.0)) * 0.42;
            return clamp(fill * 0.66 + rim, 0.0, 1.0);
        }

        // 电影浅景深柔和圆形散景光斑（Shallow-DoF Circular Bokeh Orb）
        float circularBokeh(float2 uv, float2 center, float radius, float aspect) {
            float2 d = (uv - center) * float2(aspect, 1.0);
            float dist = length(d);
            float softBody = 1.0 - smoothstep(radius * 0.25, radius, dist);
            float outerRim = exp(-pow((dist - radius * 0.78) / max(radius * 0.22, 0.005), 2.0)) * 0.34;
            return clamp(softBody * 0.74 + outerRim, 0.0, 1.0);
        }

        // 35mm 电影胶片局部坐标下的上下双排圆角矩形齿孔透光率采样（供实体胶片与体积光束射线步进共用）
        float sampleSprocketOpen(float2 fuv, float softness) {
            float stripExtent = 1.0 - smoothstep(1.30, 1.48, abs(fuv.x));
            float pitch = 0.155;
            float cellX = fract(fuv.x / pitch + 0.5) * pitch - pitch * 0.5;
            float railY = abs(fuv.y) - 0.345;
            float sd = sdRoundedBox(float2(cellX, railY), float2(0.039, 0.046), 0.014);
            float openMask = 1.0 - smoothstep(-softness, softness, sd);
            return openMask * stripExtent;
        }

        // 失焦模糊副胶片带（用于远景背景胶片 bgFilmstrip 与前景大虚化胶片 fgFilmstrip）
        float2 evalParallaxFilmstrip(float2 uv, float2 center, float aspect, float angleRad, float scale, float blurSoftness) {
            float2 local = (uv - center) * float2(aspect, 1.0) / max(scale, 0.25);
            float2 fuv = rot2d(local, angleRad);
            float stripBand = 1.0 - smoothstep(0.42 - blurSoftness, 0.46 + blurSoftness, abs(fuv.y));
            float railBand = smoothstep(0.24 - blurSoftness, 0.28 + blurSoftness, abs(fuv.y)) * stripBand;
            float sprocketHole = sampleSprocketOpen(fuv, 0.016 + blurSoftness * 0.75);
            float dividerX = abs(fract(fuv.x / 0.74 + 0.5) - 0.5) * 0.74;
            float frameDivider = (1.0 - smoothstep(0.025, 0.045 + blurSoftness, dividerX)) * stripBand;
            float celluloid = clamp((railBand * 0.85 + frameDivider * 0.55 + stripBand * 0.18) * (1.0 - sprocketHole * 0.90), 0.0, 1.0);
            float holeGlow = sprocketHole * stripBand;
            return float2(celluloid, holeGlow);
        }

        half4 main(float2 fragCoord) {
            float p = clamp(uProgress, 0.0, 1.0);
            if (p >= 0.999) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float aspect = res.x / res.y;

            // 两幕归一化进度：
            // Act 1 [0.00, 0.44] 漏斗引力 RGB 像素针瀑布 + 底部奇点扇形虹光（~968ms）
            // Act 2 [0.44, 1.00] 3D 倾斜 35mm 琥珀电影胶片 + 齿孔体积丁达尔光束 + 失焦胶片散景 + 显影光波（~1232ms）
            float act1 = clamp(p / 0.44, 0.0, 1.0);
            float act2 = clamp((p - 0.44) / 0.56, 0.0, 1.0);

            float act1Env = smoothstep(0.0, 0.032, p) * (1.0 - smoothstep(0.39, 0.49, p));
            float act2Env = smoothstep(0.40, 0.48, p) * (1.0 - smoothstep(0.90, 0.999, p));

            // 底部中央炽白-琥珀金能量奇点坐标（0.50, 0.90）
            float2 corePos = float2(0.50, 0.90);
            float2 toCore = (uv - corePos) * float2(aspect, 1.0);
            float coreDist = length(toCore);

            // 五色原片棱镜像素针色板
            float3 prismCrimson      = float3(1.00, 0.259, 0.259); // #FF4242
            float3 prismAmber        = float3(1.00, 0.722, 0.302); // #FFB84D
            float3 prismIceWhite     = float3(1.00, 0.973, 0.906); // #FFF8E7
            float3 prismCyan         = float3(0.282, 0.898, 1.00); // #48E5FF
            float3 prismElectricBlue = float3(0.239, 0.420, 1.00); // #3D6BFF

            float3 accumRgb = float3(0.0);
            float veilAlpha = 0.0;

            // =================================================================
            // 第一幕（0.00 -> 0.44）：漏斗引力 RGB 像素针瀑布 + 底部奇点全宽扇形虹光
            // =================================================================
            if (act1Env > 0.001) {
                // 画面自底向上瓦解前锋（0.96 -> 0.04）
                float dissolveNoise = valueNoise(float2(uv.x * 22.0, uv.y * 16.0 + uTime * 2.2));
                float dissolveFrontY = mix(0.96, 0.04, act1) + (dissolveNoise - 0.5) * 0.068;

                float dissolvedRegion = smoothstep(dissolveFrontY - 0.075, dissolveFrontY + 0.045, uv.y);
                float darkChamber = mix(0.42, 0.95, smoothstep(0.0, 0.58, act1));
                veilAlpha = max(veilAlpha, dissolvedRegion * darkChamber * act1Env);

                // 连续漏斗收缩映射（funnelPinch）：将画面粒子束沿底部奇点 corePos(0.50, 0.90) 水平收束成细长引力漏斗
                float tVert = clamp((corePos.y - uv.y) / 0.88, 0.0, 1.0);
                float funnelPinch = mix(0.034, 0.45, pow(tVert, 0.66));
                float streamU = (uv.x - corePos.x) / max(funnelPinch, 0.022);
                float inFunnel = exp(-streamU * streamU * 1.15)
                    * smoothstep(0.0, 0.045, corePos.y - uv.y)
                    * smoothstep(dissolveFrontY - 0.14, dissolveFrontY + 0.06, uv.y);

                // 高锐度程序化垂直 RGB 像素针场（pixelNeedle）：双频极细垂直针柱，随引力向下倾泻
                float flowSpeed = uTime * 4.8 + act1 * 13.5;

                // 主高频像素针列（46 列极细锐利垂直柱）
                float colCoordA = streamU * 46.0;
                float colIdA = floor(colCoordA);
                float colFracA = fract(colCoordA) - 0.5;
                float colRandA = hash11(colIdA * 1.37 + 7.1);
                float colSpeedA = 0.85 + colRandA * 0.95;
                float needleSharpA = exp(-colFracA * colFracA * 42.0);
                float dashPhaseA = uv.y * (14.0 + colRandA * 10.0) - flowSpeed * colSpeedA;
                float dashCellA = hash21(float2(colIdA, floor(dashPhaseA)));
                float dashEnvelopeA = smoothstep(0.28, 0.86, dashCellA)
                    * (0.45 + 0.55 * sin(fract(dashPhaseA) * 3.14159));
                float pixelNeedleA = needleSharpA * dashEnvelopeA;

                // 次超高频针丝列（74 列针尖高光与色散细丝）
                float colCoordB = streamU * 74.0 + 19.3;
                float colIdB = floor(colCoordB);
                float colFracB = fract(colCoordB) - 0.5;
                float colRandB = hash11(colIdB * 2.13 + 3.7);
                float needleSharpB = exp(-colFracB * colFracB * 54.0);
                float dashPhaseB = uv.y * (20.0 + colRandB * 12.0) - flowSpeed * (1.05 + colRandB * 0.85);
                float dashCellB = hash21(float2(colIdB + 31.0, floor(dashPhaseB)));
                float pixelNeedleB = needleSharpB * smoothstep(0.42, 0.92, dashCellB);

                // 按列哈希与水平色散位置为像素针分配原片五色（左侧偏青蓝、中轴偏冰白琥珀、右侧偏绯红琥珀）
                float hueBiasA = clamp(colRandA * 0.65 + (streamU * 0.28 + 0.5) * 0.35, 0.0, 1.0);
                float3 needleColorA = mix(
                    mix(prismElectricBlue, prismCyan, smoothstep(0.0, 0.32, hueBiasA)),
                    mix(prismAmber, prismCrimson, smoothstep(0.62, 1.0, hueBiasA)),
                    smoothstep(0.32, 0.68, hueBiasA)
                );
                needleColorA = mix(needleColorA, prismIceWhite, smoothstep(0.76, 0.98, colRandA) * 0.72);

                float hueBiasB = hash11(colIdB * 3.71 + 11.4);
                float3 needleColorB = mix(
                    mix(prismCyan, prismIceWhite, smoothstep(0.0, 0.50, hueBiasB)),
                    mix(prismAmber, prismCrimson, smoothstep(0.50, 1.0, hueBiasB)),
                    smoothstep(0.38, 0.65, hueBiasB)
                );

                float3 pixelNeedleRgb = needleColorA * pixelNeedleA * 1.48 + needleColorB * pixelNeedleB * 1.15;

                // 瓦解前沿彩色碎点带
                float frontBand = exp(-pow((uv.y - dissolveFrontY) * 18.0, 2.0));
                float grainCell = valueNoise(float2(uv.x * 58.0, uv.y * 46.0 - act1 * 12.0));
                float breakupSpark = frontBand * smoothstep(0.36, 0.86, grainCell) * act1Env;
                float frontHue = hash21(floor(uv * 78.0));
                float3 breakupColor = mix(
                    mix(prismCyan, prismElectricBlue, smoothstep(0.0, 0.45, frontHue)),
                    mix(prismAmber, prismCrimson, smoothstep(0.55, 1.0, frontHue)),
                    smoothstep(0.35, 0.65, frontHue)
                );

                // 径向引力汇聚拖尾（radialTrailColor / radialPulse）强化向奇点坠落速度感
                float pullAngle = atan(toCore.y, toCore.x);
                float radialMask = exp(-coreDist * 1.85) * smoothstep(0.025, 0.15, coreDist)
                    * smoothstep(dissolveFrontY - 0.12, dissolveFrontY + 0.08, uv.y);
                float radialPulse = 0.55 + 0.45 * sin(coreDist * 28.0 + flowSpeed * 1.35);
                float radialR = pow(max(sin(pullAngle * 26.0 + 0.18) * 0.5 + 0.5, 0.0), 4.6) * radialPulse;
                float radialG = pow(max(sin(pullAngle * 28.0) * 0.5 + 0.5, 0.0), 4.8) * radialPulse;
                float radialB = pow(max(sin(pullAngle * 26.0 - 0.18) * 0.5 + 0.5, 0.0), 4.6) * radialPulse;
                float3 radialTrailColor = prismCrimson * radialR * 0.88
                    + prismAmber * radialG * 0.82
                    + mix(prismCyan, prismElectricBlue, 0.45) * radialB * 0.94;

                accumRgb += pixelNeedleRgb * (inFunnel * act1Env * 1.38)
                          + radialTrailColor * (radialMask * act1Env * 0.96)
                          + breakupColor * (breakupSpark * 1.08);
            }

            // =================================================================
            // 底部奇点能量核 + 全宽扇形棱镜折射光幕 + 底缘彩色散景光斑（p ≈ 0.44 达峰）
            // =================================================================
            float coreRise = smoothstep(0.08, 0.44, p);
            float coreDecay = 1.0 - smoothstep(0.44, 0.68, p);
            float coreEnv = coreRise * coreDecay;
            if (coreEnv > 0.001) {
                float coreBright = exp(-coreDist * coreDist * 30.0);
                float coreHalo = exp(-coreDist * coreDist * 3.8);

                // 全宽扇形棱镜折射光幕：左上微青蓝、右上暖琥珀金、底核纯白
                float rayAngle = atan(toCore.y, toCore.x);
                float fanUpMask = smoothstep(0.18, -0.35, toCore.y) * exp(-coreDist * 1.45);
                float fanSideMix = smoothstep(-0.42, 0.42, uv.x - corePos.x);
                float3 fanTint = mix(
                    mix(prismElectricBlue, prismCyan, 0.65),
                    mix(prismAmber, float3(1.00, 0.56, 0.20), 0.35),
                    fanSideMix
                );
                float fanRays = pow(max(sin(rayAngle * 16.0 + uTime * 1.1) * 0.5 + 0.5, 0.0), 3.0) * 0.55
                              + pow(max(cos(rayAngle * 24.0 - uTime * 0.7) * 0.5 + 0.5, 0.0), 4.0) * 0.45;
                float rayMask = exp(-coreDist * 1.85) * smoothstep(0.02, 0.14, coreDist);

                float3 coreWhite = float3(1.00, 0.98, 0.93);
                float3 coreAmber = float3(1.00, 0.70, 0.26);

                // 底缘晶莹彩色圆形散景光点
                float edgeB1 = bokehDisc(uv, float2(0.18, 0.91), 0.042, aspect);
                float edgeB2 = bokehDisc(uv, float2(0.32, 0.87), 0.028, aspect);
                float edgeB3 = bokehDisc(uv, float2(0.69, 0.88), 0.032, aspect);
                float edgeB4 = bokehDisc(uv, float2(0.83, 0.92), 0.044, aspect);
                float3 edgeBokehRgb = prismCyan * (edgeB1 * 0.48)
                                    + prismIceWhite * (edgeB2 * 0.42)
                                    + prismAmber * (edgeB3 * 0.52)
                                    + prismCrimson * (edgeB4 * 0.44);

                accumRgb += coreWhite * (coreBright * coreEnv * 1.55)
                          + coreAmber * (coreHalo * coreEnv * 0.82)
                          + fanTint * ((fanUpMask * 0.48 + fanRays * rayMask * 0.72) * coreEnv)
                          + edgeBokehRgb * coreEnv;
            }

            // =================================================================
            // 两幕交接能量守恒微光引燃桥（0.40 -> 0.48）：消除像素针收束至胶片亮起瞬间的亮度跳变与暗帧空窗
            // =================================================================
            float actBridgeEnv = smoothstep(0.40, 0.44, p) * (1.0 - smoothstep(0.44, 0.48, p));
            if (actBridgeEnv > 0.001) {
                float bridgeT = clamp((p - 0.40) / 0.08, 0.0, 1.0);
                float bridgeRadial = exp(-length((uv - float2(0.50, mix(0.76, 0.50, bridgeT))) * float2(aspect, 1.0)) * 2.10);
                float bridgeSweep = exp(-pow((uv.y - mix(0.84, 0.46, bridgeT)) * 4.2, 2.0));
                float3 amberIgnition = mix(float3(1.00, 0.66, 0.22), float3(1.00, 0.93, 0.76), bridgeRadial);
                accumRgb += amberIgnition * ((bridgeRadial * 0.48 + bridgeSweep * 0.34) * actBridgeEnv);
                veilAlpha = max(veilAlpha, actBridgeEnv * 0.26);
            }

            // =================================================================
            // 第二幕（0.44 -> 1.00）：3D 倾斜 35mm 琥珀电影胶片 + 齿孔体积丁达尔光束 + 失焦副胶片 + 暖白显影光波
            // =================================================================
            if (act2Env > 0.001) {
                // 1. 构造带 3D 倾角（-26° -> -3° -> 0°）的 35mm 琥珀电影胶片局部坐标系（filmUV）
                float tiltEase = smoothstep(0.0, 0.74, act2);
                float settleEase = 1.0 - smoothstep(0.74, 1.0, act2);
                float tiltDeg = mix(-26.0, -3.0, tiltEase) * settleEase;
                float tiltRad = tiltDeg * 0.01745329;

                float2 centered = (uv - float2(0.50, 0.50)) * float2(aspect, 1.0);
                float2 rotFilm = rot2d(centered, tiltRad);
                float filmScale = mix(0.84, 1.06, smoothstep(0.0, 0.85, act2));
                float perspFactor = 1.0 + rotFilm.x * 0.16 * (1.0 - tiltEase);
                float2 filmUV = rotFilm / max(filmScale * perspFactor, 0.45);

                // 2. Inigo Quilez sdRoundedBox 雕刻 35mm 上下双排齿孔、画格分隔竖条与琥珀赛璐珞基底
                float filmStripVis = act2Env * (1.0 - smoothstep(0.68, 0.96, act2));
                float inStripY = 1.0 - smoothstep(0.432, 0.448, abs(filmUV.y));
                float inRailY = smoothstep(0.258, 0.272, abs(filmUV.y)) * inStripY;
                float sprocket = sampleSprocketOpen(filmUV, 0.006);

                // 两侧画格分隔竖条（Frame Dividers）与中央画格内窗
                float frameDivLeft  = 1.0 - smoothstep(0.018, 0.030, abs(filmUV.x + 0.375));
                float frameDivRight = 1.0 - smoothstep(0.018, 0.030, abs(filmUV.x - 0.375));
                float frameDivOuter = 1.0 - smoothstep(0.018, 0.030, abs(abs(filmUV.x) - 1.06));
                float frameDivider = clamp(frameDivLeft + frameDivRight + frameDivOuter, 0.0, 1.0) * inStripY;
                float innerWindow = (1.0 - smoothstep(0.245, 0.262, abs(filmUV.y)))
                                  * (1.0 - smoothstep(0.355, 0.372, abs(filmUV.x)));

                // 暖琥珀赛璐珞基底（#E06D18 -> #F79B34）+ 胶片药膜精细银盐颗粒（Fine Halide Grain，Kodak Portra / Vision3 暗房实体质感）
                float amberGrad = clamp(0.5 + filmUV.y * 0.8 + sin(filmUV.x * 2.2) * 0.15, 0.0, 1.0);
                float3 amberDeep   = float3(0.878, 0.427, 0.094); // #E06D18
                float3 amberBright = float3(0.969, 0.608, 0.204); // #F79B34
                float grainCadence = floor(uTime * 18.0);
                float halideFine = hash21(floor(filmUV * 260.0) + float2(grainCadence * 13.7, grainCadence * 7.3));
                float halideClump = valueNoise(filmUV * 96.0 + float2(grainCadence * 0.37, -grainCadence * 0.29));
                float halideGrain = ((halideFine - 0.5) * 0.65 + (halideClump - 0.5) * 0.35);
                float3 amberFilmColor = clamp(
                    mix(amberDeep, amberBright, amberGrad) + float3(halideGrain * 0.085, halideGrain * 0.068, halideGrain * 0.042),
                    0.0,
                    1.0
                );

                // 实体胶片边条与分隔框遮罩（齿孔挖空）
                float celluloidSolid = clamp((inRailY + frameDivider * 0.92) * (1.0 - sprocket * 0.96), 0.0, 1.0);
                // 齿孔内壁微弱炽金边缘反光
                float sprocketRim = smoothstep(0.05, 0.55, sprocket) * (1.0 - smoothstep(0.55, 0.95, sprocket));
                // 胶片中央画格暗房琥珀负片微雾（在显影光波扫过前呈现琥珀底片感）
                float washProgress = clamp((act2 - 0.58) / 0.36, 0.0, 1.0);
                float negVeilFade = 1.0 - smoothstep(0.15, 0.95, washProgress);
                float darkFilmBg = (1.0 - innerWindow * (1.0 - negVeilFade * 0.72)) * filmStripVis;
                veilAlpha = max(veilAlpha, darkFilmBg * 0.88 * (1.0 - smoothstep(0.76, 0.999, p)));

                // 3. 屏幕空间齿孔体积丁达尔光束（sprocketGodRays）：5 步轻量定长射线步进
                float2 backlightUv = float2(0.47 + 0.07 * act2, 0.44 - 0.05 * act2);
                float2 backlightLocal = rot2d((backlightUv - float2(0.50, 0.50)) * float2(aspect, 1.0), tiltRad) / max(filmScale, 0.45);
                // 齿孔边缘微倒角高光（解析方向偏移采样，零屏幕偏导，还原 35mm 冲孔切面受背光掠射反光）
                float2 toBacklightVec = backlightLocal - filmUV;
                float2 toBacklightDir = toBacklightVec / max(length(toBacklightVec), 0.001);
                float sprocketBevelSample = sampleSprocketOpen(filmUV - toBacklightDir * 0.009, 0.006);
                float sprocketBevel = clamp((sprocketBevelSample - sprocket) * 1.45, 0.0, 1.0) * inRailY;
                float2 rayDelta = (backlightLocal - filmUV) * 0.165;
                float godRayAccum = 0.0;
                float rayWeight = 1.0;
                float2 raySample = filmUV;
                for (int i = 0; i < 5; i++) {
                    raySample += rayDelta;
                    float holeSample = sampleSprocketOpen(raySample, 0.012);
                    godRayAccum += holeSample * rayWeight;
                    rayWeight *= 0.74;
                }
                float rayDistAtten = exp(-length(filmUV - backlightLocal) * 0.95);
                float sprocketGodRays = clamp(godRayAccum * 0.42 * rayDistAtten, 0.0, 1.35) * filmStripVis;

                float3 goldenCream = float3(1.00, 0.93, 0.74);
                float3 warmAmberRay = float3(1.00, 0.68, 0.24);
                float3 godRayRgb = mix(warmAmberRay, goldenCream, clamp(sprocketGodRays * 0.75, 0.0, 1.0)) * (sprocketGodRays * 1.28);

                // 4. 远景与前景失焦模糊副胶片带（bgFilmstrip / fgFilmstrip）营造电影 3D 纵深
                float2 bgFilmstrip = evalParallaxFilmstrip(
                    uv,
                    float2(0.38 + act2 * 0.10, 0.34 - act2 * 0.06),
                    aspect,
                    0.29 - act2 * 0.08,
                    1.42,
                    0.065
                );
                float2 fgFilmstrip = evalParallaxFilmstrip(
                    uv,
                    float2(0.72 - act2 * 0.14, 0.78 + act2 * 0.05),
                    aspect,
                    -0.58 + act2 * 0.12,
                    1.68,
                    0.095
                );
                float3 parallaxFilmRgb = amberDeep * (bgFilmstrip.x * 0.26 + fgFilmstrip.x * 0.22) * filmStripVis
                                       + warmAmberRay * (bgFilmstrip.y * 0.30 + fgFilmstrip.y * 0.26) * filmStripVis;

                // 5. 柔和浅景深圆形散景光斑（circularBokeh / bokehDisc）+ 少量大光圈六边形球差散景（bokehHexOrb）
                float bokehDrift = act2 * 0.13;
                float bokehFade = smoothstep(0.44, 0.56, p) * (1.0 - smoothstep(0.86, 0.999, p));
                float cb1 = circularBokeh(uv, float2(0.18, 0.76 - bokehDrift * 1.1), 0.135, aspect);
                float cb2 = circularBokeh(uv, float2(0.82, 0.26 - bokehDrift * 0.8), 0.148, aspect);
                float cb3 = circularBokeh(uv, float2(0.26, 0.24 - bokehDrift * 0.7), 0.092, aspect);
                float cb4 = bokehDisc(uv, float2(0.74, 0.72 - bokehDrift * 1.2), 0.084, aspect);
                float hb1 = bokehHexOrb(uv, float2(0.44, 0.32 - bokehDrift * 0.9), 0.072, aspect, 0.24);
                float hb2 = bokehHexOrb(uv, float2(0.62, 0.66 - bokehDrift * 1.0), 0.078, aspect, -0.32);

                float3 bokehWarm = float3(1.00, 0.76, 0.38);
                float3 bokehPearl = float3(1.00, 0.95, 0.86);
                float3 bokehRgb = bokehWarm * ((cb1 * 0.38 + cb2 * 0.34 + cb4 * 0.32 + hb2 * 0.24) * bokehFade)
                                + bokehPearl * ((cb3 * 0.30 + hb1 * 0.26) * bokehFade);

                // 6. 暖白显影液态光波（developWash / sweepVolumetric，act2 ∈ [0.58, 0.94] 横扫点亮中央画格）
                float diagCoord = uv.x * 0.76 + (1.0 - uv.y) * 0.44;
                float washFront = mix(-0.22, 1.38, washProgress);
                float distWash = diagCoord - washFront;
                float washEnv = smoothstep(0.56, 0.64, act2) * (1.0 - smoothstep(0.88, 0.98, act2));
                float sweepVolumetric = exp(-pow(distWash * 3.4, 2.0)) * washEnv;
                float developWashCore = exp(-pow(distWash * 9.0, 2.0)) * washEnv;
                float developWash = clamp(developWashCore * 0.95 + sweepVolumetric * 0.56, 0.0, 1.25);

                // 合成第二幕：琥珀胶片本体 + 细银盐颗粒负片窗 + 齿孔亮光/微倒角高光 + 体积丁达尔光束 + 失焦副胶片 + 散景 + 显影光波
                float3 bevelHighlightColor = float3(1.00, 0.96, 0.84);
                float3 emulsionGrainTint = float3(0.98, 0.78, 0.52) * max(halideGrain, 0.0) * (innerWindow * negVeilFade * 0.24 * filmStripVis);
                float3 filmBodyRgb = amberFilmColor * (celluloidSolid * 0.78 + innerWindow * negVeilFade * 0.16) * filmStripVis
                                   + goldenCream * ((sprocket * 0.62 + sprocketRim * 0.85) * filmStripVis)
                                   + bevelHighlightColor * (sprocketBevel * 0.72 * filmStripVis)
                                   + emulsionGrainTint;
                float3 developWashRgb = mix(goldenCream, float3(1.00, 0.99, 0.96), clamp(developWashCore, 0.0, 1.0)) * (developWash * 1.15);

                accumRgb += filmBodyRgb + godRayRgb + parallaxFilmRgb + bokehRgb + developWashRgb;
            }

            // 合成暗房深空基底与发光层，并在尾段平滑归零，确保 p -> 0.999 无缝零跳变落定到清晰成片
            float3 darkBase = float3(0.022, 0.018, 0.024);
            float tailFade = 1.0 - smoothstep(0.915, 0.999, p);
            float3 settledAccumRgb = accumRgb * tailFade;
            float glowLum = clamp(max(settledAccumRgb.r, max(settledAccumRgb.g, settledAccumRgb.b)), 0.0, 1.0);
            float finalAlpha = clamp(max(veilAlpha * tailFade, glowLum * 0.94), 0.0, 0.96);

            float3 mixedRgb = mix(darkBase, clamp(settledAccumRgb, 0.0, 1.0), clamp(glowLum / max(finalAlpha, 0.001), 0.0, 1.0));
            // 叠加高频三角分布抖动（0.018 OLED 暗部消色带系数）彻底消除 8-bit 灰阶色带
            float n1 = hash21(floor(fragCoord) + float2(7.0, 23.0));
            float n2 = hash21(floor(fragCoord) + float2(59.0, 17.0));
            float dither = (n1 - n2) * (0.018 * 0.25);
            mixedRgb = clamp(mixedRgb + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = mixedRgb * finalAlpha;
            return half4(half3(premulRgb), half(finalAlpha));
        }
    """

    /** 将外部传入的动画进度安全钳位在 [0f, 1f]。 */
    fun clampProgress(progress: Float): Float = progress.coerceIn(0f, 1f)

    /** 校验是否已到达 100% 归零退出态（`progress >= 0.999f`）。 */
    fun isCompleteAndZeroed(progress: Float): Boolean = clampProgress(progress) >= COMPLETION_ZERO_THRESHOLD

    /**
     * 第一幕「漏斗引力 RGB 像素针瀑布 + 底部奇点」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.00f, 0.44f]`）。
     */
    fun computeAct1Progress(progress: Float): Float {
        val p = clampProgress(progress)
        return (p / ACT1_END_PROGRESS).coerceIn(0f, 1f)
    }

    /**
     * 第二幕「3D 倾斜 35mm 琥珀电影胶片齿孔体积光与显影光波」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.44f, 1.00f]`）。
     */
    fun computeAct2Progress(progress: Float): Float {
        val p = clampProgress(progress)
        return ((p - ACT1_END_PROGRESS) / (1f - ACT1_END_PROGRESS)).coerceIn(0f, 1f)
    }

    /**
     * 第一幕 RGB 像素针漏斗瀑布包络强度（`0f..1f`，`progress >= 0.999f` 时严格为 0）。
     */
    fun computeAct1Intensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (p >= COMPLETION_ZERO_THRESHOLD) return 0f
        return (smoothstep(0f, 0.032f, p) * (1f - smoothstep(0.39f, 0.49f, p))).coerceIn(0f, 1f)
    }

    /**
     * 底部炽白-琥珀金能量奇点强度（在两幕交界 `p ≈ 0.44f` 处达到峰值 `1.0f`，`p >= 0.999f` 时严格归零）。
     */
    fun computeEnergyCoreIntensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (p >= COMPLETION_ZERO_THRESHOLD) return 0f
        return (smoothstep(0.08f, ACT1_END_PROGRESS, p) * (1f - smoothstep(ACT1_END_PROGRESS, 0.68f, p))).coerceIn(0f, 1f)
    }

    /**
     * 第二幕 35mm 琥珀胶片与齿孔体积光束显影强度（`progress >= 0.999f` 时严格归零）。
     */
    fun computeAct2RebuildIntensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (p >= COMPLETION_ZERO_THRESHOLD) return 0f
        return (smoothstep(0.40f, 0.48f, p) * (1f - smoothstep(0.90f, COMPLETION_ZERO_THRESHOLD, p))).coerceIn(0f, 1f)
    }

    /**
     * 两幕交接能量守恒微光引燃桥强度（覆盖 `progress ∈ [0.40f, 0.48f]`，在 `0.44f` 分界处达峰 `1.0f`，
     * 区间外及 `progress >= 0.999f` 时严格为 `0f`）。
     */
    fun computeActTransitionBridgeIntensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (p >= COMPLETION_ZERO_THRESHOLD) return 0f
        return (smoothstep(ACT_TRANSITION_BRIDGE_START, ACT1_END_PROGRESS, p) *
            (1f - smoothstep(ACT1_END_PROGRESS, ACT_TRANSITION_BRIDGE_END, p))).coerceIn(0f, 1f)
    }

    /**
     * 画框外围呼应光晕综合强度（用于联动 3D 画框外圈暖金柔光与背景照片主色光晕，`p >= 0.999f` 严格为 0）。
     */
    fun computeOuterAuraHaloIntensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (p >= COMPLETION_ZERO_THRESHOLD) return 0f
        val core = computeEnergyCoreIntensity(p)
        val act2 = computeAct2RebuildIntensity(p)
        val act1 = computeAct1Intensity(p)
        return (act1 * 0.42f + core * 0.96f + act2 * 0.72f).coerceIn(0f, 1f)
    }

    /**
     * 画框在第一幕漏斗引力吸聚时的微弱 3D 捏缩/呼吸缩放系数（`0.976f..1.0f`），
     * 在 `progress = 0f` 或 `progress >= 0.999f` 时严格等于 `1.0f`。
     */
    fun computeFramePinchScale(progress: Float): Float {
        val p = clampProgress(progress)
        if (p <= 0f || p >= COMPLETION_ZERO_THRESHOLD) return 1f
        val pinchEnv = smoothstep(0.02f, 0.30f, p) * (1f - smoothstep(0.38f, 0.64f, p))
        return (1f - 0.024f * pinchEnv).coerceIn(0.97f, 1f)
    }

    /**
     * 第二幕 35mm 琥珀电影胶片 3D 倾角（度）：从 `-26°` 平滑归正至 `-3° -> 0°`。
     */
    fun computeFilmstripTiltDeg(progress: Float): Float {
        val act2 = computeAct2Progress(progress)
        val tiltEase = smoothstep(0f, 0.74f, act2)
        val settleEase = 1f - smoothstep(0.74f, 1f, act2)
        return ((-26f) + (23f * tiltEase)) * settleEase
    }

    /**
     * 照片正文随第二幕显影光波由暗琥珀负片平滑浮现为全彩高清正片的显影完成度（`0f..1f`），
     * 在 `act2 ∈ [0.58, 0.94]` 间单调递增并在 `progress >= 0.999f` 时严格等于 `1.0f`。
     */
    fun computeDevelopWashReveal(progress: Float): Float {
        val p = clampProgress(progress)
        if (p >= COMPLETION_ZERO_THRESHOLD) return 1f
        val act2 = computeAct2Progress(p)
        return smoothstep(0.56f, 0.95f, act2).coerceIn(0f, 1f)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /** 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。 */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean =
        AgslRuntimeGuard.isAgslSupported(sdkInt)

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /** API 33 以下安全回退构造入口：不支持时返回 `null`。 */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? =
        AgslRuntimeGuard.createRuntimeShaderOrNull(SOURCE, sdkInt)
}
