package com.lifecamera.app.shaders

import android.graphics.RuntimeShader
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import org.intellij.lang.annotations.Language

/**
 * 照片主色环境光晕（Photo-Chromatic Ambient Aura）原生 AGSL 着色器：
 * - 严守 Android 13+ AGSL 生产红线：minSdk = 33、零 dFdx/dFdy、严格 Premultiplied Alpha、8-bit 有序微抖动；
 * - 叠于 `#010102` 纯黑劳斯莱斯星空顶之上、3D 画框背后，彻底取代旧圆柱墙面；
 * - 对标 Retro / Cosmos / Apple Photos 暗色高级照片背景：
 *   1. 主氛围柔雾光斑位于 3D 画框背后中央偏上，随时间极克制柔和呼吸并随陀螺仪产生细腻视差；
 *   2. 辅助冷/暖氛围色在左右下方形成不对称柔雾漫射，衬托画框立体景深与层次；
 *   3. 顶部星空顶区域与四角保持通透纯黑，完全不干扰顶栏文字与劳斯莱斯光纤星点的高级感。
 */
object PhotoAmbientAuraShader {

    @Language("AGSL")
    const val SOURCE: String = """
        uniform float2 uResolution;
        uniform float uTime;
        uniform float2 uTilt;
        uniform float3 uPrimaryColor;
        uniform float3 uSecondaryColor;
        uniform float uDimAmount;
        uniform float uDevelopGlow;
        uniform float uAuraIntensity;

        float hash21(float2 p) {
            p = fract(p * float2(127.1, 311.7));
            p += dot(p, p + 34.53);
            return fract(p.x * p.y);
        }

        half4 main(float2 fragCoord) {
            float2 res = max(uResolution, float2(1.0, 1.0));
            float2 uv = fragCoord / res;

            // 极柔和克制的呼吸节奏（周期 ~7.5s，零频闪）
            float breatheMain = 0.90 + 0.10 * sin(uTime * 0.84);
            float breatheSub = 0.88 + 0.12 * cos(uTime * 0.62 + 1.15);
            float driftX = sin(uTime * 0.42) * 0.022 + uTilt.x * 0.036;
            float driftY = cos(uTime * 0.36) * 0.016 + uTilt.y * 0.024;

            // 1. 主照片氛围柔雾光晕（精准环绕中央 3D 画框背后）
            float2 mainCenter = float2(0.50 + driftX, 0.48 + driftY);
            float2 mainVec = (uv - mainCenter) * float2(1.42, 1.08);
            float mainLobe = exp(-dot(mainVec, mainVec) * 2.55) * breatheMain;

            // 2. 辅助冷/暖漫射光瓣（不对称双瓣营造空间流动感）
            float2 subCenterA = float2(0.32 - driftX * 0.85, 0.60 - driftY * 0.65);
            float2 subVecA = (uv - subCenterA) * float2(1.55, 1.25);
            float subLobeA = exp(-dot(subVecA, subVecA) * 2.80) * breatheSub;

            float2 subCenterB = float2(0.70 + driftX * 0.70, 0.38 + driftY * 0.80);
            float2 subVecB = (uv - subCenterB) * float2(1.65, 1.35);
            float subLobeB = exp(-dot(subVecB, subVecB) * 3.15) * (0.86 + 0.14 * sin(uTime * 0.54 + 2.4));

            // 3. 顶栏劳斯莱斯星空顶保护遮罩（顶部 0..0.16 保持纯黑曜石星空，绝不发灰污染星点）
            float topStarlightGuard = smoothstep(0.08, 0.28, uv.y);
            float bottomSoftGuard = 1.0 - smoothstep(0.84, 1.02, uv.y) * 0.58;
            float radialVignette = 1.0 - smoothstep(0.46, 1.08, length((uv - float2(0.50, 0.50)) * float2(1.18, 1.02))) * 0.72;
            float spatialEnvelope = clamp(topStarlightGuard * bottomSoftGuard * radialVignette, 0.0, 1.0);

            // 4. 融合主色与辅助色光晕，在拍完消融重建期间轻微提亮呼应
            float devBoost = clamp(uDevelopGlow, 0.0, 1.0);
            float intensity = clamp(uAuraIntensity, 0.0, 1.2) * (1.0 + devBoost * 0.38);

            float3 auraRgb = uPrimaryColor * (mainLobe * 0.82 + subLobeB * 0.24)
                + uSecondaryColor * (subLobeA * 0.58 + subLobeB * 0.30);

            // 消融重建能量呼应：极克制的暖金琥珀中心微晕
            if (devBoost > 0.001) {
                float2 coreVec = (uv - float2(0.50, 0.56)) * float2(1.65, 1.30);
                float coreAura = exp(-dot(coreVec, coreVec) * 2.8) * devBoost;
                auraRgb += float3(0.98, 0.76, 0.44) * (coreAura * 0.22);
            }

            float rawEnergy = clamp(
                (mainLobe * 0.42 + subLobeA * 0.22 + subLobeB * 0.16 + devBoost * 0.12) * spatialEnvelope * intensity,
                0.0,
                0.56
            );

            // 下拉相机时的自然压暗
            float dim = clamp(uDimAmount, 0.0, 0.65);
            float alpha = rawEnergy * (1.0 - dim);

            // 高频蓝/白三角分布微抖动（0.018 暗部消色带系数），彻底消除 OLED 暗部 8-bit 灰阶色带
            float ditherA = hash21(floor(fragCoord) + float2(13.0, 41.0));
            float ditherB = hash21(floor(fragCoord) + float2(71.0, 29.0));
            float dither = (ditherA - ditherB) * (0.018 * 0.25);
            float3 finalRgb = clamp(auraRgb * (1.0 - dim) + float3(dither), 0.0, 1.0);

            // 严格 Premultiplied Alpha 输出
            float3 premulRgb = finalRgb * alpha;
            return half4(half3(premulRgb), half(alpha));
        }
    """

    fun createRuntimeShader(): RuntimeShader = RuntimeShader(SOURCE)
}

/**
 * 照片主色环境光晕背景修饰符（叠于纯黑劳斯莱斯星空顶之上、3D 扇形照片卡组之下）。
 */
fun Modifier.photoAmbientAuraOverlay(
    timeSeconds: Float,
    primaryColor: Color,
    secondaryColor: Color,
    tiltX: Float = 0f,
    tiltY: Float = 0f,
    dimAmount: Float = 0f,
    developGlow: Float = 0f,
    auraIntensity: Float = 0.88f,
): Modifier = composed {
    val shader = remember { PhotoAmbientAuraShader.createRuntimeShader() }
    val brush = remember(shader) { ShaderBrush(shader) }
    drawBehind {
        shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
        shader.setFloatUniform("uTime", timeSeconds)
        shader.setFloatUniform("uTilt", tiltX.coerceIn(-1f, 1f), tiltY.coerceIn(-1f, 1f))
        shader.setFloatUniform("uPrimaryColor", primaryColor.red, primaryColor.green, primaryColor.blue)
        shader.setFloatUniform("uSecondaryColor", secondaryColor.red, secondaryColor.green, secondaryColor.blue)
        shader.setFloatUniform("uDimAmount", dimAmount.coerceIn(0f, 0.65f))
        shader.setFloatUniform("uDevelopGlow", developGlow.coerceIn(0f, 1f))
        shader.setFloatUniform("uAuraIntensity", auraIntensity.coerceIn(0f, 1.2f))
        drawRect(brush = brush)
    }
}
