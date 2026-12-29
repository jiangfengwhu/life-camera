package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 劳斯莱斯星空顶（Rolls-Royce Starlight Headliner）旗舰级纯黑夜空 AGSL 着色器：
 * - 严守 Android 13+ AGSL 生产红线：minSdk = 33、零 dFdx/dFdy、严格 Premultiplied Alpha；
 * - 极深纯黑 / 黑曜石夜空基底（#010102 → #040407），绝不发灰、绝不偏廉价藏蓝；
 * - 三层极细针尖级光纤星点（稀疏、有层次的 3 种微尺寸）：
 *   - 主体微暖白 #FFF9EE 与极淡冷星白 #EEF4FF，极少量点缀克制香槟金 #F6DFB0；
 * - 极克制柔和的呼吸微闪与顶部微弱穹顶聚光氛围，随陀螺仪 uTilt 产生细腻空间视差；
 * - 支持 uDevelopGlow 在首页画框内显影波播放时让外围星空聚光轻轻呼应点亮；
 * - 加入 8-bit 有序微抖动（1.0 / 255.0）彻底消除暗色渐变色带。
 */
object StarlightHeadlinerShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform float2 uTilt;
        uniform float uDimAmount;
        uniform float uDevelopGlow;

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        float2 hash22(float2 p) {
            float n = hash21(p);
            float m = hash21(p + float2(19.19, 47.37));
            return float2(n, m);
        }

        // 单层针尖级光纤星点场：返回 (亮度, 色温随机值)
        float2 starFiberLayer(
            float2 aspectUv,
            float gridScale,
            float densityThreshold,
            float coreSize,
            float haloSize,
            float twinkleSpeed,
            float time,
            float seed
        ) {
            float2 p = aspectUv * gridScale;
            float2 cell = floor(p);
            float2 local = fract(p) - 0.5;
            float rnd = hash21(cell + float2(seed, seed * 1.73));
            if (rnd < densityThreshold) {
                return float2(0.0, 0.0);
            }
            float2 jitter = (hash22(cell + float2(seed * 2.1, seed * 0.7)) - 0.5) * 0.72;
            float d = length(local - jitter);

            // 极柔和克制的贵族呼吸闪烁（主星稳亮清晰，次星稀疏轻呼吸）
            float phase = rnd * 43.0 + hash21(cell + float2(7.3, 13.7)) * 13.0;
            float twinkle = 0.80 + 0.20 * sin(time * (twinkleSpeed + rnd * 0.42) + phase);

            // 针尖光纤实心核心 + 极柔收敛光学微光晕（真机高 PPI 屏清晰可见、绝不杂乱）
            float core = exp(-pow(d / max(coreSize, 0.004), 2.15));
            float halo = exp(-pow(d / max(haloSize, 0.010), 1.95)) * 0.34;
            float intensity = (core + halo) * twinkle;
            float colorKey = hash21(cell + float2(31.7, seed * 3.1));
            return float2(intensity, colorKey);
        }

        // 劳斯莱斯星空顶光纤光谱：主体微暖白 #FFF9EE / 极淡冷星白 #EEF4FF / 极少量克制香槟金 #F6DFB0
        float3 sampleStarColor(float colorKey) {
            float3 warmWhite = float3(1.000, 0.976, 0.933);     // #FFF9EE
            float3 coolStarWhite = float3(0.933, 0.957, 1.000); // #EEF4FF
            float3 champagneGold = float3(0.965, 0.875, 0.690); // #F6DFB0
            if (colorKey > 0.90) {
                return champagneGold;
            }
            return mix(warmWhite, coolStarWhite, smoothstep(0.40, 0.84, colorKey));
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float aspect = res.x / res.y;

            // 1. 真正深邃高级的纯黑 / 极深黑曜石基底（#010102 -> #040407，零蓝灰脏感）
            float3 pureObsidian = float3(0.0039, 0.0039, 0.0078); // #010102
            float3 deepCanopy = float3(0.0157, 0.0157, 0.0275);   // #040407
            float3 domeSheenTint = float3(0.026, 0.026, 0.032);   // 极克制中性微光

            float2 domeCenter = float2(0.50 + uTilt.x * 0.045, 0.08 + uTilt.y * 0.022);
            float2 domeVec = (uv - domeCenter) * float2(1.08, 1.15);
            float domeDist = length(domeVec);
            float radialDome = exp(-domeDist * domeDist * 2.85);

            float3 col = mix(pureObsidian, deepCanopy, clamp(radialDome * 0.86, 0.0, 1.0));

            // 顶部极克制高级穹顶微弱聚光氛围（随陀螺仪轻轻漂移）
            float2 lampVec = (uv - float2(0.50 + uTilt.x * 0.060, -0.05 + uTilt.y * 0.020)) * float2(1.35, 1.25);
            float canopyBeam = exp(-dot(lampVec, lampVec) * 3.1) * smoothstep(0.62, 0.0, uv.y);
            col += domeSheenTint * (canopyBeam * 0.34);

            // 四周极细腻黑曜石暗角先作用于夜空基底，避免吞没穹顶左右上角清晰星点
            float edgeDist = length((uv - float2(0.5, 0.45)) * float2(1.18, 1.06));
            col *= (1.0 - smoothstep(0.52, 1.18, edgeDist) * 0.34);

            // 显影波呼应微光（仅在 uDevelopGlow > 0 时于画框外围轻轻点亮，平时零多余蓝光）
            float devBoost = clamp(uDevelopGlow, 0.0, 1.0);
            if (devBoost > 0.001) {
                float2 frameCenter = float2(0.50 + uTilt.x * 0.030, 0.48 + uTilt.y * 0.020);
                float2 frameVec = (uv - frameCenter) * float2(1.50, 1.20);
                float frameAura = exp(-dot(frameVec, frameVec) * 2.4);
                col += float3(0.110, 0.118, 0.145) * (frameAura * devBoost * 0.34);
                col += float3(0.965, 0.875, 0.690) * (frameAura * devBoost * 0.065);
            }

            // 2. 三层针尖级光纤微光星点（约 15-20% 针尖主星清晰可见且带柔微光晕，次星稀疏呼吸）
            float2 aspectUv = float2(uv.x * aspect, uv.y);
            float2 parallaxFar = uTilt * float2(0.006, 0.004);
            float2 parallaxMid = uTilt * float2(0.012, 0.009);
            float2 parallaxNear = uTilt * float2(0.018, 0.013);

            // 穹顶星空集中于上方天幕（顶部穹顶略增强可见度，向下进入展墙自然隐退）
            float canopyWeight = mix(0.16, 1.12, smoothstep(0.74, 0.02, uv.y));
            float starEdgeKeep = 1.0 - smoothstep(0.72, 1.32, edgeDist) * 0.18;

            // 2A. 针尖主星（~16% 网格密度、清晰高亮核心 + 柔和微光晕）
            float2 primaryStar = starFiberLayer(
                aspectUv + parallaxNear,
                10.5,
                0.840,
                0.024,
                0.082,
                0.38,
                uTime,
                3.17
            );
            // 2B. 次星光纤点（稀疏呼吸、通透细腻）
            float2 secondaryStar = starFiberLayer(
                aspectUv + parallaxMid,
                19.5,
                0.855,
                0.017,
                0.052,
                0.68,
                uTime,
                11.43
            );
            // 2C. 极微光纤尘点（隐约点缀纯黑天幕，构筑星等层次）
            float2 microFiber = starFiberLayer(
                aspectUv + parallaxFar,
                34.0,
                0.845,
                0.012,
                0.032,
                0.92,
                uTime,
                27.91
            );

            // 2D. 顶栏文字与徽章胶囊安全星光衰减遮罩（仅衰减星点亮度，完全保持纯黑 #010102 曜石基底）
            float2 leftTitleDelta = (uv - float2(0.21, 0.095)) / float2(0.24, 0.056);
            float leftTitleMask = 1.0 - 0.88 * exp(-dot(leftTitleDelta, leftTitleDelta) * 1.45);
            float2 rightPillDelta = (uv - float2(0.83, 0.095)) / float2(0.18, 0.048);
            float rightPillMask = 1.0 - 0.85 * exp(-dot(rightPillDelta, rightPillDelta) * 1.55);
            float2 centerHandleDelta = (uv - float2(0.50, 0.052)) / float2(0.16, 0.036);
            float centerHandleMask = 1.0 - 0.68 * exp(-dot(centerHandleDelta, centerHandleDelta) * 1.65);
            float headerStarSafeMask = clamp(leftTitleMask * rightPillMask * centerHandleMask, 0.10, 1.0);

            float3 starAccum = float3(0.0);
            starAccum += sampleStarColor(primaryStar.y) * (primaryStar.x * 1.28);
            starAccum += sampleStarColor(secondaryStar.y) * (secondaryStar.x * 0.74);
            starAccum += sampleStarColor(microFiber.y) * (microFiber.x * 0.40);

            col += starAccum * canopyWeight * starEdgeKeep * headerStarSafeMask * (1.0 + devBoost * 0.22);

            // 3. 下拉相机时的自然压暗 + 8-bit 有序微抖动
            float dim = clamp(uDimAmount, 0.0, 0.65);
            col *= (1.0 - dim);

            float dither = (hash21(floor(fragCoord) + float2(17.0, 31.0)) - 0.5) * (1.0 / 255.0);
            col += float3(dither);

            float alpha = 1.0;
            float3 premulRgb = clamp(col, 0.0, 1.0) * alpha;
            return half4(half3(premulRgb), half(alpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

/**
 * 劳斯莱斯星空顶暗色背景修饰符（支持陀螺仪微视差与画框显影聚光呼应）。
 */
fun Modifier.starlightHeadlinerBackground(
    timeSeconds: Float = 0f,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    dimAmount: Float = 0f,
    developGlow: Float = 0f,
): Modifier = composed {
    val shader = remember { StarlightHeadlinerShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uTime", timeSeconds)
        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
        shader.setFloatUniform("uDimAmount", dimAmount.coerceIn(0f, 0.65f))
        shader.setFloatUniform("uDevelopGlow", developGlow.coerceIn(0f, 1f))
        drawRect(brush = brush)
    }
}
