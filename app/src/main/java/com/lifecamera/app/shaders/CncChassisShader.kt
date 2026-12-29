package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.intellij.lang.annotations.Language

/**
 * 整机微珠喷砂黑曜石机身 AGSL 着色器（(Not Boring) Camera 阳极氧化铝 CNC 机身基底）：
 * - 双频各向同性微珠喷砂颗粒（±1.2% 柔和起伏，彻底消除纯平死黑）
 * - 顶部居中偏左棚拍主光垂向衰减（#262328 → #1F1C20 → #19171B）+ 四周克制微暗角
 * - 实时接入右下琥珀滚轮在根容器内的真实屏幕矩形 `uAmberWellRect (x, y, w, h)` 与 `uAmberGlowIntensity`：
 *   向滚轮右侧与上下 CNC 槽壁溢出真实琥珀橙全局漫反射光晕（GI Bounce #FF8A08 / #FFB824），
 *   并在滚轮左侧向快门方向投射深邃实体体积暗影
 * - 严格遵守 minSdk 33 AGSL 规范：严禁 dFdx/dFdy，输出 Premultiplied Alpha
 */
object CncChassisShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float4 uAmberWellRect;      // (x, y, w, h) 相对根机身像素矩形
        uniform float uAmberGlowIntensity;  // 0.0..1.2 琥珀滚轮全局漫反射光晕强度
        uniform float2 uTilt;               // 陀螺仪微倾（驱动棚拍主光微移与 ±2% 漫反射呼吸）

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

        float sdBox2(float2 p, float2 b) {
            float2 d = abs(p) - b;
            return length(max(d, float2(0.0))) + min(max(d.x, d.y), 0.0);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            // 1. 顶部居中偏左棚拍主光垂向衰减（#262328 -> #1F1C20 -> #19171B）
            float3 topLit = float3(0.149, 0.137, 0.157);   // #262328
            float3 midBody = float3(0.122, 0.110, 0.125);  // #1F1C20
            float3 lowBody = float3(0.098, 0.090, 0.106);  // #19171B

            float3 baseCol = mix(topLit, midBody, smoothstep(0.0, 0.52, uv.y));
            baseCol = mix(baseCol, lowBody, smoothstep(0.45, 1.0, uv.y));

            // 顶部偏左柔和棚拍主光斑（随陀螺仪克制微移，增强阳极氧化铝实体存在感）
            float2 studioCenter = float2(0.42 + uTilt.x * 0.09, 0.06 + uTilt.y * 0.05);
            float2 studioDelta = (uv - studioCenter) * float2(1.15, 0.72);
            float studioFalloff = exp(-dot(studioDelta, studioDelta) * 2.2);
            baseCol += float3(0.024, 0.022, 0.027) * studioFalloff;

            // 陀螺仪极克制 ±2% 漫反射扫光呼吸
            float tiltBreath = clamp(dot(uv - float2(0.5, 0.5), uTilt) * 0.04, -0.02, 0.02);
            baseCol *= (1.0 + tiltBreath);

            // 边缘微暗角（模拟阳极氧化铝倒角弧面自然收光）
            float2 vigDelta = (uv - float2(0.50, 0.48)) * float2(1.25, 1.08);
            float vig = smoothstep(0.42, 1.08, length(vigDelta));
            baseCol *= (1.0 - vig * 0.16);

            // 2. 双频各向同性微珠喷砂颗粒（±1.2% 柔和起伏）
            float fineBead = hash21(fragCoord * 0.92) - 0.5;
            float medBead = valueNoise(fragCoord * 0.18) - 0.5;
            float beadGrain = (fineBead * 0.65 + medBead * 0.35) * 0.024;
            baseCol += float3(beadGrain, beadGrain * 0.98, beadGrain * 1.02);

            // 3. 右下琥珀滚轮真实屏幕矩形全局漫反射光晕（GI Bounce）与左侧体积暗影
            if (uAmberWellRect.z > 1.0 && uAmberWellRect.w > 1.0 && uAmberGlowIntensity > 0.001) {
                float2 wellMin = uAmberWellRect.xy;
                float2 wellSize = uAmberWellRect.zw;
                float2 wellCenter = wellMin + wellSize * 0.5;
                float2 wellHalf = wellSize * 0.5;
                float2 rel = fragCoord - wellCenter;

                float distToWell = max(sdBox2(rel, wellHalf), 0.0);
                float minDim = max(min(wellSize.x, wellSize.y), 1.0);
                float normDist = distToWell / minDim;

                // 右侧与上下槽壁方向权重（琥珀金边向右与上下辐射 GI Bounce）
                float rightWeight = smoothstep(-wellHalf.x * 0.30, wellHalf.x * 0.90, rel.x);
                float verticalFlank = exp(-pow(rel.x / (wellSize.x * 0.85), 2.0)) *
                    smoothstep(wellHalf.y * 0.35, wellHalf.y * 1.15, abs(rel.y));
                float bounceDir = clamp(rightWeight * 0.92 + verticalFlank * 0.68 + 0.14, 0.0, 1.0);

                float nearBounce = exp(-normDist * 2.55) * bounceDir;
                float wideBounce = exp(-normDist * 0.95) * bounceDir;

                float3 amberCore = float3(1.000, 0.541, 0.031);  // #FF8A08
                float3 amberWarm = float3(1.000, 0.722, 0.141);  // #FFB824
                float glowStrength = clamp(uAmberGlowIntensity, 0.0, 1.35);

                baseCol += amberWarm * (nearBounce * 0.24 * glowStrength);
                baseCol += amberCore * (wideBounce * 0.14 * glowStrength);

                // 滚轮左侧向快门方向投射的实体体积暗影
                float leftMask = smoothstep(wellHalf.x * 0.10, -wellHalf.x * 1.05, rel.x);
                float vertBand = exp(-pow(rel.y / (wellSize.y * 0.72), 2.0));
                float shadowFalloff = exp(-normDist * 1.85);
                float castShadow = leftMask * vertBand * shadowFalloff * 0.44 * clamp(glowStrength + 0.35, 0.0, 1.0);
                baseCol *= (1.0 - castShadow);
            }

            return half4(half3(clamp(baseCol, 0.0, 1.0)), half(1.0));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

/**
 * 通用 CNC 铣削深槽倒角 AGSL 着色器（支持圆形、跑道形、圆角矩形）：
 * - 上/左上内壁重阴影 AO（#020004）呈现整块阳极氧化铝铣削掏槽的立体深度
 * - 下/右下外沿 1.5–2.2px 精确受光 CNC 倒角高光唇（Catch-Light Lip）
 * - 支持 `uWarmBounce` 在琥珀滚轮深槽内壁叠加暖橙反光
 * - 严格 Premultiplied Alpha 输出，严禁 dFdx/dFdy
 */
object CncWellChamferShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uCornerRadius; // 像素圆角半径（圆形传 min(w, h) * 0.5）
        uniform float uDepth;        // 0.0..1.2 铣削深槽 AO 强度
        uniform float uWarmBounce;   // 0.0..1.0 暖橙槽壁环境反光强度

        float sdRoundBox(float2 p, float2 b, float r) {
            float2 q = abs(p) - b + float2(r);
            return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - r;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 halfRes = res * 0.5;
            float2 p = fragCoord - halfRes;

            // 预留 2.2px 外沿空间用于渲染 CNC 倒角高光唇
            float lipReserve = 2.2;
            float2 boxHalf = max(halfRes - float2(lipReserve), float2(1.0));
            float radius = clamp(uCornerRadius, 1.0, min(boxHalf.x, boxHalf.y));

            float d = sdRoundBox(p, boxHalf, radius);

            // 精确圆角矩形解析 SDF 梯度（杜绝直边退化畸变，无屏幕空间偏导）
            float2 q = abs(p) - boxHalf + float2(radius);
            float2 radial = max(q, float2(0.0));
            float rLen = length(radial);
            float2 signP = float2(p.x >= 0.0 ? 1.0 : -1.0, p.y >= 0.0 ? 1.0 : -1.0);
            float2 edgeNormal;
            if (rLen > 0.001) {
                edgeNormal = (radial / rLen) * signP;
            } else if (q.x > q.y) {
                edgeNormal = float2(signP.x, 0.0);
            } else {
                edgeNormal = float2(0.0, signP.y);
            }

            // 顶部偏左主光方向：下/右下外沿受光形成 Catch-Light Lip，上/左上内壁形成重阴影 AO
            float2 bottomRightDir = normalize(float2(0.42, 0.91));
            float2 topLeftDir = -bottomRightDir;

            float catchLightFacing = clamp(dot(edgeNormal, bottomRightDir), 0.0, 1.0);
            float aoFacing = clamp(dot(edgeNormal, topLeftDir), 0.0, 1.0);

            float depth = clamp(uDepth, 0.0, 1.2);
            float warm = clamp(uWarmBounce, 0.0, 1.0);

            // 1. 深槽内部（d <= 0.0）
            float innerAlpha = 1.0 - smoothstep(-0.75, 0.75, d);
            float innerWallDist = max(-d, 0.0);
            float topInnerAo = exp(-innerWallDist / 10.0) * (0.55 + 0.45 * aoFacing) * depth;
            float bottomInnerRim = exp(-innerWallDist / 4.5) * catchLightFacing * 0.25;

            float3 wellFloor = float3(0.024, 0.016, 0.031);   // #060408
            float3 wellDeepAo = float3(0.008, 0.000, 0.016);  // #020004
            float3 innerCol = mix(wellFloor, wellDeepAo, clamp(topInnerAo, 0.0, 1.0));
            innerCol += float3(0.055, 0.050, 0.062) * bottomInnerRim;

            // 琥珀深槽内壁暖橙漫反射（uWarmBounce）
            if (warm > 0.001) {
                float rightBottomMask = clamp(dot(edgeNormal, normalize(float2(0.75, 0.35))) * 0.5 + 0.5, 0.0, 1.0);
                float wallBand = exp(-innerWallDist / 9.0);
                innerCol += float3(1.000, 0.541, 0.031) * (wallBand * rightBottomMask * 0.28 * warm);
            }

            // 2. 下/右下外沿 1.5–2.2px CNC 倒角高光唇（Catch-Light Lip）
            float lipMask = smoothstep(-0.35, 0.45, d) * (1.0 - smoothstep(1.35, 2.20, d));
            float lipIntensity = pow(catchLightFacing, 1.35) * (0.52 + 0.48 * depth);
            float3 lipCol = mix(
                float3(0.302, 0.286, 0.322), // 阳极氧化铝冷灰倒角高光
                float3(0.950, 0.600, 0.220), // 暖琥珀倒角反光
                warm * 0.48
            );
            float lipAlpha = clamp(lipMask * lipIntensity * 0.92, 0.0, 1.0);

            // 上/左上外沿极细暗倒角过渡（增强切入机身感）
            float topBevelMask = smoothstep(-0.35, 0.45, d) * (1.0 - smoothstep(1.10, 1.90, d)) * aoFacing;
            float topBevelAlpha = clamp(topBevelMask * 0.48 * depth, 0.0, 1.0);

            // 合并图层并严格执行 Premultiplied Alpha 输出
            float outAlpha = clamp(innerAlpha + lipAlpha * (1.0 - innerAlpha) + topBevelAlpha * (1.0 - innerAlpha), 0.0, 1.0);
            float3 premulRgb = innerCol * innerAlpha
                + lipCol * (lipAlpha * (1.0 - innerAlpha))
                + wellDeepAo * (topBevelAlpha * (1.0 - innerAlpha));

            return half4(half3(clamp(premulRgb, 0.0, 1.0)), half(outAlpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

/**
 * 整机微珠喷砂黑曜石 CNC 机身背景修饰符，支持实时传入右下琥珀滚轮屏幕矩形驱动 GI Bounce。
 */
fun Modifier.cncObsidianChassis(
    amberWellRectProvider: () -> Rect = { Rect.Zero },
    amberGlowIntensityProvider: () -> Float = { 0f },
    tiltX: Float = 0f,
    tiltY: Float = 0f,
): Modifier = composed {
    val shader = remember { CncChassisShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val rect = amberWellRectProvider()
        shader.setFloatUniform("uResolution", w, h)
        shader.setFloatUniform(
            "uAmberWellRect",
            rect.left,
            rect.top,
            rect.width.coerceAtLeast(0f),
            rect.height.coerceAtLeast(0f),
        )
        shader.setFloatUniform("uAmberGlowIntensity", amberGlowIntensityProvider().coerceIn(0f, 1.35f))
        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
        drawRect(brush = brush)
    }
}

/**
 * 通用 CNC 铣削深槽倒角修饰符（圆形、跑道形、圆角矩形通用）。
 */
fun Modifier.cncRecessedWell(
    cornerRadius: Dp = 16.dp,
    isCircle: Boolean = false,
    depth: Float = 1.0f,
    warmBounce: Float = 0f,
): Modifier = composed {
    val shader = remember { CncWellChamferShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val radiusPx = if (isCircle) {
            minOf(w, h) * 0.5f
        } else {
            cornerRadius.toPx()
        }
        shader.setFloatUniform("uResolution", w, h)
        shader.setFloatUniform("uCornerRadius", radiusPx)
        shader.setFloatUniform("uDepth", depth.coerceIn(0f, 1.2f))
        shader.setFloatUniform("uWarmBounce", warmBounce.coerceIn(0f, 1f))
        drawRect(brush = brush)
    }
}
