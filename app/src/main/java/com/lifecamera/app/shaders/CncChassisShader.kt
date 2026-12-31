package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.intellij.lang.annotations.Language

/**
 * 整机微珠喷砂哑光黑曜石 CNC 机身 AGSL 着色器 v2（`(Not Boring) Camera` 阳极氧化铝基底，`minSdk = 33`）：
 * - 向 Apple / Leica CNC 喷砂阳极氧化黑铝（`#101114`）与 `ambientCG` 喷砂金属 PBR 标杆学习；
 * - 双频微米级喷砂微颗粒（`beadBlastedGrain`）+ 极细微机加工拉丝纹理方向，彻底告别纯平死黑；
 * - 顶部居中偏左柔和棚拍主光漫反射衰减 + 陀螺仪微倾角（`uTilt`）驱动的 ±2% 漫反射呼吸（`tiltBreath`）；
 * - 机身边沿 `45°` 精密倒角捕光（`chamferRim`）与内凹微暗角；
 * - 实时接入右下琥珀滚轮屏幕矩形 `uAmberWellRect` 与 `uAmberGlowIntensity`，渲染真实暖橙 GI Bounce 与左侧实体体积暗影（`castShadow`）；
 * - 引入 `0.018` OLED 暗部三角形抖动防色带，零屏幕空间偏导，严格 Premultiplied Alpha 输出与 API 33 以下安全回退。
 */
object CncChassisShader {

    const val OLED_DITHER_AMPLITUDE: Float = 0.018f
    const val MIN_AGSL_SDK_INT: Int = 33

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
            float2 tilt = clamp(uTilt, float2(-1.0, -1.0), float2(1.0, 1.0));

            // 1. 韩系精工银白/奶油 CNC 喷砂阳极铝（#F5F2EB -> #ECE8DF -> #E0DBD1）
            float3 topLit  = float3(0.968, 0.956, 0.933); // #F7F4EE 柔和棚拍顶光银白奶油铝
            float3 midBody = float3(0.929, 0.914, 0.882); // #EDE9E1 喷砂奶油银中调
            float3 lowBody = float3(0.878, 0.863, 0.831); // #E0DCD4 底部柔和弧面收光

            float3 baseCol = mix(topLit, midBody, smoothstep(0.0, 0.50, uv.y));
            baseCol = mix(baseCol, lowBody, smoothstep(0.46, 1.0, uv.y));

            // 顶部偏左柔和自然光斑（随陀螺仪克制微移，增强喷砂金属实体存在感）
            float2 studioCenter = float2(0.40 + tilt.x * 0.10, 0.07 + tilt.y * 0.05);
            float2 studioDelta = (uv - studioCenter) * float2(1.12, 0.70);
            float studioFalloff = exp(-dot(studioDelta, studioDelta) * 2.1);
            baseCol += float3(0.028, 0.026, 0.022) * studioFalloff;

            // 陀螺仪极克制 ±2% 漫反射扫光呼吸（tiltBreath）
            float tiltBreath = clamp(dot(uv - float2(0.5, 0.5), tilt) * 0.04, -0.02, 0.02);
            baseCol *= (1.0 + tiltBreath);

            // 边缘极柔和弧面收光
            float2 vigDelta = (uv - float2(0.50, 0.48)) * float2(1.25, 1.08);
            float vig = smoothstep(0.46, 1.12, length(vigDelta));
            baseCol *= (1.0 - vig * 0.055);

            // 2. 双频喷砂微颗粒（beadBlastedGrain）+ 极细微机加工拉丝纹理方向
            float fineBead = hash21(floor(fragCoord * 0.94) + float2(5.1, 13.7)) - 0.5;
            float medBead = valueNoise(fragCoord * 0.20) - 0.5;
            float machinedBrush = (valueNoise(float2(fragCoord.x * 0.045, fragCoord.y * 0.55)) - 0.5) * 0.008;
            float beadBlastedGrain = (fineBead * 0.64 + medBead * 0.36) * 0.022 + machinedBrush;
            float beadGrain = beadBlastedGrain;
            baseCol += float3(beadGrain, beadGrain * 0.99, beadGrain * 0.97);

            // 3. 机身边沿 45° 精密倒角亮银捕光（chamferRim）
            float edgeDistX = min(fragCoord.x, res.x - fragCoord.x);
            float edgeDistY = min(fragCoord.y, res.y - fragCoord.y);
            float edgeDist = min(edgeDistX, edgeDistY);
            float bevelBand = smoothstep(0.0, 1.4, edgeDist) * (1.0 - smoothstep(1.8, 5.2, edgeDist));
            float topLeftCatch = smoothstep(0.32, 0.0, uv.y) * 0.72 + smoothstep(0.18, 0.0, uv.x) * 0.45;
            float bottomRightShade = smoothstep(0.75, 1.0, uv.y) * 0.24 + smoothstep(0.84, 1.0, uv.x) * 0.20;
            float tiltRimMod = clamp(1.0 - tilt.x * 0.18 - tilt.y * 0.14, 0.72, 1.28);
            float chamferRim = bevelBand * clamp(0.24 + topLeftCatch, 0.0, 1.0) * tiltRimMod;
            baseCol += float3(0.095, 0.094, 0.090) * (chamferRim * 0.62);
            baseCol *= (1.0 - bevelBand * bottomRightShade * 0.14);

            // 4. 右下奶黄/琥珀滚轮真实屏幕矩形柔和漫反射光晕（GI Bounce）与左侧轻柔体积影（castShadow）
            if (uAmberWellRect.z > 1.0 && uAmberWellRect.w > 1.0 && uAmberGlowIntensity > 0.001) {
                float2 wellMin = uAmberWellRect.xy;
                float2 wellSize = uAmberWellRect.zw;
                float2 wellCenter = wellMin + wellSize * 0.5;
                float2 wellHalf = wellSize * 0.5;
                float2 rel = fragCoord - wellCenter;

                float distToWell = max(sdBox2(rel, wellHalf), 0.0);
                float minDim = max(min(wellSize.x, wellSize.y), 1.0);
                float normDist = distToWell / minDim;

                float rightWeight = smoothstep(-wellHalf.x * 0.30, wellHalf.x * 0.90, rel.x);
                float verticalFlank = exp(-pow(rel.x / (wellSize.x * 0.85), 2.0)) *
                    smoothstep(wellHalf.y * 0.35, wellHalf.y * 1.15, abs(rel.y));
                float bounceDir = clamp(rightWeight * 0.92 + verticalFlank * 0.68 + 0.14, 0.0, 1.0);

                float nearBounce = exp(-normDist * 2.55) * bounceDir;
                float wideBounce = exp(-normDist * 0.95) * bounceDir;

                float3 butterCore = float3(1.000, 0.878, 0.400); // #FFE066 奶黄
                float3 coralWarm  = float3(1.000, 0.640, 0.480); // 暖珊瑚柔光
                float glowStrength = clamp(uAmberGlowIntensity, 0.0, 1.35);

                baseCol = mix(baseCol, butterCore, clamp(nearBounce * 0.18 * glowStrength, 0.0, 0.28));
                baseCol = mix(baseCol, coralWarm, clamp(wideBounce * 0.08 * glowStrength, 0.0, 0.16));

                // 滚轮左侧轻柔实体体积影
                float leftMask = smoothstep(wellHalf.x * 0.10, -wellHalf.x * 1.05, rel.x);
                float vertBand = exp(-pow(rel.y / (wellSize.y * 0.72), 2.0));
                float shadowFalloff = exp(-normDist * 1.85);
                float castShadow = leftMask * vertBand * shadowFalloff * 0.16 * clamp(glowStrength + 0.35, 0.0, 1.0);
                baseCol *= (1.0 - castShadow);
            }

            // 5. 0.018 OLED 暗部三角形抖动防色带，杜绝黑曜石底色色阶断层
            float n1 = hash21(floor(fragCoord) + float2(11.0, 29.0));
            float n2 = hash21(floor(fragCoord) + float2(53.0, 17.0));
            float dither = (n1 - n2) * (0.018 * 0.25);
            baseCol = clamp(baseCol + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float outAlpha = 1.0;
            float3 premulRgb = baseCol * outAlpha;
            return half4(half3(clamp(premulRgb, 0.0, 1.0)), half(outAlpha));
        }
    """

    /**
     * 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。
     */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= MIN_AGSL_SDK_INT

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? {
        if (!isAgslSupported(sdkInt)) return null
        return runCatching { RuntimeShader(SOURCE) }.getOrNull()
    }
}

/**
 * 通用 CNC 铣削深槽倒角 AGSL 着色器（支持圆形、跑道形、圆角矩形）：
 * - 上/左上内壁重阴影 AO（#020004）呈现整块阳极氧化铝铣削掏槽的立体深度
 * - 下/右下外沿 1.5–2.2px 精确受光 CNC 45° 倒角高光唇（Catch-Light Lip）
 * - 支持 `uWarmBounce` 在琥珀滚轮深槽内壁叠加暖橙反光
 * - 严格 Premultiplied Alpha 输出，零屏幕空间偏导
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

            float3 wellFloor = float3(0.022, 0.018, 0.028);   // 深黑曜石槽底
            float3 wellDeepAo = float3(0.006, 0.003, 0.012);  // 深邃内凹接触 AO
            float3 innerCol = mix(wellFloor, wellDeepAo, clamp(topInnerAo, 0.0, 1.0));
            innerCol += float3(0.062, 0.058, 0.072) * bottomInnerRim;

            // 琥珀深槽内壁暖橙漫反射（uWarmBounce）
            if (warm > 0.001) {
                float rightBottomMask = clamp(dot(edgeNormal, normalize(float2(0.75, 0.35))) * 0.5 + 0.5, 0.0, 1.0);
                float wallBand = exp(-innerWallDist / 9.0);
                innerCol += float3(1.000, 0.541, 0.031) * (wallBand * rightBottomMask * 0.28 * warm);
            }

            // 2. 下/右下外沿 1.5–2.2px CNC 45° 倒角高光唇（Catch-Light Lip）
            float lipMask = smoothstep(-0.35, 0.45, d) * (1.0 - smoothstep(1.35, 2.20, d));
            float lipIntensity = pow(catchLightFacing, 1.32) * (0.56 + 0.46 * depth);
            float3 lipCol = mix(
                float3(0.325, 0.318, 0.352), // 阳极氧化黑铝锐利冷银倒角捕光
                float3(0.950, 0.600, 0.220), // 暖琥珀倒角反光
                warm * 0.48
            );
            float lipAlpha = clamp(lipMask * lipIntensity * 0.94, 0.0, 1.0);

            // 上/左上外沿极细暗倒角过渡（增强切入机身感）
            float topBevelMask = smoothstep(-0.35, 0.45, d) * (1.0 - smoothstep(1.10, 1.90, d)) * aoFacing;
            float topBevelAlpha = clamp(topBevelMask * 0.52 * depth, 0.0, 1.0);

            // 合并图层并严格执行 Premultiplied Alpha 输出
            float outAlpha = clamp(innerAlpha + lipAlpha * (1.0 - innerAlpha) + topBevelAlpha * (1.0 - innerAlpha), 0.0, 1.0);
            float3 premulRgb = innerCol * innerAlpha
                + lipCol * (lipAlpha * (1.0 - innerAlpha))
                + wellDeepAo * (topBevelAlpha * (1.0 - innerAlpha));

            return half4(half3(clamp(premulRgb, 0.0, 1.0)), half(outAlpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? {
        if (!CncChassisShader.isAgslSupported(sdkInt)) return null
        return runCatching { RuntimeShader(SOURCE) }.getOrNull()
    }
}

/**
 * 整机微珠喷砂哑光黑曜石 CNC 机身背景修饰符，支持实时传入右下琥珀滚轮屏幕矩形驱动 GI Bounce，API 33 以下安全回退至渐变绘制。
 */
fun Modifier.cncObsidianChassis(
    amberWellRectProvider: () -> Rect = { Rect.Zero },
    amberGlowIntensityProvider: () -> Float = { 0f },
    tiltX: Float = 0f,
    tiltY: Float = 0f,
): Modifier = composed {
    val shader = remember { CncChassisShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let(::ShaderBrush) }
    drawWithCache {
        val fallbackBrush = if (brush == null) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF1E2025),
                    Color(0xFF141519),
                    Color(0xFF101114),
                ),
            )
        } else {
            null
        }
        onDrawBehind {
            val w = size.width.coerceAtLeast(1f)
            val h = size.height.coerceAtLeast(1f)
            if (shader != null && brush != null) {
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
            } else if (fallbackBrush != null) {
                drawRect(brush = fallbackBrush)
            }
        }
    }
}

/**
 * 通用 CNC 铣削深槽倒角修饰符（圆形、跑道形、圆角矩形通用），API 33 以下安全回退至原生圆角槽绘制。
 */
fun Modifier.cncRecessedWell(
    cornerRadius: Dp = 16.dp,
    isCircle: Boolean = false,
    depth: Float = 1.0f,
    warmBounce: Float = 0f,
): Modifier = composed {
    val shader = remember { CncWellChamferShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let(::ShaderBrush) }
    drawWithCache {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)
        val radiusPx = if (isCircle) {
            minOf(w, h) * 0.5f
        } else {
            cornerRadius.toPx()
        }
        val fallbackCr = CornerRadius(radiusPx, radiusPx)
        val fallbackRimBrush = if (brush == null) {
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF020004),
                    Color(0xFF4A4852).copy(alpha = 0.55f),
                ),
                start = Offset.Zero,
                end = Offset(w, h),
            )
        } else {
            null
        }
        val insetPx = 0.5.dp.toPx()
        val rimStroke = Stroke(width = 1.dp.toPx())
        val rimSize = Size((w - 1.dp.toPx()).coerceAtLeast(1f), (h - 1.dp.toPx()).coerceAtLeast(1f))
        onDrawBehind {
            if (shader != null && brush != null) {
                shader.setFloatUniform("uResolution", w, h)
                shader.setFloatUniform("uCornerRadius", radiusPx)
                shader.setFloatUniform("uDepth", depth.coerceIn(0f, 1.2f))
                shader.setFloatUniform("uWarmBounce", warmBounce.coerceIn(0f, 1f))
                drawRect(brush = brush)
            } else if (fallbackRimBrush != null) {
                drawRoundRect(
                    color = Color(0xFF060408),
                    cornerRadius = fallbackCr,
                )
                drawRoundRect(
                    brush = fallbackRimBrush,
                    topLeft = Offset(insetPx, insetPx),
                    size = rimSize,
                    cornerRadius = fallbackCr,
                    style = rimStroke,
                )
            }
        }
    }
}
