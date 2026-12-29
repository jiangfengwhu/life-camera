package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 东京/首尔明亮日光画廊顶置柔光与细腻奶油白墙面 AGSL 着色器：
 * - 墙面基调：清透日光奶油白（#FAF8F5），叠加细腻低频抹灰与高频细砂双频肌理
 * - 建筑细部：顶部画廊挂画轨（Picture Rail）与底部极简踢脚线（Dado Rail）
 * - 光学照明：顶置柔光束向下投射清透光晕（Conical Spotlight Beam），
 *   中心明亮通透照亮画框，墙面呈现柔和椭圆光斑与轻盈边缘过渡（#F1EEE9 → #E4E0D9）
 * - 空气氛围：随 uTime 缓慢漂浮的轻盈空气微光浮尘（Volumetric Dust Motes）
 * - 动态联动：接入陀螺仪 uTilt 驱动光轴与墙面微视差；支持 uDimAmount 在顶部下拉 Pico Cam 时自然压暗展厅（~22%）
 */
object MuseumSpotlightShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform float2 uTilt;
        uniform float uDimAmount;
        uniform float uStatusBarFraction;
        uniform float uPictureRailFraction;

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

        float dustLayer(float2 uv, float t, float scale, float speed, float seed) {
            float2 p = uv * scale;
            p.y += t * speed;
            p.x += sin(t * 0.45 + p.y * 0.7 + seed) * 0.25;
            float2 cell = floor(p);
            float2 local = fract(p) - 0.5;
            float rnd = hash21(cell + float2(seed, seed * 1.37));
            if (rnd < 0.78) {
                return 0.0;
            }
            float2 jitter = float2(
                hash21(cell + float2(11.3, seed)) - 0.5,
                hash21(cell + float2(seed, 27.9)) - 0.5
            ) * 0.56;
            float d = length(local - jitter);
            float twinkle = 0.55 + 0.45 * sin(t * (1.2 + rnd * 2.0) + rnd * 19.0);
            float mote = smoothstep(0.11, 0.015, d) * twinkle;
            return mote;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float aspect = res.x / res.y;

            // 陀螺仪驱动微视差（墙面与光轴解耦形成空间纵深）
            float2 wallParallax = uTilt * float2(0.014, 0.010);
            float2 wallUv = uv + wallParallax;

            // 1. 清透日光奶油白画廊墙基底（#FAF8F5）与柔和轻盈边缘过渡（#F1EEE9 -> #E5E1DA）
            float3 plasterBase   = float3(0.980, 0.973, 0.961); // #FAF8F5
            float3 plasterMid    = float3(0.945, 0.933, 0.914); // #F1EEE9
            float3 plasterEdge   = float3(0.898, 0.882, 0.855); // #E5E1DA
            float3 warmSpotLight = float3(1.000, 0.996, 0.988);

            // 双频墙面微肌理：低频柔雾 + 与陀螺仪连续偏移解耦的高频细腻微砂（消除雪花闪烁）
            float lowPlaster = valueNoise(wallUv * float2(6.5, 11.0)) * 0.65
                + valueNoise(wallUv * float2(15.0, 24.0)) * 0.35;
            float fineSand = (valueNoise(wallUv * 110.0) - 0.5) * 0.72
                + (hash21(floor(fragCoord)) - 0.5) * 0.28;
            float plasterTex = (lowPlaster - 0.5) * 0.018 + fineSand * 0.010;

            // 2. 顶置柔和日光锥形光束（Conical Spotlight Beam）
            float2 lampPos = float2(0.50 + uTilt.x * 0.065, -0.05 + uTilt.y * 0.02);
            float dy = max(uv.y - lampPos.y, 0.001);
            float coneHalfWidth = 0.12 + dy * 0.62;
            float dx = abs(uv.x - (lampPos.x + uTilt.x * dy * 0.08));
            float coneCore = exp(-pow(dx / max(coneHalfWidth, 0.02), 2.10));
            float verticalFalloff = exp(-dy * 1.05) * smoothstep(-0.02, 0.10, uv.y);
            float conicalBeam = coneCore * verticalFalloff;

            // 中央画框墙面柔和椭圆光斑（聚焦于照片悬挂中心）
            float2 focusCenter = float2(0.50 + uTilt.x * 0.045, 0.44 + uTilt.y * 0.030);
            float2 ellip = (uv - focusCenter) * float2(1.0 / 0.50, 1.0 / 0.42);
            float wallHalo = exp(-dot(ellip, ellip) * 1.15);

            // 轻盈柔和的边缘过渡（通透明亮不发暗）
            float2 vigVec = (uv - float2(0.50, 0.46)) * float2(1.12, 1.02);
            float vigDist = length(vigVec);
            float3 wallTone = mix(plasterBase, plasterMid, smoothstep(0.28, 0.74, vigDist));
            wallTone = mix(wallTone, plasterEdge, smoothstep(0.64, 1.12, vigDist));

            // 融合日光高光与轻柔光束
            float spotEnergy = clamp(wallHalo * 0.55 + conicalBeam * 0.40, 0.0, 0.88);
            float3 lit = mix(wallTone, warmSpotLight, spotEnergy * 0.48);
            lit += warmSpotLight * (conicalBeam * 0.045);
            lit += float3(plasterTex, plasterTex * 0.99, plasterTex * 0.97);

            // 3. 顶部画廊挂画轨（Picture Rail，精准位于顶栏下方与画框上沿之间的留白处，彻底杜绝切割顶栏文字与按钮）
            float baseRail = uPictureRailFraction > 0.001
                ? clamp(uPictureRailFraction, 0.10, 0.38)
                : clamp(uStatusBarFraction + 0.135, 0.12, 0.30);
            float railY = baseRail + uTilt.y * 0.004;
            float railDist = uv.y - railY;
            float railHighlight = exp(-pow((railDist + 0.0025) / 0.0018, 2.0)) * 0.060;
            float railBar = smoothstep(0.0044, 0.0011, abs(railDist));
            float railShadow = smoothstep(0.001, 0.005, railDist) * exp(-max(railDist - 0.003, 0.0) / 0.011) * 0.075;
            lit = mix(lit, lit * 0.92, railBar * 0.55);
            lit += float3(railHighlight);
            lit *= (1.0 - railShadow);

            // 4. 底部极简踢脚线（Dado Rail）
            float dadoY = 0.885 + uTilt.y * 0.005;
            float dadoDist = uv.y - dadoY;
            float dadoMolding = smoothstep(0.0050, 0.0012, abs(dadoDist));
            float dadoTopLit = exp(-pow((dadoDist + 0.0032) / 0.0020, 2.0)) * 0.065;
            float dadoUnderShadow = smoothstep(0.002, 0.006, dadoDist) * exp(-max(dadoDist - 0.004, 0.0) / 0.014) * 0.065;
            float wainscotMask = smoothstep(dadoY + 0.004, dadoY + 0.014, uv.y);
            lit *= (1.0 - wainscotMask * 0.035);
            lit = mix(lit, lit * 0.94, dadoMolding * 0.45);
            lit += float3(dadoTopLit);
            lit *= (1.0 - dadoUnderShadow);

            // 5. 随 uTime 缓慢漂浮的轻盈日光微光粒子
            float2 aspectUv = float2(uv.x * aspect, uv.y);
            float dust1 = dustLayer(aspectUv, uTime, 11.0, -0.055, 3.1);
            float dust2 = dustLayer(aspectUv, uTime, 19.0, -0.032, 8.7);
            float dustVisibility = clamp(conicalBeam * 0.85 + wallHalo * 0.25, 0.0, 1.0);
            float dustGlow = (dust1 * 0.55 + dust2 * 0.40) * dustVisibility * 0.16;
            lit += float3(1.00, 0.99, 0.96) * dustGlow;

            // 6. 顶部下拉半屏 Pico Cam 时的展厅自然压暗（~22%）与 ±0.5/255 细微抖动（消除暗角 8-bit 色带）
            float dim = clamp(uDimAmount, 0.0, 0.65);
            lit *= (1.0 - dim);
            float dither = (hash21(floor(fragCoord) + float2(17.0, 31.0)) - 0.5) * (1.0 / 255.0);
            lit += float3(dither);

            return half4(half3(clamp(lit, 0.0, 1.0)), half(1.0));
        }
    """

    /** 挂画轨道纵向占比安全下限（确保始终位于状态栏与顶栏下方）。 */
    const val MIN_PICTURE_RAIL_FRACTION: Float = 0.10f

    /** 挂画轨道纵向占比安全上限（避免下沉过深侵占画框区域）。 */
    const val MAX_PICTURE_RAIL_FRACTION: Float = 0.38f

    /**
     * 计算挂画轨道在展墙高度中的归一化位置（[MIN_PICTURE_RAIL_FRACTION]..[MAX_PICTURE_RAIL_FRACTION]）：
     * - 精准定位在顶栏底部下方 [offsetBelowHeaderPx]（默认约 12dp）处；
     * - 若已测得画框顶边 [frameTopPx]，则保证轨道始终落在顶栏底部与画框顶边之间的安全留白内；
     * - 首帧尚未完成测量时，回退至 `fallbackStatusBarFraction + 0.135f`。
     */
    fun computePictureRailFraction(
        headerBottomPx: Float,
        frameTopPx: Float,
        rootHeightPx: Float,
        offsetBelowHeaderPx: Float,
        fallbackStatusBarFraction: Float = 0.045f,
    ): Float {
        if (rootHeightPx <= 1f || headerBottomPx <= 1f) {
            return (fallbackStatusBarFraction.coerceIn(0f, 0.25f) + 0.135f)
                .coerceIn(0.12f, 0.30f)
        }
        val desiredY = headerBottomPx + offsetBelowHeaderPx.coerceAtLeast(0f)
        val safeY = if (frameTopPx > headerBottomPx + 4f) {
            val maxAllowedY = (frameTopPx - 8f).coerceAtLeast(headerBottomPx + 2f)
            desiredY.coerceAtMost(maxAllowedY)
        } else {
            desiredY
        }
        return (safeY / rootHeightPx).coerceIn(MIN_PICTURE_RAIL_FRACTION, MAX_PICTURE_RAIL_FRACTION)
    }

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

/**
 * 博物馆顶置锥形射灯与手工石灰泥展墙背景修饰符。
 */
fun Modifier.museumSpotlightBackground(
    timeSeconds: Float = 0f,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    dimAmount: Float = 0f,
    statusBarFraction: Float = 0.04f,
    pictureRailFraction: Float = 0f,
): Modifier = composed {
    val shader = remember { MuseumSpotlightShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uTime", timeSeconds)
        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
        shader.setFloatUniform("uDimAmount", dimAmount.coerceIn(0f, 0.65f))
        shader.setFloatUniform("uStatusBarFraction", statusBarFraction.coerceIn(0f, 0.25f))
        shader.setFloatUniform(
            "uPictureRailFraction",
            if (pictureRailFraction > 0.001f) {
                pictureRailFraction.coerceIn(
                    MuseumSpotlightShader.MIN_PICTURE_RAIL_FRACTION,
                    MuseumSpotlightShader.MAX_PICTURE_RAIL_FRACTION,
                )
            } else {
                0f
            },
        )
        drawRect(brush = brush)
    }
}
