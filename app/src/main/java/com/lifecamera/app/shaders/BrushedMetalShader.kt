package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

enum class MetalFinish(val modeValue: Float) {
    GUNMETAL_TITANIUM(0f),
    OBSIDIAN_STEEL(1f),
    ANTIQUE_BRASS(2f),
    CREAM_ANODIZED(3f),
    KLEIN_COBALT(4f),
    MINT_ENAMEL(5f),
    SUNFLOWER_GOLD(6f),
    ELECTRIC_ORANGE(7f),
}

/**
 * 精工阳极氧化拉丝金属与烤漆釉面 AGSL PBR 着色器 v2（Android 13+，`minSdk = 33`）：
 * - 对标 ambientCG 线性拉丝金属与 Google Filament GGX 各向异性微表面高光模型；
 * - 升级为高频方向性各向异性微拉丝纹理（`anisoBrushGrain`）+ 切空间微法线扰动；
 * - 引入 **Google Filament GGX 各向异性镜面高光（`ggxAnisotropic`）**，随滚轮 `uLightOffset` 与陀螺仪 `uTilt` 产生真实物理扫光；
 * - 支持 8 档精工阳极氧化与釉面涂装（车削钛银 / 哑光银铝 / 向日葵金 / 暖象牙 / 克莱因钴蓝 / 薄荷翡翠 / 明黄 / 电光橘）；
 * - 接入 `0.018` TPDF OLED 防色带抖动、零 `dFdx`/`dFdy`、Premultiplied Alpha 输出与 API 33 安全回退。
 */
object BrushedMetalShader {

    /** 标准 OLED 暗部三角形概率密度分布（TPDF）防色带抖动系数。 */
    const val OLED_DITHER_AMPLITUDE: Float = 0.018f

    /** Android 13 / API 33 AGSL RuntimeShader 最低系统版本。 */
    const val MIN_AGSL_SDK_INT: Int = 33

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uMetalMode;
        uniform float uLightOffset;
        uniform float2 uTilt;

        float hash12(float2 p) {
            float3 p3 = fract(float3(p.xyx) * 0.1031);
            p3 += dot(p3, p3.yzx + 33.33);
            return fract((p3.x + p3.y) * p3.z);
        }

        float valueNoise1D(float x) {
            float i = floor(x);
            float f = fract(x);
            float u = f * f * (3.0 - 2.0 * f);
            return mix(hash12(float2(i, 7.31)), hash12(float2(i + 1.0, 7.31)), u);
        }

        // Google Filament GGX 各向异性微表面高光（D_GGX_Anisotropic * V_SmithGGXCorrelated_Anisotropic * F_Schlick）
        float3 ggxAnisotropic(
            float3 N,
            float3 T,
            float3 B,
            float3 V,
            float3 L,
            float roughT,
            float roughB,
            float3 F0
        ) {
            float3 H = normalize(L + V);
            float NoH = max(dot(N, H), 0.0);
            float NoV = max(dot(N, V), 0.001);
            float NoL = max(dot(N, L), 0.0);
            float VoH = max(dot(V, H), 0.0);
            float ToH = dot(T, H);
            float BoH = dot(B, H);

            float at = clamp(roughT * roughT, 0.020, 0.96);
            float ab = clamp(roughB * roughB, 0.020, 0.96);
            float a2 = at * ab;

            float3 v = float3(ab * ToH, at * BoH, a2 * NoH);
            float v2 = max(dot(v, v), 0.0001);
            float w2 = a2 / v2;
            float D = a2 * w2 * w2 * 0.31830989;

            float lambdaV = NoL * length(float3(at * dot(T, V), ab * dot(B, V), NoV));
            float lambdaL = NoV * length(float3(at * dot(T, L), ab * dot(B, L), NoL));
            float Vterm = 0.5 / max(lambdaV + lambdaL, 0.001);

            float om = clamp(1.0 - VoH, 0.0, 1.0);
            float pow5 = om * om * om * om * om;
            float3 F = F0 + (float3(1.0) - F0) * pow5;

            return D * Vterm * F * NoL;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float2 tilt = clamp(uTilt, float2(-1.0, -1.0), float2(1.0, 1.0));

            // 1. 高频方向性各向异性微拉丝纹理（双频水平细丝 + 纵向连续微沟）
            float rowPrimary = hash12(float2(floor(fragCoord.y * 0.92), 11.7)) - 0.5;
            float rowFine = valueNoise1D(fragCoord.y * 1.85) - 0.5;
            float longStreak = hash12(float2(floor(fragCoord.x * 0.055 + uLightOffset * 18.0), floor(fragCoord.y * 1.05))) - 0.5;
            float anisoBrushGrain = rowPrimary * 0.46 + rowFine * 0.24 + longStreak * 0.30;

            // 2. 按 uMetalMode 映射 8 档精工阳极氧化/烤漆金属反照率、F0 与各向异性粗糙度
            float3 darkCol = float3(0.76, 0.74, 0.70);
            float3 lightCol = float3(0.96, 0.95, 0.92);
            float3 f0Metal = float3(0.74, 0.75, 0.78);
            float enamelBoost = 0.24;
            float grainScale = 0.042;
            float roughT = 0.20;
            float roughB = 0.54;

            if (uMetalMode < 0.5) {
                // 0: 车削钛银
                darkCol = float3(0.70, 0.73, 0.78);
                lightCol = float3(0.92, 0.95, 0.98);
                f0Metal = float3(0.78, 0.81, 0.86);
                enamelBoost = 0.28;
                grainScale = 0.042;
                roughT = 0.19;
                roughB = 0.56;
            } else if (uMetalMode < 1.5) {
                // 1: 精密哑光银铝（滚花轮与嵌环核心材质）
                darkCol = float3(0.73, 0.75, 0.78);
                lightCol = float3(0.94, 0.95, 0.97);
                f0Metal = float3(0.82, 0.84, 0.87);
                enamelBoost = 0.30;
                grainScale = 0.036;
                roughT = 0.21;
                roughB = 0.58;
            } else if (uMetalMode < 2.5) {
                // 2: 明亮向日葵金黄 / 精工古铜金
                darkCol = float3(0.84, 0.55, 0.01);
                lightCol = float3(1.00, 0.87, 0.42);
                f0Metal = float3(0.94, 0.76, 0.34);
                enamelBoost = 0.36;
                grainScale = 0.036;
                roughT = 0.18;
                roughB = 0.52;
            } else if (uMetalMode < 3.5) {
                // 3: CNC 暖象牙阳极氧化铝 (#F6F4EE)
                darkCol = float3(0.815, 0.798, 0.768);
                lightCol = float3(0.985, 0.978, 0.958);
                f0Metal = float3(0.66, 0.64, 0.60);
                enamelBoost = 0.26;
                grainScale = 0.024;
                roughT = 0.24;
                roughB = 0.56;
            } else if (uMetalMode < 4.5) {
                // 4: 克莱因钴蓝 (#2563EB) 彩色阳极氧化铝
                darkCol = float3(0.10, 0.30, 0.80);
                lightCol = float3(0.32, 0.58, 1.00);
                f0Metal = float3(0.38, 0.56, 0.92);
                enamelBoost = 0.42;
                grainScale = 0.038;
                roughT = 0.20;
                roughB = 0.52;
            } else if (uMetalMode < 5.5) {
                // 5: 薄荷翡翠绿 (#10B981) 烤漆釉面
                darkCol = float3(0.04, 0.58, 0.42);
                lightCol = float3(0.28, 0.86, 0.68);
                f0Metal = float3(0.34, 0.76, 0.62);
                enamelBoost = 0.58;
                grainScale = 0.022;
                roughT = 0.16;
                roughB = 0.38;
            } else if (uMetalMode < 6.5) {
                // 6: 向日葵明黄 (#FFB703) 车削阳极氧化金
                darkCol = float3(0.86, 0.56, 0.01);
                lightCol = float3(1.00, 0.88, 0.44);
                f0Metal = float3(0.95, 0.78, 0.32);
                enamelBoost = 0.42;
                grainScale = 0.030;
                roughT = 0.18;
                roughB = 0.50;
            } else {
                // 7: 电光橘红 (#FF4F17) 烤漆釉面
                darkCol = float3(0.84, 0.21, 0.03);
                lightCol = float3(1.00, 0.50, 0.26);
                f0Metal = float3(0.88, 0.44, 0.24);
                enamelBoost = 0.58;
                grainScale = 0.024;
                roughT = 0.16;
                roughB = 0.38;
            }

            // 3. 构造弧面正交切空间（沿水平拉丝方向 T、垂直微沟方向 B）
            float curveY = (uv.y - 0.5) * 2.0;
            float brushSlopeY = anisoBrushGrain * 0.18;
            float3 metalN = normalize(float3((uv.x - 0.5) * 0.14, curveY * 0.28 + brushSlopeY, 1.0));
            float3 metalT = normalize(float3(1.0, 0.0, -metalN.x / max(metalN.z, 0.25)));
            float3 metalB = normalize(cross(metalN, metalT));

            // 陀螺仪微倾 + 滚轮偏移驱动双光源与视线
            float sweepPhase = fract(0.30 + uLightOffset * 0.22 + tilt.x * 0.24) * 2.0 - 1.0;
            float3 viewDir = normalize(float3(tilt.x * 0.16, tilt.y * 0.14, 1.0));
            float3 keyLight = normalize(float3(sweepPhase * 0.78 - 0.18, -0.52 + tilt.y * 0.28, 0.74));
            float3 rimLight = normalize(float3(-sweepPhase * 0.62 + 0.24, 0.36 - tilt.y * 0.18, 0.68));

            float3 specKey = ggxAnisotropic(metalN, metalT, metalB, viewDir, keyLight, roughT, roughB, f0Metal);
            float3 specRim = ggxAnisotropic(metalN, metalT, metalB, viewDir, rimLight, roughT * 1.15, roughB * 0.92, f0Metal) * 0.36;

            // 左上 40° 立体斜光梯度 + 纵向曲面倒角
            float topLeftLight = clamp(1.0 - (uv.x * 0.42 + uv.y * 0.58), 0.0, 1.0);
            float bevel = 0.88 + 0.12 * sin(uv.y * 3.1415926);
            float sweepCenter = fract(0.30 + uLightOffset * 0.22 + tilt.x * 0.24);
            float bandDist = abs(uv.x - sweepCenter);
            float primarySpec = exp(-bandDist * bandDist * 13.0);
            float mixFactor = clamp(0.24 + topLeftLight * 0.34 + primarySpec * 0.36, 0.0, 1.0);
            float3 color = mix(darkCol, lightCol, mixFactor) * bevel;

            // 叠合 Filament GGX 各向异性镜面高光与釉面阳光弧
            color += (specKey + specRim) * float3(0.42, 0.42, 0.44);
            float glossBand = exp(-pow((uv.y - 0.16 + tilt.y * 0.08) * 6.2, 2.0)) * (0.42 + 0.58 * primarySpec);
            color += float3(1.0, 0.99, 0.97) * glossBand * enamelBoost * 0.32;

            // 高频各向异性拉丝微纹反照率起伏
            color += float3(anisoBrushGrain * (grainScale + primarySpec * 0.024));

            // 顶部边缘精密倒角捕光 + 底部微暗倒角
            float topRim = smoothstep(0.06, 0.0, uv.y) * 0.22;
            float bottomShade = smoothstep(0.90, 1.0, uv.y) * 0.10;
            color += float3(1.0, 0.99, 0.96) * topRim;
            color *= (1.0 - bottomShade);

            // 4. 0.018 TPDF OLED 暗部防色带抖动
            float tpdfA = hash12(floor(fragCoord) + float2(13.0, 29.0));
            float tpdfB = hash12(floor(fragCoord) + float2(47.0, 17.0));
            color = clamp(color + float3((tpdfA - tpdfB) * (0.018 * 0.25)), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float outAlpha = 1.0;
            float3 premulRgb = color * outAlpha;
            return half4(half3(premulRgb), half(outAlpha));
        }
    """

    /**
     * 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。
     */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= MIN_AGSL_SDK_INT

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /**
     * API 33 以下安全回退构造入口：不支持时返回 `null`，由调用方优雅回退至线性金属渐变。
     */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? {
        if (!isAgslSupported(sdkInt)) return null
        return runCatching { RuntimeShader(SOURCE) }.getOrNull()
    }
}

fun Modifier.brushedMetalBackground(
    finish: MetalFinish,
    lightOffset: Float = 0f,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
): Modifier = composed {
    val shader = remember { BrushedMetalShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let { ShaderBrush(it) } }
    drawWithCache {
        val fallbackBrush = if (brush == null) {
            val (dark, light) = when (finish) {
                MetalFinish.GUNMETAL_TITANIUM -> Color(0xFFB3BAC7) to Color(0xFFEBF2FA)
                MetalFinish.OBSIDIAN_STEEL -> Color(0xFFBABFC7) to Color(0xFFF0F2F7)
                MetalFinish.ANTIQUE_BRASS -> Color(0xFFD68C03) to Color(0xFFFFDE6B)
                MetalFinish.CREAM_ANODIZED -> Color(0xFFD0CBC4) to Color(0xFFFAF8F4)
                MetalFinish.KLEIN_COBALT -> Color(0xFF1A4DCC) to Color(0xFF5294FF)
                MetalFinish.MINT_ENAMEL -> Color(0xFF0A946B) to Color(0xFF47DBAD)
                MetalFinish.SUNFLOWER_GOLD -> Color(0xFFDB8F03) to Color(0xFFFFE070)
                MetalFinish.ELECTRIC_ORANGE -> Color(0xFFD63608) to Color(0xFFFF8042)
            }
            Brush.verticalGradient(colors = listOf(light, dark))
        } else {
            null
        }
        onDrawBehind {
            if (shader != null && brush != null) {
                shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                shader.setFloatUniform("uMetalMode", finish.modeValue)
                shader.setFloatUniform("uLightOffset", lightOffset)
                shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
                drawRect(brush = brush)
            } else if (fallbackBrush != null) {
                drawRect(brush = fallbackBrush)
            }
        }
    }
}
