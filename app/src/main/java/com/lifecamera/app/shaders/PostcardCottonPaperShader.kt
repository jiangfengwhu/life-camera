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
 * 「像诉」明信片棉麻特种纸 AGSL 纹理着色器（Android 13+，`minSdk = 33`）：
 * - 基底采用亮暖奶油白（`#FFFDF8` ↔ `#FAF6EE`），契合韩系轻盈精致明信片与信纸触感；
 * - 多向棉麻长短纤维与柔和纸浆肌理，采用中心有限差分解析微表面凹凸（零屏幕空间偏导 `dFdx`/`dFdy`/`fwidth`）；
 * - 内置 `0.018` TPDF 防色带抖动与严格 Premultiplied Alpha 输出；
 * - API 33 以下安全回退至纯暖奶油白底色。
 */
object PostcardCottonPaperShader {

    /** 标准 TPDF 防色带抖动振幅系数。 */
    const val OLED_DITHER_AMPLITUDE: Float = 0.018f

    /** Android 13 / API 33 AGSL RuntimeShader 最低版本。 */
    const val MIN_AGSL_SDK_INT: Int = 33

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float2 uTilt;
        uniform float uWarmth;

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

        float cottonLinenGrain(float2 fragCoord, float2 uv) {
            // 横向与纵向棉麻织纹纤维
            float fiberH = valueNoise(float2(fragCoord.x * 0.075, fragCoord.y * 0.58));
            float fiberV = valueNoise(float2(fragCoord.x * 0.54, fragCoord.y * 0.085));
            // 细微棉绒与有机纸浆云纹
            float2 rot = float2(
                fragCoord.x * 0.809 - fragCoord.y * 0.588,
                fragCoord.x * 0.588 + fragCoord.y * 0.809
            );
            float fineCotton = valueNoise(float2(rot.x * 0.48, rot.y * 0.16));
            float pulpSoft = valueNoise(uv * float2(11.0, 15.0)) * 0.60
                + valueNoise(uv * float2(27.0, 33.0)) * 0.40;
            return fiberH * 0.28 + fiberV * 0.24 + fineCotton * 0.26 + pulpSoft * 0.22;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float2 tilt = clamp(uTilt, float2(-1.0, -1.0), float2(1.0, 1.0));

            // 中心差分微表面法线（严格零屏幕空间偏导）
            float h = cottonLinenGrain(fragCoord, uv);
            float eps = 1.35;
            float hxPos = cottonLinenGrain(fragCoord + float2(eps, 0.0), uv);
            float hxNeg = cottonLinenGrain(fragCoord - float2(eps, 0.0), uv);
            float hyPos = cottonLinenGrain(fragCoord + float2(0.0, eps), uv);
            float hyNeg = cottonLinenGrain(fragCoord - float2(0.0, eps), uv);
            float3 normal = normalize(float3((hxNeg - hxPos) * 1.85, (hyNeg - hyPos) * 1.85, 1.0));

            float3 lightDir = normalize(float3(-0.34 + tilt.x * 0.25, -0.44 + tilt.y * 0.25, 1.0));
            float wrapDiffuse = clamp((dot(normal, lightDir) + 0.50) / 1.50, 0.0, 1.0);

            // 暖奶油手造棉麻纸 #FFFDF8 <-> #F7F1E5
            float3 paperBright = float3(1.000, 0.992, 0.973); // #FFFDF8
            float3 paperWarm   = float3(0.969, 0.945, 0.898); // #F7F1E5
            float3 baseCol = mix(paperBright, paperWarm, clamp(uWarmth, 0.0, 1.0));

            // 清晰可见的棉麻经纬纤维起伏与自然纸面漫射
            float grainDelta = (h - 0.5) * 0.042;
            float3 col = baseCol * (0.966 + 0.034 * wrapDiffuse)
                + float3(grainDelta, grainDelta * 0.95, grainDelta * 0.88);

            // 四边厚棉卡压边倒角受光与底缘阴影
            float edgePx = min(min(fragCoord.x, res.x - fragCoord.x), min(fragCoord.y, res.y - fragCoord.y));
            float topLeftCatch = smoothstep(9.0, 1.0, min(fragCoord.x, fragCoord.y)) * 0.024;
            float botRightShade = smoothstep(10.0, 0.0, min(res.x - fragCoord.x, res.y - fragCoord.y)) * 0.036;
            float rimShade = smoothstep(7.0, 0.0, edgePx) * 0.018;
            col += float3(topLeftCatch) - float3(botRightShade * 0.92, botRightShade * 0.96, botRightShade)
                - float3(rimShade * 0.9, rimShade * 0.95, rimShade);

            // 0.018 TPDF 防色带抖动
            float tpdfA = hash21(floor(fragCoord) + float2(17.0, 43.0));
            float tpdfB = hash21(floor(fragCoord) + float2(53.0, 29.0));
            col = clamp(col + float3((tpdfA - tpdfB) * (0.018 * 0.25)), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float outAlpha = 1.0;
            float3 premulRgb = col * outAlpha;
            return half4(half3(premulRgb), half(outAlpha));
        }
    """

    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= MIN_AGSL_SDK_INT

    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? {
        if (!isAgslSupported(sdkInt)) return null
        return runCatching { RuntimeShader(SOURCE) }.getOrNull()
    }
}

/**
 * 为「像诉」明信片背面应用 AGSL 棉麻特种纸质感（暖奶油白 `#FFFDF8` / `#FAF6EE`，API 33 安全回退）。
 */
fun Modifier.postcardCottonPaperBackground(
    tiltXProvider: () -> Float = { 0f },
    tiltYProvider: () -> Float = { 0f },
    warmth: Float = 0.35f,
): Modifier = composed {
    val shader = remember { PostcardCottonPaperShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let(::ShaderBrush) }
    drawBehind {
        if (shader != null && brush != null) {
            shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform(
                "uTilt",
                tiltXProvider().coerceIn(-1f, 1f),
                tiltYProvider().coerceIn(-1f, 1f),
            )
            shader.setFloatUniform("uWarmth", warmth.coerceIn(0f, 1f))
            drawRect(brush = brush)
        } else {
            drawRect(color = Color(0xFFFFFDF8))
        }
    }
}
