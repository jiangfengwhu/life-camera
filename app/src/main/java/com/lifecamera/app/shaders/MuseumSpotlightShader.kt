package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 沉浸式艺术博物馆顶置锥形射灯与手工石灰泥展墙 AGSL 着色器：
 * - 墙面基调：手工暖灰石灰泥（#EDEAE3），叠加高频细砂与低频石灰泥抹痕双频肌理
 * - 建筑细部：顶部画廊挂画轨（Picture Rail）与底部护墙板踢脚线（Dado Rail）
 * - 光学照明：顶置轨道射灯向下投射体积锥形光束（Conical Spotlight Beam），
 *   中心温暖高光照亮画框，墙面呈现柔和椭圆光斑与展厅四周戏剧性暗角（#CFCBC2 → #ACA79E）
 * - 空气氛围：随 uTime 缓慢漂浮的体积空气浮尘微粒（Volumetric Dust Motes）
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

            // 1. 手工暖灰石灰泥基底（#EDEAE3）与四周暗角基准（#CFCBC2 -> #ACA79E）
            float3 plasterBase   = float3(0.929, 0.918, 0.890); // #EDEAE3
            float3 plasterMid    = float3(0.812, 0.796, 0.761); // #CFCBC2
            float3 plasterEdge   = float3(0.675, 0.655, 0.620); // #ACA79E
            float3 warmSpotLight = float3(1.000, 0.976, 0.922);

            // 双频石膏微颗粒：低频抹灰云纹 + 与陀螺仪连续偏移解耦的高频细腻微砂（消除雪花闪烁）
            float lowPlaster = valueNoise(wallUv * float2(6.5, 11.0)) * 0.65
                + valueNoise(wallUv * float2(15.0, 24.0)) * 0.35;
            float fineSand = (valueNoise(wallUv * 110.0) - 0.5) * 0.72
                + (hash21(floor(fragCoord)) - 0.5) * 0.28;
            float plasterTex = (lowPlaster - 0.5) * 0.032 + fineSand * 0.016;

            // 2. 顶置轨道射灯体积锥形光束（Conical Spotlight Beam）
            float2 lampPos = float2(0.50 + uTilt.x * 0.065, -0.05 + uTilt.y * 0.02);
            float dy = max(uv.y - lampPos.y, 0.001);
            float coneHalfWidth = 0.09 + dy * 0.58;
            float dx = abs(uv.x - (lampPos.x + uTilt.x * dy * 0.08));
            float coneCore = exp(-pow(dx / max(coneHalfWidth, 0.02), 2.15));
            float verticalFalloff = exp(-dy * 1.15) * smoothstep(-0.02, 0.10, uv.y);
            float conicalBeam = coneCore * verticalFalloff;

            // 中央画框墙面柔和椭圆光斑（聚焦于展品悬挂中心）
            float2 focusCenter = float2(0.50 + uTilt.x * 0.045, 0.44 + uTilt.y * 0.030);
            float2 ellip = (uv - focusCenter) * float2(1.0 / 0.46, 1.0 / 0.38);
            float wallHalo = exp(-dot(ellip, ellip) * 1.25);

            // 展厅四周戏剧性暗角（#EDEAE3 -> #CFCBC2 -> #ACA79E）
            float2 vigVec = (uv - float2(0.50, 0.46)) * float2(1.18, 1.05);
            float vigDist = length(vigVec);
            float3 wallTone = mix(plasterBase, plasterMid, smoothstep(0.24, 0.68, vigDist));
            wallTone = mix(wallTone, plasterEdge, smoothstep(0.58, 1.06, vigDist));

            // 融合射灯高光与体积锥形光束
            float spotEnergy = clamp(wallHalo * 0.52 + conicalBeam * 0.42, 0.0, 0.85);
            float3 lit = mix(wallTone, warmSpotLight, spotEnergy * 0.42);
            lit += warmSpotLight * (conicalBeam * 0.085);
            lit += float3(plasterTex, plasterTex * 0.97, plasterTex * 0.92);

            // 3. 顶部画廊挂画轨（Picture Rail，精准下移至顶栏下方与画框上沿之间的留白处，彻底杜绝切割顶栏文字与黄铜铭牌）
            float baseRail = uPictureRailFraction > 0.001
                ? clamp(uPictureRailFraction, 0.10, 0.38)
                : clamp(uStatusBarFraction + 0.135, 0.12, 0.30);
            float railY = baseRail + uTilt.y * 0.004;
            float railDist = uv.y - railY;
            float railHighlight = exp(-pow((railDist + 0.0025) / 0.0018, 2.0)) * 0.085;
            float railBar = smoothstep(0.0048, 0.0012, abs(railDist));
            float railShadow = smoothstep(0.001, 0.005, railDist) * exp(-max(railDist - 0.003, 0.0) / 0.011) * 0.14;
            lit = mix(lit, lit * 0.86, railBar * 0.65);
            lit += float3(railHighlight);
            lit *= (1.0 - railShadow);

            // 4. 底部护墙板踢脚线（Dado Rail）
            float dadoY = 0.885 + uTilt.y * 0.005;
            float dadoDist = uv.y - dadoY;
            float dadoMolding = smoothstep(0.0055, 0.0012, abs(dadoDist));
            float dadoTopLit = exp(-pow((dadoDist + 0.0035) / 0.0020, 2.0)) * 0.11;
            float dadoUnderShadow = smoothstep(0.002, 0.006, dadoDist) * exp(-max(dadoDist - 0.004, 0.0) / 0.014) * 0.13;
            float wainscotMask = smoothstep(dadoY + 0.004, dadoY + 0.014, uv.y);
            // 下部护墙板略沉稳偏暖深，增强落地感
            lit *= (1.0 - wainscotMask * 0.085);
            lit = mix(lit, lit * 0.88, dadoMolding * 0.55);
            lit += float3(dadoTopLit);
            lit *= (1.0 - dadoUnderShadow);

            // 5. 随 uTime 缓慢漂浮的体积空气浮尘微粒（仅在顶置射灯光锥内微弱被照亮）
            float2 aspectUv = float2(uv.x * aspect, uv.y);
            float dust1 = dustLayer(aspectUv, uTime, 11.0, -0.055, 3.1);
            float dust2 = dustLayer(aspectUv, uTime, 19.0, -0.032, 8.7);
            float dustVisibility = clamp(conicalBeam * 0.95 + wallHalo * 0.30, 0.0, 1.0);
            float dustGlow = (dust1 * 0.65 + dust2 * 0.45) * dustVisibility * 0.24;
            lit += float3(1.00, 0.97, 0.89) * dustGlow;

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
