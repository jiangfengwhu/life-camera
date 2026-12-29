package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 劳斯莱斯定制星空顶（Rolls-Royce Bespoke Starlight Headliner）物理光纤衍射微光 AGSL 着色器 v2：
 * - 严守 Android 13+ AGSL 生产红线：minSdk = 33、零 dFdx/dFdy、严格 Premultiplied Alpha、API 33 安全回退；
 * - 纯黑深丝绒顶棚基底（`#010102` 底噪，绝不发灰），叠合极克制的暗部微丝绒肌理与穹顶景深暗角；
 * - 物理光纤三层非周期旋转星点场（远景微尘星 + 中景清晰光纤点 + 极少数 4%~6% 高亮主星），
 *   配合无理角度旋转矩阵与高质量无周期哈希抖动彻底消除规则网格感；
 * - 普朗克黑体物理色温微偏移（冷白 9000K / 冰青 7500K / 柔金 4500K / 极淡玫瑰金 3800K）
 *   与独立相位双频黄金比例非周期呼吸微颤（自然光学微闪而非机械正弦）；
 * - 最亮主星叠加高锐度 Airy 核心与细若游丝的 4 芒光学光纤衍射微光（随设备微倾角与时间轻柔微闪，单元内无缝收敛）；
 * - 采用 Google Filament / Shadertoy 标准 `0.018` 三角形概率密度分布（TPDF）OLED 暗部防色带抖动。
 */
object StarlightHeadlinerShader {

    /** 标准 OLED 暗部三角形概率密度分布（TPDF）消色带抖动系数 */
    const val OLED_TPDF_DITHER_AMPLITUDE: Float = 0.018f

    /** 主星光纤密度阈值（~5.2% 细胞产出高亮主星，严格落在 4%~6% 区间） */
    const val HERO_STAR_DENSITY_THRESHOLD: Float = 0.948f

    /** 纯黑丝绒基底回退色（#010102） */
    val PURE_OBSIDIAN_FALLBACK: Color = Color(0xFF010102)

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform float2 uTilt;
        uniform float uDimAmount;
        uniform float uDevelopGlow;

        // 高质量无周期哈希（彻底消除低精度伪随机网格周期感）
        float hash21(float2 p) {
            float3 p3 = fract(float3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        float2 hash22(float2 p) {
            float3 p3 = fract(float3(p.xyx) * float3(0.1031, 0.1030, 0.0973));
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.xx + p3.yz) * p3.zy);
        }

        // 无理角 2D 旋转：打散多层星点网格轴向对齐
        float2 rotate2d(float2 v, float angle) {
            float c = cos(angle);
            float s = sin(angle);
            return float2(v.x * c - v.y * s, v.x * s + v.y * c);
        }

        // 双频黄金比例非周期呼吸微颤（自然光纤微闪，杜绝机械正弦同步感）
        float aperiodicTwinkle(float time, float baseSpeed, float rndA, float rndB) {
            float phaseA = rndA * 47.3 + rndB * 19.1;
            float phaseB = rndB * 61.7 + rndA * 11.3;
            float freqA = baseSpeed * (0.78 + rndA * 0.54);
            float freqB = freqA * 1.6180339;
            float wave = 0.64 * sin(time * freqA + phaseA) + 0.36 * sin(time * freqB + phaseB);
            return 0.78 + 0.22 * wave;
        }

        // 普朗克黑体色温物理分布：冷白 9000K / 冰青 7500K / 柔金 4500K / 极淡玫瑰金 3800K
        float3 samplePlanckStarColor(float tempKey) {
            float3 planck9000K = float3(0.925, 0.953, 1.000); // 冷白 9000K
            float3 planck7500K = float3(0.878, 0.957, 0.996); // 冰青 7500K
            float3 planck4500K = float3(1.000, 0.937, 0.820); // 柔金 4500K
            float3 planck3800K = float3(0.992, 0.867, 0.808); // 极淡玫瑰金 3800K

            if (tempKey < 0.38) {
                return mix(planck9000K, planck7500K, smoothstep(0.0, 0.38, tempKey));
            }
            if (tempKey < 0.80) {
                return mix(planck9000K, planck4500K, smoothstep(0.38, 0.80, tempKey));
            }
            return mix(planck4500K, planck3800K, smoothstep(0.80, 1.0, tempKey));
        }

        // 常规光纤星点层（远景微尘星 / 中景清晰光纤点）：返回 (亮度, 色温随机值)
        float2 opticalFiberLayer(
            float2 aspectUv,
            float gridScale,
            float rotAngle,
            float densityThreshold,
            float coreSize,
            float haloSize,
            float twinkleSpeed,
            float time,
            float seed
        ) {
            float2 p = rotate2d(aspectUv, rotAngle) * gridScale;
            float2 cell = floor(p);
            float2 local = fract(p) - 0.5;

            float rnd = hash21(cell + float2(seed, seed * 1.73));
            if (rnd < densityThreshold) {
                return float2(0.0, 0.0);
            }
            float2 jitter = (hash22(cell + float2(seed * 2.17, seed * 0.83)) - 0.5) * 0.72;
            float d = length(local - jitter);

            float rndB = hash21(cell + float2(13.7, seed * 4.19));
            float twinkle = aperiodicTwinkle(time, twinkleSpeed, rnd, rndB);

            // 针尖光纤 Airy 实心核心 + 极柔收敛光学微光晕
            float normCore = max(d / max(coreSize, 0.004), 0.0001);
            float normHalo = max(d / max(haloSize, 0.010), 0.0001);
            float airyCore = exp(-pow(normCore, 2.15));
            float opticalHalo = exp(-pow(normHalo, 1.90)) * 0.28;

            // 个体光纤亮度微差（模拟 0.5mm ~ 1.2mm 真实光纤直径差）
            float caliberWeight = 0.72 + 0.28 * hash21(cell + float2(41.3, seed * 2.9));
            float intensity = (airyCore + opticalHalo) * twinkle * caliberWeight;
            float tempKey = hash21(cell + float2(31.7, seed * 3.1));
            return float2(intensity, tempKey);
        }

        // 高亮主星光纤层（约 4%~6% 稀疏密度）：Airy 核心 + 细若游丝的 4 芒光学光纤衍射微光
        float2 heroDiffractionStarLayer(
            float2 aspectUv,
            float gridScale,
            float rotAngle,
            float densityThreshold,
            float time,
            float2 tilt,
            float seed
        ) {
            float2 p = rotate2d(aspectUv, rotAngle) * gridScale;
            float2 cell = floor(p);
            float2 local = fract(p) - 0.5;

            float rnd = hash21(cell + float2(seed, seed * 1.91));
            if (rnd < densityThreshold) {
                return float2(0.0, 0.0);
            }
            // 将主星抖动收束在 ±0.24 内，确保 4 芒衍射微丝完全落于单元内部零裁切
            float2 jitter = (hash22(cell + float2(seed * 3.07, seed * 1.23)) - 0.5) * 0.48;
            float2 delta = local - jitter;
            float d = length(delta);

            float rndB = hash21(cell + float2(29.3, seed * 5.71));
            float twinkle = aperiodicTwinkle(time, 0.44, rnd, rndB);

            // 高锐度 Airy 衍射核心 + 极收敛首级微光晕
            float normCore = max(d / 0.022, 0.0001);
            float normHalo = max(d / 0.072, 0.0001);
            float airyCore = exp(-pow(normCore, 2.25));
            float airyHalo = exp(-pow(normHalo, 1.85)) * 0.26;

            // 光学 4 芒光纤衍射微丝（随设备倾角与微弱时间漂移产生细腻微闪）
            float spikeAngle = (rndB - 0.5) * 0.18 + tilt.x * 0.08 + sin(time * 0.27 + rnd * 21.0) * 0.025;
            float2 rotDelta = rotate2d(delta, spikeAngle);
            float spikeWidth = 0.0052;
            float spikeLength = 0.115;
            float spikeH = exp(-abs(rotDelta.y) / spikeWidth) * exp(-abs(rotDelta.x) / spikeLength);
            float spikeV = exp(-abs(rotDelta.x) / spikeWidth) * exp(-abs(rotDelta.y) / spikeLength);
            float cellSafeFade = smoothstep(0.24, 0.025, d);
            float diffractionGlint = 0.78 + 0.22 * sin(time * (0.95 + rnd * 0.45) + tilt.x * 3.2 + tilt.y * 2.4 + rndB * 19.0);
            float diffractionCross = (spikeH + spikeV) * cellSafeFade * diffractionGlint * 0.24;

            float intensity = (airyCore + airyHalo + diffractionCross) * twinkle;
            float tempKey = hash21(cell + float2(53.1, seed * 2.3));
            return float2(intensity, tempKey);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float aspect = res.x / res.y;

            // 1. 纯黑深丝绒顶棚基底（#010102 底噪，绝不发灰，叠合极克制丝绒微肌理与穹顶景深）
            float3 pureObsidian = float3(0.0039, 0.0039, 0.0078); // #010102
            float3 deepVelvet = float3(0.0118, 0.0118, 0.0196);   // #030305 极暗丝绒微景深
            float3 domeSheenTint = float3(0.020, 0.021, 0.026);   // 极克制穹顶微弱聚光

            float2 domeCenter = float2(0.50 + uTilt.x * 0.042, 0.08 + uTilt.y * 0.020);
            float2 domeVec = (uv - domeCenter) * float2(1.10, 1.18);
            float domeDist = length(domeVec);
            float radialDome = exp(-domeDist * domeDist * 3.05);

            float3 col = mix(pureObsidian, deepVelvet, clamp(radialDome * 0.82, 0.0, 1.0));

            // 极克制深丝绒顶棚微肌理（高频低幅纤维绒感，绝对保持纯黑通透）
            float velvetGrainA = hash21(floor(fragCoord * 0.5) + float2(5.0, 11.0));
            float velvetGrainB = hash21(floor(fragCoord * 0.5) + float2(23.0, 47.0));
            float velvetMicroTexture = (velvetGrainA - velvetGrainB) * 0.0022 * smoothstep(0.95, 0.05, domeDist);
            col = max(col + float3(velvetMicroTexture), pureObsidian * 0.72);

            // 顶部极克制穹顶微弱聚光氛围（随陀螺仪轻轻漂移）
            float2 lampVec = (uv - float2(0.50 + uTilt.x * 0.055, -0.05 + uTilt.y * 0.018)) * float2(1.38, 1.28);
            float canopyBeam = exp(-dot(lampVec, lampVec) * 3.25) * smoothstep(0.58, 0.0, uv.y);
            col += domeSheenTint * (canopyBeam * 0.28);

            // 顶棚四周暗角微景深先作用于丝绒基底，不吞没上角星点锐度
            float edgeDist = length((uv - float2(0.5, 0.45)) * float2(1.18, 1.06));
            col *= (1.0 - smoothstep(0.50, 1.18, edgeDist) * 0.36);

            // 显影波呼应微光（仅在 uDevelopGlow > 0 时于画框外围轻轻点亮，平时零多余光晕）
            float devBoost = clamp(uDevelopGlow, 0.0, 1.0);
            if (devBoost > 0.001) {
                float2 frameCenter = float2(0.50 + uTilt.x * 0.030, 0.48 + uTilt.y * 0.020);
                float2 frameVec = (uv - frameCenter) * float2(1.50, 1.20);
                float frameAura = exp(-dot(frameVec, frameVec) * 2.45);
                col += float3(0.105, 0.114, 0.140) * (frameAura * devBoost * 0.32);
                col += float3(0.965, 0.875, 0.690) * (frameAura * devBoost * 0.062);
            }

            // 2. 三层物理光纤星点场（无理角旋转 + 视差景深分层）
            float2 aspectUv = float2(uv.x * aspect, uv.y);
            float2 parallaxFar = uTilt * float2(0.005, 0.0035);
            float2 parallaxMid = uTilt * float2(0.011, 0.008);
            float2 parallaxNear = uTilt * float2(0.017, 0.012);

            // 穹顶星空集中于上方天幕，向下进入展墙自然隐退
            float canopyWeight = mix(0.14, 1.14, smoothstep(0.76, 0.02, uv.y));
            float starEdgeKeep = 1.0 - smoothstep(0.72, 1.32, edgeDist) * 0.16;

            // 2A. 极少数高亮主星（~5.2% 细胞密度，落在 4%~6% 区间，Airy 核心 + 4 芒光学光纤衍射微光）
            float2 heroStar = heroDiffractionStarLayer(
                aspectUv + parallaxNear,
                8.8,
                0.31,
                0.948,
                uTime,
                uTilt,
                3.17
            );
            // 2B. 中景清晰光纤点（通透锐利，无周期呼吸）
            float2 midFiberStar = opticalFiberLayer(
                aspectUv + parallaxMid,
                18.5,
                0.97,
                0.865,
                0.018,
                0.052,
                0.62,
                uTime,
                11.43
            );
            // 2C. 远景微尘星（极细 0.5mm 光纤点缀纯黑丝绒天幕，构筑深邃星等层次）
            float2 farDustFiber = opticalFiberLayer(
                aspectUv + parallaxFar,
                33.5,
                1.63,
                0.840,
                0.012,
                0.030,
                0.88,
                uTime,
                27.91
            );

            // 2D. 顶栏文字与徽章胶囊安全星光衰减遮罩（仅衰减星点亮度，完全保持纯黑 #010102 丝绒基底）
            float2 leftTitleDelta = (uv - float2(0.21, 0.095)) / float2(0.24, 0.056);
            float leftTitleMask = 1.0 - 0.88 * exp(-dot(leftTitleDelta, leftTitleDelta) * 1.45);
            float2 rightPillDelta = (uv - float2(0.83, 0.095)) / float2(0.18, 0.048);
            float rightPillMask = 1.0 - 0.85 * exp(-dot(rightPillDelta, rightPillDelta) * 1.55);
            float2 centerHandleDelta = (uv - float2(0.50, 0.052)) / float2(0.16, 0.036);
            float centerHandleMask = 1.0 - 0.68 * exp(-dot(centerHandleDelta, centerHandleDelta) * 1.65);
            float headerStarSafeMask = clamp(leftTitleMask * rightPillMask * centerHandleMask, 0.10, 1.0);

            float3 starAccum = float3(0.0);
            starAccum += samplePlanckStarColor(heroStar.y) * (heroStar.x * 1.34);
            starAccum += samplePlanckStarColor(midFiberStar.y) * (midFiberStar.x * 0.78);
            starAccum += samplePlanckStarColor(farDustFiber.y) * (farDustFiber.x * 0.38);

            col += starAccum * canopyWeight * starEdgeKeep * headerStarSafeMask * (1.0 + devBoost * 0.22);

            // 3. 下拉相机时的自然压暗 + Google Filament 标准 0.018 三角形概率密度分布（TPDF）OLED 暗部抖动
            float dim = clamp(uDimAmount, 0.0, 0.65);
            col *= (1.0 - dim);

            float tpdfA = hash21(floor(fragCoord) + float2(17.0, 31.0));
            float tpdfB = hash21(floor(fragCoord) + float2(73.0, 19.0));
            float dither = (tpdfA - tpdfB) * (0.018 * 0.25);
            col += float3(dither);

            float alpha = 1.0;
            float3 premulRgb = clamp(col, 0.0, 1.0) * alpha;
            return half4(half3(premulRgb), half(alpha));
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

/**
 * 劳斯莱斯星空顶物理光纤衍射暗色背景修饰符（`remember` 缓存零分配，API 33+ AGSL 安全回退）。
 */
fun Modifier.starlightHeadlinerBackground(
    timeSeconds: Float = 0f,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    dimAmount: Float = 0f,
    developGlow: Float = 0f,
): Modifier = composed {
    val shader = remember { StarlightHeadlinerShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let { ShaderBrush(it) } }
    drawBehind {
        if (shader != null && brush != null) {
            shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform("uTime", timeSeconds)
            shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
            shader.setFloatUniform("uDimAmount", dimAmount.coerceIn(0f, 0.65f))
            shader.setFloatUniform("uDevelopGlow", developGlow.coerceIn(0f, 1f))
            drawRect(brush = brush)
        } else {
            drawRect(color = StarlightHeadlinerShader.PURE_OBSIDIAN_FALLBACK)
        }
    }
}
