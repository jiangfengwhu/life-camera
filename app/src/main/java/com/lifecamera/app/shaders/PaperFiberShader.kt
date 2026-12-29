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
 * 博物馆无酸棉纸微纤维 AGSL PBR 着色器 v2（Android 13+，`minSdk = 33`）：
 * - 对标德国 **Hahnemühle Photo Rag** 美术馆级 100% 无酸棉纸质感，杜绝单调平色或廉价高频噪点；
 * - 升级为双频多向交织棉浆纤维网格（`dualFreqCottonMesh`：粗长纤维 + 细短棉绒 + 有机纸浆柔和起伏）；
 * - 采用中心有限差分解析微表面斜向凹凸法线（`paperNormal`，零 `dFdx`/`dFdy`），结合陀螺仪驱动的斜向展厅漫反射与棉纸丝绒掠射微光；
 * - 保留四周轻压痕（`uDeboss`）与暖白/自然白无酸卡纸色温调节（`uWarmth`）；
 * - 接入 `0.018` TPDF OLED 防色带抖动、Premultiplied Alpha 输出与 API 33 安全回退。
 */
object PaperFiberShader {

    /** 标准 OLED 暗部三角形概率密度分布（TPDF）防色带抖动系数。 */
    const val OLED_DITHER_AMPLITUDE: Float = 0.018f

    /** Android 13 / API 33 AGSL RuntimeShader 最低系统版本。 */
    const val MIN_AGSL_SDK_INT: Int = 33

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float2 uTilt;
        uniform float uWarmth;
        uniform float uDeboss;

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

        // 德国 Hahnemühle 无酸棉纸双频随机棉浆纤维网格（三向交织粗/细棉纤维 + 纸浆柔和起伏）
        float dualFreqCottonMesh(float2 fragCoord, float2 uv) {
            // 1. 低频长棉纤维（0° 水平 + +38° / -52° 斜向交织）
            float coarseH = valueNoise(float2(fragCoord.x * 0.095, fragCoord.y * 0.56));
            float2 rotA = float2(
                fragCoord.x * 0.788 - fragCoord.y * 0.616,
                fragCoord.x * 0.616 + fragCoord.y * 0.788
            );
            float coarseD1 = valueNoise(float2(rotA.x * 0.44, rotA.y * 0.11));

            float2 rotB = float2(
                fragCoord.x * 0.616 + fragCoord.y * 0.788,
                -fragCoord.x * 0.788 + fragCoord.y * 0.616
            );
            float coarseD2 = valueNoise(float2(rotB.x * 0.13, rotB.y * 0.48));

            // 2. 高频细密棉绒微丝与纸面细微齿感（micro-tooth）
            float fineStrand = valueNoise(float2(rotA.x * 0.92, rotA.y * 0.28)) * 0.55
                + valueNoise(float2(fragCoord.x * 0.34, fragCoord.y * 1.15)) * 0.45;
            float pulpCloud = valueNoise(uv * float2(13.0, 18.0)) * 0.65
                + valueNoise(uv * float2(29.0, 37.0)) * 0.35;

            return coarseH * 0.26 + coarseD1 * 0.22 + coarseD2 * 0.18 + fineStrand * 0.20 + pulpCloud * 0.14;
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;
            float2 tilt = clamp(uTilt, float2(-1.0, -1.0), float2(1.0, 1.0));

            // 1. 中心差分计算无酸棉纸微表面斜向凹凸法线（零屏幕空间偏导）
            float h = dualFreqCottonMesh(fragCoord, uv);
            float eps = 1.45;
            float hxPos = dualFreqCottonMesh(fragCoord + float2(eps, 0.0), uv);
            float hxNeg = dualFreqCottonMesh(fragCoord - float2(eps, 0.0), uv);
            float hyPos = dualFreqCottonMesh(fragCoord + float2(0.0, eps), uv);
            float hyNeg = dualFreqCottonMesh(fragCoord - float2(0.0, eps), uv);

            float3 paperNormal = normalize(float3(
                (hxNeg - hxPos) * 1.65,
                (hyNeg - hyPos) * 1.65,
                1.0
            ));

            // 2. 展厅斜向主光 + 陀螺仪微倾漫反射与丝绒微散射（模拟棉浆柔和哑光）
            float3 viewDir = normalize(float3(tilt.x * 0.14, tilt.y * 0.14, 1.0));
            float3 lightDir = normalize(float3(
                -0.46 + tilt.x * 0.36,
                -0.54 + tilt.y * 0.34,
                0.96
            ));
            float ndotl = clamp(dot(paperNormal, lightDir), 0.0, 1.0);
            float wrapDiffuse = clamp((dot(paperNormal, lightDir) + 0.42) / 1.42, 0.0, 1.0);
            // 棉纸丝绒掠射柔光（微弱边缘柔亮，零塑料反光）
            float velvetGrazing = pow(clamp(1.0 - max(dot(paperNormal, viewDir), 0.0), 0.0, 1.0), 2.8) * 0.026;

            // 3. Hahnemühle 博物馆无酸棉纸基色（清透自然白 <-> 温润象牙白）
            float3 cottonCrisp = float3(0.964, 0.945, 0.908);
            float3 cottonWarm  = float3(0.934, 0.902, 0.848);
            float3 baseColor = mix(cottonCrisp, cottonWarm, clamp(uWarmth, 0.0, 1.0));

            // 棉纤维微暗槽与微光起伏
            float fiberMod = (h - 0.5) * 0.044;
            float3 col = baseColor * (0.925 + 0.065 * wrapDiffuse + 0.026 * ndotl)
                + float3(fiberMod, fiberMod * 0.96, fiberMod * 0.88)
                + float3(velvetGrazing, velvetGrazing * 0.96, velvetGrazing * 0.90);

            // 4. 纸张边缘轻压痕（deboss）与柔光收边
            float debossAmt = clamp(uDeboss, 0.0, 1.0);
            float edgePx = min(min(fragCoord.x, res.x - fragCoord.x), min(fragCoord.y, res.y - fragCoord.y));
            float insetTrough = exp(-pow((edgePx - 9.0) * 0.22, 2.0)) * 0.028 * debossAmt;
            float outerRimShade = smoothstep(7.0, 0.0, edgePx) * 0.045 * debossAmt;
            float topLeftCatch = (smoothstep(6.0, 0.0, fragCoord.y) + smoothstep(6.0, 0.0, fragCoord.x)) * 0.022 * debossAmt;
            float bottomRightShade = (smoothstep(6.0, 0.0, res.y - fragCoord.y) + smoothstep(6.0, 0.0, res.x - fragCoord.x)) * 0.032 * debossAmt;

            col -= float3(insetTrough + outerRimShade + bottomRightShade);
            col += float3(topLeftCatch);

            // 左上角柔和展厅台灯光晕呼吸感
            float2 lampPos = float2(0.18 + tilt.x * 0.06, 0.12 + tilt.y * 0.06);
            float lampDist = length(uv - lampPos);
            col += float3(0.026, 0.020, 0.012) * exp(-lampDist * lampDist * 2.2);

            // 5. 0.018 TPDF OLED 暗部防色带抖动
            float tpdfA = hash21(floor(fragCoord) + float2(11.0, 37.0));
            float tpdfB = hash21(floor(fragCoord) + float2(61.0, 23.0));
            col = clamp(col + float3((tpdfA - tpdfB) * (0.018 * 0.25)), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float outAlpha = 1.0;
            float3 premulRgb = col * outAlpha;
            return half4(half3(premulRgb), half(outAlpha));
        }
    """

    /**
     * 判断当前系统版本是否支持 AGSL `RuntimeShader`（Android 13 / API 33+）。
     */
    fun isAgslSupported(sdkInt: Int = Build.VERSION.SDK_INT): Boolean = sdkInt >= MIN_AGSL_SDK_INT

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)

    /**
     * API 33 以下安全回退构造入口：不支持时返回 `null`，由调用方优雅回退至无酸棉纸暖白底色。
     */
    fun createRuntimeShaderOrNull(sdkInt: Int = Build.VERSION.SDK_INT): RuntimeShader? {
        if (!isAgslSupported(sdkInt)) return null
        return runCatching { RuntimeShader(SOURCE) }.getOrNull()
    }
}

/**
 * 为相纸边框、相纸背面与手记折卡应用 AGSL 无酸棉纸质感（`remember` 零分配复用 + API 33 安全回退）。
 */
fun Modifier.cottonPaperBackground(
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    warmth: Float = 0.45f,
    deboss: Float = 1f,
): Modifier = composed {
    val shader = remember { PaperFiberShader.createRuntimeShaderOrNull() }
    val brush = remember(shader) { shader?.let { ShaderBrush(it) } }
    drawBehind {
        if (shader != null && brush != null) {
            shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
            shader.setFloatUniform("uWarmth", warmth.coerceIn(0f, 1f))
            shader.setFloatUniform("uDeboss", deboss.coerceIn(0f, 1f))
            drawRect(brush = brush)
        } else {
            val w = warmth.coerceIn(0f, 1f)
            drawRect(
                color = Color(
                    red = 0.964f - 0.030f * w,
                    green = 0.945f - 0.043f * w,
                    blue = 0.908f - 0.060f * w,
                    alpha = 1f,
                ),
            )
        }
    }
}
