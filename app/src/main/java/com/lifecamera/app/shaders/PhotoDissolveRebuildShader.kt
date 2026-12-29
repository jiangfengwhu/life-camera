package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import org.intellij.lang.annotations.Language

/**
 * 复刻 `docs/照片动画.mp4` 两幕式电影级「消融粒子流 → 光束散景再重建」原生 AGSL 着色器：
 * - 严守 Android 13+ AGSL 生产红线：minSdk = 33、零 dFdx/dFdy、严格 Premultiplied Alpha、8-bit 抖动；
 * - 总时长 1800ms（由 [TOTAL_DURATION_MS] 定义），全程 60fps 丝滑无卡顿：
 *   - **第一幕 · 消融粒子流（`progress ∈ [0.00, 0.46)`，约 828ms）**：
 *     刚拍下的画面自底向上逐步消融瓦解，化作高密度 **RGB 棱镜色散流光粒子束**（绯红/琥珀/青/电蓝四色棱镜丝线与径向引力汇聚拖尾），
 *     汇聚向画框中下部明亮的**暖白/琥珀金能量光核**，伴随柔和放射状棱镜光线与微光散景；
 *   - **第二幕 · 光束与散景再重建（`progress ∈ [0.46, 1.00)`，约 972ms）**：
 *     从发光能量核顺势在 3D 画框内展开，一道穿透画面的**暖金琥珀斜向体积光束扫光（volumetric light sweep）**
 *     与柔和漂浮的**六边形球差散景光斑（bokeh orbs）**扫过画框，完整高清照片从光影中清晰重建显影出来；
 *   - **零残留完成契约**：当 `progress >= 0.999` 时立即早退返回全透明 `half4(0.0)`，所有粒子、光束与散景层 100% 归零退出。
 */
object PhotoDissolveRebuildShader {

    /** 两幕式消融再重建总时长（毫秒）。 */
    const val TOTAL_DURATION_MS: Int = 1800

    /** 第一幕（消融粒子流汇聚能量光核）结束 / 第二幕（光束散景再重建）起始分界进度。 */
    const val ACT1_END_PROGRESS: Float = 0.46f

    /** 完成归零阈值：大于等于此值时所有粒子、光核、体积光束与散景层必须严格归零。 */
    const val COMPLETION_ZERO_THRESHOLD: Float = 0.999f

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

        // Inigo Quilez 2D 正六边形有向距离场（用于模拟大光圈 6 叶片光学散景光斑）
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
            float c = cos(rot);
            float s = sin(rot);
            float2 rp = float2(d.x * c - d.y * s, d.x * s + d.y * c);
            float sd = sdHexagon(rp, radius * 0.86);
            float softEdge = max(radius * 0.14, 0.004);
            float fill = 1.0 - smoothstep(-softEdge, softEdge * 0.65, sd);
            float sphericalRing = exp(-pow((sd + radius * 0.10) / max(radius * 0.15, 0.0035), 2.0)) * 0.52;
            return clamp(fill * 0.60 + sphericalRing, 0.0, 1.0);
        }

        // 柔和圆形散景光斑（带微弱球差光学亮环）
        float bokehDisc(float2 uv, float2 center, float radius, float aspect) {
            float2 d = (uv - center) * float2(aspect, 1.0);
            float dist = length(d);
            float fill = 1.0 - smoothstep(radius * 0.52, radius, dist);
            float rim = exp(-pow((dist - radius * 0.80) / max(radius * 0.16, 0.004), 2.0)) * 0.48;
            return clamp(fill * 0.64 + rim, 0.0, 1.0);
        }

        half4 main(float2 fragCoord) {
            float p = clamp(uProgress, 0.0, 1.0);
            if (p >= 0.999) {
                return half4(0.0, 0.0, 0.0, 0.0);
            }

            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float aspect = res.x / res.y;

            // 两幕归一化进度：Act 1 [0.00, 0.46] 消融粒子流（~828ms）；Act 2 [0.46, 1.00] 光束散景再重建（~972ms）
            float act1 = clamp(p / 0.46, 0.0, 1.0);
            float act2 = clamp((p - 0.46) / 0.54, 0.0, 1.0);

            float act1Env = (1.0 - smoothstep(0.40, 0.52, p)) * smoothstep(0.0, 0.035, p);
            float act2Env = smoothstep(0.42, 0.50, p) * (1.0 - smoothstep(0.88, 0.999, p));

            // 底部中央暖白/琥珀金能量光核坐标
            float2 corePos = float2(0.50, 0.85);
            float2 toCore = (uv - corePos) * float2(aspect, 1.0);
            float coreDist = length(toCore);

            float3 accumRgb = float3(0.0);
            float veilAlpha = 0.0;

            // =================================================================
            // 第一幕（0.00 -> 0.46）：自底向上消融 + 高密度四色 RGB 棱镜色散粒子流与径向引力汇聚拖尾
            // =================================================================
            if (act1Env > 0.001) {
                // 消融前锋自底部 0.96 向上推进至顶部 0.05
                float dissolveNoise = valueNoise(float2(uv.x * 18.0, uv.y * 14.0 + uTime * 2.4));
                float dissolveFrontY = mix(0.96, 0.05, act1) + (dissolveNoise - 0.5) * 0.085;

                // 已消融的下方区域逐步沉入纯黑深空，凸显高对比度 RGB 棱镜色散丝线
                float dissolvedRegion = smoothstep(dissolveFrontY - 0.08, dissolveFrontY + 0.055, uv.y);
                float darkChamber = mix(0.34, 0.94, smoothstep(0.0, 0.62, act1));
                veilAlpha = max(veilAlpha, dissolvedRegion * darkChamber * act1Env);

                // 消融前沿棱镜色散破碎粒子带（清晰呈现自底向上瓦解的红/琥珀/青/电蓝碎点）
                float frontBand = exp(-pow((uv.y - dissolveFrontY) * 16.5, 2.0));
                float grainCell = valueNoise(float2(uv.x * 52.0, uv.y * 44.0 - act1 * 11.0));
                float breakupSpark = frontBand * smoothstep(0.38, 0.88, grainCell) * act1Env;

                // 漏斗形汇聚坐标：粒子自上而下向 corePos(0.50, 0.85) 弯曲加速收缩
                float tVert = clamp((corePos.y - uv.y) / 0.84, 0.0, 1.0);
                float funnelWidth = mix(0.042, 0.38, pow(tVert, 0.70));
                float streamU = (uv.x - corePos.x) / max(funnelWidth, 0.028);
                float inFunnel = exp(-streamU * streamU * 1.25) * smoothstep(0.0, 0.055, corePos.y - uv.y) *
                                 smoothstep(dissolveFrontY - 0.16, dissolveFrontY + 0.07, uv.y);

                // 高密度四通道 RGB 棱镜色散粒子丝线（绯红/琥珀/青/电蓝错位排布，30fps 下棱镜丝线感清晰突出）
                float flowSpeed = uTime * 4.2 + act1 * 11.5;
                float warpField = valueNoise(float2(streamU * 7.5, uv.y * 10.5 - flowSpeed * 0.42)) * 3.4;
                float laneCrimson = sin(streamU * 34.0 + 1.05 + warpField);
                float laneAmber   = sin(streamU * 38.0 + 0.20 + warpField * 1.06);
                float laneCyan    = sin(streamU * 36.0 - 0.65 + warpField * 0.94);
                float laneBlue    = sin(streamU * 32.0 - 1.35 + warpField * 1.12);

                float streakCrimson = pow(max(laneCrimson * 0.5 + 0.5, 0.0), 3.3)
                    * (0.48 + 0.52 * hash21(float2(floor(streamU * 18.0), floor(uv.y * 28.0 - flowSpeed))));
                float streakAmber = pow(max(laneAmber * 0.5 + 0.5, 0.0), 3.5)
                    * (0.46 + 0.54 * hash21(float2(floor(streamU * 19.0 + 3.0), floor(uv.y * 30.0 - flowSpeed * 1.08))));
                float streakCyan = pow(max(laneCyan * 0.5 + 0.5, 0.0), 3.3)
                    * (0.48 + 0.52 * hash21(float2(floor(streamU * 18.0 + 7.0), floor(uv.y * 28.0 - flowSpeed * 1.16))));
                float streakBlue = pow(max(laneBlue * 0.5 + 0.5, 0.0), 3.4)
                    * (0.46 + 0.54 * hash21(float2(floor(streamU * 17.0 + 11.0), floor(uv.y * 26.0 - flowSpeed * 1.24))));

                // 径向引力汇聚拖尾（radialTrail）：沿核心极角向能量核高速拉丝汇聚，强化棱镜色散对比度
                float pullAngle = atan(toCore.y, toCore.x);
                float radialMask = exp(-coreDist * 1.75) * smoothstep(0.03, 0.16, coreDist)
                    * smoothstep(dissolveFrontY - 0.12, dissolveFrontY + 0.10, uv.y);
                float radialPulse = 0.55 + 0.45 * sin(coreDist * 26.0 + flowSpeed * 1.45);
                float radialTrailR = pow(max(sin(pullAngle * 22.0 + 0.18 + warpField * 0.35) * 0.5 + 0.5, 0.0), 4.2) * radialPulse;
                float radialTrailG = pow(max(sin(pullAngle * 24.0 + warpField * 0.32) * 0.5 + 0.5, 0.0), 4.5) * radialPulse;
                float radialTrailB = pow(max(sin(pullAngle * 22.0 - 0.18 + warpField * 0.38) * 0.5 + 0.5, 0.0), 4.2) * radialPulse;

                float3 prismCrimson      = float3(1.00, 0.26, 0.22);
                float3 prismAmber        = float3(1.00, 0.76, 0.28);
                float3 prismCyan         = float3(0.18, 0.88, 1.00);
                float3 prismElectricBlue = float3(0.28, 0.54, 1.00);

                float3 streamColor = prismCrimson * streakCrimson * 1.18
                    + prismAmber * streakAmber * 1.08
                    + prismCyan * streakCyan * 1.22
                    + prismElectricBlue * streakBlue * 1.12;

                float3 radialTrailColor = prismCrimson * radialTrailR * 0.92
                    + prismAmber * radialTrailG * 0.84
                    + mix(prismCyan, prismElectricBlue, 0.45) * radialTrailB * 0.98;

                // 消融前沿四色棱镜碎点叠加
                float frontHue = hash21(floor(uv * 72.0));
                float3 breakupColor = mix(
                    mix(prismCyan, prismElectricBlue, smoothstep(0.0, 0.45, frontHue)),
                    mix(prismAmber, prismCrimson, smoothstep(0.55, 1.0, frontHue)),
                    smoothstep(0.35, 0.65, frontHue)
                );
                accumRgb += streamColor * (inFunnel * act1Env * 1.42)
                          + radialTrailColor * (radialMask * act1Env * 1.15)
                          + breakupColor * (breakupSpark * 1.18);
            }

            // =================================================================
            // 能量光核与放射状光线（跨越 Act 1 后半至 Act 2 初段，在 p ≈ 0.46 达峰）
            // =================================================================
            float coreRise = smoothstep(0.10, 0.46, p);
            float coreDecay = 1.0 - smoothstep(0.46, 0.72, p);
            float coreEnv = coreRise * coreDecay;
            if (coreEnv > 0.001) {
                float coreBright = exp(-coreDist * coreDist * 26.0);
                float coreHalo = exp(-coreDist * coreDist * 4.2);
                // 放射状光线与棱镜衍射光斑
                float rayAngle = atan(toCore.y, toCore.x);
                float rays = pow(max(sin(rayAngle * 14.0 + uTime * 1.2) * 0.5 + 0.5, 0.0), 3.0) * 0.55
                           + pow(max(cos(rayAngle * 22.0 - uTime * 0.8) * 0.5 + 0.5, 0.0), 4.0) * 0.45;
                float rayMask = exp(-coreDist * 2.1) * smoothstep(0.02, 0.14, coreDist);

                float3 coreWhite = float3(1.00, 0.97, 0.90);
                float3 coreAmber = float3(1.00, 0.72, 0.30);
                float3 prismRay = mix(float3(0.32, 0.82, 1.00), float3(1.00, 0.52, 0.22), 0.5 + 0.5 * sin(rayAngle * 6.0));

                accumRgb += coreWhite * (coreBright * coreEnv * 1.45)
                          + coreAmber * (coreHalo * coreEnv * 0.78)
                          + prismRay * (rays * rayMask * coreEnv * 0.65);
            }

            // =================================================================
            // 第二幕（0.46 -> 1.00）：暖金琥珀斜向体积光束扫光 + 漂浮散景光斑再重建
            // =================================================================
            if (act2Env > 0.001) {
                // 斜向体积光束主轴：自画框左下/中下部斜向右上推进扫过整张照片
                float diagCoord = uv.x * 0.58 + (1.0 - uv.y) * 0.82;
                float sweepFront = mix(-0.18, 1.48, act2);

                // 光束尚未扫过的上方区域保持暗影，光束扫过后照片迅速清晰重建
                float unbuiltMask = smoothstep(sweepFront - 0.22, sweepFront + 0.20, diagCoord);
                float rebuildVeilFade = 1.0 - smoothstep(0.76, 0.999, p);
                veilAlpha = max(veilAlpha, unbuiltMask * 0.86 * rebuildVeilFade);

                // 暖金琥珀斜向体积光束（主光核 + 宽柔体积光晕 + 细腻光柱条纹）
                float distSweep = diagCoord - sweepFront;
                float sweepCore = exp(-pow(distSweep * 9.5, 2.0));
                float sweepVolumetric = exp(-pow(distSweep * 3.1, 2.0));
                float shaftCoord = uv.x * 0.82 - (1.0 - uv.y) * 0.58;
                float shafts = 0.68 + 0.32 * sin(shaftCoord * 18.0 + uTime * 1.4)
                                    * cos(shaftCoord * 9.0 - uTime * 0.9);

                float3 warmAmberBeam = float3(1.00, 0.66, 0.24);
                float3 goldenCream   = float3(1.00, 0.92, 0.72);
                float beamStrength = (sweepCore * 0.92 + sweepVolumetric * 0.52) * shafts * act2Env;
                accumRgb += mix(warmAmberBeam, goldenCream, clamp(sweepCore * 0.85, 0.0, 1.0)) * beamStrength;

                // 漂浮物理大光圈散景光斑（六边形球差亮环 sdHexagon Bokeh + 圆形柔和散景混合漂浮）
                float bokehDrift = act2 * 0.14;
                float b1 = bokehHexOrb(uv, float2(0.24, 0.74 - bokehDrift * 1.2), 0.085, aspect, 0.22);
                float b2 = bokehHexOrb(uv, float2(0.76, 0.62 - bokehDrift * 0.9), 0.108, aspect, -0.35);
                float b3 = bokehDisc(uv, float2(0.42, 0.36 - bokehDrift * 0.8), 0.068, aspect);
                float b4 = bokehHexOrb(uv, float2(0.68, 0.26 - bokehDrift * 1.1), 0.090, aspect, 0.48);
                float b5 = bokehDisc(uv, float2(0.28, 0.24 - bokehDrift * 0.6), 0.056, aspect);
                float b6 = bokehHexOrb(uv, float2(0.56, 0.78 - bokehDrift * 1.3), 0.072, aspect, -0.18);

                float bokehFade = smoothstep(0.46, 0.58, p) * (1.0 - smoothstep(0.85, 0.999, p));
                float3 bokehWarm = float3(1.00, 0.78, 0.42);
                float3 bokehPearl = float3(1.00, 0.95, 0.86);
                accumRgb += bokehWarm * ((b1 * 0.42 + b2 * 0.36 + b6 * 0.38) * bokehFade)
                          + bokehPearl * ((b3 * 0.34 + b4 * 0.30 + b5 * 0.28) * bokehFade);
            }

            // 合成暗影基底（纯黑曜石略带极克制琥珀暖影）与发光粒子/光束/散景层
            float3 darkBase = float3(0.024, 0.020, 0.028);
            float glowLum = clamp(max(accumRgb.r, max(accumRgb.g, accumRgb.b)), 0.0, 1.0);
            float tailFade = 1.0 - smoothstep(0.92, 0.999, p);
            float finalAlpha = clamp(max(veilAlpha, glowLum * 0.94) * tailFade, 0.0, 0.96);

            // 合并颜色：暗影区与发光层自然混合
            float3 mixedRgb = mix(darkBase, clamp(accumRgb, 0.0, 1.0), clamp(glowLum / max(finalAlpha, 0.001), 0.0, 1.0));
            // 叠加高频三角分布蓝/白噪声抖动（0.018 暗部消色带系数）彻底消除 OLED 8-bit 灰阶色带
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
     * 第一幕「自底向上消融 + RGB 棱镜色散粒子流」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.00f, 0.46f]`）。
     */
    fun computeAct1Progress(progress: Float): Float {
        val p = clampProgress(progress)
        return (p / ACT1_END_PROGRESS).coerceIn(0f, 1f)
    }

    /**
     * 第二幕「暖金体积光束扫光 + 散景再重建」归一化进度（`0f..1f`，覆盖 `progress ∈ [0.46f, 1.00f]`）。
     */
    fun computeAct2Progress(progress: Float): Float {
        val p = clampProgress(progress)
        return ((p - ACT1_END_PROGRESS) / (1f - ACT1_END_PROGRESS)).coerceIn(0f, 1f)
    }

    /**
     * 第一幕消融粒子流包络强度（`0f..1f`，`progress >= 0.999f` 时严格为 0）。
     */
    fun computeAct1Intensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (p >= COMPLETION_ZERO_THRESHOLD) return 0f
        return (smoothstep(0f, 0.035f, p) * (1f - smoothstep(0.40f, 0.52f, p))).coerceIn(0f, 1f)
    }

    /**
     * 暖白/琥珀金能量光核强度（在两幕交界 `p ≈ 0.46f` 处达到峰值，`p >= 0.999f` 时严格归零）。
     */
    fun computeEnergyCoreIntensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (p >= COMPLETION_ZERO_THRESHOLD) return 0f
        return (smoothstep(0.10f, ACT1_END_PROGRESS, p) * (1f - smoothstep(ACT1_END_PROGRESS, 0.72f, p))).coerceIn(0f, 1f)
    }

    /**
     * 第二幕暖金体积光束与漂浮散景再重建强度（`progress >= 0.999f` 时严格归零）。
     */
    fun computeAct2RebuildIntensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (p >= COMPLETION_ZERO_THRESHOLD) return 0f
        return (smoothstep(0.42f, 0.50f, p) * (1f - smoothstep(0.88f, COMPLETION_ZERO_THRESHOLD, p))).coerceIn(0f, 1f)
    }

    /**
     * 画框外围呼应光晕综合强度（用于联动 3D 画框外圈柔光与背景照片主色光晕，`p >= 0.999f` 严格为 0）。
     */
    fun computeOuterAuraHaloIntensity(progress: Float): Float {
        val p = clampProgress(progress)
        if (p >= COMPLETION_ZERO_THRESHOLD) return 0f
        val core = computeEnergyCoreIntensity(p)
        val act2 = computeAct2RebuildIntensity(p)
        val act1 = computeAct1Intensity(p)
        return (act1 * 0.45f + core * 0.95f + act2 * 0.68f).coerceIn(0f, 1f)
    }

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}
